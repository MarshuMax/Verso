package app.versoreader.shared.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    @Test
    fun reducedMotionTurnsOffTheSharedSwap() {
        assertTrue(motionMillis(reducedMotion = false) > 0)
        assertEquals(0, motionMillis(reducedMotion = true))
    }
}
