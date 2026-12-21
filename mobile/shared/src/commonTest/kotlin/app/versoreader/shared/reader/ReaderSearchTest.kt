package app.versoreader.shared.reader

import app.versoreader.shared.core.SearchHitMark
import app.versoreader.shared.core.SelectionRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderSearchTest {
    private fun mark(vararg rects: SelectionRect) =
        SearchHitMark(searchId = 1, index = 0, generation = 1, page = 0, part = 0, rects = rects.toList())

    @Test
    fun theSlimSearchBarMovesDownWhenTheMatchWouldSitUnderItAtTheTop() {
        val barHeight = 100f
        assertTrue(markUnderTopBar(mark(SelectionRect(10, 20, 80, 30)), barHeight))
        assertTrue(
            markUnderTopBar(
                mark(SelectionRect(10, 300, 80, 30), SelectionRect(10, 60, 80, 30)),
                barHeight,
            ),
            "any line of the opened match under the bar moves it",
        )
        assertFalse(markUnderTopBar(mark(SelectionRect(10, 160, 80, 30)), barHeight))
        assertFalse(markUnderTopBar(null, barHeight))
    }

    @Test
    fun aSearchFromSelectionDropsThePunctuationAroundTheQuote() {
        assertEquals("gull", searchQueryForSelection("“gull”"))
        assertEquals("A gull", searchQueryForSelection("“A gull.”"))
        assertEquals("the sea", searchQueryForSelection("  the sea, "))
        assertEquals("Mercury", searchQueryForSelection("(Mercury)"))
        assertEquals("…", searchQueryForSelection("…"), "a quote with nothing to search keeps its text")
    }
}
