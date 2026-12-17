package app.versoreader.shared.test

import app.versoreader.shared.imports.ImportNotice
import app.versoreader.shared.imports.ImportSource
import app.versoreader.shared.imports.Importer
import app.versoreader.shared.imports.OpenedImport
import kotlinx.coroutines.flow.MutableSharedFlow

class FakeImportSource(
    override val displayName: String,
    override val mimeType: String? = null,
) : ImportSource

/** In-memory [Importer] for common view-model tests. */
class FakeImporter : Importer {
    override val incoming = MutableSharedFlow<List<ImportSource>>(extraBufferCapacity = 16)
    override val notices = MutableSharedFlow<ImportNotice>(extraBufferCapacity = 16)
    var picked: List<ImportSource> = emptyList()
    val unreadable = mutableSetOf<String>()
    val released = mutableListOf<ImportSource>()
    private var nextFd = 10

    override suspend fun pickBooks(): List<ImportSource> = picked

    override suspend fun open(source: ImportSource): OpenedImport? =
        if (source.displayName in unreadable) {
            null
        } else {
            OpenedImport(fd = nextFd++, displayName = source.displayName, mimeType = source.mimeType)
        }

    override fun release(source: ImportSource) {
        released += source
    }
}
