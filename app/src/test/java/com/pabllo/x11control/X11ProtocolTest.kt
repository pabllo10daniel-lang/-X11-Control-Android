package com.pabllo.x11control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class X11ProtocolTest {
    private fun u(value: Byte): Int = value.toInt() and 0xFF

    private fun assertChecksum(report: ByteArray, start: Int, checksumIndex: Int) {
        val sum = (start until checksumIndex).sumOf { u(report[it]) } and 0xFFFF
        assertEquals((sum ushr 8) and 0xFF, u(report[checksumIndex]))
        assertEquals(sum and 0xFF, u(report[checksumIndex + 1]))
    }

    @Test
    fun pollingReportsMatchDocumentedCodesAndComplement() {
        val expectedCodes = mapOf(125 to 0x08, 250 to 0x04, 500 to 0x02, 1000 to 0x01)
        expectedCodes.forEach { (hz, code) ->
            val report = X11Protocol.pollingReport(hz)
            assertEquals(9, report.size)
            assertEquals(0x06, u(report[0]))
            assertEquals(0x09, u(report[1]))
            assertEquals(0x01, u(report[2]))
            assertEquals(code, u(report[3]))
            assertEquals(code xor 0xFF, u(report[4]))
        }
    }

    @Test
    fun dpiReportHasSixEnabledStagesActiveStageAndValidChecksum() {
        val colors = listOf(
            intArrayOf(255, 0, 0), intArrayOf(0, 255, 0), intArrayOf(0, 0, 255),
            intArrayOf(255, 255, 0), intArrayOf(0, 255, 255), intArrayOf(255, 0, 255)
        )
        val report = X11Protocol.dpiReport(
            listOf(800, 1600, 2400, 3200, 5000, 22000),
            activeStage = 4,
            angleSnap = true,
            rippleControl = false,
            stageColors = colors
        )

        assertEquals(56, report.size)
        assertEquals(0x04, u(report[0]))
        assertEquals(0x38, u(report[1]))
        assertEquals(0x01, u(report[2]))
        assertEquals(1, u(report[3]))
        assertEquals(0, u(report[4]))
        assertEquals(0x3F, u(report[5]))
        assertEquals(0x20, u(report[6]))
        assertEquals(0x20, u(report[7]))
        assertEquals(4, u(report[24]))
        assertEquals(255, u(report[25]))
        assertEquals(255, u(report[26 + 3]))
        assertEquals(0x02, u(report[49]))
        assertChecksum(report, 3, 50)
    }

    @Test
    fun lightingReportPacksRgbSleepDebounceAndChecksum() {
        val report = X11Protocol.lightingReport(
            mode = 1,
            speed = 6,
            brightness = 8,
            red = 10,
            green = 20,
            blue = 30,
            sleepMinutes = 1,
            deepSleepMinutes = 10,
            debounce = 4
        )

        assertEquals(15, report.size)
        assertEquals(0x05, u(report[0]))
        assertEquals(0x0F, u(report[1]))
        assertEquals(0x01, u(report[2]))
        assertEquals(0x10, u(report[3]))
        assertEquals(0x03, u(report[4]))
        assertEquals(0xA8, u(report[5]))
        assertEquals(10, u(report[6]))
        assertEquals(20, u(report[7]))
        assertEquals(30, u(report[8]))
        assertEquals(1, u(report[9]))
        assertEquals(4, u(report[10]))
        assertChecksum(report, 3, 11)
    }

    @Test
    fun buttonMapPreservesDpiAndWheelSlotsAndChecksums() {
        val report = X11Protocol.buttonMapReport(
            listOf("left", "right", "middle", "back", "forward")
        )

        assertEquals(59, report.size)
        assertEquals(0x08, u(report[0]))
        assertEquals(0x3B, u(report[1]))
        assertEquals(0x01, u(report[2]))
        assertEquals(0x02, u(report[3]))
        assertEquals(0x03, u(report[6]))
        assertEquals(0x04, u(report[9]))
        assertEquals(0x0D, u(report[18]))
        assertEquals(0x05, u(report[21]))
        assertEquals(0x06, u(report[24]))
        assertEquals(0x09, u(report[51]))
        assertEquals(0x0A, u(report[54]))
        assertChecksum(report, 3, 57)
    }

    @Test
    fun dpiReportAcceptsOnlyProtocolStepSizesAtTheBoundaries() {
        val colors = List(6) { intArrayOf(0, 0, 0) }
        val valid = X11Protocol.dpiReport(
            listOf(50, 10000, 10100, 22000, 500, 1600),
            activeStage = 1,
            angleSnap = false,
            rippleControl = false,
            stageColors = colors
        )
        assertEquals(56, valid.size)

        val rejectsInvalidStep = try {
            X11Protocol.dpiReport(
                listOf(75, 10000, 10100, 22000, 500, 1600),
                activeStage = 1,
                angleSnap = false,
                rippleControl = false,
                stageColors = colors
            )
            false
        } catch (_: IllegalArgumentException) {
            true
        }
        assertTrue(rejectsInvalidStep)
    }

    @Test
    fun invalidPollingRateIsRejected() {
        val rejected = try {
            X11Protocol.pollingReport(2000)
            false
        } catch (_: IllegalArgumentException) {
            true
        }
        assertTrue(rejected)
    }
    @Test
    fun modelIdentityComesFromInputEventNotVersionReport() {
        assertEquals(0x55, X11Protocol.parseModelEvent(byteArrayOf(0x03, 0x55, 0x40, 0x01, 0x54)))
        assertEquals(0x07, X11Protocol.parseModelEvent(byteArrayOf(0x03, 0x07, 0x40, 0x01, 0x54)))
        assertEquals(null, X11Protocol.parseModelEvent(byteArrayOf(0x0B, 0x08, 0x01, 0x12)))
        assertEquals(null, X11Protocol.parseModelEvent(byteArrayOf(0x03)))
    }

    @Test
    fun batteryHeartbeatAcceptsRealX11DischargingAndChargingFrames() {
        assertEquals(42 to false, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x40, 0x01, 0x2A)))
        assertEquals(87 to true, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x40, 0x03, 0x57)))
        assertEquals(100 to false, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x40, 0x02, 0x64)))
        assertEquals(64 to false, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x41, 0x01, 0x40)))
    }

    @Test
    fun batteryHeartbeatRejectsWrongModelEventStateAndPercent() {
        assertEquals(null, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x54, 0x40, 0x01, 0x50)))
        assertEquals(null, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x50, 0x00, 0x50)))
        assertEquals(null, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x40, 0x04, 0x50)))
        assertEquals(null, X11Protocol.parseBatteryEvent(byteArrayOf(0x03, 0x55, 0x40, 0x01, 0x65)))
    }

}
