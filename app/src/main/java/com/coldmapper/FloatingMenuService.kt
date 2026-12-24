package com.coldmapper

import com.mapeador.MainActivity

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

class FloatingMenuService : Service() {
    private var windowManager: WindowManager? = null
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var editorView: HudOverlayView? = null
    private var editorRoot: FrameLayout? = null
    private var editorParams: WindowManager.LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var menuDownAt = 0L

    override fun onCreate() {
        super.onCreate()
        startAsForegroundService()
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
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fun addAction(label: String, callback: () -> Unit) {
            actions.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { callback() } })
        }
        addAction("Editar HUD sobre o jogo") { openHudOverlay() }
        addAction("Abrir configurações") { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        addAction("Suspender / Retomar mapeamento") {
            val prefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
            val suspended = !prefs.getBoolean("mapping_suspended", false)
            prefs.edit().putBoolean("mapping_suspended", suspended).apply()
            Toast.makeText(this, if (suspended) "Mapeamento suspenso." else "Mapeamento retomado.", Toast.LENGTH_SHORT).show()
        }
        addAction("Esconder bolinha") { stopSelf() }
        addAction("X  Fechar menu") { actions.visibility = View.GONE }
        addAction("Desativar bolinha") { stopSelf() }
        container.addView(actions)
        header.setOnClickListener { actions.visibility = if (actions.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        header.setOnTouchListener { _, event ->
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = p.x; startY = p.y
                    menuDownAt = android.os.SystemClock.elapsedRealtime()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = startX + (downX - event.rawX).toInt()
                    p.y = startY + (event.rawY - downY).toInt()
                    runCatching { windowManager?.updateViewLayout(container, p) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.abs(event.rawX - downX) > 8 || kotlin.math.abs(event.rawY - downY) > 8
                    if (!moved && android.os.SystemClock.elapsedRealtime() - menuDownAt > 900L) stopSelf()
                    else if (!moved) header.performClick()
                    true
                }
                else -> true
            }
        }
        val type = overlayType()
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 180 }
        panel = container
        runCatching { windowManager?.addView(container, params) }.onFailure { stopSelf() }
    }

    private fun startAsForegroundService() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel("cold_mapper_running", "Cold Mapper", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "cold_mapper_running")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Cold Mapper ativo")
                .setContentText("A bolinha flutuante está disponível.")
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Cold Mapper ativo").setContentText("A bolinha flutuante está disponível.")
                .setOngoing(true).build()
        }
        startForeground(4102, notification)
    }

    private fun overlayType() = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

    private fun openHudOverlay() {
        panel?.visibility = View.GONE
        val profile = ProfileStore.active(this)
        if (profile.packageName.isBlank()) {
            Toast.makeText(this, "Selecione um jogo primeiro.", Toast.LENGTH_SHORT).show()
            panel?.visibility = View.VISIBLE
            return
        }
        val root = FrameLayout(this).apply { setBackgroundColor(0x22000000) }
        val canvas = HudOverlayView(this, profile.hudControls.toMutableList())
        editorView = canvas
        root.addView(canvas, FrameLayout.LayoutParams(-1, -1))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 4)
            setBackgroundColor(0xEE14212B.toInt())
        }
        fun action(label: String, onClick: () -> Unit) {
            bar.addView(Button(this).apply {
                text = label
                textSize = 10f
                isAllCaps = false
                setPadding(5, 2, 5, 2)
                setOnClickListener { onClick() }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        action("+ TECLA") { canvas.addControl("TECLA") }
        action("+ ANALÓGICO") { canvas.addControl("ANALÓGICO") }
        action("+ SUSPENDER") { canvas.addControl("SUSPENDER") }
        action("SALVAR") {
            val latest = ProfileStore.all(this).firstOrNull { it.packageName == profile.packageName } ?: profile
            ProfileStore.save(this, latest.copy(hudControls = canvas.controls.toList()))
            Toast.makeText(this, "HUD salvo para este jogo.", Toast.LENGTH_SHORT).show()
        }
        action("VISÃO JOGO") {
            val latest = ProfileStore.all(this).firstOrNull { it.packageName == profile.packageName } ?: profile
            ProfileStore.save(this, latest.copy(hudControls = canvas.controls.toList()))
            closeHudOverlay()
        }
        action("FECHAR") { closeHudOverlay() }
        val barParams = FrameLayout.LayoutParams(-1, 56, Gravity.TOP)
        root.addView(bar, barParams)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        editorRoot = root
        editorParams = lp
        runCatching { windowManager?.addView(root, lp) }.onFailure {
            Toast.makeText(this, "Não foi possível abrir o editor sobre o jogo.", Toast.LENGTH_LONG).show()
            editorRoot = null
            panel?.visibility = View.VISIBLE
        }
    }

    private fun closeHudOverlay() {
        editorRoot?.let { runCatching { windowManager?.removeView(it) } }
        editorRoot = null
        editorView = null
        panel?.visibility = View.VISIBLE
    }

    private inner class HudOverlayView(context: Context, initial: MutableList<HudControl>) : View(context) {
        val controls = initial
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var selected = -1
        private var dragging = false
        private var awaitingKey = false
        private var downAt = 0L

        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        private fun setKeyboardCapture(enabled: Boolean) {
            awaitingKey = enabled
            val lp = editorParams ?: return
            lp.flags = if (enabled) {
                lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            } else {
                lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            val root = editorRoot ?: return
            runCatching { windowManager?.updateViewLayout(root, lp) }
            if (enabled) requestFocus()
            invalidate()
        }

        override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
            if (!awaitingKey || selected !in controls.indices) return super.onKeyDown(keyCode, event)
            if (keyCode == KeyEvent.KEYCODE_BACK) return true
            val label = keyLabel(event, keyCode) ?: return true
            controls[selected] = controls[selected].copy(label = label, keyCode = keyCode, scanCode = event.scanCode)
            setKeyboardCapture(false)
            Toast.makeText(this@FloatingMenuService, "Tecla $label atribuída.", Toast.LENGTH_SHORT).show()
            invalidate()
            return true
        }

        private fun keyLabel(event: KeyEvent, keyCode: Int): String? {
            val unicode = event.unicodeChar
            if (unicode != 0 && !Character.isISOControl(unicode)) {
                return String(Character.toChars(unicode)).uppercase()
            }
            if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return if (event.scanCode != 0) "SC${event.scanCode}" else null
            return KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").replace("_", " ")
        }

        override fun onKeyMultiple(keyCode: Int, repeatCount: Int, event: KeyEvent): Boolean {
            if (!awaitingKey || selected !in controls.indices) return super.onKeyMultiple(keyCode, repeatCount, event)
            val label = keyLabel(event, keyCode) ?: return true
            controls[selected] = controls[selected].copy(label = label, keyCode = keyCode)
            setKeyboardCapture(false)
            Toast.makeText(this@FloatingMenuService, "Tecla $label atribuída.", Toast.LENGTH_SHORT).show()
            invalidate()
            return true
        }

        fun addControl(label: String) {
            val id = "overlay_${label.lowercase()}_${System.currentTimeMillis()}"
            controls.add(HudControl(id, if (label == "TECLA") "?" else label, .5f, .55f))
            selected = controls.lastIndex
            if (label == "TECLA" || label == "SUSPENDER") {
                Toast.makeText(this@FloatingMenuService, if (label == "SUSPENDER") "Toque na bolinha SUSPENDER e pressione a tecla que alternará o cursor." else "Clique no botão vazio e pressione a tecla desejada no teclado.", Toast.LENGTH_LONG).show()
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val top = 58f
            val usableH = (height.toFloat() - top).coerceAtLeast(1f)
            paint.style = Paint.Style.FILL
            paint.color = 0x33000000
            canvas.drawRect(0f, top, width.toFloat(), height.toFloat(), paint)
            controls.forEachIndexed { index, item ->
                val x = item.x * width.toFloat()
                val y = top + item.y * usableH
                val radius = if (item.label == "ANALÓGICO") min(width.toFloat(), usableH) * .075f else min(width.toFloat(), usableH) * .045f
                paint.color = if (index == selected) 0xDD00D6A5.toInt() else 0xCC087F6B.toInt()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(x, y, radius, paint)
                if (item.label == "ANALÓGICO") {
                    paint.color = 0xAAFFFFFF.toInt()
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3f
                    canvas.drawCircle(x, y, radius * .55f, paint)
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(x, y, radius * .22f, paint)
                } else {
                    paint.color = Color.WHITE
                    paint.textAlign = Paint.Align.CENTER
                    paint.textSize = radius * .62f
                    canvas.drawText(item.label, x, y + paint.textSize * .35f, paint)
                }
            }
            paint.color = Color.WHITE
            paint.textSize = 13f
            paint.textAlign = Paint.Align.LEFT
            val hint = if (awaitingKey) "Pressione agora a tecla que deseja atribuir" else "Arraste para mover • toque em ? ou SUSPENDER para atribuir tecla"
            canvas.drawText(hint, 12f, height - 16f, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val top = 58f
            val usableH = (height.toFloat() - top).coerceAtLeast(1f)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downAt = event.eventTime
                    selected = controls.indices.minByOrNull { i ->
                        val dx = controls[i].x * width.toFloat() - event.x
                        val dy = top + controls[i].y * usableH - event.y.toFloat()
                        dx * dx + dy * dy
                    } ?: -1
                    if (selected >= 0) {
                        val dx = controls[selected].x * width.toFloat() - event.x
                        val dy = top + controls[selected].y * usableH - event.y.toFloat()
                        if (dx * dx + dy * dy > (min(width.toFloat(), usableH) * .12f).let { it * it }) selected = -1
                    }
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (selected >= 0) {
                        controls[selected] = controls[selected].copy(
                            x = (event.x / width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f),
                            y = ((event.y - top) / usableH).coerceIn(0f, 1f)
                        )
                        dragging = true
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (selected >= 0 && !dragging) {
                        if (event.eventTime - downAt > 700L) {
                            controls.removeAt(selected)
                            selected = -1
                            setKeyboardCapture(false)
                        } else if (controls[selected].label != "ANALÓGICO") {
                            setKeyboardCapture(true)
                        }
                    } else if (dragging) {
                        setKeyboardCapture(false)
                        selected = -1
                    }
                    invalidate()
                    return true
                }
            }
            return true
        }
    }

    override fun onDestroy() {
        closeHudOverlay()
        panel?.let { runCatching { windowManager?.removeView(it) } }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
