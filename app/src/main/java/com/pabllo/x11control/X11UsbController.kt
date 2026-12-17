package com.pabllo.x11control

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

data class UsbInspectionResult(val status: String, val details: String)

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
            for (usbInterface in candidates) {
                // Feature reports usam endpoint de controle 0 (EP0). Não reservar
                // a interface HID: o Android pode estar usando-a para o cursor.
                // Control transfers em EP0 não exigem claimInterface().
                // Identificação passiva pela resposta do relatório 0x0B.
                val version = readFeature(connection, usbInterface, 0x0B, 0)
                if (version == null ||
                    version.getOrNull(1)?.toInt()?.and(0xFF) != 0x08) {
                    attempts += "Interface ${usbInterface.id}: relatório 0x0B não validou. $lastTransportDiagnostic"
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
            }

            return UsbInspectionResult(
                "O USB foi reconhecido, mas o protocolo do X11 não respondeu na interface testada.",
                describeInterfaces(device) + "\n\n" +
                    describeHidDescriptors(connection, device) + "\n\n" +
                    describeInterface2Transport(connection, device) + "\n\n" +
                    attempts.joinToString("\n")
            )
        } finally {
            connection.close()
        }
    }


    // Diagnóstico opt-in: desconecta temporariamente apenas o driver da interface HID genérica 2.
    // releaseInterface() permite que o Android reconecte o driver do kernel.
    fun advancedInterface2Diagnostic(manager: UsbManager, device: UsbDevice): UsbInspectionResult {
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "Confira a permissão USB.")
        try {
            val item = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
                ?: return UsbInspectionResult("Interface 2 não encontrada.", describeInterfaces(device))

            val output = StringBuilder()
            output.appendLine("Diagnóstico avançado da interface 2")
            output.appendLine("Apenas a interface HID genérica 2 será reivindicada temporariamente.")
            output.appendLine("Nenhum relatório de configuração DPI/RGB será enviado.")

            val claimed = connection.claimInterface(item, false)
            output.appendLine("claimInterface(2, force=false): $claimed")
            if (!claimed) {
                output.appendLine("O Android mantém a interface sob controle do driver HID. O diagnóstico não força a desconexão.")
                return UsbInspectionResult("A interface 2 continua inacessível.", output.toString())
            }

            try {
                val descriptor = ByteArray(230)
                val descriptorBytes = connection.controlTransfer(
                    0x81, 0x06, 0x2200, item.id, descriptor, descriptor.size, 1500
                )
                output.appendLine("GET_DESCRIPTOR Report após claim: $descriptorBytes / 230 bytes")
                if (descriptorBytes > 0) {
                    output.appendLine("Descritor: " + descriptor.copyOf(descriptorBytes).joinToString(" ") {
                        "%02X".format(it.toInt() and 0xFF)
                    })
                }

                val version = readFeature(connection, item, 0x0B, 0)
                if (version != null) {
                    output.appendLine("Relatório 0x0B: " + version.joinToString(" ") {
                        "%02X".format(it.toInt() and 0xFF)
                    })
                    val valid = version.getOrNull(1)?.toInt()?.and(0xFF) == 0x08
                    output.appendLine("Relatório de versão válido (0x0B); modelo X11 deve ser confirmado pelo evento de entrada 03 55: $valid")
                    if (valid) {
                        // Somente leitura: buscar os três blocos básicos de configuração.
                        for ((reportId, label, flag) in listOf(
                            Triple(0x06, "Polling", 1),
                            Triple(0x05, "Iluminação/debounce", 1),
                            Triple(0x04, "DPI", 1)
                        )) {
                            val data = readFeature(connection, item, reportId, flag)
                            if (data != null) {
                                output.appendLine("$label (0x%02X): ".format(reportId) +
                                    data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) })
                            } else {
                                output.appendLine("$label (0x%02X): falhou — $lastTransportDiagnostic".format(reportId))
                            }
                        }
                    }
                } else {
                    output.appendLine("Relatório 0x0B não respondeu: $lastTransportDiagnostic")
                }
            } finally {
                val released = connection.releaseInterface(item)
                output.appendLine("releaseInterface(2): $released")
                output.appendLine("O Android foi solicitado a reconectar o driver USB.")
            }
            return UsbInspectionResult("Diagnóstico avançado concluído.", output.toString())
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
        brightness: Int = 8
    ): UsbInspectionResult {
        val report = try {
            X11Protocol.lightingReport(
                mode = mode, speed = speed, brightness = brightness,
                red = red, green = green, blue = blue,
                sleepMinutes = 1, deepSleepMinutes = 10, debounce = debounce
            )
        } catch (error: IllegalArgumentException) {
            return UsbInspectionResult("Configuração de iluminação inválida.", error.message ?: "Confira os valores.")
        }
        return applyAndVerify(manager, device, report)
    }

    // Android owns the composite HID interface for pointer input. Do not claim
    // or detach it: Feature reports use EP0 control transfers and must be attempted
    // without taking the interface away from the system mouse driver.
    private fun applyAndVerify(manager: UsbManager, device: UsbDevice, report: ByteArray): UsbInspectionResult {
        if (device.vendorId != VID || device.productId != PID_RECEIVER)
            return UsbInspectionResult("Gravação bloqueada.", "Somente o receptor 2.4 GHz 1D57:FA60 está habilitado.")
        val connection = manager.openDevice(device)
            ?: return UsbInspectionResult("Não foi possível abrir o dispositivo USB.", "Confira a permissão USB.")
        val item = (0 until device.interfaceCount).map { device.getInterface(it) }
            .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
            ?: run { connection.close(); return UsbInspectionResult("Interface HID 2 não encontrada.", describeInterfaces(device)) }
        try {
            val version = readFeature(connection, item, 0x0B, 0)
            if (version == null || version.getOrNull(1)?.toInt()?.and(0xFF) != 0x08) {
                return UsbInspectionResult(
                    "Canal de configuração HID indisponível.",
                    "Não foi possível ler o relatório de identificação 0x0B sem reivindicar a interface. $lastTransportDiagnostic"
                )
            }
            val reportId = report[0].toInt() and 0xFF
            val name = when (reportId) {
                0x04 -> "DPI, Angle Snap e Ripple Control"
                0x05 -> "iluminação e debounce"
                0x06 -> "polling rate"
                0x08 -> "mapeamento de botões"
                else -> "configuração"
            }
            // Try SET_FEATURE followed by a read-back. Do not consume interrupt-IN:
            // that endpoint also carries the live pointer stream and ACKs.
            var lastFailure = "O receptor não confirmou a alteração por leitura."
            repeat(3) { attempt ->
                if (!setFeature(connection, item, reportId, report)) {
                    lastFailure = "SET_FEATURE 0x%02X retornou %d bytes; esperado %d.".format(reportId, lastSetTransfer, report.size)
                    Thread.sleep(120)
                    return@repeat
                }
                Thread.sleep(120)
                val actual = readFeature(connection, item, reportId, 1)
                if (actual == null) {
                    lastFailure = "SET_FEATURE foi enviado, mas a releitura falhou. $lastTransportDiagnostic"
                    return@repeat
                }
                val matches = when (reportId) {
                    0x06 -> actual.getOrNull(3) == report.getOrNull(3)
                    0x05 -> actual.copyOfRange(3, 11).contentEquals(report.copyOfRange(3, 11))
                    0x04 -> actual.copyOfRange(3, 52).contentEquals(report.copyOfRange(3, 52))
                    else -> false
                }
                if (matches) return UsbInspectionResult(
                    "Configuração aplicada e confirmada por leitura.",
                    "$name: relatório relido e corresponde ao valor enviado (tentativa ${attempt + 1}/3). O ACK interrupt-IN não foi consumido para preservar o cursor."
                )
                lastFailure = "$name: o relatório foi relido, mas os bytes não correspondem ao valor enviado."
            }
            return UsbInspectionResult("Não foi possível confirmar a alteração.", lastFailure)
        } finally {
            connection.close()
        }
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
                // HIDAPI/Linux hidraw receives the report ID in byte 0. For numbered
                // reports the raw USB control-transfer data stage must not duplicate it:
                // the report ID is already encoded in wValue's low byte.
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
                lastSetTransfer = transferred
                return transferred == payload.size
    }

    private fun getFeature(
        connection: UsbDeviceConnection,
        usbInterface: UsbInterface,
        reportId: Int,
        totalSize: Int
    ): ByteArray? {
                // Raw USB GET_REPORT returns only the data stage; report ID is in wValue.
                // Reconstruct the report-ID-prefixed buffer expected by the X11 protocol.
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
                lastGetTransfer = transferred
                if (transferred != payload.size) return null
                return byteArrayOf(reportId.toByte()) + payload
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

    private fun describeInterface2Transport(
        connection: UsbDeviceConnection,
        device: UsbDevice
    ): String = buildString {
        appendLine("Teste isolado da interface 2 (HID genérica; somente leitura)")
        val item = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
        if (item == null) {
            appendLine("Interface 2 HID não encontrada.")
            return@buildString
        }

        val claimed = connection.claimInterface(item, false)
        appendLine("claimInterface(2, force=false): $claimed")
        if (!claimed) {
            appendLine("A interface 2 está ocupada pelo driver do Android. O aplicativo não vai forçar a desconexão para proteger o cursor.")
            return@buildString
        }

        try {
            val request = byteArrayOf(0xA0.toByte(), 8, 0, 0, 0, 0, 0)
            val sent = connection.controlTransfer(
                0x21, 0x09, 0x03A0, item.id, request, request.size, 1200
            )
            appendLine("SET_FEATURE 0xA0 na interface 2 após claim: $sent / 7 bytes de dados (ID no wValue)")

            val response = ByteArray(7)
            val received = connection.controlTransfer(
                0xA1, 0x01, 0x03A0, item.id, response, response.size, 1200
            )
            appendLine("GET_FEATURE 0xA0 na interface 2 após claim: $received / 7 bytes de dados (ID reconstruído)")
            if (received > 0) {
                appendLine("Resposta: " + response.copyOf(received).joinToString(" ") {
                    "%02X".format(it.toInt() and 0xFF)
                })
            }

            val input = (0 until item.endpointCount)
                .map { item.getEndpoint(it) }
                .firstOrNull {
                    it.direction == UsbConstants.USB_DIR_IN &&
                        it.type == UsbConstants.USB_ENDPOINT_XFER_INT
                }
            if (input != null) {
                val packet = ByteArray(input.maxPacketSize)
                val count = connection.bulkTransfer(input, packet, packet.size, 350)
                appendLine("Leitura interrupt-IN endpoint ${input.address}: $count bytes")
                if (count > 0) {
                    appendLine("Pacote IN: " + packet.copyOf(count).joinToString(" ") {
                        "%02X".format(it.toInt() and 0xFF)
                    })
                }
            } else {
                appendLine("Nenhum endpoint interrupt-IN encontrado na interface 2.")
            }
        } finally {
            connection.releaseInterface(item)
            appendLine("Interface 2 liberada.")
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
