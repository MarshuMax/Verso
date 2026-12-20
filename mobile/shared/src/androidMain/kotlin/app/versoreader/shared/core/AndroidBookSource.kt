package app.versoreader.shared.core

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.system.OsConstants
import java.io.FileNotFoundException
import uniffi.verso_mobile.BookSource

/** Android owns permission persistence. App storage holds only the routes for
 * reusing these grants. The calls run on workers, away from the dispatcher. */
class AndroidBookSource(internal val resolver: ContentResolver) : BookSource {
    fun persist(tree: Uri, label: String): LinkedFolder {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        val authority = requireNotNull(tree.authority)
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return LinkedFolder(tree.toString(), authority, label)
    }

    /** Releases a folder's persisted read grant after the core saved its unlink. */
    fun releaseTree(tree: Uri) {
        try {
            resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            VersoLog.w("BookSource", "releasing URI grant for $tree failed: $e")
        }
    }

    private fun document(treeUri: String, documentId: String): Uri {
        val tree = Uri.parse(treeUri)
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        return DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
    }

    override fun openBook(treeUri: String, documentId: String): Int = try {
        resolver.openFileDescriptor(document(treeUri, documentId), "r")?.use { it.detachFd() } ?: -OsConstants.EIO
    } catch (_: SecurityException) {
        -OsConstants.EACCES
    } catch (_: FileNotFoundException) {
        // Android says the same when the provider itself can't be reached.
        if (reachable(treeUri)) -OsConstants.ENOENT else -OsConstants.ENODEV
    } catch (_: Exception) {
        -OsConstants.EIO
    }

    private fun reachable(treeUri: String): Boolean = try {
        resolver.acquireUnstableContentProviderClient(Uri.parse(treeUri))?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    /** Providers write an unknown date as null, and Java's file API as zero. */
    override fun modifiedMs(treeUri: String, documentId: String): ULong? = try {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        resolver.query(document(treeUri, documentId), columns, null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { ms -> ms > 0 }?.toULong() else null
        }
    } catch (_: Exception) {
        null
    }
}
