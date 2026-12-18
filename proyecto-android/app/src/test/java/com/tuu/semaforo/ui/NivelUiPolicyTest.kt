package com.tuu.semaforo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NivelUiPolicyTest {
    @Test fun sin_onboarding_ni_datos_permanece_vacio() {
        assertEquals(NivelUi.VACIO, NivelUiPolicy.resolver("INDETERMINADO", false, false, false, false, false))
    }
    @Test fun caducidad_sin_medidas_actuales_muestra_desactualizado() {
        assertEquals(NivelUi.DESACTUALIZADO, NivelUiPolicy.resolver("INDETERMINADO", true, false, false, true, false))
    }
    @Test fun medidas_actuales_impiden_etiqueta_desactualizado() {
        assertEquals(NivelUi.AMARILLO, NivelUiPolicy.resolver("AMARILLO", true, true, true, true, false))
    }
    @Test fun rojo_abierto_tiene_prioridad_sobre_datos_caducados() {
        assertEquals(NivelUi.ROJO, NivelUiPolicy.resolver("INDETERMINADO", true, false, false, true, true))
    }
    @Test fun rojo_del_motor_se_muestra_aunque_no_haya_episodio_persistido() {
        assertEquals(NivelUi.ROJO, NivelUiPolicy.resolver("ROJO", true, false, false, true, false))
    }
    @Test fun abstencion_menor_prevalece_sobre_caducidad_de_otras_medidas() {
        assertEquals(
            NivelUi.ABSTENCION_MENOR,
            NivelUiPolicy.resolver("ABSTENCION_MENOR", true, true, false, true, false)
        )
    }

    @Test fun estados_del_motor_se_conservan_si_no_hay_caducidad_global() {
        assertEquals(NivelUi.VERDE, NivelUiPolicy.resolver("VERDE", true, true, true, false, false))
        assertEquals(NivelUi.ABSTENCION_MENOR, NivelUiPolicy.resolver("ABSTENCION_MENOR", true, true, false, true, false))
        assertEquals(NivelUi.INDETERMINADO, NivelUiPolicy.resolver("INDETERMINADO", true, false, false, false, false))
    }
}
