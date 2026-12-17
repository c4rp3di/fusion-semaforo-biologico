package com.tuu.semaforo.triaje

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TriajeContrato130Test {
    private val now = 1_000_000_000L
    private val elapsedNow = 500_000_000L
    private val boot = 12

    private fun m(
        variable: String,
        valor: Any,
        timestamp: Long = now - 1_000L,
        procedencia: Procedencia = Procedencia.MANUAL,
        elapsed: Long? = elapsedNow - 1_000L,
        bootCount: Int? = boot
    ) = Medida(
        valor = valor,
        timestampMs = timestamp,
        procedencia = procedencia,
        ttlMs = CatalogoMedidas.todas.getValue(variable).ttlMs,
        elapsedRealtimeMs = elapsed,
        bootCount = bootCount
    )

    private fun clean(vararg values: Pair<String, Medida>) =
        Sanitizador.sanitizar(values.toMap(), now, elapsedNow, boot,
            hoy = LocalDate.of(2026, 12, 17))

    @Test fun catalogo_cubre_grupos_y_ttls_130() {
        assertEquals(2 * CatalogoMedidas.HORA, CatalogoMedidas.todas.getValue("sintoma_sangrado_activo").ttlMs)
        assertEquals(4 * CatalogoMedidas.HORA, CatalogoMedidas.todas.getValue("spo2").ttlMs)
        assertEquals(6 * CatalogoMedidas.HORA, CatalogoMedidas.todas.getValue("vision_vfc").ttlMs)
        assertEquals(CatalogoMedidas.DIA, CatalogoMedidas.todas.getValue("voz_jitter").ttlMs)
        assertEquals(7 * CatalogoMedidas.DIA, CatalogoMedidas.todas.getValue("piel_riesgo_maligno").ttlMs)
        assertEquals(30 * CatalogoMedidas.DIA, CatalogoMedidas.todas.getValue("unas_palidez").ttlMs)
        assertNull(CatalogoMedidas.todas.getValue("toma_anticoagulantes").ttlMs)
        assertTrue(CatalogoMedidas.todas.getValue("ocr_colesterol").trendOnly)
        assertTrue(CatalogoMedidas.todas.getValue("ble_peso").trendOnly)
    }

    @Test fun rechaza_procedencia_no_permitida() {
        val r = clean("sintoma_sangrado_activo" to
            m("sintoma_sangrado_activo", true, procedencia = Procedencia.SENSOR_MOVIL))
        assertNull(r.datos.sintomaSangradoActivo)
        assertEquals("PROCEDENCIA_NO_PERMITIDA", r.descartadas["sintoma_sangrado_activo"])
    }

    @Test fun rechaza_medida_caducada() {
        val r = clean("spo2" to m("spo2", 91, timestamp = now - 4 * CatalogoMedidas.HORA - 1))
        assertNull(r.datos.spo2)
        assertEquals("MEDIDA_CADUCADA", r.descartadas["spo2"])
    }

    @Test fun rechaza_timestamp_mas_de_cinco_minutos_en_futuro() {
        val r = clean("spo2" to m("spo2", 91,
            timestamp = now + CatalogoMedidas.TOLERANCIA_FUTURO_MS + 1))
        assertNull(r.datos.spo2)
        assertEquals("TIMESTAMP_FUTURO", r.descartadas["spo2"])
    }

    @Test fun mismo_boot_detecta_salto_de_reloj_superior_a_24h() {
        val r = clean("spo2" to m("spo2", 91,
            timestamp = now - 60_000L, elapsed = elapsedNow - 2 * CatalogoMedidas.DIA))
        assertNull(r.datos.spo2)
        assertEquals("RELOJ_ALTERADO", r.descartadas["spo2"])
    }

    @Test fun boot_distinto_usa_solo_wall_clock() {
        val r = Sanitizador.sanitizar(
            mapOf("spo2" to m("spo2", 91, bootCount = boot - 1, elapsed = null)),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals(91, r.datos.spo2)
    }

    @Test fun boot_ilegible_usa_solo_wall_clock() {
        val r = Sanitizador.sanitizar(
            mapOf("spo2" to m("spo2", 91, bootCount = null, elapsed = null)),
            now, elapsedNow, null, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals(91, r.datos.spo2)
    }

    @Test fun pad_mayor_igual_pas_invalida_ambas() {
        val r = clean(
            "tension_sistolica" to m("tension_sistolica", 110),
            "tension_diastolica" to m("tension_diastolica", 110)
        )
        assertNull(r.datos.tensionSistolica)
        assertNull(r.datos.tensionDiastolica)
        assertEquals("VAL001_PAD_MAYOR_IGUAL_PAS", r.descartadas["tension_sistolica"])
        assertEquals("VAL001_PAD_MAYOR_IGUAL_PAS", r.descartadas["tension_diastolica"])
    }

    @Test fun trend_only_se_separa_y_no_llega_a_datos_paciente() {
        val r = clean(
            "ocr_colesterol" to m("ocr_colesterol", 210, procedencia = Procedencia.DISPOSITIVO_OCR),
            "ble_peso" to m("ble_peso", 75.5, procedencia = Procedencia.DISPOSITIVO_BLE)
        )
        assertEquals(210, r.tendencias["ocr_colesterol"])
        assertEquals(75.5, r.tendencias["ble_peso"])
        assertNull(r.datos.ocrGlucosa)
        assertNull(r.datos.edad)
        assertNull(r.validoHastaMs) // solo tendencias, ninguna variable clínica
    }

    @Test fun edad_por_anio_pide_fecha_si_cruza_umbral_18() {
        val r = clean("anio_nacimiento" to m("anio_nacimiento", 2008))
        assertNull(r.datos.edad)
        assertTrue(r.requiereConfirmacionEdad)
    }

    @Test fun edad_por_anio_se_deriva_si_no_hay_ambiguedad() {
        val r = clean("anio_nacimiento" to m("anio_nacimiento", 2000))
        assertEquals(25, r.datos.edad)
        assertFalse(r.requiereConfirmacionEdad)
    }

    @Test fun fecha_nacimiento_calcula_anos_cumplidos() {
        val r = clean("fecha_nacimiento" to m("fecha_nacimiento", LocalDate.of(2000, 12, 18)))
        assertEquals(25, r.datos.edad)
    }

    @Test fun anticoagulantes_no_caducan_pero_piden_reconfirmacion_a_30_dias() {
        val r = clean("toma_anticoagulantes" to m(
            "toma_anticoagulantes", true, timestamp = now - 31 * CatalogoMedidas.DIA,
            bootCount = boot - 1, elapsed = null
        ))
        assertEquals(true, r.datos.tomaAnticoagulantes)
        assertTrue(r.requiereConfirmacionAnticoagulantes)
        assertNull(r.validoHastaMs)
    }

    @Test fun valido_hasta_es_el_minimo_de_las_medidas_clinicas_usadas() {
        val sintomaTs = now - 2_000L
        val pasTs = now - 1_000L
        val r = clean(
            "sintoma_dolor_toracico" to m("sintoma_dolor_toracico", false, timestamp = sintomaTs),
            "tension_sistolica" to m("tension_sistolica", 120, timestamp = pasTs)
        )
        assertEquals(sintomaTs + 2 * CatalogoMedidas.HORA, r.validoHastaMs)
        assertEquals(2_000L, r.antiguedadMaxMs)
    }

    @Test fun tos_tipo_fuera_del_enum_se_descarta() {
        val r = clean("tos_tipo" to m(
            "tos_tipo", "productiva", procedencia = Procedencia.SENSOR_MOVIL
        ))
        assertNull(r.datos.tosTipo)
        assertEquals("TIPO_INVALIDO", r.descartadas["tos_tipo"])
    }

    @Test fun valores_de_piel_fuera_de_cero_a_uno_se_descartan() {
        val r = clean(
            "piel_riesgo_maligno" to m(
                "piel_riesgo_maligno", 1.2, procedencia = Procedencia.SENSOR_MOVIL
            ),
            "piel_calidad_foto" to m(
                "piel_calidad_foto", -0.1, procedencia = Procedencia.SENSOR_MOVIL
            )
        )
        assertNull(r.datos.pielRiesgoMaligno)
        assertNull(r.datos.pielCalidadFoto)
        assertEquals("TIPO_INVALIDO", r.descartadas["piel_riesgo_maligno"])
        assertEquals("TIPO_INVALIDO", r.descartadas["piel_calidad_foto"])
    }

    @Test fun conserva_medidas_validas_que_no_consumen_las_correlaciones_actuales() {
        val perclos = m("vision_perclos", 0.4, procedencia = Procedencia.SENSOR_MOVIL)
        val r = clean("vision_perclos" to perclos)
        assertEquals(perclos, r.medidasValidas["vision_perclos"])
        assertNull(r.datos.visionVfc)
        assertNull(r.validoHastaMs) // No interviene en reglas actuales.
    }

    @Test fun expone_antiguedad_de_confirmacion_persistente_en_milisegundos() {
        val r = clean(
            "toma_anticoagulantes" to m(
                "toma_anticoagulantes", false,
                timestamp = now - 31 * CatalogoMedidas.DIA,
                bootCount = boot - 1, elapsed = null
            ),
            "fecha_nacimiento" to m(
                "fecha_nacimiento", LocalDate.of(1980, 1, 1),
                timestamp = now - 400 * CatalogoMedidas.DIA,
                bootCount = boot - 1, elapsed = null
            )
        )
        assertEquals(31 * CatalogoMedidas.DIA, r.edadConfirmacionAnticoagulantesMs)
        assertEquals(400 * CatalogoMedidas.DIA, r.edadConfirmacionNacimientoMs)
        assertTrue(r.requiereConfirmacionAnticoagulantes)
        assertTrue(r.requiereConfirmacionEdad)
    }

    @Test fun glucosa_ocr_conserva_su_ttl_en_validez_del_nivel_y_dispara_sg006() {
        val ts = now - 1_000L
        val medida = m("ocr_glucosa", 53, timestamp = ts,
            procedencia = Procedencia.DISPOSITIVO_OCR)
        val r = EvaluadorTriaje130().evaluar(
            mapOf("ocr_glucosa" to medida), now, elapsedNow, boot,
            hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals("ROJO", r.triaje.nivelAlerta)
        assertEquals("SG-006", r.triaje.motivoReglaId)
        assertEquals(ts + 2 * CatalogoMedidas.HORA, r.sanitizacion.validoHastaMs)
    }

    @Test fun tipo_incorrecto_se_descarta_sin_llegar_al_motor() {
        val r = clean("spo2" to m("spo2", "91"))
        assertNull(r.datos.spo2)
        assertEquals("TIPO_INVALIDO", r.descartadas["spo2"])
        assertNull(r.validoHastaMs)
    }

    @Test fun evaluador_aplica_ttl_antes_de_disparar_reglas() {
        val stale = m("sintoma_dolor_toracico", true,
            timestamp = now - 2 * CatalogoMedidas.HORA - 1)
        val oldResult = EvaluadorTriaje130().evaluar(
            mapOf("sintoma_dolor_toracico" to stale), now, elapsedNow, boot,
            hoy = LocalDate.of(2026, 12, 17)
        )
        assertFalse(oldResult.triaje.nivelAlerta == "ROJO")
        assertNull(oldResult.sanitizacion.datos.sintomaDolorToracico)

        val freshResult = EvaluadorTriaje130().evaluar(
            mapOf("sintoma_dolor_toracico" to m("sintoma_dolor_toracico", true)),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals("ROJO", freshResult.triaje.nivelAlerta)
        assertEquals("SG-011", freshResult.triaje.motivoReglaId)
    }

    @Test fun sensor_movil_solo_alimenta_correlaciones_y_no_scores() {
        val r = EvaluadorTriaje130().evaluar(
            mapOf(
                "anio_nacimiento" to m("anio_nacimiento", 1980),
                "vision_vfc" to m("vision_vfc", 45.0, procedencia = Procedencia.SENSOR_MOVIL),
                "sueno_horas" to m("sueno_horas", 5.0, procedencia = Procedencia.SENSOR_MOVIL)
            ),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals("AMARILLO", r.triaje.nivelAlerta)
        assertTrue(r.triaje.correlaciones.any { it.id == "COR-001" && it.disparada })
        assertEquals(
            Scores.calcular("NEWS2", DatosPaciente(edad = 45)),
            Scores.calcular("NEWS2", r.sanitizacion.datos)
        )
        assertTrue(SafetyGate.disparadas(r.sanitizacion.datos).isEmpty())
    }

    @Test fun sangrado_con_anticoagulacion_no_confirmada_dispara_sg014_bis() {
        val result = EvaluadorTriaje130().evaluar(
            mapOf(
                "sintoma_sangrado_activo" to m("sintoma_sangrado_activo", true)
            ),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals("ROJO", result.triaje.nivelAlerta)
        assertEquals("SG-014-bis", result.triaje.motivoReglaId)
        assertTrue(result.sanitizacion.requiereConfirmacionAnticoagulantes)
    }

    @Test fun sangrado_con_anticoagulacion_false_antigua_dispara_sg014_bis() {
        val result = EvaluadorTriaje130().evaluar(
            mapOf(
                "sintoma_sangrado_activo" to m("sintoma_sangrado_activo", true),
                "toma_anticoagulantes" to m(
                    "toma_anticoagulantes", false,
                    timestamp = now - 31 * CatalogoMedidas.DIA,
                    bootCount = boot - 1, elapsed = null
                )
            ),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertEquals("ROJO", result.triaje.nivelAlerta)
        assertEquals("SG-014-bis", result.triaje.motivoReglaId)
        assertEquals(false, result.sanitizacion.datos.tomaAnticoagulantes)
        assertTrue(result.sanitizacion.requiereConfirmacionAnticoagulantes)
    }

    @Test fun sangrado_con_anticoagulacion_false_confirmada_no_dispara_sg014() {
        val result = EvaluadorTriaje130().evaluar(
            mapOf(
                "sintoma_sangrado_activo" to m("sintoma_sangrado_activo", true),
                "toma_anticoagulantes" to m("toma_anticoagulantes", false)
            ),
            now, elapsedNow, boot, hoy = LocalDate.of(2026, 12, 17)
        )
        assertFalse(result.triaje.nivelAlerta == "ROJO")
    }

    @Test fun variable_sin_politica_se_descarta() {
        val r = clean("campo_inventado" to Medida(
            valor = 1, timestampMs = now, procedencia = Procedencia.MANUAL, ttlMs = null
        ))
        assertEquals("VARIABLE_SIN_POLITICA", r.descartadas["campo_inventado"])
    }
}
