package com.tuu.semaforo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import java.util.ArrayList

/**
 * Shell de verificacion + puerta de entrada del servicio de percepcion.
 * Solicita SOLO CAMERA y RECORD_AUDIO (mas notificaciones en API 33+).
 * Cero INTERNET.
 */
class MainActivity : Activity() {

    private lateinit var estado: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val marca = TextView(this)
        marca.text = getString(R.string.build_mark) + "\n" +
            "Percepcion: solicitando permisos..."
        marca.textSize = 16f
        marca.setPadding(48, 96, 48, 48)
        setContentView(marca)
        estado = marca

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
