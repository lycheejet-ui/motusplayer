package com.motusplayer.core

import com.motusplayer.core.model.CAR_MODE_SCALE
import com.motusplayer.core.model.CarModeRules
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.MAX_UI_SCALE
import com.motusplayer.core.model.MIN_UI_SCALE
import com.motusplayer.core.model.clampUiScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 车机模式纯函数规则（PLAYER_SPEC「UI Scale System」/ Coding Rule #9）。
 */
class CarModeRulesTest {

    @Test
    fun `enabling backs up current scale and applies 1_6`() {
        val base = GlobalSettings(uiScaleFactor = 1.3f)

        val on = CarModeRules.toggle(base, enabled = true)

        assertTrue(on.carModeEnabled)
        assertEquals(1.3f, on.previousScaleFactor, 0.001f)
        assertEquals(CAR_MODE_SCALE, on.uiScaleFactor, 0.001f)
    }

    @Test
    fun `enabling turns off all three gestures`() {
        val on = CarModeRules.toggle(GlobalSettings(), enabled = true)

        assertFalse(on.brightnessGestureEnabled)
        assertFalse(on.volumeGestureEnabled)
        assertFalse(on.seekGestureEnabled)
    }

    @Test
    fun `disabling restores backed up scale not hardcoded 1f`() {
        val on = CarModeRules.toggle(GlobalSettings(uiScaleFactor = 1.3f), enabled = true)

        val off = CarModeRules.toggle(on, enabled = false)

        assertFalse(off.carModeEnabled)
        assertEquals(1.3f, off.uiScaleFactor, 0.001f)
    }

    @Test
    fun `disabling restores user gesture preferences`() {
        val base = GlobalSettings(
            volumeGestureEnabled = false,
            seekGestureEnabled = false
        )

        val off = CarModeRules.toggle(CarModeRules.toggle(base, enabled = true), enabled = false)

        assertTrue(off.brightnessGestureEnabled)
        assertFalse(off.volumeGestureEnabled)
        assertFalse(off.seekGestureEnabled)
    }

    @Test
    fun `toggle is idempotent`() {
        val on = CarModeRules.toggle(GlobalSettings(), enabled = true)
        val off = GlobalSettings()

        assertSame(on, CarModeRules.toggle(on, enabled = true))
        assertSame(off, CarModeRules.toggle(off, enabled = false))
    }

    @Test
    fun `scale is clamped to supported range`() {
        assertEquals(MIN_UI_SCALE, clampUiScale(0.1f), 0.001f)
        assertEquals(MAX_UI_SCALE, clampUiScale(9f), 0.001f)
        assertEquals(1.2f, clampUiScale(1.2f), 0.001f)
    }

    @Test
    fun `out of range previous scale is clamped on restore`() {
        val corrupted = GlobalSettings(carModeEnabled = true, previousScaleFactor = 5f)

        val off = CarModeRules.toggle(corrupted, enabled = false)

        assertEquals(MAX_UI_SCALE, off.uiScaleFactor, 0.001f)
    }
}
