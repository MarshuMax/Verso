package app.versoreader.shared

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
    fun motionFollowsDepthAndReducedMotionSuppressesEveryDirection() {
        val path = listOf(
            Destination.Home, Destination.Search, Destination.Details, Destination.Reader,
            Destination.Dictionaries, Destination.Reader, Destination.Library, Destination.Library,
        )
        assertEquals(
            listOf(Motion.Tab, Motion.Push, Motion.Book, Motion.Push, Motion.Pop, Motion.Book, Motion.None),
            path.zipWithNext { a, b -> a.motionTo(b, reduced = false) },
        )
        path.zipWithNext().forEach { (a, b) -> assertEquals(Motion.None, a.motionTo(b, reduced = true)) }
    }
}
