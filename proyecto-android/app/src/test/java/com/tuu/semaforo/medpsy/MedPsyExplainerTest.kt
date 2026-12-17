package com.tuu.semaforo.medpsy

import com.tuu.semaforo.triaje.DatosPaciente
import com.tuu.semaforo.triaje.TriajeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bloque 4.2 B7: fallback del explicador e inmutabilidad del nivel. */
class MedPsyExplainerTest {

    private val engine = TriajeEngine()

    @Test fun entrada_json_tiene_campos_b2() {
        val r = engine.evaluar(DatosPaciente(edad = 70, frecuenciaRespiratoria = 26,
            spo2 = 91, temperatura = 38.5f, tensionSistolica = 95, tensionDiastolica = 55,
            ocrPulso = 115, nivelConcienciaAcvpu = "Alert", oxigenoSuplementario = false))
        val j = MedPsyExplainer.entradaJson(r)
        assertTrue(j.contains("\"nivel_alerta\":\"ROJO\""))
        assertTrue(j.contains("\"motivo_regla_id\":\"SG-005\""))
        assertTrue(j.contains("\"cobertura\":\"PARCIAL\""))
    }

    @Test fun think_completo_solo_deja_pasar_el_texto_posterior() {
        val json = """{"explicacion":"La valoración es parcial.","recomendaciones":["Solicita valoración médica."],"preguntas_sugeridas":[]}"""
        val raw = "<think>razonamiento interno en inglés</think>\n\n$json"
        assertEquals(json, MedPsyExplainer.extraerRespuestaFinal(raw))
    }

    @Test fun think_sin_cierre_se_rechaza_sin_rescatar_json_interno() {
        val raw = "<think>ejemplo {\"explicacion\":\"texto\"}"
        assertEquals(null, MedPsyExplainer.extraerRespuestaFinal(raw))
    }

    @Test fun salida_sin_think_se_conserva() {
        val raw = """{"explicacion":"La valoración es parcial."}"""
        assertEquals(raw, MedPsyExplainer.extraerRespuestaFinal(raw))
    }

    @Test fun fallback_sin_modelo_inmuta_nivel() {
        val r = engine.evaluar(DatosPaciente(edad = 40, ocrPulso = 70))
        val e = MedPsyExplainer().explicar(null, r)
        assertEquals("FALLBACK", e.fuente)
        assertEquals("INDETERMINADO", r.nivelAlerta) // el nivel no cambia
        assertTrue(e.explicacion.startsWith(TextosFijos.texto(r.nivelAlerta)))
        assertFalse(e.explicacion.contains("estás sano"))
    }

    @Test fun fallback_con_modelo_inexistente() {
        val r = engine.evaluar(DatosPaciente(edad = 60, sintomaDolorToracico = true))
        val e = MedPsyExplainer().explicar("/ruta/inexistente.gguf", r)
        assertEquals("FALLBACK", e.fuente)
        assertTrue(e.explicacion.contains("112"))
    }

    @Test fun fallback_resume_indeterminados_y_faltantes() {
        val r = engine.evaluar(DatosPaciente(edad = 40, frecuenciaRespiratoria = 14))
        val e = MedPsyExplainer.fallback(r)
        assertTrue(e.explicacion.contains("urea"))
        assertTrue(e.explicacion.contains("leucocitos"))
    }
}