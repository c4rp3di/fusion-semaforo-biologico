package com.tuu.semaforo

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** Sesión cancelable compartida por el servicio y los motores de captura. */
class CaptureSession {
    private class Entrada(private val accion: () -> Unit) {
        private val ejecutada = AtomicBoolean(false)
        fun ejecutar() { if (ejecutada.compareAndSet(false, true)) runCatching { accion() } }
        fun desactivar() { ejecutada.set(true) }
    }

    private val canceladaInterna = AtomicBoolean(false)
    private val acciones = CopyOnWriteArrayList<Entrada>()
    val cancelada: Boolean get() = canceladaInterna.get()

    fun alCancelar(accion: () -> Unit): AutoCloseable {
        val entrada = Entrada(accion)
        if (cancelada) {
            entrada.ejecutar()
        } else {
            acciones.add(entrada)
            if (cancelada && acciones.remove(entrada)) entrada.ejecutar()
        }
        return AutoCloseable {
            acciones.remove(entrada)
            entrada.desactivar()
        }
    }

    fun cancelar() {
        if (!canceladaInterna.compareAndSet(false, true)) return
        acciones.forEach { it.ejecutar() }
        acciones.clear()
    }
}
