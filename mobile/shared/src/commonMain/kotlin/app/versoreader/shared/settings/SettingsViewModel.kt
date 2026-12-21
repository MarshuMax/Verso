package app.versoreader.shared.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.AppLanguageState
import app.versoreader.shared.core.AppearanceMode
import app.versoreader.shared.core.AppearancePalette
import app.versoreader.shared.core.BookFont
import app.versoreader.shared.core.CollectionPreviews
import app.versoreader.shared.core.EnglishLanguagePlatform
import app.versoreader.shared.core.FOLLOW_PHONE
import app.versoreader.shared.core.LanguagePlatform
import app.versoreader.shared.core.PageNumberSource
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.ProgressScope
import app.versoreader.shared.core.Rotation
import app.versoreader.shared.core.TapZone
import app.versoreader.shared.core.Theme
import app.versoreader.shared.core.VersoCore
import app.versoreader.shared.core.resolveAppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val SEARCH_QUERY_MAX = 100

/** A row to scroll to and tint briefly after opening it from search. */
data class SettingsMark(
    val page: SettingsPage,
    val depth: Int,
    val rowId: String,
    val token: Long,
)

/** The open settings path; empty when Settings is closed. */
data class SettingsUiState(
    val path: List<SettingsPage> = emptyList(),
    val searchQuery: String = "",
    val searchFocusToken: Long = 0L,
    val mark: SettingsMark? = null,
    val origin: SettingsOrigin = SettingsOrigin(),
) {
    val page: SettingsPage? get() = path.lastOrNull()
    val depth: Int get() = path.size
}

/**
 * Owns the Settings navigation path and edits the shared [SettingsStore].
 * Opening from the reader starts at Reading so Back returns to the book,
 * while opening from Home starts at the root. Search sits in the same path,
 * so Back from a result returns to Search with its query and scroll, and
 * Back from Search returns to the page it was opened from.
 */
class SettingsViewModel(
    private val core: VersoCore,
    private val languagePlatform: LanguagePlatform = EnglishLanguagePlatform,
    val store: SettingsStore = SettingsStore(core),
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _language = MutableStateFlow(AppLanguageState())
    val language: StateFlow<AppLanguageState> = _language.asStateFlow()

    val settings: StateFlow<PhoneSettings?> get() = store.settings
    val fonts: StateFlow<List<BookFont>> get() = store.fonts

    private val languageLock = Mutex()
    private val stack = mutableListOf<SettingsPage>()
    private var origin = SettingsOrigin()
    private var markCounter = 0L
    private var focusCounter = 0L

    init {
        viewModelScope.launch { refreshLanguage() }
        viewModelScope.launch {
            languagePlatform.changes.drop(1).collect { refreshLanguage() }
        }
    }

    private suspend fun refreshLanguage() {
        languageLock.withLock { resolveLanguage() }
    }

    private suspend fun resolveLanguage() {
        _language.value = resolveAppLanguage(core, languagePlatform, store.load()?.language)
    }

    /** Switches the interface language live, without touching reading or book settings. */
    private fun setAppLanguage(value: String) {
        val supported = _language.value.supported
        val choice = if (value.equals(FOLLOW_PHONE, ignoreCase = true)) {
            FOLLOW_PHONE
        } else {
            supported.firstOrNull { it.code.equals(value, ignoreCase = true) }?.code ?: return
        }
        viewModelScope.launch {
            languageLock.withLock {
                if (languagePlatform.storesChoice) {
                    languagePlatform.setAppLocale(choice.takeIf { it != FOLLOW_PHONE })
                }
                store.edit { it.withLanguage(choice) }
                resolveLanguage()
            }
        }
    }

    fun openRoot() = show(SettingsPage.Root, SettingsOrigin())

    /** Opens Reading directly, used by the reader's Aa sheet. */
    fun openReading(fixed: Boolean = false) =
        show(SettingsPage.Reading, SettingsOrigin(fromReader = true, fixedPage = fixed))

    /** Opens Page layout directly (holding a footer field), marking [markRowId] when given. */
    fun openPageLayout(markRowId: String? = null, fixed: Boolean = false) {
        stack.clear()
        stack += SettingsPage.PageLayout
        origin = SettingsOrigin(fromReader = true, fixedPage = fixed)
        val mark = markRowId?.takeIf { it.isNotBlank() }?.let {
            markCounter += 1
            SettingsMark(SettingsPage.PageLayout, 1, it, markCounter)
        }
        publish(SettingsPage.PageLayout, query = "", focusToken = 0L, mark = mark)
    }

    /** Opens the typeface page directly, used by the reader's quick sheet. */
    fun openTypeface(fixed: Boolean = false) =
        show(SettingsPage.Typeface, SettingsOrigin(fromReader = true, fixedPage = fixed))

    /** Opens Files and discovery directly, used by Home's discovery notice. */
    fun openFilesAndDiscovery() =
        show(SettingsPage.FilesAndDiscovery, SettingsOrigin())

    /** Opens Home and Library directly, used by Home's weekly card menu. */
    fun openHomeAndLibrary() =
        show(SettingsPage.HomeAndLibrary, SettingsOrigin())

    fun openPage(page: SettingsPage) {
        if (page == SettingsPage.Root) return openRoot()
        if (page == SettingsPage.Search) return
        if (_state.value.page == null) return show(page, origin)
        if (stack.lastOrNull() == page) return
        stack += page
        publish(page)
    }

    /** Opens search over the current page with a focused field, or goes back to the search this page came from. */
    fun openSearch() {
        if (stack.isEmpty()) return
        val open = stack.indexOf(SettingsPage.Search)
        val query = if (open >= 0) _state.value.searchQuery else ""
        if (open >= 0) stack.subList(open + 1, stack.size).clear() else stack += SettingsPage.Search
        focusCounter += 1
        publish(SettingsPage.Search, query = query, focusToken = focusCounter)
        viewModelScope.launch { store.refreshFonts() }
    }

    fun setSearchQuery(query: String) {
        if (_state.value.page != SettingsPage.Search) return
        _state.value = _state.value.copy(searchQuery = query.take(SEARCH_QUERY_MAX))
    }

    fun clearSearch() {
        if (_state.value.page != SettingsPage.Search) return
        focusCounter += 1
        _state.value = _state.value.copy(searchQuery = "", searchFocusToken = focusCounter)
    }

    /** Opens a search result's page over Search, marking its row when it has one. */
    fun openResult(target: SettingsTarget, rowId: String = "") {
        if (_state.value.page == null) return
        val page = (target as? SettingsTarget.Page)?.page ?: return
        if (page == SettingsPage.Root) return openRoot()
        if (page == SettingsPage.Search) return
        stack += page
        val depth = stack.size
        val mark = rowId.takeIf { it.isNotBlank() }?.let {
            markCounter += 1
            SettingsMark(page, depth, it, markCounter)
        }
        publish(page, mark = mark)
    }

    /** Clears a finished tint so it doesn't replay. */
    fun finishMark(mark: SettingsMark) {
        if (_state.value.mark == mark) _state.value = _state.value.copy(mark = null)
    }

    fun back() {
        if (stack.size > 1) {
            val popped = stack.removeAt(stack.lastIndex)
            val query = if (popped == SettingsPage.Search) "" else _state.value.searchQuery
            publish(stack.last(), query = query)
        } else {
            close()
        }
    }

    fun close() {
        stack.clear()
        origin = SettingsOrigin()
        _state.value = SettingsUiState()
    }

    fun setTheme(theme: Theme) = edit { it.withTheme(theme) }

    fun setThemeDark(theme: Theme) = edit { it.withThemeDark(theme) }

    fun setAppPalette(palette: AppearancePalette) = edit { it.withAppPalette(palette) }

    fun setAppMode(mode: AppearanceMode) = edit { it.withAppMode(mode) }

    fun setFont(font: String) = edit { it.withFont(font) }

    fun setFontSize(sizePt: Float) = edit { it.withFontSize(sizePt) }

    fun stepFontSize(delta: Int) = edit { it.withFontSize(it.typography.sizePt + delta) }

    fun setLineSpacing(lineSpacing: Int) = edit { it.withLineSpacing(lineSpacing) }

    fun setMargins(mm: Int) = edit { it.withMargins(mm) }

    fun setMarginPreset(preset: MarginPreset) = edit { it.withMarginPreset(preset) }

    fun setHeaderField(field: ReaderBarField) = edit { it.withHeaderField(field) }

    fun setFooterField(left: Boolean, field: ReaderBarField) = edit { it.withFooterField(left, field) }

    fun setProgressStyle(style: ProgressBarStyle) = edit { it.withProgressStyle(style) }

    fun setProgressScope(scope: ProgressScope) = edit { it.withProgressScope(scope) }

    fun setPageNumbers(source: PageNumberSource) = edit { it.withPageNumbers(source) }

    fun setTapZones(zone: TapZone) = edit { it.withTapZones(zone) }

    fun setBookmarkCorner(enabled: Boolean) = edit { it.withBookmarkCorner(enabled) }

    fun setPageAnimation(enabled: Boolean) = edit { it.withPageAnimation(enabled) }

    fun setRotation(rotation: Rotation) = edit { it.withRotation(rotation) }

    fun setKeepScreenOn(enabled: Boolean) = edit { it.withKeepScreenOn(enabled) }

    fun setVolumeButtons(enabled: Boolean) = edit { it.withVolumeButtons(enabled) }

    fun onChoice(rowId: String, value: String) {
        when (rowId) {
            SettingIds.Paper -> themeFromSettingValue(value)?.let(::setTheme)
            SettingIds.PaperDark -> themeFromSettingValue(value)?.let(::setThemeDark)
            SettingIds.AppTheme -> appPaletteFromSettingValue(value)?.let(::setAppPalette)
            SettingIds.AppMode -> appModeFromSettingValue(value)?.let(::setAppMode)
            SettingIds.AppLanguage -> setAppLanguage(value)
            SettingIds.CollectionPreviews -> collectionPreviewsFromSettingValue(value)?.let(::setCollectionPreviews)
            SettingIds.TapZones -> tapZoneFromSettingValue(value)?.let(::setTapZones)
            SettingIds.Rotation -> rotationFromSettingValue(value)?.let(::setRotation)
            SettingIds.LayoutHeader -> readerBarFieldFromSettingValue(value)?.let(::setHeaderField)
            SettingIds.LayoutFooterLeft -> readerBarFieldFromSettingValue(value)?.let { setFooterField(true, it) }
            SettingIds.LayoutFooterRight -> readerBarFieldFromSettingValue(value)?.let { setFooterField(false, it) }
            SettingIds.ProgressBar -> progressBarStyleFromSettingValue(value)?.let(::setProgressStyle)
            SettingIds.ProgressScope -> when (value) {
                "chapter" -> setProgressScope(ProgressScope.Chapter)
                "book" -> setProgressScope(ProgressScope.Book)
            }
            SettingIds.PageNumbers -> when (value) {
                "book" -> setPageNumbers(PageNumberSource.Book)
                "screen" -> setPageNumbers(PageNumberSource.Screen)
            }
            SettingIds.Margins -> marginPresetFromSettingValue(value)?.let(::setMarginPreset)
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

    /** Inline switches in search results and settings pages. */
    fun onToggle(rowId: String, value: Boolean) {
        when (rowId) {
            SettingIds.ShowReadingStats -> setShowReadingStats(value)
            SettingIds.SeriesBadges -> setSeriesBadges(value)
            SettingIds.FormatBadges -> setFormatBadges(value)
            SettingIds.BookmarkCorner -> setBookmarkCorner(value)
            SettingIds.VolumeButtons -> setVolumeButtons(value)
            SettingIds.PageAnimation -> setPageAnimation(value)
            SettingIds.KeepScreenOn -> setKeepScreenOn(value)
            SettingIds.NotesProgress -> setHideNotes(value)
            SettingIds.SkipHidden -> setSkipHidden(value)
        }
    }

    fun setShowReadingStats(value: Boolean) = edit { it.copy(showReadingStats = value) }

    fun setCollectionPreviews(value: CollectionPreviews) = edit { it.copy(collectionPreviews = value) }

    fun setSeriesBadges(value: Boolean) = edit { it.copy(seriesBadges = value) }

    fun setFormatBadges(value: Boolean) = edit { it.copy(formatBadges = value) }

    fun setHideNotes(value: Boolean) = edit { it.copy(hideNotes = value) }

    fun setSkipHidden(value: Boolean) = edit { it.copy(skipHidden = value) }

    private fun edit(transform: (PhoneSettings) -> PhoneSettings) {
        viewModelScope.launch { store.edit(transform) }
    }

    private fun show(page: SettingsPage, settingsOrigin: SettingsOrigin) {
        stack.clear()
        stack += page
        origin = settingsOrigin
        publish(page, query = "", focusToken = 0L)
    }

    private fun publish(
        page: SettingsPage,
        query: String = _state.value.searchQuery,
        focusToken: Long = _state.value.searchFocusToken,
        mark: SettingsMark? = null,
    ) {
        _state.value = SettingsUiState(
            path = stack.toList(),
            searchQuery = query,
            searchFocusToken = focusToken,
            mark = mark,
            origin = origin,
        )
        if (page == SettingsPage.Text || page == SettingsPage.Typeface) {
            viewModelScope.launch { store.refreshFonts() }
        }
    }
}
