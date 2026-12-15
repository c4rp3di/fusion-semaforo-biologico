package com.tuu.semaforo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.ArrayList

/**
 * Shell de verificacion + puerta de entrada del servicio de percepcion.
 * Solicita SOLO CAMERA y RECORD_AUDIO (mas notificaciones en API 33+).
 * Cero INTERNET. Bloque 3.5: menu de modulos satelite (Ojo Clinico).
 */
class MainActivity : Activity() {

    private lateinit var estado: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val marca = TextView(this)
        marca.text = getString(R.string.build_mark) + "\n" +
            "Percepcion: solicitando permisos..."
        marca.textSize = 16f

        val cont = LinearLayout(this)
        cont.orientation = LinearLayout.VERTICAL
        cont.setPadding(48, 96, 48, 48)
        cont.addView(marca)

        // Bloque 3.5, menu de escaneres satelite
        val btnOjo = Button(this)
        btnOjo.text = "Ojo Clínico: escáner visual"
        btnOjo.setOnClickListener {
            startActivity(Intent(this, VisionScannerActivity::class.java))
        }
        cont.addView(btnOjo)

        // Bloque 3.5, modulo 3.2: Oido Clinico (tos y deglucion)
        val btnOido = Button(this)
        btnOido.text = "Oído Clínico: tos y deglución"
        btnOido.setOnClickListener {
            startActivity(Intent(this, AudioClinicoActivity::class.java))
        }
        cont.addView(btnOido)

        // Bloque 3.5, modulo 3.3: Importador Clinico (OCR)
        val btnOCR = Button(this)
        btnOCR.text = "Importador Clínico: OCR de tensiómetro"
        btnOCR.setOnClickListener {
            startActivity(Intent(this, ImportadorOCRActivity::class.java))
        }
        cont.addView(btnOCR)

        // Bloque 4.2 B1: instalacion del modelo de explicacion (MedPsy)
        val btnAjustes = Button(this)
        btnAjustes.text = "Ajustes: modelo de explicación"
        btnAjustes.setOnClickListener {
            startActivity(Intent(this, AjustesActivity::class.java))
        }
        cont.addView(btnAjustes)

        estado = marca
        setContentView(cont)

        // Si los permisos ya estan concedidos (aperturas posteriores),
        // armar el servicio aqui mismo: no depender del callback,
        // que en algunos fabricantes no se re-dispara.
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED) {
            estado.text = getString(R.string.build_mark) +
                "\nSensores armados: servicio de percepcion iniciado."
            startForegroundService(Intent(this, PercepcionService::class.java))
        }

        val permisos = ArrayList<String>()
        permisos.add(Manifest.permission.RECORD_AUDIO)
        permisos.add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) {
            permisos.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPermissions(permisos.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permisos: Array<out String>, resultados: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permisos, resultados)
        val idxMic = permisos.indexOf(Manifest.permission.RECORD_AUDIO)
        val idxCam = permisos.indexOf(Manifest.permission.CAMERA)
        val micOk = idxMic >= 0 && idxMic < resultados.size &&
            resultados[idxMic] == PackageManager.PERMISSION_GRANTED
        val camOk = idxCam >= 0 && idxCam < resultados.size &&
            resultados[idxCam] == PackageManager.PERMISSION_GRANTED
        if (micOk && camOk) {
            estado.text = getString(R.string.build_mark) +
                "\nSensores armados: servicio de percepcion iniciado."
            val i = Intent(this, PercepcionService::class.java)
            startForegroundService(i)
        } else {
            estado.text = getString(R.string.build_mark) +
                "\nSin permisos de sensores no hay percepcion."
        }
    }
}
