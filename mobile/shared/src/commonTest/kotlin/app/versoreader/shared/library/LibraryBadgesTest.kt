package app.versoreader.shared.library

import app.versoreader.shared.core.BookItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LibraryBadgesTest {
    @Test
    fun largeTextLeavesOneBookFewerInARow() {
        assertEquals(listOf(3, 3, 2), listOf(1f, 1.3f, 2f).map { booksAcross(wide = false, fontScale = it) })
        assertEquals(listOf(4, 3), listOf(1f, 2f).map { booksAcross(wide = true, fontScale = it) })
    }

    private fun book(format: String, series: String = "", seriesNumber: String = "") = BookItem(
        id = "book",
        title = "Title",
        authors = "Author",
        series = series,
        seriesIndex = seriesNumber,
        seriesNumber = seriesNumber,
        format = format,
        coverKey = null,
        available = true,
    )

    @Test
    fun formatBadgesSkipEpubAndFollowTheSetting() {
        assertNull(bookFormatBadge(book("EPUB"), enabled = true))
        assertNull(bookFormatBadge(book("epub"), enabled = true))
        assertEquals("PDF", bookFormatBadge(book("PDF"), enabled = true))
        assertEquals("FB2", bookFormatBadge(book("FB2"), enabled = true))
        assertNull(bookFormatBadge(book("PDF"), enabled = false))
    }

    @Test
    fun seriesBadgesUseOnlyMetadataNumbersAndFollowTheSetting() {
        assertEquals("2", bookSeriesBadge(book("EPUB", series = "Dune", seriesNumber = "2"), enabled = true))
        assertNull(bookSeriesBadge(book("EPUB", series = "Dune", seriesNumber = ""), enabled = true))
        assertNull(bookSeriesBadge(book("EPUB", series = "", seriesNumber = "2"), enabled = true))
        assertNull(bookSeriesBadge(book("EPUB", series = "Dune", seriesNumber = "2"), enabled = false))
    }
}
