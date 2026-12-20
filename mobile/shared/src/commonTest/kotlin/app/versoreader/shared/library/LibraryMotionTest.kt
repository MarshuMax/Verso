package app.versoreader.shared.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryMotionTest {
    @Test
    fun reducedMotionSnapsSortPlacementLayoutCrossfadeAndScrollBack() {
        assertTrue(libraryMotionMillis(reducedMotion = false) > 0)
        assertEquals(0, libraryMotionMillis(reducedMotion = true))
    }
}
