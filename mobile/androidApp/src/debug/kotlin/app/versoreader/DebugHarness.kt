package app.versoreader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.LocaleList
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.Properties

/**
 * Debug-only harness for deterministic scenarios and display overrides.
 *
 * All scenario state lives under `noBackupFilesDir/verso-debug/` so the user's
 * real `filesDir` and `cacheDir` are never modified or backed up. Release
 * builds compile against `src/release/.../DebugHarness.kt`, which ignores all
 * extras and contains no scenario definitions or fixture assets.
 */
internal object DebugHarness {
    const val EXTRA_SCENARIO = "verso.debug.scenario"
    const val EXTRA_RESET = "verso.debug.reset"
    const val EXTRA_LOCALE = "verso.debug.locale"
    const val EXTRA_THEME = "verso.debug.theme"
    const val EXTRA_REDUCED_MOTION = "verso.debug.reduced_motion"

    const val isScenarioControlAvailable: Boolean = true

    private const val DEBUG_DIR = "verso-debug"
    private const val ACTIVE_FILE = "active.properties"
    private const val SCENARIOS_DIR = "scenarios"
    private const val FIXTURE_ASSET_DIR = "debug-fixtures"

    private const val KEY_SCENARIO = "scenario"
    private const val KEY_LOCALE = "locale"
    private const val KEY_THEME = "theme"
    private const val KEY_REDUCED_MOTION = "reduced_motion"

    fun resolveStorage(context: Context): StorageDirs {
        val state = readState(debugRoot(context))
        val scenario = state.scenario?.let(::parseScenario)
        if (scenario == null) {
            return StorageDirs(context.filesDir, context.cacheDir, isolated = false)
        }
        val dir = scenarioDir(debugRoot(context), scenario.canonicalName)
        return StorageDirs(File(dir, "files"), File(dir, "cache"), isolated = true)
    }

    fun displayOverrides(context: Context): DisplayOverrides {
        val state = readState(debugRoot(context))
        return DisplayOverrides(
            localeTag = state.localeTag,
            theme = state.theme,
            reducedMotion = state.reducedMotion,
        )
    }

    fun onLaunchIntent(context: Context, intent: Intent?): LaunchResult {
        if (intent == null) return LaunchResult()
        val hasScenario = intent.hasExtra(EXTRA_SCENARIO)
        val hasLocale = intent.hasExtra(EXTRA_LOCALE)
        val hasTheme = intent.hasExtra(EXTRA_THEME)
        val hasReducedMotion = intent.hasExtra(EXTRA_REDUCED_MOTION)
        if (!hasScenario && !hasLocale && !hasTheme && !hasReducedMotion) {
            return LaunchResult()
        }

        val root = debugRoot(context)
        val previous = readState(root)
        var nextScenario = previous.scenario
        var nextLocale = previous.localeTag
        var nextTheme = previous.theme
        var nextReducedMotion = previous.reducedMotion
        var storageChanged = false

        if (hasScenario) {
            val raw = intent.getStringExtra(EXTRA_SCENARIO)?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (raw.isEmpty() || raw == "normal" || raw == "none" || raw == "off") {
                storageChanged = previous.scenario != null
                nextScenario = null
                if (!hasLocale) nextLocale = null
                if (!hasTheme) nextTheme = null
                if (!hasReducedMotion) nextReducedMotion = null
            } else {
                val parsed = parseScenario(raw)
                if (parsed != null) {
                    val reset = intent.getBooleanExtra(EXTRA_RESET, true)
                    val target = scenarioDir(root, parsed.canonicalName)
                    if (reset || !File(target, "files").isDirectory) {
                        DebugScenarioSeeder(
                            assetOpener = { asset -> context.assets.open("$FIXTURE_ASSET_DIR/$asset") },
                            scenarioRoot = target,
                        ).seed(parsed)
                        storageChanged = true
                    } else if (previous.scenario != parsed.canonicalName) {
                        storageChanged = true
                    }
                    nextScenario = parsed.canonicalName
                }
            }
        }

        if (hasLocale) {
            val raw = intent.getStringExtra(EXTRA_LOCALE)?.trim().orEmpty()
            nextLocale = if (raw.isEmpty() || raw.equals("system", ignoreCase = true)) null else raw
        }

        if (hasTheme) {
            val raw = intent.getStringExtra(EXTRA_THEME)?.trim()?.lowercase(Locale.ROOT).orEmpty()
            nextTheme = when (raw) {
                "light", "dark" -> raw
                else -> null
            }
        }

        if (hasReducedMotion) {
            nextReducedMotion = intent.getBooleanExtra(EXTRA_REDUCED_MOTION, false)
        }

        val next = PersistedDebugState(
            scenario = nextScenario,
            localeTag = nextLocale,
            theme = nextTheme,
            reducedMotion = nextReducedMotion,
        )
        writeState(root, next)
        val displayChanged = next.localeTag != previous.localeTag ||
            next.theme != previous.theme ||
            next.reducedMotion != previous.reducedMotion
        return LaunchResult(
            storageChanged = storageChanged,
            displayChanged = displayChanged,
            handled = true,
        )
    }

    fun applyActivityOverrides(base: Context): Context {
        val tag = displayOverrides(base).localeTag ?: return base
        val locale = Locale.forLanguageTag(tag)
        if (locale.language.isEmpty()) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private fun debugRoot(context: Context): File = File(context.noBackupFilesDir, DEBUG_DIR)

    private fun scenarioDir(root: File, name: String): File = File(File(root, SCENARIOS_DIR), name)

    private fun readState(root: File): PersistedDebugState {
        val file = File(root, ACTIVE_FILE)
        if (!file.isFile) return PersistedDebugState()
        val props = Properties()
        runCatching { file.inputStream().use { props.load(it) } }
        return PersistedDebugState(
            scenario = props.getProperty(KEY_SCENARIO)?.takeIf { it.isNotBlank() },
            localeTag = props.getProperty(KEY_LOCALE)?.takeIf { it.isNotBlank() },
            theme = props.getProperty(KEY_THEME)?.takeIf { it.isNotBlank() },
            reducedMotion = props.getProperty(KEY_REDUCED_MOTION)?.toBooleanStrictOrNull(),
        )
    }

    private fun writeState(root: File, state: PersistedDebugState) {
        val file = File(root, ACTIVE_FILE)
        if (state.isEmpty) {
            file.delete()
            return
        }
        root.mkdirs()
        val props = Properties()
        state.scenario?.let { props.setProperty(KEY_SCENARIO, it) }
        state.localeTag?.let { props.setProperty(KEY_LOCALE, it) }
        state.theme?.let { props.setProperty(KEY_THEME, it) }
        state.reducedMotion?.let { props.setProperty(KEY_REDUCED_MOTION, it.toString()) }
        val tmp = File(root, "$ACTIVE_FILE.tmp")
        tmp.outputStream().use { props.store(it, "Verso debug scenario state") }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private data class PersistedDebugState(
        val scenario: String? = null,
        val localeTag: String? = null,
        val theme: String? = null,
        val reducedMotion: Boolean? = null,
    ) {
        val isEmpty: Boolean
            get() = scenario == null && localeTag == null && theme == null && reducedMotion == null
    }
}

/** Deterministic debug scenarios (extended alongside feature phases). */
internal enum class DebugScenario(val canonicalName: String) {
    Home("home"),
    Empty("empty"),
    Single("single"),
    FirstLaunch("first-launch"),
}

internal fun parseScenario(raw: String): DebugScenario? = when (raw.trim().lowercase(Locale.ROOT)) {
    "home", "default" -> DebugScenario.Home
    "empty" -> DebugScenario.Empty
    "single" -> DebugScenario.Single
    "first-launch" -> DebugScenario.FirstLaunch
    else -> null
}

internal data class SeedBookSpec(
    val assetName: String,
    val relativePath: String,
    val progressBp: Int,
    val lastOpenedEpochSec: Long,
)

/**
 * Seeds a scenario directory cleanly from fixture assets. Kept free of Android
 * framework types so unit tests can verify repeatability and isolation directly.
 */
internal class DebugScenarioSeeder(
    private val assetOpener: (String) -> InputStream,
    private val scenarioRoot: File,
) {
    fun seed(scenario: DebugScenario): List<String> {
        if (scenarioRoot.exists()) {
            check(scenarioRoot.deleteRecursively()) { "cannot clear $scenarioRoot" }
        }
        val filesDir = File(scenarioRoot, "files")
        val cacheDir = File(scenarioRoot, "cache")
        val booksDir = File(filesDir, "books")
        val bookStatesDir = File(filesDir, "verso/books")
        check(booksDir.mkdirs() || booksDir.isDirectory) { "cannot create $booksDir" }
        check(bookStatesDir.mkdirs() || bookStatesDir.isDirectory) { "cannot create $bookStatesDir" }
        check(cacheDir.mkdirs() || cacheDir.isDirectory) { "cannot create $cacheDir" }

        if (scenario != DebugScenario.FirstLaunch) {
            File(filesDir, "verso/settings.json").writeText("""{"first_launch_done":true}""")
        }
        val specs = specsFor(scenario)
        val ids = mutableListOf<String>()
        for (spec in specs) {
            val dest = File(booksDir, spec.relativePath)
            dest.parentFile?.mkdirs()
            assetOpener(spec.assetName).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            val id = bookIdWithSize(dest.name, dest.length())
            ids += id
            if (spec.lastOpenedEpochSec > 0 || spec.progressBp > 0) {
                // Continue reading requires a position. Each fixture has two chapters of 18 paragraphs.
                val paragraph = (spec.progressBp * 36 / 10_000).coerceIn(0, 35)
                val position = "/body[1]/DocFragment[${paragraph / 18 + 1}]/body[1]/p[${paragraph % 18 + 1}]/text()[1].0"
                val json = """{"position":"$position","progress":${spec.progressBp},"last_opened":${spec.lastOpenedEpochSec}}"""
                File(bookStatesDir, "$id.json").writeText(json)
            }
        }
        return ids
    }

    companion object {
        // Matches notes/mockups/android/explorations/data.js Home books.
        fun specsFor(scenario: DebugScenario): List<SeedBookSpec> = when (scenario) {
            DebugScenario.Empty, DebugScenario.FirstLaunch -> emptyList()
            DebugScenario.Single -> listOf(
                SeedBookSpec(
                    assetName = "the-waves.epub",
                    relativePath = "Fiction/the-waves.epub",
                    progressBp = 4200,
                    lastOpenedEpochSec = 1_797_638_400L,
                ),
            )
            DebugScenario.Home -> listOf(
                SeedBookSpec(
                    assetName = "the-waves.epub",
                    relativePath = "Fiction/the-waves.epub",
                    progressBp = 4200,
                    lastOpenedEpochSec = 1_797_638_400L,
                ),
                SeedBookSpec(
                    assetName = "dune.epub",
                    relativePath = "Fiction/Science fiction/Dune/dune.epub",
                    progressBp = 6800,
                    lastOpenedEpochSec = 1_797_552_000L,
                ),
                SeedBookSpec(
                    assetName = "the-secret-garden.epub",
                    relativePath = "Classics/the-secret-garden.epub",
                    progressBp = 2100,
                    lastOpenedEpochSec = 1_797_465_600L,
                ),
                SeedBookSpec(
                    assetName = "the-odyssey.epub",
                    relativePath = "Classics/the-odyssey.epub",
                    progressBp = 1300,
                    lastOpenedEpochSec = 1_797_379_200L,
                ),
            )
        }

        /** Matches `verso_core::store::book_id_with_size` (64-bit FNV-1a). */
        fun bookIdWithSize(fileName: String, sizeBytes: Long): String {
            var hash = 0xcbf29ce484222325UL
            val prime = 0x100000001b3UL
            for (b in fileName.encodeToByteArray()) {
                hash = (hash xor b.toUByte().toULong()) * prime
            }
            hash = (hash xor 0UL) * prime
            var remaining = sizeBytes.toULong()
            repeat(8) {
                hash = (hash xor (remaining and 0xffUL)) * prime
                remaining = remaining shr 8
            }
            return hash.toString(16).padStart(16, '0')
        }
    }
}
