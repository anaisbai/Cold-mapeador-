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
    private var currentPackage = ""
    private var activeProfile: GameProfile? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg != packageName && pkg != currentPackage) {
            currentPackage = pkg
            val match = ProfileStore.all(this).firstOrNull { it.packageName == pkg }
            if (match != null) {
                activeProfile = match
                ProfileStore.setActive(this, match.packageName)
            }
        }
    }

    override fun onInterrupt() { handler.removeCallbacksAndMessages(null) }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        val profile = activeProfile ?: ProfileStore.active(this)
        if (event.keyCode == profile.macroTrigger && profile.macroSteps.isNotEmpty()) {
            playMacro(profile.macroSteps)
            return true
        }
        val point = profile.keyPoints[event.keyCode] ?: return false
        dispatchTap(point.first, point.second)
        return true
    }

    private fun dispatchTap(x: Float, y: Float) {
        val metrics = resources.displayMetrics
        val path = Path().apply { moveTo(metrics.widthPixels * x.coerceIn(0f, 1f), metrics.heightPixels * y.coerceIn(0f, 1f)) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 65))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun playMacro(steps: List<MacroStep>) {
        handler.removeCallbacksAndMessages(null)
        var elapsed = 0L
        steps.forEach { step ->
            handler.postDelayed({ dispatchTap(step.x, step.y) }, elapsed)
            elapsed += step.delayMs.coerceIn(40L, 2000L)
        }
    }
}
