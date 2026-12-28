package com.pabllo.x11control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDiagnosticsTest {
    @Test
    fun recognizesOnlyObservedExternalCompxWirelessReceiver() {
        assertTrue(isObservedCompxWirelessReceiver(0x3554, 0xF5D5, true))
        assertFalse(isObservedCompxWirelessReceiver(0x3554, 0xF55D, true))
        assertFalse(isObservedCompxWirelessReceiver(0x3554, 0xF55E, true))
        assertFalse(isObservedCompxWirelessReceiver(0x3554, 0xF5D5, false))
        assertFalse(isObservedCompxWirelessReceiver(0x25A7, 0xFA6C, true))
    }
}
