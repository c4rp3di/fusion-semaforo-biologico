package com.tuu.semaforo.triaje

import java.time.LocalDate

/**
 * Punto de entrada del contrato 1.3.0: primero sanea metadatos de cada
 * captura y después invoca el motor determinista ya existente.
 */
class EvaluadorTriaje130(
    private val motor: TriajeEngine = TriajeEngine()
) {
    data class Resultado(
        val triaje: ResultadoTriaje,
        val sanitizacion: Sanitizador.Resultado
    )

    fun evaluar(
        medidas: Map<String, Medida?>,
        nowMs: Long,
        elapsedRealtimeMs: Long? = null,
        bootCount: Int? = null,
        hoy: LocalDate = LocalDate.now()
    ): Resultado {
        val saneado = Sanitizador.sanitizar(
            medidas = medidas,
            nowMs = nowMs,
            elapsedRealtimeMs = elapsedRealtimeMs,
            bootCount = bootCount,
            hoy = hoy
        )
        return Resultado(
            triaje = motor.evaluar(\n                saneado.datos,\n                requiereConfirmacionAnticoagulantes = saneado.requiereConfirmacionAnticoagulantes\n            ),
            sanitizacion = saneado
        )
    }
}
