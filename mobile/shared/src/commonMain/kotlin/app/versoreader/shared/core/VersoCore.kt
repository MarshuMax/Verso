package app.versoreader.shared.core

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Interface text in one language, backed by Rust's Fluent Strings object. */
interface Strings {
    val code: String
    val name: String
    fun t(id: String): String
    fun fmt(id: String, args: Map<String, String>): String
    fun count(id: String, count: Long): String
}

/**
 * The app's view of the shared Rust core. commonMain sees these Kotlin types
 * only; androidMain maps the UniFFI objects onto them.
 */
interface VersoCore {
    /** Interface strings in the saved language; null until the app has opened. */
    val strings: StateFlow<Strings?>

    /** A short diagnostic when opening the core failed; null while loading or after it opened. */
    val openError: StateFlow<String?>

    /** The latest library snapshot, updated by drained events. */
    val librarySnapshot: StateFlow<LibrarySnapshot?>

    /** The latest scan/cover status, updated by drained events. */
    val libraryStatus: StateFlow<LibraryStatus?>

    /** The latest Home summary (Continue reading), updated by drained events. */
    val homeSnapshot: StateFlow<HomeSnapshot?>

    /** Every library event as it is drained, for request replies and worker loss. */
    val libraryEvents: SharedFlow<LibraryEvent>

    /** Asks the library worker to scan the library roots again. */
    fun rescan()

    /** Reads a cached cover PNG off the bridge thread; the reply arrives as [LibraryEvent.Cover]. */
    suspend fun requestCover(key: String, small: Boolean): Long?
}

/** A book in a library snapshot. */
data class BookItem(
    val id: String,
    val title: String,
    val authors: String,
    val series: String,
    val seriesIndex: String,
    val format: String,
    val coverKey: String?,
    val available: Boolean,
)

/** The library's current index content. */
data class LibrarySnapshot(
    val revision: Long,
    val partial: Boolean,
    val cached: Boolean,
    val books: List<BookItem>,
)

/** A book on Home with its reading progress. */
data class HomeBook(
    val book: BookItem,
    /** Progress in basis points (0..10000). */
    val progress: Int,
    val lastOpened: Long,
)

/** The parts of Home the phone shows. */
data class HomeSnapshot(
    val continueReading: HomeBook?,
)

/** Scan/cover progress and errors. */
data class LibraryStatus(
    val scanning: Boolean,
    val working: Boolean,
    val errors: List<String>,
    val missing: List<String>,
    val rescan: Long,
)

/** Which size cap an import hit. */
enum class SizeLimit {
    Markdown,
    Fb2OrText,
    Book,
}

/** Why a book import didn't land in the library. */
sealed interface ImportError {
    data object InvalidName : ImportError
    data object UnsupportedFormat : ImportError
    data object NameTooLong : ImportError
    data class InvalidBook(val detail: String) : ImportError
    data class TooLarge(val limit: SizeLimit) : ImportError
    data object HiddenText : ImportError
    data object Duplicate : ImportError
    data object NoSpace : ImportError
    data class Io(val detail: String) : ImportError
    data object WorkerGone : ImportError
}

/** Events returned by the library's drain on the bridge dispatcher. */
sealed interface LibraryEvent {
    data class Snapshot(val snapshot: LibrarySnapshot) : LibraryEvent
    data class Status(val status: LibraryStatus) : LibraryEvent
    data class Home(val home: HomeSnapshot) : LibraryEvent
    data class Imported(val requestId: Long, val book: BookItem) : LibraryEvent
    data class ImportFailed(val requestId: Long, val error: ImportError) : LibraryEvent
    data class Cover(val requestId: Long, val key: String, val png: ByteArray?) : LibraryEvent
    data class Deleted(
        val requestId: Long,
        val deleted: Long,
        val removedBooks: List<String>,
        val errors: List<String>,
    ) : LibraryEvent
    data class Finished(
        val requestId: Long,
        val finished: Boolean,
        val changed: List<String>,
        val error: String?,
    ) : LibraryEvent
    data class Contents(
        val requestId: Long,
        val books: Long,
        val folders: Long,
        val otherFiles: Long,
        val error: String?,
    ) : LibraryEvent
    data object WorkerGone : LibraryEvent
}
