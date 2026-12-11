package com.tuu.semaforo

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Bloque 3.5, modulo 3.2: "Oido Clinico".
 * Escaneo acustico SOBRE DEMANDA: graba 3 s (tos) o 5 s (deglucion) con el
 * AudioCapturer del core (solo reutilizado, sin modificarlo), envia el PCM
 * al DSP nativo (espectrograma de Mel + clasificador v0) y guarda el JSON
 * de contrato en el Buzon Central cifrado. El audio vive en RAM y muere al
 * salir; nada persiste salvo el JSON cifrado de la tabla Eventos.
 */
class AudioClinicoActivity : Activity() {

    private lateinit var resultado: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Se necesita permiso de microfono", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val ui = LinearLayout(this)
        ui.orientation = LinearLayout.VERTICAL
        ui.setPadding(24, 48, 24, 24)

        val btnTos = Button(this)
        btnTos.text = "Analizar tos (3 s)"
        btnTos.setOnClickListener { analizar(3000, 0) }
        ui.addView(btnTos)

        val btnDeglucion = Button(this)
        btnDeglucion.text = "Analizar deglución (5 s)"
        btnDeglucion.setOnClickListener { analizar(5000, 1) }
        ui.addView(btnDeglucion)

        resultado = TextView(this)
        resultado.text = "Pulsa un botón y realiza la maniobra."
        resultado.textSize = 13f
        ui.addView(resultado)

        setContentView(ui)
    }

    private fun analizar(milis: Int, tipo: Int) {
        val tipoTxt = if (tipo == 0) "tos" else "deglución"
        resultado.text = "Grabando $tipoTxt..."
        Thread {
            val pcm = AudioCapturer.grabar(applicationContext, milis)
            if (pcm == null) {
                runOnUiThread { resultado.text = "Captura no disponible" }
                return@Thread
            }
            val json = try {
                NativeIA.analizarAudioClinico(pcm, tipo)
            } catch (e: Throwable) {
                "{\"modulo\":\"audio_clinico\",\"tipo\":\"$tipoTxt\",\"clasificacion\":\"error_dsp\",\"probabilidad\":0}"
            }
            BuzonCentral.insertar(applicationContext, json)
            runOnUiThread { resultado.text = json }
        }.start()
    }
}
