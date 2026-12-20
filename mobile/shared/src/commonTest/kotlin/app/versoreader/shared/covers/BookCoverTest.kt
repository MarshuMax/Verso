package app.versoreader.shared.covers

import app.versoreader.shared.test.FakeVersoCore
import coil3.decode.DataSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BookCoverTest {
    @Test
    fun missingOrBlankTitleUsesTheFirstLetterOrQuestionMark() {
        assertEquals("D", coverPlaceholderInitial("Dune"))
        assertEquals("D", coverPlaceholderInitial("  dune"))
        assertEquals("Ж", coverPlaceholderInitial("Жизнь"))
        assertEquals("?", coverPlaceholderInitial(""))
        assertEquals("?", coverPlaceholderInitial("   "))
    }

    @Test
    fun missingArtworkLoadsAsNullSoThePlaceholderStays() = runTest {
        val loader = CoverLoader(FakeVersoCore())
        assertNull(loader.load("no-such-cover"))
        assertNull(loader.load("no-such-cover", small = true))
    }

    @Test
    fun coversFadeInOnlyForColdLoadsWithMotionEnabled() {
        assertTrue(shouldFadeCover(DataSource.DISK, reducedMotion = false))
        assertTrue(shouldFadeCover(DataSource.MEMORY, reducedMotion = false))
        assertFalse(shouldFadeCover(DataSource.MEMORY_CACHE, reducedMotion = false))
        assertFalse(shouldFadeCover(DataSource.DISK, reducedMotion = true))
        assertFalse(shouldFadeCover(DataSource.MEMORY_CACHE, reducedMotion = true))
    }
}
