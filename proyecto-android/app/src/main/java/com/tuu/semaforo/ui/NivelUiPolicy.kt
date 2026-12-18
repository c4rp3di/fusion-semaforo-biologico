package com.tuu.semaforo.ui

/** Prioridad de estados de presentación; no calcula ni modifica el resultado clínico. */
internal object NivelUiPolicy {
    fun resolver(
        nivelMotor: String,
        onboardingCompleto: Boolean,
        hayMedidasClinicasVigentes: Boolean,
        hayMedidasClinicasCaducadas: Boolean,
        episodioRojoAbierto: Boolean
    ): NivelUi {
        if (!onboardingCompleto && !hayMedidasClinicasVigentes) return NivelUi.VACIO
        if (episodioRojoAbierto || nivelMotor == "ROJO") return NivelUi.ROJO
        if (!hayMedidasClinicasVigentes && hayMedidasClinicasCaducadas) return NivelUi.DESACTUALIZADO
        return when (nivelMotor) {
            "VERDE" -> NivelUi.VERDE
            "AMARILLO" -> NivelUi.AMARILLO
            "ABSTENCION_MENOR" -> NivelUi.ABSTENCION_MENOR
            else -> NivelUi.INDETERMINADO
        }
    }
}
