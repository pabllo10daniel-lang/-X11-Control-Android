package com.pabllo.x11control

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Perfis locais salvos pelo usuário; não representam leitura automática do mouse. */
data class X11Profile(
    val name: String, val dpiStages: List<Int>, val activeDpiStage: Int,
    val angleSnap: Boolean, val rippleControl: Boolean, val pollingRateHz: Int,
    val lightingMode: Int, val red: Int, val green: Int, val blue: Int,
    val speed: Int, val brightness: Int, val debounce: Int, val buttonActions: List<String>
) {
    fun validate(): Boolean = name.isNotBlank() && dpiStages.size == 6 &&
        dpiStages.all { it in 50..22000 && it % 50 == 0 } &&
        activeDpiStage in 0..5 && pollingRateHz in setOf(125, 250, 500, 1000) &&
        lightingMode in 0..6 && red in 0..255 && green in 0..255 && blue in 0..255 &&
        speed in 0..10 && brightness in 0..10 && debounce in 0..20 && buttonActions.size == 5
}

class X11ProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("x11_local_profiles", Context.MODE_PRIVATE)
    fun names(): List<String> = preferences.all.keys.filter { it.startsWith(PREFIX) }.map { it.removePrefix(PREFIX) }.sorted()
    fun save(profile: X11Profile): Boolean {
        if (!profile.validate()) return false
        return preferences.edit().putString(PREFIX + profile.name.trim(), encode(profile).toString()).commit()
    }
    fun load(name: String): X11Profile? {
        val raw = preferences.getString(PREFIX + name, null) ?: return null
        return try { decode(JSONObject(raw)).takeIf { it.validate() } } catch (_: Exception) { null }
    }
    fun delete(name: String): Boolean = preferences.edit().remove(PREFIX + name).commit()
    private fun encode(p: X11Profile) = JSONObject().apply {
        put("name", p.name.trim()); put("dpiStages", JSONArray(p.dpiStages)); put("activeDpiStage", p.activeDpiStage)
        put("angleSnap", p.angleSnap); put("rippleControl", p.rippleControl); put("pollingRateHz", p.pollingRateHz)
        put("lightingMode", p.lightingMode); put("red", p.red); put("green", p.green); put("blue", p.blue)
        put("speed", p.speed); put("brightness", p.brightness); put("debounce", p.debounce)
        put("buttonActions", JSONArray(p.buttonActions))
    }
    private fun decode(j: JSONObject): X11Profile {
        val dpi = j.getJSONArray("dpiStages"); val buttons = j.getJSONArray("buttonActions")
        return X11Profile(j.getString("name"), List(dpi.length()) { dpi.getInt(it) }, j.getInt("activeDpiStage"),
            j.getBoolean("angleSnap"), j.getBoolean("rippleControl"), j.getInt("pollingRateHz"), j.getInt("lightingMode"),
            j.getInt("red"), j.getInt("green"), j.getInt("blue"), j.getInt("speed"), j.getInt("brightness"),
            j.getInt("debounce"), List(buttons.length()) { buttons.getString(it) })
    }
    private companion object { const val PREFIX = "profile." }
}
