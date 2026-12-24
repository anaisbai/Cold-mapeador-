package com.coldmapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MacroStep(val x: Float, val y: Float, val delayMs: Long = 120L)
data class HudControl(val id: String, val label: String, val x: Float, val y: Float, val keyCode: Int = 0, val sensitivityX: Int = 50, val sensitivityY: Int = 50, val scanCode: Int = 0)
data class GameProfile(
    val name: String,
    val packageName: String,
    val sensitivity: Int = 50,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val curve: String = "Suave",
    val keyPoints: Map<Int, Pair<Float, Float>> = defaultKeys(),
    val macroTrigger: Int = android.view.KeyEvent.KEYCODE_F8,
    val macroSteps: List<MacroStep> = emptyList(),
    val comboCtrl: Boolean = false,
    val comboAlt: Boolean = false,
    val comboShift: Boolean = false,
    val mouseGain: Int = 100,
    val hudControls: List<HudControl> = defaultHud(),
    val movementMode: String = "WASD"
) {
    companion object {
        fun defaultHud(): List<HudControl> = listOf(HudControl("fire", "TIRO", .88f, .78f), HudControl("jump", "PULO", .78f, .88f), HudControl("scope", "MIRA", .90f, .58f))
        fun defaultKeys(): Map<Int, Pair<Float, Float>> = mapOf<Int, Pair<Float, Float>>(
            android.view.KeyEvent.KEYCODE_W to (.50f to .78f),
            android.view.KeyEvent.KEYCODE_A to (.42f to .84f),
            android.view.KeyEvent.KEYCODE_S to (.50f to .90f),
            android.view.KeyEvent.KEYCODE_D to (.58f to .84f),
            android.view.KeyEvent.KEYCODE_SPACE to (.88f to .82f),
            android.view.KeyEvent.KEYCODE_BUTTON_1 to (.90f to .90f),
            android.view.KeyEvent.KEYCODE_BUTTON_2 to (.82f to .90f)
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
            val a = JSONArray(raw)
            (0 until a.length()).map { decode(a.getJSONObject(it)) }
        }.getOrDefault(listOf(GameProfile("Padrão", "")))
    }

    fun active(context: Context): GameProfile {
        val list = all(context)
        val pkg = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, "") ?: ""
        return list.firstOrNull { it.packageName == pkg } ?: list.first()
    }

    fun remove(context: Context, packageName: String) {
        val remaining = all(context).filterNot { it.packageName == packageName }
        val a = JSONArray()
        remaining.forEach { a.put(encode(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString())
            .putString(ACTIVE, remaining.firstOrNull()?.packageName ?: "").apply()
    }

    fun setActive(context: Context, packageName: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ACTIVE, packageName).apply()
    }

    fun save(context: Context, profile: GameProfile) {
        val list = all(context).filterNot { it.packageName == profile.packageName } + profile
        val a = JSONArray()
        list.forEach { a.put(encode(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
        setActive(context, profile.packageName)
    }

    private fun encode(p: GameProfile) = JSONObject().apply {
        put("name", p.name); put("package", p.packageName); put("sensitivity", p.sensitivity)
        put("mouseGain", p.mouseGain); put("invertX", p.invertX); put("invertY", p.invertY); put("curve", p.curve)
        put("macroTrigger", p.macroTrigger); put("comboCtrl", p.comboCtrl)
        put("comboAlt", p.comboAlt); put("comboShift", p.comboShift)
        val keys = JSONObject()
        p.keyPoints.forEach { (code, xy) -> keys.put(code.toString(), JSONArray().put(xy.first).put(xy.second)) }
        put("keys", keys)
        val steps = JSONArray()
        p.macroSteps.forEach { steps.put(JSONObject().put("x", it.x).put("y", it.y).put("delay", it.delayMs)) }
        put("steps", steps)
        val hud = JSONArray()
        p.hudControls.forEach { hud.put(JSONObject().put("id", it.id).put("label", it.label).put("x", it.x).put("y", it.y).put("keyCode", it.keyCode).put("sensitivityX", it.sensitivityX).put("sensitivityY", it.sensitivityY).put("scanCode", it.scanCode)) }
        put("hudControls", hud)
        put("movementMode", p.movementMode)
    }

    private fun decode(o: JSONObject): GameProfile {
        val k = mutableMapOf<Int, Pair<Float, Float>>()
        val ko = o.optJSONObject("keys") ?: JSONObject()
        ko.keys().forEach { key ->
            val a = ko.optJSONArray(key) ?: return@forEach
            val code = key.toIntOrNull() ?: return@forEach
            if (a.length() >= 2) k[code] = a.getDouble(0).toFloat() to a.getDouble(1).toFloat()
        }
        val a = o.optJSONArray("steps") ?: JSONArray()
        val steps = (0 until a.length()).mapNotNull { i ->
            val s = a.optJSONObject(i) ?: return@mapNotNull null
            MacroStep(s.optDouble("x", .5).toFloat(), s.optDouble("y", .5).toFloat(), s.optLong("delay", 120L))
        }
        val hudArray = o.optJSONArray("hudControls") ?: JSONArray()
        val hud = (0 until hudArray.length()).mapNotNull { i ->
            val h = hudArray.optJSONObject(i) ?: return@mapNotNull null
            HudControl(h.optString("id", "control$i"), h.optString("label", "BOTÃO"), h.optDouble("x", .5).toFloat().coerceIn(0f, 1f), h.optDouble("y", .5).toFloat().coerceIn(0f, 1f), h.optInt("keyCode", 0), h.optInt("sensitivityX", 50).coerceIn(0, 200), h.optInt("sensitivityY", 50).coerceIn(0, 200), h.optInt("scanCode", 0))
        }
        return GameProfile(
            name = o.optString("name", "Jogo"), packageName = o.optString("package", ""),
            sensitivity = o.optInt("sensitivity", 50), mouseGain = o.optInt("mouseGain", 100), invertX = o.optBoolean("invertX"),
            invertY = o.optBoolean("invertY"), curve = o.optString("curve", "Suave"),
            keyPoints = if (k.isEmpty()) GameProfile.defaultKeys() else k,
            macroTrigger = o.optInt("macroTrigger", android.view.KeyEvent.KEYCODE_F8),
            macroSteps = steps, comboCtrl = o.optBoolean("comboCtrl"),
            comboAlt = o.optBoolean("comboAlt"), comboShift = o.optBoolean("comboShift"),
            hudControls = if (hud.isEmpty()) GameProfile.defaultHud() else hud,
            movementMode = o.optString("movementMode", "WASD")
        )
    }
}
