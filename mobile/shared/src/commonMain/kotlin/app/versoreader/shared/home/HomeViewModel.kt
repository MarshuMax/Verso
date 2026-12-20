package app.versoreader.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.LinkedScan
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What Home's discovery notice says, or null when there is nothing to show. */
data class HomeDiscovery(
    val running: Boolean,
    val found: Int,
    val skipped: Int,
    val failed: Boolean = false,
)

data class HomeUiState(
    val continueReading: HomeBook? = null,
    val discovery: HomeDiscovery? = null,
)

class HomeViewModel(core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(continueReading = core.homeSnapshot.value?.continueReading))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var scan: LinkedScan? = null
    private var finding = false
    private var dismissed = false
    private var findingJob: Job? = null

    init {
        viewModelScope.launch {
            core.homeSnapshot.collect { home ->
                _state.update { it.copy(continueReading = home?.continueReading) }
            }
        }
        viewModelScope.launch {
            core.linkedScan.collect(::onScan)
        }
    }

    /** The user opened Files and discovery from Home's discovery notice. */
    fun onDiscoveryOpened() {
        dismissed = true
        publish()
    }

    private fun onScan(next: LinkedScan) {
        val wasRunning = scan?.running == true
        scan = next
        if (next.running && !wasRunning) {
            dismissed = false
            finding = false
            findingJob?.cancel()
            findingJob = viewModelScope.launch {
                delay(FINDING_DELAY_MS)
                if (scan?.running == true) {
                    finding = true
                    publish()
                }
            }
        } else if (!next.running && wasRunning) {
            findingJob?.cancel()
            findingJob = null
            finding = false
        }
        publish()
    }

    private fun publish() {
        val current = scan
        val notice = when {
            current == null -> null
            current.running -> if (finding) HomeDiscovery(running = true, found = current.found, skipped = 0) else null
            current.automatic -> null
            current.error != null && !dismissed -> HomeDiscovery(running = false, found = 0, skipped = 0, failed = true)
            current.failed > 0 && !dismissed -> HomeDiscovery(running = false, found = 0, skipped = current.failed)
            else -> null
        }
        _state.update { it.copy(discovery = notice) }
    }

    private companion object {
        const val FINDING_DELAY_MS = 1_500L
    }
}
