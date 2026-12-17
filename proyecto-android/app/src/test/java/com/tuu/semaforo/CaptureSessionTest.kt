package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CaptureSessionTest {
    @Test fun cancelacionEjecutaCadaRecursoUnaVez() {
        val sesion = CaptureSession()
        val llamadas = AtomicInteger(0)
        sesion.alCancelar { llamadas.incrementAndGet() }
        sesion.cancelar()
        sesion.cancelar()
        assertTrue(sesion.cancelada)
        assertEquals(1, llamadas.get())
    }

    @Test fun registroPosteriorALaCancelacionSeEjecutaInmediatamente() {
        val sesion = CaptureSession()
        sesion.cancelar()
        val llamadas = AtomicInteger(0)
        sesion.alCancelar { llamadas.incrementAndGet() }
        assertEquals(1, llamadas.get())
    }

    @Test fun cerrarRegistroEvitaEjecutarLaAccion() {
        val sesion = CaptureSession()
        val llamadas = AtomicInteger(0)
        val registro = sesion.alCancelar { llamadas.incrementAndGet() }
        registro.close()
        sesion.cancelar()
        assertEquals(0, llamadas.get())
    }

    @Test fun cancelacionBloqueaOperacionesPendientes() {
        val sesion = CaptureSession()
        val llamadas = AtomicInteger(0)
        sesion.cancelar()
        val ejecutada = sesion.ejecutarSiActiva { llamadas.incrementAndGet() }
        assertFalse(ejecutada)
        assertEquals(0, llamadas.get())
    }

    @Test fun operacionActivaSeEjecuta() {
        val sesion = CaptureSession()
        val llamadas = AtomicInteger(0)
        val ejecutada = sesion.ejecutarSiActiva { llamadas.incrementAndGet() }
        assertTrue(ejecutada)
        assertEquals(1, llamadas.get())
    }
}
