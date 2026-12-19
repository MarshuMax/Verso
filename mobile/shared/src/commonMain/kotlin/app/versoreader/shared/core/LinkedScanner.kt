package app.versoreader.shared.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class LinkedListing(
    val folder: LinkedFolder,
    /** Whether [documents] are all there are: what it lacks leaves the library. */
    val complete: Boolean,
    val documents: List<LinkedDocument>,
)

internal sealed interface LinkedReply {
    class Saved(val failures: List<LinkedFailure>, val waiting: Int) : LinkedReply
    class Failed(val error: ImportError) : LinkedReply
}

/** The library's side of a scan. */
internal interface LinkedLibrary {
    /** The folders books were linked from. */
    suspend fun folders(): List<LinkedFolder>

    /** Hands over listed files and waits until they are saved. */
    suspend fun reconcile(listings: List<LinkedListing>, retry: Boolean): LinkedReply

    /** Ends the reading of books that joined by name. */
    fun stopReading()
}

/**
 * The one owner of scans of the chosen folders. A scan sends each folder's files while it walks,
 * one batch at a time, and then everything again as complete, in one call for all folders: only
 * then can a book that moved between them be told from one that is gone.
 *
 * [scope] must run one thing at a time; the state here has no other protection.
 */
internal class LinkedScanner(
    private val tree: LinkedTree,
    private val library: LinkedLibrary,
    private val scope: CoroutineScope,
) {
    private class Request(val all: Boolean, val folders: List<LinkedFolder>, val retry: Boolean) {
        operator fun plus(other: Request) =
            Request(all || other.all, (folders + other.folders).distinctBy { it.uri }, retry || other.retry)
    }

    private class Run(val known: List<LinkedFolder>, val retry: Boolean) {
        val walks = ArrayList<Pair<LinkedFolder, Walked>>()

        /** Folders whose walk hasn't begun. */
        val ahead = HashSet<String>()
        var waiting = 0

        /** Files that couldn't be read. Any may turn out to be a known book. */
        var unreadable = 0
    }

    private val stateFlow = MutableStateFlow(LinkedScan())
    val state: StateFlow<LinkedScan> = stateFlow.asStateFlow()

    private var next: Request? = null
    private var current: Run? = null
    private var job: Job? = null

    /** Of the running or last scan, by authority and document ID. */
    private val failures = LinkedHashMap<Pair<String, String>, LinkedFailure>()

    /**
     * Scans [folders], or all known ones for null. What the running scan is still to list isn't
     * asked for twice; a folder it already began is listed again after it. With [retry], files
     * refused before are read again.
     */
    fun scan(folders: List<LinkedFolder>?, retry: Boolean) {
        scope.launch {
            val run = current?.takeIf { it.retry || !retry }
            val left = folders?.filter { run == null || it.uri !in run.ahead }
            if (left != null && left.isEmpty()) return@launch
            val request = Request(left == null, left.orEmpty(), retry)
            next = next?.plus(request) ?: request
            if (job == null) job = launch { work() }
        }
    }

    /** Ends the scan and the reading after it. Books found so far stay. */
    fun stop() {
        scope.launch {
            next = null
            current = null
            job?.cancel()
            job = null
            library.stopReading()
            stateFlow.update { state ->
                state.copy(
                    running = false,
                    folders = state.folders.map {
                        if (it.step == LinkedStep.Done) it else it.copy(step = LinkedStep.Stopped)
                    },
                )
            }
        }
    }

    /** Books that had joined by name were read, or couldn't be. */
    fun onRead(remaining: Long, failed: List<LinkedFailure>, error: ImportError? = null) {
        scope.launch {
            failed.forEach(::add)
            stateFlow.update { it.copy(unread = remaining, error = error ?: it.error) }
            showFailures()
        }
    }

    fun close() = scope.cancel()

    private suspend fun work() {
        while (true) {
            val request = next ?: break
            next = null
            run(request)
            // A stop may have handed over to another scan.
            currentCoroutineContext().ensureActive()
            current = null
        }
        job = null
    }

    private suspend fun run(request: Request) {
        val known = library.folders()
        val targets = (if (request.all) known + request.folders else request.folders).distinctBy { it.uri }
        if (targets.isEmpty()) return
        val run = Run(known, request.retry)
        current = run
        failures.clear()
        stateFlow.update { LinkedScan(running = true, unread = it.unread) }
        walk(run, targets)
        // A file with a known book's content may be that book, moved from any other folder.
        if (run.waiting + run.unreadable > 0) {
            walk(run, known.filter { folder -> targets.none { it.uri == folder.uri } })
        }
        finish(run)
    }

    private suspend fun walk(run: Run, folders: List<LinkedFolder>) = coroutineScope {
        run.ahead += folders.map { it.uri }
        stateFlow.update { it.copy(folders = it.folders + folders.map(::LinkedFolderScan)) }
        val turns = Semaphore(FOLDERS)
        run.walks += folders.map { folder -> async { turns.withPermit { folder to walk(run, folder) } } }.awaitAll()
    }

    private suspend fun walk(run: Run, folder: LinkedFolder): Walked = coroutineScope {
        run.ahead -= folder.uri
        show(folder) { it.copy(step = LinkedStep.Listing) }
        // Not bounded: the complete listing needs all of them anyway.
        val found = Channel<List<LinkedDocument>>(Channel.UNLIMITED)
        val sending = async {
            // A new folder is remembered even if it can't be listed now.
            var saved = folder in run.known || send(run, folder, emptyList())
            for (first in found) {
                val files = first.toMutableList()
                while (files.size < BATCH) files += found.tryReceive().getOrNull() ?: break
                for (batch in files.chunked(BATCH)) saved = saved && send(run, folder, batch)
            }
            saved
        }
        val walked = TreeWalk(tree, folder).run { files ->
            show(folder) { it.copy(files = it.files + files.size) }
            found.trySend(files)
        }
        found.close()
        val problem = if (sending.await()) walked.problem else LinkedProblem.NotSaved
        show(folder) { it.copy(step = LinkedStep.Done, problem = problem) }
        Walked(walked.documents, problem)
    }

    /** Whether the library took them. */
    private suspend fun send(run: Run, folder: LinkedFolder, files: List<LinkedDocument>): Boolean =
        when (val reply = library.reconcile(listOf(LinkedListing(folder, false, files)), run.retry)) {
            is LinkedReply.Saved -> {
                run.waiting += reply.waiting
                run.unreadable += reply.failures.count { it.error is ImportError.Io }
                reply.failures.forEach(::add)
                showFailures()
                true
            }
            is LinkedReply.Failed -> {
                stateFlow.update { it.copy(error = reply.error) }
                false
            }
        }

    private suspend fun finish(run: Run) {
        val whole = run.walks.filter { (_, walked) -> walked.problem == null }
        // A moved book would join as a new one, without its place and highlights. Wait for a scan
        // that can tell, unless the folder is gone or closed to us: that may last.
        val undecided = run.waiting > 0 && run.walks.any { (_, walked) -> walked.problem?.passing == true }
        if (whole.isEmpty() || undecided) {
            stateFlow.update { it.copy(running = false, waiting = run.waiting) }
            return
        }
        val listings = whole.map { (folder, walked) -> LinkedListing(folder, true, walked.documents) }
        // Files refused before were read again for the batches.
        when (val reply = library.reconcile(listings, false)) {
            is LinkedReply.Saved -> {
                for (listing in listings) {
                    listing.documents.forEach { failures.remove(listing.folder.authority to it.id) }
                }
                reply.failures.forEach(::add)
                showFailures()
                stateFlow.update { it.copy(running = false, waiting = reply.waiting) }
            }
            is LinkedReply.Failed -> stateFlow.update { it.copy(running = false, error = reply.error) }
        }
    }

    private fun add(failure: LinkedFailure) {
        // Pictures, hidden files and a README aren't failed books.
        val other = failure.error == ImportError.UnsupportedFormat ||
            failure.error == ImportError.HiddenText ||
            failure.name.startsWith('.')
        if (!other) failures[failure.authority to failure.id] = failure
    }

    private fun showFailures() = stateFlow.update {
        it.copy(failures = failures.values.take(LinkedScan.MAX_FAILURES), failed = failures.size)
    }

    private fun show(folder: LinkedFolder, change: (LinkedFolderScan) -> LinkedFolderScan) = stateFlow.update { state ->
        state.copy(folders = state.folders.map { if (it.folder.uri == folder.uri) change(it) else it })
    }

    companion object {
        /** Folders walked at a time, so one that hangs doesn't hold up the others. */
        const val FOLDERS = 2

        /** Files in a batch. Those of unknown size or date are read before the batch is answered. */
        const val BATCH = 100
    }
}
