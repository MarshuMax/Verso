package app.versoreader.shared

import app.versoreader.shared.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NavigationTest {
    @Test
    fun rapidTabChangesRestoreLibraryDepthAndOnlyTheTopSurfaceWins() {
        fun top(tab: Tab, reader: Boolean = false, dictionaries: Boolean = false) =
            destination(tab, group = true, search = true, stats = false, details = false, reader, dictionaries)

        assertEquals(
            listOf(Destination.Search, Destination.Notes, Destination.Home, Destination.Search),
            listOf(Tab.Library, Tab.Notes, Tab.Home, Tab.Library).map { top(it) },
        )
        assertEquals(Destination.Dictionaries, top(Tab.Library, reader = true, dictionaries = true))
        assertEquals(Destination.Reader, top(Tab.Library, reader = true))
        assertEquals(Destination.Home, top(Tab.Library.returnTab(external = true)))
        assertEquals(Destination.Search, top(Tab.Library.returnTab(external = false)))
    }

    @Test
    fun homeSearchSitsOverHomeWhileLibrarySearchStaysOnLibrary() {
        assertEquals(
            Destination.HomeSearch,
            destination(Tab.Home, false, false, false, false, false, false, homeSearch = true),
        )
        assertEquals(Tab.Home, Destination.HomeSearch.tab)
        assertEquals(Tab.Library, Destination.Search.tab)
        val home = navTarget(Destination.Home)
        val search = navTarget(Destination.HomeSearch)
        assertEquals(Motion.Push, home.motionTo(search, reduced = false))
        assertEquals(Motion.Pop, search.motionTo(home, reduced = false))
    }

    @Test
    fun backOnlyCommitsOnCompletionAndCancellationResetsThePreview() = runTest {
        var pops = 0
        val frames = mutableListOf<Float>()
        assertFailsWith<CancellationException> {
            commitBack(flow { emit(.7f); throw CancellationException() }, frames::add) { pops++ }
        }
        assertEquals(listOf(.7f, 0f), frames)
        assertEquals(0, pops)
        commitBack(flowOf(.5f, 1f), frames::add) { pops++ }
        assertEquals(1, pops)
    }

    @Test
    fun settingsPagesSitOverHomeAndTheReaderAndDictionariesSitOverSettings() {
        fun top(reader: Boolean = false, dictionaries: Boolean = false, settings: SettingsPage? = null, depth: Int = 0) =
            navTarget(
                destination(
                    Tab.Home, group = true, search = true, stats = false, details = false,
                    reader = reader, dictionaries = dictionaries, settings = settings,
                ),
                settings, depth,
            )

        assertEquals(
            Destination.Settings,
            destination(Tab.Home, false, false, false, false, false, false, SettingsPage.Root),
        )
        assertEquals(Destination.Settings, top(settings = SettingsPage.Root, depth = 1).destination)
        assertEquals(SettingsPage.Root, top(settings = SettingsPage.Root, depth = 1).page)
        assertEquals(Destination.Settings, top(reader = true, settings = SettingsPage.Text, depth = 3).destination)
        assertEquals(SettingsPage.Text, top(reader = true, settings = SettingsPage.Text, depth = 3).page)
        assertEquals(Destination.Dictionaries, top(dictionaries = true, settings = SettingsPage.Root, depth = 1).destination)

        val home = navTarget(Destination.Home)
        val root = navTarget(Destination.Settings, SettingsPage.Root, depth = 1)
        val reading = navTarget(Destination.Settings, SettingsPage.Reading, depth = 2)
        val text = navTarget(Destination.Settings, SettingsPage.Text, depth = 3)
        val reader = navTarget(Destination.Reader)
        val dictionaries = navTarget(Destination.Dictionaries)
        val path = listOf(
            home, root, reading, text, reading, reader, reading, reader, home,
            root, dictionaries, root,
        )
        assertEquals(
            listOf(
                Motion.Push, Motion.Push, Motion.Push, Motion.Pop, Motion.Pop, Motion.Push,
                Motion.Pop, Motion.Book, Motion.Push, Motion.Push, Motion.Pop,
            ),
            path.zipWithNext { a, b -> a.motionTo(b, reduced = false) },
        )
    }

    @Test
    fun motionFollowsDepthAndReducedMotionSuppressesEveryDirection() {
        val path = listOf(
            Destination.Home, Destination.Search, Destination.Details, Destination.Reader,
            Destination.Dictionaries, Destination.Reader, Destination.Library, Destination.Library,
        ).map(::navTarget)
        assertEquals(
            listOf(Motion.Tab, Motion.Push, Motion.Book, Motion.Push, Motion.Pop, Motion.Book, Motion.None),
            path.zipWithNext { a, b -> a.motionTo(b, reduced = false) },
        )
        path.zipWithNext().forEach { (a, b) -> assertEquals(Motion.None, a.motionTo(b, reduced = true)) }
    }

    @Test
    fun eachLibraryPathLevelSlidesDirectionally() {
        val root = navTarget(Destination.Library)
        val one = navTarget(Destination.Group, libraryDepth = 1)
        val two = navTarget(Destination.Group, libraryDepth = 2)
        assertEquals(
            listOf(Motion.Push, Motion.Push, Motion.Pop, Motion.Pop),
            listOf(root, one, two, one, root).zipWithNext { a, b -> a.motionTo(b, reduced = false) },
        )
    }
}
