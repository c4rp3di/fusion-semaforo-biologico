package com.tuu.semaforo.triaje

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedidasSnapshotPolicyTest {
    private val now = 1_000_000_000_000L

    private fun medida(
        variable: String,
        valor: Any,
        timestamp: Long,
        procedencia: Procedencia = Procedencia.MANUAL
    ) = Medida(
        valor = valor,
        timestampMs = timestamp,
        procedencia = procedencia,
        ttlMs = CatalogoMedidas.todas.getValue(variable).ttlMs
    )

    @Test fun medida_caducada_se_separa_y_no_se_entrega_al_motor() {
        val caducada = medida("spo2", 93, now - 4 * CatalogoMedidas.HORA - 1L)
        val resultado = MedidasSnapshotPolicy.seleccionar(
            mapOf("spo2" to listOf(caducada)), now, null, null
        )
        assertFalse(resultado.vigentes.containsKey("spo2"))
        assertTrue(resultado.caducadas.contains("spo2"))
    }

    @Test fun una_medida_vigente_anterior_se_conserva_si_la_mas_reciente_es_invalida() {
        val recienteInvalida = medida(
            "spo2", 93, now - 1_000L, Procedencia.SENSOR_MOVIL
        )
        val vigenteAnterior = medida("spo2", 94, now - CatalogoMedidas.HORA)
        val resultado = MedidasSnapshotPolicy.seleccionar(
            mapOf("spo2" to listOf(recienteInvalida, vigenteAnterior)), now, null, null
        )
        assertEquals(94, resultado.vigentes["spo2"]?.valor)
        assertFalse(resultado.caducadas.contains("spo2"))
    }

    @Test fun procedencia_invalida_no_se_marca_como_caducidad() {
        val invalida = medida("spo2", 93, now - 1_000L, Procedencia.SENSOR_MOVIL)
        val resultado = MedidasSnapshotPolicy.seleccionar(
            mapOf("spo2" to listOf(invalida)), now, null, null
        )
        assertFalse(resultado.vigentes.containsKey("spo2"))
        assertFalse(resultado.caducadas.contains("spo2"))
    }

    @Test fun confirmacion_persistente_no_se_marca_caducada_por_ttl() {
        val persistente = medida("toma_anticoagulantes", false, now - 365 * CatalogoMedidas.DIA)
        val resultado = MedidasSnapshotPolicy.seleccionar(
            mapOf("toma_anticoagulantes" to listOf(persistente)), now, null, null
        )
        assertTrue(resultado.vigentes.containsKey("toma_anticoagulantes"))
        assertFalse(resultado.caducadas.contains("toma_anticoagulantes"))
    }
}
