package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodioRojoPolicyTest {
    private val acuse = 1_000_000L
    @Test fun no_cierra_sin_acuse() { assertNull(EpisodioRojoPolicy.decidirCierre("VERDE", true, null, acuse + 99_000_000L)) }
    @Test fun reevaluacion_valida_cierra_con_cerrado_por_reevaluacion() {
        val d = EpisodioRojoPolicy.decidirCierre("AMARILLO", true, acuse, acuse + 1_000L)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_REEVALUACION, d?.cerradoPor)
        assertEquals(EpisodioRojoPolicy.MOTIVO_REEVALUACION, d?.motivo)
    }
    @Test fun reevaluacion_roja_o_invalida_no_cierra_antes_del_fallback() {
        assertNull(EpisodioRojoPolicy.decidirCierre("ROJO", true, acuse, acuse + 1_000L))
        assertNull(EpisodioRojoPolicy.decidirCierre("VERDE", false, acuse, acuse + 1_000L))
    }
    @Test fun fallback_no_se_activa_antes_de_24_horas_desde_el_acuse() {
        assertNull(EpisodioRojoPolicy.decidirCierre("INDETERMINADO", false, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS - 1L))
    }
    @Test fun fallback_se_activa_a_las_24_horas_desde_el_acuse() {
        val d = EpisodioRojoPolicy.decidirCierre("INDETERMINADO", false, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_FALLBACK, d?.cerradoPor)
        assertEquals(EpisodioRojoPolicy.MOTIVO_FALLBACK, d?.motivo)
    }
    @Test fun desempate_prioriza_reevaluacion_frente_a_fallback() {
        val d = EpisodioRojoPolicy.decidirCierre("VERDE", true, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_REEVALUACION, d?.cerradoPor)
    }
    @Test fun tipo_de_acuse_por_defecto_es_lectura() { assertEquals("LECTURA", EpisodioRojoPolicy.TIPO_ACUSE_LECTURA) }
    @Test fun acepta_solo_los_dos_tipos_de_acuse_documentados() {
        assertEquals("LECTURA", EpisodioRojoPolicy.tipoAcuseValido("LECTURA"))
        assertEquals("IMPLICITO_RESPUESTA_ANTICOAGULANTES", EpisodioRojoPolicy.tipoAcuseValido("IMPLICITO_RESPUESTA_ANTICOAGULANTES"))
        assertNull(EpisodioRojoPolicy.tipoAcuseValido("OTRO"))
    }
    @Test fun pregunta_anticoagulantes_solo_para_el_disparo_rojo_sg014_bis() {
        assertTrue(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", true, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("AMARILLO", true, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", false, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", true, false))
    }
}
