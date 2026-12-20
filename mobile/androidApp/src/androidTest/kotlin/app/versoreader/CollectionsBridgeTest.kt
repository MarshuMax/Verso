package app.versoreader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.versoreader.shared.core.AndroidVersoCore
import app.versoreader.shared.core.CollectionAction
import app.versoreader.shared.core.CollectionSummary
import app.versoreader.shared.core.LibraryEvent
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Collection edits, queries, Undo and persistence cross the real Android bridge. */
@RunWith(AndroidJUnit4::class)
class CollectionsBridgeTest {
    private fun core(root: File, context: Context) = AndroidVersoCore(
        filesDir = File(root, "files").absolutePath,
        cacheDir = File(root, "cache").absolutePath,
        assets = context.assets,
        engineMarker = "collections-bridge-test",
    )

    @Test
    fun collectionEditsUndoAndQueriesReachRustAndSurviveRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.cacheDir, "collections-bridge-${System.nanoTime()}")
        var first = core(root, context)
        try {
            runBlocking {
                withTimeout(15_000) { first.librarySnapshot.filterNotNull().first() }
                coroutineScope {
                    val created = async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeout(15_000) {
                            first.libraryEvents.filterIsInstance<LibraryEvent.CollectionEdited>().first()
                        }
                    }
                    val request = first.createCollection("  Favorites  ", emptyList()) ?: error("create request")
                    val event = created.await()
                    assertEquals(request, event.requestId)
                    assertNull(event.error)
                    assertEquals(CollectionAction.Create, event.change?.action)
                    assertEquals("Favorites", event.change?.name)
                    val id = event.change!!.id

                    val renamed = async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeout(15_000) {
                            first.libraryEvents.filterIsInstance<LibraryEvent.CollectionEdited>().first()
                        }
                    }
                    val renameRequest = first.renameCollection(id, "Stories") ?: error("rename request")
                    val renameEvent = renamed.await()
                    assertEquals(CollectionAction.Rename, renameEvent.change?.action)
                    assertEquals("Stories", renameEvent.change?.name)

                    val undone = async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeout(15_000) {
                            first.libraryEvents.filterIsInstance<LibraryEvent.CollectionUndo>().first()
                        }
                    }
                    val undoRequest = first.undoCollectionAction(renameRequest) ?: error("undo request")
                    val undoEvent = undone.await()
                    assertEquals(undoRequest, undoEvent.requestId)
                    assertNull(undoEvent.error)
                    assertEquals(CollectionAction.Undo, undoEvent.change?.action)
                    assertEquals("Favorites", undoEvent.change?.collections?.firstOrNull()?.name)

                    assertEquals(emptyList<String>(), first.collectionsHolding(emptyList()))
                    val listed = first.collections() ?: error("collection list")
                    assertEquals(listOf("Favorites"), listed.map(CollectionSummary::name))
                    assertEquals(0, listed.single().availableCount)
                }
            }
        } finally {
            first.close()
        }
        // A new core on the same folders reads the saved collection after restart.
        val second = core(root, context)
        try {
            runBlocking {
                withTimeout(15_000) { second.librarySnapshot.filterNotNull().first() }
                val listed = second.collections() ?: error("collection list after restart")
                assertEquals(listOf("Favorites"), listed.map(CollectionSummary::name))
            }
        } finally {
            second.close()
            root.deleteRecursively()
        }
    }
}
