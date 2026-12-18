package com.pabllo.x11control

/** Bridges logical HID reports and Android USB control-transfer payloads. */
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
