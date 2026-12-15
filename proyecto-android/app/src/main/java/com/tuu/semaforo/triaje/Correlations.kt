package com.tuu.semaforo.triaje

/**
 * Bloque 4.1: correlaciones (logica_correlacion.md v1.1.0-final).
 * Solo existen COR-001, 002, 003, 005 y 006 (COR-004 eliminada, id NO
 * reutilizado). Toda correlacion dispara AMARILLO y nunca baja el nivel.
 */
object Correlations {

    const val UMBRAL_CALIDAD_FOTO = 0.70f

    val IDS: List<String> = listOf("COR-001", "COR-002", "COR-003", "COR-005", "COR-006")

    data class Conjunto(
        val resultados: List<CorrelacionResultado>,
        val noEvaluables: List<CorrelacionNoEvaluable>
    )

    fun evaluar(d: DatosPaciente): Conjunto {
        val res = mutableListOf<CorrelacionResultado>()
        val noEv = mutableListOf<CorrelacionNoEvaluable>()

        fun vars(vararg p: Pair<String, Any?>): Map<String, String> =
            p.associate { (k, v) -> k to (v?.toString() ?: "null") }

        fun regla(id: String, evaluada: Boolean, disparada: Boolean,
                  varsUsadas: Map<String, String>, etiqueta: String? = null,
                  accionUi: String? = null): CorrelacionResultado =
            CorrelacionResultado(
                id, evaluada, disparada,
                if (disparada) "AMARILLO" else null,
                if (disparada) etiqueta else null,
                varsUsadas, accionUi)

        // COR-001 Fatiga severa: vfc < 50 && sueno < 6
        if (d.visionVfc == null || d.suenoHoras == null) {
            noEv.add(CorrelacionNoEvaluable("COR-001", "dato_faltante"))
            res.add(regla("COR-001", false, false,
                vars("vision_vfc" to d.visionVfc, "sueno_horas" to d.suenoHoras)))
        } else {
            val dispara = d.visionVfc < 50f && d.suenoHoras < 6f
            res.add(regla("COR-001", true, dispara,
                vars("vision_vfc" to d.visionVfc, "sueno_horas" to d.suenoHoras),
                "Fatiga severa"))
        }

        // COR-002 Estres cardiovascular: PAS > 140 && jitter > 3.0 (AMARILLO, no ROJO)
        if (d.tensionSistolica == null || d.vozJitter == null) {
            noEv.add(CorrelacionNoEvaluable("COR-002", "dato_faltante"))
            res.add(regla("COR-002", false, false,
                vars("tension_sistolica" to d.tensionSistolica, "voz_jitter" to d.vozJitter)))
        } else {
            val dispara = d.tensionSistolica > 140 && d.vozJitter > 3.0f
            res.add(regla("COR-002", true, dispara,
                vars("tension_sistolica" to d.tensionSistolica, "voz_jitter" to d.vozJitter),
                "Estrés cardiovascular"))
        }

        // COR-003 Irritacion respiratoria: tos seca && shimmer > 5.0
        if (d.tosTipo == null || d.vozShimmer == null) {
            noEv.add(CorrelacionNoEvaluable("COR-003", "dato_faltante"))
            res.add(regla("COR-003", false, false,
                vars("tos_tipo" to d.tosTipo, "voz_shimmer" to d.vozShimmer)))
        } else {
            val dispara = d.tosTipo == "seca" && d.vozShimmer > 5.0f
            res.add(regla("COR-003", true, dispara,
                vars("tos_tipo" to d.tosTipo, "voz_shimmer" to d.vozShimmer),
                "Irritación respiratoria"))
        }

        // COR-005 Lesion cutanea a valorar (tres ramas del addendum)
        if (d.pielRiesgoMaligno == null || d.pielCalidadFoto == null) {
            noEv.add(CorrelacionNoEvaluable("COR-005", "dato_piel_faltante"))
            res.add(regla("COR-005", false, false,
                vars("piel_riesgo_maligno" to d.pielRiesgoMaligno,
                     "piel_calidad_foto" to d.pielCalidadFoto)))
        } else if (d.pielCalidadFoto < UMBRAL_CALIDAD_FOTO) {
            val motivo = if (d.pielRiesgoMaligno > 0.7f)
                "foto_baja_calidad_riesgo_alto_no_descartado" else "foto_baja_calidad"
            noEv.add(CorrelacionNoEvaluable("COR-005", motivo))
            res.add(regla("COR-005", false, false,
                vars("piel_riesgo_maligno" to d.pielRiesgoMaligno,
                     "piel_calidad_foto" to d.pielCalidadFoto),
                null, "REPETIR_FOTO"))
        } else {
            val dispara = d.pielRiesgoMaligno > 0.7f
            res.add(regla("COR-005", true, dispara,
                vars("piel_riesgo_maligno" to d.pielRiesgoMaligno,
                     "piel_calidad_foto" to d.pielCalidadFoto),
                "Lesión cutánea a valorar por dermatología"))
        }

        // COR-006 Ictericia ocular
        if (d.ojosIctericia == null) {
            noEv.add(CorrelacionNoEvaluable("COR-006", "dato_faltante"))
            res.add(regla("COR-006", false, false, vars("ojos_ictericia" to null)))
        } else {
            val dispara = d.ojosIctericia == true
            res.add(regla("COR-006", true, dispara,
                vars("ojos_ictericia" to d.ojosIctericia),
                "Posible ictericia a valorar"))
        }

        return Conjunto(res, noEv)
    }
}
