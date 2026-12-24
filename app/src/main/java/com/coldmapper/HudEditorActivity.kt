package com.coldmapper

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.view.KeyEvent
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
    private val keyCodes = listOf(
        "A" to KeyEvent.KEYCODE_A, "B" to KeyEvent.KEYCODE_B, "C" to KeyEvent.KEYCODE_C,
        "D" to KeyEvent.KEYCODE_D, "E" to KeyEvent.KEYCODE_E, "F" to KeyEvent.KEYCODE_F,
        "G" to KeyEvent.KEYCODE_G, "H" to KeyEvent.KEYCODE_H, "I" to KeyEvent.KEYCODE_I,
        "J" to KeyEvent.KEYCODE_J, "K" to KeyEvent.KEYCODE_K, "L" to KeyEvent.KEYCODE_L,
        "M" to KeyEvent.KEYCODE_M, "N" to KeyEvent.KEYCODE_N, "O" to KeyEvent.KEYCODE_O,
        "P" to KeyEvent.KEYCODE_P, "Q" to KeyEvent.KEYCODE_Q, "R" to KeyEvent.KEYCODE_R,
        "S" to KeyEvent.KEYCODE_S, "T" to KeyEvent.KEYCODE_T, "U" to KeyEvent.KEYCODE_U,
        "V" to KeyEvent.KEYCODE_V, "W" to KeyEvent.KEYCODE_W, "X" to KeyEvent.KEYCODE_X,
        "Y" to KeyEvent.KEYCODE_Y, "Z" to KeyEvent.KEYCODE_Z,
        "ESPAÇO" to KeyEvent.KEYCODE_SPACE, "SHIFT" to KeyEvent.KEYCODE_SHIFT_LEFT,
        "CTRL" to KeyEvent.KEYCODE_CTRL_LEFT, "ALT" to KeyEvent.KEYCODE_ALT_LEFT,
        "ENTER" to KeyEvent.KEYCODE_ENTER, "TAB" to KeyEvent.KEYCODE_TAB
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gamePackage = intent.getStringExtra("game_package") ?: ProfileStore.active(this).packageName
        val profile = ProfileStore.all(this).firstOrNull { it.packageName == gamePackage }
        controls = (profile?.hudControls ?: GameProfile.defaultHud()).toMutableList()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)
            setBackgroundColor(0xFF101820.toInt())
        }
        fun text(value: String, size: Float = 15f) = TextView(this).apply {
            text = value; textSize = size; setTextColor(Color.WHITE); setPadding(0, 6, 0, 5)
        }
        root.addView(text("EDITOR HUD • $gamePackage", 18f))
        root.addView(text("Arraste os controles para posicionar. Toque em VISÃO JOGO para escolher a tecla e ajustar X/Y.", 13f))
        editor = HudCanvas()
        root.addView(editor, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val plus = Button(this).apply {
            text = "+ Adicionar controle"
            setOnClickListener { showAddDialog() }
        }
        root.addView(plus)
        root.addView(Button(this).apply {
            text = "Configurar tecla / X / Y da VISÃO JOGO"
            setOnClickListener { configureVisionControl() }
        })
        status = text("Controles: ${controls.size}")
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Salvar HUD deste jogo"
            setOnClickListener { saveHud() }
        })
        root.addView(Button(this).apply { text = "X  Fechar editor"; setOnClickListener { finish() } })
        setContentView(root)
    }

    private fun showAddDialog() {
        val options = arrayOf("Visão jogo", "TIRO", "PULO", "MIRA")
        AlertDialog.Builder(this).setTitle("Adicionar controle").setItems(options) { _, which ->
            when (which) {
                0 -> {
                    val item = HudControl("vision_${System.currentTimeMillis()}", "VISÃO JOGO", .50f, .50f)
                    controls.add(item); editor.invalidate(); configureVisionControl()
                }
                else -> {
                    val label = options[which]
                    controls.add(HudControl("${label.lowercase()}_${System.currentTimeMillis()}", label, .5f, .5f))
                    editor.invalidate(); updateStatus()
                }
            }
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun configureVisionControl() {
        val index = controls.indexOfLast { it.label.startsWith("VISÃO JOGO") }
        if (index < 0) {
            Toast.makeText(this, "Use + para adicionar VISÃO JOGO primeiro.", Toast.LENGTH_SHORT).show()
            return
        }
        val current = controls[index]
        val keyIndex = keyCodes.indexOfFirst { it.second == current.keyCode }.coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle("Tecla da VISÃO JOGO")
            .setSingleChoiceItems(keyCodes.map { it.first }.toTypedArray(), keyIndex) { dialog, which ->
                controls[index] = controls[index].copy(keyCode = keyCodes[which].second)
                dialog.dismiss()
                showAxisSettings(index)
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun showAxisSettings(index: Int) {
        val item = controls[index]
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8)
        }
        val xLabel = TextView(this).apply { setTextColor(Color.BLACK); text = "Sensibilidade X: ${item.sensitivityX}" }
        val xBar = SeekBar(this).apply { max = 200; progress = item.sensitivityX }
        val yLabel = TextView(this).apply { setTextColor(Color.BLACK); text = "Sensibilidade Y: ${item.sensitivityY}" }
        val yBar = SeekBar(this).apply { max = 200; progress = item.sensitivityY }
        box.addView(xLabel); box.addView(xBar); box.addView(yLabel); box.addView(yBar)
        xBar.setOnSeekBarChangeListener(axisListener { value ->
            controls[index] = controls[index].copy(sensitivityX = value); xLabel.text = "Sensibilidade X: $value"
        })
        yBar.setOnSeekBarChangeListener(axisListener { value ->
            controls[index] = controls[index].copy(sensitivityY = value); yLabel.text = "Sensibilidade Y: $value"
        })
        AlertDialog.Builder(this).setTitle("Ajustar eixos X e Y").setView(box)
            .setPositiveButton("Salvar ajustes") { _, _ -> updateStatus(); editor.invalidate() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun axisListener(change: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { change(progress) }
        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    }

    private fun updateStatus() {
        status.text = "Controles: ${controls.size} • VISÃO JOGO: tecla e eixos X/Y configuráveis"
    }

    private fun saveHud() {
        val profile = ProfileStore.all(this).firstOrNull { it.packageName == gamePackage }
        if (profile == null) {
            Toast.makeText(this, "Perfil não encontrado. Selecione o jogo novamente.", Toast.LENGTH_LONG).show()
            return
        }
        ProfileStore.save(this, profile.copy(hudControls = controls.toList()))
        Toast.makeText(this, "HUD salvo para este jogo!", Toast.LENGTH_SHORT).show()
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
                paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER; paint.textSize = 19f
                val label = if (item.label.startsWith("VISÃO JOGO")) "VISÃO" else item.label
                canvas.drawText(label, x, y + 7f, paint)
            }
            paint.style = Paint.Style.FILL; paint.textAlign = Paint.Align.LEFT; paint.textSize = 18f; paint.color = Color.WHITE
            canvas.drawText("Prévia do HUD", 14f, 26f, paint)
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
                        val dx = item.x * width - event.x; val dy = item.y * height - event.y
                        if (dx * dx + dy * dy > 9000f) selected = -1
                    }
                    downAt = android.os.SystemClock.elapsedRealtime(); moved = false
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
                        controls.removeAt(selected); updateStatus(); selected = -1; invalidate()
                    }
                    return true
                }
            }
            return true
        }
    }
}
