package app.versoreader.shared

import app.versoreader.shared.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun motionFollowsDepthPagersOwnTabsAndReducedMotionSuppressesEveryDirection() {
        val path = listOf(
            Destination.Home, Destination.Search, Destination.Details, Destination.Reader,
            Destination.Dictionaries, Destination.Reader, Destination.Library, Destination.Library,
        ).map(::navTarget)
        assertEquals(
            listOf(Motion.None, Motion.Push, Motion.Book, Motion.Push, Motion.Pop, Motion.Book, Motion.None),
            path.zipWithNext { a, b -> a.motionTo(b, reduced = false) },
        )
        assertEquals(Motion.None, navTarget(Destination.Home).motionTo(navTarget(Destination.Library), reduced = false))
        assertEquals(Motion.None, navTarget(Destination.Library).motionTo(navTarget(Destination.Notes), reduced = false))
        path.zipWithNext().forEach { (a, b) -> assertEquals(Motion.None, a.motionTo(b, reduced = true)) }
        assertTrue(shouldSnapPager(firstSync = true, reduced = false))
        assertTrue(shouldSnapPager(firstSync = false, reduced = true))
        assertFalse(shouldSnapPager(firstSync = false, reduced = false))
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

    @Test
    fun interruptedSwipeHasNoSideEffectsAndSettledSwipeReportsOnce() {
        val coordinator = TabPagerCoordinator(Tab.Home)
        coordinator.onUserDragStart()
        assertNull(coordinator.onPagerState(settledPage = 0, isScrollInProgress = true))
        assertNull(coordinator.onPagerState(settledPage = 0, isScrollInProgress = false))
        assertEquals(Tab.Home, coordinator.selectedTab)

        coordinator.onUserDragStart()
        assertNull(coordinator.onPagerState(settledPage = 0, isScrollInProgress = true))
        assertEquals(Tab.Library, coordinator.onPagerState(settledPage = 1, isScrollInProgress = false))
        assertNull(coordinator.onPagerState(settledPage = 1, isScrollInProgress = false))
        assertEquals(Tab.Library, coordinator.selectedTab)

        coordinator.onModelTab(Tab.Library, settledPage = 1)
        coordinator.onUserDragStart()
        assertNull(coordinator.onPagerState(settledPage = 1, isScrollInProgress = true))
        assertNull(coordinator.onPagerState(settledPage = 1, isScrollInProgress = false))
        assertEquals(Tab.Library, coordinator.selectedTab)
    }

    @Test
    fun rapidTapsStayWithTheModelAndUserDragInterruptsProgrammaticScroll() {
        val coordinator = TabPagerCoordinator(Tab.Home)
        coordinator.onModelTab(Tab.Notes, settledPage = 0)
        coordinator.onModelTab(Tab.Library, settledPage = 0)
        assertNull(coordinator.onPagerState(settledPage = 2, isScrollInProgress = false))
        assertEquals(Tab.Library, coordinator.selectedTab)
        assertNull(coordinator.onPagerState(settledPage = 1, isScrollInProgress = false))

        coordinator.onModelTab(Tab.Notes, settledPage = 1)
        coordinator.onModelTab(Tab.Home, settledPage = 1)
        assertNull(coordinator.onPagerState(settledPage = 2, isScrollInProgress = false))
        assertNull(coordinator.onPagerState(settledPage = 0, isScrollInProgress = false))
        assertEquals(Tab.Home, coordinator.selectedTab)

        coordinator.onModelTab(Tab.Notes, settledPage = 0)
        coordinator.onUserDragStart()
        assertEquals(Tab.Home, coordinator.onPagerState(settledPage = 0, isScrollInProgress = false))
        assertEquals(Tab.Home, coordinator.selectedTab)
    }

    @Test
    fun processRestoreNeverLetsAStalePagerOverrideTheModelTab() {
        val restored = TabPagerCoordinator(Tab.Notes).apply {
            onModelTab(Tab.Notes, settledPage = 0)
        }
        assertNull(restored.onPagerState(settledPage = 0, isScrollInProgress = false))
        assertEquals(Tab.Notes, restored.selectedTab)
        assertNull(restored.onPagerState(settledPage = 2, isScrollInProgress = false))
        assertEquals(Tab.Notes, restored.selectedTab)

        restored.onUserDragStart()
        assertEquals(Tab.Library, restored.onPagerState(settledPage = 1, isScrollInProgress = false))
    }

    @Test
    fun swipingIsDisabledInGroupsSearchSelectionAndModals() {
        assertTrue(canSwipeTabs(Tab.Home, false, false, false, false))
        assertFalse(canSwipeTabs(Tab.Home, homeSearchActive = true, false, false, false))
        assertFalse(canSwipeTabs(Tab.Home, false, false, false, false, modal = true))

        assertTrue(canSwipeTabs(Tab.Library, false, false, false, false))
        assertFalse(canSwipeTabs(Tab.Library, false, libraryPathNotEmpty = true, false, false))
        assertFalse(canSwipeTabs(Tab.Library, false, false, librarySearchActive = true, false))
        assertFalse(canSwipeTabs(Tab.Library, false, false, false, librarySelectionActive = true))
        assertFalse(canSwipeTabs(Tab.Library, false, false, false, false, modal = true))

        assertTrue(canSwipeTabs(Tab.Notes, false, false, false, false))
        assertFalse(canSwipeTabs(Tab.Notes, false, false, false, false, modal = true))
    }

    @Test
    fun tabIndicatorFollowsFingerInLtrAndRtlAndClampsToEnds() {
        assertEquals(0f, pagerTabPosition(0, -0.3f, 3))
        assertEquals(0.4f, pagerTabPosition(0, 0.4f, 3), 1e-4f)
        assertEquals(2f, pagerTabPosition(2, 0.5f, 3))

        assertEquals(0f, tabBarStep(0f, 3, rtl = false))
        assertEquals(0.4f, tabBarStep(0.4f, 3, rtl = false), 1e-4f)
        assertEquals(2f, tabBarStep(2f, 3, rtl = false))

        assertEquals(2f, tabBarStep(0f, 3, rtl = true))
        assertEquals(1.6f, tabBarStep(0.4f, 3, rtl = true), 1e-4f)
        assertEquals(1f, tabBarStep(1f, 3, rtl = true))
        assertEquals(0f, tabBarStep(2f, 3, rtl = true))
        assertEquals(2f, tabBarStep(-0.5f, 3, rtl = true))
        assertEquals(0f, tabBarStep(2.5f, 3, rtl = true))
    }

    @Test
    fun onlyTheSelectedSettledPageIsActiveForFocusAndTalkBack() {
        assertTrue(isPagerPageActive(0, Tab.Home, settledPage = 0))
        assertFalse(isPagerPageActive(1, Tab.Home, settledPage = 0))
        assertFalse(isPagerPageActive(2, Tab.Home, settledPage = 0))

        // While animating to Notes, neither the outgoing nor incoming page takes focus.
        assertFalse(isPagerPageActive(0, Tab.Notes, settledPage = 0))
        assertFalse(isPagerPageActive(1, Tab.Notes, settledPage = 0))
        assertFalse(isPagerPageActive(2, Tab.Notes, settledPage = 0))

        // Once settled on Notes, only Notes is active.
        assertFalse(isPagerPageActive(0, Tab.Notes, settledPage = 2))
        assertFalse(isPagerPageActive(1, Tab.Notes, settledPage = 2))
        assertTrue(isPagerPageActive(2, Tab.Notes, settledPage = 2))
    }
}
