package app.versoreader.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryViewMode { Grid, List }

data class LibraryUiState(
    val books: List<BookItem>? = null,
    val viewMode: LibraryViewMode = LibraryViewMode.Grid,
)

class LibraryViewModel(core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState(books = core.librarySnapshot.value?.books))
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            core.librarySnapshot.collect { snapshot ->
                _state.update { it.copy(books = snapshot?.books) }
            }
        }
    }

    fun toggleViewMode() {
        _state.update {
            it.copy(viewMode = if (it.viewMode == LibraryViewMode.Grid) LibraryViewMode.List else LibraryViewMode.Grid)
        }
    }
}
