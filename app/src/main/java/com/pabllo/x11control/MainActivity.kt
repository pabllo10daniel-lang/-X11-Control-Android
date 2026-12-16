package com.pabllo.x11control

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val usbManager by lazy { getSystemService(USB_SERVICE) as UsbManager }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    X11Dashboard(
                        devices = usbManager.deviceList.values.toList(),
                        onRefresh = { recreate() }
                    )
                }
            }
        }
    }
}

@Composable
private fun X11Dashboard(
    devices: List<UsbDevice>,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("X11 Control", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Configurador Android para o Attack Shark X11",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Conexão USB", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    if (devices.isEmpty()) {
                        "Nenhum dispositivo USB detectado. Conecte o receptor 2.4 GHz usando um adaptador OTG."
                    } else {
                        "${devices.size} dispositivo(s) USB detectado(s)."
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onRefresh) {
                    Text("Verificar novamente")
                }
            }
        }

        Text("Dispositivos encontrados", style = MaterialTheme.typography.titleMedium)
        if (devices.isEmpty()) {
            Text("A lista aparecerá aqui quando o receptor estiver conectado.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devices) { device ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(device.productName ?: device.deviceName)
                            Text("Fabricante: ${device.manufacturerName ?: "Desconhecido"}")
                            Text("VID: %04X  •  PID: %04X".format(device.vendorId, device.productId))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))
        Text(
            "Versão inicial: detecção USB. Os controles de DPI e polling serão habilitados após validar o protocolo do receptor.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
