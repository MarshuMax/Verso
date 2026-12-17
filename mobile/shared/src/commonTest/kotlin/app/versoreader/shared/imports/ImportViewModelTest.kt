package app.versoreader.shared.imports

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.ImportError
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.SizeLimit
import app.versoreader.shared.test.FakeImportSource
import app.versoreader.shared.test.FakeImporter
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aFailedFileInABatchReportsItsReasonAndTheRestImport() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val importer = FakeImporter()
        val broken = FakeImportSource("broken.epub")
        val duplicate = FakeImportSource("duplicate.epub")
        val good = FakeImportSource("good.epub")
        importer.unreadable += broken.displayName
        importer.picked = listOf(broken, duplicate, good)
        val viewModel = ImportViewModel(core, importer)

        viewModel.importFromPicker()
        advanceUntilIdle()
        assertEquals(1, core.importCalls.size)
        assertEquals("duplicate.epub", core.importCalls[0].displayName)
        assertEquals(ImportProgress(done = 1, total = 3, currentFile = "duplicate.epub"), viewModel.state.value.progress)

        core.libraryEvents.tryEmit(
            LibraryEvent.ImportFailed(core.importCalls[0].requestId, ImportError.Duplicate),
        )
        advanceUntilIdle()
        assertEquals(2, core.importCalls.size)
        assertEquals("good.epub", core.importCalls[1].displayName)
        assertEquals(ImportProgress(done = 2, total = 3, currentFile = "good.epub"), viewModel.state.value.progress)

        core.libraryEvents.tryEmit(
            LibraryEvent.Imported(core.importCalls[1].requestId, book("good", "Good Book")),
        )
        advanceUntilIdle()

        val state = viewModel.state.value
        assertNull(state.progress)
        assertNull(state.openBook)
        val summary = state.summary
        assertEquals(1, summary?.imported)
        assertEquals(3, summary?.total)
        assertEquals(
            listOf(
                ImportFailureItem("broken.epub", ImportFailure.Unreadable),
                ImportFailureItem("duplicate.epub", ImportFailure.Refused(ImportError.Duplicate)),
            ),
            summary?.failures,
        )
        assertEquals(listOf<ImportSource>(broken, duplicate, good), importer.released)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aSingleImportedBookOpensItsDetails() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val importer = FakeImporter()
        importer.picked = listOf(FakeImportSource("one.epub", "application/epub+zip"))
        val viewModel = ImportViewModel(core, importer)

        viewModel.importFromPicker()
        advanceUntilIdle()
        assertEquals("application/epub+zip", core.importCalls.single().mimeType)
        core.libraryEvents.tryEmit(
            LibraryEvent.Imported(core.importCalls.single().requestId, book("one", "One")),
        )
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(1, state.summary?.imported)
        assertEquals(emptyList<ImportFailureItem>(), state.summary?.failures)
        assertEquals("one", state.openBook?.id)
        viewModel.openBookHandled()
        assertNull(viewModel.state.value.openBook)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aSharedFileStartsAnImportBatch() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val importer = FakeImporter()
        val viewModel = ImportViewModel(core, importer)

        importer.incoming.tryEmit(listOf(FakeImportSource("shared.epub")))
        advanceUntilIdle()
        assertEquals("shared.epub", core.importCalls.single().displayName)
        core.libraryEvents.tryEmit(
            LibraryEvent.ImportFailed(core.importCalls.single().requestId, ImportError.TooLarge(SizeLimit.Book)),
        )
        advanceUntilIdle()

        val summary = viewModel.state.value.summary
        assertEquals(0, summary?.imported)
        assertEquals(
            listOf(ImportFailureItem("shared.epub", ImportFailure.Refused(ImportError.TooLarge(SizeLimit.Book)))),
            summary?.failures,
        )
        assertNull(viewModel.state.value.openBook)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun everyImportErrorHasItsOwnMessage() {
        val errors = listOf(
            ImportError.InvalidName,
            ImportError.UnsupportedFormat,
            ImportError.NameTooLong,
            ImportError.InvalidBook("not a valid EPUB"),
            ImportError.TooLarge(SizeLimit.Markdown),
            ImportError.TooLarge(SizeLimit.Fb2OrText),
            ImportError.TooLarge(SizeLimit.Book),
            ImportError.HiddenText,
            ImportError.Duplicate,
            ImportError.NoSpace,
            ImportError.Io("disk full"),
            ImportError.WorkerGone,
        )
        val specs = errors.map { importErrorSpec(it) } + importFailureSpec(ImportFailure.Unreadable)
        assertEquals(specs.size, specs.toSet().size)
        assertEquals(
            setOf("markdown", "fb2-or-text", "book"),
            errors.filterIsInstance<ImportError.TooLarge>().map { importErrorSpec(it).args["limit"] }.toSet(),
        )
    }

    private fun book(id: String, title: String) = BookItem(
        id = id,
        title = title,
        authors = "An Author",
        series = "",
        seriesIndex = "",
        seriesNumber = "",
        format = "EPUB",
        coverKey = null,
        available = true,
    )
}
