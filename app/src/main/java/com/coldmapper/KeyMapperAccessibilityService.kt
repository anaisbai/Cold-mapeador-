package com.coldmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyMapperAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var activeProfile: GameProfile? = null
    private var currentPackage = ""
    private val repeatJobs = mutableMapOf<Int, Runnable>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == currentPackage) return
        currentPackage = pkg
        activeProfile = ProfileStore.all(this).firstOrNull { it.packageName == pkg }
        activeProfile?.let { ProfileStore.setActive(this, it.packageName) }
    }

    override fun onInterrupt() { handler.removeCallbacksAndMessages(null); repeatJobs.clear() }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val profile = activeProfile ?: ProfileStore.active(this)
        val requiredModifiers = (!profile.comboCtrl || event.isCtrlPressed) &&
            (!profile.comboAlt || event.isAltPressed) &&
            (!profile.comboShift || event.isShiftPressed)
        if (event.keyCode == profile.macroTrigger && requiredModifiers) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && profile.macroSteps.isNotEmpty()) playMacro(profile.macroSteps)
            return profile.macroSteps.isNotEmpty()
        }
        val point = profile.keyPoints[event.keyCode] ?: return false
        val continuous = event.keyCode == KeyEvent.KEYCODE_W || event.keyCode == KeyEvent.KEYCODE_A ||
            event.keyCode == KeyEvent.KEYCODE_S || event.keyCode == KeyEvent.KEYCODE_D
        if (continuous) {
            if (event.action == KeyEvent.ACTION_DOWN && !repeatJobs.containsKey(event.keyCode)) {
                val job = object : Runnable {
                    override fun run() {
                        dispatchTap(point.first, point.second)
                        if (repeatJobs[event.keyCode] === this) handler.postDelayed(this, 110L)
                    }
                }
                repeatJobs[event.keyCode] = job
                handler.post(job)
            } else if (event.action == KeyEvent.ACTION_UP) {
                repeatJobs.remove(event.keyCode)?.let { handler.removeCallbacks(it) }
            }
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        dispatchTap(point.first, point.second)
        return true
    }

    private fun dispatchTap(x: Float, y: Float) {
        val dm = resources.displayMetrics
        val path = Path().apply { moveTo(dm.widthPixels * x.coerceIn(0f, 1f), dm.heightPixels * y.coerceIn(0f, 1f)) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 65))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun playMacro(steps: List<MacroStep>) {
        handler.removeCallbacksAndMessages(null)
        var delay = 0L
        steps.forEach { step ->
            val x = step.x; val y = step.y
            handler.postDelayed({ dispatchTap(x, y) }, delay)
            delay += step.delayMs.coerceIn(40L, 2000L)
        }
    }
}
