package app.versoreader.shared.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.Theme
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The open settings path; empty when Settings is closed. */
data class SettingsUiState(val path: List<SettingsPage> = emptyList()) {
    val page: SettingsPage? get() = path.lastOrNull()
    val depth: Int get() = path.size
}

/**
 * Owns the Settings navigation path and edits the shared [SettingsStore].
 * Opening from the reader starts at Reading so Back returns to the book,
 * while opening from Home starts at the root.
 */
class SettingsViewModel(
    core: VersoCore,
    val store: SettingsStore = SettingsStore(core),
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    val settings: StateFlow<PhoneSettings?> get() = store.settings
    val fonts: StateFlow<List<String>> get() = store.fonts

    private val stack = mutableListOf<SettingsPage>()

    init {
        viewModelScope.launch { store.load() }
    }

    fun openRoot() = show(SettingsPage.Root)

    /** Opens Reading directly, used by the reader's Aa sheet. */
    fun openReading() = show(SettingsPage.Reading)

    fun openPage(page: SettingsPage) {
        if (page == SettingsPage.Root) return openRoot()
        if (_state.value.page == null) return show(page)
        if (stack.lastOrNull() == page) return
        stack += page
        setPage(page)
    }

    fun back() {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            setPage(stack.last())
        } else {
            close()
        }
    }

    fun close() {
        stack.clear()
        _state.value = SettingsUiState()
    }

    fun setTheme(theme: Theme) = edit { it.withTheme(theme) }

    fun setFont(font: String) = edit { it.withFont(font) }

    fun setFontSize(sizePt: Float) = edit { it.withFontSize(sizePt) }

    fun stepFontSize(delta: Int) = edit { it.withFontSize(it.typography.sizePt + delta) }

    fun setLineSpacing(lineSpacing: Int) = edit { it.withLineSpacing(lineSpacing) }

    fun setMargins(mm: Int) = edit { it.withMargins(mm) }

    fun onChoice(rowId: String, value: String) {
        when (rowId) {
            SettingIds.Paper -> themeFromSettingValue(value)?.let(::setTheme)
            SettingIds.Typeface -> if (value.isNotBlank()) setFont(value)
        }
    }

    fun onRange(rowId: String, value: Int) {
        when (rowId) {
            SettingIds.TextSize -> setFontSize(value.toFloat())
            SettingIds.LineSpacing -> setLineSpacing(value)
            SettingIds.Margins -> setMargins(value)
        }
    }

    fun onStep(rowId: String, delta: Int) {
        when (rowId) {
            SettingIds.TextSize -> stepFontSize(delta)
        }
    }

    private fun edit(transform: (PhoneSettings) -> PhoneSettings) {
        viewModelScope.launch { store.edit(transform) }
    }

    private fun show(page: SettingsPage) {
        stack.clear()
        stack += page
        setPage(page)
    }

    private fun setPage(page: SettingsPage) {
        _state.value = SettingsUiState(stack.toList())
        if (page == SettingsPage.Text) viewModelScope.launch { store.refreshFonts() }
    }
}
