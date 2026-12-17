package com.tuu.semaforo

import java.util.concurrent.CopyOnWriteArrayList

/** Sesión cancelable compartida por el servicio y los motores de captura. */
class CaptureSession {
    private class Entrada(private val accion: () -> Unit) {
        private var ejecutada = false
        @Synchronized fun ejecutar() {
            if (ejecutada) return
            ejecutada = true
            runCatching { accion() }
        }
        @Synchronized fun desactivar() { ejecutada = true }
    }

    private val lock = Any()
    @Volatile private var canceladaInterna = false
    private val acciones = CopyOnWriteArrayList<Entrada>()
    val cancelada: Boolean get() = canceladaInterna

    fun alCancelar(accion: () -> Unit): AutoCloseable {
        val entrada = Entrada(accion)
        val ejecutarAhora = synchronized(lock) {
            if (canceladaInterna) true else {
                acciones.add(entrada)
                false
            }
        }
        if (ejecutarAhora) entrada.ejecutar()
        return AutoCloseable {
            synchronized(lock) { acciones.remove(entrada) }
            entrada.desactivar()
        }
    }

    /** Ejecuta una operación indivisible respecto a cancelar(). */
    fun ejecutarSiActiva(accion: () -> Unit): Boolean = synchronized(lock) {
        if (canceladaInterna) false else {
            accion()
            true
        }
    }

    fun cancelar() {
        val pendientes = synchronized(lock) {
            if (canceladaInterna) return
            canceladaInterna = true
            acciones.toList().also { acciones.clear() }
        }
        pendientes.forEach { it.ejecutar() }
    }
}
