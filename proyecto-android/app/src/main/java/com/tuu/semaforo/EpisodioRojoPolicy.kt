package com.tuu.semaforo

/** Política pura del ciclo de vida ROJO. No decide ni modifica el nivel clínico. */
internal object EpisodioRojoPolicy {
    const val TIPO_ACUSE_LECTURA = "LECTURA"
    const val CERRADO_POR_REEVALUACION = "REEVALUACION"
    const val CERRADO_POR_FALLBACK = "FALLBACK_24H"
    const val MOTIVO_REEVALUACION = "REEVALUACION_NO_ROJA"
    const val MOTIVO_FALLBACK = "FALLBACK_24H_TRAS_ACUSE"
    const val VENTANA_FALLBACK_MS = 86_400_000L

    data class DecisionCierre(val cerradoPor: String, val motivo: String)

    /**
     * REEVALUACION tiene prioridad si coincide temporalmente con el fallback.
     * Sin acuse no se cierra automáticamente.
     */
    fun decidirCierre(
        nivel: String,
        evaluacionValida: Boolean,
        acuseMs: Long?,
        ahoraMs: Long
    ): DecisionCierre? {
        if (acuseMs == null) return null
        if (evaluacionValida && nivel in setOf("VERDE", "AMARILLO")) {
            return DecisionCierre(CERRADO_POR_REEVALUACION, MOTIVO_REEVALUACION)
        }
        if (ahoraMs - acuseMs >= VENTANA_FALLBACK_MS) {
            return DecisionCierre(CERRADO_POR_FALLBACK, MOTIVO_FALLBACK)
        }
        return null
    }
}
