package com.coldmapper

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView

class FloatingMenuService : Service() {
    private var windowManager: WindowManager? = null
    private var bubble: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var menuExpanded = false
    private var downAt = 0L

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val uiPrefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
        if (!uiPrefs.getBoolean("cursor_visible", true)) { stopSelf(); return }
        val cursorSize = uiPrefs.getInt("cursor_size", 56).coerceIn(32, 112)
        val cursorOpacity = uiPrefs.getInt("cursor_opacity", 85).coerceIn(0, 100) / 100f
        bubble = TextView(this).apply {
            text = "CM"
            textSize = 14f
            alpha = cursorOpacity
            minWidth = cursorSize
            minHeight = cursorSize
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xDD202020.toInt())
            gravity = Gravity.CENTER
            setPadding(18, 12, 18, 12)
            setOnTouchListener { _, event ->
                val p = params ?: return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; downY = event.rawY
                        downAt = android.os.SystemClock.elapsedRealtime()
                        startX = p.x; startY = p.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        p.x = startX + (downX - event.rawX).toInt()
                        p.y = startY + (event.rawY - downY).toInt()
                        runCatching { windowManager?.updateViewLayout(this, p) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val moved = kotlin.math.abs(event.rawX - downX) > 8 || kotlin.math.abs(event.rawY - downY) > 8
                        val held = android.os.SystemClock.elapsedRealtime() - downAt
                        if (!moved && held > 650L) {
                            stopSelf()
                        } else if (!moved && !menuExpanded) {
                            menuExpanded = true
                            bubble?.text = "CM  •  MENU\nToque novamente: configurações\nSegure: fechar"
                        } else if (!moved) {
                            menuExpanded = false
                            bubble?.text = "CM"
                            startActivity(Intent(this@FloatingMenuService, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        true
                    }
                    else -> true
                }
            }
        }
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                   else WindowManager.LayoutParams.TYPE_PHONE
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 180 }
        runCatching { windowManager?.addView(bubble, params) }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        bubble?.let { runCatching { windowManager?.removeView(it) } }
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
