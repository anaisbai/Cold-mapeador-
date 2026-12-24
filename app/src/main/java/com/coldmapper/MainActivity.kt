package com.coldmapper

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cold_mapper", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF101820.toInt())
        }
        fun label(value: String, size: Float = 16f) = TextView(this).apply {
            text = value; textSize = size; setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 10, 0, 10)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value; setOnClickListener { action() }
        }

        root.addView(label("COLD MAPEADOR", 24f))
        root.addView(label("Configuração inicial • Android 8+"))
        root.addView(label("Perfil ativo: Padrão"))
        root.addView(button("Ativar mapeamento (Acessibilidade)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("Permitir bolinha flutuante") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                startService(Intent(this, FloatingMenuService::class.java))
            }
        })
        root.addView(label("Sensibilidade do ponteiro (ajuste do app)"))
        val current = prefs.getInt("sensitivity", 50)
        val valueLabel = label("$current / 100")
        root.addView(valueLabel)
        root.addView(SeekBar(this).apply {
            max = 100; progress = current
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueLabel.text = "$progress / 100"
                    if (fromUser) prefs.edit().putInt("sensitivity", progress).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        root.addView(label("Teclas iniciais: W/A/S/D, Espaço e botão primário do mouse."))
        root.addView(label("Limitação: esta versão envia toques pontuais. Não implementa ainda joystick contínuo, controle universal da câmera, DPI físico, macros ou perfis automáticos."))
        root.addView(label("Conecte teclado/mouse por OTG ou Bluetooth nas configurações do Android."))
        root.addView(button("Abrir configurações de Bluetooth") {
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
        })
        root.addView(label("Use somente em jogos que permitam esse tipo de controle.", 13f))
        setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}
