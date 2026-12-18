package com.pabllo.x11control

/**
 * Converts HID reports between the logical hidraw layout (which includes
 * the Report ID in byte 0) and Android UsbDeviceConnection's control-transfer
 * data stage (where the Report ID is carried in wValue).
 */
internal object HidControlReportCodec {
    fun payloadForSet(report: ByteArray): ByteArray {
        require(report.isNotEmpty()) { "Relatório HID vazio." }
        return report.copyOfRange(1, report.size)
    }

    fun reportFromGet(reportId: Int, payload: ByteArray, totalSize: Int): ByteArray? {
        if (reportId !in 0..0xFF || totalSize < 2 || payload.size != totalSize - 1) return null
        return byteArrayOf(reportId.toByte()) + payload
    }
}
