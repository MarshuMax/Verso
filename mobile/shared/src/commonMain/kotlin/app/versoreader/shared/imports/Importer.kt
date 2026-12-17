package app.versoreader.shared.imports

import kotlinx.coroutines.flow.Flow

/** A one-off import notice shown until dismissed. */
enum class ImportNotice { NothingShared }

/**
 * The platform side of importing books: the system picker, files shared or
 * opened with the app, and opening a chosen file off the main thread.
 */
interface Importer {
    /** Files shared or opened with the app in batches; each batch starts an import. */
    val incoming: Flow<List<ImportSource>>

    /** Notices such as a Share that arrived with no importable content URI. */
    val notices: Flow<ImportNotice>

    /** Opens the system document picker for books; empty if the user cancelled. */
    suspend fun pickBooks(): List<ImportSource>

    /**
     * Resolves the file's display name and MIME type and opens an owned read
     * descriptor off the main thread. Null when the file can't be opened.
     */
    suspend fun open(source: ImportSource): OpenedImport?

    /** Releases any grant taken for [source] after its import finishes. */
    fun release(source: ImportSource) {}
}

/** One picked, shared or opened file, opaque to commonMain. */
interface ImportSource {
    /** A name to show until the file's real display name is resolved. */
    val displayName: String
    val mimeType: String?
}

/** A file descriptor opened for the core's import. */
data class OpenedImport(
    val fd: Int,
    val displayName: String,
    val mimeType: String?,
)
