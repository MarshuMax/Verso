package app.versoreader.shared.covers

import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fetches cover bytes by key through [VersoCore]'s event stream. The collector
 * starts subscribing before any request is sent, because `libraryEvents` has
 * no replay.
 */
class CoverLoader(private val core: VersoCore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pending = mutableMapOf<CoverRequest, MutableList<CompletableDeferred<ByteArray?>>>()
    private val mutex = Mutex()

    private data class CoverRequest(val key: String, val small: Boolean)

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.libraryEvents.collect { event ->
                if (event is LibraryEvent.Cover) {
                    val request = CoverRequest(event.key, event.small)
                    val waiter = mutex.withLock {
                        val waiters = pending[request] ?: return@withLock null
                        val first = waiters.removeAt(0)
                        if (waiters.isEmpty()) pending.remove(request)
                        first
                    }
                    waiter?.complete(event.png)
                }
            }
        }
    }

    /** Loads the cached cover PNG (full or small) for [key], or null when unavailable. */
    suspend fun load(key: String, small: Boolean = false): ByteArray? {
        val requestKey = CoverRequest(key, small)
        val waiter = CompletableDeferred<ByteArray?>()
        mutex.withLock {
            pending.getOrPut(requestKey) { mutableListOf() }.add(waiter)
        }
        val request = try {
            core.requestCover(key, small)
        } catch (e: Exception) {
            null
        }
        if (request == null) {
            removeWaiter(requestKey, waiter)
            return null
        }
        return try {
            withTimeoutOrNull(COVER_TIMEOUT_MS) { waiter.await() }
        } finally {
            removeWaiter(requestKey, waiter)
        }
    }

    private suspend fun removeWaiter(requestKey: CoverRequest, waiter: CompletableDeferred<ByteArray?>) {
        mutex.withLock {
            val waiters = pending[requestKey] ?: return@withLock
            waiters.remove(waiter)
            if (waiters.isEmpty()) pending.remove(requestKey)
        }
    }

    /** Stops listening; in-flight Coil requests time out or are cancelled. */
    fun close() {
        scope.cancel()
    }

    private companion object {
        const val COVER_TIMEOUT_MS = 15_000L
    }
}
