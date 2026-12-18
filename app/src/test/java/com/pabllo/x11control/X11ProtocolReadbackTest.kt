package com.pabllo.x11control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class X11ProtocolReadbackTest {
    @Test
    fun decodesSixDpiStagesIncludingHighRange() {
        val expected = listOf(400, 1600, 2400, 3200, 5000, 22000)
        val colors = List(6) { intArrayOf(20, 40, 60) }
        val report = X11Protocol.dpiReport(expected, 6, angleSnap = true, rippleControl = false, stageColors = colors)

        val decoded = X11Protocol.decodeDpiReadback(report)

        assertNotNull(decoded)
        assertEquals(expected, decoded!!.stages)
        assertEquals(6, decoded.activeStage)
        assertEquals(true, decoded.angleSnap)
        assertEquals(false, decoded.rippleControl)
    }

    @Test
    fun decodesHighDpiSensorCodeRanges() {
        val expected = listOf(400, 10100, 11000, 15000, 20000, 22000)
        val report = X11Protocol.dpiReport(
            expected,
            6,
            angleSnap = false,
            rippleControl = true,
            stageColors = List(6) { intArrayOf(10, 20, 30) }
        )

        assertEquals(expected, X11Protocol.decodeDpiReadback(report)?.stages)
    }

    @Test
    fun rejectsDpiReportWithInvalidChecksum() {
        val report = X11Protocol.dpiReport(
            listOf(800, 1600, 2400, 3200, 5000, 22000),
            2,
            angleSnap = false,
            rippleControl = false,
            stageColors = List(6) { intArrayOf(0, 255, 0) }
        )
        report[10] = (report[10].toInt() xor 0x01).toByte()

        assertNull(X11Protocol.decodeDpiReadback(report))
    }

    @Test
    fun decodesLightingReportAndRgbValues() {
        val report = X11Protocol.lightingReport(1, 6, 7, 12, 128, 240, 5, 30, 4)
        val decoded = X11Protocol.decodeLightingReadback(report)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.mode)
        assertEquals(6, decoded.speed)
        assertEquals(7, decoded.brightness)
        assertEquals(12, decoded.red)
        assertEquals(128, decoded.green)
        assertEquals(240, decoded.blue)
        assertEquals(5, decoded.sleepMinutes)
        assertEquals(30, decoded.deepSleepMinutes)
        assertEquals(4, decoded.debounce)
    }

    @Test
    fun decodesKnownFactoryLightingReportFixture() {
        // Known factory-state fixture built from fields documented by the upstream protocol.
        val report = byteArrayOf(
            0x05, 0x0F, 0x01, 0x00, 0x03, 0xA8.toByte(),
            0x00, 0xFF.toByte(), 0x00, 0x01, 0x04, 0x01, 0xAF.toByte(), 0x00, 0x00
        )
        val decoded = X11Protocol.decodeLightingReadback(report)
        assertNotNull(decoded)
        assertEquals(0, decoded!!.mode)
        assertEquals(6, decoded.speed)
        assertEquals(8, decoded.brightness)
        assertEquals(0, decoded.red)
        assertEquals(255, decoded.green)
        assertEquals(0, decoded.blue)
        assertEquals(1, decoded.sleepMinutes)
        assertEquals(10, decoded.deepSleepMinutes)
        assertEquals(4, decoded.debounce)
    }

    @Test
    fun rejectsLightingReportWithInvalidChecksum() {
        val report = X11Protocol.lightingReport(1, 6, 8, 0, 255, 0, 1, 10, 4)
        report[8] = (report[8].toInt() xor 1).toByte()
        assertNull(X11Protocol.decodeLightingReadback(report))
    }

    @Test
    fun identifiesX11OnlyFromPassiveInputReport() {
        assertEquals(true, X11Protocol.isX11InputReport(byteArrayOf(0x03, 0x55, 0x40, 0x03, 0x64)))
        assertEquals(false, X11Protocol.isX11InputReport(byteArrayOf(0x0B, 0x08, 0x01, 0x12)))
        assertEquals(false, X11Protocol.isX11InputReport(byteArrayOf(0x03, 0x07, 0x40, 0x03, 0x64)))
    }

    @Test
    fun decodesPollingRates() {
        assertEquals(125, X11Protocol.decodePollingRate(X11Protocol.pollingReport(125)))
        assertEquals(250, X11Protocol.decodePollingRate(X11Protocol.pollingReport(250)))
        assertEquals(500, X11Protocol.decodePollingRate(X11Protocol.pollingReport(500)))
        assertEquals(1000, X11Protocol.decodePollingRate(X11Protocol.pollingReport(1000)))
    }
}
