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
    fun testAvailableModesExcludesDimBrightness() {
        val modes = LedController.getAvailableModes()
        assertTrue(modes.contains("off"))
        assertTrue(modes.contains("on"))
        assertTrue(modes.contains("red"))
        assertTrue(modes.contains("green"))
        assertTrue(modes.contains("blue"))
        assertTrue(modes.contains("white"))

        // dim_up and dim_down must remain disabled in public API
        assertFalse(modes.contains("dim_up"))
        assertFalse(modes.contains("dim_down"))
    }

    @Test
    fun testProvenTimingConstants() {
        assertEquals(4000L, LedController.DEFAULT_SCREEN_SETTLE_DELAY_MS)
        assertEquals(250L, LedController.ACTIVE_DISPLAY_DELAY_MS)
        assertEquals(500L, LedController.POST_ON_DELAY_MS)
        assertEquals(250L, LedController.POST_WAKE_REPEAT_DELAY_MS)
    }

    @Test
    fun testSettingsValidation() {
        // Port validation
        assertTrue(SettingsManager.DEFAULT_HTTP_PORT in 1024..65535)

        // Settle delay range validation
        assertTrue(SettingsManager.DEFAULT_SETTLE_DELAY_MS in 1000L..30000L)

        // Device name
        assertEquals("ALLNET LED HTTP Service", SettingsManager.DEFAULT_DEVICE_NAME)
    }
}
