package app.versoreader.shared.settings

import app.versoreader.shared.core.ImportError
import app.versoreader.shared.core.LinkedFailure
import app.versoreader.shared.core.LinkedFolder
import app.versoreader.shared.core.LinkedFolderScan
import app.versoreader.shared.core.LinkedProblem
import app.versoreader.shared.core.LinkedScan
import app.versoreader.shared.core.LinkedStep
import app.versoreader.shared.test.FakeVersoCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsPagesTest {
    @Test
    fun helpPagesCarryTheRealVersionAndSourceLink() {
        val about = settingsPage(SettingsPage.HelpAndAbout, settings = null, version = "1.2.3")
        val version = about.rows.filterIsInstance<SettingInfo>().single { it.id == SettingIds.Version }
        assertEquals("1.2.3", (version.value as SettingText.Raw).value)

        for (page in listOf(SettingsPage.License, SettingsPage.Credits)) {
            val data = settingsPage(page, settings = null)
            assertTrue(data.rows.any { it is SettingParagraph }, "$page explains the license")
            val link = data.rows.filterIsInstance<SettingLink>().single()
            assertEquals(SOURCE_URL, link.url)
            assertEquals("https://github.com/ShaderCompilation/Verso", link.url)
        }
        val guide = settingsPage(SettingsPage.Guide, settings = null)
        assertTrue(guide.rows.count { it is SettingHeading } >= 3)
        assertTrue(guide.rows.count { it is SettingParagraph } >= 3)
    }

    @Test
    fun homeAndLibraryShowsTheHomeStatisticsSwitchUnderStatistics() {
        val settings = FakeVersoCore().phoneSettings.copy(showReadingStats = false)
        val page = settingsPage(SettingsPage.HomeAndLibrary, settings = settings)
        val heading = page.rows.filterIsInstance<SettingHeading>().first()
        assertEquals("settings-home-statistics", (heading.name as SettingText.Key).id)
        val toggle = page.rows.filterIsInstance<SettingSwitch>().first { it.id == SettingIds.ShowReadingStats }
        assertEquals(false, toggle.checked)
        assertEquals(SettingIcon.Chart, toggle.icon)
        assertEquals("settings-show-reading-stats", (toggle.name as SettingText.Key).id)
        assertEquals("settings-show-reading-stats-hint", (toggle.hint as SettingText.Key).id)
        val previews = page.rows.filterIsInstance<SettingChoice>().single { it.id == SettingIds.CollectionPreviews }
        assertEquals("mosaics", previews.selected)
        assertEquals(listOf("mosaics", "stacks"), previews.options.map { it.value })
        val seriess = page.rows.filterIsInstance<SettingSwitch>().first { it.id == SettingIds.SeriesBadges }
        val formats = page.rows.filterIsInstance<SettingSwitch>().first { it.id == SettingIds.FormatBadges }
        assertTrue(seriess.checked && formats.checked)
        assertEquals(SettingIcon.Library, seriess.icon)
        assertEquals(SettingIcon.File, formats.icon)
    }

    @Test
    fun filesAndDiscoveryShowsFolderStatesSkipsAndExplainsOriginalsAndCopies() {
        val folder = LinkedFolder(
            uri = "content://books/tree/a", authority = "books", label = "Novels",
        )
        val scan = LinkedScan(
            running = true,
            found = 4,
            folders = listOf(
                LinkedFolderScan(
                    folder = folder,
                    step = LinkedStep.Done,
                    problem = LinkedProblem.Access,
                ),
            ),
            failed = 3,
            failures = listOf(
                LinkedFailure("books", "bad", "bad.epub", ImportError.InvalidBook("zip")),
            ),
        )
        val discovery = DiscoverySettings(
            folders = listOf(folder),
            scan = scan,
            bookCount = 5,
            linkedBooks = 4,
            managedBooks = 1,
        )
        val page = settingsPage(SettingsPage.FilesAndDiscovery, settings = null, discovery = discovery)
        val headingValue = page.rows.filterIsInstance<SettingHeading>().first().name as SettingText.Key
        assertEquals("discovery-finding", headingValue.id)
        assertEquals("4", headingValue.args["count"])
        val actions = page.rows.filterIsInstance<SettingAction>()
        assertEquals(listOf(SettingIds.DiscoveryStop, SettingIds.DiscoveryAddFolder), actions.map { it.id })
        val folderRow = page.rows.filterIsInstance<SettingFolder>().single()
        assertEquals("books", folderRow.folder.authority)
        assertTrue(folderRow.canReconnect)
        assertEquals("discovery-folder-access", (folderRow.hint as SettingText.Key).id)
        val skipped = page.rows.filterIsInstance<SettingPageRow>().single { it.id == SettingIds.DiscoverySkipped }
        assertEquals(SettingsPage.SkippedFiles, (skipped.target as SettingsTarget.Page).page)
        val skippedValue = skipped.value as SettingText.Count
        assertEquals("discovery-skipped-count", skippedValue.id)
        assertEquals(3, skippedValue.count)
        val originals = page.rows.filterIsInstance<SettingInfo>().first { it.id == SettingIds.DiscoveryOriginals }
        val copies = page.rows.filterIsInstance<SettingInfo>().first { it.id == SettingIds.DiscoveryCopies }
        val originalValue = originals.value as SettingText.Count
        assertEquals("discovery-books", originalValue.id)
        assertEquals(4, originalValue.count)
        assertEquals("discovery-originals-file-actions", (originals.hint as SettingText.Key).id)
        assertEquals("discovery-copies-hint", (copies.hint as SettingText.Key).id)
        val copiesValue = copies.value as SettingText.Count
        assertEquals("discovery-books", copiesValue.id)
        assertEquals(1, copiesValue.count)

        // A healthy folder offers reconnect only when the scan has a problem; unlink is in its sheet.
        val healthy = settingsPage(
            SettingsPage.FilesAndDiscovery,
            settings = null,
            discovery = DiscoverySettings(folders = listOf(folder)),
        ).rows.filterIsInstance<SettingFolder>().single()
        assertTrue(!healthy.canReconnect)
        assertEquals("discovery-folder-not-scanned", (healthy.hint as SettingText.Key).id)
    }

    @Test
    fun filesAndDiscoveryShowsReadingProgressStopAndWaitingFiles() {
        val folder = LinkedFolder("content://books/tree/a", "books", "Novels")
        val scan = LinkedScan(
            running = false,
            unread = 3,
            waiting = 2,
            folders = listOf(LinkedFolderScan(folder, LinkedStep.Done)),
        )
        val page = settingsPage(
            SettingsPage.FilesAndDiscovery,
            settings = null,
            discovery = DiscoverySettings(folders = listOf(folder), scan = scan, bookCount = 8),
        )
        val heading = page.rows.filterIsInstance<SettingHeading>().first().name as SettingText.Key
        assertEquals("discovery-reading", heading.id)
        assertEquals("3", heading.args["count"])
        val actions = page.rows.filterIsInstance<SettingAction>()
        assertEquals(listOf(SettingIds.DiscoveryStop, SettingIds.DiscoveryAddFolder), actions.map { it.id })
        val waiting = page.rows.filterIsInstance<SettingNote>().single { it.id == SettingIds.DiscoveryWaiting }
        val waitingValue = waiting.name as SettingText.Count
        assertEquals("discovery-waiting", waitingValue.id)
        assertEquals(2, waitingValue.count)
    }
}
