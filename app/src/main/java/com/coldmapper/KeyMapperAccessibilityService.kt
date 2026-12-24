package com.coldmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyMapperAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false

        // Mapeamentos iniciais de demonstração. Os pontos são relativos à tela.
        // Personalização por jogo e joystick contínuo serão adicionados em versões seguintes.
        val point = when (event.keyCode) {
            KeyEvent.KEYCODE_W -> 0.50f to 0.78f
            KeyEvent.KEYCODE_A -> 0.42f to 0.84f
            KeyEvent.KEYCODE_S -> 0.50f to 0.90f
            KeyEvent.KEYCODE_D -> 0.58f to 0.84f
            KeyEvent.KEYCODE_SPACE -> 0.88f to 0.82f
            KeyEvent.KEYCODE_BUTTON_PRIMARY -> 0.90f to 0.90f
            else -> null
        } ?: return false

        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * point.first, metrics.heightPixels * point.second)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 55)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
        return true
    }
}
