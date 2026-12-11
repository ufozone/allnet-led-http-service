package com.allnet.ledhttpservice

import org.junit.Assert.*
import org.junit.Test

class LedControllerTest {

    @Test
    fun testSetLedResultTypes() {
        val successSync = SetLedResult.Success(mode = "red", pending = false)
        val successDeferred = SetLedResult.Success(mode = "red", pending = true)
        val invalidWake = SetLedResult.InvalidWake
        val invalidMode = SetLedResult.InvalidMode
        val failed = SetLedResult.ExecutionFailed("Failed")

        assertEquals("red", successSync.mode)
        assertFalse(successSync.pending)

        assertEquals("red", successDeferred.mode)
        assertTrue(successDeferred.pending)

        assertEquals(SetLedResult.InvalidWake, invalidWake)
        assertEquals(SetLedResult.InvalidMode, invalidMode)
        assertEquals("Failed", failed.message)
    }

    @Test
    fun testAvailableModes() {
        val modes = LedController.getAvailableModes()
        assertTrue(modes.contains("off"))
        assertTrue(modes.contains("on"))
        assertTrue(modes.contains("red"))
        assertTrue(modes.contains("green"))
        assertTrue(modes.contains("blue"))
        assertTrue(modes.contains("white"))
        assertTrue(modes.contains("dim_up"))
        assertTrue(modes.contains("dim_down"))
        assertTrue(modes.contains("flash"))
        assertTrue(modes.contains("strobe"))
        assertTrue(modes.contains("fade"))
        assertTrue(modes.contains("smooth"))
    }

    @Test
    fun testTimingConstants() {
        assertEquals(800L, LedController.DELAY_SCREEN_ON_SETTLE)
    }
}
