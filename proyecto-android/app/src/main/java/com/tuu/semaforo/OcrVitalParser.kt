package com.tuu.semaforo

/**
 * Parser OCR puro para lecturas provisionales de tensiómetros.
 *
 * No valida rangos clínicos ni decide alertas: la lectura debe revisarse
 * y confirmarse manualmente; Sanitizador y motor mantienen sus reglas.
 * Conserva el reconocimiento inicial por regex para evitar cambios de contrato.
 */
internal data class OcrLecturaVitales(
    val sistolica: Int?,
    val diastolica: Int?,
    val pulso: Int?
) {
    val contieneLectura: Boolean
        get() = sistolica != null || diastolica != null || pulso != null
}

internal object OcrVitalParser {
    private val tensionRegex = Regex("(\\d{2,3})\\s*/\\s*(\\d{2,3})")
    private val pulsoRegex = Regex("(\\d{2,3})\\s*(?:ppm|lpm)", RegexOption.IGNORE_CASE)

    fun parsear(texto: String): OcrLecturaVitales {
        val tension = tensionRegex.find(texto)
        val pulso = pulsoRegex.find(texto)
        return OcrLecturaVitales(
            sistolica = tension?.groupValues?.getOrNull(1)?.toIntOrNull(),
            diastolica = tension?.groupValues?.getOrNull(2)?.toIntOrNull(),
            pulso = pulso?.groupValues?.getOrNull(1)?.toIntOrNull()
        )
    }
}
