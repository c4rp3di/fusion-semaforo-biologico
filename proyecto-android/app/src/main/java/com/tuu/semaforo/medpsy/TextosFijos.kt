package com.tuu.semaforo.medpsy

/**
 * Bloque 4.2 B4: textos fijos. SIEMPRE se muestran antes que MedPsy; si el
 * LLM falla o su salida se rechaza, quedan solos (fallback determinista).
 */
object TextosFijos {

    const val ROJO = "⚠️ URGENTE: Llama al 112 o acude a urgencias ahora. No esperes. Si empeoran los síntomas, avisa a alguien cercano."
    const val AMARILLO = "Atención: hay señales que conviene vigilar. Sigue las indicaciones específicas y consulta con un profesional sanitario si empeora o tienes dudas."
    const val VERDE = "No se detectaron señales de alerta con los datos disponibles. Mantén hábitos saludables y sigue monitorizando."
    const val INDETERMINADO = "No hay suficientes datos para valorar tu estado con seguridad. Completa las mediciones que faltan para obtener una valoración."
    const val ABSTENCION_MENOR = "Esta herramienta está diseñada para adultos (≥18 años). Para menores, consulta con un pediatra."

    const val BANNER_SIN_MODELO = "Modo básico: sin modelo de explicación"
    const val CHAT_SIN_MODELO = "Instala el modelo en Ajustes"
    const val DISCLAIMER = "Esta información no sustituye a un profesional sanitario."

    fun texto(nivelAlerta: String): String = when (nivelAlerta) {
        "ROJO" -> ROJO
        "AMARILLO" -> AMARILLO
        "VERDE" -> VERDE
        "INDETERMINADO" -> INDETERMINADO
        "ABSTENCION_MENOR" -> ABSTENCION_MENOR
        else -> INDETERMINADO
    }
}