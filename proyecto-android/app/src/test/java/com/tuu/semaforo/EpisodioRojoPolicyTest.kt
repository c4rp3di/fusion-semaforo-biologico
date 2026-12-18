package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodioRojoPolicyTest {
    private val acuse = 1_000_000L
    @Test fun no_cierra_sin_acuse() { assertNull(EpisodioRojoPolicy.decidirCierre("VERDE", true, true, null, acuse + 99_000_000L)) }
    @Test fun reevaluacion_valida_cierra_con_cerrado_por_reevaluacion() {
        val d = EpisodioRojoPolicy.decidirCierre("AMARILLO", true, true, acuse, acuse + 1_000L)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_REEVALUACION, d?.cerradoPor)
        assertEquals(EpisodioRojoPolicy.MOTIVO_REEVALUACION, d?.motivo)
    }
    @Test fun reevaluacion_roja_o_invalida_no_cierra_antes_del_fallback() {
        assertNull(EpisodioRojoPolicy.decidirCierre("ROJO", true, true, acuse, acuse + 1_000L))
        assertNull(EpisodioRojoPolicy.decidirCierre("VERDE", true, false, acuse, acuse + 1_000L))
    }
    @Test fun fallback_no_se_activa_antes_de_24_horas_desde_el_acuse() {
        assertNull(EpisodioRojoPolicy.decidirCierre("INDETERMINADO", false, false, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS - 1L))
    }
    @Test fun fallback_se_activa_a_las_24_horas_desde_el_acuse() {
        val d = EpisodioRojoPolicy.decidirCierre("INDETERMINADO", false, false, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_FALLBACK, d?.cerradoPor)
        assertEquals(EpisodioRojoPolicy.MOTIVO_FALLBACK, d?.motivo)
    }
    @Test fun desempate_prioriza_reevaluacion_frente_a_fallback() {
        val d = EpisodioRojoPolicy.decidirCierre("VERDE", true, true, acuse, acuse + EpisodioRojoPolicy.VENTANA_FALLBACK_MS)
        assertEquals(EpisodioRojoPolicy.CERRADO_POR_REEVALUACION, d?.cerradoPor)
    }
    @Test fun refresco_automatico_no_cierra_aunque_haya_datos_validos() {
        assertNull(
            EpisodioRojoPolicy.decidirCierre(
                "VERDE", reevaluacionSolicitada = false, reevaluacionCompleta = true,
                acuseMs = acuse, ahoraMs = acuse + 1_000L
            )
        )
    }

    @Test fun reevaluacion_explicita_incompleta_no_cierra() {
        assertNull(
            EpisodioRojoPolicy.decidirCierre(
                "VERDE", reevaluacionSolicitada = true, reevaluacionCompleta = false,
                acuseMs = acuse, ahoraMs = acuse + 1_000L
            )
        )
    }

    @Test fun tipo_de_acuse_por_defecto_es_lectura() { assertEquals("LECTURA", EpisodioRojoPolicy.TIPO_ACUSE_LECTURA) }
    @Test fun acepta_solo_los_dos_tipos_de_acuse_documentados() {
        assertEquals("LECTURA", EpisodioRojoPolicy.tipoAcuseValido("LECTURA"))
        assertEquals("IMPLICITO_RESPUESTA_ANTICOAGULANTES", EpisodioRojoPolicy.tipoAcuseValido("IMPLICITO_RESPUESTA_ANTICOAGULANTES"))
        assertNull(EpisodioRojoPolicy.tipoAcuseValido("OTRO"))
    }
    @Test fun reconstruye_episodio_abierto_y_su_acuse_asociado() {
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 1, fechaMs = 100, estado = "abierto", episodioId = "E1", timestampMs = 90
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 2, fechaMs = 110, tipo = "acuse", episodioId = "E1", timestampMs = 105,
                tipoAcuse = "IMPLICITO_RESPUESTA_ANTICOAGULANTES"
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(eventos, 120)
        assertTrue(estado.abierto)
        assertEquals("E1", estado.episodioId)
        assertEquals(90L, estado.abiertoDesdeMs)
        assertEquals(105L, estado.acuseMs)
        assertEquals("IMPLICITO_RESPUESTA_ANTICOAGULANTES", estado.tipoAcuse)
    }

    @Test fun reconstruye_la_union_de_disparadores_actualizados_del_mismo_episodio() {
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 1, fechaMs = 100, estado = "abierto", episodioId = "E1",
                timestampMs = 90, reglasDisparadas = listOf("SG-001")
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 2, fechaMs = 110, tipo = "reglas_actualizadas", episodioId = "E1",
                timestampMs = 110, reglasDisparadas = listOf("SG-001", "SG-004")
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(eventos, 120)
        assertTrue(estado.abierto)
        assertEquals(setOf("SG-001", "SG-004"), estado.reglasDisparadas)
    }

    @Test fun un_acuse_de_otro_episodio_no_se_asocia() {
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 1, fechaMs = 100, estado = "abierto", episodioId = "E2", timestampMs = 90
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 2, fechaMs = 110, tipo = "acuse", episodioId = "E1", timestampMs = 105
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(eventos, 120)
        assertTrue(estado.abierto)
        assertNull(estado.acuseMs)
        assertNull(estado.tipoAcuse)
    }

    @Test fun desempata_eventos_con_la_misma_fecha_por_id_descendente() {
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 10, fechaMs = 200, estado = "abierto", episodioId = "E1", timestampMs = 190
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 11, fechaMs = 200, estado = "cerrado", episodioId = "E1",
                timestampMs = 200, cierreMs = 200, cerradoPor = "REEVALUACION"
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(eventos, 210)
        assertFalse(estado.abierto)
        assertEquals(200L, estado.cierreMs)
        assertEquals("REEVALUACION", estado.cerradoPor)
    }

    @Test fun reconstruye_cierre_legacy_y_ventana_rojo_reciente() {
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 1, fechaMs = 1_000, estado = "abierto", episodioId = "E1", timestampMs = 900
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 2, fechaMs = 2_000, tipo = "acuse", episodioId = "E1",
                timestampMs = 1_500, tipoAcuse = "LECTURA"
            ),
            EpisodioRojoPolicy.EventoPersistido(
                id = 3, fechaMs = 3_000, estado = "cerrado", episodioId = "E1",
                timestampMs = 3_000, abiertoDesdeMs = 900, motivoCierre = "FALLBACK_24H_TRAS_ACUSE"
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(eventos, 3_001)
        assertFalse(estado.abierto)
        assertEquals(900L, estado.abiertoDesdeMs)
        assertEquals(1_500L, estado.acuseMs)
        assertEquals(3_000L, estado.cierreMs)
        assertEquals("LECTURA", estado.tipoAcuse)
        assertEquals("FALLBACK_24H", estado.cerradoPor)
        assertEquals(3_000L + EpisodioRojoPolicy.VENTANA_ROJO_RECIENTE_MS, estado.recienteHastaMs)
    }

    @Test fun cierre_expirado_no_muestra_chip_rojo_reciente() {
        val cierre = 10_000L
        val eventos = listOf(
            EpisodioRojoPolicy.EventoPersistido(
                id = 1, fechaMs = cierre, estado = "cerrado", episodioId = "E1",
                cierreMs = cierre, cerradoPor = "REEVALUACION"
            )
        )
        val estado = EpisodioRojoPolicy.reconstruirEstado(
            eventos, cierre + EpisodioRojoPolicy.VENTANA_ROJO_RECIENTE_MS
        )
        assertNull(estado.recienteHastaMs)
    }

    @Test fun reconstruccion_vacia_devuelve_estado_cerrado_sin_episodio() {
        val estado = EpisodioRojoPolicy.reconstruirEstado(emptyList(), 1L)
        assertFalse(estado.abierto)
        assertNull(estado.episodioId)
        assertNull(estado.cierreMs)
    }

    @Test fun pregunta_anticoagulantes_solo_para_el_disparo_rojo_sg014_bis() {
        assertTrue(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", true, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("AMARILLO", true, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", false, true))
        assertFalse(EpisodioRojoPolicy.debePreguntarAnticoagulantes("ROJO", true, false))
    }
}
