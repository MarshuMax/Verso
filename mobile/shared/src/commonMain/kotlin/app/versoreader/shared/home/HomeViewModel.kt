package app.versoreader.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(val continueReading: HomeBook? = null)

class HomeViewModel(core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(continueReading = core.homeSnapshot.value?.continueReading))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            core.homeSnapshot.collect { home ->
                _state.update { it.copy(continueReading = home?.continueReading) }
            }
        }
    }
}
