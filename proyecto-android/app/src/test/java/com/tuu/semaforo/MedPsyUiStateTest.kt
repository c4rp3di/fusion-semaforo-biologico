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
        assertEquals(MedPsyEstadoUi.CANCELANDO, state.estado)
        val final = state.finalizarCancelacion()
        assertEquals(MedPsyEstadoUi.CANCELADO, final.estado)
        assertEquals("Explicación cancelada.", final.texto)
    }
    @Test fun fallback_and_success_are_distinct() {
        val fallback = MedPsyUiState().completar("texto fijo", "FALLBACK")
        val success = MedPsyUiState().completar("texto IA", "MEDPSY", "{}")
        assertEquals(MedPsyEstadoUi.FALLBACK, fallback.estado)
        assertEquals(MedPsyEstadoUi.EXITO, success.estado)
        assertTrue(fallback.estado != success.estado)
    }
    @Test fun timeout_is_explicit_and_waits_for_native_cancellation() {
        val pending = MedPsyUiState(estado = MedPsyEstadoUi.GENERANDO).timeoutPendiente()
        assertEquals(MedPsyEstadoUi.CANCELANDO, pending.estado)
        assertTrue(pending.texto!!.contains("límite de tiempo"))
        val finished = pending.finalizarTimeout()
        assertEquals(MedPsyEstadoUi.TIMEOUT, finished.estado)
        assertTrue(finished.texto!!.contains("180 segundos"))
    }

    @Test fun raw_output_visibility_is_user_controlled() {
        assertEquals(true, MedPsyUiState(salidaCruda = "{}").alternarSalidaCruda(true).mostrarSalidaCruda)
    }
}
