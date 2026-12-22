package app.versoreader.shared.reader

import app.versoreader.shared.core.OnlineError
import app.versoreader.shared.core.OnlineEvent
import app.versoreader.shared.core.OnlineTool
import app.versoreader.shared.core.OnlineTranslation
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.core.TranslationProvider
import app.versoreader.shared.core.TranslationResult
import app.versoreader.shared.test.FakeOnlineLookups.Translation
import app.versoreader.shared.test.FakePageDecoder
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeSharing
import app.versoreader.shared.test.FakeVersoCore
import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderTranslationTest {
    private val dispatcher = StandardTestDispatcher()
    private val core = FakeVersoCore()
    private lateinit var viewModel: ReaderViewModel
    private lateinit var session: FakeReaderSession

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val online get() = core.online

    private val tool get() = viewModel.translation.value!!

    private fun TestScope.openCard(text: String) {
        viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        viewModel.open("book", ReaderScreen(400, 600, 160))
        advanceUntilIdle()
        session = core.reader.value as FakeReaderSession
        select(text)
    }

    private fun TestScope.select(text: String) {
        session.showSelection(testSelection(text))
        advanceUntilIdle()
        viewModel.lookupSelection()
        advanceUntilIdle()
    }

    private fun TestScope.openTranslation() {
        viewModel.openTranslation("fr")
        advanceUntilIdle()
    }

    private fun TestScope.translate() {
        viewModel.translate()
        advanceUntilIdle()
    }

    private suspend fun TestScope.answer(id: Long, result: TranslationResult) {
        online.events.emit(OnlineEvent.Translation(id, result))
        advanceUntilIdle()
    }

    private fun done(text: String) = TranslationResult.Done(
        OnlineTranslation(text, "en", false, TranslationProvider.Google, null),
    )

    private fun failed(error: OnlineError) = TranslationResult.Failed(error, retryable = false)

    @Test
    fun nothingIsSentOnOpeningAndAChangedTextGoesThroughTheToolsAndBack() = runTest(dispatcher) {
        openCard("boats")
        viewModel.lookupText("boat")
        advanceUntilIdle()
        openTranslation()
        assertEquals("boat", tool.text)
        viewModel.editTranslation("ship")
        viewModel.closeTranslation()
        advanceUntilIdle()

        viewModel.openWikipedia()
        advanceUntilIdle()
        assertEquals(listOf("ship" to "en"), online.searches)
        viewModel.closeWikipedia()
        openTranslation()
        assertEquals("ship", tool.text)

        viewModel.restoreTranslationText()
        assertEquals("boats", tool.text)
        viewModel.lookupBack()
        advanceUntilIdle()
        assertNull(viewModel.translation.value)
        assertEquals("boats", viewModel.state.value.lookup?.query)
        assertEquals("boats", viewModel.annotations.value.selection?.text)
        assertEquals(emptyList(), online.translations)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theTargetIsSavedAndTheSourceHoldsForThisSelectionOnly() = runTest(dispatcher) {
        openCard("boats")
        openTranslation()
        assertEquals("fr", tool.target, "the app's language until one is chosen")
        assertNull(core.phoneSettings?.translateLanguage)
        viewModel.chooseTranslationSource("fr")
        viewModel.chooseTranslationTarget("en")
        advanceUntilIdle()
        assertEquals(emptyList(), online.translations, "choosing before asking sends nothing")
        translate()
        viewModel.chooseTranslationProvider(TranslationProvider.DeepL)
        advanceUntilIdle()
        assertEquals(
            listOf(TranslationProvider.Google, TranslationProvider.DeepL),
            online.translations.map { it.provider },
        )
        viewModel.editTranslation("boat")
        viewModel.chooseTranslationProvider(TranslationProvider.Google)
        advanceUntilIdle()
        assertEquals(2, online.translations.size, "a text still being written isn't sent")

        viewModel.closeTranslation()
        openTranslation()
        assertEquals("fr", tool.source)
        viewModel.dismissLookup()
        select("tide")
        openTranslation()
        assertNull(tool.source)
        assertEquals("en", tool.target)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun onlyTheNewestRequestIsAnsweredAndNoneAfterClosing() = runTest(dispatcher) {
        openCard("boats")
        openTranslation()
        translate()
        viewModel.chooseTranslationSource("en")
        advanceUntilIdle()
        answer(1, done("old"))
        assertNull(tool.asked?.result)
        answer(2, done("bateaux"))
        assertEquals(done("bateaux"), tool.asked?.result)

        viewModel.dismissLookup()
        advanceUntilIdle()
        answer(2, done("bateaux"))
        assertNull(viewModel.translation.value)
        assertEquals(listOf(OnlineTool.Translation), online.cancelled)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aRemovedKeyTakesItsRefusalWithItAndRetryAsksAgain() = runTest(dispatcher) {
        core.setDeepLKey("key:fx")
        openCard("boats")
        openTranslation()
        assertEquals(true, tool.hasKey)
        translate()
        answer(1, failed(OnlineError.KeyRejected))
        core.removeDeepLKey()
        advanceUntilIdle()
        assertEquals(false, tool.hasKey)
        assertNull(tool.asked)

        translate()
        answer(2, TranslationResult.Failed(OnlineError.Offline, retryable = true))
        viewModel.retryTranslation()
        advanceUntilIdle()
        answer(3, done("bateaux"))
        assertEquals(3, online.translations.size)
        assertEquals(done("bateaux"), tool.asked?.result)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aLongTextIsShortenedOnlyWhenChosen() = runTest(dispatcher) {
        openCard("a passage. and more of it")
        online.shortened = "a passage."
        openTranslation()
        translate()
        answer(1, failed(OnlineError.TooLong(4001, 4000)))
        assertEquals("a passage.", tool.asked?.shortened)
        assertEquals(1, online.translations.size)

        viewModel.translateShortened()
        advanceUntilIdle()
        assertEquals(Translation("a passage.", null, "fr", TranslationProvider.Google), online.translations.last())
        viewModel.closeTranslation()
        assertEquals("a passage. and more of it", viewModel.state.value.lookup?.query)
        viewModel.viewModelScope.cancel()
    }
}
