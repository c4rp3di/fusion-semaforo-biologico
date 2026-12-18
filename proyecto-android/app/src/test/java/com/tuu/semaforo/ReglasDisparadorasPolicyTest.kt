package com.tuu.semaforo

import com.tuu.semaforo.triaje.DatosPaciente
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasDisparadorasPolicyTest {

    @Test fun no_permite_reevaluar_episodio_legacy_sin_disparadores() {
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                emptySet(), DatosPaciente(tensionSistolica = 120), false
            )
        )
    }

    @Test fun disparador_original_de_sistolica_necesita_dato_actual() {
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-001"), DatosPaciente(), false
            )
        )
        assertTrue(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-001"), DatosPaciente(tensionSistolica = 120), false
            )
        )
    }

    @Test fun no_cierra_si_el_disparador_original_sigue_activo() {
        val datos = DatosPaciente(tensionSistolica = 190)
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-001"), datos, false
            )
        )
    }

    @Test fun una_regla_combinada_exige_todas_sus_entradas() {
        val incompletos = DatosPaciente(sintomaAsimetriaFacial = false)
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-010"), incompletos, false
            )
        )
        val completos = DatosPaciente(
            sintomaAsimetriaFacial = false,
            sintomaDebilidadBrazo = false,
            sintomaDificultadHabla = false
        )
        assertTrue(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-010"), completos, false
            )
        )
    }

    @Test fun una_nueva_regla_roja_impide_cerrar_el_episodio_anterior() {
        val datos = DatosPaciente(tensionSistolica = 120, sintomaDolorToracico = true)
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-001"), datos, false
            )
        )
    }

    @Test fun score_news2_solo_es_evaluable_con_todos_sus_datos() {
        val incompletos = DatosPaciente(frecuenciaRespiratoria = 16)
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("NEWS2"), incompletos, false
            )
        )
        val completos = DatosPaciente(
            frecuenciaRespiratoria = 16,
            spo2 = 98,
            oxigenoSuplementario = false,
            tensionSistolica = 120,
            ocrPulso = 70,
            nivelConcienciaAcvpu = "Alert",
            temperatura = 36.5f
        )
        assertTrue(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("NEWS2"), completos, false
            )
        )
    }

    @Test fun score_curb65_no_se_da_por_completo_mientras_urea_siga_ausente() {
        val datos = DatosPaciente(
            edad = 70,
            frecuenciaRespiratoria = 16,
            nivelConcienciaAcvpu = "Alert",
            tensionSistolica = 120,
            tensionDiastolica = 80
        )
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("CURB65"), datos, false
            )
        )
    }

    @Test fun identificador_desconocido_no_se_cierra_por_reevaluacion() {
        assertFalse(
            ReglasDisparadorasPolicy.reevaluacionCompleta(
                setOf("SG-999"), DatosPaciente(tensionSistolica = 120), false
            )
        )
    }
}
