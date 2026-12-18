package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrVitalParserTest {
    @Test fun extrae_tension_y_pulso_de_texto_ocr() {
        val r = OcrVitalParser.parsear("SYS/DIA 120/80 mmHg  Pulso 72 ppm")
        assertEquals(120, r.sistolica)
        assertEquals(80, r.diastolica)
        assertEquals(72, r.pulso)
        assertTrue(r.contieneLectura)
    }

    @Test fun acepta_espacios_y_unidades_en_mayusculas() {
        val r = OcrVitalParser.parsear("Tensión 128 / 82 mmHg; frecuencia 68 LPM")
        assertEquals(128, r.sistolica)
        assertEquals(82, r.diastolica)
        assertEquals(68, r.pulso)
    }

    @Test fun campos_ausentes_siguen_siendo_null_y_no_cero() {
        val r = OcrVitalParser.parsear("Pantalla sin cifras reconocibles")
        assertEquals(null, r.sistolica)
        assertEquals(null, r.diastolica)
        assertEquals(null, r.pulso)
        assertFalse(r.contieneLectura)
    }

    @Test fun puede_extraer_pulso_sin_presion_arterial() {
        val r = OcrVitalParser.parsear("Pulso: 71 lpm")
        assertEquals(null, r.sistolica)
        assertEquals(null, r.diastolica)
        assertEquals(71, r.pulso)
        assertTrue(r.contieneLectura)
    }

    @Test fun conserva_la_primera_lectura_en_el_orden_del_texto() {
        val r = OcrVitalParser.parsear("120/80 luego 128/85; 70 ppm y 75 lpm")
        assertEquals(120, r.sistolica)
        assertEquals(80, r.diastolica)
        assertEquals(70, r.pulso)
    }

    @Test fun unidad_de_pulso_no_soportada_no_se_interpreta_como_lpm() {
        val r = OcrVitalParser.parsear("Frecuencia 72 bpm")
        assertEquals(null, r.pulso)
    }
}
