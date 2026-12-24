package com.mapeador

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import rikka.shizuku.Shizuku
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

class MapService : AccessibilityService(), InputManager.InputDeviceListener {
    private class Btn(var type: String, var key: Int, var x: Int, var y: Int, var size: Int, var alpha: Float) {
        lateinit var view: TextView
        lateinit var lp: WindowManager.LayoutParams
    }

    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val input by lazy { getSystemService(InputManager::class.java) }
    private val injector = Injector()
    private val handler = Handler(Looper.getMainLooper())
    private var look: Injector.Finger? = null
    private val stopLook = Runnable { look?.let { injector.lift(it) }; look = null }
    private var cameraKeyLabel: TextView? = null

    private val mouse = object : IMouse.Stub() {
        override fun move(dx: Int, dy: Int) {
            synchronized(mouseLock) {
                pendingMouseX = (pendingMouseX + dx).coerceIn(-2000, 2000)
                pendingMouseY = (pendingMouseY + dy).coerceIn(-2000, 2000)
                if (!mouseDrainPosted) {
                    mouseDrainPosted = true
                    handler.postDelayed(drainMouse, (8 - (SystemClock.uptimeMillis() - lastDrain)).coerceIn(0L, 8L))
                }
            }
        }
        override fun button(code: Int, down: Boolean) { handler.post { click(code, down) } }
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = IShell.Stub.asInterface(binder)
            injector.shell = s
            s.listen(mouse)
            s.setGrab(playing && !cameraSuspended)
            showState()
            Toast.makeText(this@MapService, "Shizuku conectado", Toast.LENGTH_SHORT).show()
        }
        override fun onServiceDisconnected(name: ComponentName?) { injector.shell = null; showState() }
    }
    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
            .daemon(false).processNameSuffix("shell").version(2)
    }
    private val ready = Shizuku.OnBinderReceivedListener { connect() }
    // Autorizou depois do serviço já ligado: conecta sem precisar religar a Acessibilidade.
    private val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> connect() }
    private var bubbleView: TextView? = null
    // Perguntar o tamanho da tela ao Android a cada movimento do mouse atrasa a câmera.
    private var screen = Rect()
    private var lastDrain = 0L
    private val buttons = mutableListOf<Btn>()
    private val fingers = mutableMapOf<Btn, Injector.Finger>()
    private val wasd = mutableSetOf<Int>()
    private var selected: Btn? = null
    private var editing = false
    private var playing = false
    private var cameraSuspended = false
    private val mouseLock = Any()
    private var pendingMouseX = 0
    private var pendingMouseY = 0
    private var mouseDrainPosted = false
    private val drainMouse = Runnable {
        lastDrain = SystemClock.uptimeMillis()
        val delta = synchronized(mouseLock) {
            val pair = Pair(pendingMouseX, pendingMouseY)
            pendingMouseX = 0; pendingMouseY = 0; mouseDrainPosted = false
            pair
        }
        if (delta.first != 0 || delta.second != 0) turn(delta.first, delta.second)
    }
    private lateinit var menu: LinearLayout
    private var profile = 1
    private var game = ""
    private val prefs by lazy { getSharedPreferences("layout", MODE_PRIVATE) }

    override fun onServiceConnected() {
        profile = prefs.getInt("perfil", 1)
        load()
        buildBubble()
        Shizuku.addRequestPermissionResultListener(permission)
        Shizuku.addBinderReceivedListenerSticky(ready)
        input.registerInputDeviceListener(this, null)
    }

    private fun params(w: Int, h: Int, px: Int, py: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        x = px
        y = py
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    private fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    @SuppressLint("ClickableViewAccessibility")
    private fun draggable(
        v: View,
        lp: WindowManager.LayoutParams,
        onTap: () -> Unit,
        onMove: () -> Unit,
        onDoubleTap: () -> Unit = {}
    ) {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        var lastTapTime = 0L
        var lastTapX = 0f
        var lastTapY = 0f

        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(e.rawX - sx) + Math.abs(e.rawY - sy) > 15) moved = true
                    if (moved) {
                        lp.x = ox + (e.rawX - sx).toInt()
                        lp.y = oy + (e.rawY - sy).toInt()
                        wm.updateViewLayout(v, lp)
                        onMove()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        save()
                        lastTapTime = 0L
                    } else {
                        val now = e.eventTime
                        val closeToLastTap =
                            Math.abs(e.rawX - lastTapX) < 40f && Math.abs(e.rawY - lastTapY) < 40f
                        if (lastTapTime != 0L && now - lastTapTime <= 350L && closeToLastTap) {
                            lastTapTime = 0L
                            onDoubleTap()
                        } else {
                            lastTapTime = now
                            lastTapX = e.rawX
                            lastTapY = e.rawY
                            onTap()
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    moved = false
                    lastTapTime = 0L
                }
            }
            true
        }
    }

    /** Conecta no Shizuku. Devolve o que está faltando, ou null se já conectou. */
    private fun connect(): String? {
        if (injector.shell != null) return null
        if (!Shizuku.pingBinder()) return "Shizuku desligado: abra o app Shizuku e toque em Iniciar"
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return "Sem permissão: abra o app Mapeador e toque em Autorizar Shizuku"
        runCatching { Shizuku.bindUserService(args, connection) }.onFailure { return "Erro no Shizuku: ${it.message}" }
        return "Conectando ao Shizuku, espere um instante"
    }

    // Cor da bolinha: vermelha sem Shizuku, azul parado, verde jogando, laranja com o cursor livre.
    private fun showState() {
        val color = when {
            injector.shell == null -> Color.rgb(200, 40, 40)
            !playing -> Color.rgb(30, 100, 220)
            cameraSuspended -> Color.rgb(230, 130, 0)
            else -> Color.rgb(40, 160, 70)
        }
        bubbleView?.background = circle(color)
    }

    private fun buildBubble() {
        val bubble = TextView(this).apply {
            text = "M"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = circle(Color.rgb(30, 100, 220)); alpha = 0.6f
        }
        bubbleView = bubble
        showState()
        var bubbleSize = prefs.getInt("bolaT", 100)
        val lp = params(bubbleSize, bubbleSize, prefs.getInt("bolaX", 0), prefs.getInt("bolaY", 200))
        bubble.alpha = prefs.getFloat("bolaA", 0.6f)
        menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.argb(220, 20, 20, 20))
        }
        fun item(label: String, action: () -> Unit) = menu.addView(Button(this).apply {
            text = label; textSize = 11f; minHeight = 0; minimumHeight = 0
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(300, 60))
        item("+ Toque") { add("TOQUE") }
        item("+ Segurar") { add("SEGURAR") }
        item("+ WASD") { add("WASD") }
        item("+ Visão XY") { add("CAMERA") }
        item("+ Atirar") { add("ATIRAR") }
        item("+ Mirar") { add("MIRAR") }
        item("Maior") { change { it.size += 20 } }
        item("Menor") { change { it.size = maxOf(40, it.size - 20) } }
        item("Diminuir todas as teclas") { resizeAll(-15) }
        item("Aumentar todas as teclas") { resizeAll(15) }
        item("Opacidade") { change { it.alpha = if (it.alpha <= 0.3f) 0.9f else it.alpha - 0.2f } }
        item("Apagar") { selected?.let { wm.removeView(it.view); buttons.remove(it); selected = null; save() } }
        item("Copiar") {
            selected?.let {
                val c = Btn(it.type, 0, it.x + 60, it.y + 60, it.size, it.alpha)
                buttons.add(c); show(c); select(c); save()
            }
        }
        item("Trocar perfil") {
            switchProfile(profile % 3 + 1)
            if (game.isNotEmpty()) prefs.edit().putInt("jogo:$game", profile).apply()
            Toast.makeText(this, "Perfil $profile", Toast.LENGTH_SHORT).show()
        }
        item("Bolinha: tamanho") {
            bubbleSize = if (bubbleSize >= 140) 60 else bubbleSize + 20
            lp.width = bubbleSize; lp.height = bubbleSize
            wm.updateViewLayout(bubble, lp)
            prefs.edit().putInt("bolaT", bubbleSize).apply()
        }
        item("Bolinha: opacidade") {
            bubble.alpha = if (bubble.alpha <= 0.3f) 1f else bubble.alpha - 0.2f
            prefs.edit().putFloat("bolaA", bubble.alpha).apply()
        }
        item("JOGAR") { setMode(edit = false, play = true) }
        val menuLp = params(300, WindowManager.LayoutParams.WRAP_CONTENT, 120, 0)
        menu.visibility = View.GONE
        wm.addView(ScrollView(this).apply { addView(menu) }, menuLp)
        draggable(
            bubble,
            lp,
            { setMode(edit = !editing, play = false) },
            { prefs.edit().putInt("bolaX", lp.x).putInt("bolaY", lp.y).apply() }
        )
        wm.addView(bubble, lp)
    }

    private fun setMode(edit: Boolean, play: Boolean) {
        editing = edit
        playing = play
        cameraSuspended = false
        screen = wm.maximumWindowMetrics.bounds
        wasd.clear()
        fingers.clear()
        look = null
        injector.releaseAll()
        runCatching { injector.shell?.setGrab(play) }
        if (play) connect()?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        showState()
        menu.visibility = if (edit) View.VISIBLE else View.GONE
        for (b in buttons) {
            // Jogando, o overlay não pode "comer" o toque injetado.
            val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            b.lp.flags = if (edit) b.lp.flags and f.inv() else b.lp.flags or f
            b.view.visibility = if (edit || play) View.VISIBLE else View.GONE
            wm.updateViewLayout(b.view, b.lp)
        }
        save()
    }

    private fun add(type: String) {
        val b = Btn(type, 0, 500, 300, if (type == "WASD") 260 else 110, 0.7f)
        buttons.add(b)
        show(b)
        select(b)
        save()
    }

    private fun show(b: Btn) {
        b.view = TextView(this).apply { gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 11f }
        b.lp = params(b.size, b.size, b.x, b.y)
        if (!editing) b.lp.flags = b.lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (!editing && !playing) b.view.visibility = View.GONE
        draggable(b.view, b.lp, { select(b) }, { b.x = b.lp.x; b.y = b.lp.y }, { if (b.type == "CAMERA") openCameraSettings() })
        paint(b)
        wm.addView(b.view, b.lp)
    }

    private fun paint(b: Btn) {
        val name = when {
            b.type == "CAMERA" -> if (b.key == 0) "VISÃO XY" else "VISÃO XY\n${keyName(b.key)}"
            b.type in listOf("WASD", "ATIRAR", "MIRAR") -> b.type
            b.key == 0 -> "?"
            else -> keyName(b.key)
        }
        b.view.text = when (b.type) {
            "SEGURAR" -> "$name\nsegura"
            else -> name
        }
        b.view.background = circle(if (b == selected) Color.rgb(230, 130, 0) else Color.DKGRAY)
        b.view.alpha = b.alpha
    }

    private fun keyName(code: Int) = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")

    private fun cameraKeyText(key: Int) =
        if (key == 0) "Tecla para suspender: nenhuma (aperte uma tecla)"
        else "Tecla para suspender: ${keyName(key)} (aperte outra para trocar)"

    private fun select(b: Btn) {
        selected = b
        buttons.filter { it === b || it.isReady() }.forEach { paint(it) }
    }

    private fun Btn.isReady() = runCatching { view }.isSuccess

    private fun change(block: (Btn) -> Unit) {
        val b = selected ?: return
        block(b)
        b.lp.width = b.size
        b.lp.height = b.size
        paint(b)
        wm.updateViewLayout(b.view, b.lp)
        save()
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        val code = e.keyCode
        val down = e.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_VOLUME_UP ||
            code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_POWER) return false
        if (down) bubbleView?.text = "M\n${keyName(code)}"
        if (editing) {
            val b = selected ?: return false
            // Tecla da Visão XY apertada de novo, com o painel fechado: começa a jogar.
            if (b.type == "CAMERA" && b.key == code && cameraKeyLabel == null) {
                if (down && e.repeatCount == 0) setMode(edit = false, play = true)
                return true
            }
            if (down && b.type != "WASD") {
                b.key = code; paint(b); save()
                if (b.type == "CAMERA") cameraKeyLabel?.text = cameraKeyText(code)
            }
            return true
        }
        if (!playing) {
            if (buttons.none { it.type == "CAMERA" && it.key == code }) return false
            if (down && e.repeatCount == 0) setMode(edit = false, play = true)
            return true
        }
        val isSuspendKey = buttons.any { it.type == "CAMERA" && it.key == code }
        if (isSuspendKey && down && e.repeatCount == 0) toggleCameraSuspend()
        val dirs = listOf(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D)
        val stick = buttons.firstOrNull { it.type == "WASD" }
        if (!isSuspendKey && stick != null && code in dirs) {
            if (down) wasd.add(code) else wasd.remove(code)
            moveStick(stick)
            return true
        }
        val hits = buttons.filter { it.key == code && it.type != "WASD" }
        if (hits.isEmpty()) return isSuspendKey
        if (e.repeatCount > 0) return true
        for (b in hits) {
            if (b.type == "CAMERA") continue
            if (down) {
                val (x, y) = center(b)
                val f = injector.down(x, y) ?: continue
                if (b.type == "TOQUE") f.released = true else fingers[b] = f
            } else fingers.remove(b)?.released = true
        }
        injector.pump()
        return true
    }

    private fun center(b: Btn): Pair<Float, Float> {
        val p = IntArray(2)
        b.view.getLocationOnScreen(p)
        return Pair(p[0] + b.size / 2f, p[1] + b.size / 2f)
    }

    private fun moveStick(b: Btn) {
        if (wasd.isEmpty()) {
            fingers.remove(b)?.released = true
        } else {
            val (cx, cy) = center(b)
            fun axis(pos: Int, neg: Int) = (if (pos in wasd) 1f else 0f) - (if (neg in wasd) 1f else 0f)
            val dx = axis(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_A)
            val dy = axis(KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_W)
            val len = maxOf(1f, Math.hypot(dx.toDouble(), dy.toDouble()).toFloat())
            val f = fingers[b] ?: injector.down(cx, cy)?.also { fingers[b] = it } ?: return
            f.toX = maxOf(0f, cx + dx / len * b.size / 2)
            f.toY = maxOf(0f, cy + dy / len * b.size / 2)
        }
        injector.pump()
    }

    private fun resizeAll(delta: Int) {
        buttons.forEach { b ->
            b.size = (b.size + delta).coerceIn(40, 420)
            b.lp.width = b.size
            b.lp.height = b.size
            paint(b)
            wm.updateViewLayout(b.view, b.lp)
        }
        save()
        Toast.makeText(this, if (delta < 0) "Todos os botões diminuídos" else "Todos os botões aumentados", Toast.LENGTH_SHORT).show()
    }

    private fun toggleCameraSuspend() {
        cameraSuspended = !cameraSuspended
        handler.removeCallbacks(stopLook)
        synchronized(mouseLock) { pendingMouseX = 0; pendingMouseY = 0 }
        stopLook.run()
        wasd.clear()
        fingers.clear()
        injector.releaseAll()
        runCatching { injector.shell?.setGrab(playing && !cameraSuspended) }
        showState()
        Toast.makeText(this, if (cameraSuspended) "Suspenso: mouse livre" else "Mouse de volta na câmera", Toast.LENGTH_SHORT).show()
    }

    private fun openCameraSettings() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 12, 28, 4)
        }
        val xLabel = TextView(this)
        val yLabel = TextView(this)
        val xSeek = SeekBar(this).apply { max = 300; progress = (prefs.getFloat("sx", 1f) * 100).toInt().coerceIn(25, 300) }
        val ySeek = SeekBar(this).apply { max = 300; progress = (prefs.getFloat("sy", 1f) * 100).toInt().coerceIn(25, 300) }
        fun updateLabels() {
            xLabel.text = "Sensibilidade X: %.2f".format(xSeek.progress.coerceAtLeast(25) / 100f)
            yLabel.text = "Sensibilidade Y: %.2f".format(ySeek.progress.coerceAtLeast(25) / 100f)
        }
        updateLabels()
        xSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seek: SeekBar?, value: Int, fromUser: Boolean) { val v = value.coerceAtLeast(25) / 100f; prefs.edit().putFloat("sx", v).apply(); xLabel.text = "Sensibilidade X: %.2f".format(v) }
            override fun onStartTrackingTouch(seek: SeekBar?) {}
            override fun onStopTrackingTouch(seek: SeekBar?) {}
        })
        ySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seek: SeekBar?, value: Int, fromUser: Boolean) { val v = value.coerceAtLeast(25) / 100f; prefs.edit().putFloat("sy", v).apply(); yLabel.text = "Sensibilidade Y: %.2f".format(v) }
            override fun onStartTrackingTouch(seek: SeekBar?) {}
            override fun onStopTrackingTouch(seek: SeekBar?) {}
        })
        val keyLabel = TextView(this).apply {
            text = cameraKeyText(buttons.firstOrNull { it.type == "CAMERA" }?.key ?: 0)
        }
        cameraKeyLabel = keyLabel
        val speedLabel = TextView(this)
        fun updateSpeed() { speedLabel.text = "Velocidade da câmera: X${prefs.getFloat("mult", 1f).toInt()}" }
        updateSpeed()
        val speeds = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (n in 1..5) speeds.addView(Button(this).apply {
            text = "X$n"
            setOnClickListener { prefs.edit().putFloat("mult", n.toFloat()).apply(); updateSpeed() }
        }, LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(keyLabel); panel.addView(speedLabel); panel.addView(speeds)
        panel.addView(xLabel); panel.addView(xSeek); panel.addView(yLabel); panel.addView(ySeek)
        panel.addView(Button(this).apply { text = if (prefs.getBoolean("ix", false)) "Inverter X: ligado" else "Inverter X: desligado"; setOnClickListener { invert("ix"); text = if (prefs.getBoolean("ix", false)) "Inverter X: ligado" else "Inverter X: desligado" } })
        panel.addView(Button(this).apply { text = if (prefs.getBoolean("iy", false)) "Inverter Y: ligado" else "Inverter Y: desligado"; setOnClickListener { invert("iy"); text = if (prefs.getBoolean("iy", false)) "Inverter Y: ligado" else "Inverter Y: desligado" } })
        val scroll = ScrollView(this).apply { addView(panel) }
        val dialog = AlertDialog.Builder(this).setTitle("Configurações da Visão XY").setView(scroll).setPositiveButton("Fechar", null).create()
        dialog.setOnDismissListener { cameraKeyLabel = null }
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
    }

    private fun sens(k: String) {
        val v = prefs.getFloat(k, 1f).let { if (it >= 3f) 0.25f else it + 0.25f }
        prefs.edit().putFloat(k, v).apply()
        Toast.makeText(this, "Sensibilidade: $v", Toast.LENGTH_SHORT).show()
    }

    private fun invert(k: String) {
        val v = !prefs.getBoolean(k, false)
        prefs.edit().putBoolean(k, v).apply()
        Toast.makeText(this, if (v) "Invertido" else "Normal", Toast.LENGTH_SHORT).show()
    }

    private fun turn(dx: Int, dy: Int) {
        if (!playing || cameraSuspended) return
        val speed = prefs.getFloat("mult", 1f)
        val mx = dx * speed * prefs.getFloat("sx", 1f) * if (prefs.getBoolean("ix", false)) -1 else 1
        val my = dy * speed * prefs.getFloat("sy", 1f) * if (prefs.getBoolean("iy", false)) -1 else 1
        // Atirando, o mouse arrasta o próprio dedo do tiro (é assim que se sobe capa).
        val fire = fingers.entries.firstOrNull { it.key.type == "ATIRAR" }?.value
        if (fire != null) dragFire(fire, mx, my) else moveLook(mx, my)
    }

    private fun dragFire(f: Injector.Finger, mx: Float, my: Float) {
        val wantX = f.toX + mx
        val wantY = f.toY + my
        f.toX = wantX.coerceIn(1f, screen.width() - 1f)
        f.toY = wantY.coerceIn(1f, screen.height() - 1f)
        injector.pump()
        // O que passou da borda da tela continua pelo dedo da câmera.
        val restX = wantX - f.toX
        val restY = wantY - f.toY
        if (restX != 0f || restY != 0f) moveLook(restX, restY)
    }

    private fun moveLook(mx: Float, my: Float) {
        val b = buttons.firstOrNull { it.type == "CAMERA" } ?: return
        val maxX = screen.width() - 1f
        val maxY = screen.height() - 1f
        var f = look
        // Só recomeça do centro quando o dedo chega na borda, soltando antes o anterior.
        if (f != null && (f.toX + mx !in 1f..maxX || f.toY + my !in 1f..maxY)) {
            injector.lift(f); f = null
        }
        if (f == null) {
            val (cx, cy) = center(b)
            f = injector.down(cx, cy) ?: return
            look = f
            injector.pump()
        }
        f.toX = (f.toX + mx).coerceIn(1f, maxX)
        f.toY = (f.toY + my).coerceIn(1f, maxY)
        injector.pump()
        handler.removeCallbacks(stopLook)
        handler.postDelayed(stopLook, 1500)
    }

    private fun click(code: Int, down: Boolean) {
        if (!playing) return
        val type = if (code == 272) "ATIRAR" else "MIRAR"
        val b = buttons.firstOrNull { it.type == type } ?: return
        if (down) {
            fingers.remove(b)?.released = true
            if (type == "ATIRAR") { handler.removeCallbacks(stopLook); stopLook.run() }
            val (x, y) = center(b)
            val f = injector.down(x, y) ?: return
            if (type == "MIRAR") f.released = true else fingers[b] = f
        } else fingers.remove(b)?.released = true
        injector.pump()
    }

    override fun onDestroy() {
        runCatching { injector.shell?.setGrab(false) }
        Shizuku.removeBinderReceivedListener(ready)
        Shizuku.removeRequestPermissionResultListener(permission)
        runCatching { Shizuku.unbindUserService(args, connection, true) }
        super.onDestroy()
    }

    private fun save() {
        val a = JSONArray()
        buttons.forEach {
            a.put(JSONObject().put("t", it.type).put("k", it.key).put("x", it.x).put("y", it.y)
                .put("s", it.size).put("a", it.alpha.toDouble()))
        }
        prefs.edit().putString("b$profile", a.toString()).apply()
    }

    private fun load() {
        val a = JSONArray(prefs.getString("b$profile", "[]"))
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val b = Btn(o.getString("t"), o.getInt("k"), o.getInt("x"), o.getInt("y"), o.getInt("s"), o.getDouble("a").toFloat())
            buttons.add(b)
            show(b)
        }
    }

    override fun onInputDeviceAdded(id: Int) {
        val d = input.getInputDevice(id) ?: return
        if (!d.isVirtual) Toast.makeText(this, "Conectado: ${d.name}", Toast.LENGTH_SHORT).show()
    }
    override fun onInputDeviceRemoved(id: Int) {}
    override fun onInputDeviceChanged(id: Int) {}
    private fun switchProfile(n: Int) {
        save()
        wasd.clear(); fingers.clear(); look = null; injector.releaseAll()
        buttons.forEach { wm.removeView(it.view) }
        buttons.clear(); selected = null
        profile = n
        prefs.edit().putInt("perfil", n).apply()
        load()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        screen = wm.maximumWindowMetrics.bounds
    }

    // Ao abrir um jogo, carrega o último perfil escolhido nele.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return
        game = pkg
        val n = prefs.getInt("jogo:$pkg", 0)
        if (n != 0 && n != profile) switchProfile(n)
    }
    override fun onInterrupt() {}
}
