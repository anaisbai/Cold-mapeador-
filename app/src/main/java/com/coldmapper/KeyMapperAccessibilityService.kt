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
    private val pressed = linkedMapOf<Int, Pair<Float, Float>>()
    private var holdGeneration = 0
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
        releaseHeldTouches()
        cancelMacro()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val profile = activeProfile ?: ProfileStore.active(this)
        if (profile.packageName.isBlank()) return false

        val key = event.keyCode
        val control = profile.hudControls.firstOrNull {
            (key != KeyEvent.KEYCODE_UNKNOWN && it.keyCode == key) ||
                (event.scanCode != 0 && it.scanCode == event.scanCode)
        }
        val point = control?.let { it.x to it.y } ?: profile.keyPoints[key] ?: return false

        val modifiersOk = (!profile.comboCtrl || event.isCtrlPressed) &&
            (!profile.comboAlt || event.isAltPressed) &&
            (!profile.comboShift || event.isShiftPressed)

        if (key == profile.macroTrigger && modifiersOk) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && profile.macroSteps.isNotEmpty()) {
                playMacro(profile.macroSteps)
            }
            return profile.macroSteps.isNotEmpty()
        }

        // WASD: mantém as posições pressionadas enquanto as teclas estiverem abaixadas.
        if (key == KeyEvent.KEYCODE_W || key == KeyEvent.KEYCODE_A ||
            key == KeyEvent.KEYCODE_S || key == KeyEvent.KEYCODE_D) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (!macroRunning && !pressed.containsKey(key)) {
                        pressed[key] = point
                        dispatchHeldTouches()
                    }
                }
                KeyEvent.ACTION_UP -> {
                    if (pressed.remove(key) != null) dispatchHeldTouches()
                }
            }
            return true
        }

        // Teclas customizadas: DOWN gera toque; UP encerra o estado lógico.
        // dispatchGesture só oferece gestos de duração finita, não um ACTION_UP
        // arbitrário sob controle do app. O toque rápido é o modo confiável.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            dispatchTap(point.first, point.second)
            return true
        }
        return event.action == KeyEvent.ACTION_UP
    }

    private fun dispatchHeldTouches() {
        val generation = ++holdGeneration
        if (pressed.isEmpty() || macroRunning) return

        val dm = resources.displayMetrics
        val builder = GestureDescription.Builder()
        pressed.values.forEach { point ->
            val path = Path().apply {
                moveTo(dm.widthPixels * point.first.coerceIn(0f, 1f),
                    dm.heightPixels * point.second.coerceIn(0f, 1f))
            }
            builder.addStroke(GestureDescription.StrokeDescription(path, 0, 8_000L))
        }
        runCatching {
            dispatchGesture(builder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (generation == holdGeneration && pressed.isNotEmpty() && !macroRunning) {
                        dispatchHeldTouches()
                    }
                }
            }, handler)
        }
    }

    private fun releaseHeldTouches() {
        pressed.clear()
        holdGeneration++
        // Um novo gesto cancela o gesto anterior mantido pelo AccessibilityService.
        val dm = resources.displayMetrics
        val path = Path().apply { moveTo(dm.widthPixels * .02f, dm.heightPixels * .02f) }
        runCatching {
            dispatchGesture(GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 1L)).build(), null, handler)
        }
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
        releaseHeldTouches()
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
