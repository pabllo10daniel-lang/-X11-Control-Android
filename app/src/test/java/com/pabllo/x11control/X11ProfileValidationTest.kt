package com.pabllo.x11control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class X11ProfileValidationTest {
    private fun profile(
        dpi: List<Int> = listOf(800, 1600, 2400, 3200, 5000, 22000),
        hz: Int = 1000
    ) = X11Profile("FPS", dpi, 2, false, false, hz, 1, 0, 255, 0, 6, 8, 4,
        listOf("left", "right", "middle", "forward", "back"))

    @Test fun acceptsCompleteSupportedProfile() { assertTrue(profile().validate()) }
    @Test fun rejectsIncompleteDpiStages() { assertFalse(profile(dpi = listOf(800, 1600)).validate()) }
    @Test fun rejectsUnsupportedPollingRate() { assertFalse(profile(hz = 2000).validate()) }
    @Test fun rejectsDpiOutsideFirmwareRange() { assertFalse(profile(dpi = listOf(800, 1600, 2400, 3200, 5000, 22500)).validate()) }
}
