package app.versoreader.shared.imports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.ImportError
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.VersoCore
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** How far a batch of imports is; done counts files that have finished. */
data class ImportProgress(
    val done: Int,
    val total: Int,
    val currentFile: String,
)

/** Why one file in an import batch failed. */
sealed interface ImportFailure {
    /** The core refused the book. */
    data class Refused(val error: ImportError) : ImportFailure

    /** The platform couldn't open the file. */
    data object Unreadable : ImportFailure
}

data class ImportFailureItem(
    val fileName: String,
    val reason: ImportFailure,
)

/** What a finished batch did, shown until the user dismisses it. */
data class ImportSummary(
    val imported: Int,
    val total: Int,
    val failures: List<ImportFailureItem>,
)

data class ImportUiState(
    val progress: ImportProgress? = null,
    val summary: ImportSummary? = null,
    /** Set after a single successful import so the UI opens the book's details. */
    val openBook: BookItem? = null,
)

private sealed interface ImportOutcome {
    data class Imported(val book: BookItem) : ImportOutcome
    data class Failed(val error: ImportError) : ImportOutcome
}

/**
 * Imports picked, shared and opened files one at a time through the core,
 * reporting the batch's progress and a summary with each failure's reason.
 */
class ImportViewModel(
    private val core: VersoCore,
    private val importer: Importer,
) : ViewModel() {
    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private val batches = Channel<List<ImportSource>>(Channel.UNLIMITED)
    private val completed = mutableMapOf<Long, ImportOutcome>()
    private val waiters = mutableMapOf<Long, CancellableContinuation<ImportOutcome>>()
    private var workerGone = false

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.libraryEvents.collect { onLibraryEvent(it) }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            importer.incoming.collect { sources ->
                if (sources.isNotEmpty()) batches.trySend(sources)
            }
        }
        viewModelScope.launch {
            for (batch in batches) {
                if (batch.isNotEmpty()) runBatch(batch)
            }
        }
    }

    fun importFromPicker() {
        viewModelScope.launch {
            val picked = importer.pickBooks()
            if (picked.isNotEmpty()) batches.send(picked)
        }
    }

    fun dismissSummary() {
        _state.value = _state.value.copy(summary = null)
    }

    fun openBookHandled() {
        _state.value = _state.value.copy(openBook = null)
    }

    private suspend fun runBatch(sources: List<ImportSource>) {
        val total = sources.size
        var done = 0
        val importedBooks = mutableListOf<BookItem>()
        val failures = mutableListOf<ImportFailureItem>()
        completed.clear()
        _state.value = ImportUiState(
            progress = ImportProgress(done = 0, total = total, currentFile = sources.first().displayName),
        )
        for (source in sources) {
            _state.value = _state.value.copy(
                progress = ImportProgress(done = done, total = total, currentFile = source.displayName),
            )
            var displayName = source.displayName
            var failure: ImportFailure? = null
            var imported: BookItem? = null
            try {
                val opened = importer.open(source)
                if (opened == null) {
                    failure = ImportFailure.Unreadable
                } else {
                    displayName = opened.displayName
                    _state.value = _state.value.copy(
                        progress = _state.value.progress?.copy(currentFile = opened.displayName),
                    )
                    workerGone = false
                    val requestId = core.importBook(opened.fd, opened.displayName, opened.mimeType)
                    if (requestId == null) {
                        failure = ImportFailure.Refused(ImportError.WorkerGone)
                    } else {
                        when (val outcome = awaitImport(requestId)) {
                            is ImportOutcome.Imported -> imported = outcome.book
                            is ImportOutcome.Failed -> failure = ImportFailure.Refused(outcome.error)
                        }
                    }
                }
            } finally {
                importer.release(source)
            }
            val book = imported
            if (book != null) {
                importedBooks += book
            } else {
                failures += ImportFailureItem(
                    fileName = displayName,
                    reason = failure ?: ImportFailure.Refused(ImportError.WorkerGone),
                )
            }
            done++
            _state.value = _state.value.copy(
                progress = _state.value.progress?.copy(done = done),
            )
        }
        val openBook = if (total == 1 && importedBooks.size == 1) importedBooks.single() else null
        _state.value = ImportUiState(
            summary = ImportSummary(
                imported = importedBooks.size,
                total = total,
                failures = failures.toList(),
            ),
            openBook = openBook,
        )
    }

    private fun onLibraryEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.Imported -> deliver(event.requestId, ImportOutcome.Imported(event.book))
            is LibraryEvent.ImportFailed -> deliver(event.requestId, ImportOutcome.Failed(event.error))
            LibraryEvent.WorkerGone -> {
                workerGone = true
                waiters.keys.toList().forEach { deliver(it, ImportOutcome.Failed(ImportError.WorkerGone)) }
            }
            else -> {}
        }
    }

    private fun deliver(requestId: Long, outcome: ImportOutcome) {
        val waiter = waiters.remove(requestId)
        if (waiter != null) {
            if (waiter.isActive) waiter.resume(outcome)
        } else {
            completed[requestId] = outcome
        }
    }

    private suspend fun awaitImport(requestId: Long): ImportOutcome {
        completed.remove(requestId)?.let { return it }
        return suspendCancellableCoroutine { continuation ->
            waiters[requestId] = continuation
            continuation.invokeOnCancellation {
                if (waiters[requestId] === continuation) waiters.remove(requestId)
            }
            if (workerGone) {
                waiters.remove(requestId)
                continuation.resume(ImportOutcome.Failed(ImportError.WorkerGone))
            }
        }
    }
}
