package app.versoreader.shared.settings

import app.versoreader.shared.core.AppearanceMode
import app.versoreader.shared.core.AppearancePalette
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.Theme
import app.versoreader.shared.core.VersoCore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The one owner of the saved phone settings and the registered book fonts.
 * The reader's quick sheet and the Settings pages share it, so a change in either
 * shows in both and rapid edits serialize instead of overwriting one another.
 */
class SettingsStore(private val core: VersoCore) {
    private val _settings = MutableStateFlow<PhoneSettings?>(null)
    val settings: StateFlow<PhoneSettings?> = _settings.asStateFlow()

    private val _fonts = MutableStateFlow<List<String>>(emptyList())
    val fonts: StateFlow<List<String>> = _fonts.asStateFlow()

    /** Grows after each saved change; the live reader uses it to relayout once per save. */
    private val _saves = MutableStateFlow(0L)
    val saves: StateFlow<Long> = _saves.asStateFlow()

    private val lock = Mutex()

    /** Reads the saved settings once, unless they are already loaded. */
    suspend fun load(): PhoneSettings? = lock.withLock {
        _settings.value?.let { return@withLock it }
        val loaded = core.settings() ?: return@withLock null
        _settings.value = loaded
        loaded
    }

    suspend fun refreshFonts() {
        val loaded = try {
            core.availableFonts()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        _fonts.value = loaded
    }

    /** Applies [transform] to the latest settings and saves it unless nothing changed. */
    suspend fun edit(transform: (PhoneSettings) -> PhoneSettings): PhoneSettings? = lock.withLock {
        val current = _settings.value ?: core.settings() ?: return@withLock null
        if (_settings.value == null) _settings.value = current
        val updated = transform(current)
        if (updated == current) return@withLock current
        val saved = core.updateSettings(updated) ?: return@withLock null
        _settings.value = saved
        _saves.value += 1
        saved
    }
}

internal const val FONT_SIZE_MIN = 6
internal const val FONT_SIZE_MAX = 48
internal const val LINE_SPACING_MIN = 90
internal const val LINE_SPACING_MAX = 200
internal const val MARGINS_MIN = 2
internal const val MARGINS_MAX = 20

internal fun PhoneSettings.readingTheme(appDark: Boolean): Theme = if (appDark) themeDark else theme

internal fun PhoneSettings.withTheme(theme: Theme) = copy(theme = theme)

internal fun PhoneSettings.withThemeDark(theme: Theme) = copy(themeDark = theme)

internal fun PhoneSettings.withReadingTheme(theme: Theme, appDark: Boolean) =
    if (appDark) copy(themeDark = theme) else copy(theme = theme)

internal fun PhoneSettings.withAppPalette(palette: AppearancePalette) = copy(appPalette = palette)

internal fun PhoneSettings.withAppMode(mode: AppearanceMode) = copy(appMode = mode)

internal fun PhoneSettings.withLanguage(language: String) = copy(language = language)

internal fun PhoneSettings.withFont(font: String) = copy(typography = typography.copy(font = font))

internal fun PhoneSettings.withFontSize(sizePt: Float) = copy(
    typography = typography.copy(sizePt = sizePt.coerceIn(FONT_SIZE_MIN.toFloat(), FONT_SIZE_MAX.toFloat())),
)

internal fun PhoneSettings.withLineSpacing(lineSpacing: Int) = copy(
    typography = typography.copy(lineSpacing = lineSpacing.coerceIn(LINE_SPACING_MIN, LINE_SPACING_MAX)),
)

internal fun PhoneSettings.withMargins(mm: Int) = copy(
    pageLayout = pageLayout.copy(marginsSides = mm.coerceIn(MARGINS_MIN, MARGINS_MAX)),
)
