package com.tuu.semaforo.ui

enum class MedPsyEstadoUi { INACTIVO, BASICA, GENERANDO, CANCELADO, FALLBACK, EXITO }

data class MedPsyUiState(
    val estado: MedPsyEstadoUi = MedPsyEstadoUi.INACTIVO,
    val texto: String? = null,
    val fuente: String? = null,
    val salidaCruda: String? = null,
    val mostrarSalidaCruda: Boolean = false
) {
    fun iniciar() = copy(estado = MedPsyEstadoUi.GENERANDO, texto = null, fuente = null, salidaCruda = null)
    fun cancelar() = copy(estado = MedPsyEstadoUi.CANCELADO, texto = "Explicación cancelada.", fuente = "CANCELADA")
    fun alternarSalidaCruda(mostrar: Boolean) = copy(mostrarSalidaCruda = mostrar)
}
