package com.coldmapper

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FloatingMenuService : Service() {
    private var windowManager: WindowManager? = null
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var downAt = 0L

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        val prefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
        if (!prefs.getBoolean("cursor_visible", true)) { stopSelf(); return }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val size = prefs.getInt("cursor_size", 56).coerceIn(32, 112)
        val opacity = prefs.getInt("cursor_opacity", 85).coerceIn(0, 100) / 100f

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
            setBackgroundColor(0xEE18232D.toInt())
            alpha = opacity
        }
        val header = TextView(this).apply {
            text = "CM  •  Cold Mapper"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minWidth = size
            minHeight = size
            setPadding(12, 8, 12, 8)
            setBackgroundColor(0xFF087F6B.toInt())
        }
        container.addView(header)
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        fun addAction(label: String, callback: () -> Unit) {
            actions.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { callback() }
            })
        }
        addAction("Editar HUD do jogo ativo") {
            val pkg = ProfileStore.active(this).packageName
            if (pkg.isNotBlank()) startActivity(Intent(this, HudEditorActivity::class.java).putExtra("game_package", pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        addAction("Abrir configurações") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        addAction("Esconder bolinha") { stopSelf() }
        addAction("X  Fechar menu") { actions.visibility = View.GONE }
        addAction("Desativar bolinha") { stopSelf() }
        container.addView(actions)

        header.setOnClickListener {
            actions.visibility = if (actions.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        header.setOnTouchListener { _, event ->
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = p.x; startY = p.y
                    downAt = android.os.SystemClock.elapsedRealtime()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = startX + (downX - event.rawX).toInt()
                    p.y = startY + (event.rawY - downY).toInt()
                    runCatching { windowManager?.updateViewLayout(container, p) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - downX) > 8 || abs(event.rawY - downY) > 8
                    if (!moved && android.os.SystemClock.elapsedRealtime() - downAt > 900L) stopSelf()
                    else if (!moved) header.performClick()
                    true
                }
                else -> true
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
        panel = container
        runCatching { windowManager?.addView(container, params) }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        panel?.let { runCatching { windowManager?.removeView(it) } }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}