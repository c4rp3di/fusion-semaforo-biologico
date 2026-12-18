package com.tuu.semaforo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SemaforoNavegacionTest {
    @Test
    fun solo_expone_secciones_implementadas() {
        assertEquals(
            listOf(
                SeccionUi.PANEL to "Panel",
                SeccionUi.HISTORIAL to "Historial",
                SeccionUi.AJUSTES to "Ajustes"
            ),
            seccionesNavegacionDisponibles()
        )
    }

    @Test
    fun chat_no_se_ofrece_mientras_no_exista_implementacion() {
        assertEquals(false, seccionesNavegacionDisponibles().any { it.first.name == "CHAT" })
    }
}
