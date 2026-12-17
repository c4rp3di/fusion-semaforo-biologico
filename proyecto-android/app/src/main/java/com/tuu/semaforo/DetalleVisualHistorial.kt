package com.tuu.semaforo

/**
 * Texto descriptivo para mostrar/exportar eventos de cámara.
 * No incluye inferencias y no convierte la observación en una medida clínica.
 */
object DetalleVisualHistorial {
    fun formatear(zona: String?, estado: String?): String {
        val zonaLegible = when (zona) {
            "piel" -> "Piel"
            "una" -> "Uña"
            "ojo" -> "Ojo"
            "boca" -> "Boca"
            else -> "Zona no identificada"
        }
        // El contrato visual actual siempre se abstiene. No reflejar etiquetas
        // antiguas o desconocidas como si fueran un diagnóstico confirmado.
        val estadoSeguro = if (estado == ObservacionVisual.ESTADO_NO_EVALUABLE) {
            ObservacionVisual.ESTADO_NO_EVALUABLE
        } else {
            ObservacionVisual.ESTADO_NO_EVALUABLE
        }
        return "Zona: $zonaLegible · $estadoSeguro. No indica normalidad ni ausencia de lesión; la fotografía no se conserva."
    }
    
    fun mensajeCapturaGuardada(): String =
        "Registro guardado · NO_EVALUABLE. La estimación de calidad no está calibrada y no indica normalidad ni ausencia de lesión. La fotografía se ha descartado y el semáforo no cambia."

}
