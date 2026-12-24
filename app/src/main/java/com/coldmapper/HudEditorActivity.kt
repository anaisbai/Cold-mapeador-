package com.coldmapper

import android.app.Activity
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

class HudEditorActivity : Activity() {
    private lateinit var gamePackage: String
    private lateinit var editor: HudCanvas
    private lateinit var status: TextView
    private var controls = mutableListOf<HudControl>()
    private var xSensitivity = 50
    private var ySensitivity = 50

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gamePackage = intent.getStringExtra("game_package")
            ?: ProfileStore.active(this).packageName
        val profile = ProfileStore.all(this).firstOrNull { it.packageName == gamePackage }
        controls = (profile?.hudControls ?: GameProfile.defaultHud()).toMutableList()
        xSensitivity = getSharedPreferences("cold_mapper_hud", MODE_PRIVATE).getInt("x_$gamePackage", 50)
        ySensitivity = getSharedPreferences("cold_mapper_hud", MODE_PRIVATE).getInt("y_$gamePackage", 50)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(0xFF101820.toInt())
        }
        fun text(value: String, size: Float = 15f) = TextView(this).apply {
            text = value; textSize = size; setTextColor(Color.WHITE); setPadding(0, 8, 0, 6)
        }
        root.addView(text("EDITOR HUD • $gamePackage", 18f))
        root.addView(text("Arraste os círculos para posicionar cada controle. O layout fica salvo neste perfil.", 13f))
        editor = HudCanvas()
        root.addView(editor, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(text("Sensibilidade horizontal X"))
        val xBar = SeekBar(this).apply { max = 200; progress = xSensitivity }
        root.addView(xBar)
        root.addView(text("Sensibilidade vertical Y"))
        val yBar = SeekBar(this).apply { max = 200; progress = ySensitivity }
        root.addView(yBar)
        xBar.setOnSeekBarChangeListener(listener { xSensitivity = it })
        yBar.setOnSeekBarChangeListener(listener { ySensitivity = it })
        val addRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addRow.addView(Button(this).apply { text = "Adicionar TIRO"; setOnClickListener { addControl("TIRO") } }, LinearLayout.LayoutParams(0, -2, 1f))
        addRow.addView(Button(this).apply { text = "Adicionar PULO"; setOnClickListener { addControl("PULO") } }, LinearLayout.LayoutParams(0, -2, 1f))
        addRow.addView(Button(this).apply { text = "Adicionar MIRA"; setOnClickListener { addControl("MIRA") } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(addRow)
        status = text("Controles: ${controls.size}")
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Salvar HUD deste jogo"
            setOnClickListener { saveHud() }
        })
        root.addView(Button(this).apply { text = "Voltar"; setOnClickListener { finish() } })
        setContentView(root)
    }

    private fun listener(change: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { change(progress) }
        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    }

    private fun addControl(label: String) {
        val id = label.lowercase() + "_" + System.currentTimeMillis()
        controls.add(HudControl(id, label, .5f, .5f))
        editor.invalidate()
        status.text = "Controles: ${controls.size} • toque longo em um círculo para removê-lo"
    }

    private fun saveHud() {
        val profile = ProfileStore.all(this).firstOrNull { it.packageName == gamePackage }
        if (profile == null) {
            Toast.makeText(this, "Salve primeiro um perfil para este jogo.", Toast.LENGTH_LONG).show()
            return
        }
        ProfileStore.save(this, profile.copy(hudControls = controls.toList()))
        getSharedPreferences("cold_mapper_hud", MODE_PRIVATE).edit()
            .putInt("x_$gamePackage", xSensitivity).putInt("y_$gamePackage", ySensitivity).apply()
        Toast.makeText(this, "HUD e sensibilidades X/Y salvos!", Toast.LENGTH_SHORT).show()
    }

    private inner class HudCanvas : View(this) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var selected = -1
        private var downAt = 0L
        private var moved = false
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(0xFF263442.toInt())
            paint.color = 0xFF526575.toInt(); paint.strokeWidth = 2f; paint.style = Paint.Style.STROKE
            canvas.drawRect(2f, 2f, width - 2f, height - 2f, paint)
            paint.color = 0x55FFFFFF.toInt(); paint.strokeWidth = 1f
            canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), paint)
            canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, paint)
            controls.forEachIndexed { index, item ->
                val x = item.x * width; val y = item.y * height
                paint.style = Paint.Style.FILL
                paint.color = if (index == selected) 0xFF00CFA8.toInt() else 0xFF087F6B.toInt()
                canvas.drawCircle(x, y, min(width, height) * .065f, paint)
                paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER; paint.textSize = 24f
                canvas.drawText(item.label, x, y + 8f, paint)
            }
            paint.style = Paint.Style.FILL; paint.textAlign = Paint.Align.LEFT; paint.textSize = 22f; paint.color = Color.WHITE
            canvas.drawText("Área de pré-visualização do HUD", 18f, 32f, paint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    selected = controls.indices.minByOrNull { i ->
                        val dx = controls[i].x * width - event.x
                        val dy = controls[i].y * height - event.y
                        dx * dx + dy * dy
                    } ?: -1
                    if (selected >= 0) {
                        val item = controls[selected]
                        val dx = item.x * width - event.x
                        val dy = item.y * height - event.y
                        if (dx * dx + dy * dy > 9000f) selected = -1
                    }
                    downAt = android.os.SystemClock.elapsedRealtime()
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (selected >= 0) {
                        controls[selected] = controls[selected].copy(
                            x = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f),
                            y = (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        )
                        moved = true; invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (selected >= 0 && !moved && android.os.SystemClock.elapsedRealtime() - downAt > 650L) {
                        controls.removeAt(selected); status.text = "Controle removido • total: ${controls.size}"
                        selected = -1; invalidate()
                    }
                    return true
                }
            }
            return true
        }
    }
}
