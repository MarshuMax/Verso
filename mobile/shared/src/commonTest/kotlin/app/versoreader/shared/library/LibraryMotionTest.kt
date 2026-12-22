package app.versoreader.shared.library

import app.versoreader.shared.core.BookItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryMotionTest {
    @Test
    fun reducedMotionSnapsSortPlacementLayoutChangeAndScrollBack() {
        assertTrue(libraryMotionMillis(reducedMotion = false) > 0)
        assertEquals(0, libraryMotionMillis(reducedMotion = true))
    }

    /** Four 100 px tabs with 4 px gaps in a 250 px row: 162 px of scroll. */
    private val tabs = List(4) { TabBounds(it * 104f, 100f) }

    private fun scrollFor(index: Int, scroll: Int, viewport: Int = 250) =
        tabScrollTarget(tabs, index, viewport, scroll, peek = 30f, maxScroll = 412 - viewport)

    @Test
    fun theTabRowScrollsOnlyForAHiddenTabAndOnlyPastItToTheNext() {
        // Fully visible, at either end of the row.
        assertEquals(null, scrollFor(0, scroll = 0))
        assertEquals(null, scrollFor(1, scroll = 0))
        assertEquals(null, scrollFor(2, scroll = 108))
        // Cut off at the end: it and 30 px of the next.
        assertEquals(92, scrollFor(2, scroll = 0))
        assertEquals(162, scrollFor(3, scroll = 0))
        // Cut off at the start: 30 px of the one before.
        assertEquals(70, scrollFor(1, scroll = 162))
        assertEquals(0, scrollFor(0, scroll = 162))
        // No room for the peek: the tab's own start stays in.
        assertEquals(208, scrollFor(2, scroll = 0, viewport = 90))
    }

    @Test
    fun theHighlightTravelsBetweenTabsAndTurnsBackFromWhereItIs() {
        val uneven = listOf(TabBounds(0f, 100f), TabBounds(104f, 60f), TabBounds(168f, 80f))
        // Out to halfway, then back: each place depends only on the pager's.
        for ((position, expected) in listOf(
            0f to TabBounds(0f, 100f),
            0.5f to TabBounds(52f, 80f),
            0.25f to TabBounds(26f, 90f),
            2f to TabBounds(168f, 80f),
        )) {
            assertEquals(expected, tabHighlight(uneven, position), "at $position")
        }
        // Right to left the chips are placed from the right, and the highlight goes with them.
        val mirrored = listOf(TabBounds(148f, 100f), TabBounds(84f, 60f))
        assertEquals(TabBounds(116f, 80f), tabHighlight(mirrored, 0.5f))
    }

    @Test
    fun theHighlightSlidesOnlyOverATabJumpAndNeverWithReducedMotion() {
        assertTrue(highlightSnaps(shown = 1f, position = 1.4f, reduced = false))
        assertFalse(highlightSnaps(shown = 0f, position = 4f, reduced = false))
        // Turned back halfway through a slide: it still has a way to go.
        assertFalse(highlightSnaps(shown = 2.5f, position = 0f, reduced = false))
        assertTrue(highlightSnaps(shown = 0f, position = 4f, reduced = true))
    }

    @Test
    fun searchSwapsWhenItOpensAndWhenResultsComeOrGoNotOnEachLetter() {
        val book = BookItem("1", "Emma", "Austen", "", "", "", "EPUB", coverKey = null, available = true)
        val listing = LibraryUiState(books = emptyList())
        assertEquals(LibrarySurface.Browse, librarySurface(listing))
        assertEquals(LibrarySurface.SearchLoading, librarySurface(LibraryUiState(searchActive = true)))
        assertEquals(LibrarySurface.SearchEmpty, librarySurface(listing.copy(searchActive = true, query = "a")))
        assertEquals(LibrarySurface.SearchEmpty, librarySurface(listing.copy(searchActive = true, query = "ab")))
        val found = listing.copy(books = listOf(book), searchActive = true)
        assertEquals(LibrarySurface.SearchResults, librarySurface(found))
        assertEquals(LibrarySurface.SearchResults, librarySurface(found.copy(query = "e")))
    }
}
