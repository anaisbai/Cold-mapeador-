package com.mapeador

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        box.addView(TextView(this).apply {
            textSize = 17f
            text = "Antes: inicie o Shizuku pela depuração por Wi-Fi e toque em Autorizar.\n1. Ative o Mapeador na Acessibilidade.\n2. Abra o jogo e toque na bolinha.\n3. Adicione um botão, arraste, toque nele e aperte a tecla.\n4. Toque em JOGAR.\nPara suspender: toque duas vezes em VISÃO XY e aperte a tecla que quiser."
        })
        box.addView(Button(this).apply {
            text = "Abrir Acessibilidade"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        box.addView(Button(this).apply {
            text = "Autorizar Shizuku"
            setOnClickListener {
                if (!Shizuku.pingBinder()) Toast.makeText(context, "Inicie o Shizuku primeiro", Toast.LENGTH_LONG).show()
                else {
                    Shizuku.requestPermission(1)
                    Toast.makeText(context, "Depois desligue e ligue o Mapeador na Acessibilidade", Toast.LENGTH_LONG).show()
                }
            }
        })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
