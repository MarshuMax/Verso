package app.versoreader.shared.imports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.ImportError
import app.versoreader.shared.core.ImportResult
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How far a batch of imports is; done counts files that have finished. */
data class ImportProgress(
    val done: Int,
    val total: Int,
    val currentFile: String,
    val cancelling: Boolean = false,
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
    /** Files left unprocessed because the batch was cancelled. */
    val skipped: Int = 0,
    /** A new copy was saved because another app only granted temporary access. */
    val copiedFromTemporary: Boolean = false,
)

data class ImportUiState(
    val progress: ImportProgress? = null,
    val summary: ImportSummary? = null,
    val notice: ImportNotice? = null,
    /** Set after a single successful import (or duplicate) so the UI opens the book. */
    val openBook: BookItem? = null,
    val externalEntry: Boolean = false,
)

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

    private data class Batch(val sources: List<ImportSource>, val external: Boolean)

    private val batches = Channel<Batch>(Channel.UNLIMITED)
    private val summaryDismissed = Channel<Unit>(Channel.CONFLATED)
    private var cancelRequested = false

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            importer.incoming.collect { sources ->
                if (sources.isNotEmpty()) batches.trySend(Batch(sources, external = true))
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            importer.notices.collect { notice ->
                _state.value = _state.value.copy(notice = notice)
            }
        }
        viewModelScope.launch {
            for (batch in batches) {
                if (batch.sources.isNotEmpty()) {
                    runBatch(batch)
                    summaryDismissed.receive()
                }
            }
        }
    }

    /** Runs the file picker and, when files were chosen, reports it before importing them. */
    fun importFromPicker(onPicked: () -> Unit = {}) {
        viewModelScope.launch {
            val picked = importer.pickBooks()
            if (picked.isNotEmpty()) {
                onPicked()
                batches.send(Batch(picked, external = false))
            }
        }
    }

    /** Stops the current batch after the file already being imported. */
    fun cancelBatch() {
        if (cancelRequested || _state.value.progress == null) return
        cancelRequested = true
        _state.value = _state.value.copy(
            progress = _state.value.progress?.copy(cancelling = true),
        )
    }

    fun dismissSummary() {
        if (_state.value.summary == null) return
        _state.value = _state.value.copy(summary = null)
        summaryDismissed.trySend(Unit)
    }

    fun noticeShown() {
        _state.value = _state.value.copy(notice = null)
    }

    fun openBookHandled() {
        _state.value = _state.value.copy(openBook = null)
    }

    private suspend fun runBatch(batch: Batch) {
        val sources = batch.sources
        cancelRequested = false
        val total = sources.size
        var done = 0
        var skipped = 0
        var copiedFromTemporary = false
        var linkedBook: BookItem? = null
        val importedBooks = mutableListOf<BookItem>()
        val failures = mutableListOf<ImportFailureItem>()
        _state.value = _state.value.copy(
            progress = ImportProgress(done = 0, total = total, currentFile = sources.first().displayName),
            summary = null,
            openBook = null,
        )
        for ((index, source) in sources.withIndex()) {
            if (cancelRequested) {
                skipped = total - index
                break
            }
            _state.value = _state.value.copy(
                progress = ImportProgress(done = done, total = total, currentFile = source.displayName),
            )
            var displayName = source.displayName
            var failure: ImportFailure? = null
            var imported: BookItem? = null
            val alreadyLinked = source.document?.let { document -> core.linkedBook(document.authority, document.id) }
            if (alreadyLinked != null) {
                linkedBook = linkedBook ?: alreadyLinked
                failure = ImportFailure.Refused(ImportError.Duplicate(alreadyLinked.id))
            } else {
                try {
                    val opened = importer.open(source)
                    if (opened == null) {
                        failure = ImportFailure.Unreadable
                    } else {
                        displayName = opened.displayName
                        _state.value = _state.value.copy(
                            progress = _state.value.progress?.copy(currentFile = opened.displayName),
                        )
                        when (val result = core.importBook(opened.fd, opened.displayName, opened.mimeType)) {
                            is ImportResult.Imported -> {
                                imported = result.book
                                if (source.temporary) copiedFromTemporary = true
                            }
                            is ImportResult.Failed -> failure = ImportFailure.Refused(result.error)
                        }
                    }
                } finally {
                    importer.release(source)
                }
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
        val duplicateBookId = if (total == 1 && importedBooks.isEmpty()) {
            (failures.singleOrNull()?.reason as? ImportFailure.Refused)
                ?.error
                ?.let { it as? ImportError.Duplicate }
                ?.bookId
        } else {
            null
        }
        val openBook = when {
            total == 1 && importedBooks.size == 1 -> importedBooks.single()
            total == 1 && linkedBook != null -> linkedBook
            duplicateBookId != null -> core.bookDetails(duplicateBookId)?.book
            else -> null
        }
        _state.value = _state.value.copy(
            progress = null,
            summary = ImportSummary(
                imported = importedBooks.size,
                total = total,
                failures = failures.toList(),
                skipped = skipped,
                copiedFromTemporary = copiedFromTemporary,
            ),
            openBook = openBook,
            externalEntry = batch.external,
        )
    }
}
