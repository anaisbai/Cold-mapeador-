package com.coldmapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MacroStep(val x: Float, val y: Float, val delayMs: Long = 120L)
data class GameProfile(
    val name: String,
    val packageName: String,
    val sensitivity: Int = 50,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val curve: String = "Suave",
    val keyPoints: Map<Int, Pair<Float, Float>> = defaultKeys(),
    val macroTrigger: Int = 0,
    val macroSteps: List<MacroStep> = emptyList()
) {
    companion object {
        fun defaultKeys() = mapOf(
            android.view.KeyEvent.KEYCODE_W to (0.50f to 0.78f),
            android.view.KeyEvent.KEYCODE_A to (0.42f to 0.84f),
            android.view.KeyEvent.KEYCODE_S to (0.50f to 0.90f),
            android.view.KeyEvent.KEYCODE_D to (0.58f to 0.84f),
            android.view.KeyEvent.KEYCODE_SPACE to (0.88f to 0.82f),
            android.view.KeyEvent.KEYCODE_BUTTON_PRIMARY to (0.90f to 0.90f),
            android.view.KeyEvent.KEYCODE_BUTTON_SECONDARY to (0.82f to 0.90f)
        )
    }
}

object ProfileStore {
    private const val PREFS = "cold_mapper_profiles"
    private const val KEY = "profiles"
    private const val ACTIVE = "active_package"

    fun all(context: Context): List<GameProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return listOf(GameProfile("Padrão", ""))
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i -> decode(array.getJSONObject(i)) }
        }.getOrDefault(listOf(GameProfile("Padrão", "")))
    }

    fun active(context: Context): GameProfile {
        val pkg = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, "") ?: ""
        return all(context).firstOrNull { it.packageName == pkg } ?: all(context).first()
    }

    fun setActive(context: Context, packageName: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ACTIVE, packageName).apply()
    }

    fun save(context: Context, profile: GameProfile) {
        val list = all(context).filterNot { it.packageName == profile.packageName } + profile
        val array = JSONArray()
        list.forEach { array.put(encode(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        setActive(context, profile.packageName)
    }

    private fun encode(p: GameProfile) = JSONObject().apply {
        put("name", p.name); put("package", p.packageName); put("sensitivity", p.sensitivity)
        put("invertX", p.invertX); put("invertY", p.invertY); put("curve", p.curve)
        put("macroTrigger", p.macroTrigger)
        val keys = JSONObject()
        p.keyPoints.forEach { (code, point) -> keys.put(code.toString(), JSONArray().put(point.first).put(point.second)) }
        put("keys", keys)
        val steps = JSONArray()
        p.macroSteps.forEach { steps.put(JSONObject().put("x", it.x).put("y", it.y).put("delay", it.delayMs)) }
        put("steps", steps)
    }

    private fun decode(o: JSONObject): GameProfile {
        val keysObj = o.optJSONObject("keys") ?: JSONObject()
        val keys = mutableMapOf<Int, Pair<Float, Float>>()
        keysObj.keys().forEach { k ->
            val a = keysObj.optJSONArray(k) ?: return@forEach
            if (a.length() >= 2) keys[k.toIntOrNull() ?: return@forEach] = a.getDouble(0).toFloat() to a.getDouble(1).toFloat()
        }
        val stepsArray = o.optJSONArray("steps") ?: JSONArray()
        val steps = (0 until stepsArray.length()).mapNotNull { i ->
            val s = stepsArray.optJSONObject(i) ?: return@mapNotNull null
            MacroStep(s.optDouble("x", .5).toFloat(), s.optDouble("y", .5).toFloat(), s.optLong("delay", 120L))
        }
        return GameProfile(
            o.optString("name", "Jogo"), o.optString("package", ""),
            o.optInt("sensitivity", 50), o.optBoolean("invertX"), o.optBoolean("invertY"),
            o.optString("curve", "Suave"), if (keys.isEmpty()) GameProfile.defaultKeys() else keys,
            o.optInt("macroTrigger"), steps
        )
    }
}
