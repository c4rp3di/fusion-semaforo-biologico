package com.tuu.semaforo.ui

enum class MedPsyEstadoUi { INACTIVO, BASICA, GENERANDO, CANCELANDO, CANCELADO, TIMEOUT, FALLBACK, EXITO }

data class MedPsyUiState(
    val estado: MedPsyEstadoUi = MedPsyEstadoUi.INACTIVO,
    val texto: String? = null,
    val fuente: String? = null,
    val salidaCruda: String? = null,
    val mostrarSalidaCruda: Boolean = false
) {
    fun iniciar() = copy(estado = MedPsyEstadoUi.GENERANDO, texto = null, fuente = null, salidaCruda = null)
    fun cancelar() = copy(estado = MedPsyEstadoUi.CANCELANDO, texto = "Cancelando explicación…", fuente = "CANCELANDO")
    fun finalizarCancelacion() = copy(estado = MedPsyEstadoUi.CANCELADO, texto = "Explicación cancelada.", fuente = "CANCELADA")
    fun timeoutPendiente() = copy(
        estado = MedPsyEstadoUi.CANCELANDO,
        texto = "Se agotó el límite de tiempo. Deteniendo la inferencia local…",
        fuente = "TIMEOUT_PENDING"
    )
    fun finalizarTimeout() = copy(
        estado = MedPsyEstadoUi.TIMEOUT,
        texto = "La explicación superó el límite de 180 segundos y se canceló. El nivel del semáforo no ha cambiado.",
        fuente = "TIMEOUT"
    )
    fun completar(texto: String, fuente: String, salidaCruda: String? = null) = copy(
        estado = if (fuente == "FALLBACK") MedPsyEstadoUi.FALLBACK else MedPsyEstadoUi.EXITO,
        texto = texto, fuente = fuente, salidaCruda = salidaCruda
    )
    fun fallback(texto: String) = copy(estado = MedPsyEstadoUi.FALLBACK, texto = texto, fuente = "FALLBACK")
    fun alternarSalidaCruda(mostrar: Boolean) = copy(mostrarSalidaCruda = mostrar)
}
