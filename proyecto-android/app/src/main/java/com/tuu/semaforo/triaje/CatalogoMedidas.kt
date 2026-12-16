package com.tuu.semaforo.triaje

/**
 * Política ejecutable del contrato de datos 1.3.0 (triaje_rules.json).
 * Las variables no incluidas se rechazan por defecto: no hay TTL implícito.
 */
data class PoliticaMedida(
    val ttlMs: Long?,
    val procedencias: Set<Procedencia>,
    val trendOnly: Boolean = false,
    val persistente: Boolean = false
)

object CatalogoMedidas {
    const val HORA = 3_600_000L
    const val DIA = 86_400_000L

    private val manual = setOf(Procedencia.MANUAL)
    private val vital = setOf(Procedencia.MANUAL, Procedencia.DISPOSITIVO_BLE, Procedencia.DISPOSITIVO_OCR)
    private val sensor = setOf(Procedencia.SENSOR_MOVIL)

    private fun p(ttl: Long, sources: Set<Procedencia> = sensor) =
        PoliticaMedida(ttl, sources)
    private fun persistent() = PoliticaMedida(null, manual, persistente = true)

    val todas: Map<String, PoliticaMedida> = buildMap {
        // G1: síntomas agudos y estado
        listOf(
            "sintoma_dolor_toracico", "sintoma_asimetria_facial",
            "sintoma_debilidad_brazo", "sintoma_dificultad_habla",
            "sintoma_infeccion_sospechada", "sintoma_sangrado_activo",
            "sintoma_reaccion_alergica_grave", "nivel_conciencia_acvpu",
            "oxigeno_suplementario"
        ).forEach { put(it, p(2 * HORA, manual)) }

        // G1b: glucosa
        put("ocr_glucosa", p(2 * HORA, vital))

        // G2: constantes
        listOf(
            "tension_sistolica", "tension_diastolica", "ocr_pulso",
            "frecuencia_respiratoria", "spo2", "temperatura"
        ).forEach { put(it, p(4 * HORA, vital)) }

        // G3: sensores de 6 h
        listOf(
            "vision_vfc", "vision_perclos", "vision_tension_mandibular",
            "tos_tipo", "tos_frecuencia", "deglucion_anomalia"
        ).forEach { put(it, p(6 * HORA)) }

        // G4: sensores de 24 h
        listOf(
            "voz_jitter", "voz_shimmer", "voz_hnr", "voz_rms",
            "sueno_horas", "sueno_eventos_ronquido",
            "sueno_pausas_respiratorias", "sueno_movimientos",
            "ojos_ictericia", "ojos_vasos_densidad"
        ).forEach { put(it, p(DIA)) }

        // G5 y G6
        listOf("piel_riesgo_maligno", "piel_calidad_foto")
            .forEach { put(it, p(7 * DIA)) }
        put("unas_palidez", p(30 * DIA))

        // G7: el valor persiste; la UI controla la reconfirmación.
        put("fecha_nacimiento", persistent())
        put("anio_nacimiento", persistent())
        put("toma_anticoagulantes", persistent())

        // G8/G9: canal de tendencias, excluido del motor y correlaciones.
        put("ocr_colesterol", PoliticaMedida(90 * DIA,
            setOf(Procedencia.MANUAL, Procedencia.DISPOSITIVO_OCR), trendOnly = true))
        put("ble_peso", PoliticaMedida(30 * DIA,
            setOf(Procedencia.MANUAL, Procedencia.DISPOSITIVO_BLE), trendOnly = true))
    }

    const val CONFIRMACION_EDAD_MS = 365 * DIA
    const val CONFIRMACION_ANTICOAGULANTES_MS = 30 * DIA
    const val TOLERANCIA_FUTURO_MS = 5 * 60_000L
    const val DESVIACION_RELOJ_MS = DIA
}
