package com.pabllo.x11control

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbConstants
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Slider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.*
import androidx.compose.ui.Alignment

class MainActivity : ComponentActivity() {
    private val usbManager by lazy { getSystemService(USB_SERVICE) as UsbManager }
    private var status by mutableStateOf("Conecte o receptor 2.4 GHz do X11 usando um adaptador OTG.")
    private var details by mutableStateOf("Aguardando dispositivo.")
    private var busy by mutableStateOf(false)
    private var batteryPercent by mutableIntStateOf(-1)
    private var batteryCharging by mutableStateOf(false)
    @Volatile private var stopBatteryRead = false
    private var batteryThread: Thread? = null

    private val permissionAction by lazy { "$packageName.USB_PERMISSION" }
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
                inspectDevice(device)
            } else {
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

        setContent {
            MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(primary = Color(0xFF55E6B5), secondary = Color(0xFF8B7CFF), background = Color(0xFF080B12), surface = Color(0xFF121927), onSurface = Color(0xFFEAF0FA))) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF080B12)) {
                    X11Dashboard(
                        status = status,
                        details = details,
                        busy = busy,
                        batteryPercent = batteryPercent,
                        batteryCharging = batteryCharging,
                        onScan = ::scanForReceiver,
                        onAdvancedDiagnostic = ::runAdvancedDiagnostic,
                        onApplyPolling = ::applyPolling,
                        onApplyDpi = ::applyDpiStages,
                        onApplyLighting = ::applyLighting
                    )
                }
            }
        }
        scanForReceiver()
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
        busy = true
        status = "Enviando configuração e verificando a resposta do mouse..."
        stopBatteryMonitor()
        Thread {
            val result = action(device)
            runOnUiThread {
                status = result.status
                details = result.details
                busy = false
                startBatteryMonitor(device)
            }
        }.start()
    }

    private fun runAdvancedDiagnostic() {
        withAuthorizedX11 { device -> X11UsbController.advancedInterface2Diagnostic(usbManager, device) }
    }

    private fun applyPolling(hz: Int) {
        withAuthorizedX11 { device -> X11UsbController.setPollingRate(usbManager, device, hz) }
    }

    private fun applyDpiStages(stages: List<Int>, angleSnap: Boolean, rippleControl: Boolean) {
        withAuthorizedX11 { device ->
            X11UsbController.setDpiStages(
                usbManager, device,
                stages = stages,
                activeStage = 2,
                angleSnap = angleSnap,
                rippleControl = rippleControl
            )
        }
    }

    private fun applyLighting(mode: Int, rgb: List<Int>, speed: Int, brightness: Int, debounce: Int) {
        withAuthorizedX11 { device ->
            X11UsbController.setLighting(usbManager, device, mode, rgb[0], rgb[1], rgb[2], debounce, speed, brightness)
        }
    }

    private fun inspectDevice(device: UsbDevice) {
        stopBatteryMonitor()
        busy = true
        status = "Receptor reconhecido. Lendo identificação e configurações..."
        Thread {
            val result = X11UsbController.inspect(usbManager, device)
            runOnUiThread {
                status = result.status
                details = result.details
                busy = false
                startBatteryMonitor(device)
            }
        }.start()
    }

    private fun stopBatteryMonitor() {
        stopBatteryRead = true
        batteryThread?.interrupt()
        try { batteryThread?.join(2800) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        batteryThread = null
    }

    private fun startBatteryMonitor(device: UsbDevice) {
        if (device.productId != X11UsbController.PID_RECEIVER) return
        stopBatteryRead = false
        batteryThread = Thread {
            val connection = usbManager.openDevice(device) ?: return@Thread
            val hid = (0 until device.interfaceCount).map { device.getInterface(it) }
                .firstOrNull { it.id == 2 && it.interfaceClass == UsbConstants.USB_CLASS_HID }
            if (hid == null || !connection.claimInterface(hid, true)) { connection.close(); return@Thread }
            try {
                val endpoint = (0 until hid.endpointCount).map { hid.getEndpoint(it) }
                    .firstOrNull { it.direction == UsbConstants.USB_DIR_IN && it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
                    ?: return@Thread
                val packet = ByteArray(endpoint.maxPacketSize)
                while (!stopBatteryRead && !Thread.currentThread().isInterrupted) {
                    val count = connection.bulkTransfer(endpoint, packet, packet.size, 2500)
                    if (count >= 5) {
                        val event = X11Protocol.parseBatteryEvent(packet.copyOf(count))
                        if (event != null) runOnUiThread { batteryPercent = event.first; batteryCharging = event.second }
                    }
                }
            } finally {
                try { connection.releaseInterface(hid) } catch (_: Exception) {}
                connection.close()
            }
        }.apply { name = "X11-Battery-Monitor"; isDaemon = true; start() }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(permissionReceiver)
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
    onScan: () -> Unit,
    onAdvancedDiagnostic: () -> Unit,
    onApplyPolling: (Int) -> Unit,
    onApplyDpi: (List<Int>, Boolean, Boolean) -> Unit,
    onApplyLighting: (Int, List<Int>, Int, Int, Int) -> Unit
) {
    val glow = rememberInfiniteTransition(label = "x11-glow").animateFloat(0.25f, 0.8f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "glow").value
    var red by remember { mutableFloatStateOf(0f) }
    var green by remember { mutableFloatStateOf(1f) }
    var blue by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(6f) }
    var brightness by remember { mutableFloatStateOf(8f) }
    var debounce by remember { mutableFloatStateOf(4f) }
    Column(
        modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF15263D), Color(0xFF080B12), Color(0xFF080B12)))).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("X11", color = Color(0xFF55E6B5), style = MaterialTheme.typography.labelLarge, letterSpacing = 4.sp)
                Text("ARAÚJO", style = MaterialTheme.typography.headlineLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Black)
                Text("MOUSE CONTROL CENTER", color = Color(0xFF91A0B8), style = MaterialTheme.typography.labelSmall)
            }
            Box(Modifier.size(62.dp).background(Brush.radialGradient(listOf(Color(0xFF55E6B5).copy(alpha = glow), Color(0xFF20334A))), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) { Text("X11", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
        }

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF121927)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Bateria do mouse", style = MaterialTheme.typography.titleMedium)
                if (batteryPercent >= 0) {
                    Text("$batteryPercent%", style = MaterialTheme.typography.headlineLarge, color = if (batteryPercent <= 20) Color(0xFFFF6B6B) else Color(0xFF55E6B5), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Text(if (batteryCharging) "Carregando" else if (batteryPercent <= 20) "Bateria baixa — conecte para carregar" else "Nível de carga recebido do mouse", color = Color(0xFF91A0B8))
                    androidx.compose.material3.LinearProgressIndicator(progress = { batteryPercent / 100f }, modifier = Modifier.fillMaxWidth(), color = if (batteryPercent <= 20) Color(0xFFFF6B6B) else Color(0xFF55E6B5))
                } else {
                    Text("Aguardando informação de bateria do mouse...", color = Color(0xFF91A0B8))
                    Text("O X11 envia o nível de carga por eventos do receptor enquanto está acordado.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF91A0B8))
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF121927)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Conexão 2.4 GHz / USB", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(status)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onScan, enabled = !busy) {
                    Text(if (busy) "Verificando..." else "Conectar / verificar novamente")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF121927)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Diagnóstico", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(details, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Text("Teste avançado: desconecta por instantes somente a interface HID genérica 2 para tentar acessar o protocolo. O cursor pode pausar brevemente; o Android recebe a solicitação para reconectar o driver ao terminar.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onAdvancedDiagnostic, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Executar diagnóstico avançado da interface 2")
                }
            }
        }

        val dpiValues = remember { mutableStateListOf("800", "1600", "2400", "3200", "5000", "22000") }
        var angleSnap by remember { mutableStateOf(false) }
        var rippleControl by remember { mutableStateOf(false) }
        var lightingMode by remember { mutableIntStateOf(1) }
        var red by remember { mutableFloatStateOf(0f) }
        var green by remember { mutableFloatStateOf(1f) }
        var blue by remember { mutableFloatStateOf(0f) }
        var speed by remember { mutableFloatStateOf(6f) }
        var brightness by remember { mutableFloatStateOf(8f) }
        var debounce by remember { mutableFloatStateOf(4f) }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Desempenho", style = MaterialTheme.typography.titleMedium)
                Text("Polling rate")
                Button(onClick = { onApplyPolling(125) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 125 Hz") }
                Button(onClick = { onApplyPolling(250) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 250 Hz") }
                Button(onClick = { onApplyPolling(500) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 500 Hz") }
                Button(onClick = { onApplyPolling(1000) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar 1000 Hz") }
                Spacer(Modifier.height(8.dp))
                Text("Seis estágios de DPI", style = MaterialTheme.typography.titleSmall)
                dpiValues.forEachIndexed { index, value ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { updated -> dpiValues[index] = updated.filter(Char::isDigit).take(5) },
                        label = { Text("Estágio ${index + 1} (50–22000)") },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                        if (parsed.all { it != null }) onApplyDpi(parsed.filterNotNull(), angleSnap, rippleControl)
                    },
                    enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar DPI e ajustes") }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF121927)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Iluminação RGB", style = MaterialTheme.typography.titleMedium)
                Box(Modifier.fillMaxWidth().height(64.dp).background(Brush.linearGradient(listOf(Color(red, green, blue).copy(alpha = 0.3f), Color(0xFF202A45))), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Text("X11 RGB", color = Color(red, green, blue), style = MaterialTheme.typography.titleLarge)
                }
                val modes = listOf("Desligada", "Fixa", "Respiração", "Neon", "Ciclo de cores", "DPI fixo", "DPI respirando")
                modes.forEachIndexed { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = lightingMode == index, onClick = { lightingMode = index }, enabled = !busy)
                        Text(name)
                    }
                }
                Text("Paleta rápida")
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    listOf(Color(0xFF39E58C), Color(0xFF398BFF), Color(0xFFAA65FF), Color(0xFFFF5FA2), Color(0xFFFF4545), Color(0xFF36E4E8), Color(0xFFFFD34D), Color.White).forEach { color ->
                        androidx.compose.material3.Surface(onClick = { red = color.red; green = color.green; blue = color.blue }, color = color, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(27.dp)) {}
                    }
                }
                Text("Vermelho: \${(red * 255).toInt()}"); Slider(red, { red = it }, valueRange = 0f..1f)
                Text("Verde: \${(green * 255).toInt()}"); Slider(green, { green = it }, valueRange = 0f..1f)
                Text("Azul: \${(blue * 255).toInt()}"); Slider(blue, { blue = it }, valueRange = 0f..1f)
                Text("Velocidade: \${speed.toInt()}"); Slider(speed, { speed = it }, valueRange = 4f..8f, steps = 3)
                Text("Brilho: \${(brightness / 8f * 100).toInt()}%"); Slider(brightness, { brightness = it }, valueRange = 1f..8f, steps = 6)
                Text("Debounce: \${debounce.toInt()} ms"); Slider(debounce, { debounce = it }, valueRange = 2f..25f, steps = 22)
                Button(onClick = { onApplyLighting(lightingMode, listOf((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()), speed.toInt(), brightness.toInt(), debounce.toInt()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Aplicar RGB e debounce") }
            }
        }
        Text(
            "As alterações de DPI, polling e iluminação são verificadas por leitura. A validação final depende do receptor físico no Galaxy S10 Plus.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
