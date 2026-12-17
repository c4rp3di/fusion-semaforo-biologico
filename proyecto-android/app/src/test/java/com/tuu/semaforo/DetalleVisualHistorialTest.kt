package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetalleVisualHistorialTest {

    @Test
    fun muestraZonaYAbstencionSinAtribuirNormalidad() {
        val detalle = DetalleVisualHistorial.formatear("piel", "NO_EVALUABLE")
        assertTrue(detalle.contains("Zona: Piel"))
        assertTrue(detalle.contains("NO_EVALUABLE"))
        assertTrue(detalle.contains("No indica normalidad"))
        assertTrue(detalle.contains("fotografía no se conserva"))
    }

    @Test
    fun etiquetaLaZonaDeUnasConTextoLegible() {
        assertTrue(DetalleVisualHistorial.formatear("una", "NO_EVALUABLE").contains("Zona: Uña"))
    }

    @Test
    fun zonasDesconocidasNoSeMuestranComoDiagnostico() {
        val detalle = DetalleVisualHistorial.formatear("otra", "NORMAL")
        assertEquals(true, detalle.contains("Zona no identificada"))
        assertTrue(detalle.contains("NO_EVALUABLE"))
        assertTrue(detalle.contains("No indica normalidad"))
    }

    @Test
    fun mensajeDeCapturaExplicaAbstencionYPrivacidad() {
        val mensaje = DetalleVisualHistorial.mensajeCapturaGuardada()
        assertTrue(mensaje.contains("NO_EVALUABLE"))
        assertTrue(mensaje.contains("no indica normalidad"))
        assertTrue(mensaje.contains("fotografía se ha descartado"))
        assertTrue(mensaje.contains("semáforo no cambia"))
    }

}
