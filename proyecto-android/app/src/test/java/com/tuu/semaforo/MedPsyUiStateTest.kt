package com.tuu.semaforo

import com.tuu.semaforo.ui.MedPsyEstadoUi
import com.tuu.semaforo.ui.MedPsyUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedPsyUiStateTest {
    @Test fun generating_state_clears_previous_result() {
        val state = MedPsyUiState(estado = MedPsyEstadoUi.EXITO, texto = "anterior").iniciar()
        assertEquals(MedPsyEstadoUi.GENERANDO, state.estado)
        assertNull(state.texto)
    }
    @Test fun cancel_state_is_explicit() {
        val state = MedPsyUiState(estado = MedPsyEstadoUi.GENERANDO).cancelar()
        assertEquals(MedPsyEstadoUi.CANCELADO, state.estado)
        assertEquals("Explicación cancelada.", state.texto)
    }
    @Test fun fallback_and_success_are_distinct() {
        val fallback = MedPsyUiState(estado = MedPsyEstadoUi.FALLBACK, fuente = "FALLBACK")
        val success = MedPsyUiState(estado = MedPsyEstadoUi.EXITO, fuente = "MEDPSY")
        assertTrue(fallback.estado != success.estado)
    }
    @Test fun raw_output_visibility_is_user_controlled() {
        assertEquals(true, MedPsyUiState(salidaCruda = "{}").alternarSalidaCruda(true).mostrarSalidaCruda)
    }
}
