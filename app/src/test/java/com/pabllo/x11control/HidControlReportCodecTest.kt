package com.pabllo.x11control

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HidControlReportCodecTest {
    @Test
    fun setPayloadOmitsReportIdAlreadyPresentInWValue() {
        assertArrayEquals(
            byteArrayOf(0x08, 0x01, 0x02),
            HidControlReportCodec.payloadForSet(byteArrayOf(0x06, 0x08, 0x01, 0x02))
        )
    }

    @Test
    fun getPayloadRestoresLogicalReportIdAndRejectsWrongLength() {
        assertArrayEquals(
            byteArrayOf(0x06, 0x03, 0x01, 0x08),
            HidControlReportCodec.reportFromGet(0x06, byteArrayOf(0x03, 0x01, 0x08), 4)
        )
        assertNull(HidControlReportCodec.reportFromGet(0x06, byteArrayOf(0x03), 4))
    }
}
