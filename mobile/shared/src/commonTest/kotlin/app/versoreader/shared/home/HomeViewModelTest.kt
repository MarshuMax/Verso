package app.versoreader.shared.home

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.HomeSnapshot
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
class HomeViewModelTest {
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
    fun continueReadingFollowsTheLastOpenedBook() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.homeSnapshot.value = HomeSnapshot(
            continueReading = HomeBook(book("a", "First"), progress = 2500, lastOpened = 10),
        )
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.continueReading?.book?.id)

        core.homeSnapshot.value = HomeSnapshot(
            continueReading = HomeBook(book("b", "Second"), progress = 6000, lastOpened = 20),
        )
        advanceUntilIdle()
        assertEquals("b", viewModel.state.value.continueReading?.book?.id)
        assertEquals(6000, viewModel.state.value.continueReading?.progress)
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
