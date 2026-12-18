package com.pabllo.x11control

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

data class UsbInspectionResult(val status: String, val details: String, val dpiStages: List<Int>? = null, val activeDpiStage: Int? = null, val angleSnap: Boolean? = null, val rippleControl: Boolean? = null, val pollingRate: Int? = null, val lighting: X11Protocol.LightingReadback? = null)

// 0.1.3: probe all HID interfaces without detaching Android's mouse driver.
object X11UsbController {
    const val VID = 0x1D57
    const val PID_RECEIVER = 0xFA60
    const val PID_WIRED = 0xFA55

    private const val REPORT_READ_REQUEST = 0xA0
    @Volatile private var lastSetTransfer = Int.MIN_VALUE
    @Volatile private var lastGetTransfer = Int.MIN_VALUE
    @Volatile private var lastTransportDiagnostic = "Nenhuma transferência executada."
    private val reportSizes = mapOf(0x04 to 56, 0x05 to 15, 0x06 to 9, 0x08 to 59, 0x0B to 8, 0xA0 to 8)

    fun inspect(manager: UsbManager, device: UsbDevice): UsbInspectionResult {
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "O Android não concedeu acesso à interface USB.")

        val configInterface = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
            ?: run {
                connection.close()
                return UsbInspectionResult("Interface de configuração não encontrada.", describeInterfaces(device))
            }

        try {
            // A identificação do modelo é passiva: o receptor envia eventos 03 55 ...
            // O relatório 0x0B é versão de firmware, não model ID; não o consultamos aqui.
            if (!connection.claimInterface(configInterface, true)) {
                return UsbInspectionResult("Não foi possível acessar a interface do X11.", "A interface HID 2 não pôde ser reservada para uma leitura curta.")
            }
            try {
                val input = (0 until configInterface.endpointCount)
                    .map { configInterface.getEndpoint(it) }
                    .firstOrNull { it.direction == UsbConstants.USB_DIR_IN && it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
                    ?: return UsbInspectionResult("Entrada do mouse não encontrada.", "A interface HID 2 não expôs o canal de eventos esperado.")

                val packet = ByteArray(maxOf(input.maxPacketSize, 8))
                var identified = false
                repeat(3) {
                    if (!identified) {
                        val count = connection.bulkTransfer(input, packet, packet.size, 1000)
                        if (count >= 2 && X11Protocol.isX11InputReport(packet.copyOf(count))) {
                            identified = true
                        }
                    }
                }
                if (!identified) {
                    return UsbInspectionResult(
                        "Não foi possível confirmar o modelo Attack Shark X11.",
                        "O receptor foi encontrado, mas não chegou um evento de identificação 03 55 durante a leitura. Acorde o mouse e tente novamente."
                    )
                }

                val polling = readFeature(connection, configInterface, 0x06, 1)
                val lighting = readFeature(connection, configInterface, 0x05, 1)
                val dpi = readFeature(connection, configInterface, 0x04, 1)

                val pollingHz = polling?.let { X11Protocol.decodePollingRate(it) }
                val dpiState = dpi?.let { X11Protocol.decodeDpiReadback(it) }
                val lightingState = lighting?.let { X11Protocol.decodeLightingReadback(it) }
                val modeName = when (lightingState?.mode) {
                    0 -> "Desligado"; 1 -> "Fixo"; 2 -> "Respiração"; 3 -> "Neon"
                    4 -> "Ciclo de cores"; 5 -> "DPI fixo"; 6 -> "DPI respirando"
                    else -> "Não foi possível ler"
                }
                val report = buildString {
                    appendLine("Mouse Attack Shark X11 identificado pelo evento HID 03 55.")
                    appendLine("Polling rate: " + (pollingHz?.let { it.toString() + " Hz" } ?: "Não foi possível ler"))
                    if (dpiState == null) appendLine("DPI: Não foi possível ler as configurações atuais.")
                    else {
                        appendLine("Estágios DPI: " + dpiState.stages.joinToString(" / "))
                        appendLine("DPI ativo: " + dpiState.stages[dpiState.activeStage - 1] + " (estágio " + dpiState.activeStage + ")")
                        appendLine("Angle Snap: " + if (dpiState.angleSnap) "Ativado" else "Desativado")
                        appendLine("Ripple Control: " + if (dpiState.rippleControl) "Ativado" else "Desativado")
                    }
                    appendLine("Iluminação: $modeName")
                    if (lightingState == null) appendLine("Cor e ajustes da iluminação: Não foi possível ler.")
                    else {
                        appendLine("Cor RGB: ${lightingState.red}, ${lightingState.green}, ${lightingState.blue}")
                        appendLine("Brilho: ${lightingState.brightness}/8 · Velocidade: ${lightingState.speed}/8")
                        appendLine("Debounce: ${lightingState.debounce} ms · Suspensão: ${lightingState.sleepMinutes} min · Suspensão profunda: ${lightingState.deepSleepMinutes} min")
                    }
                    appendLine()
                    append("Leitura realizada sem enviar comandos de alteração.")
                }
                val completeReadback = pollingHz != null && dpiState != null && lightingState != null
                val inspectionStatus = if (completeReadback) "Attack Shark X11 identificado. Configurações lidas." else "Attack Shark X11 identificado, mas algumas configurações não puderam ser lidas."
                return UsbInspectionResult(inspectionStatus, report, dpiState?.stages, dpiState?.activeStage, dpiState?.angleSnap, dpiState?.rippleControl, pollingHz, lightingState)
            } finally {
                try { connection.releaseInterface(configInterface) } catch (_: Exception) {}
            }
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

    fun setButtonMapping(manager: UsbManager, device: UsbDevice, actions: List<String>): UsbInspectionResult {
        val report = try {
            X11Protocol.buttonMapReport(actions)
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Mapeamento de botões inválido.", error.message ?: "Confira as ações selecionadas.")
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
        debounce: Int = 4,
        speed: Int = 6,
        brightness: Int = 8,
        sleepMinutes: Int = 1,
        deepSleepMinutes: Int = 10
    ): UsbInspectionResult {
        val report = try {
            X11Protocol.lightingReport(
                mode = mode, speed = speed, brightness = brightness,
                red = red, green = green, blue = blue,
                sleepMinutes = sleepMinutes, deepSleepMinutes = deepSleepMinutes, debounce = debounce
            )
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Configuração de iluminação inválida.", error.message ?: "Confira os valores.")
        }
        return applyAndVerify(manager, device, report)
    }

    private fun applyAndVerify(manager: UsbManager, device: UsbDevice, report: ByteArray): UsbInspectionResult {
        if (device.vendorId != VID || device.productId != PID_RECEIVER)
            return UsbInspectionResult("Gravação bloqueada.", "A confirmação por ACK está habilitada somente para o receptor 2.4 GHz 1D57:FA60.")
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "Confira a permissão USB.")
        val item = (0 until device.interfaceCount).map { device.getInterface(it) }
            .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
            ?: run { connection.close(); return UsbInspectionResult("Interface HID 2 não encontrada.", describeInterfaces(device)) }
        try {
            if (!connection.claimInterface(item, true))
                return UsbInspectionResult("Não foi possível reservar a interface HID 2.", "Nenhuma configuração foi enviada.")
            try {
                val version = readFeature(connection, item, 0x0B, 0)
                if (version == null || version.getOrNull(1)?.toInt()?.and(0xFF) != 0x08 ||
                    version.getOrNull(2)?.toInt()?.and(0xFF) != 0x55)
                    return UsbInspectionResult("Identificação X11 não confirmada.", "Gravação bloqueada. $lastTransportDiagnostic")
                val input = (0 until item.endpointCount).map { item.getEndpoint(it) }
                    .firstOrNull { it.direction == UsbConstants.USB_DIR_IN && it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
                    ?: return UsbInspectionResult("Endpoint interrupt-IN não encontrado.", "Nenhuma configuração foi enviada.")
                val reportId = report[0].toInt() and 0xFF
                val ack = sendFeatureUntilAck(connection, item, input, reportId, report)
                if (!ack.success) return UsbInspectionResult("O receptor não confirmou a alteração.", ack.details)
                if (reportId == 0x08) {
                    return UsbInspectionResult("Mapeamento enviado e confirmado por ACK.", "O receptor confirmou o relatório de botões. O firmware não oferece leitura de retorno para o mapa 0x08; a conferência final é funcional, pressionando os botões.")
                }
                val actual = readFeature(connection, item, reportId, 1)
                    ?: return UsbInspectionResult("ACK recebido, mas a releitura falhou.", lastTransportDiagnostic)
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
                return if (matches) UsbInspectionResult(
                    "Configuração aplicada e confirmada.",
                    "$name: ACK recebido e leitura corresponde ao valor enviado.",
                    pollingRate = if (reportId == 0x06) X11Protocol.decodePollingRate(actual) else null,
                    lighting = if (reportId == 0x05) X11Protocol.decodeLightingReadback(actual) else null
                ) else UsbInspectionResult("ACK recebido, mas a leitura não corresponde.", "$name não foi confirmado por leitura.")
            } finally { connection.releaseInterface(item) }
        } finally { connection.close() }
    }

    private data class AckResult(val success: Boolean, val details: String)

    // Receptor 2.4 GHz: repetir SET_FEATURE a cada 500 ms, até 10 vezes,
    // aguardando o input report 03 55 50 <status> antes de reler a configuração.
    private fun sendFeatureUntilAck(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        input: android.hardware.usb.UsbEndpoint,
        reportId: Int,
        report: ByteArray
    ): AckResult {
        val packet = ByteArray(maxOf(input.maxPacketSize, 8))
        var lastRead = "nenhuma resposta de confirmação recebida"
        repeat(10) { attempt ->
            if (!setFeature(connection, usbInterface, reportId, report)) {
                lastRead = "SET_FEATURE retornou $lastSetTransfer bytes; esperado ${report.size}."
                Thread.sleep(500)
                return@repeat
            }
            val count = connection.bulkTransfer(input, packet, packet.size, 500)
            if (count >= 4) {
                val bytes = packet.copyOf(count)
                if ((bytes[0].toInt() and 0xFF) == 0x03 &&
                    (bytes[1].toInt() and 0xFF) == 0x55 &&
                    (bytes[2].toInt() and 0xFF) == 0x50) {
                    val status = bytes[3].toInt() and 0xFF
                    return if (status == 0) AckResult(true, "ACK 03 55 50 00 na tentativa ${attempt + 1}/10.")
                    else AckResult(false, "O X11 respondeu ACK com status 0x%02X.".format(status))
                }
                lastRead = "Relatório IN recebido, mas não era ACK."
            } else lastRead = "Nenhum pacote IN recebido em 500 ms."
        }
        return AckResult(false, "10 tentativas concluídas. $lastRead")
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
        // No receptor 2.4 GHz o handshake pode demorar. Repetir a consulta
        // sem ler o endpoint interrupt-IN, que carrega os movimentos do mouse.
        repeat(5) {
            if (!setFeature(connection, usbInterface, REPORT_READ_REQUEST, request)) {
                lastTransportDiagnostic = "SET_FEATURE 0xA0: controlTransfer retornou " + lastSetTransfer + "; esperado " + request.size + " bytes incluindo o report ID (interface " + usbInterface.id + ")."
                Thread.sleep(200)
                return@repeat
            }
            Thread.sleep(500)
            val handshake = getFeature(connection, usbInterface, REPORT_READ_REQUEST, 8)
            if (handshake == null) {
                lastTransportDiagnostic = "GET_FEATURE 0xA0: controlTransfer retornou " + lastGetTransfer + "; esperado 8 bytes incluindo o report ID (interface " + usbInterface.id + ")."
            } else if ((handshake.getOrNull(1)?.toInt()?.and(0xFF)) == 0x01) {
                val data = getFeature(connection, usbInterface, reportId, totalSize)
                if (data != null && data.getOrNull(1)?.toInt()?.and(0xFF) == totalSize) return data
                lastTransportDiagnostic = "GET_FEATURE 0x" + "%02X".format(reportId) + ": controlTransfer retornou " + lastGetTransfer + "; esperado " + totalSize + " bytes incluindo o report ID."
            } else {
                lastTransportDiagnostic = "Handshake 0xA0 respondeu " + handshake.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) } + "; byte 1 deveria ser 01."
            }
            Thread.sleep(200)
        }
        return null
    }

    private fun setFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        report: ByteArray
    ): Boolean {
        if (report.isEmpty() || (report[0].toInt() and 0xFF) != reportId) return false
        // HIDAPI/Linux hidraw recebe o report ID no byte 0. Para relatórios
        // numerados (ID != 0), usbhid envia o buffer completo no data stage.
        // Portanto não remover report[0]: o tamanho transferido inclui o ID.
        val transferred = connection.controlTransfer(
            0x21,
            0x09,
            0x0300 or reportId,
            usbInterface.id,
            report,
            report.size,
            1200
        )
        lastSetTransfer = transferred
        return transferred == report.size
    }

    private fun getFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        totalSize: Int
    ): ByteArray? {
        // Para report IDs numerados, a resposta USB também inclui o ID no
        // primeiro byte (mesmo comprimento total usado pelo HIDAPI/hidraw).
        val report = ByteArray(totalSize)
        val transferred = connection.controlTransfer(
            0xA1,
            0x01,
            0x0300 or reportId,
            usbInterface.id,
            report,
            report.size,
            1200
        )
        lastGetTransfer = transferred
        if (transferred != report.size) return null
        if ((report[0].toInt() and 0xFF) != reportId) return null
        return report
    }

    private fun describeHidDescriptors(
        connection: UsbDeviceConnection,
        device: UsbDevice
    ): String = buildString {
        appendLine("Investigação HID — somente leitura")
        val raw = connection.rawDescriptors
        appendLine("Descritores USB brutos (${raw.size} bytes):")
        appendLine(raw.take(256).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) })
        if (raw.size > 256) appendLine("... truncado para diagnóstico")

        // Sanidade do endpoint de controle USB (EP0), sem reservar interfaces
        // nem enviar comandos HID específicos do fabricante.
        val deviceDescriptor = ByteArray(18)
        val deviceDescriptorBytes = connection.controlTransfer(
            0x80, 0x06, 0x0100, 0, deviceDescriptor, deviceDescriptor.size, 1200
        )
        appendLine("EP0 GET_DESCRIPTOR dispositivo (18 bytes): $deviceDescriptorBytes")
        if (deviceDescriptorBytes > 0) {
            appendLine("Descritor dispositivo: " + deviceDescriptor.copyOf(deviceDescriptorBytes).joinToString(" ") {
                "%02X".format(it.toInt() and 0xFF)
            })
        }

        val configDescriptor = ByteArray(9)
        val configDescriptorBytes = connection.controlTransfer(
            0x80, 0x06, 0x0200, 0, configDescriptor, configDescriptor.size, 1200
        )
        appendLine("EP0 GET_DESCRIPTOR configuração (9 bytes): $configDescriptorBytes")
        if (configDescriptorBytes > 0) {
            appendLine("Descritor configuração: " + configDescriptor.copyOf(configDescriptorBytes).joinToString(" ") {
                "%02X".format(it.toInt() and 0xFF)
            })
        }

        val deviceStatus = ByteArray(2)
        val statusBytes = connection.controlTransfer(
            0x80, 0x00, 0, 0, deviceStatus, deviceStatus.size, 1200
        )
        appendLine("EP0 GET_STATUS dispositivo (2 bytes): $statusBytes")

        for (index in 0 until device.interfaceCount) {
            val item = device.getInterface(index)
            if (item.interfaceClass != UsbConstants.USB_CLASS_HID) continue
            val descriptor = ByteArray(512)
            val transferred = connection.controlTransfer(
                0x81, // Device-to-host | Standard | Interface
                0x06, // GET_DESCRIPTOR
                0x2200, // HID Report Descriptor
                item.id,
                descriptor,
                descriptor.size,
                1200
            )
            appendLine("Interface ${item.id}: GET_DESCRIPTOR report=0x2200 retornou $transferred bytes.")
            if (transferred > 0) {
                appendLine(
                    descriptor.copyOf(transferred).joinToString(" ") {
                        "%02X".format(it.toInt() and 0xFF)
                    }
                )
            }
        }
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
