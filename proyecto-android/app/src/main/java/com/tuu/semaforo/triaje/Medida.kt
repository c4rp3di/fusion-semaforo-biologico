package com.tuu.semaforo.triaje

/**
 * Captura local de una variable. timestampMs es wall-clock UTC en ms.
 * elapsedRealtimeMs y bootCount permiten detectar saltos del reloj dentro
 * del mismo arranque. No contiene ni envía datos fuera del dispositivo.
 */
enum class Procedencia { MANUAL, DISPOSITIVO_BLE, DISPOSITIVO_OCR, SENSOR_MOVIL }

data class Medida(
    val valor: Any?,
    val timestampMs: Long,
    val procedencia: Procedencia,
    val ttlMs: Long?,
    val fuenteValor: String? = null,
    val elapsedRealtimeMs: Long? = null,
    val bootCount: Int? = null
) {
    fun vigente(now: Long): Boolean =
        ttlMs == null || now - timestampMs <= ttlMs
}
