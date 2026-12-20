package app.versoreader.shared.reader

import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.TapZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderTurnsTest {
    @Test
    fun edgeAndHalfZonesTurnByBookDirectionAndLeftHandedMirrorsThem() {
        val cases = listOf(
            Triple(0.1f to 0.5f, false to TapZone.Standard, ReaderTapAction.Back),
            Triple(0.9f to 0.5f, false to TapZone.Standard, ReaderTapAction.Forward),
            Triple(0.1f to 0.5f, true to TapZone.Standard, ReaderTapAction.Forward),
            Triple(0.9f to 0.5f, true to TapZone.Standard, ReaderTapAction.Back),
            // Left-handed is the opposite side of Standard at the same book direction.
            Triple(0.1f to 0.5f, false to TapZone.Mirrored, ReaderTapAction.Forward),
            Triple(0.9f to 0.5f, false to TapZone.Mirrored, ReaderTapAction.Back),
            Triple(0.1f to 0.5f, true to TapZone.Mirrored, ReaderTapAction.Back),
            Triple(0.9f to 0.5f, true to TapZone.Mirrored, ReaderTapAction.Forward),
            Triple(0.45f to 0.1f, false to TapZone.Halves, ReaderTapAction.Back),
            Triple(0.55f to 0.1f, false to TapZone.Halves, ReaderTapAction.Forward),
            Triple(0.45f to 0.1f, true to TapZone.Halves, ReaderTapAction.Forward),
            Triple(0.55f to 0.1f, true to TapZone.Halves, ReaderTapAction.Back),
            // The edge boundaries are not back; the side past the box is forward.
            Triple(0.3f to 0.1f, false to TapZone.Standard, ReaderTapAction.Forward),
            Triple(0.7f to 0.1f, true to TapZone.Standard, ReaderTapAction.Forward),
        )
        for ((point, state, expected) in cases) {
            val (x, y) = point
            val (rtl, zone) = state
            assertEquals(
                expected,
                readerTapAction(x, y, rtl, zone),
                "x=$x y=$y rtl=$rtl zone=$zone",
            )
        }
    }

    @Test
    fun theMiddleBoxAndSwipeOnlyShowControls() {
        assertEquals(ReaderTapAction.Menu, readerTapAction(0.5f, 0.5f, rtl = false, TapZone.Standard))
        assertEquals(ReaderTapAction.Menu, readerTapAction(0.3f, 0.3f, rtl = true, TapZone.Standard))
        assertEquals(ReaderTapAction.Menu, readerTapAction(0.7f, 0.7f, rtl = true, TapZone.Mirrored))
        // Outside the middle box, the same x is forward instead of showing controls.
        assertEquals(ReaderTapAction.Forward, readerTapAction(0.5f, 0.1f, rtl = false, TapZone.Standard))
        assertEquals(ReaderTapAction.Forward, readerTapAction(0.5f, 0.9f, rtl = true, TapZone.Standard))
        for (rtl in listOf(false, true)) {
            for (point in listOf(0.1f to 0.5f, 0.5f to 0.5f, 0.9f to 0.5f)) {
                assertEquals(
                    ReaderTapAction.Menu,
                    readerTapAction(point.first, point.second, rtl, TapZone.SwipeOnly),
                )
            }
        }
    }

    @Test
    fun chapterTargetsStepBetweenChapterStartsAndStopAtTheEdges() {
        val entries = listOf(
            ContentsEntry("One", 1, 0, "/c1"),
            ContentsEntry("Two", 1, 20, "/c2"),
            ContentsEntry("Three", 1, 40, "/c3"),
        )
        assertEquals(entries[1], chapterTarget(entries, 45, forward = false))
        assertEquals(entries[0], chapterTarget(entries, 10, forward = false))
        assertEquals(entries[2], chapterTarget(entries, 30, forward = true))
        assertNull(chapterTarget(entries, 45, forward = true))
        assertNull(chapterTarget(entries, 40, forward = true))
        assertNull(chapterTarget(entries, 0, forward = false))
        assertNull(chapterTarget(emptyList(), 0, forward = true))
    }

    @Test
    fun volumeKeysTurnOncePerPressAndOnlyWhileReading() {
        assertEquals(
            VolumeKeyAction.TurnForward,
            volumeKeyAction(ReaderVolumeKey.Down, down = true, repeat = false, enabled = true, readerTopmost = true),
        )
        assertEquals(
            VolumeKeyAction.TurnBack,
            volumeKeyAction(ReaderVolumeKey.Up, down = true, repeat = false, enabled = true, readerTopmost = true),
        )
        for (key in ReaderVolumeKey.entries) {
            assertEquals(
                VolumeKeyAction.Consume,
                volumeKeyAction(key, down = true, repeat = true, enabled = true, readerTopmost = true),
                "auto-repeat is consumed without another turn",
            )
            assertEquals(
                VolumeKeyAction.Consume,
                volumeKeyAction(key, down = false, repeat = false, enabled = true, readerTopmost = true),
                "the release is consumed with its press",
            )
            assertEquals(
                VolumeKeyAction.System,
                volumeKeyAction(key, down = true, repeat = false, enabled = false, readerTopmost = true),
                "off passes the key to the system",
            )
            assertEquals(
                VolumeKeyAction.System,
                volumeKeyAction(key, down = true, repeat = false, enabled = true, readerTopmost = false),
                "outside the reader the key reaches the system",
            )
            assertEquals(
                VolumeKeyAction.System,
                volumeKeyAction(key, down = false, repeat = false, enabled = false, readerTopmost = false),
            )
        }
    }

    @Test
    fun swipesTurnForwardWithTheBookDirection() {
        assertEquals(true, swipeTurnsForward(-10f, rtl = false))
        assertEquals(false, swipeTurnsForward(10f, rtl = false))
        assertEquals(true, swipeTurnsForward(10f, rtl = true))
        assertEquals(false, swipeTurnsForward(-10f, rtl = true))
        assertEquals(false, swipeTurnsForward(0f, rtl = false))
        assertEquals(false, swipeTurnsForward(0f, rtl = true))
    }
}
