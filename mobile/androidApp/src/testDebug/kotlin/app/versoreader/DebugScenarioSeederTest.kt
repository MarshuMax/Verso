package app.versoreader

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies deterministic scenario seeding, repeatable reset, and user-data isolation. */
class DebugScenarioSeederTest {
    private val fixturesDir = File("src/debug/assets/debug-fixtures")

    @Test
    fun repeatableResetRestoresCleanStateWithoutTouchingUserData() {
        val tempRoot = Files.createTempDirectory("verso-debug-seeder-test").toFile()
        try {
            val userFiles = File(tempRoot, "user-files").apply { mkdirs() }
            val userCache = File(tempRoot, "user-cache").apply { mkdirs() }
            val userBook = File(userFiles, "books/my-book.epub").apply {
                parentFile?.mkdirs()
                writeText("user-book-bytes")
            }
            val userState = File(userFiles, "verso/settings.json").apply {
                parentFile?.mkdirs()
                writeText("""{"language":"en"}""")
            }
            val userCacheFile = File(userCache, "cache.bin").apply { writeText("cached") }

            val scenarioRoot = File(tempRoot, "no-backup/verso-debug/scenarios/home")
            val seeder = DebugScenarioSeeder(
                assetOpener = { asset -> File(fixturesDir, asset).inputStream() },
                scenarioRoot = scenarioRoot,
            )

            val firstIds = seeder.seed(DebugScenario.Home)
            assertEquals(4, firstIds.size)
            val firstSnapshot = snapshotTree(scenarioRoot)

            // Dirty the isolated scenario directory as a user or test session would.
            File(scenarioRoot, "files/books/extra.epub").writeText("stray")
            File(scenarioRoot, "files/verso/books/${firstIds.first()}.json").writeText("""{"progress":9999}""")
            File(scenarioRoot, "files/books/Fiction/the-waves.epub").delete()

            val secondIds = seeder.seed(DebugScenario.Home)
            assertEquals(firstIds, secondIds)
            val secondSnapshot = snapshotTree(scenarioRoot)

            assertEquals(firstSnapshot.keys, secondSnapshot.keys)
            for ((path, bytes) in firstSnapshot) {
                assertArrayEquals("reset file $path differs", bytes, secondSnapshot[path])
            }
            assertFalse(File(scenarioRoot, "files/books/extra.epub").exists())

            // User directories remain completely untouched.
            assertEquals("user-book-bytes", userBook.readText())
            assertEquals("""{"language":"en"}""", userState.readText())
            assertEquals("cached", userCacheFile.readText())
            assertEquals(setOf("books/my-book.epub", "verso/settings.json"), snapshotTree(userFiles).keys)
            assertEquals(setOf("cache.bin"), snapshotTree(userCache).keys)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun scenarioAliasesAndBookCountsAreDeterministic() {
        assertEquals(DebugScenario.Home, parseScenario("home"))
        assertEquals(DebugScenario.Home, parseScenario("default"))
        assertEquals(DebugScenario.Empty, parseScenario("empty"))
        assertEquals(DebugScenario.Single, parseScenario("single"))
        assertEquals(DebugScenario.FirstLaunch, parseScenario("first-launch"))
        assertEquals(DebugScenario.Notes, parseScenario("notes"))
        assertNull(parseScenario("unknown"))
        assertTrue(DebugHarness.isScenarioControlAvailable)

        val tempRoot = Files.createTempDirectory("verso-debug-scenarios-test").toFile()
        try {
            val emptyRoot = File(tempRoot, "empty")
            val emptyIds = DebugScenarioSeeder(
                assetOpener = { asset -> File(fixturesDir, asset).inputStream() },
                scenarioRoot = emptyRoot,
            ).seed(DebugScenario.Empty)
            assertTrue(emptyIds.isEmpty())

            val singleRoot = File(tempRoot, "single")
            val singleIds = DebugScenarioSeeder(
                assetOpener = { asset -> File(fixturesDir, asset).inputStream() },
                scenarioRoot = singleRoot,
            ).seed(DebugScenario.Single)
            assertEquals(1, singleIds.size)

            // Notes seeds the same four books plus their saved passages, one deleted book's too.
            val notesRoot = File(tempRoot, "notes")
            val notesIds = DebugScenarioSeeder(
                assetOpener = { asset -> File(fixturesDir, asset).inputStream() },
                scenarioRoot = notesRoot,
            ).seed(DebugScenario.Notes)
            assertEquals(4, notesIds.size)
            val annotations = File(notesRoot, "files/verso/annotations")
            assertTrue(File(annotations, "book-${notesIds.first()}.json").isFile)
            assertTrue(File(annotations, "waves-2.json").isFile)
            assertTrue(File(annotations, "book-persuasion-removed.json").isFile)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private fun snapshotTree(root: File): Map<String, ByteArray> =
        root.walkTopDown()
            .filter { it.isFile }
            .associate { file -> file.relativeTo(root).invariantSeparatorsPath to file.readBytes() }
}
