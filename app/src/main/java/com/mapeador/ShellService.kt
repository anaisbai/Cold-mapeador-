package com.mapeador

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Roda como "shell" (via Shizuku): injeta toques e lê o mouse. */
class ShellService : IShell.Stub() {
    private external fun openMouse(): Int
    private external fun grab(fd: Int, on: Boolean)
    private external fun readEvent(fd: Int, out: IntArray): Boolean
    private external fun openTouch(): Int
    private external fun tapTouch(fd: Int)

    private val points = LinkedHashMap<Int, Pair<Float, Float>>()
    private var downTime = 0L
    @Volatile private var fd = -1
    @Volatile private var grabbed = false
    @Volatile private var callback: IMouse? = null
    private var reading = false
    private var touchFd = -1
    private val touchLock = Any()

    private val manager: Any by lazy {
        val c = runCatching { Class.forName("android.hardware.input.InputManagerGlobal") }
            .getOrElse { Class.forName("android.hardware.input.InputManager") }
        c.getMethod("getInstance").invoke(null)!!
    }
    private val inject by lazy {
        manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }

    @Synchronized
    override fun touch(id: Int, action: Int, x: Float, y: Float) {
        if (action != 0 && id !in points) return
        val now = SystemClock.uptimeMillis()
        if (points.isEmpty()) downTime = now
        points[id] = Pair(x, y)
        val ids = points.keys.toList()
        val shift = ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val act = when (action) {
            0 -> if (ids.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or shift
            2 -> if (ids.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or shift
            else -> MotionEvent.ACTION_MOVE
        }
        val props = Array(ids.size) { i ->
            MotionEvent.PointerProperties().apply { this.id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coords = Array(ids.size) { i ->
            MotionEvent.PointerCoords().apply {
                this.x = points[ids[i]]!!.first; this.y = points[ids[i]]!!.second; pressure = 1f; size = 1f
            }
        }
        val e = MotionEvent.obtain(downTime, now, act, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
        inject.invoke(manager, e, 0)
        e.recycle()
        if (action == 2) points.remove(id)
    }

    @Synchronized
    override fun listen(callback: IMouse) {
        this.callback = callback
        if (reading) return
        reading = true
        System.loadLibrary("mouse")
        thread {
            val ev = IntArray(3)
            var dx = 0
            var dy = 0
            while (true) {
                if (fd < 0) {
                    fd = openMouse()
                    if (fd < 0) { Thread.sleep(1000); continue }
                    grab(fd, grabbed)
                }
                if (!readEvent(fd, ev)) { fd = -1; continue }
                if (!grabbed) continue
                val (type, code, value) = ev
                runCatching {
                    if (type == 2 && code == 0) dx += value
                    if (type == 2 && code == 1) dy += value
                    if (type == 1 && (code == 272 || code == 273)) this.callback?.button(code, value != 0)
                    if (type == 0 && (dx != 0 || dy != 0)) {
                        this.callback?.move(dx, dy); dx = 0; dy = 0
                    }
                }
            }
        }
    }

    override fun setGrab(on: Boolean) {
        grabbed = on
        if (fd >= 0) grab(fd, on)
        if (on) hidePointer()
    }

    // Um toque "de tela" no cantinho faz o Android esconder a seta do mouse.
    private fun hidePointer() {
        thread {
            runCatching {
                synchronized(touchLock) {
                    if (touchFd < 0) {
                        touchFd = openTouch()
                        Thread.sleep(700)
                    }
                    if (touchFd >= 0) tapTouch(touchFd)
                }
            }
        }
    }

    override fun destroy() = exitProcess(0)
}

private operator fun IntArray.component3() = this[2]
