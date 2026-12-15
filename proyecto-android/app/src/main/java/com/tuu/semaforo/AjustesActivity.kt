package com.tuu.semaforo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.tuu.semaforo.medpsy.MedPsyExplainer
import com.tuu.semaforo.medpsy.ModelInstaller
import java.io.File

/**
 * Bloque 4.2 B1 (UI): instalacion del modelo de explicacion MedPsy por SAF.
 * Sin permiso INTERNET: el usuario elige el GGUF con ACTION_OPEN_DOCUMENT;
 * la app lo copia en streaming a filesDir, comprueba la cabecera GGUF,
 * calcula SHA-256 durante la copia y borra el parcial si falla o se cancela.
 */
class AjustesActivity : Activity() {

    companion object {
        private const val REQ_GGUF = 41
    }

    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private lateinit var estado: TextView
    private lateinit var progreso: ProgressBar
    private lateinit var boton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cont = LinearLayout(this)
        cont.orientation = LinearLayout.VERTICAL
        cont.setPadding(48, 96, 48, 48)

        val titulo = TextView(this)
        titulo.text = "Ajustes — Modelo de explicación"
        titulo.textSize = 18f
        cont.addView(titulo)

        estado = TextView(this)
        estado.textSize = 13f
        cont.addView(estado)

        progreso = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progreso.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        progreso.max = 100
        cont.addView(progreso)

        boton = Button(this)
        boton.text = "Instalar modelo MedPsy…"
        boton.setOnClickListener { elegirFichero() }
        cont.addView(boton)

        setContentView(cont)
        refrescarEstado()
    }

    private fun refrescarEstado(instalando: Boolean = false, pct: Int = 0) {
        val f = File(ModelInstaller.rutaModelo(this))
        if (instalando) {
            progreso.progress = pct
            estado.text = "MedPsy-1.7B Q4_K_M (1,28 GB, verificando…) " + pct + "%"
            boton.isEnabled = false
            return
        }
        boton.isEnabled = true
        progreso.progress = 0
        if (f.exists()) {
            val mb = f.length() / (1024 * 1024)
            estado.text = "Modelo instalado: " + f.name + " (" + mb + " MB)\n" +
                "SHA-256 verificado contra " + MedPsyExplainer.SHA256_ESPERADO
        } else {
            estado.text = "Sin modelo instalado: la app funciona en Modo básico " +
                "(textos fijos, chat deshabilitado).\n" +
                "Descarga " + MedPsyExplainer.MODELO + " (1,28 GB) y selecciónalo aquí."
        }
    }

    private fun elegirFichero() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_GGUF)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_GGUF || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        Thread {
            val r = ModelInstaller.instalar(
                this, uri, MedPsyExplainer.SHA256_ESPERADO
            ) { pct ->
                hiloPrincipal.post { refrescarEstado(instalando = true, pct = pct) }
            }
            hiloPrincipal.post {
                Toast.makeText(this, r.mensaje, Toast.LENGTH_LONG).show()
                refrescarEstado()
            }
        }.start()
    }
}