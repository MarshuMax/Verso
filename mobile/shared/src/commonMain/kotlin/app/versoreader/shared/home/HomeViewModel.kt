package app.versoreader.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookAction
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.LibrarySnapshot
import app.versoreader.shared.core.LinkedScan
import app.versoreader.shared.core.StatsEvent
import app.versoreader.shared.core.StatsHome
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
    val current: HomeBook? = null,
    val others: List<HomeBook> = emptyList(),
    val discovery: HomeDiscovery? = null,
    /** Whether the library has any book; null until that is known, so a start never claims it is empty. */
    val hasBooks: Boolean? = null,
    /** Home's weekly statistics card, once loaded; null while the first request is in flight. */
    val reading: StatsHome? = null,
)

/** A partial listing may still be empty although the install has books. */
private fun LibrarySnapshot.knownBooks(): Boolean? = if (books.isEmpty() && partial) null else books.isNotEmpty()

class HomeViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(
        HomeUiState(
            current = core.homeSnapshot.value?.current,
            others = core.homeSnapshot.value?.others.orEmpty(),
            hasBooks = core.librarySnapshot.value?.knownBooks(),
        ),
    )
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var scan: LinkedScan? = null
    private var finding = false
    private var dismissed = false
    private var findingJob: Job? = null
    private var latestReadingRequest = 0L

    init {
        viewModelScope.launch {
            core.homeSnapshot.collect { home ->
                _state.update {
                    it.copy(
                        current = home?.current,
                        others = home?.others.orEmpty(),
                    )
                }
            }
        }
        viewModelScope.launch {
            core.librarySnapshot.collect { snapshot ->
                _state.update { it.copy(hasBooks = snapshot?.knownBooks() ?: it.hasBooks) }
            }
        }
        viewModelScope.launch {
            core.linkedScan.collect(::onScan)
        }
        // A book flushes its reading when it closes.
        viewModelScope.launch {
            var open = core.reader.value != null
            core.reader.collect { session ->
                val closed = open && session == null
                open = session != null
                if (closed) refreshReading()
            }
        }
        viewModelScope.launch {
            core.statsEvents.collect { event ->
                if (event is StatsEvent.Home && event.requestId >= latestReadingRequest) {
                    latestReadingRequest = event.requestId
                    _state.update { it.copy(reading = event.home) }
                }
            }
        }
    }

    /** Asks the stats worker for Home's current week and goal, off the UI and bridge threads. */
    fun refreshReading() {
        viewModelScope.launch {
            val id = core.requestStatsHome() ?: return@launch
            latestReadingRequest = maxOf(latestReadingRequest, id)
        }
    }

    /** Applies one shared status, pin or hide action through the core. */
    fun applyBookAction(action: BookAction, ids: List<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            core.applyBookAction(action, ids)
        }
    }

    /** Undoes the action request through the core; an older request does nothing. */
    fun undoBookAction(actionRequestId: Long) {
        viewModelScope.launch {
            core.undoBookAction(actionRequestId)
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
