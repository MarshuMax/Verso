package app.versoreader.shared.reader

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.ExclusionChange
import app.versoreader.shared.core.ReaderChrome
import app.versoreader.shared.core.ReaderContents
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.core.SearchMatch
import app.versoreader.shared.core.SearchSnapshot
import app.versoreader.shared.settings.SettingIds
import app.versoreader.shared.settings.SettingsViewModel
import app.versoreader.shared.test.FakePageDecoder
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeSharing
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Contents sheet's folds, exclusions and counted labels over the bridge. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderContentsTest {
    private val dispatcher = StandardTestDispatcher()
    private val screen = ReaderScreen(width = 400, height = 600, dpi = 160)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.open(
        core: FakeVersoCore,
        viewModel: ReaderViewModel,
        bookId: String = "book",
    ): FakeReaderSession {
        viewModel.open(bookId, screen)
        advanceUntilIdle()
        return core.reader.value as FakeReaderSession
    }

    private fun treeContents(generation: Long): ReaderContents = ReaderContents(
        generation = generation,
        pending = false,
        entries = listOf(
            ContentsEntry("Part one", 1, 0, "/p/1", parent = null, hasChildren = true, label = "1"),
            ContentsEntry("Chapter 1", 2, 0, "/p/2", parent = 0, hasChildren = false, label = "1"),
            ContentsEntry("Chapter 2", 2, 4, "/p/3", parent = 0, hasChildren = false, label = "5"),
            ContentsEntry("Part two", 1, 8, "/p/4", parent = null, hasChildren = true, label = "9"),
            ContentsEntry("Chapter 3", 2, 8, "/p/5", parent = 3, hasChildren = false, label = "9"),
        ),
    )

    @Test
    fun contentsOpenOnTheCurrentPartAndRowsFoldAndUnfold() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        val session = open(core, viewModel)
        advanceUntilIdle()
        val contents = treeContents(session.layout.value!!.generation)
        session.contents.value = contents
        session.page.value = session.pageAt(4)
        advanceUntilIdle()

        viewModel.openContents()
        assertEquals(setOf(0), viewModel.state.value.contentsExpanded, "the current part opens at first")
        assertEquals(listOf(0, 1, 2, 3), visibleContentsRows(contents.entries, setOf(0)))

        viewModel.toggleContentsGroup(0)
        assertEquals(emptySet(), viewModel.state.value.contentsExpanded, "tapping the part folds it")
        assertEquals(listOf(0, 3), visibleContentsRows(contents.entries, emptySet()))

        viewModel.toggleContentsGroup(0)
        viewModel.toggleContentsGroup(3)
        assertEquals(setOf(0, 3), viewModel.state.value.contentsExpanded)
        assertEquals(listOf(0, 1, 2, 3, 4), visibleContentsRows(contents.entries, setOf(0, 3)))

        viewModel.toggleContentsGroup(1)
        assertEquals(setOf(0, 3), viewModel.state.value.contentsExpanded, "a leaf has nothing to fold")

        // Reopening the sheet unfolds the part the page is in now.
        viewModel.dismissSheet()
        session.page.value = session.pageAt(8)
        advanceUntilIdle()
        viewModel.openContents()
        assertEquals(setOf(3), viewModel.state.value.contentsExpanded)
        assertEquals(1, contentsDepth(contents.entries, 4), "a chapter under a part sits one step in")
        assertEquals(0, contentsDepth(contents.entries, 3), "a part sits at the top level")
        assertTrue(contentsInside(contents.entries, 0, 2))
        assertFalse(contentsInside(contents.entries, 0, 4))

        // A page on a part's own start opens that part at first.
        viewModel.dismissSheet()
        session.page.value = session.pageAt(1)
        advanceUntilIdle()
        viewModel.openContents()
        assertEquals(setOf(0), viewModel.state.value.contentsExpanded, "the part the page sits on opens")

        // A part is muted when nothing under it counts; a chapter when its own page is left out.
        val hiddenPart = contents.copy(
            entries = contents.entries.mapIndexed { i, entry ->
                if (i == 3 || i == 4) entry.copy(counted = false) else entry
            },
        )
        assertFalse(contentsRowCounted(hiddenPart.entries, 3), "Part two has nothing counting under it")
        assertTrue(contentsRowCounted(contents.entries, 3), "a counted chapter keeps its part in")
        val hiddenChapter = contents.copy(
            entries = contents.entries.mapIndexed { i, entry ->
                if (i == 2) entry.copy(counted = false) else entry
            },
        )
        assertFalse(contentsRowCounted(hiddenChapter.entries, 2))
        assertTrue(contentsRowCounted(hiddenChapter.entries, 0), "the part still has a counted chapter")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun refusedAndUnavailableExclusionsAreShownAndSuccessClearsThem() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        val session = open(core, viewModel)
        advanceUntilIdle()
        val contents = treeContents(session.layout.value!!.generation)
        session.contents.value = contents.copy(hideNotesAvailable = true)
        advanceUntilIdle()
        viewModel.openContents()

        session.exclusionResult = ExclusionChange.RefusedLast
        viewModel.setContentsHideNotes(true)
        advanceUntilIdle()
        assertEquals(listOf(true), session.hideNotesCalls)
        assertEquals(ReaderExclusionError.RefusedLast, viewModel.state.value.exclusionError)

        session.exclusionResult = ExclusionChange.Unavailable
        viewModel.setContentsLeftOut(contents.entries[1], true)
        advanceUntilIdle()
        assertEquals(listOf(Triple("/p/2", 2, true)), session.sectionLeftOutCalls)
        assertEquals(ReaderExclusionError.Unavailable, viewModel.state.value.exclusionError)

        session.exclusionResult = ExclusionChange.Changed
        viewModel.setContentsLeftOut(contents.entries[1], true)
        advanceUntilIdle()
        assertNull(viewModel.state.value.exclusionError, "a change that took clears the message")

        session.exclusionResult = ExclusionChange.Unchanged
        viewModel.setContentsLeftOut(contents.entries[1], false)
        advanceUntilIdle()
        assertEquals(Triple("/p/2", 2, false), session.sectionLeftOutCalls.last())
        assertNull(viewModel.state.value.exclusionError)

        session.exclusionResult = ExclusionChange.RefusedLast
        viewModel.setContentsHideNotes(true)
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.exclusionError)
        viewModel.dismissSheet()
        viewModel.openContents()
        assertNull(viewModel.state.value.exclusionError, "closing and reopening the sheet clears it")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theNotesSwitchFollowsMarkedNotesAndFixedPagesHaveNoExclusions() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        val session = open(core, viewModel)
        advanceUntilIdle()
        val contents = treeContents(session.layout.value!!.generation)
        session.contents.value = contents
        advanceUntilIdle()
        viewModel.openContents()

        assertFalse(contentsShowsNotesSwitch(viewModel.state.value.contents, fixed = false))
        assertTrue(contentsOffersExclusions(viewModel.state.value.contents, fixed = false))

        session.contents.value = contents.copy(hideNotesAvailable = true, hideNotes = true)
        advanceUntilIdle()
        assertTrue(contentsShowsNotesSwitch(viewModel.state.value.contents, fixed = false))
        assertTrue(viewModel.state.value.contents!!.hideNotes)

        session.layout.value = session.layout.value!!.copy(fixed = true)
        advanceUntilIdle()
        assertFalse(contentsShowsNotesSwitch(viewModel.state.value.contents, fixed = true))
        assertFalse(contentsOffersExclusions(viewModel.state.value.contents, fixed = true))
        // A fixed page's change is refused by the bridge; the sheet says so if it ever asks.
        session.exclusionResult = ExclusionChange.Unavailable
        viewModel.setContentsLeftOut(contents.entries[1], true)
        advanceUntilIdle()
        assertEquals(ReaderExclusionError.Unavailable, viewModel.state.value.exclusionError)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun pageLayoutPreferencesReachTheOpenBook() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val settings = SettingsViewModel(core)
        val viewModel = ReaderViewModel(
            core, FakePageDecoder(), FakeSharing(), settingsStore = settings.store,
        )
        val session = open(core, viewModel)
        advanceUntilIdle()
        val changesBefore = session.settingsChanges

        settings.onToggle(SettingIds.NotesProgress, true)
        advanceUntilIdle()
        settings.onToggle(SettingIds.SkipHidden, true)
        advanceUntilIdle()
        assertTrue(core.phoneSettings.hideNotes, "the phone default for marked notes is saved")
        assertTrue(core.phoneSettings.skipHidden, "skipping left-out sections is saved")
        assertEquals(true, settings.settings.value?.hideNotes)
        assertEquals(true, viewModel.state.value.settings?.hideNotes)
        assertTrue(session.settingsChanges >= changesBefore + 2, "the open book follows the new defaults")

        settings.onToggle(SettingIds.NotesProgress, false)
        settings.onToggle(SettingIds.SkipHidden, false)
        advanceUntilIdle()
        assertFalse(core.phoneSettings.hideNotes)
        assertFalse(core.phoneSettings.skipHidden)
        assertTrue(session.settingsChanges > changesBefore)
        viewModel.viewModelScope.cancel()
        settings.viewModelScope.cancel()
    }

    @Test
    fun excludedPageLabelsMatchAcrossContentsPageChromeAndSearch() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        val session = open(core, viewModel)
        advanceUntilIdle()
        val generation = session.layout.value!!.generation
        session.contents.value = ReaderContents(
            generation = generation,
            pending = false,
            entries = listOf(
                ContentsEntry("Endnotes", 1, 5, "/p/5", label = "[1]", counted = false, leftOut = true),
            ),
        )
        session.page.value = session.pageAt(5)!!.copy(label = "[1 / 5]", excluded = true)
        session.emit(
            ReaderEvent.Chrome(
                ReaderChrome(
                    generation = generation,
                    title = "Book",
                    authors = "Author",
                    chapter = "Endnotes",
                    page = 5,
                    pages = 10,
                    pageLabel = "[1]",
                    pageTotalLabel = "[1 / 5]",
                    chapterPage = 1,
                    chapterPages = 5,
                    pagesLeftChapter = 4,
                    pagesLeftBook = 4,
                    chapterMinutes = 6,
                    bookMinutes = 6,
                    percent = 100,
                    bookProgress = 10_000,
                    chapterProgress = 2_000,
                    ticks = emptyList(),
                ),
            ),
        )
        viewModel.openSearch()
        session.emit(
            ReaderEvent.Search(
                SearchSnapshot(
                    id = 1,
                    generation = generation,
                    query = "note",
                    matches = listOf(
                        SearchMatch(
                            page = 5,
                            chapter = "Endnotes",
                            before = "see ",
                            matched = "note",
                            after = " one",
                            startPosition = "/p/5",
                            endPosition = "/p/6",
                            label = "[1]",
                            excluded = true,
                        ),
                    ),
                    searching = false,
                    done = true,
                    limited = false,
                    searchedPages = 10,
                    pages = 10,
                    error = null,
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals("[1]", viewModel.state.value.contents!!.entries[0].label)
        assertEquals("[1 / 5]", viewModel.state.value.page?.page?.label)
        assertEquals("[1]", viewModel.state.value.chrome?.pageLabel)
        assertEquals("[1 / 5]", viewModel.state.value.chrome?.pageTotalLabel)
        val match = viewModel.state.value.search?.snapshot?.matches?.single()
        assertEquals("[1]", match?.label)
        assertTrue(match?.excluded == true)
        viewModel.viewModelScope.cancel()
    }
}
