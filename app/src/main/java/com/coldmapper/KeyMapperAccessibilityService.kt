package com.coldmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Envia gestos de toque à tela usando a API oficial de Acessibilidade.
 * O Android pode cancelar gestos simultâneos e alguns jogos podem bloquear
 * ou não aceitar gestos sintéticos. Não existe injeção universal de mouse/câmera.
 */
class KeyMapperAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var activeProfile: GameProfile? = null
    private var currentPackage = ""
    private data class HeldTouch(
        val keyCode: Int,
        val x: Float,
        val y: Float,
        var stroke: GestureDescription.StrokeDescription? = null,
        var down: Boolean = true
    )
    private val heldTouches = linkedMapOf<Int, HeldTouch>()
    private var holdFrameInFlight = false
    private var macroGeneration = 0
    private var macroRunning = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == currentPackage) return
        currentPackage = pkg
        activeProfile = ProfileStore.all(this).firstOrNull { it.packageName == pkg }
        activeProfile?.let { ProfileStore.setActive(this, it.packageName) }
        releaseHeldTouches()
    }

    override fun onInterrupt() {
        heldTouches.clear()
        holdFrameInFlight = false
        cancelMacro()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val profile = activeProfile ?: ProfileStore.active(this)
        if (profile.packageName.isBlank()) return false

        val key = event.keyCode
        val cursorToggle = profile.hudControls.firstOrNull {
            it.label == "SUSPENDER" && ((key != KeyEvent.KEYCODE_UNKNOWN && it.keyCode == key) ||
                (event.scanCode != 0 && it.scanCode == event.scanCode))
        }
        if (cursorToggle != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val prefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
                val captured = !prefs.getBoolean("cursor_captured", false)
                prefs.edit().putBoolean("cursor_captured", captured).apply()
                android.widget.Toast.makeText(this, if (captured) "Modo de jogo ativado." else "Cursor liberado.", android.widget.Toast.LENGTH_SHORT).show()
            }
            return true
        }
        if (getSharedPreferences("cold_mapper_ui", MODE_PRIVATE).getBoolean("mapping_suspended", false)) {
            return false
        }

        val control = profile.hudControls.firstOrNull {
            (key != KeyEvent.KEYCODE_UNKNOWN && it.keyCode == key) ||
                (event.scanCode != 0 && it.scanCode == event.scanCode)
        }
        // Converter a posição relativa ao editor para a tela inteira.
        val point = control?.let {
            val screenHeight = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
            val yOnScreen = 58f + it.y.coerceIn(0f, 1f) * (screenHeight - 58f).coerceAtLeast(1f)
            it.x to (yOnScreen / screenHeight)
        } ?: profile.keyPoints[key] ?: return false

        val modifiersOk = (!profile.comboCtrl || event.isCtrlPressed) &&
            (!profile.comboAlt || event.isAltPressed) &&
            (!profile.comboShift || event.isShiftPressed)

        if (key == profile.macroTrigger && modifiersOk) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && profile.macroSteps.isNotEmpty()) {
                playMacro(profile.macroSteps)
            }
            return profile.macroSteps.isNotEmpty()
        }

        // Qualquer tecla mapeada vira um dedo pressionado. ACTION_UP encerra
        // o traço; o serviço continua o gesto em segmentos curtos de 250 ms.
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0 && !macroRunning && !heldTouches.containsKey(key)) {
                    heldTouches[key] = HeldTouch(key, point.first, point.second)
                    dispatchHeldTouches()
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                heldTouches[key]?.down = false
                dispatchHeldTouches()
                return true
            }
        }
        return true
    }

    private fun dispatchHeldTouches() {
        if (holdFrameInFlight || heldTouches.isEmpty() || macroRunning) return
        val frame = heldTouches.values.toList()
        val builder = GestureDescription.Builder()
        val nextStrokes = mutableListOf<Triple<HeldTouch, GestureDescription.StrokeDescription, Boolean>>()
        frame.forEach { touch ->
            val px = resources.displayMetrics.widthPixels * touch.x.coerceIn(0f, 1f)
            val py = resources.displayMetrics.heightPixels * touch.y.coerceIn(0f, 1f)
            val path = Path().apply { moveTo(px, py) }
            val duration = if (touch.down) 250L else 1L
            val next = touch.stroke?.continueStroke(path, 0L, duration, touch.down)
                ?: GestureDescription.StrokeDescription(path, 0L, duration, touch.down)
            builder.addStroke(next)
            nextStrokes += Triple(touch, next, touch.down)
        }
        holdFrameInFlight = true
        runCatching {
            val accepted = dispatchGesture(builder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    nextStrokes.forEach { (touch, stroke, willContinue) ->
                        touch.stroke = stroke
                        if (!willContinue) heldTouches.remove(touch.keyCode)
                    }
                    holdFrameInFlight = false
                    if (heldTouches.isNotEmpty()) dispatchHeldTouches()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    holdFrameInFlight = false
                    heldTouches.values.forEach { it.stroke = null }
                    heldTouches.entries.removeAll { !it.value.down }
                    if (heldTouches.isNotEmpty()) dispatchHeldTouches()
                }
            }, handler)
            if (!accepted) {
                holdFrameInFlight = false
                heldTouches.values.forEach { it.stroke = null }
            }
        }.onFailure {
            holdFrameInFlight = false
            heldTouches.values.forEach { touch -> touch.stroke = null }
        }
    }

    private fun releaseHeldTouches() {
        heldTouches.values.forEach { it.down = false }
        dispatchHeldTouches()
    }

    private fun dispatchTap(x: Float, y: Float, onDone: (() -> Unit)? = null) {
        val dm = resources.displayMetrics
        val px = dm.widthPixels * x.coerceIn(0f, 1f)
        val py = dm.heightPixels * y.coerceIn(0f, 1f)
        val path = Path().apply { moveTo(px, py) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 65L))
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
        heldTouches.clear()
        holdFrameInFlight = false
        cancelMacro()
        macroRunning = true
        playMacroStep(steps, 0, macroGeneration)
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
                handler.postDelayed({
                    playMacroStep(steps, index + 1, generation)
                }, step.delayMs.coerceIn(40L, 2_000L))
            }
        }, 0L)
    }
}
