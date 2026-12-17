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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import android.os.SystemClock
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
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

class MainActivity : ComponentActivity() {
    private val usbManager by lazy { getSystemService(USB_SERVICE) as UsbManager }
    private var status by mutableStateOf("Conecte o receptor 2.4 GHz do X11 usando um adaptador OTG.")
    private var details by mutableStateOf("Aguardando dispositivo.")
    private var busy by mutableStateOf(false)
    private var batteryPercent by mutableIntStateOf(-1)
    private var batteryCharging by mutableStateOf(false)
    private var hzTestActive by mutableStateOf(false)
    private var detectedHz by mutableIntStateOf(0)
    private var hzSamples by mutableIntStateOf(0)
    private val hzTimestamps = java.util.ArrayDeque<Long>()
    private var lastHzUiUpdate = 0L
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

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (hzTestActive && event.action == MotionEvent.ACTION_HOVER_MOVE &&
            (event.source and android.view.InputDevice.SOURCE_MOUSE) == android.view.InputDevice.SOURCE_MOUSE) {
            // Use callback arrival time: MotionEvent does not expose eventTimeNano
            // through the compile SDK used by this project. This estimates Android-delivered
            // mouse motion events, not the USB receiver's raw polling frequency.
            val timestamp = System.nanoTime()
            synchronized(hzTimestamps) {
                hzTimestamps.addLast(timestamp)
                while (hzTimestamps.isNotEmpty() && timestamp - hzTimestamps.peekFirst() > 1_000_000_000L) {
                    hzTimestamps.removeFirst()
                }
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastHzUiUpdate >= 120L) {
                    hzSamples = hzTimestamps.size
                    if (hzTimestamps.size >= 2) {
                        val elapsed = hzTimestamps.peekLast() - hzTimestamps.peekFirst()
                        if (elapsed > 0) detectedHz = (((hzTimestamps.size - 1) * 1_000_000_000L) / elapsed).toInt()
                    } else {
                        detectedHz = 0
                    }
                    lastHzUiUpdate = now
                }
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun resetHzTest(active: Boolean) {
        synchronized(hzTimestamps) {
            hzTimestamps.clear()
            detectedHz = 0
            hzSamples = 0
            lastHzUiUpdate = 0L
        }
        hzTestActive = active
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
            var showSplash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(3000)
                showSplash = false
            }
            MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(primary = Color(0xFFE5484D), secondary = Color(0xFFFF8585), background = Color(0xFF100D10), surface = Color(0xFF1B1518), onSurface = Color(0xFFF7ECEC))) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF100D10)) {
                    if (showSplash) X11Splash() else X11Dashboard(
                        status = status, details = details, busy = busy,
                        batteryPercent = batteryPercent, batteryCharging = batteryCharging,
                        hzTestActive = hzTestActive, detectedHz = detectedHz, hzSamples = hzSamples,
                        onToggleHzTest = { resetHzTest(!hzTestActive) },
                        onScan = ::scanForReceiver, onAdvancedDiagnostic = ::runAdvancedDiagnostic,
                        onApplyPolling = ::applyPolling, onApplyDpi = ::applyDpiStages,
                        onApplyLighting = ::applyLighting, onApplyButtonMapping = ::applyButtonMapping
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
        batteryPercent = -1
        batteryCharging = false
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
                var lastValidEventAt = 0L
                var staleStateCleared = false
                while (!stopBatteryRead && !Thread.currentThread().isInterrupted) {
                    val count = connection.bulkTransfer(endpoint, packet, packet.size, 2500)
                    if (count >= 5) {
                        val event = X11Protocol.parseBatteryEvent(packet.copyOf(count))
                        if (event != null) {
                            lastValidEventAt = android.os.SystemClock.elapsedRealtime()
                            staleStateCleared = false
                            runOnUiThread { batteryPercent = event.first; batteryCharging = event.second }
                        }
                    }
                    // A bateria só permanece visível enquanto houver evento válido recente.
                    // O receptor pode enviar relatórios de bateria de forma esparsa; após 60 s
                    // sem evento, removemos o valor antigo em vez de apresentá-lo como atual.
                    if (!staleStateCleared && lastValidEventAt != 0L &&
                        android.os.SystemClock.elapsedRealtime() - lastValidEventAt > 60_000L) {
                        staleStateCleared = true
                        runOnUiThread { batteryPercent = -1; batteryCharging = false }
                    }
                }
            } finally {
                try { connection.releaseInterface(hid) } catch (_: Exception) {}
                connection.close()
            }
        }.apply { name = "X11-Battery-Monitor"; isDaemon = true; start() }
    }

    override fun onDestroy() {
        stopBatteryMonitor()
        try {
            unregisterReceiver(permissionReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun X11Splash() {
    val transition = rememberInfiniteTransition(label = "splash-logo")
    val pulse = transition.animateFloat(0.985f, 1.015f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "logo-pulse").value
    val glitch = transition.animateFloat(-1.5f, 1.5f, infiniteRepeatable(tween(240, easing = LinearEasing), RepeatMode.Reverse), label = "logo-glitch").value
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF08090B), Color(0xFF171216), Color(0xFF08090B)))), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val gap = 7.dp.toPx()
            var y = 0f
            while (y < size.height) {
                drawLine(Color.White.copy(alpha = 0.025f), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
                y += gap
            }
            drawLine(Color(0xFFB83240).copy(alpha = 0.42f), androidx.compose.ui.geometry.Offset(size.width * 0.14f, size.height * 0.68f), androidx.compose.ui.geometry.Offset(size.width * 0.86f, size.height * 0.32f), 2.dp.toPx())
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy((-7).dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("X11", fontSize = 104.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-8).sp, color = Color(0xFFB83240).copy(alpha = 0.72f), modifier = Modifier.graphicsLayer { translationX = -glitch - 3f; translationY = 4f; rotationZ = -5f; scaleX = pulse; scaleY = pulse })
                Text("X11", fontSize = 104.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = (-8).sp, color = Color(0xFFF4F0F0), style = MaterialTheme.typography.displayLarge.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCCB83240), blurRadius = 24f)), modifier = Modifier.graphicsLayer { translationX = glitch; rotationZ = -5f; scaleX = pulse; scaleY = pulse })
            }
            Text("ARAÚJO", fontSize = 34.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = 2.sp, color = Color(0xFFE6E0E1), style = MaterialTheme.typography.headlineLarge.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCCB83240), blurRadius = 18f)), modifier = Modifier.graphicsLayer { rotationZ = -2f })
            Spacer(Modifier.height(12.dp))
            Text("MOUSE CONTROL", color = Color(0xFFB9AEB0), fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, letterSpacing = 4.sp)
            Spacer(Modifier.height(26.dp))
            Box(Modifier.width(54.dp).height(3.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFB83240), Color.Transparent))))
        }
    }
}

@androidx.compose.runtime.Composable
private fun X11MousePreview(ledColor: Color, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "x11-dpi-led")
        .animateFloat(0.45f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "led-pulse").value
    androidx.compose.foundation.Canvas(modifier) {
        val cx = size.width / 2f
        val mouseW = size.width * 0.70f
        val left = cx - mouseW / 2f
        val right = cx + mouseW / 2f
        val h = size.height
        val shell = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, h * 0.96f)
            cubicTo(left, h * 0.78f, left, h * 0.34f, cx - mouseW * 0.27f, h * 0.12f)
            cubicTo(cx - mouseW * 0.12f, h * 0.01f, cx + mouseW * 0.12f, h * 0.01f, cx + mouseW * 0.27f, h * 0.12f)
            cubicTo(right, h * 0.34f, right, h * 0.78f, cx, h * 0.96f)
            close()
        }
        drawPath(shell, Color(0xFF30343D))
        drawPath(shell, Color(0xFF929AA8), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawLine(Color(0xFF929AA8), androidx.compose.ui.geometry.Offset(cx, h * 0.13f), androidx.compose.ui.geometry.Offset(cx, h * 0.43f), 1.5.dp.toPx())
        drawRoundRect(Color(0xFF11151B), androidx.compose.ui.geometry.Offset(cx - mouseW * 0.075f, h * 0.20f), androidx.compose.ui.geometry.Size(mouseW * 0.15f, h * 0.16f), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
        drawRoundRect(Color(0xFF77808E), androidx.compose.ui.geometry.Offset(cx - mouseW * 0.035f, h * 0.22f), androidx.compose.ui.geometry.Size(mouseW * 0.07f, h * 0.09f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        drawRoundRect(ledColor.copy(alpha = pulse), androidx.compose.ui.geometry.Offset(cx - mouseW * 0.15f, h * 0.405f), androidx.compose.ui.geometry.Size(mouseW * 0.30f, 5.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
        drawCircle(ledColor.copy(alpha = 0.18f * pulse), mouseW * 0.18f, androidx.compose.ui.geometry.Offset(cx, h * 0.43f))
    }
}

@androidx.compose.runtime.Composable
private fun X11Dashboard(
    status: String,
    details: String,
    busy: Boolean,
    batteryPercent: Int,
    batteryCharging: Boolean,
    hzTestActive: Boolean,
    detectedHz: Int,
    hzSamples: Int,
    onToggleHzTest: () -> Unit,
    onScan: () -> Unit,
    onAdvancedDiagnostic: () -> Unit,
    onApplyPolling: (Int) -> Unit,
    onApplyDpi: (List<Int>, Int, Boolean, Boolean) -> Unit,
    onApplyLighting: (Int, List<Int>, Int, Int, Int) -> Unit,
    onApplyButtonMapping: (List<String>) -> Unit
) {
    val glow = rememberInfiniteTransition(label = "x11-glow").animateFloat(0.25f, 0.8f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "glow").value
    val cursorTrail = remember { mutableStateListOf<Pair<Offset, Long>>() }
    var trailFrame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            trailFrame = SystemClock.uptimeMillis()
            cursorTrail.removeAll { trailFrame - it.second > 900L }
            delay(32)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF090D16), Color(0xFF10121B), Color(0xFF090B12))))
            .drawBehind {
                val grid = Color(0xFF26334A).copy(alpha = 0.18f)
                val step = 34.dp.toPx()
                var x = 0f
                while (x < size.width) { drawLine(grid, Offset(x, 0f), Offset(x, size.height), 0.6.dp.toPx()); x += step }
                var y = 0f
                while (y < size.height) { drawLine(grid, Offset(0f, y), Offset(size.width, y), 0.6.dp.toPx()); y += step }
                if (cursorTrail.size > 1) {
                    for (i in 1 until cursorTrail.size) {
                        val a = cursorTrail[i - 1]
                        val b = cursorTrail[i]
                        val age = (trailFrame - b.second).coerceAtLeast(0L)
                        val alpha = (1f - age / 900f).coerceIn(0f, 1f)
                        drawLine(Color(0xFFFF334F).copy(alpha = alpha * 0.18f), a.first, b.first, 10.dp.toPx())
                        drawLine(Color(0xFFFF405B).copy(alpha = alpha * 0.8f), a.first, b.first, 2.dp.toPx())
                        drawCircle(Color(0xFFFF6A7B).copy(alpha = alpha), 2.5.dp.toPx(), b.first)
                    }
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.filter { it.type == PointerType.Mouse }.forEach { change ->
                            cursorTrail.add(change.position to SystemClock.uptimeMillis())
                            if (cursorTrail.size > 32) cursorTrail.removeAt(0)
                        }
                    }
                }
            }
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("ATTACK SHARK", color = Color.White, fontSize = 27.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, letterSpacing = 3.sp)
            Text("X11  /  ARAÚJO CONTROL", color = Color(0xFFFF5963), fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = 3.sp)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1417)),
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(Color(0xFF321A1F), Color(0xFF191316), Color(0xFF241519))))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("ENERGIA DO DISPOSITIVO", color = Color(0xFFFF666B), style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
                        Text("Bateria X11", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    Text(if (batteryPercent >= 0 && batteryCharging) "⚡ CARREGANDO" else if (batteryPercent >= 0) "● ATUALIZADO" else "○ SEM SINAL", color = if (batteryPercent >= 0) Color(0xFFFF666B) else Color(0xFFFFC078), style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
                        androidx.compose.material3.CircularProgressIndicator(
                            progress = { if (batteryPercent >= 0) batteryPercent.coerceIn(0, 100) / 100f else 0f },
                            modifier = Modifier.fillMaxSize(),
                            color = if (batteryPercent in 0..20) Color(0xFFFF5963) else Color(0xFFFF656B),
                            trackColor = Color(0xFF553037),
                            strokeWidth = 9.dp
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (batteryPercent >= 0) "$batteryPercent%" else "--", style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, color = Color.White)
                            Text("CARGA", color = Color(0xFFC2B0B2), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            when {
                                batteryPercent < 0 -> "Aguardando sinal"
                                batteryCharging -> "Carregamento ativo"
                                batteryPercent <= 20 -> "Energia crítica"
                                batteryPercent <= 50 -> "Energia moderada"
                                else -> "Energia estável"
                            },
                            color = if (batteryPercent in 0..20) Color(0xFFFF8B91) else Color(0xFFFF666B),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                        )
                        Text(
                            if (batteryPercent >= 0) "Nível informado diretamente pelo receptor do mouse." else "Conecte o receptor 2.4 GHz e movimente o mouse para receber os dados.",
                            color = Color(0xFFC2B0B2),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF63383E)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("MONITORAMENTO DE ENERGIA", color = Color(0xFFC2B0B2), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                    Text(if (batteryPercent >= 0) "DADO RECENTE" else "SEM DADO RECENTE", color = if (batteryPercent >= 0) Color(0xFFFF666B) else Color(0xFFFFC078), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1417)),
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier.background(Brush.linearGradient(listOf(Color(0xFF321A1F), Color(0xFF191316), Color(0xFF241519)))).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("DESEMPENHO DO SENSOR", color = Color(0xFFFF666B), style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
                        Text("Leitor de polling rate", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    Text(if (hzTestActive) "● AO VIVO" else "○ PAUSADO", color = if (hzTestActive) Color(0xFFFF666B) else Color(0xFFC2B0B2), style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator(
                            progress = { (detectedHz.coerceIn(0, 1000) / 1000f) },
                            modifier = Modifier.fillMaxSize(),
                            color = Color(0xFFFF656B),
                            trackColor = Color(0xFF553037),
                            strokeWidth = 9.dp
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (hzTestActive && detectedHz > 0) "$detectedHz" else "---", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Black)
                            Text("Hz", color = Color(0xFFC2B0B2), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (!hzTestActive) "Teste em espera" else if (detectedHz > 0) "Sinal de movimento detectado" else "Movimente o mouse", color = Color(0xFFFF666B), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Amostras recebidas: $hzSamples", color = Color(0xFFC2B0B2), style = MaterialTheme.typography.bodySmall)
                        Text("Leitura dos eventos de mouse entregues pelo Android.", color = Color(0xFFC2B0B2), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(onClick = onToggleHzTest, modifier = Modifier.fillMaxWidth()) {
                    Text(if (hzTestActive) "Parar teste" else "Iniciar teste de Hz")
                }
                Text("A leitura pode variar conforme o Android, o receptor e o modo DeX; não representa uma medição USB laboratorial.", color = Color(0xFFAA9699), style = MaterialTheme.typography.labelSmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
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

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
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
                Text("Selecione qual estágio ficará ativo no mouse:", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..6).forEach { stage ->
                        FilterChip(
                            selected = activeDpiStage == stage,
                            onClick = {
                                activeDpiStage = stage
                                val parsedStages = dpiValues.map { it.toIntOrNull() }
                                if (parsedStages.all { it != null }) onApplyDpi(parsedStages.filterNotNull(), stage, angleSnap, rippleControl)
                            },
                            enabled = !busy,
                            label = { Text("${stage}") }
                        )
                    }
                }
                val dpiColors = listOf(Color(0xFFFF4545), Color(0xFF45E879), Color(0xFF438BFF), Color(0xFFFFD447), Color(0xFF37DCE8), Color(0xFFFF5FB5))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        dpiValues.forEachIndexed { index, value ->
                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("DPI ${index + 1}", color = dpiColors[index], style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                    Text("${value} DPI", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                                Slider(
                                    value = value.toFloatOrNull()?.coerceIn(50f, 22000f) ?: 800f,
                                    onValueChange = { updated -> dpiValues[index] = (((updated / 50f).toInt() * 50).coerceIn(50, 22000)).toString() },
                                    valueRange = 50f..22000f,
                                    enabled = !busy,
                                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = dpiColors[index], activeTrackColor = dpiColors[index], inactiveTrackColor = Color(0xFF41414A))
                                )
                            }
                        }
                    }
                    Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        X11MousePreview(ledColor = dpiColors[(activeDpiStage - 1).coerceIn(0, 5)], modifier = Modifier.fillMaxWidth().height(170.dp))
                        Text("LED DPI", color = dpiColors[(activeDpiStage - 1).coerceIn(0, 5)], style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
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
                        if (parsed.all { it != null }) onApplyDpi(parsed.filterNotNull(), activeDpiStage, angleSnap, rippleControl)
                    },
                    enabled = !busy && dpiValues.all { value -> value.toIntOrNull()?.let { it in 50..22000 } == true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar DPI e ativar estágio ${activeDpiStage}") }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Mapeamento dos botões", style = MaterialTheme.typography.titleMedium)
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

        Card(modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF1B1518)), shape = RoundedCornerShape(20.dp)) {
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
