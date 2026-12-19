package app.versoreader.shared.core

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.system.OsConstants
import java.io.FileNotFoundException
import uniffi.verso_mobile.BookSource
import uniffi.verso_mobile.LinkedFolder

/** Android owns permission persistence. App storage holds only the routes for
 * reusing these grants. Both calls run on workers, away from the dispatcher. */
class AndroidBookSource(private val resolver: ContentResolver) : BookSource {
    fun persist(tree: Uri, label: String): LinkedFolder {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        val authority = requireNotNull(tree.authority)
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return LinkedFolder(tree.toString(), authority, label)
    }

    override fun openBook(treeUri: String, documentId: String): Int = try {
        val tree = Uri.parse(treeUri)
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        resolver.openFileDescriptor(uri, "r")?.use { it.detachFd() } ?: -OsConstants.EIO
    } catch (_: SecurityException) {
        -OsConstants.EACCES
    } catch (_: FileNotFoundException) {
        -OsConstants.ENOENT
    } catch (_: Exception) {
        -OsConstants.EIO
    }
}
