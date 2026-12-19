package com.pabllo.x11control

import android.content.Context
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class LicenseReply(val ok: Boolean, val message: String)

internal object X11LicenseClient {
    private const val FUNCTION_URL =
        "https://scmbzcqzivokchntvhyq.supabase.co/functions/v1/x11-license"
    // Publishable key: designed for use in client apps; database access remains protected by RLS.
    private const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_Jykv-JC5Aujkqf_itHFsGA_1wJgEgJb"

    fun hashLicense(raw: String): String? {
        val normalized = raw.trim().uppercase(Locale.ROOT).replace("-", "").replace(" ", "")
        if (normalized.length < 12) return null
        return sha256(normalized)
    }

    private fun deviceHash(context: Context): String {
        val prefs = context.getSharedPreferences("x11_license", Context.MODE_PRIVATE)
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: prefs.getString("installation_id", null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString("installation_id", it).apply() }
        return sha256(context.packageName + ":" + androidId)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun request(context: Context, action: String, keyHash: String): LicenseReply {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(FUNCTION_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $SUPABASE_PUBLISHABLE_KEY")
            }
            val payload = JSONObject().apply {
                put("action", action)
                put("key_hash", keyHash)
                put("device_hash", deviceHash(context))
                put("app_version", "0.2.37-licensed")
            }.toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                return LicenseReply(
                    false,
                    "O servidor de licenças está indisponível no momento. Tente novamente em instantes."
                )
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body.ifBlank { "{}" })
            if (json.optBoolean("ok", false)) {
                LicenseReply(true, "Licença validada com sucesso.")
            } else {
                val reason = json.optString("code", "temporarily_unavailable")
                val message = when (reason) {
                    "invalid_key" -> "Chave inválida. Confira e tente novamente."
                    "already_activated" -> "Esta chave já está vinculada a outro dispositivo."
                    "revoked" -> "Esta licença foi bloqueada. Fale com o suporte."
                    "expired" -> "Esta licença não está mais válida."
                    "temporarily_unavailable", "server_not_configured" ->
                        "Não foi possível validar agora. Confira a internet e tente novamente."
                    else -> "Não foi possível validar a licença. Confira a chave e tente novamente."
                }
                LicenseReply(false, message)
            }
        } catch (_: Exception) {
            LicenseReply(false, "Sem conexão com o servidor. Conecte à internet e toque em OK novamente.")
        } finally {
            connection?.disconnect()
        }
    }
}

@Composable
internal fun LicenseGate(
    checking: Boolean,
    message: String,
    onActivate: (String) -> Unit
) {
    var key by remember { mutableStateOf("") }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF09090D), Color(0xFF171014), Color(0xFF09090D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxWidth < 620.dp
        val logoWidth = if (compact) 58.dp else 104.dp
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 8.dp else 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            X11LicenseLogo(Modifier.width(logoWidth))
            Spacer(Modifier.width(if (compact) 6.dp else 18.dp))
            Surface(
                modifier = Modifier.widthIn(max = 440.dp).weight(1f, fill = false),
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF1D171B),
                tonalElevation = 8.dp,
                shadowElevation = 14.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(if (compact) 18.dp else 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "ATIVAÇÃO DO APLICATIVO",
                        color = Color(0xFFFF777D),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp
                    )
                    Text(
                        "Insira sua licença",
                        color = Color.White,
                        fontSize = if (compact) 20.sp else 23.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !checking,
                        placeholder = { Text("Cole sua chave aqui") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done
                        )
                    )
                    Button(
                        onClick = { onActivate(key) },
                        enabled = !checking && key.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (checking) "AGUARDE..." else "OK", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        message,
                        color = if (message.contains("sucesso", true)) Color(0xFF8FE0A5) else Color(0xFFBFB2B8),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.width(if (compact) 6.dp else 18.dp))
            X11LicenseLogo(Modifier.width(logoWidth))
        }
    }
}

@Composable
private fun X11LicenseLogo(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "X11",
            color = Color(0xFFFF5D65),
            fontSize = 34.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-2).sp
        )
        Text(
            "ARAÚJO",
            color = Color.White,
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp,
            textAlign = TextAlign.Center
        )
    }
}
