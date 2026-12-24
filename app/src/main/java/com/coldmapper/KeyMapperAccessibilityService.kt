package com.coldmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Mapeamento por gestos de acessibilidade.
 * Teclas de movimento mantêm toques simultâneos nas posições configuradas.
 * A câmera por mouse continua dependendo de uma API suportada pelo jogo/sistema.
 */
class KeyMapperAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var activeProfile: GameProfile? = null
    private var currentPackage = ""
    private val heldKeys = linkedSetOf<Int>()
    private var holdGeneration = 0
    private var macroGeneration = 0
    private var macroRunning = false

    private val movementKeys = setOf(
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == currentPackage) return
        currentPackage = pkg
        activeProfile = ProfileStore.all(this).firstOrNull { it.packageName == pkg }
        activeProfile?.let { ProfileStore.setActive(this, it.packageName) }
        releaseAllKeys()
    }

    override fun onInterrupt() {
        releaseAllKeys()
        cancelMacro()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val profile = activeProfile ?: ProfileStore.active(this)
        val requiredModifiers = (!profile.comboCtrl || event.isCtrlPressed) &&
            (!profile.comboAlt || event.isAltPressed) &&
            (!profile.comboShift || event.isShiftPressed)

        if (event.keyCode == profile.macroTrigger && requiredModifiers) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && profile.macroSteps.isNotEmpty()) {
                playMacro(profile.macroSteps)
            }
            return profile.macroSteps.isNotEmpty()
        }

        val mappedControl = profile.hudControls.firstOrNull {
            (event.keyCode != KeyEvent.KEYCODE_UNKNOWN && it.keyCode == event.keyCode) ||
                (event.scanCode != 0 && it.scanCode == event.scanCode)
        }
        val point = profile.keyPoints[event.keyCode]
            ?: mappedControl?.let { it.x to it.y }
            ?: return false

        // Alguns teclados/adaptadores OTG expõem os botões do mouse como KeyEvent.
        // Nesses dispositivos, M1/M2 podem acionar os pontos configurados.
        // Muitos mouses entregam MotionEvent em vez de KeyEvent; esse caso não é
        // interceptável universalmente por AccessibilityService.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_1 ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_2) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                dispatchTap(point.first, point.second)
            }
            return true
        }

        if (event.keyCode in movementKeys) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (!macroRunning && heldKeys.add(event.keyCode)) dispatchHeldKeys(profile)
                }
                KeyEvent.ACTION_UP -> {
                    if (heldKeys.remove(event.keyCode)) dispatchHeldKeys(profile)
                }
            }
            return true
        }

        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        dispatchTap(point.first, point.second)
        return true
    }

    /**
     * Acessibilidade não oferece joystick analógico universal. Este modo mantém
     * pressionadas as posições configuradas, inclusive combinações de teclas.
     * O gesto é renovado antes de expirar enquanto as teclas continuarem pressionadas.
     */
    private fun dispatchHeldKeys(profile: GameProfile) {
        val generation = ++holdGeneration
        if (heldKeys.isEmpty() || macroRunning) return

        val dm = resources.displayMetrics
        val builder = GestureDescription.Builder()
        heldKeys.forEach { key ->
            val point = profile.keyPoints[key]
                ?: profile.hudControls.firstOrNull { it.keyCode == key }?.let { it.x to it.y }
                ?: return@forEach
            val path = Path().apply {
                moveTo(
                    dm.widthPixels * point.first.coerceIn(0f, 1f),
                    dm.heightPixels * point.second.coerceIn(0f, 1f)
                )
            }
            builder.addStroke(GestureDescription.StrokeDescription(path, 0, 9_000L))
        }
        runCatching {
            dispatchGesture(builder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (generation == holdGeneration && heldKeys.isNotEmpty() && !macroRunning) {
                        dispatchHeldKeys(profile)
                    }
                }
            }, handler)
        }
    }

    private fun releaseAllKeys() {
        heldKeys.clear()
        holdGeneration++
    }

    private fun dispatchTap(x: Float, y: Float, onDone: (() -> Unit)? = null) {
        val dm = resources.displayMetrics
        val path = Path().apply {
            moveTo(dm.widthPixels * x.coerceIn(0f, 1f), dm.heightPixels * y.coerceIn(0f, 1f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70L))
            .build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { onDone?.invoke() }
            override fun onCancelled(gestureDescription: GestureDescription?) { onDone?.invoke() }
        }, handler)
    }

    private fun cancelMacro() {
        macroGeneration++
        macroRunning = false
        handler.removeCallbacksAndMessages(null)
    }

    private fun playMacro(steps: List<MacroStep>) {
        if (steps.isEmpty()) return
        releaseAllKeys()
        cancelMacro()
        macroRunning = true
        val generation = macroGeneration
        playMacroStep(steps, 0, generation)
    }

    private fun playMacroStep(steps: List<MacroStep>, index: Int, generation: Int) {
        if (generation != macroGeneration || index >= steps.size) {
            if (generation == macroGeneration) macroRunning = false
            return
        }
        val step = steps[index]
        handler.postDelayed({
            if (generation != macroGeneration) return@postDelayed
            dispatchTap(step.x, step.y) {
                val pause = step.delayMs.coerceIn(40L, 2_000L)
                handler.postDelayed({ playMacroStep(steps, index + 1, generation) }, pause)
            }
        }, 0L)
    }
}
