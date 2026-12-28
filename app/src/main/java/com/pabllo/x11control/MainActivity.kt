package com.pabllo.x11control

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbConstants
import android.view.MotionEvent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Slider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.*
import androidx.compose.ui.Alignment

private val X11GraffitiFont = FontFamily.SansSerif
private val X11TagFont = FontFamily.Cursive

class MainActivity : ComponentActivity() {
    private val usbManager by lazy { getSystemService(USB_SERVICE) as UsbManager }
    private var status by mutableStateOf("Conecte o receptor 2.4 GHz do X11 usando um adaptador OTG.")
    private var details by mutableStateOf("Aguardando dispositivo.")
    private var busy by mutableStateOf(false)
    private var batteryPercent by mutableIntStateOf(-1)
    private var batteryCharging by mutableStateOf(false)
    private var batteryReading by mutableStateOf(false)
    private var showUsbDiagnostics by mutableStateOf(false)
    private var usbDiagnosticReport by mutableStateOf("")
    private var pendingRedragonDescriptorRead by mutableStateOf(false)
    private val permissionAction by lazy { "$packageName.USB_PERMISSION" }
    private val usbConnectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    scanForReceiver()
                    if (showUsbDiagnostics) refreshUsbDiagnostics()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    status = "Receptor USB desconectado."
                    details = "Conecte novamente o receptor X11 por OTG."
                    busy = false
                    if (showUsbDiagnostics) refreshUsbDiagnostics()
                }
            }
        }
    }
    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != permissionAction) return
            val device = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device == null) {
                status = "Não foi possível identificar o dispositivo USB."
                busy = false
            } else if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                if (pendingRedragonDescriptorRead) {
                    pendingRedragonDescriptorRead = false
                    readRedragonHidReportDescriptor(device)
                } else {
                    inspectDevice(device)
                }
            } else {
                pendingRedragonDescriptorRead = false
                status = "Permissão USB negada. Autorize o acesso quando o Android perguntar."
                busy = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(permissionAction)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(permissionReceiver, filter)
        }

        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbConnectionReceiver, usbFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbConnectionReceiver, usbFilter)
        }

        setContent {
            var showSplash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(3000)
                showSplash = false
            }
            MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(primary = Color(0xFFE5484D), secondary = Color(0xFFFF8585), background = Color(0xFF100D10), surface = Color(0xFF1B1518), onSurface = Color(0xFFF7ECEC))) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF100D10)) {
                    if (showSplash) X11SplashScreen()
                    else if (showUsbDiagnostics) {
                        UsbDiagnosticsScreen(
                            report = usbDiagnosticReport,
                            onRefresh = ::refreshUsbDiagnostics,
                            onReadHidDescriptor = ::requestRedragonHidDescriptorRead,
                            onBack = { showUsbDiagnostics = false }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            X11Dashboard(
                                status = status, details = details, busy = busy,
                                batteryPercent = batteryPercent, batteryCharging = batteryCharging,
                                batteryReading = batteryReading, onReadBattery = ::readBatteryOnce,
                                onScan = ::scanForReceiver,
                                onApplyPolling = ::applyPolling, onApplyDpi = ::applyDpiStages,
                                onApplyLighting = ::applyLighting, onApplyButtonMapping = ::applyButtonMapping
                            )
                            Button(
                                onClick = {
                                    refreshUsbDiagnostics()
                                    showUsbDiagnostics = true
                                },
                                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                            ) { Text("Diagnóstico USB") }
                        }
                    }
                }
            }
        }
        scanForReceiver()
    }


    private fun refreshUsbDiagnostics() {
        usbDiagnosticReport = UsbDiagnostics.buildReport(usbManager.deviceList.values.toList())
    }

    private fun requestRedragonHidDescriptorRead() {
        val device = usbManager.deviceList.values.firstOrNull {
            it.vendorId == 0x3554 && it.productId == 0xF55E
        }
        if (device == null) {
            usbDiagnosticReport += "\\nLEITURA HID CANCELADA: conecte o Redragon M815-STD pelo cabo USB-C. O receptor 2.4 GHz não está acessível pelo UsbManager nesta captura.\\n"
            return
        }
        if (busy) return
        if (usbManager.hasPermission(device)) {
            readRedragonHidReportDescriptor(device)
        } else {
            pendingRedragonDescriptorRead = true
            busy = true
            status = "Aguardando permissão USB para ler somente o descritor HID..."
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val permissionIntent = PendingIntent.getBroadcast(
                this, 1, Intent(permissionAction).setPackage(packageName), flags
            )
            usbManager.requestPermission(device, permissionIntent)
        }
    }

    /**
     * Standard USB GET_DESCRIPTOR for the HID report descriptor on interface 1.
     * Read-only: no interface claim/detach, no endpoint polling, and no HID/vendor writes.
     */
    /** Read-only USB descriptor probe. Prefers Android raw descriptors before control GET_DESCRIPTOR. */
    private fun readRedragonHidReportDescriptor(device: UsbDevice) {
        busy = true
        status = "Inspecionando descritores USB (somente leitura)..."
        Thread {
            val output = try {
                val connection = usbManager.openDevice(device)
                    ?: throw IllegalStateException("UsbManager.openDevice retornou null.")
                try {
                    fun hex(bytes: ByteArray) = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                    fun controlIn(requestType: Int, value: Int, index: Int, length: Int): ByteArray {
                        require(length in 1..4096)
                        val buffer = ByteArray(length)
                        val count = connection.controlTransfer(requestType, 0x06, value, index, buffer, length, 1500)
                        if (count < 0) throw IllegalStateException("GET_DESCRIPTOR falhou: tipo=0x%02X valor=0x%04X índice=%d retorno=%d".format(requestType, value, index, count))
                        return buffer.copyOf(count)
                    }
                    val report = StringBuilder("INVESTIGAÇÃO USB SOMENTE-LEITURA — M815-STD\\nVID:PID 3554:F55E\\n")
                    report.append("Nenhuma interface reservada; nenhuma escrita enviada.\\n\\n")
                    val raw = try { connection.rawDescriptors } catch (e: Exception) { null }
                    var config = ByteArray(0)
                    if (raw != null && raw.size >= 18) {
                        report.append("RAW DESCRIPTORS: ").append(raw.size).append(" bytes recebidos de UsbDeviceConnection.getRawDescriptors().\\n")
                        report.append(hex(raw)).append("\\n\\n")
                        var offset = 0
                        var configStart = -1
                        var configLength = 0
                        while (offset + 2 <= raw.size) {
                            val len = raw[offset].toInt() and 255
                            val type = raw[offset + 1].toInt() and 255
                            if (len < 2 || offset + len > raw.size) break
                            if (type == 0x02 && len >= 9) {
                                configStart = offset
                                configLength = (raw[offset + 2].toInt() and 255) or ((raw[offset + 3].toInt() and 255) shl 8)
                                if (configLength in 9..(raw.size - configStart)) { config = raw.copyOfRange(configStart, configStart + configLength); break }
                            }
                            offset += len
                        }
                        if (config.isEmpty()) report.append("Não foi possível separar um descritor de configuração completo dos descritores brutos.\\n")
                    } else {
                        report.append("getRawDescriptors() não retornou dados suficientes; tentando GET_DESCRIPTOR padrão.\\n")
                        val dev = controlIn(0x80, 0x0100, 0, 18)
                        report.append("DEVICE DESCRIPTOR (").append(dev.size).append(" bytes):\\n").append(hex(dev)).append("\\n")
                        if (dev.size < 18) throw IllegalStateException("Descritor de dispositivo incompleto.")
                        val header = controlIn(0x80, 0x0200, 0, 9)
                        if (header.size < 9) throw IllegalStateException("Cabeçalho de configuração incompleto.")
                        val total = (header[2].toInt() and 255) or ((header[3].toInt() and 255) shl 8)
                        if (total !in 9..4096) throw IllegalStateException("Tamanho total da configuração inválido: $total")
                        config = controlIn(0x80, 0x0200, 0, total)
                    }
                    if (config.isEmpty()) throw IllegalStateException("Descritor de configuração USB não disponível.")
                    report.append("CONFIGURATION DESCRIPTOR: ").append(config.size).append(" bytes.\\n").append(hex(config)).append("\\n\\n")
                    var offset = 0
                    var iface = -1
                    val targets = mutableListOf<Pair<Int, Int>>()
                    while (offset + 2 <= config.size) {
                        val len = config[offset].toInt() and 255
                        val type = config[offset + 1].toInt() and 255
                        if (len < 2 || offset + len > config.size) break
                        if (type == 0x04 && len >= 9) {
                            iface = config[offset + 2].toInt() and 255
                            val cls = config[offset + 5].toInt() and 255
                            report.append("Interface ").append(iface).append(": classe=0x%02X\\n".format(cls))
                        } else if (type == 0x21 && len >= 9 && iface >= 0) {
                            val count = config[offset + 5].toInt() and 255
                            var sub = offset + 6
                            repeat(count) {
                                if (sub + 3 <= offset + len) {
                                    val subType = config[sub].toInt() and 255
                                    val subLen = (config[sub + 1].toInt() and 255) or ((config[sub + 2].toInt() and 255) shl 8)
                                    if (subType == 0x22 && subLen in 1..1024) targets.add(iface to subLen)
                                    sub += 3
                                }
                            }
                        }
                        offset += len
                    }
                    if (targets.isEmpty()) report.append("Nenhum HID report descriptor anunciado foi localizado.\\n")
                    for ((number, length) in targets.distinctBy { it.first }) {
                        report.append("\\nHID REPORT DESCRIPTOR — interface ").append(number).append(" (").append(length).append(" bytes anunciados)\\n")
                        try {
                            val bytes = controlIn(0x81, 0x2200, number, length)
                            report.append("Recebidos: ").append(bytes.size).append(" bytes\\n").append(hex(bytes)).append("\\n")
                        } catch (e: Exception) { report.append("Falha nesta interface: ").append(e.message).append("\\n") }
                    }
                    report.toString()
                } finally { connection.close() }
            } catch (error: Exception) {
                "Falha na investigação somente-leitura: ${error.message ?: error.javaClass.simpleName}. Nenhum comando de configuração foi enviado."
            }
            runOnUiThread {
                usbDiagnosticReport += "\\n\\n$output\\n"
                status = "Leitura de descritores finalizada."
                busy = false
                pendingRedragonDescriptorRead = false
            }
        }.apply { name = "Redragon-USB-Descriptors-ReadOnly"; isDaemon = true; start() }
    }

    private fun scanForReceiver() {
        val devices = usbManager.deviceList.values.toList()
        if (devices.isEmpty()) {
            status = "Nenhum dispositivo USB encontrado. Conecte o receptor X11 por OTG."
            details = "O Android ainda não detectou um dispositivo USB."
            return
        }

        val supported = devices.firstOrNull {
            it.vendorId == X11UsbController.VID &&
                (it.productId == X11UsbController.PID_RECEIVER ||
                 it.productId == X11UsbController.PID_WIRED)
        }

        if (supported == null) {
            status = "USB detectado, mas não corresponde ao identificador conhecido do X11."
            details = devices.joinToString("\n") {
                "%04X:%04X — %s".format(it.vendorId, it.productId, it.productName ?: it.deviceName)
            }
            return
        }

        details = "Dispositivo: %04X:%04X\nInterfaces USB: %d".format(
            supported.vendorId, supported.productId, supported.interfaceCount
        )
        if (usbManager.hasPermission(supported)) {
            inspectDevice(supported)
        } else {
            busy = true
            status = "Aguardando autorização USB do Android..."
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val permissionIntent = PendingIntent.getBroadcast(
                this, 0, Intent(permissionAction).setPackage(packageName), flags
            )
            usbManager.requestPermission(supported, permissionIntent)
        }
    }


    private fun withAuthorizedX11(action: (UsbDevice) -> UsbInspectionResult) {
        val device = usbManager.deviceList.values.firstOrNull {
            it.vendorId == X11UsbController.VID &&
                (it.productId == X11UsbController.PID_RECEIVER || it.productId == X11UsbController.PID_WIRED)
        }
        if (device == null) {
            status = "Conecte o receptor X11 por OTG antes de aplicar uma configuração."
            return
        }
        if (!usbManager.hasPermission(device)) {
            status = "Autorize o acesso USB e tente novamente."
            scanForReceiver()
            return
        }
        if (busy) return
        busy = true
        status = "Enviando configuração e verificando a resposta do mouse..."
        Thread {
            val result = try {
                action(device)
            } catch (error: Exception) {
                UsbInspectionResult(
                    "Falha ao comunicar com o X11.",
                    error.message ?: error.javaClass.simpleName
                )
            }
            runOnUiThread {
                status = result.status
                details = result.details
                busy = false
            }
        }.apply { name = "X11-Usb-Command"; isDaemon = true; start() }
    }

    // Leitura pontual: reivindica a interface HID 2 apenas durante uma tentativa curta.
    // Não mantém thread de monitoramento nem consulta a bateria em segundo plano.
    private fun readBatteryOnce() {
        if (batteryReading || busy) return
        val device = usbManager.deviceList.values.firstOrNull {
            it.vendorId == X11UsbController.VID && it.productId == X11UsbController.PID_RECEIVER
        }
        if (device == null || !usbManager.hasPermission(device)) {
            status = "Conecte o receptor 2.4 GHz e autorize o acesso USB antes de ler a bateria."
            return
        }
        batteryReading = true
        Thread {
            var percent: Int? = null
            var charging = false
            var diagnostic = "Nenhum evento de bateria foi recebido nesta tentativa."
            val connection = usbManager.openDevice(device)
            if (connection == null) {
                diagnostic = "Não foi possível abrir o receptor USB."
            } else {
                val hid = (0 until device.interfaceCount).map { device.getInterface(it) }
                    .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
                if (hid == null) {
                    diagnostic = "Interface HID 2 não encontrada."
                } else if (!connection.claimInterface(hid, true)) {
                    diagnostic = "Não foi possível reservar temporariamente a interface HID 2."
                } else {
                    try {
                        val endpoint = (0 until hid.endpointCount).map { hid.getEndpoint(it) }
                            .firstOrNull { it.direction == UsbConstants.USB_DIR_IN && it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
                        if (endpoint == null) {
                            diagnostic = "Endpoint de entrada da interface 2 não encontrado."
                        } else {
                            val packet = ByteArray(endpoint.maxPacketSize.coerceAtLeast(8))
                            val count = connection.bulkTransfer(endpoint, packet, packet.size, 1600)
                            if (count >= 5) {
                                val event = X11Protocol.parseBatteryEvent(packet.copyOf(count))
                                if (event != null) {
                                    percent = event.first
                                    charging = event.second
                                    diagnostic = "Evento válido de bateria recebido pela interface HID 2."
                                } else diagnostic = "O receptor respondeu, mas o pacote não era um evento de bateria reconhecido."
                            } else diagnostic = "Nenhum evento espontâneo recebido em 1,6 segundo."
                        }
                    } catch (error: Exception) {
                        diagnostic = "Falha na leitura pontual: ${error.message ?: error.javaClass.simpleName}"
                    } finally {
                        try { connection.releaseInterface(hid) } catch (_: Exception) {}
                    }
                }
                connection.close()
            }
            runOnUiThread {
                if (percent != null) {
                    batteryPercent = percent!!
                    batteryCharging = charging
                }
                details = diagnostic + "\nA interface USB foi liberada ao final da tentativa."
                batteryReading = false
            }
        }.apply { name = "X11-Battery-OneShot"; isDaemon = true; start() }
    }

    private fun applyPolling(hz: Int) {
        withAuthorizedX11 { device -> X11UsbController.setPollingRate(usbManager, device, hz) }
    }

    private fun applyDpiStages(stages: List<Int>, activeStage: Int, angleSnap: Boolean, rippleControl: Boolean) {
        withAuthorizedX11 { device ->
            X11UsbController.setDpiStages(
                usbManager, device,
                stages = stages,
                activeStage = activeStage,
                angleSnap = angleSnap,
                rippleControl = rippleControl
            )
        }
    }

    private fun applyButtonMapping(actions: List<String>) {
        withAuthorizedX11 { device -> X11UsbController.setButtonMapping(usbManager, device, actions) }
    }

    private fun applyLighting(mode: Int, rgb: List<Int>, speed: Int, brightness: Int, debounce: Int) {
        withAuthorizedX11 { device ->
            X11UsbController.setLighting(usbManager, device, mode, rgb[0], rgb[1], rgb[2], debounce, speed, brightness)
        }
    }

    private fun inspectDevice(device: UsbDevice) {
        // busy também representa a espera pela autorização USB. Quando o Android
        // concede a permissão, a inspeção precisa continuar mesmo com busy=true.
        busy = true
        status = "Receptor reconhecido. Lendo identificação e configurações..."
        Thread {
            val result = try {
                X11UsbController.inspect(usbManager, device)
            } catch (error: Exception) {
                UsbInspectionResult(
                    "Falha ao ler o receptor X11.",
                    error.message ?: error.javaClass.simpleName
                )
            }
            runOnUiThread {
                status = result.status
                details = result.details
                busy = false
            }
        }.apply { name = "X11-Usb-Inspect"; isDaemon = true; start() }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(permissionReceiver)
        } catch (_: IllegalArgumentException) {
        }
        try {
            unregisterReceiver(usbConnectionReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun X11Dashboard(
    status: String,
    details: String,
    busy: Boolean,
    batteryPercent: Int,
    batteryCharging: Boolean,
    batteryReading: Boolean,
    onReadBattery: () -> Unit,
    onScan: () -> Unit,
    onApplyPolling: (Int) -> Unit,
    onApplyDpi: (List<Int>, Int, Boolean, Boolean) -> Unit,
    onApplyLighting: (Int, List<Int>, Int, Int, Int) -> Unit,
    onApplyButtonMapping: (List<String>) -> Unit
) {
            var diagnosticExpanded by remember { mutableStateOf(false) }
        val dpiValues = remember { mutableStateListOf("800", "1600", "2400", "3200", "5000", "22000") }
        var activeDpiStage by remember { mutableIntStateOf(2) }
        var angleSnap by remember { mutableStateOf(false) }
        var rippleControl by remember { mutableStateOf(false) }
        var lightingMode by remember { mutableIntStateOf(1) }
        var red by remember { mutableFloatStateOf(0f) }
        var green by remember { mutableFloatStateOf(1f) }
        var blue by remember { mutableFloatStateOf(0f) }
        var speed by remember { mutableFloatStateOf(6f) }
        var brightness by remember { mutableFloatStateOf(8f) }
        var debounce by remember { mutableFloatStateOf(4f) }
        val buttonActions = remember { mutableStateListOf("left", "right", "middle", "forward", "back") }
        var expandedButtonMenu by remember { mutableIntStateOf(-1) }
        val buttonNames = listOf("Clique esquerdo", "Clique direito", "Clique do meio", "Botão lateral 4 (avançar)", "Botão lateral 5 (voltar)")
        val buttonOptions = listOf(
            "Clique esquerdo" to "left", "Clique direito" to "right", "Clique do meio" to "middle",
            "Voltar" to "back", "Avançar" to "forward", "Desativado" to "off",
            "Duplo clique" to "double_click", "Fire" to "fire", "Rolar para cima" to "scroll_up",
            "Rolar para baixo" to "scroll_down", "Alternar DPI" to "dpi_cycle", "Aumentar DPI" to "dpi_up",
            "Diminuir DPI" to "dpi_down", "Play/Pause" to "play_pause", "Volume +" to "volume_up",
            "Volume -" to "volume_down", "Silenciar" to "mute", "Página inicial" to "browser_home",
            "Voltar no navegador" to "browser_back", "Avançar no navegador" to "browser_forward"
        )
        var expandedSection by remember { mutableStateOf("performance") }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color(0xFF101216))
    ) {
        val desktopLayout = maxWidth >= 760.dp && maxHeight >= 420.dp
        if (desktopLayout) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "performance") "" else "performance" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("DESEMPENHO", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Polling rate e seis níveis de DPI", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "performance") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "performance") {

                Text("Polling rate (configuração do mouse)")
                Button(onClick = { onApplyPolling(125) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 125 Hz") }
                Button(onClick = { onApplyPolling(250) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 250 Hz") }
                Button(onClick = { onApplyPolling(500) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 500 Hz") }
                Button(onClick = { onApplyPolling(1000) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 1000 Hz") }
                Text("A confirmação aparece no resultado: ACK recebido + leitura do relatório 0x06 igual ao valor enviado.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("Seis estágios de DPI · máximo 22.000", style = MaterialTheme.typography.titleSmall)
                Text("Selecione qual estágio ficará ativo no mouse:", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..6).forEach { stage ->
                        FilterChip(
                            selected = activeDpiStage == stage,
                            onClick = {
                                activeDpiStage = stage
                                val parsedStages = dpiValues.map { it.toIntOrNull() }
                                if (parsedStages.all { it != null && it in 50..22000 }) {
                                    onApplyDpi(parsedStages.filterNotNull(), stage, angleSnap, rippleControl)
                                }
                            },
                            enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                            label = { Text("${stage}") }
                        )
                    }
                }
                dpiValues.forEachIndexed { index, value ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Estágio ${index + 1}", color = if (activeDpiStage == index + 1) Color(0xFFE34B52) else Color(0xFFADB3BD))
                            Text("${value} DPI", color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        }
                        Slider(
                            value = (value.toIntOrNull() ?: 800).coerceIn(50, 22000).toFloat(),
                            onValueChange = {
                                val rawDpi = it.toInt().coerceIn(50, 22000)
                                // O protocolo do X11 aceita passos de 50 DPI até 10.000
                                // e de 100 DPI acima disso; arredondar evita comandos inválidos.
                                val snappedDpi = if (rawDpi <= 10000) {
                                    ((rawDpi + 25) / 50) * 50
                                } else {
                                    ((rawDpi + 50) / 100) * 100
                                }
                                dpiValues[index] = snappedDpi.coerceIn(50, 22000).toString()
                            },
                            valueRange = 50f..22000f,
                            enabled = !busy,
                            steps = 0
                        )
                    }
                }
                Text("Limite oficial do Attack Shark X11: 22.000 DPI.", color = Color(0xFFADB3BD), style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Angle Snap")
                    Switch(checked = angleSnap, onCheckedChange = { angleSnap = it }, enabled = !busy)
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Ripple Control")
                    Switch(checked = rippleControl, onCheckedChange = { rippleControl = it }, enabled = !busy)
                }
                Button(
                    onClick = {
                        val parsed = dpiValues.map { it.toIntOrNull() }
                        if (parsed.all { it != null }) onApplyDpi(parsed.filterNotNull(), activeDpiStage, angleSnap, rippleControl)
                    },
                    enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar DPI e ativar estágio ${activeDpiStage}") }
                }

            }
        }
                            Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "buttons") "" else "buttons" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("MAPEAMENTO DOS BOTÕES", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Funções dos cinco botões configuráveis", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "buttons") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "buttons") {

                Text("Escolha a função dos cinco botões configuráveis. O botão físico de DPI e a roda permanecem com as funções originais.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))
                buttonActions.forEachIndexed { index, action ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(buttonNames[index], modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Box {
                            androidx.compose.material3.TextButton(onClick = { expandedButtonMenu = index }, enabled = !busy) {
                                Text(buttonOptions.firstOrNull { it.second == action }?.first ?: action)
                            }
                            androidx.compose.material3.DropdownMenu(
                                expanded = expandedButtonMenu == index,
                                onDismissRequest = { expandedButtonMenu = -1 }
                            ) {
                                buttonOptions.forEach { option ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(option.first) },
                                        onClick = { buttonActions[index] = option.second; expandedButtonMenu = -1 }
                                    )
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { onApplyButtonMapping(buttonActions.toList()) },
                    enabled = !busy && "left" in buttonActions,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar mapeamento dos botões") }
                Text("O receptor confirma o envio, mas o protocolo não permite reler esse mapa. É necessário pressionar os botões para validar o resultado.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))
                }

            }
        }
                }
                Column(Modifier.weight(1.12f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    X11Hero()
                    Spacer(Modifier.height(8.dp))
                    BatteryPanel(percent = batteryPercent, charging = batteryCharging, reading = batteryReading, onRead = onReadBattery, busy = busy)
                    androidx.compose.material3.Surface(
                        onClick = onScan,
                        enabled = !busy,
                        color = Color(0xFF171A20).copy(alpha = 0.72f),
                        contentColor = Color(0xFFB8C0CC),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(6.dp).background(
                                if (busy) Color(0xFFFFC857) else if (status.contains("reconhecido", true) || status.contains("configuração", true)) Color(0xFF45D483) else Color(0xFFFF626B),
                                androidx.compose.foundation.shape.CircleShape
                            ))
                            Text(
                                if (busy) "VERIFICANDO" else if (status.contains("reconhecido", true) || status.contains("configuração", true)) "X11 CONECTADO" else "USB · AGUARDANDO",
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "rgb") "" else "rgb" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ILUMINAÇÃO RGB", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Cores, efeitos, brilho e debounce", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "rgb") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "rgb") {

                Box(
                    Modifier.fillMaxWidth().height(72.dp)
                        .background(
                            Brush.linearGradient(listOf(Color(red, green, blue).copy(alpha = 0.28f), Color(0xFF202A45))),
                            RoundedCornerShape(16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("X11 RGB", color = Color(red, green, blue), style = MaterialTheme.typography.titleLarge)
                }

                fun sendLighting(
                    mode: Int = lightingMode,
                    r: Float = red,
                    g: Float = green,
                    b: Float = blue,
                    currentSpeed: Float = speed,
                    currentBrightness: Float = brightness,
                    currentDebounce: Float = debounce
                ) {
                    onApplyLighting(
                        mode,
                        listOf((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt()),
                        currentSpeed.toInt(),
                        currentBrightness.toInt(),
                        currentDebounce.toInt()
                    )
                }

                Text("Cores rápidas", style = MaterialTheme.typography.titleSmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        Color(0xFF39E58C), Color(0xFF398BFF), Color(0xFFAA65FF), Color(0xFFFF5FA2),
                        Color(0xFFFF4545), Color(0xFF36E4E8), Color(0xFFFFD34D), Color.White
                    ).forEach { color ->
                        androidx.compose.material3.Surface(
                            onClick = {
                                red = color.red
                                green = color.green
                                blue = color.blue
                                sendLighting(r = color.red, g = color.green, b = color.blue)
                            },
                            enabled = !busy,
                            color = color,
                            shape = androidx.compose.foundation.shape.CircleShape,
                            modifier = Modifier.weight(1f).size(30.dp)
                        ) {}
                    }
                }
                Text("Toque em uma cor para aplicar imediatamente.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))

                Text("Efeito de iluminação", style = MaterialTheme.typography.titleSmall)
                val modes = listOf("Desligada", "Fixa", "Respiração", "Neon", "Ciclo de cores", "DPI fixo", "DPI respirando")
                modes.forEachIndexed { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = lightingMode == index,
                            onClick = {
                                lightingMode = index
                                sendLighting(mode = index)
                            },
                            enabled = !busy
                        )
                        Text(name)
                    }
                }

                Text("Ajustes finos", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Brilho", color = Color(0xFFE7E1E2))
                    Text("${(brightness / 8f * 100).toInt()}%", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = brightness,
                    onValueChange = { brightness = it },
                    onValueChangeFinished = { sendLighting(currentBrightness = brightness) },
                    valueRange = 1f..8f,
                    steps = 6,
                    enabled = !busy
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Velocidade", color = Color(0xFFE7E1E2))
                    Text("${speed.toInt()}/8", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    onValueChangeFinished = { sendLighting(currentSpeed = speed) },
                    valueRange = 4f..8f,
                    steps = 3,
                    enabled = !busy
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Debounce dos botões", color = Color(0xFFE7E1E2))
                    Text("${debounce.toInt()} ms", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = debounce,
                    onValueChange = { debounce = it },
                    onValueChangeFinished = { sendLighting(currentDebounce = debounce) },
                    valueRange = 2f..25f,
                    steps = 22,
                    enabled = !busy
                )
                Text(
                    "As cores, os efeitos e os ajustes são enviados automaticamente ao mouse. Não é necessário botão Aplicar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC2B0B2)
                )
                }

            }
        }
                            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B2A38)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { diagnosticExpanded = !diagnosticExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("DIAGNÓSTICO USB", color = Color(0xFF7DD3FC), style = MaterialTheme.typography.titleSmall, letterSpacing = 1.sp)
                        Text(
                            if (diagnosticExpanded) "Informações técnicas do receptor" else "Toque para consultar os detalhes da conexão",
                            color = Color(0xFFB7C9D8),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(if (diagnosticExpanded) "⌃" else "⌄", color = Color(0xFF7DD3FC), fontSize = 24.sp)
                }
                if (diagnosticExpanded) {
                    Text(details, style = MaterialTheme.typography.bodySmall, color = Color(0xFFE0EAF2))
                }
            }
        }
                            Text(
            "As alterações de DPI, polling e iluminação são verificadas por leitura. A validação final depende do receptor físico no Galaxy S10 Plus.",
            style = MaterialTheme.typography.bodySmall
        )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                X11Hero()
                BatteryPanel(percent = batteryPercent, charging = batteryCharging, reading = batteryReading, onRead = onReadBattery, busy = busy)
                        androidx.compose.material3.Surface(
                    onClick = onScan,
                    enabled = !busy,
                    color = Color(0xFF171A20).copy(alpha = 0.72f),
                    contentColor = Color(0xFFB8C0CC),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(6.dp).background(
                            if (busy) Color(0xFFFFC857) else if (status.contains("reconhecido", true) || status.contains("configuração", true)) Color(0xFF45D483) else Color(0xFFFF626B),
                            androidx.compose.foundation.shape.CircleShape
                        ))
                        Text(if (busy) "VERIFICANDO" else if (status.contains("reconhecido", true) || status.contains("configuração", true)) "X11 CONECTADO" else "USB · AGUARDANDO", fontSize = 9.sp, letterSpacing = 0.8.sp)
                    }
                }
                        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "performance") "" else "performance" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("DESEMPENHO", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Polling rate e seis níveis de DPI", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "performance") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "performance") {

                Text("Polling rate (configuração do mouse)")
                Button(onClick = { onApplyPolling(125) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 125 Hz") }
                Button(onClick = { onApplyPolling(250) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 250 Hz") }
                Button(onClick = { onApplyPolling(500) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 500 Hz") }
                Button(onClick = { onApplyPolling(1000) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 1000 Hz") }
                Text("A confirmação aparece no resultado: ACK recebido + leitura do relatório 0x06 igual ao valor enviado.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("Seis estágios de DPI · máximo 22.000", style = MaterialTheme.typography.titleSmall)
                Text("Selecione qual estágio ficará ativo no mouse:", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..6).forEach { stage ->
                        FilterChip(
                            selected = activeDpiStage == stage,
                            onClick = {
                                activeDpiStage = stage
                                val parsedStages = dpiValues.map { it.toIntOrNull() }
                                if (parsedStages.all { it != null && it in 50..22000 }) {
                                    onApplyDpi(parsedStages.filterNotNull(), stage, angleSnap, rippleControl)
                                }
                            },
                            enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                            label = { Text("${stage}") }
                        )
                    }
                }
                dpiValues.forEachIndexed { index, value ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Estágio ${index + 1}", color = if (activeDpiStage == index + 1) Color(0xFFE34B52) else Color(0xFFADB3BD))
                            Text("${value} DPI", color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        }
                        Slider(
                            value = (value.toIntOrNull() ?: 800).coerceIn(50, 22000).toFloat(),
                            onValueChange = {
                                val rawDpi = it.toInt().coerceIn(50, 22000)
                                // O protocolo do X11 aceita passos de 50 DPI até 10.000
                                // e de 100 DPI acima disso; arredondar evita comandos inválidos.
                                val snappedDpi = if (rawDpi <= 10000) {
                                    ((rawDpi + 25) / 50) * 50
                                } else {
                                    ((rawDpi + 50) / 100) * 100
                                }
                                dpiValues[index] = snappedDpi.coerceIn(50, 22000).toString()
                            },
                            valueRange = 50f..22000f,
                            enabled = !busy,
                            steps = 0
                        )
                    }
                }
                Text("Limite oficial do Attack Shark X11: 22.000 DPI.", color = Color(0xFFADB3BD), style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Angle Snap")
                    Switch(checked = angleSnap, onCheckedChange = { angleSnap = it }, enabled = !busy)
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Ripple Control")
                    Switch(checked = rippleControl, onCheckedChange = { rippleControl = it }, enabled = !busy)
                }
                Button(
                    onClick = {
                        val parsed = dpiValues.map { it.toIntOrNull() }
                        if (parsed.all { it != null }) onApplyDpi(parsed.filterNotNull(), activeDpiStage, angleSnap, rippleControl)
                    },
                    enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar DPI e ativar estágio ${activeDpiStage}") }
                }

            }
        }
                        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "buttons") "" else "buttons" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("MAPEAMENTO DOS BOTÕES", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Funções dos cinco botões configuráveis", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "buttons") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "buttons") {

                Text("Escolha a função dos cinco botões configuráveis. O botão físico de DPI e a roda permanecem com as funções originais.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))
                buttonActions.forEachIndexed { index, action ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(buttonNames[index], modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Box {
                            androidx.compose.material3.TextButton(onClick = { expandedButtonMenu = index }, enabled = !busy) {
                                Text(buttonOptions.firstOrNull { it.second == action }?.first ?: action)
                            }
                            androidx.compose.material3.DropdownMenu(
                                expanded = expandedButtonMenu == index,
                                onDismissRequest = { expandedButtonMenu = -1 }
                            ) {
                                buttonOptions.forEach { option ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(option.first) },
                                        onClick = { buttonActions[index] = option.second; expandedButtonMenu = -1 }
                                    )
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { onApplyButtonMapping(buttonActions.toList()) },
                    enabled = !busy && "left" in buttonActions,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar mapeamento dos botões") }
                Text("O receptor confirma o envio, mas o protocolo não permite reler esse mapa. É necessário pressionar os botões para validar o resultado.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))
                }

            }
        }
                        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expandedSection = if (expandedSection == "rgb") "" else "rgb" }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ILUMINAÇÃO RGB", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text("Cores, efeitos, brilho e debounce", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (expandedSection == "rgb") "−" else "+", color = Color(0xFFE5484D), fontSize = 22.sp)
                }
                if (expandedSection == "rgb") {

                Box(
                    Modifier.fillMaxWidth().height(72.dp)
                        .background(
                            Brush.linearGradient(listOf(Color(red, green, blue).copy(alpha = 0.28f), Color(0xFF202A45))),
                            RoundedCornerShape(16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("X11 RGB", color = Color(red, green, blue), style = MaterialTheme.typography.titleLarge)
                }

                fun sendLighting(
                    mode: Int = lightingMode,
                    r: Float = red,
                    g: Float = green,
                    b: Float = blue,
                    currentSpeed: Float = speed,
                    currentBrightness: Float = brightness,
                    currentDebounce: Float = debounce
                ) {
                    onApplyLighting(
                        mode,
                        listOf((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt()),
                        currentSpeed.toInt(),
                        currentBrightness.toInt(),
                        currentDebounce.toInt()
                    )
                }

                Text("Cores rápidas", style = MaterialTheme.typography.titleSmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        Color(0xFF39E58C), Color(0xFF398BFF), Color(0xFFAA65FF), Color(0xFFFF5FA2),
                        Color(0xFFFF4545), Color(0xFF36E4E8), Color(0xFFFFD34D), Color.White
                    ).forEach { color ->
                        androidx.compose.material3.Surface(
                            onClick = {
                                red = color.red
                                green = color.green
                                blue = color.blue
                                sendLighting(r = color.red, g = color.green, b = color.blue)
                            },
                            enabled = !busy,
                            color = color,
                            shape = androidx.compose.foundation.shape.CircleShape,
                            modifier = Modifier.weight(1f).size(30.dp)
                        ) {}
                    }
                }
                Text("Toque em uma cor para aplicar imediatamente.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2B0B2))

                Text("Efeito de iluminação", style = MaterialTheme.typography.titleSmall)
                val modes = listOf("Desligada", "Fixa", "Respiração", "Neon", "Ciclo de cores", "DPI fixo", "DPI respirando")
                modes.forEachIndexed { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = lightingMode == index,
                            onClick = {
                                lightingMode = index
                                sendLighting(mode = index)
                            },
                            enabled = !busy
                        )
                        Text(name)
                    }
                }

                Text("Ajustes finos", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Brilho", color = Color(0xFFE7E1E2))
                    Text("${(brightness / 8f * 100).toInt()}%", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = brightness,
                    onValueChange = { brightness = it },
                    onValueChangeFinished = { sendLighting(currentBrightness = brightness) },
                    valueRange = 1f..8f,
                    steps = 6,
                    enabled = !busy
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Velocidade", color = Color(0xFFE7E1E2))
                    Text("${speed.toInt()}/8", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    onValueChangeFinished = { sendLighting(currentSpeed = speed) },
                    valueRange = 4f..8f,
                    steps = 3,
                    enabled = !busy
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Debounce dos botões", color = Color(0xFFE7E1E2))
                    Text("${debounce.toInt()} ms", color = Color(0xFFFF8585), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Slider(
                    value = debounce,
                    onValueChange = { debounce = it },
                    onValueChangeFinished = { sendLighting(currentDebounce = debounce) },
                    valueRange = 2f..25f,
                    steps = 22,
                    enabled = !busy
                )
                Text(
                    "As cores, os efeitos e os ajustes são enviados automaticamente ao mouse. Não é necessário botão Aplicar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC2B0B2)
                )
                }

            }
        }
                        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B2A38)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { diagnosticExpanded = !diagnosticExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("DIAGNÓSTICO USB", color = Color(0xFF7DD3FC), style = MaterialTheme.typography.titleSmall, letterSpacing = 1.sp)
                        Text(
                            if (diagnosticExpanded) "Informações técnicas do receptor" else "Toque para consultar os detalhes da conexão",
                            color = Color(0xFFB7C9D8),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(if (diagnosticExpanded) "⌃" else "⌄", color = Color(0xFF7DD3FC), fontSize = 24.sp)
                }
                if (diagnosticExpanded) {
                    Text(details, style = MaterialTheme.typography.bodySmall, color = Color(0xFFE0EAF2))
                }
            }
        }
                        Text(
            "As alterações de DPI, polling e iluminação são verificadas por leitura. A validação final depende do receptor físico no Galaxy S10 Plus.",
            style = MaterialTheme.typography.bodySmall
        )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun X11Hero() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("X11", color = Color(0xFFFF263B), fontSize = 52.sp, fontFamily = X11GraffitiFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-4).sp, modifier = Modifier.graphicsLayer { rotationZ = -5f }, style = MaterialTheme.typography.displaySmall.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xFFFF172D), androidx.compose.ui.geometry.Offset(0f, 4f), 18f)))
        Text("ARAÚJO", color = Color(0xFFFFFAFA), fontSize = 34.sp, fontFamily = X11TagFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-1.2).sp, modifier = Modifier.graphicsLayer { rotationZ = -2f }, style = MaterialTheme.typography.headlineMedium.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xFFFF2638), androidx.compose.ui.geometry.Offset(0f, 3f), 12f)))
        Text("CONTROL CENTER", color = Color(0xFFEF454D), fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = 3.5.sp)
        Text("ATTACK SHARK X11", color = Color(0xFF9AA2AE), fontSize = 11.sp, letterSpacing = 1.8.sp)
        Canvas(Modifier.size(width = 154.dp, height = 246.dp)) {
            val w = size.width
            val h = size.height
            val body = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .50f, h * .025f)
                cubicTo(w * .28f, h * .015f, w * .12f, h * .105f, w * .105f, h * .30f)
                cubicTo(w * .075f, h * .55f, w * .10f, h * .79f, w * .22f, h * .925f)
                cubicTo(w * .30f, h * .985f, w * .70f, h * .985f, w * .78f, h * .925f)
                cubicTo(w * .90f, h * .79f, w * .925f, h * .55f, w * .895f, h * .30f)
                cubicTo(w * .88f, h * .105f, w * .72f, h * .015f, w * .50f, h * .025f)
                close()
            }
            drawPath(body, Color(0xFF202329))
            drawPath(body, Color(0xFF69717D), style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
            val split = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .50f, h * .035f)
                cubicTo(w * .49f, h * .13f, w * .49f, h * .245f, w * .50f, h * .36f)
            }
            drawPath(split, Color(0xFF858C96), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
            val leftButton = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .16f, h * .12f)
                cubicTo(w * .25f, h * .065f, w * .39f, h * .065f, w * .47f, h * .105f)
                lineTo(w * .47f, h * .34f)
                cubicTo(w * .34f, h * .32f, w * .23f, h * .34f, w * .14f, h * .39f)
                cubicTo(w * .12f, h * .29f, w * .13f, h * .19f, w * .16f, h * .12f)
                close()
            }
            drawPath(leftButton, Color(0xFF292E36))
            val rightButton = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .53f, h * .105f)
                cubicTo(w * .61f, h * .065f, w * .75f, h * .065f, w * .84f, h * .12f)
                cubicTo(w * .87f, h * .19f, w * .88f, h * .29f, w * .86f, h * .39f)
                cubicTo(w * .77f, h * .34f, w * .66f, h * .32f, w * .53f, h * .34f)
                close()
            }
            drawPath(rightButton, Color(0xFF292E36))
            drawRoundRect(Color(0xFF090A0D), androidx.compose.ui.geometry.Offset(w * .445f, h * .16f), androidx.compose.ui.geometry.Size(w * .11f, h * .145f), androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()))
            drawRoundRect(Color(0xFFB8BEC7), androidx.compose.ui.geometry.Offset(w * .466f, h * .185f), androidx.compose.ui.geometry.Size(w * .068f, h * .055f), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            drawLine(Color(0xFF555D68), androidx.compose.ui.geometry.Offset(w * .13f, h * .405f), androidx.compose.ui.geometry.Offset(w * .87f, h * .405f), 1.dp.toPx())
            drawRoundRect(Color(0xFF111318), androidx.compose.ui.geometry.Offset(w * .13f, h * .48f), androidx.compose.ui.geometry.Size(w * .045f, h * .19f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
            drawRoundRect(Color(0xFF111318), androidx.compose.ui.geometry.Offset(w * .825f, h * .48f), androidx.compose.ui.geometry.Size(w * .045f, h * .19f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
            drawRoundRect(Color(0xFF8B252B).copy(alpha = .55f), androidx.compose.ui.geometry.Offset(w * .39f, h * .91f), androidx.compose.ui.geometry.Size(w * .22f, h * .012f), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        }
    }
}

@androidx.compose.runtime.Composable
private fun X11SplashScreen() {
    val transition = rememberInfiniteTransition(label = "x11-splash")
    val pulse by transition.animateFloat(initialValue = 0.94f, targetValue = 1.04f, animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse), label = "logo-pulse")
    val flicker by transition.animateFloat(initialValue = 0.72f, targetValue = 1f, animationSpec = infiniteRepeatable(keyframes { durationMillis = 900; 1f at 0; 0.76f at 120; 1f at 220; 0.82f at 260; 1f at 380 }), label = "logo-flicker")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF08090C), Color(0xFF191216), Color(0xFF08090C)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("X11", color = Color(0xFFFF263B), fontSize = 100.sp, fontFamily = X11GraffitiFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-7).sp, modifier = Modifier.graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = flicker; rotationZ = -5f }, style = MaterialTheme.typography.displayLarge.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xFFFF172D), androidx.compose.ui.geometry.Offset(0f, 5f), 24f)))
            Text("ARAÚJO", color = Color(0xFFFFFAFA), fontSize = 58.sp, fontFamily = X11TagFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-2).sp, modifier = Modifier.graphicsLayer { alpha = flicker; rotationZ = -2f }, style = MaterialTheme.typography.displayMedium.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xFFFF2638), androidx.compose.ui.geometry.Offset(0f, 4f), 16f)))
            Spacer(Modifier.height(14.dp))
            Text("CONTROL CENTER", color = Color(0xFFB9AEB2), fontSize = 10.sp, letterSpacing = 4.sp)
            Spacer(Modifier.height(22.dp))
            Box(Modifier.width(112.dp).height(2.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFF3347), Color.Transparent))))
        }
    }
}

@androidx.compose.runtime.Composable
private fun BatteryPanel(percent: Int, charging: Boolean, reading: Boolean, onRead: () -> Unit, busy: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF191D24)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(48.dp).height(25.dp).background(Color.Transparent), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRoundRect(Color(0xFF9AA3AF), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                    drawRoundRect(Color(0xFF9AA3AF), topLeft = androidx.compose.ui.geometry.Offset(size.width*.92f,size.height*.3f), size = androidx.compose.ui.geometry.Size(size.width*.08f,size.height*.4f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                    if (percent >= 0) drawRoundRect(if (percent <= 20) Color(0xFFE85B61) else Color(0xFF50C98B), topLeft = androidx.compose.ui.geometry.Offset(3.dp.toPx(),3.dp.toPx()), size = androidx.compose.ui.geometry.Size((size.width*.84f*(percent.coerceIn(0,100)/100f)).coerceAtLeast(0f),(size.height-6.dp.toPx())), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                }
                Text(if (percent >= 0) "$percent" else "—", color = Color.White, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("BATERIA", color = Color.White, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.sp)
                Text(if (percent < 0) "Sem leitura recebida" else when { charging -> "⚡ Carregando · $percent%"; percent >= 100 -> "Carga completa · 100%"; else -> "Descarregando · $percent%" }, color = Color(0xFFADB5C1), style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.TextButton(onClick = onRead, enabled = !reading && !busy) {
                Text(if (reading) "LENDO..." else "ATUALIZAR", color = Color(0xFFFF737A), fontSize = 10.sp)
            }
        }
    }
}

