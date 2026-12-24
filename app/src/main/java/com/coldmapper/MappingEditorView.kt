package com.coldmapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.KeyEvent
import kotlin.math.hypot

/**
 * Editor visual de pontos: arraste cada marcador para a posição desejada.
 * As coordenadas são relativas à área de pré-visualização.
 */
class MappingEditorView(
    context: Context,
    initial: Map<Int, Pair<Float, Float>>,
    private val onChanged: (Map<Int, Pair<Float, Float>>) -> Unit,
    private val onRecordTap: ((Int, Int) -> Unit)? = null
) : View(context) {
    private val points = initial.toMutableMap()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var selected = -1
    private val radius = 25f
    private val names = mapOf(
        KeyEvent.KEYCODE_W to "W", KeyEvent.KEYCODE_A to "A",
        KeyEvent.KEYCODE_S to "S", KeyEvent.KEYCODE_D to "D",
        KeyEvent.KEYCODE_SPACE to "ESP",
        KeyEvent.KEYCODE_BUTTON_1 to "M1", KeyEvent.KEYCODE_BUTTON_2 to "M2"
    )

    fun setMappings(newMappings: Map<Int, Pair<Float, Float>>) {
        points.clear()
        points.putAll(newMappings)
        selected = -1
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(27, 39, 49))
        paint.color = Color.LTGRAY
        paint.strokeWidth = 2f
        canvas.drawRect(2f, 2f, width - 2f, height - 2f, paint)
        paint.textSize = 22f
        paint.color = Color.WHITE
        canvas.drawText("Arraste os controles para posicionar", 14f, 30f, paint)
        points.forEach { (code, xy) ->
            val x = xy.first * width
            val y = xy.second * height
            paint.color = if (code == selected) Color.YELLOW else Color.rgb(0, 170, 130)
            canvas.drawCircle(x, y, radius, paint)
            paint.color = Color.WHITE
            paint.textSize = 18f
            canvas.drawText(names[code] ?: code.toString(), x - 13f, y + 6f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val nearest = points.minByOrNull { (_, p) ->
                    hypot(p.first * width - event.x, p.second * height - event.y)
                }
                val distance = nearest?.let { (_, p) ->
                    hypot(p.first * width - event.x, p.second * height - event.y)
                } ?: Float.MAX_VALUE
                selected = if (distance <= radius * 2.2f) nearest?.key ?: -1 else -1
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (selected != -1 && width > 0 && height > 0) {
                    points[selected] = (event.x / width).coerceIn(0f, 1f) to
                        (event.y / height).coerceIn(0f, 1f)
                    onChanged(points.toMap())
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (selected == -1 && width > 0 && height > 0) {
                    onRecordTap?.invoke((event.x / width * 100).toInt(), (event.y / height * 100).toInt())
                }
                selected = -1
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                selected = -1
                invalidate()
                return true
            }
        }
        return true
    }
}
