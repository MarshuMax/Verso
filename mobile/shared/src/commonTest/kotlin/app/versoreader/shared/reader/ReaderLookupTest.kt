package app.versoreader.shared.reader

import app.versoreader.shared.core.DefinitionPosition
import app.versoreader.shared.core.LookupBaseForms
import app.versoreader.shared.core.LookupDictionary
import app.versoreader.shared.core.LookupEntry
import app.versoreader.shared.core.LookupMatch
import app.versoreader.shared.core.LookupResult
import app.versoreader.shared.core.LookupState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderLookupTest {
    private fun found(
        headword: String,
        matched: String = headword,
        forms: LookupBaseForms? = null,
        dictionary: String = "a",
        complete: Boolean = true,
    ) = LookupResult(
        requestId = 1,
        query = matched,
        state = LookupState.Found,
        complete = complete,
        preparing = null,
        dictionary = LookupDictionary(dictionary, dictionary, forms, listOf(LookupEntry(headword, emptyList()))),
        matches = listOf("a", "b").map { LookupMatch(it, it, matched, listOf(headword)) },
        error = null,
    )

    @Test
    fun theTitleNamesTheEntryAndTheFormItWasFoundBy() {
        val stem = LookupBaseForms("went", 1, parts = false)
        val parts = LookupBaseForms("haustür", 2, parts = true)
        for ((query, result, title) in listOf(
            Triple("went", null, "went" to null),
            Triple("went", found("go", "went", stem), "go" to "went"),
            Triple("gave", found("give up", "gave up", stem), "give up" to "gave up"),
            Triple("mercury", found("Mercury", "mercury"), "Mercury" to null),
            Triple("haustür", found("Haus", "haustür", parts), "haustür" to null),
        )) {
            assertEquals(title, lookupTitle(query, result), query)
        }
    }

    @Test
    fun theCardTakesTheRoomierSideUnlessOneIsChosen() {
        fun place(position: DefinitionPosition, top: Int, bottom: Int) = lookupPlace(position, top, bottom, 1000, 250)
        val automatic = DefinitionPosition.Automatic
        assertEquals(LookupPlace(above = false, maxHeight = 600), place(automatic, 100, 140))
        assertEquals(LookupPlace(above = true, maxHeight = 520), place(automatic, 520, 560), "stops at the selection")
        assertEquals(LookupPlace(above = false, maxHeight = 440), place(DefinitionPosition.Below, 520, 560))
        assertEquals(LookupPlace(above = true, maxHeight = 300), place(DefinitionPosition.Above, 300, 340))
        assertEquals(LookupPlace(above = false, maxHeight = 600), place(DefinitionPosition.Above, 100, 140), "no room above")
        assertEquals(LookupPlace(above = false, maxHeight = 250), place(automatic, 0, 1000), "a whole page selected")
    }

    @Test
    fun aDefinitionStaysUntilABetterAnswerIsIn() {
        val shown = LookupVisit("cat", result = found("cat"))
        assertFalse(shown.accepts(found("cat", complete = false)))
        assertTrue(shown.accepts(found("cat")))
        val picked = shown.copy(dictionaryId = "b")
        assertFalse(picked.accepts(found("cat")), "the picked dictionary's own entry is on its way")
        assertTrue(picked.accepts(found("cat", dictionary = "b")))
        assertTrue(picked.accepts(found("cat").copy(matches = emptyList())), "it no longer has the word")
        assertTrue(picked.accepts(found("cat").copy(state = LookupState.Error, dictionary = null)))
    }

    @Test
    fun theHistoryIsBoundedAndKeepsTheSelectedText() {
        var lookup = ReaderLookupUi(listOf(LookupVisit("start")))
        repeat(MAX_LOOKUP_VISITS + 5) { lookup = lookup.visit("word $it") }
        assertEquals(MAX_LOOKUP_VISITS, lookup.visits.size)
        assertEquals("start", lookup.restored().query)
        assertEquals(lookup.visits, lookup.visit(" WORD  ${MAX_LOOKUP_VISITS + 4}").visits, "the same word adds nothing")
    }
}
