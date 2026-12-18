package app.versoreader.shared.dictionaries

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BatteryReading
import app.versoreader.shared.core.InstalledDictionary
import app.versoreader.shared.core.PackError
import app.versoreader.shared.core.PackFailure
import app.versoreader.shared.core.PackInfo
import app.versoreader.shared.core.PackKind
import app.versoreader.shared.core.PackStep
import app.versoreader.shared.core.PackVariant
import app.versoreader.shared.core.PackWorking
import app.versoreader.shared.core.PacksSnapshot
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DictionariesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var battery = BatteryReading(percent = 80, charging = false)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aFinishedDownloadMovesThePackToInstalled() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = DictionariesViewModel(core) { battery }
        core.packs.value = snapshot(
            catalog = listOf(pack("en-de"), pack("en-fr")),
            working = PackWorking("en-de", PackStep.Downloading(done = 5_000_000, total = 20_000_000)),
        )
        viewModel.open()
        advanceUntilIdle()
        val during = viewModel.state.value
        assertEquals(1, core.packRefreshes)
        assertEquals(listOf("en-de", "en-fr"), during.available.map { it.pack.id })
        assertEquals(PackJob.Working(PackStep.Downloading(5_000_000, 20_000_000)), during.available.first().job)
        assertTrue(during.installed.isEmpty())

        val done = pack("en-de", installedVersion = "1")
        core.packs.value = snapshot(
            catalog = listOf(done, pack("en-fr")),
            installed = listOf(done),
            dictionaries = listOf(InstalledDictionary("d1", "English–German", "en-de", 1200, enabled = true, unreadable = false)),
        )
        advanceUntilIdle()
        val after = viewModel.state.value
        assertEquals(listOf("en-fr"), after.available.map { it.pack.id })
        assertEquals(listOf("English–German"), after.installed.map { it.name })
        assertEquals("en-de", after.installed.single().packId)
        assertNull(after.installed.single().job)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun installPassesTheBatteryAndARefusalStaysOnThePack() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = DictionariesViewModel(core) { battery }
        core.packs.value = snapshot(catalog = listOf(pack("en-de")))
        advanceUntilIdle()
        viewModel.install("en-de")
        advanceUntilIdle()
        assertEquals(listOf("en-de" to BatteryReading(80, false)), core.installs)

        val refusal = PackError.LowBattery(percent = 9, minimum = 15)
        core.packs.value = snapshot(catalog = listOf(pack("en-de")), failed = listOf(PackFailure("en-de", refusal)))
        advanceUntilIdle()
        assertEquals(PackJob.Failed(refusal), viewModel.state.value.available.single().job)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun removingAsksFirstAndTheDictionaryCanBeSwitchedOff() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = DictionariesViewModel(core) { battery }
        val installed = pack("en-de", installedVersion = "1")
        core.packs.value = snapshot(
            catalog = listOf(installed),
            installed = listOf(installed),
            dictionaries = listOf(InstalledDictionary("d1", "English–German", "en-de", null, enabled = true, unreadable = false)),
        )
        advanceUntilIdle()
        viewModel.setEnabled("d1", false)
        viewModel.askRemove("en-de")
        advanceUntilIdle()
        assertEquals(listOf("d1" to false), core.enabledChanges)
        assertEquals("en-de", viewModel.state.value.confirmRemove?.id)
        assertTrue(core.removedPacks.isEmpty())

        viewModel.confirmRemove()
        advanceUntilIdle()
        assertEquals(listOf("en-de"), core.removedPacks)
        assertNull(viewModel.state.value.confirmRemove)
        viewModel.viewModelScope.cancel()
    }

    private fun snapshot(
        catalog: List<PackInfo>? = emptyList(),
        installed: List<PackInfo> = emptyList(),
        dictionaries: List<InstalledDictionary> = emptyList(),
        working: PackWorking? = null,
        failed: List<PackFailure> = emptyList(),
    ) = PacksSnapshot(
        revision = 1,
        catalog = catalog,
        fetching = false,
        catalogError = null,
        installed = installed,
        dictionaries = dictionaries,
        working = working,
        queued = emptyList(),
        failed = failed,
    )

    private fun pack(id: String, installedVersion: String? = null) = PackInfo(
        id = id,
        version = "1",
        name = "Pack $id",
        description = "",
        kind = PackKind.Dictionary,
        languageFrom = "en",
        languageTo = "de",
        variant = PackVariant.Full,
        downloadBytes = 20_000_000,
        unpackedBytes = 60_000_000,
        licence = "CC BY-SA",
        installedVersion = installedVersion,
        updateAvailable = false,
    )
}
