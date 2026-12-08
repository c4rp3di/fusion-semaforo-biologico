package com.tuu.semaforo

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/**
 * Bunker v1: shell minimo de verificacion.
 * Sin INTERNET, sin dependencias externas, sin Compose.
 * La marca de build visible en pantalla permite verificar QUE binario corre
 * (leccion R0172 del proyecto hermano: una captura puede ser de un binario viejo).
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val marca = TextView(this)
        marca.text = getString(R.string.build_mark)
        marca.textSize = 18f
        marca.setPadding(48, 96, 48, 48)
        setContentView(marca)
    }
}
