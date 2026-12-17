package com.tuu.semaforo.triaje

import java.time.LocalDate
import java.time.Period

/**
 * Sanitiza capturas 1.3.0 antes de entregar DatosPaciente al motor.
 * El motor determinista no cambia: recibe el mismo DTO, ya saneado.
 */
object Sanitizador {

    data class Resultado(
        val datos: DatosPaciente,
        /** Todas las medidas válidas, incluidas las no consumidas por el motor. */
        val medidasValidas: Map<String, Medida>,
        /** Valores trend_only: nunca entran en el snapshot de triaje. */
        val tendencias: Map<String, Any>,
        val validoHastaMs: Long?,
        val antiguedadMaxMs: Long?,
        /** Milisegundos desde la última confirmación de fecha/año de nacimiento. */
        val edadConfirmacionNacimientoMs: Long?,
        /** edad_confirmacion_anticoagulantes_ms del contrato 1.3.0. */
        val edadConfirmacionAnticoagulantesMs: Long?,
        val requiereConfirmacionEdad: Boolean,
        val requiereConfirmacionAnticoagulantes: Boolean,
        val descartadas: Map<String, String>
    )

    fun sanitizar(
        medidas: Map<String, Medida?>,
        nowMs: Long,
        elapsedRealtimeMs: Long? = null,
        bootCount: Int? = null,
        hoy: LocalDate = LocalDate.now(),
        onRechazo: (variable: String, motivo: String) -> Unit = { _, _ -> }
    ): Resultado {
        val validas = linkedMapOf<String, Medida>()
        val descartadas = linkedMapOf<String, String>()

        fun rechazar(variable: String, motivo: String) {
            descartadas[variable] = motivo
            onRechazo(variable, motivo) // Nunca se registra el valor clínico.
        }

        for ((variable, medida) in medidas) {
            val policy = CatalogoMedidas.todas[variable]
            val m = medida
            val motivo = when {
                policy == null -> "VARIABLE_SIN_POLITICA"
                m == null || m.valor == null -> "MEDIDA_AUSENTE"
                m.ttlMs != policy.ttlMs -> "TTL_NO_COINCIDE"
                m.procedencia !in policy.procedencias -> "PROCEDENCIA_NO_PERMITIDA"
                !tipoCompatible(variable, m.valor) -> "TIPO_INVALIDO"
                m.timestampMs > nowMs + CatalogoMedidas.TOLERANCIA_FUTURO_MS -> "TIMESTAMP_FUTURO"
                !m.vigente(nowMs) -> "MEDIDA_CADUCADA"
                relojAlterado(m, nowMs, elapsedRealtimeMs, bootCount) -> "RELOJ_ALTERADO"
                else -> null
            }
            if (motivo != null) rechazar(variable, motivo)
            else validas[variable] = m!!
        }

        // VAL-001: PAD >= PAS invalida ambas presiones, no solo una.
        val pas = validas["tension_sistolica"]?.valor as? Number
        val pad = validas["tension_diastolica"]?.valor as? Number
        if (pas != null && pad != null && pad.toDouble() >= pas.toDouble()) {
            validas.remove("tension_sistolica")
            validas.remove("tension_diastolica")
            rechazar("tension_sistolica", "VAL001_PAD_MAYOR_IGUAL_PAS")
            rechazar("tension_diastolica", "VAL001_PAD_MAYOR_IGUAL_PAS")
        }

        val fecha = (validas["fecha_nacimiento"]?.valor as? LocalDate)
            ?: (validas["fecha_nacimiento"]?.valor as? String)?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            }
        val anio = (validas["anio_nacimiento"]?.valor as? Number)?.toInt()
        val edad = derivarEdad(fecha, anio, hoy)

        val confirmacionEdad = validas["fecha_nacimiento"] ?: validas["anio_nacimiento"]
        val edadAntiguedad = confirmacionEdad?.let { (nowMs - it.timestampMs).coerceAtLeast(0L) }
        val anticoag = validas["toma_anticoagulantes"]
        val anticoagAntiguedad = anticoag?.let { (nowMs - it.timestampMs).coerceAtLeast(0L) }

        // Solo las variables trendOnly van a este canal; nunca al motor.
        val tendencias = validas.filter { (name, _) ->
            CatalogoMedidas.todas[name]?.trendOnly == true
        }.mapValues { it.value.valor!! }

        val motor = validas.filter { (name, _) ->
            val policy = CatalogoMedidas.todas[name]
            policy != null && !policy.trendOnly && !policy.persistente
        }

        fun int(name: String) = (motor[name]?.valor as? Number)?.toInt()
        fun float(name: String) = (motor[name]?.valor as? Number)?.toFloat()
        fun bool(name: String) = motor[name]?.valor as? Boolean
        fun string(name: String) = motor[name]?.valor as? String

        val datos = DatosPaciente(
            edad = edad,
            frecuenciaRespiratoria = int("frecuencia_respiratoria"),
            spo2 = int("spo2"),
            temperatura = float("temperatura"),
            nivelConcienciaAcvpu = string("nivel_conciencia_acvpu")
                ?.takeIf { it == "Alert" || it == "CVPU" },
            oxigenoSuplementario = bool("oxigeno_suplementario"),
            sintomaDolorToracico = bool("sintoma_dolor_toracico"),
            sintomaAsimetriaFacial = bool("sintoma_asimetria_facial"),
            sintomaDebilidadBrazo = bool("sintoma_debilidad_brazo"),
            sintomaDificultadHabla = bool("sintoma_dificultad_habla"),
            sintomaInfeccionSospechada = bool("sintoma_infeccion_sospechada"),
            tomaAnticoagulantes = anticoag?.valor as? Boolean,
            sintomaSangradoActivo = bool("sintoma_sangrado_activo"),
            sintomaReaccionAlergicaGrave = bool("sintoma_reaccion_alergica_grave"),
            tensionSistolica = int("tension_sistolica"),
            tensionDiastolica = int("tension_diastolica"),
            ocrPulso = int("ocr_pulso"),
            ocrGlucosa = int("ocr_glucosa"),
            visionVfc = float("vision_vfc"),
            suenoHoras = float("sueno_horas"),
            vozJitter = float("voz_jitter"),
            vozShimmer = float("voz_shimmer"),
            tosTipo = string("tos_tipo"),
            pielRiesgoMaligno = float("piel_riesgo_maligno"),
            pielCalidadFoto = float("piel_calidad_foto"),
            ojosIctericia = bool("ojos_ictericia")
        )

        // Las persistentes no caducan ni acortan validoHasta.
        val usadas = motor.filterKeys { name ->
            name in VARIABLES_MOTOR_ACTUALES
        }.values
        val validoHasta = usadas.mapNotNull { m ->
            m.ttlMs?.let { m.timestampMs + it }
        }.minOrNull()
        val antiguedad = usadas.maxOfOrNull { (nowMs - it.timestampMs).coerceAtLeast(0L) }

        return Resultado(
            datos = datos,
            medidasValidas = validas.toMap(),
            tendencias = tendencias,
            validoHastaMs = validoHasta,
            antiguedadMaxMs = antiguedad,
            edadConfirmacionNacimientoMs = edadAntiguedad,
            edadConfirmacionAnticoagulantesMs = anticoagAntiguedad,
            requiereConfirmacionEdad = edad == null || edadAntiguedad == null ||
                edadAntiguedad > CatalogoMedidas.CONFIRMACION_EDAD_MS,
            requiereConfirmacionAnticoagulantes = anticoag?.valor !is Boolean ||
                anticoagAntiguedad == null ||
                anticoagAntiguedad > CatalogoMedidas.CONFIRMACION_ANTICOAGULANTES_MS,
            descartadas = descartadas
        )
    }

    private fun tipoCompatible(variable: String, valor: Any): Boolean {
        fun numero() = valor is Number &&
            !(valor is Double && !valor.isFinite()) &&
            !(valor is Float && !valor.isFinite())
        fun entero() = numero() && (valor as Number).toDouble() % 1.0 == 0.0
        return when (variable) {
            "fecha_nacimiento" -> valor is LocalDate ||
                (valor is String && runCatching { LocalDate.parse(valor) }.isSuccess)
            "anio_nacimiento", "tension_sistolica", "tension_diastolica",
            "ocr_pulso", "ocr_glucosa", "frecuencia_respiratoria", "spo2" -> entero()
            "sintoma_dolor_toracico", "sintoma_asimetria_facial",
            "sintoma_debilidad_brazo", "sintoma_dificultad_habla",
            "sintoma_infeccion_sospechada", "sintoma_sangrado_activo",
            "sintoma_reaccion_alergica_grave", "oxigeno_suplementario",
            "toma_anticoagulantes", "ojos_ictericia" -> valor is Boolean
            "nivel_conciencia_acvpu" -> valor is String && (valor == "Alert" || valor == "CVPU")
            // El contrato de correlaciones solo admite estas dos categorías.
            "tos_tipo" -> valor is String && valor in setOf("seca", "humeda")
            // Ambos campos son proporciones normalizadas [0, 1].
            "piel_riesgo_maligno", "piel_calidad_foto" ->
                numero() && (valor as Number).toDouble() in 0.0..1.0
            "vision_vfc", "sueno_horas", "voz_jitter", "voz_shimmer", "temperatura",
            "voz_hnr", "voz_rms", "vision_tension_mandibular",
            "ble_peso", "ocr_colesterol" -> numero()
            else -> valor is Number || valor is Boolean || valor is String
        }
    }

    private fun relojAlterado(
        medida: Medida,
        nowMs: Long,
        elapsedNow: Long?,
        bootNow: Int?
    ): Boolean {
        // boot distinto o ilegible: solo wall-clock + TTL, como dicta 1.3.0.
        if (bootNow == null || medida.bootCount == null || bootNow != medida.bootCount) return false
        val capturedElapsed = medida.elapsedRealtimeMs ?: return true
        val currentElapsed = elapsedNow ?: return true
        val deltaWall = nowMs - medida.timestampMs
        val deltaElapsed = currentElapsed - capturedElapsed
        if (deltaElapsed < 0L) return true
        return kotlin.math.abs(deltaElapsed - deltaWall) > CatalogoMedidas.DESVIACION_RELOJ_MS
    }

    private fun derivarEdad(fecha: LocalDate?, anio: Int?, hoy: LocalDate): Int? {
        if (fecha != null) {
            if (fecha.isAfter(hoy)) return null
            return Period.between(fecha, hoy).years
        }
        if (anio == null || anio !in 1880..hoy.year) return null
        val edadMin = hoy.year - anio - 1
        val edadMax = hoy.year - anio
        return if (listOf(18, 65).any { edadMin < it && it <= edadMax }) null else edadMin
    }

    // Campos que actualmente consumen SafetyGate, Scores o Correlations.
    private val VARIABLES_MOTOR_ACTUALES = setOf(
        "tension_sistolica", "tension_diastolica", "ocr_pulso", "ocr_glucosa",
        "frecuencia_respiratoria", "spo2", "temperatura", "nivel_conciencia_acvpu",
        "oxigeno_suplementario", "sintoma_dolor_toracico", "sintoma_asimetria_facial",
        "sintoma_debilidad_brazo", "sintoma_dificultad_habla", "sintoma_infeccion_sospechada",
        "sintoma_sangrado_activo", "sintoma_reaccion_alergica_grave", "vision_vfc",
        "sueno_horas", "voz_jitter", "voz_shimmer", "tos_tipo", "piel_riesgo_maligno",
        "piel_calidad_foto", "ojos_ictericia"
    )
}
