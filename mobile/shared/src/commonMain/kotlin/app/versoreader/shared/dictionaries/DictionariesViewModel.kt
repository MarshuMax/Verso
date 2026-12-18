package app.versoreader.shared.dictionaries

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BatteryMonitor
import app.versoreader.shared.core.DictionaryManageError
import app.versoreader.shared.core.InstalledDictionary
import app.versoreader.shared.core.PackError
import app.versoreader.shared.core.PackInfo
import app.versoreader.shared.core.PackStep
import app.versoreader.shared.core.PacksSnapshot
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a pack's job is doing right now. */
sealed interface PackJob {
    data object Queued : PackJob
    data class Working(val step: PackStep) : PackJob
    data class Failed(val error: PackError) : PackJob
}

/** An offered pack that isn't installed yet. */
data class AvailablePack(val pack: PackInfo, val job: PackJob?)

/** An installed dictionary, or a pack whose dictionaries aren't read yet. */
data class InstalledEntry(
    val key: String,
    val name: String,
    /** The downloaded pack, when this came from one; only those can be removed or updated. */
    val packId: String?,
    /** Null while the pack's dictionary hasn't been read yet, so it can't be switched. */
    val dictionaryId: String?,
    val enabled: Boolean,
    val wordCount: Int?,
    val unreadable: Boolean,
    val updateAvailable: Boolean,
    val job: PackJob?,
)

data class DictionariesUiState(
    val visible: Boolean = false,
    /** The catalog has loaded, saved or fresh. */
    val catalogLoaded: Boolean = false,
    val fetching: Boolean = false,
    val catalogError: PackError? = null,
    val installed: List<InstalledEntry> = emptyList(),
    val available: List<AvailablePack> = emptyList(),
    /** The installed pack waiting for the user to confirm its removal. */
    val confirmRemove: PackInfo? = null,
    /** A failed change of a dictionary's setting, shown once. */
    val notice: DictionaryManageError? = null,
)

class DictionariesViewModel(
    private val core: VersoCore,
    private val battery: BatteryMonitor,
) : ViewModel() {
    private val _state = MutableStateFlow(DictionariesUiState())
    val state: StateFlow<DictionariesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            core.packs.collect { snapshot ->
                _state.update { snapshot.toState(it) }
            }
        }
        viewModelScope.launch {
            core.dictionaryFailures.collect { error -> _state.update { it.copy(notice = error) } }
        }
    }

    /** Shows the screen and loads the catalog and the installed dictionaries. */
    fun open() {
        _state.update { it.copy(visible = true) }
        viewModelScope.launch { core.refreshPacks() }
    }

    fun close() {
        _state.update { it.copy(visible = false, confirmRemove = null, notice = null) }
    }

    fun refresh() {
        viewModelScope.launch { core.refreshPacks() }
    }

    /** Downloads a pack, or updates an installed one; the core checks the battery reading. */
    fun install(packId: String) {
        val reading = battery.reading()
        viewModelScope.launch { core.installPack(packId, reading) }
    }

    fun cancel(packId: String) {
        viewModelScope.launch { core.cancelPack(packId) }
    }

    fun askRemove(packId: String) {
        val pack = core.packs.value?.installed?.firstOrNull { it.id == packId } ?: return
        _state.update { it.copy(confirmRemove = pack) }
    }

    fun dismissRemove() {
        _state.update { it.copy(confirmRemove = null) }
    }

    fun confirmRemove() {
        val pack = _state.value.confirmRemove ?: return
        _state.update { it.copy(confirmRemove = null) }
        viewModelScope.launch { core.removePack(pack.id) }
    }

    fun setEnabled(dictionaryId: String, enabled: Boolean) {
        viewModelScope.launch { core.setDictionaryEnabled(dictionaryId, enabled) }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }

    private fun PacksSnapshot?.toState(previous: DictionariesUiState): DictionariesUiState {
        if (this == null) return previous.copy(catalogLoaded = false, fetching = false, installed = emptyList(), available = emptyList())
        fun jobOf(id: String): PackJob? = when {
            working?.id == id -> PackJob.Working(working.step)
            id in queued -> PackJob.Queued
            else -> failed.firstOrNull { it.id == id && it.error != PackError.Cancelled }?.let { PackJob.Failed(it.error) }
        }
        val entries = mutableListOf<InstalledEntry>()
        installed.forEach { pack ->
            val own = dictionaries.filter { it.packId == pack.id }
            if (own.isEmpty()) {
                entries += InstalledEntry(
                    key = "pack:${pack.id}",
                    name = pack.name,
                    packId = pack.id,
                    dictionaryId = null,
                    enabled = true,
                    wordCount = null,
                    unreadable = false,
                    updateAvailable = pack.updateAvailable,
                    job = jobOf(pack.id),
                )
            } else {
                own.forEach { entries += it.toEntry(pack.id, pack.updateAvailable, jobOf(pack.id)) }
            }
        }
        val packIds = installed.mapTo(HashSet()) { it.id }
        dictionaries.filter { it.packId == null || it.packId !in packIds }.forEach {
            entries += it.toEntry(null, false, null)
        }
        val offered = catalog.orEmpty()
            .filter { it.installedVersion == null }
            .map { AvailablePack(it, jobOf(it.id)) }
        return previous.copy(
            catalogLoaded = catalog != null,
            fetching = fetching,
            catalogError = catalogError,
            installed = entries,
            available = offered,
        )
    }

    private fun InstalledDictionary.toEntry(packId: String?, update: Boolean, job: PackJob?) = InstalledEntry(
        key = "dictionary:$id",
        name = name,
        packId = packId,
        dictionaryId = id,
        enabled = enabled,
        wordCount = wordCount,
        unreadable = unreadable,
        updateAvailable = update,
        job = job,
    )
}
