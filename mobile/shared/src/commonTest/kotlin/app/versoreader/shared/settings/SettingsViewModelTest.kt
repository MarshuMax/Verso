package app.versoreader.shared.settings

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.Destination
import app.versoreader.shared.Tab
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.core.Theme
import app.versoreader.shared.destination
import app.versoreader.shared.reader.ReaderSheet
import app.versoreader.shared.settingsScrollKey
import app.versoreader.shared.reader.ReaderViewModel
import app.versoreader.shared.test.FakePageDecoder
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeSharing
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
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

    @Test
    fun sheetAndPageShareSettingsWithoutLosingRapidEdits() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val settings = SettingsViewModel(core)
        val reader = ReaderViewModel(
            core, FakePageDecoder(), FakeSharing(), settingsStore = settings.store,
        )
        reader.open("book", screen)
        advanceUntilIdle()
        val session = core.reader.value as FakeReaderSession
        assertNotNull(settings.settings.value)
        assertEquals(settings.settings.value, reader.state.value.settings)

        // A change in the reader's quick sheet shows on the Settings page data.
        reader.setTheme(Theme.Dark)
        advanceUntilIdle()
        assertEquals(Theme.Dark, settings.settings.value?.theme)
        assertEquals(Theme.Dark, reader.state.value.settings?.theme)
        val text = settingsPage(SettingsPage.Text, settings.settings.value, settings.fonts.value)
        val paper = text.rows.filterIsInstance<SettingChoice>().first { it.id == SettingIds.Paper }
        assertEquals("dark", paper.selected)
        val size = text.rows.filterIsInstance<SettingStepper>().first { it.id == SettingIds.TextSize }
        assertEquals(SettingKind.Stepper, size.kind)
        assertEquals(10, size.value)

        // A change on a Settings page shows in the quick sheet's model.
        settings.onRange(SettingIds.TextSize, 14)
        settings.onChoice(SettingIds.Typeface, "Noto Serif")
        advanceUntilIdle()
        assertEquals(14f, core.phoneSettings.typography.sizePt)
        assertEquals("Noto Serif", core.phoneSettings.typography.font)
        assertEquals(14f, reader.state.value.settings?.typography?.sizePt)
        assertEquals("Noto Serif", reader.state.value.settings?.typography?.font)
        val updated = settingsPage(SettingsPage.Reading, settings.settings.value)
        val summary = updated.rows.filterIsInstance<SettingPageRow>().first { it.id == SettingsPage.Text.id }
        assertEquals(
            SettingText.Key("settings-reading-text-value", mapOf("font" to "Noto Serif", "size" to "14")),
            summary.value,
        )

        // Rapid edits from both screens serialize and keep every field.
        val before = core.settingsUpdates.size
        val changesBefore = session.settingsChanges
        reader.setFontSize(16f)
        settings.setTheme(Theme.Sepia)
        reader.setLineSpacing(150)
        settings.onRange(SettingIds.Margins, 8)
        advanceUntilIdle()
        assertEquals(16f, core.phoneSettings.typography.sizePt)
        assertEquals(Theme.Sepia, core.phoneSettings.theme)
        assertEquals(150, core.phoneSettings.typography.lineSpacing)
        assertEquals(8, core.phoneSettings.pageLayout.marginsSides)
        assertEquals("Noto Serif", core.phoneSettings.typography.font)
        assertEquals("en", core.phoneSettings.language)
        assertEquals(before + 4, core.settingsUpdates.size)
        assertTrue(session.settingsChanges > changesBefore, "the live book relayouts for the saved changes")

        reader.viewModelScope.cancel()
        settings.viewModelScope.cancel()
    }

    @Test
    fun backReturnsToHomeOrTheBookPageSkippingTheQuickSheet() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val settings = SettingsViewModel(core)
        fun top(reader: Boolean = false, dictionaries: Boolean = false, page: SettingsPage? = settings.state.value.page) =
            destination(
                Tab.Home, group = false, search = false, stats = false, details = false,
                reader = reader, dictionaries = dictionaries, settings = page,
            )

        // From Home: Settings → Reading → Back → Settings → Back → Home.
        settings.openRoot()
        assertEquals(Destination.Settings, top())
        assertEquals(SettingsPage.Root, settings.state.value.page)
        assertEquals(1, settings.state.value.depth)
        settings.openPage(SettingsPage.Reading)
        assertEquals(Destination.Settings, top())
        assertEquals(SettingsPage.Reading, settings.state.value.page)
        assertEquals(2, settings.state.value.depth)
        assertEquals(listOf(SettingsPage.Root, SettingsPage.Reading), settings.state.value.path)
        settings.back()
        assertEquals(Destination.Settings, top())
        assertEquals(SettingsPage.Root, settings.state.value.page)
        assertEquals(1, settings.state.value.depth)
        assertEquals(listOf(SettingsPage.Root), settings.state.value.path)
        settings.back()
        assertNull(settings.state.value.page)
        assertEquals(0, settings.state.value.depth)
        assertEquals(Destination.Home, top())

        // From the reader: All reading settings opens Reading directly over the live book.
        val reader = ReaderViewModel(
            core, FakePageDecoder(), FakeSharing(), settingsStore = settings.store,
        )
        reader.open("book", screen)
        advanceUntilIdle()
        val session = core.reader.value as FakeReaderSession
        reader.openSettingsSheet()
        advanceUntilIdle()
        assertEquals(ReaderSheet.Settings, reader.state.value.sheet)

        reader.dismissSheet()
        settings.openReading()
        advanceUntilIdle()
        assertEquals(SettingsPage.Reading, settings.state.value.page)
        assertEquals(1, settings.state.value.depth, "Reading opened from the reader is its own first page")
        assertNull(reader.state.value.sheet, "the quick sheet is skipped when All reading settings opens")
        assertEquals(Destination.Settings, top(reader = reader.state.value.visible))
        reader.setAppScreenCovered(top(reader = true).isSettings)
        assertEquals(listOf(true), session.covered, "the live reader is covered by Settings")
        assertTrue(reader.state.value.visible)

        // Back returns to the book page, not the quick sheet.
        settings.back()
        assertNull(settings.state.value.page)
        assertEquals(0, settings.state.value.depth)
        assertEquals(Destination.Reader, top(reader = reader.state.value.visible))
        reader.setAppScreenCovered(top(reader = true).isSettings)
        assertEquals(listOf(true), session.covered, "the reader's controls cover the page until dismissed")
        assertNull(reader.state.value.sheet)
        assertTrue(reader.state.value.visible)
        assertFalse(session.closed)
        reader.toggleBars()
        assertEquals(listOf(true, false), session.covered)

        // Dictionaries sits over Settings, and Back returns to Settings.
        settings.openRoot()
        assertEquals(Destination.Settings, top())
        assertEquals(SettingsPage.Root, settings.state.value.page)
        assertEquals(Destination.Dictionaries, top(dictionaries = true))
        settings.close()
        assertNull(settings.state.value.page)
        assertEquals(0, settings.state.value.depth)

        reader.viewModelScope.cancel()
        settings.viewModelScope.cancel()
    }

    @Test
    fun searchStaysInPathAndBackRestoresQueryScrollKeyAndOrigin() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val settings = SettingsViewModel(core)
        settings.openRoot()
        advanceUntilIdle()

        // Search pushes over the root page and takes a focus request.
        settings.openSearch()
        assertEquals(listOf(SettingsPage.Root, SettingsPage.Search), settings.state.value.path)
        assertEquals(SettingsPage.Search, settings.state.value.page)
        assertTrue(settings.state.value.searchFocusToken > 0L)
        val searchKey = settingsScrollKey(SettingsPage.Search, 2)
        val rootScrollKey = settingsScrollKey(SettingsPage.Root, 1)
        assertEquals(listOf(rootScrollKey, searchKey), settings.state.value.path.mapIndexed { index, page ->
            settingsScrollKey(page, index + 1)
        })
        settings.setSearchQuery("night")
        assertEquals("night", settings.state.value.searchQuery)

        // Opening a result pushes its page, keeping Search and its scroll key beneath it.
        settings.openResult(SettingsTarget.Page(SettingsPage.Text), SettingIds.Paper)
        assertEquals(
            listOf(SettingsPage.Root, SettingsPage.Search, SettingsPage.Text),
            settings.state.value.path,
        )
        assertEquals("night", settings.state.value.searchQuery, "the query stays while a result is open")
        val mark = assertNotNull(settings.state.value.mark)
        assertEquals(SettingsMark(SettingsPage.Text, 3, SettingIds.Paper, mark.token), mark)
        val resultKeys = settings.state.value.path.mapIndexed { index, page -> settingsScrollKey(page, index + 1) }
        assertTrue(searchKey in resultKeys, "Search keeps its saved scroll under the result page")

        // Back from the result returns to Search with the same query and scroll key.
        settings.back()
        assertEquals(listOf(SettingsPage.Root, SettingsPage.Search), settings.state.value.path)
        assertEquals("night", settings.state.value.searchQuery)
        assertNull(settings.state.value.mark, "the tint doesn't replay on Back")
        assertEquals(searchKey, settings.state.value.path.mapIndexed { index, page ->
            settingsScrollKey(page, index + 1)
        }.last())

        // Back from Search returns to the page it was opened from and clears the query.
        settings.back()
        assertEquals(listOf(SettingsPage.Root), settings.state.value.path)
        assertEquals("", settings.state.value.searchQuery)
        assertEquals(listOf(rootScrollKey), settings.state.value.path.mapIndexed { index, page ->
            settingsScrollKey(page, index + 1)
        })

        // A new search starts empty with a fresh focus request; closing it returns to its origin.
        settings.openSearch()
        val firstFocus = settings.state.value.searchFocusToken
        settings.setSearchQuery("paper")
        settings.openResult(SettingsTarget.Page(SettingsPage.Text), SettingIds.TextSize)
        val firstMark = assertNotNull(settings.state.value.mark)
        settings.back()
        assertEquals("paper", settings.state.value.searchQuery)
        settings.openResult(SettingsTarget.Dictionaries)
        assertEquals(
            listOf(SettingsPage.Root, SettingsPage.Search),
            settings.state.value.path,
            "Dictionaries is opened by its screen, not pushed into the Settings path",
        )
        settings.back()
        assertEquals(listOf(SettingsPage.Root), settings.state.value.path)

        // Opened from the reader: origin keeps reader and fixed-page facts, retained across pages.
        settings.openReading(fixed = true)
        assertEquals(SettingsOrigin(fromReader = true, fixedPage = true), settings.state.value.origin)
        settings.openSearch()
        assertTrue(settings.state.value.searchFocusToken > firstFocus)
        settings.setSearchQuery("lora")
        settings.openResult(SettingsTarget.Page(SettingsPage.Text), SettingIds.Typeface)
        val secondMark = assertNotNull(settings.state.value.mark)
        assertTrue(secondMark.token > firstMark.token)
        settings.finishMark(secondMark)
        assertNull(settings.state.value.mark)
        settings.back()
        assertEquals(listOf(SettingsPage.Reading, SettingsPage.Search), settings.state.value.path)
        assertEquals("lora", settings.state.value.searchQuery)
        settings.back()
        assertEquals(listOf(SettingsPage.Reading), settings.state.value.path)
        assertEquals(SettingsOrigin(fromReader = true, fixedPage = true), settings.state.value.origin)
        settings.back()
        assertNull(settings.state.value.page)
        assertEquals(SettingsOrigin(), settings.state.value.origin)

        // Opened from the app resets reader context.
        settings.openReading(fixed = true)
        settings.openRoot()
        assertEquals(SettingsOrigin(), settings.state.value.origin)
    }

    @Test
    fun repeatedStepperTapsWhileASaveIsInFlightKeepEveryStep() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val settings = SettingsViewModel(core)
        val reader = ReaderViewModel(
            core, FakePageDecoder(), FakeSharing(), settingsStore = settings.store,
        )
        reader.open("book", screen)
        advanceUntilIdle()
        val before = core.phoneSettings.typography.sizePt
        val gate = CompletableDeferred<Unit>()
        core.settingsUpdateGate = gate

        // The first tap holds the save's lock; the second is a delta applied to
        // the first tap's result, not an absolute value computed from the old UI state.
        settings.onStep(SettingIds.TextSize, 1)
        reader.stepFontSize(1)
        runCurrent()
        assertEquals(1, core.settingsUpdates.size)
        gate.complete(Unit)
        core.settingsUpdateGate = null
        advanceUntilIdle()

        assertEquals(before + 2f, core.phoneSettings.typography.sizePt)
        assertEquals(before + 2f, settings.settings.value?.typography?.sizePt)
        assertEquals(before + 2f, reader.state.value.settings?.typography?.sizePt)

        reader.viewModelScope.cancel()
        settings.viewModelScope.cancel()
    }
}
