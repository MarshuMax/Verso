package app.versoreader.shared.library

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.LibrarySnapshot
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

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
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
    fun deleteRemovesTheBookFromTheVisibleListAtOnce() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.librarySnapshot.value = LibrarySnapshot(
            revision = 1,
            partial = false,
            cached = false,
            books = listOf(book("a", "First"), book("b", "Second")),
        )
        val viewModel = LibraryViewModel(core)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.state.value.books?.map { it.id })

        viewModel.deleteBook("a")
        assertEquals(listOf("b"), viewModel.state.value.books?.map { it.id })

        advanceUntilIdle()
        assertEquals(listOf("b"), viewModel.state.value.books?.map { it.id })
        assertEquals(listOf(listOf("a")), core.deletedBatches)
        viewModel.viewModelScope.cancel()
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
