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
                    // O model ID 0x55 chega no relatório interrupt-IN 03 55,
                    // não no relatório de versão 0x0B.
                    if (!readModelEvent(connection, usbInterface)) {
                        attempts += "Interface ${usbInterface.id}: não recebeu o evento de identificação 03 55."
                        continue
                    }
                    val version = readFeature(connection, usbInterface, 0x0B, 0)
                    if (version == null || version.getOrNull(1)?.toInt()?.and(0xFF) != 0x08) {
                        attempts += "Interface ${usbInterface.id}: evento X11 recebido, mas versão HID não foi validada."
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


    fun setPollingRate(manager: UsbManager, device: UsbDevice, hz: Int): UsbInspectionResult {
        val report = try {
            X11Protocol.pollingReport(hz)
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Polling rate inválido.", error.message ?: "Valor não suportado.")
        }
        return applyAndVerify(manager, device, report)
    }

    fun setDpiStages(
        manager: UsbManager,
        device: UsbDevice,
        stages: List<Int>,
        activeStage: Int,
        angleSnap: Boolean,
        rippleControl: Boolean
    ): UsbInspectionResult {
        val colors = listOf(
            intArrayOf(255, 0, 0), intArrayOf(0, 255, 0), intArrayOf(0, 0, 255),
            intArrayOf(255, 255, 0), intArrayOf(0, 255, 255), intArrayOf(255, 0, 255)
        )
        val report = try {
            X11Protocol.dpiReport(stages, activeStage, angleSnap, rippleControl, colors)
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Configuração de DPI inválida.", error.message ?: "Confira os valores.")
        }
        return applyAndVerify(manager, device, report)
    }

    fun setLighting(
        manager: UsbManager,
        device: UsbDevice,
        mode: Int,
        red: Int = 0,
        green: Int = 255,
        blue: Int = 0,
        debounce: Int = 4
    ): UsbInspectionResult {
        val report = try {
            X11Protocol.lightingReport(
                mode = mode, speed = 6, brightness = 8,
                red = red, green = green, blue = blue,
                sleepMinutes = 1, deepSleepMinutes = 10, debounce = debounce
            )
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Configuração de iluminação inválida.", error.message ?: "Confira os valores.")
        }
        return applyAndVerify(manager, device, report)
    }

    private fun applyAndVerify(
        manager: UsbManager,
        device: UsbDevice,
        report: ByteArray
    ): UsbInspectionResult {
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "Confira a permissão USB do Android.")
        try {
            val interfaces = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .filter { it.interfaceClass == UsbConstants.USB_CLASS_HID }
                .sortedBy { if (it.id == 2) 0 else 1 }

            for (usbInterface in interfaces) {
                if (!connection.claimInterface(usbInterface, true)) continue
                try {
                    if (!readModelEvent(connection, usbInterface)) continue
                    val version = readFeature(connection, usbInterface, 0x0B, 0)
                    if (version == null || version.getOrNull(1)?.toInt()?.and(0xFF) != 0x08) continue

                    val reportId = report[0].toInt() and 0xFF
                    if (!setFeature(connection, usbInterface, reportId, report)) {
                        return UsbInspectionResult("O Android não conseguiu enviar o comando USB.", "A transferência HID foi recusada.")
                    }

                    val actual = readFeature(connection, usbInterface, reportId, 1)
                        ?: return UsbInspectionResult("Comando enviado, mas não foi possível reler a configuração.", "O receptor não respondeu à leitura de confirmação.")
                    val matches = when (reportId) {
                        0x06 -> actual.getOrNull(3) == report.getOrNull(3)
                        0x05 -> actual.copyOfRange(3, 11).contentEquals(report.copyOfRange(3, 11))
                        0x04 -> actual.copyOfRange(3, 52).contentEquals(report.copyOfRange(3, 52))
                        else -> false
                    }
                    val name = when (reportId) {
                        0x04 -> "DPI, Angle Snap e Ripple Control"
                        0x05 -> "iluminação e debounce"
                        0x06 -> "polling rate"
                        else -> "configuração"
                    }
                    return if (matches) {
                        UsbInspectionResult("Configuração aplicada e confirmada por leitura.", "$name foi relido do X11 e corresponde ao valor enviado.")
                    } else {
                        UsbInspectionResult("O comando foi enviado, mas a leitura não correspondeu.", "A alteração não foi confirmada. O aplicativo não repetiu o comando.")
                    }
                } finally {
                    connection.releaseInterface(usbInterface)
                }
            }
            return UsbInspectionResult("O dispositivo não foi identificado como Attack Shark X11.", "A gravação foi bloqueada porque o model ID 0x55 não foi confirmado.")
        } finally {
            connection.close()
        }
    }

    private fun readModelEvent(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface
    ): Boolean {
        val inputEndpoints = (0 until usbInterface.endpointCount)
            .map { usbInterface.getEndpoint(it) }
            .filter {
                it.direction == UsbConstants.USB_DIR_IN &&
                    it.type == UsbConstants.USB_ENDPOINT_XFER_INT
            }
        for (endpoint in inputEndpoints) {
            val buffer = ByteArray(maxOf(endpoint.maxPacketSize, 16))
            val deadline = System.currentTimeMillis() + 2500L
            while (System.currentTimeMillis() < deadline) {
                val count = connection.bulkTransfer(endpoint, buffer, buffer.size, 250)
                if (count >= 3 &&
                    (buffer[0].toInt() and 0xFF) == 0x03 &&
                    (buffer[1].toInt() and 0xFF) == 0x55) {
                    return true
                }
            }
        }
        return false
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
