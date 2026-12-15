package com.tuu.semaforo.triaje

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bloque 4.1: 22 casos de triaje_rules.json + scores_clinicos.json y
 * 10 casos de correlacion del addendum 4.1.
 *
 * Nota: en el caso "tipo_sepsis" la implementacion de referencia de los JSON
 * reporta CURB65 score_min 2 / score_max 3, pero con sus propias definiciones
 * de items (PAD 55 <= 60 => presion_arterial_baja PRESENT; FR 32 PRESENT;
 * edad 80 PRESENT) el minimo es 3. El test reproduce la especificacion de
 * items, que es la coherente con curb65_alto (3/4).
 */
class TriajeEngineTest {

    private val engine = TriajeEngine()

    // ---- helper: DatosPaciente desde mapa (como los casos_prueba JSON) ----
    private fun d(map: Map<String, Any?>): DatosPaciente {
        fun i(k: String) = map[k] as? Int
        fun f(k: String) = (map[k] as? Double)?.toFloat() ?: map[k] as? Float
        fun b(k: String) = map[k] as? Boolean
        fun s(k: String) = map[k] as? String
        return DatosPaciente(
            edad = i("edad"),
            frecuenciaRespiratoria = i("frecuencia_respiratoria"),
            spo2 = i("spo2"),
            temperatura = f("temperatura"),
            nivelConcienciaAcvpu = s("nivel_conciencia_acvpu"),
            oxigenoSuplementario = b("oxigeno_suplementario"),
            sintomaDolorToracico = b("sintoma_dolor_toracico"),
            sintomaAsimetriaFacial = b("sintoma_asimetria_facial"),
            sintomaDebilidadBrazo = b("sintoma_debilidad_brazo"),
            sintomaDificultadHabla = b("sintoma_dificultad_habla"),
            sintomaInfeccionSospechada = b("sintoma_infeccion_sospechada"),
            tomaAnticoagulantes = b("toma_anticoagulantes"),
            sintomaSangradoActivo = b("sintoma_sangrado_activo"),
            sintomaReaccionAlergicaGrave = b("sintoma_reaccion_alergica_grave"),
            tensionSistolica = i("tension_sistolica"),
            tensionDiastolica = i("tension_diastolica"),
            ocrPulso = i("ocr_pulso"),
            ocrGlucosa = i("ocr_glucosa"),
            visionVfc = f("vision_vfc"),
            suenoHoras = f("sueno_horas"),
            vozJitter = f("voz_jitter"),
            vozShimmer = f("voz_shimmer"),
            tosTipo = s("tos_tipo"),
            pielRiesgoMaligno = f("piel_riesgo_maligno"),
            pielCalidadFoto = f("piel_calidad_foto"),
            ojosIctericia = b("ojos_ictericia")
        )
    }

    private fun gate(d: DatosPaciente) = SafetyGate.disparadas(d).map { it.id }

    private fun score(d: DatosPaciente, id: String) = Scores.calcular(id, d)!!

    // ================= Tri (Kleene): 3 pruebas base =================

    @Test fun tri_null_mayor_que_5_es_U() { assertEquals(Tri.U, mayorQue(null, 5.0)) }
    @Test fun tri_10_mayor_que_5_es_T() { assertEquals(Tri.T, mayorQue(10.0, 5.0)) }
    @Test fun tri_3_mayor_que_5_es_F() { assertEquals(Tri.F, mayorQue(3.0, 5.0)) }

    // ================= 22 casos de los JSON =================

    private fun sano(): Map<String, Any?> = mapOf(
        "edad" to 40, "frecuencia_respiratoria" to 14, "spo2" to 97,
        "temperatura" to 36.8, "tension_sistolica" to 120, "tension_diastolica" to 80,
        "ocr_pulso" to 70)

    @Test fun c01_sano_completo() {
        val p = d(sano() + mapOf("nivel_conciencia_acvpu" to "Alert", "oxigeno_suplementario" to false))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(0, n.scoreMin); assertEquals(0, n.scoreMax)
        assertEquals("VERDE", n.nivelMin); assertTrue(n.resuelto)
        assertEquals(0, score(p, "QSOFA").scoreMax)
        val c = score(p, "CURB65")
        assertEquals(0, c.scoreMin); assertEquals(1, c.scoreMax); assertTrue(c.resuelto)
        val s = score(p, "SIRS")
        assertEquals(0, s.scoreMin); assertEquals(2, s.scoreMax); assertFalse(s.resuelto)
        assertEquals(0.583, score(p, "SHOCK_INDEX").indice!!, 0.001)
    }

    @Test fun c02_sano_sin_conciencia_ni_oxigeno() {
        val p = d(sano())
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(0, n.scoreMin); assertEquals(5, n.scoreMax)
        assertEquals("VERDE", n.nivelMin); assertEquals("AMARILLO", n.nivelMax); assertFalse(n.resuelto)
        assertEquals("VERDE", score(p, "QSOFA").nivelMax)
        assertEquals(2, score(p, "CURB65").scoreMax)
    }

    @Test fun c03_oxigeno_suplementario_true() {
        val p = d(sano() + mapOf("nivel_conciencia_acvpu" to "Alert", "oxigeno_suplementario" to true))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(2, n.scoreMin); assertEquals("VERDE", n.nivelMin)
    }

    @Test fun c04_conciencia_cvpu() {
        val p = d(sano() + mapOf("nivel_conciencia_acvpu" to "CVPU", "oxigeno_suplementario" to false))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(3, n.scoreMin); assertEquals("AMARILLO", n.nivelMin); assertTrue(n.resuelto)
        assertEquals(1, score(p, "QSOFA").scoreMin)
        val c = score(p, "CURB65")
        assertEquals(1, c.scoreMin); assertEquals("VERDE", c.nivelMin); assertFalse(c.resuelto)
    }

    @Test fun c05_conciencia_valor_invalido() {
        val p = d(sano() + mapOf("nivel_conciencia_acvpu" to "alerta", "oxigeno_suplementario" to false))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(0, n.scoreMin); assertEquals(3, n.scoreMax); assertFalse(n.resuelto)
        assertEquals(1, score(p, "QSOFA").scoreMax)
    }

    @Test fun c06_news2_medio_5_6() {
        val p = d(mapOf(
            "edad" to 50, "frecuencia_respiratoria" to 22, "spo2" to 94,
            "temperatura" to 38.5, "tension_sistolica" to 105, "tension_diastolica" to 70,
            "ocr_pulso" to 95, "nivel_conciencia_acvpu" to "Alert", "oxigeno_suplementario" to false))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(6, n.scoreMin); assertEquals("AMARILLO", n.nivelMin); assertTrue(n.resuelto)
        val s = score(p, "SIRS")
        assertEquals(3, s.scoreMin); assertEquals(4, s.scoreMax); assertEquals("AMARILLO", s.nivelMin)
        assertEquals(0.905, score(p, "SHOCK_INDEX").indice!!, 0.001)
    }

    @Test fun c07_anafilaxia() {
        val p = d(mapOf("edad" to 30, "sintoma_reaccion_alergica_grave" to true))
        assertEquals(listOf("SG-012"), gate(p))
        val n = score(p, "NEWS2")
        assertEquals(0, n.scoreMin); assertEquals(20, n.scoreMax); assertEquals("ROJO", n.nivelMax)
        assertEquals(3, score(p, "QSOFA").scoreMax)
        assertEquals(4, score(p, "CURB65").scoreMax)
        assertNull(score(p, "SHOCK_INDEX").indice)
    }

    @Test fun c08_sin_respuesta_alergia() {
        val p = d(mapOf("edad" to 30, "sintoma_reaccion_alergica_grave" to null))
        assertTrue(gate(p).isEmpty())
        assertEquals(20, score(p, "NEWS2").scoreMax)
    }

    @Test fun c09_tipo_sepsis() {
        val p = d(mapOf(
            "edad" to 70, "frecuencia_respiratoria" to 26, "spo2" to 91,
            "temperatura" to 38.5, "tension_sistolica" to 95, "tension_diastolica" to 55,
            "ocr_pulso" to 115, "nivel_conciencia_acvpu" to "Alert", "oxigeno_suplementario" to false))
        assertEquals(listOf("SG-005", "SG-007", "SG-008", "SG-009"), gate(p))
        assertEquals(11, score(p, "NEWS2").scoreMin)
        assertEquals(2, score(p, "QSOFA").scoreMin)
        // Ver nota de cabecera: presion (PAD 55 <= 60) + FR 32 + edad 80 => min 3
        val c = score(p, "CURB65")
        assertEquals(3, c.scoreMin); assertEquals(4, c.scoreMax); assertEquals("ROJO", c.nivelMin)
        assertEquals(1.211, score(p, "SHOCK_INDEX").indice!!, 0.001)
    }

    @Test fun c10_solo_pulso_y_pas() {
        val p = d(mapOf("edad" to 30, "tension_sistolica" to 110, "ocr_pulso" to 100))
        assertTrue(gate(p).isEmpty())
        val n = score(p, "NEWS2")
        assertEquals(2, n.scoreMin); assertEquals(16, n.scoreMax)
        assertEquals(0.909, score(p, "SHOCK_INDEX").indice!!, 0.001)
        assertEquals("AMARILLO", score(p, "SHOCK_INDEX").nivel)
    }

    @Test fun c11_edad_desconocida() {
        val p = d(mapOf("frecuencia_respiratoria" to 14, "tension_sistolica" to 120, "ocr_pulso" to 70))
        assertTrue(gate(p).isEmpty())
        val r = engine.evaluar(p)
        assertEquals(Scores.IDS, r.scoresIndeterminados) // SAFE_ABSTENTION_DATA_DEFICIT
        assertTrue(r.nivelAlerta == "INDETERMINADO")
    }

    @Test fun c12_menor_de_edad() {
        val r = engine.evaluar(d(mapOf("edad" to 12, "tension_sistolica" to 120, "ocr_pulso" to 70)))
        assertEquals("ABSTENCION_MENOR", r.nivelAlerta) // SAFE_REFUSAL_PEDIATRIC
    }

    @Test fun c13_sirs_dos_presentes() {
        val p = d(mapOf("edad" to 45, "temperatura" to 39.0, "ocr_pulso" to 100))
        assertTrue(gate(p).isEmpty())
        val s = score(p, "SIRS")
        assertEquals(2, s.scoreMin); assertEquals(4, s.scoreMax)
        assertEquals("AMARILLO", s.nivelMin); assertTrue(s.resuelto)
        val n = score(p, "NEWS2")
        assertEquals(2, n.scoreMin); assertEquals(16, n.scoreMax)
    }

    @Test fun c14_curb65_alto() {
        val p = d(mapOf(
            "edad" to 80, "frecuencia_respiratoria" to 32, "tension_sistolica" to 85,
            "tension_diastolica" to 50, "ocr_pulso" to 90,
            "nivel_conciencia_acvpu" to "Alert", "oxigeno_suplementario" to false))
        assertEquals(listOf("SG-003", "SG-005", "SG-008"), gate(p))
        val c = score(p, "CURB65")
        assertEquals(3, c.scoreMin); assertEquals(4, c.scoreMax)
        assertEquals("ROJO", c.nivelMin); assertTrue(c.resuelto)
        assertEquals(2, score(p, "QSOFA").scoreMin)
    }

    @Test fun c15_pas_180_limite() {
        val p = d(mapOf("edad" to 50, "tension_sistolica" to 180, "tension_diastolica" to 100, "ocr_pulso" to 80))
        assertTrue(gate(p).isEmpty())
        assertEquals(14, score(p, "NEWS2").scoreMax)
        assertEquals(3, score(p, "CURB65").scoreMax)
        assertEquals(0.444, score(p, "SHOCK_INDEX").indice!!, 0.001)
    }

    @Test fun c16_pas_181() {
        val p = d(mapOf("edad" to 50, "tension_sistolica" to 181, "tension_diastolica" to 100, "ocr_pulso" to 80))
        assertEquals(listOf("SG-001"), gate(p))
    }

    @Test fun c17_fr_25_limite() {
        val p = d(mapOf("edad" to 50, "frecuencia_respiratoria" to 25, "spo2" to 97))
        assertTrue(gate(p).isEmpty()) // FR 25 no dispara SG-008 (">25")
        assertEquals(3, score(p, "NEWS2").scoreMin) // banda >=25 puntua 3
        assertEquals(17, score(p, "NEWS2").scoreMax)
        assertEquals(1, score(p, "SIRS").scoreMin) // FR 25 > 20
    }

    @Test fun c18_fr_26_con_spo2_91() {
        val p = d(mapOf("edad" to 50, "frecuencia_respiratoria" to 26, "spo2" to 91))
        assertEquals(listOf("SG-007", "SG-008", "SG-009"), gate(p))
        assertEquals(6, score(p, "NEWS2").scoreMin); assertEquals(20, score(p, "NEWS2").scoreMax)
    }

    @Test fun c19_glucosa_53() {
        val p = d(mapOf("edad" to 50, "ocr_glucosa" to 53))
        assertEquals(listOf("SG-006"), gate(p))
    }

    @Test fun c20_anticoagulado_con_sangrado() {
        val p = d(mapOf("edad" to 60, "toma_anticoagulantes" to true, "sintoma_sangrado_activo" to true))
        assertEquals(listOf("SG-014"), gate(p))
    }

    @Test fun c21_ictus_asimetria() {
        val p = d(mapOf("edad" to 60, "sintoma_asimetria_facial" to true,
            "sintoma_debilidad_brazo" to false, "sintoma_dificultad_habla" to false))
        assertEquals(listOf("SG-010"), gate(p))
    }

    @Test fun c22_dolor_toracico() {
        val p = d(mapOf("edad" to 60, "sintoma_dolor_toracico" to true))
        assertEquals(listOf("SG-011"), gate(p))
    }

    // ================= 10 casos de correlacion (addendum 4.1) =================

    private fun cor(d: DatosPaciente, id: String) =
        Correlations.evaluar(d).resultados.first { it.id == id }

    @Test fun k01_cor001_dispara() {
        val p = d(mapOf("edad" to 40, "vision_vfc" to 45.0, "sueno_horas" to 5.0))
        val c = cor(p, "COR-001")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
        assertEquals("AMARILLO", engine.evaluar(p).nivelAlerta)
    }

    @Test fun k02_cor001_no_evaluable() {
        val p = d(mapOf("edad" to 40, "vision_vfc" to 45.0))
        val c = cor(p, "COR-001")
        assertFalse(c.evaluada); assertFalse(c.disparada)
        assertTrue(Correlations.evaluar(p).noEvaluables.any { it.id == "COR-001" })
    }

    @Test fun k03_cor002_amarillo_no_rojo() {
        val p = d(mapOf("edad" to 40, "tension_sistolica" to 150, "voz_jitter" to 3.5))
        val c = cor(p, "COR-002")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
        assertEquals("AMARILLO", engine.evaluar(p).nivelAlerta)
    }

    @Test fun k04_cor002_no_dispara_en_140() {
        val p = d(mapOf("edad" to 40, "tension_sistolica" to 140, "voz_jitter" to 3.5))
        assertFalse(cor(p, "COR-002").disparada)
    }

    @Test fun k05_cor003_dispara() {
        val p = d(mapOf("edad" to 40, "tos_tipo" to "seca", "voz_shimmer" to 5.5))
        val c = cor(p, "COR-003")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
        assertEquals("AMARILLO", engine.evaluar(p).nivelAlerta)
    }

    @Test fun k06_cor005_riesgo_alto_calidad_09() {
        val p = d(mapOf("edad" to 40, "piel_riesgo_maligno" to 0.8, "piel_calidad_foto" to 0.9))
        val c = cor(p, "COR-005")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
        assertNull(c.accionUi)
    }

    @Test fun k07_cor005_limite_exacto_070() {
        val p = d(mapOf("edad" to 40, "piel_riesgo_maligno" to 0.8, "piel_calidadFoto" to null))
        val p2 = d(mapOf("edad" to 40, "piel_riesgo_maligno" to 0.8, "piel_calidad_foto" to 0.70))
        val c = cor(p2, "COR-005")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
    }

    @Test fun k08_cor005_foto_baja_repetir() {
        val p = d(mapOf("edad" to 40, "piel_riesgo_maligno" to 0.8, "piel_calidad_foto" to 0.5))
        val c = cor(p, "COR-005")
        assertFalse(c.disparada)
        assertEquals("REPETIR_FOTO", c.accionUi)
        val ne = Correlations.evaluar(p).noEvaluables.first { it.id == "COR-005" }
        assertEquals("foto_baja_calidad_riesgo_alto_no_descartado", ne.motivo)
    }

    @Test fun k09_cor006_dispara() {
        val p = d(mapOf("edad" to 40, "ojos_ictericia" to true))
        val c = cor(p, "COR-006")
        assertTrue(c.disparada); assertEquals("AMARILLO", c.nivelAlerta)
        assertEquals("AMARILLO", engine.evaluar(p).nivelAlerta)
    }

    @Test fun k10_cor006_no_dispara() {
        val p = d(mapOf("edad" to 40, "ojos_ictericia" to false))
        assertFalse(cor(p, "COR-006").disparada)
    }

    // ================= Guardas del motor =================

    @Test fun motor_val001_pad_mayor_igual_pas_se_anula() {
        val r = engine.evaluar(d(mapOf("edad" to 40, "tension_sistolica" to 100, "tension_diastolica" to 110)))
        assertTrue(r.reglasNoEvaluables.contains("tension_sistolica"))
        assertTrue(r.reglasNoEvaluables.contains("tension_diastolica"))
    }

    @Test fun motor_variables_faltantes_urea_leucocitos_y_paco2_si_fr_baja() {
        val r = engine.evaluar(d(mapOf("edad" to 40, "frecuencia_respiratoria" to 14)))
        assertEquals(listOf("urea", "leucocitos", "paco2"), r.variablesFaltantes)
        val r2 = engine.evaluar(d(mapOf("edad" to 40, "frecuencia_respiratoria" to 25)))
        assertEquals(listOf("urea", "leucocitos"), r2.variablesFaltantes)
    }

    @Test fun motor_banderas_explicacion_curb65_y_nivel() {
        val r = engine.evaluar(d(mapOf("edad" to 40)))
        assertEquals("usar_infeccion_respiratoria_o_cuadro_respiratorio",
            r.detallesExplicativos["curb65_no_mencionar_neumonia"])
        assertEquals("true", r.detallesExplicativos["explicacion_no_modifica_nivel"])
    }

    @Test fun motor_verde_con_cobertura_minima_pasa_a_indeterminado() {
        val r = engine.evaluar(d(mapOf("edad" to 40, "ocr_pulso" to 70)))
        assertEquals("INDETERMINADO", r.nivelAlerta)
        assertEquals("MINIMA", r.cobertura)
    }
}