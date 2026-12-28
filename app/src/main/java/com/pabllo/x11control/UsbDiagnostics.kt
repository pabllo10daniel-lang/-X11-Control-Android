package com.pabllo.x11control

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/**
 * Model-neutral, passive diagnostics. USB descriptors and Android input-device
 * metadata are read without opening devices, requesting permission, claiming
 * interfaces, polling endpoints, or sending HID reports.
 */
object UsbDiagnostics {
    fun buildReport(devices: List<UsbDevice>): String = buildString {
        appendLine("X11 ARAÚJO — DIAGNÓSTICO USB PASSIVO")
        appendLine("Dispositivos USB encontrados: ${devices.size}")
        appendLine("Nenhuma interface foi reservada e nenhum comando foi enviado.")
        appendLine()

        if (devices.isEmpty()) {
            appendLine("Nenhum dispositivo USB foi listado por UsbManager.")
            appendLine("A lista abaixo consulta separadamente os dispositivos de entrada reconhecidos pelo Android.")
            appendLine()
        }

        devices.forEachIndexed { deviceIndex, device ->
            appendLine("DISPOSITIVO USB ${deviceIndex + 1}")
            appendLine("VID:PID = %04X:%04X".format(device.vendorId, device.productId))
            appendLine("Nome interno: ${device.deviceName}")
            appendLine("Fabricante: ${device.manufacturerName ?: "(não informado pelo Android)"}")
            appendLine("Produto: ${device.productName ?: "(não informado pelo Android)"}")
            appendLine("Classe/subclasse/protocolo: ${device.deviceClass}/${device.deviceSubclass}/${device.deviceProtocol}")
            appendLine("Versão USB: ${device.version}")
            appendLine("Interfaces: ${device.interfaceCount}")
            for (interfaceIndex in 0 until device.interfaceCount) {
                val intf = device.getInterface(interfaceIndex)
                appendLine("  INTERFACE ${intf.id}")
                appendLine("    Classe/subclasse/protocolo: ${intf.interfaceClass}/${intf.interfaceSubclass}/${intf.interfaceProtocol}")
                appendLine("    Endpoints: ${intf.endpointCount}")
                for (endpointIndex in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(endpointIndex)
                    val direction = if (ep.direction == UsbConstants.USB_DIR_IN) "IN (dispositivo → celular)" else "OUT (celular → dispositivo)"
                    val type = when (ep.type) {
                        UsbConstants.USB_ENDPOINT_XFER_CONTROL -> "CONTROL"
                        UsbConstants.USB_ENDPOINT_XFER_ISOC -> "ISOCHRONOUS"
                        UsbConstants.USB_ENDPOINT_XFER_BULK -> "BULK"
                        UsbConstants.USB_ENDPOINT_XFER_INT -> "INTERRUPT"
                        else -> "DESCONHECIDO (${ep.type})"
                    }
                    appendLine("      Endpoint ${ep.address}: ${direction}, tipo=${type}, maxPacket=${ep.maxPacketSize}, intervalo=${ep.interval}")
                }
            }
            appendLine()
        }

        val inputIds = InputDevice.getDeviceIds()
        // getDeviceIds() returns an IntArray; map + filterNotNull keeps this
        // compatible with Kotlin's primitive-array extension overloads.
        val inputs = inputIds.map { id -> InputDevice.getDevice(id) }.filterNotNull()
        val compxReceiverEntries = inputs.filter { input ->
            Build.VERSION.SDK_INT >= 29 &&
                isObservedCompxWirelessReceiver(input.vendorId, input.productId, input.isExternal)
        }
        appendLine("DISPOSITIVOS DE ENTRADA RECONHECIDOS PELO ANDROID: ${inputIds.size}")
        appendLine("Esta lista é independente de UsbManager; um item aqui não prova sozinho que seja USB.")
        if (compxReceiverEntries.isNotEmpty()) {
            appendLine("IDENTIFICAÇÃO PROVÁVEL: receptor sem fio Compx 2.4 GHz observado no teste Redragon M815-STD (VID:PID 3554:F5D5).")
            appendLine("Entradas lógicas com esse VID:PID e marcadas como externas: ${compxReceiverEntries.size}. Isso não representa necessariamente a mesma quantidade de receptores físicos.")
            appendLine("UsbManager não forneceu descritores USB nesta captura; não há interfaces/endpoints disponíveis para inspeção por esta API.")
            appendLine("Nenhum protocolo de configuração foi acessado e nenhum comando foi enviado.")
            appendLine()
        }
        if (inputIds.isEmpty()) {
            appendLine("Nenhum dispositivo de entrada foi retornado pelo Android.")
        }
        inputIds.forEachIndexed { index, id ->
            val input = InputDevice.getDevice(id) ?: return@forEachIndexed
            val external = if (Build.VERSION.SDK_INT >= 29) input.isExternal.toString() else "não disponível nesta versão"
            appendLine("ENTRADA ${index + 1}")
            appendLine("ID Android: ${input.id}")
            appendLine("Nome: ${input.name}")
            appendLine("Descriptor: ${input.descriptor}")
            appendLine("VID:PID: %04X:%04X".format(input.vendorId, input.productId))
            appendLine("Fontes: 0x%08X".format(input.sources))
            appendLine("Externo: ${external}")
            appendLine("Tipo de teclado: ${input.keyboardType}")
            appendLine()
        }
    }
}

@Composable
fun UsbDiagnosticsScreen(
    report: String,
    onRefresh: () -> Unit,
    onReadHidDescriptor: () -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("DIAGNÓSTICO USB", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Leitura passiva: consulta descritores USB e a lista de entradas do Android. Não abre o dispositivo, não assume o controle do mouse e não envia comandos.",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRefresh) { Text("Atualizar") }
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copiar relatório") }
            OutlinedButton(onClick = onBack) { Text("Voltar") }
        }
        OutlinedButton(onClick = onReadHidDescriptor, modifier = Modifier.fillMaxWidth()) {
            Text("Ler descritor HID do Redragon (somente leitura / USB-C)")
        }
        Text("Use somente com o M815-STD conectado pelo cabo USB-C. A leitura pede permissão USB, não reserva interfaces e não envia comandos de configuração.", style = MaterialTheme.typography.bodySmall)
        Card(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Text(
                text = report.ifBlank { "Toque em Atualizar para listar os dispositivos USB e de entrada." },
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}


/** Matches only the receiver VID/PID observed in the M815-STD 2.4 GHz test. */
internal fun isObservedCompxWirelessReceiver(vendorId: Int, productId: Int, isExternal: Boolean): Boolean =
    isExternal && vendorId == 0x3554 && productId == 0xF5D5
