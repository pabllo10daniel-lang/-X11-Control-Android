package com.pabllo.x11control

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

data class UsbInspectionResult(val status: String, val details: String)

object X11UsbController {
    const val VID = 0x1D57
    const val PID_RECEIVER = 0xFA60
    const val PID_WIRED = 0xFA55

    private const val REPORT_READ_REQUEST = 0xA0
    private val reportSizes = mapOf(0x04 to 56, 0x05 to 15, 0x06 to 9, 0x0B to 8, 0xA0 to 8)

    fun inspect(manager: UsbManager, device: UsbDevice): UsbInspectionResult {
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "O Android não concedeu acesso à interface USB.")

        try {
            val candidates = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .filter { it.interfaceClass == UsbConstants.USB_CLASS_HID }

            if (candidates.isEmpty()) {
                return UsbInspectionResult(
                    "Dispositivo encontrado, mas nenhuma interface HID foi exposta.",
                    describeInterfaces(device)
                )
            }

            val attempts = mutableListOf<String>()
            for (usbInterface in candidates.sortedBy { if (it.id == 2) 0 else 1 }) {
                if (!connection.claimInterface(usbInterface, true)) {
                    attempts += "Interface ${usbInterface.id}: não foi possível reservar."
                    continue
                }

                try {
                    val identity = readFeature(connection, usbInterface, 0x0B, 0)
                    if (identity == null) {
                        attempts += "Interface ${usbInterface.id}: handshake HID não respondeu."
                        continue
                    }

                    val modelId = identity.getOrNull(2)?.toInt()?.and(0xFF)
                    if (modelId != 0x55) {
                        attempts += "Interface ${usbInterface.id}: identificador recebido 0x%02X (não é X11 padrão).".format(modelId ?: 0)
                        continue
                    }

                    val polling = readFeature(connection, usbInterface, 0x06, 1)
                    val lighting = readFeature(connection, usbInterface, 0x05, 1)
                    val dpi = readFeature(connection, usbInterface, 0x04, 1)

                    val pollingHz = when (polling?.getOrNull(3)?.toInt()?.and(0xFF)) {
                        0x08 -> "125 Hz"
                        0x04 -> "250 Hz"
                        0x02 -> "500 Hz"
                        0x01 -> "1000 Hz"
                        else -> "não lido"
                    }
                    val dpiStages = dpi?.getOrNull(5)?.toInt()?.and(0xFF)
                    val activeStage = dpi?.getOrNull(24)?.toInt()?.and(0xFF)
                    val lightMode = lighting?.getOrNull(3)?.toInt()?.and(0xF0)?.ushr(4)
                    val modeName = when (lightMode) {
                        0 -> "Desligado"
                        1 -> "Fixo"
                        2 -> "Respiração"
                        3 -> "Neon"
                        4 -> "Ciclo de cores"
                        5 -> "DPI fixo"
                        6 -> "DPI respirando"
                        else -> "não lido"
                    }

                    val report = buildString {
                        appendLine("Modelo confirmado: Attack Shark X11 (ID 0x55)")
                        appendLine("Interface HID usada: ${usbInterface.id}")
                        appendLine("Polling rate atual: $pollingHz")
                        appendLine("Estágios DPI habilitados (máscara): ${dpiStages?.let { "0x%02X".format(it) } ?: "não lido"}")
                        appendLine("Estágio DPI ativo: ${activeStage ?: "não lido"}")
                        appendLine("Iluminação: $modeName")
                        appendLine()
                        append("Leitura feita sem enviar comandos de alteração.")
                    }
                    return UsbInspectionResult("X11 identificado e leitura de configurações concluída.", report)
                } finally {
                    connection.releaseInterface(usbInterface)
                }
            }

            return UsbInspectionResult(
                "O USB foi reconhecido, mas o protocolo do X11 não respondeu na interface testada.",
                describeInterfaces(device) + "\n\n" + attempts.joinToString("\n")
            )
        } finally {
            connection.close()
        }
    }

    private fun readFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        flag: Int
    ): ByteArray? {
        val totalSize = reportSizes[reportId] ?: return null
        val request = byteArrayOf(
            REPORT_READ_REQUEST.toByte(),
            reportId.toByte(),
            totalSize.toByte(),
            0,
            flag.toByte(),
            0,
            0,
            0
        )
        if (!setFeature(connection, usbInterface, REPORT_READ_REQUEST, request)) return null
        Thread.sleep(500)

        val handshake = getFeature(connection, usbInterface, REPORT_READ_REQUEST, 8) ?: return null
        if ((handshake.getOrNull(1)?.toInt()?.and(0xFF)) != 0x01) return null
        return getFeature(connection, usbInterface, reportId, totalSize)
    }

    private fun setFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        report: ByteArray
    ): Boolean {
        if (report.isEmpty() || (report[0].toInt() and 0xFF) != reportId) return false
        val payload = report.copyOfRange(1, report.size)
        val transferred = connection.controlTransfer(
            0x21,
            0x09,
            0x0300 or reportId,
            usbInterface.id,
            payload,
            payload.size,
            1200
        )
        return transferred == payload.size
    }

    private fun getFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        totalSize: Int
    ): ByteArray? {
        val payload = ByteArray(totalSize - 1)
        val transferred = connection.controlTransfer(
            0xA1,
            0x01,
            0x0300 or reportId,
            usbInterface.id,
            payload,
            payload.size,
            1200
        )
        if (transferred != payload.size) return null
        return byteArrayOf(reportId.toByte()) + payload
    }

    private fun describeInterfaces(device: UsbDevice): String = buildString {
        appendLine("Dispositivo %04X:%04X".format(device.vendorId, device.productId))
        for (index in 0 until device.interfaceCount) {
            val item = device.getInterface(index)
            appendLine(
                "Interface ${item.id}: classe=${item.interfaceClass}, subclasse=${item.interfaceSubclass}, protocolo=${item.interfaceProtocol}, endpoints=${item.endpointCount}"
            )
            for (endpointIndex in 0 until item.endpointCount) {
                val endpoint = item.getEndpoint(endpointIndex)
                appendLine(
                    "  Endpoint ${endpoint.address}: tipo=${endpoint.type}, direção=${if (endpoint.direction == UsbConstants.USB_DIR_IN) "IN" else "OUT"}, maxPacket=${endpoint.maxPacketSize}"
                )
            }
        }
    }
}
