package com.mapeador

import android.os.Handler
import android.os.Looper

/** Cada "dedo" tem um número de 0 a 9. */
class Injector {
    class Finger(val id: Int, var x: Float, var y: Float) {
        var toX = x
        var toY = y
        var released = false
        var sent = false
    }

    var shell: IShell? = null
    private val handler = Handler(Looper.getMainLooper())
    private val fingers = mutableListOf<Finger>()
    private val used = mutableSetOf<Int>()

    fun down(x: Float, y: Float): Finger? {
        if (shell == null) return null
        val id = (0..9).firstOrNull { it !in used } ?: return null
        used.add(id)
        return Finger(id, x, y).also { fingers.add(it) }
    }

    private fun send(f: Finger, action: Int) {
        runCatching { shell?.touch(f.id, action, f.x, f.y) }
    }

    fun pump() {
        for (f in fingers.toList()) {
            if (!f.sent) { send(f, 0); f.sent = true }
            if (f.x != f.toX || f.y != f.toY) { f.x = f.toX; f.y = f.toY; send(f, 1) }
            if (f.released) {
                fingers.remove(f)
                handler.postDelayed({ send(f, 2); used.remove(f.id) }, 30)
            }
        }
    }

    /** Solta na hora, para o próximo toque não encostar antes deste sair. */
    fun lift(f: Finger) {
        if (!fingers.remove(f)) return
        if (f.sent) send(f, 2)
        used.remove(f.id)
    }

    fun releaseAll() {
        fingers.forEach { it.released = true }
        pump()
    }
}