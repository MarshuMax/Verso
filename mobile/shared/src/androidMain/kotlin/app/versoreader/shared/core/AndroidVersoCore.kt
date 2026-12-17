package app.versoreader.shared.core

import android.content.res.AssetManager
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import uniffi.verso_mobile.App
import uniffi.verso_mobile.AppConfig
import uniffi.verso_mobile.BookItem as RustBookItem
import uniffi.verso_mobile.HomeBook as RustHomeBook
import uniffi.verso_mobile.HomeSnapshot as RustHomeSnapshot
import uniffi.verso_mobile.ImportException
import uniffi.verso_mobile.LibraryEvent as RustLibraryEvent
import uniffi.verso_mobile.LibraryHandle
import uniffi.verso_mobile.LibrarySnapshot as RustLibrarySnapshot
import uniffi.verso_mobile.LibraryStatus as RustLibraryStatus
import uniffi.verso_mobile.MobileException
import uniffi.verso_mobile.SizeLimit as RustSizeLimit
import uniffi.verso_mobile.Strings as RustStrings
import uniffi.verso_mobile.Waker

/**
 * [VersoCore] over the UniFFI objects. The App and Library are opened on the
 * bridge dispatcher, never on the main thread; Rust's waker posts to the same
 * dispatcher, which calls drain and publishes the events as flows.
 */
class AndroidVersoCore(
    private val filesDir: String,
    private val cacheDir: String,
    assets: AssetManager,
    engineMarker: String,
) : VersoCore {
    private val snapshot = MutableStateFlow<LibrarySnapshot?>(null)
    private val status = MutableStateFlow<LibraryStatus?>(null)
    private val home = MutableStateFlow<HomeSnapshot?>(null)
    private val events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 64)
    private val stringsFlow = MutableStateFlow<Strings?>(null)
    private val openErrorFlow = MutableStateFlow<String?>(null)
    private val engineFiles = EngineFiles(assets, File(filesDir, "verso"), engineMarker)

    override val strings: StateFlow<Strings?> = stringsFlow.asStateFlow()
    override val openError: StateFlow<String?> = openErrorFlow.asStateFlow()
    override val librarySnapshot: StateFlow<LibrarySnapshot?> = snapshot.asStateFlow()
    override val libraryStatus: StateFlow<LibraryStatus?> = status.asStateFlow()
    override val homeSnapshot: StateFlow<HomeSnapshot?> = home.asStateFlow()
    override val libraryEvents: SharedFlow<LibraryEvent> = events.asSharedFlow()

    private var app: App? = null
    private var library: LibraryHandle? = null
    private var rustStrings: RustStrings? = null
    private val closed = AtomicBoolean(false)

    private val waker = object : Waker {
        override fun wake() {
            dispatcher.wake()
        }
    }

    private val dispatcher = BridgeDispatcher(::drain)

    init {
        dispatcher.post { open() }
    }

    override fun rescan() {
        dispatcher.post {
            try {
                library?.rescan()
            } catch (e: MobileException) {
                VersoLog.e("VersoCore", "rescan failed: $e")
            }
        }
    }

    override suspend fun requestCover(key: String, small: Boolean): Long? =
        suspendCancellableCoroutine { continuation ->
            val posted = dispatcher.post {
                if (!continuation.isActive) return@post
                val request = try {
                    library?.requestCover(key, small)?.toLong()
                } catch (e: MobileException) {
                    VersoLog.e("VersoCore", "request_cover failed: $e")
                    null
                }
                if (continuation.isActive) continuation.resume(request)
            }
            if (!posted && continuation.isActive) continuation.resume(null)
        }

    /** Closes the Rust objects on the dispatcher and stops the dispatcher. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        val done = CountDownLatch(1)
        val posted = dispatcher.post {
            try {
                library?.close()
                app?.close()
                rustStrings?.close()
                library = null
                app = null
                rustStrings = null
                stringsFlow.value = null
                home.value = null
            } finally {
                done.countDown()
            }
        }
        if (posted && !dispatcher.isOnDispatcherThread) {
            try {
                done.await(2, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        dispatcher.shutdown()
    }

    private fun open() {
        VersoLog.init(filesDir)
        try {
            val started = System.nanoTime()
            val extracted = engineFiles.extractIfNeeded()
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            VersoLog.i(
                "EngineFiles",
                if (extracted) "extracted engine files in ${elapsedMs}ms" else "engine files up to date in ${elapsedMs}ms",
            )
            val app = App(AppConfig(filesDir = filesDir, cacheDir = cacheDir), waker)
            this.app = app
            val strings = app.strings()
            rustStrings?.close()
            rustStrings = strings
            stringsFlow.value = RustStringsAdapter(strings)
            library = app.library()
            openErrorFlow.value = null
            drain()
        } catch (e: Exception) {
            VersoLog.e("VersoCore", "open failed: $e")
            closeOpenObjects()
            fallBackToEnglishStrings()
            openErrorFlow.value = e.message?.takeIf { it.isNotBlank() } ?: e.toString()
        }
    }

    private fun closeOpenObjects() {
        try {
            library?.close()
        } catch (_: Exception) {
        }
        try {
            app?.close()
        } catch (_: Exception) {
        }
        try {
            rustStrings?.close()
        } catch (_: Exception) {
        }
        library = null
        app = null
        rustStrings = null
        stringsFlow.value = null
    }

    private fun fallBackToEnglishStrings() {
        try {
            val english = RustStrings("en")
            rustStrings = english
            stringsFlow.value = RustStringsAdapter(english)
        } catch (e: Exception) {
            VersoLog.e("VersoCore", "fallback strings failed: $e")
        }
    }

    private fun drain() {
        val library = library ?: return
        val ready = try {
            library.drain()
        } catch (e: MobileException) {
            VersoLog.e("VersoCore", "drain failed: $e")
            return
        }
        for (event in ready) {
            publish(event.toModel())
        }
    }

    private fun publish(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.Snapshot -> snapshot.value = event.snapshot
            is LibraryEvent.Status -> status.value = event.status
            is LibraryEvent.Home -> home.value = event.home
            else -> {}
        }
        if (!events.tryEmit(event)) {
            VersoLog.w("VersoCore", "library event dropped: a collector is behind")
        }
    }
}

private class RustStringsAdapter(private val strings: RustStrings) : Strings {
    override val code: String get() = strings.code()
    override val name: String get() = strings.name()
    override fun t(id: String): String = strings.t(id)
    override fun fmt(id: String, args: Map<String, String>): String = strings.fmt(id, args)
    override fun count(id: String, count: Long): String = strings.count(id, count.coerceAtLeast(0L).toULong())
}

private fun RustBookItem.toModel() = BookItem(
    id = id,
    title = title,
    authors = authors,
    series = series,
    seriesIndex = seriesIndex,
    format = format,
    coverKey = coverKey,
    available = available,
)

private fun RustLibrarySnapshot.toModel() = LibrarySnapshot(
    revision = revision.toLong(),
    partial = partial,
    cached = cached,
    books = books.map { it.toModel() },
)

private fun RustHomeBook.toModel() = HomeBook(
    book = book.toModel(),
    progress = progress.toInt(),
    lastOpened = lastOpened.toLong(),
)

private fun RustHomeSnapshot.toModel() = HomeSnapshot(
    continueReading = continueReading?.toModel(),
)

private fun RustLibraryStatus.toModel() = LibraryStatus(
    scanning = scanning,
    working = working,
    errors = errors,
    missing = missing,
    rescan = rescan.toLong(),
)

private fun RustSizeLimit.toModel() = when (this) {
    RustSizeLimit.MARKDOWN -> SizeLimit.Markdown
    RustSizeLimit.FB2_OR_TEXT -> SizeLimit.Fb2OrText
    RustSizeLimit.BOOK -> SizeLimit.Book
}

private fun ImportException.toModel(): ImportError = when (this) {
    is ImportException.InvalidName -> ImportError.InvalidName
    is ImportException.UnsupportedFormat -> ImportError.UnsupportedFormat
    is ImportException.NameTooLong -> ImportError.NameTooLong
    is ImportException.InvalidBook -> ImportError.InvalidBook(detail)
    is ImportException.TooLarge -> ImportError.TooLarge(limit.toModel())
    is ImportException.HiddenText -> ImportError.HiddenText
    is ImportException.Duplicate -> ImportError.Duplicate
    is ImportException.NoSpace -> ImportError.NoSpace
    is ImportException.Io -> ImportError.Io(detail)
    is ImportException.WorkerGone -> ImportError.WorkerGone
}

private fun RustLibraryEvent.toModel(): LibraryEvent = when (this) {
    is RustLibraryEvent.Snapshot -> LibraryEvent.Snapshot(snapshot.toModel())
    is RustLibraryEvent.Status -> LibraryEvent.Status(status.toModel())
    is RustLibraryEvent.Home -> LibraryEvent.Home(home.toModel())
    is RustLibraryEvent.Imported -> LibraryEvent.Imported(requestId.toLong(), book.toModel())
    is RustLibraryEvent.ImportFailed -> LibraryEvent.ImportFailed(requestId.toLong(), error.toModel())
    is RustLibraryEvent.Cover -> LibraryEvent.Cover(requestId.toLong(), key, png)
    is RustLibraryEvent.Deleted -> LibraryEvent.Deleted(
        requestId = requestId.toLong(),
        deleted = deleted.toLong(),
        removedBooks = removedBooks,
        errors = errors,
    )
    is RustLibraryEvent.Finished -> LibraryEvent.Finished(
        requestId = requestId.toLong(),
        finished = finished,
        changed = changed,
        error = error,
    )
    is RustLibraryEvent.Contents -> LibraryEvent.Contents(
        requestId = requestId.toLong(),
        books = books.toLong(),
        folders = folders.toLong(),
        otherFiles = otherFiles.toLong(),
        error = error,
    )
    RustLibraryEvent.WorkerGone -> LibraryEvent.WorkerGone
}
