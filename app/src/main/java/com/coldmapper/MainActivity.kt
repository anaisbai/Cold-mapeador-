package com.coldmapper

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.view.View
import android.view.MotionEvent
import android.view.InputDevice
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var profileName: EditText
    private lateinit var packageInput: EditText
    private lateinit var sensitivityLabel: TextView
    private lateinit var profileSensitivitySeekBar: SeekBar
    private lateinit var mouseSensitivitySeekBar: SeekBar
    private var sensitivity = 50
    private var invertX = false
    private var invertY = false
    private val macroRecorder = MacroRecorder()
    private val customMappings = GameProfile.defaultKeys().toMutableMap()
    private var comboCtrl = false
    private var comboAlt = false
    private var comboShift = false
    private var mouseSensitivityValue = 100
    private var mouseCurveValue = "Suave"
    private var movementMode = "WASD"
    private lateinit var movementModeLabel: TextView
    private var mouseMotionLabel: TextView? = null
    private lateinit var curveInput: EditText
    private lateinit var triggerInput: EditText
    private lateinit var visualEditor: MappingEditorView
    private lateinit var xBox: CheckBox
    private lateinit var yBox: CheckBox
    private lateinit var ctrlBox: CheckBox
    private lateinit var altBox: CheckBox
    private lateinit var shiftBox: CheckBox

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            val buttonNames = mutableListOf<String>()
            if (event.buttonState and MotionEvent.BUTTON_PRIMARY != 0) buttonNames += "M1 pressionado"
            if (event.buttonState and MotionEvent.BUTTON_SECONDARY != 0) buttonNames += "M2 pressionado"
            if (event.buttonState and MotionEvent.BUTTON_TERTIARY != 0) buttonNames += "M3 pressionado"

            if (event.action == MotionEvent.ACTION_HOVER_MOVE || event.action == MotionEvent.ACTION_MOVE) {
                val rawX = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X)
                val rawY = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y)
                val currentCurve = curveInput.text.toString().ifBlank { mouseCurveValue }
                val effectiveSensitivity = (sensitivity * 2 * mouseSensitivityValue / 100).coerceIn(0, 200)
                val processed = MouseMotionProcessor.apply(
                    rawX, rawY, effectiveSensitivity, invertX, invertY, currentCurve
                )
                val buttons = if (buttonNames.isEmpty()) "nenhum botão" else buttonNames.joinToString()
                mouseMotionLabel?.text = "Mouse: X %.2f / Y %.2f • %s".format(processed.first, processed.second, buttons)
            } else if (event.action == MotionEvent.ACTION_BUTTON_PRESS ||
                event.action == MotionEvent.ACTION_BUTTON_RELEASE ||
                event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP) {
                val changedButton = when (event.actionButton) {
                    MotionEvent.BUTTON_PRIMARY -> "M1"
                    MotionEvent.BUTTON_SECONDARY -> "M2"
                    MotionEvent.BUTTON_TERTIARY -> "M3"
                    else -> "botão"
                }
                val state = if (event.action == MotionEvent.ACTION_BUTTON_RELEASE || event.action == MotionEvent.ACTION_UP) "solto" else "pressionado"
                mouseMotionLabel?.text = "$changedButton $state (teste local do mouse)"
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }
    private fun applyProfileToEditor(p: GameProfile) {
        profileName.setText(p.name)
        packageInput.setText(p.packageName)
        sensitivity = p.sensitivity.coerceIn(0, 100)
        invertX = p.invertX
        invertY = p.invertY
        sensitivityLabel.text = "Sensibilidade: $sensitivity / 100"
        profileSensitivitySeekBar.progress = sensitivity
        mouseSensitivityValue = p.mouseGain.coerceIn(0, 200)
        mouseSensitivitySeekBar.progress = mouseSensitivityValue
        xBox.isChecked = invertX
        yBox.isChecked = invertY
        curveInput.setText(p.curve)
        mouseCurveValue = p.curve
        customMappings.clear()
        customMappings.putAll(p.keyPoints)
        visualEditor.setMappings(customMappings)
        triggerInput.setText(p.macroTrigger.toString())
        comboCtrl = p.comboCtrl
        comboAlt = p.comboAlt
        comboShift = p.comboShift
        ctrlBox.isChecked = comboCtrl
        altBox.isChecked = comboAlt
        shiftBox.isChecked = comboShift
        macroRecorder.replace(p.macroSteps)
    }

    private fun mapStatusMessage(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 28)
            setBackgroundColor(0xFF101820.toInt())
        }
        fun label(value: String, size: Float = 15f) = TextView(this).apply {
            text = value; textSize = size; setTextColor(0xFFFFFFFF.toInt()); setPadding(0, 9, 0, 6)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value; setOnClickListener { action() }
        }
        fun edit(hintText: String, value: String = "") = EditText(this).apply {
            hint = hintText; setSingleLine(true); setText(value); setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFB0BEC5.toInt())
        }
        root.addView(label("COLD MAPEADOR", 25f))
        root.addView(label("Perfis por jogo • Teclado e mouse"))
        root.addView(button("Ativar serviço de mapeamento") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("Permitir bolinha flutuante") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${this.packageName}")))
            } else startService(Intent(this, FloatingMenuService::class.java))
        })
        root.addView(label("Criar / editar perfil"))
        profileName = edit("Nome do jogo ou perfil")
        packageInput = edit("Pacote do jogo (ex.: com.exemplo.jogo)")
        root.addView(profileName); root.addView(packageInput)
        root.addView(button("Escolher jogo instalado") {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val games = packageManager.queryIntentActivities(launcher, 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
            if (games.isEmpty()) {
                mapStatusMessage("Nenhum aplicativo com tela inicial foi encontrado.")
            } else {
                val labels = games.map { "${it.loadLabel(packageManager)}  •  ${it.activityInfo.packageName}" }.toTypedArray()
                android.app.AlertDialog.Builder(this)
                    .setTitle("Escolha o jogo ou aplicativo")
                    .setItems(labels) { _, which ->
                        val chosen = games[which]
                        val pkg = chosen.activityInfo.packageName
                        packageInput.setText(pkg)
                        profileName.setText(chosen.loadLabel(packageManager).toString())
                        val saved = ProfileStore.all(this).firstOrNull { it.packageName == pkg }
                        val selectedProfile = saved ?: GameProfile(chosen.loadLabel(packageManager).toString(), pkg).also { ProfileStore.save(this, it) }
                        ProfileStore.setActive(this, pkg)
                        applyProfileToEditor(selectedProfile)
                    }.setNegativeButton("Cancelar", null).show()
            }
        })
        movementModeLabel = label("Movimento: $movementMode")
        root.addView(movementModeLabel)
        root.addView(button("Modo de movimento: WASD / JOYSTICK") {
            android.app.AlertDialog.Builder(this)
                .setTitle("Escolher controle de movimento")
                .setItems(arrayOf("WASD (teclas)", "Joystick virtual")) { _, which ->
                    movementMode = if (which == 1) "JOYSTICK" else "WASD"
                    movementModeLabel.text = "Movimento: $movementMode"
                }.show()
        })
        root.addView(button("Remover jogo selecionado") {
            val pkg = packageInput.text.toString().trim()
            if (pkg.isBlank()) mapStatusMessage("Nenhum jogo selecionado.")
            else {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Remover perfil?")
                    .setMessage("O perfil salvo deste jogo será removido.")
                    .setPositiveButton("Remover") { _, _ ->
                        ProfileStore.remove(this, pkg)
                        packageInput.setText("")
                        profileName.setText("")
                        movementMode = "WASD"
                        movementModeLabel.text = "Movimento: WASD"
                        mapStatusMessage("Perfil removido.")
                    }.setNegativeButton("Cancelar", null).show()
            }
        })
        root.addView(button("Abrir jogo selecionado") {
            val pkg = packageInput.text.toString().trim()
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch == null) {
                mapStatusMessage("Escolha primeiro um jogo instalado.")
            } else if (!Settings.canDrawOverlays(this)) {
                mapStatusMessage("Permita a bolinha flutuante e depois toque em Abrir jogo novamente.")
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${this.packageName}")))
            } else {
                ProfileStore.setActive(this, pkg)
                val prefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
                prefs.edit().putBoolean("cursor_visible", true).apply()
                runCatching {
                    stopService(Intent(this, FloatingMenuService::class.java))
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, FloatingMenuService::class.java)) else startService(Intent(this, FloatingMenuService::class.java))
                }.onFailure {
                    mapStatusMessage("Não foi possível iniciar a bolinha. Abra o app novamente e tente.")
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
            }
        })
        root.addView(button("Carregar perfil pelo pacote") {
            val p = ProfileStore.all(this).firstOrNull { it.packageName == packageInput.text.toString().trim() }
            if (p != null) {
                applyProfileToEditor(p)
            }
        })
        root.addView(label("Sensibilidade configurada no perfil"))
        sensitivityLabel = label("Sensibilidade: $sensitivity / 100")
        root.addView(sensitivityLabel)
        profileSensitivitySeekBar = SeekBar(this).apply {
            max = 100; progress = sensitivity
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    sensitivity = progress; sensitivityLabel.text = "Sensibilidade: $progress / 100"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(profileSensitivitySeekBar)
        xBox = CheckBox(this).apply { text = "Inverter eixo X"; setTextColor(-1); setOnCheckedChangeListener { _, checked -> invertX = checked } }
        yBox = CheckBox(this).apply { text = "Inverter eixo Y"; setTextColor(-1); setOnCheckedChangeListener { _, checked -> invertY = checked } }
        root.addView(xBox); root.addView(yBox)
        root.addView(label("Curva de resposta (configuração salva no perfil)"))
        curveInput = edit("Suave, Linear ou Precisa", "Suave")
        root.addView(curveInput)
        curveInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) mouseCurveValue = curveInput.text.toString().ifBlank { "Suave" }
        }
        root.addView(label("Mapeamento personalizado"))
        val keyCodeInput = edit("Código da tecla Android (ex.: 29 para A)", "29")
        val mapXInput = edit("Posição X de 0 a 100", "50")
        val mapYInput = edit("Posição Y de 0 a 100", "50")
        root.addView(keyCodeInput); root.addView(mapXInput); root.addView(mapYInput)
        val mapStatus = label("Mapeamentos: " + customMappings.size)
        root.addView(button("Adicionar / substituir mapeamento") {
            val code = keyCodeInput.text.toString().toIntOrNull()
            val x = mapXInput.text.toString().toIntOrNull()
            val y = mapYInput.text.toString().toIntOrNull()
            if (code != null && x != null && y != null) {
                customMappings[code] = (x.coerceIn(0, 100) / 100f) to (y.coerceIn(0, 100) / 100f)
                mapStatus.text = "Mapeamentos: " + customMappings.size
            } else mapStatus.text = "Informe código da tecla, X e Y."
        })
        root.addView(mapStatus)
        root.addView(label("Editor visual: arraste os marcadores"))
        val recordMacroFromEditor = CheckBox(this).apply {
            text = "Registrar toques feitos no editor como passos da macro"
            setTextColor(-1)
        }
        root.addView(recordMacroFromEditor)
        visualEditor = MappingEditorView(this, customMappings, { changed ->
            customMappings.clear()
            customMappings.putAll(changed)
            mapStatus.text = "Mapeamentos: " + customMappings.size
        }) { x, y ->
            if (recordMacroFromEditor.isChecked) {
                macroRecorder.addTap(x, y)
                mapStatus.text = "Macro capturada: " + macroRecorder.snapshot().size + " passos"
            }
        }
        root.addView(visualEditor, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 430
        ))
        root.addView(button("Editar HUD do jogo selecionado") {
            val pkg = packageInput.text.toString().trim()
            if (pkg.isBlank()) {
                mapStatus.text = "Escolha um jogo e salve o perfil antes de editar o HUD."
            } else {
                startActivity(Intent(this, HudEditorActivity::class.java).putExtra("game_package", pkg))
            }
        })
        root.addView(label("Mouse e câmera"))
        root.addView(label("O Android não entrega movimento relativo do mouse ao serviço de acessibilidade em todos os jogos. Sensibilidade, curva e inversão ficam configuradas no perfil, mas o controle de câmera exige suporte do sistema/jogo.", 13f))
        mouseSensitivitySeekBar = SeekBar(this).apply {
            max = 200; progress = mouseSensitivityValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { mouseSensitivityValue = progress }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(label("Multiplicador de movimento do mouse (pré-configuração)"))
        root.addView(mouseSensitivitySeekBar)
        mouseMotionLabel = label("Movimento do mouse: aguardando dispositivo")
        root.addView(mouseMotionLabel)
        root.addView(label("Teste M1/M2: os botões são identificados nesta tela. O Android não permite encaminhá-los universalmente para jogos de terceiros."))
        root.addView(label("Velocidade do ponteiro do Android (não altera o DPI físico)"))
        val pointerSpeed = SeekBar(this).apply {
            max = 14
            progress = (runCatching { Settings.System.getInt(contentResolver, "pointer_speed", 0) }.getOrDefault(0) + 7).coerceIn(0, 14)
        }
        root.addView(pointerSpeed)
        root.addView(button("Aplicar velocidade do ponteiro do Android") {
            if (!Settings.System.canWrite(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + packageName)))
            } else {
                val speed = pointerSpeed.progress - 7
                val saved = runCatching { Settings.System.putInt(contentResolver, "pointer_speed", speed) }.getOrDefault(false)
                mapStatus.text = if (saved) "Velocidade do ponteiro aplicada: " + speed else "O sistema não permitiu alterar a velocidade."
            }
        })
        root.addView(label("O DPI físico continua sendo ajustado no próprio mouse quando ele oferece essa opção.", 13f))
        root.addView(label("Bolinha flutuante (não oculta o cursor do sistema)"))
        val cursorPrefs = getSharedPreferences("cold_mapper_ui", MODE_PRIVATE)
        val cursorSize = SeekBar(this).apply { max = 80; progress = (cursorPrefs.getInt("cursor_size", 56) - 32).coerceIn(0, 80) }
        val cursorOpacity = SeekBar(this).apply { max = 100; progress = cursorPrefs.getInt("cursor_opacity", 85).coerceIn(0, 100) }
        val cursorVisible = CheckBox(this).apply {
            text = "Mostrar bolinha"
            isChecked = cursorPrefs.getBoolean("cursor_visible", true)
            setTextColor(-1)
        }
        root.addView(label("Tamanho da bolinha")); root.addView(cursorSize)
        root.addView(label("Opacidade")); root.addView(cursorOpacity); root.addView(cursorVisible)
        root.addView(button("Aplicar aparência da bolinha") {
            getSharedPreferences("cold_mapper_ui", MODE_PRIVATE).edit()
                .putInt("cursor_size", 32 + cursorSize.progress)
                .putInt("cursor_opacity", cursorOpacity.progress)
                .putBoolean("cursor_visible", cursorVisible.isChecked).apply()
            if (Settings.canDrawOverlays(this)) {
                stopService(Intent(this, FloatingMenuService::class.java))
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, FloatingMenuService::class.java)) else startService(Intent(this, FloatingMenuService::class.java))
            }
        })
        root.addView(label("Combinação para executar macro"))
        triggerInput = edit("Código da tecla de ativação (F8 =  B0)", android.view.KeyEvent.KEYCODE_F8.toString())
        ctrlBox = CheckBox(this).apply { text = "Exigir Ctrl"; setTextColor(-1); setOnCheckedChangeListener { _, v -> comboCtrl = v } }
        altBox = CheckBox(this).apply { text = "Exigir Alt"; setTextColor(-1); setOnCheckedChangeListener { _, v -> comboAlt = v } }
        shiftBox = CheckBox(this).apply { text = "Exigir Shift"; setTextColor(-1); setOnCheckedChangeListener { _, v -> comboShift = v } }
        root.addView(triggerInput); root.addView(ctrlBox); root.addView(altBox); root.addView(shiftBox)
        root.addView(label("Macro: adicione toques por posição percentual da tela"))
        val macroX = edit("X de 0 a 100", "50")
        val macroY = edit("Y de 0 a 100", "50")
        val macroDelay = edit("Intervalo após este toque em ms", "120")
        root.addView(macroX); root.addView(macroY); root.addView(macroDelay)
        val macroCount = label("Passos gravados: 0")
        root.addView(button("Adicionar toque à macro") {
            val x = macroX.text.toString().toIntOrNull() ?: 50
            val y = macroY.text.toString().toIntOrNull() ?: 50
            val delay = macroDelay.text.toString().toLongOrNull() ?: 120L
            macroRecorder.addTap(x, y, delay)
            macroCount.text = "Passos gravados: ${macroRecorder.snapshot().size}"
        })
        root.addView(macroCount)
        root.addView(button("Limpar macro") { macroRecorder.clear(); macroCount.text = "Passos gravados: 0" })
        root.addView(button("Salvar perfil") {
            val pkg = packageInput.text.toString().trim()
            if (pkg.isNotEmpty()) {
                val p = GameProfile(
                    profileName.text.toString().ifBlank { pkg }, pkg, sensitivity, invertX, invertY,
                    curveInput.text.toString().ifBlank { "Suave" }, customMappings.toMap(),
                    triggerInput.text.toString().toIntOrNull() ?: android.view.KeyEvent.KEYCODE_F8,
                    macroRecorder.snapshot(), comboCtrl, comboAlt, comboShift,
                    mouseGain = mouseSensitivityValue, movementMode = movementMode,
                    hudControls = ProfileStore.all(this).firstOrNull { it.packageName == pkg }?.hudControls ?: GameProfile.defaultHud()
                )
                ProfileStore.save(this, p)
                macroCount.text = "Perfil salvo: ${p.name}"
            } else macroCount.text = "Informe o pacote do jogo para salvar."
        })
        root.addView(label("Perfis salvos"))
        ProfileStore.all(this).forEach { p ->
            root.addView(button("Ativar: ${p.name}") {
                ProfileStore.setActive(this, p.packageName)
                profileName.setText(p.name); packageInput.setText(p.packageName)
                applyProfileToEditor(p)
            })
        }
        root.addView(button("Abrir jogo do perfil") {
            val pkg = packageInput.text.toString().trim().ifBlank { ProfileStore.active(this).packageName }
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) startActivity(launch) else macroCount.text = "Jogo não encontrado. Confira o pacote."
        })
        root.addView(button("Configurações de Bluetooth") {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        })
        root.addView(label("Conecte teclado/mouse por OTG ou pareie por Bluetooth nas configurações do Android."))
        root.addView(label("Limites do Android: sensibilidade/inversão são salvas no perfil, mas não alteram o DPI físico nem interceptam o movimento relativo do mouse em qualquer jogo. Macros enviam toques por Acessibilidade; teste apenas em jogos que permitam automação.", 13f))
        val savedProfile = ProfileStore.active(this)
        if (savedProfile.packageName.isNotBlank()) applyProfileToEditor(savedProfile)
                val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}
