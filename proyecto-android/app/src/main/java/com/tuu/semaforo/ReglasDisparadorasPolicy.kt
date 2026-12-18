package com.tuu.semaforo

import com.tuu.semaforo.triaje.DatosPaciente
import com.tuu.semaforo.triaje.SafetyGate
import com.tuu.semaforo.triaje.Scores

/**
 * Conserva la trazabilidad de los disparadores que abrieron un episodio ROJO.
 * No duplica umbrales: reutiliza SafetyGate y Scores del motor determinista.
 */
internal object ReglasDisparadorasPolicy {

    fun detectar(
        datos: DatosPaciente,
        requiereConfirmacionAnticoagulantes: Boolean
    ): Set<String> {
        val safety = SafetyGate.disparadas(datos, requiereConfirmacionAnticoagulantes)
            .map { it.id }
            .toSet()
        if (safety.isNotEmpty()) return safety

        return Scores.IDS.filter { id ->
            Scores.calcular(id, datos)?.nivelMin == Scores.ROJO
        }.toSet()
    }

    /**
     * Solo permite cierre por reevaluación si se conocen las entradas necesarias
     * para cada disparador original y ya no queda ninguna señal ROJA activa.
     * Un episodio legacy sin IDs queda abierto hasta el fallback temporal.
     */
    fun reevaluacionCompleta(
        reglasOriginales: Set<String>,
        datos: DatosPaciente,
        requiereConfirmacionAnticoagulantes: Boolean
    ): Boolean {
        if (reglasOriginales.isEmpty()) return false
        if (reglasOriginales.any { !esEvaluable(it, datos) }) return false
        val reglasActuales = detectar(datos, requiereConfirmacionAnticoagulantes)
        return reglasActuales.isEmpty() && reglasOriginales.none { it in reglasActuales }
    }

    private fun esEvaluable(id: String, d: DatosPaciente): Boolean = when (id) {
        "SG-001", "SG-003" -> d.tensionSistolica != null
        "SG-002" -> d.tensionDiastolica != null
        "SG-004" -> d.ocrPulso != null
        "SG-005", "SHOCK_INDEX" -> d.tensionSistolica != null && d.ocrPulso != null
        "SG-006" -> d.ocrGlucosa != null
        "SG-007" -> d.spo2 != null
        "SG-008" -> d.frecuenciaRespiratoria != null
        "SG-009" -> d.spo2 != null && d.frecuenciaRespiratoria != null
        "SG-010" -> d.sintomaAsimetriaFacial != null &&
            d.sintomaDebilidadBrazo != null && d.sintomaDificultadHabla != null
        "SG-011" -> d.sintomaDolorToracico != null
        "SG-012" -> d.sintomaReaccionAlergicaGrave != null
        "SG-013" -> d.sintomaInfeccionSospechada != null && d.tensionSistolica != null
        "SG-014" -> d.tomaAnticoagulantes != null && d.sintomaSangradoActivo != null
        "SG-014-bis" -> d.sintomaSangradoActivo != null
        "NEWS2" -> d.frecuenciaRespiratoria != null && d.spo2 != null &&
            d.oxigenoSuplementario != null && d.tensionSistolica != null &&
            d.ocrPulso != null && d.nivelConcienciaAcvpu != null &&
            d.temperatura != null && Scores.calcular("NEWS2", d)?.resuelto == true
        "QSOFA" -> d.frecuenciaRespiratoria != null &&
            d.nivelConcienciaAcvpu != null && d.tensionSistolica != null &&
            Scores.calcular("QSOFA", d)?.resuelto == true
        // CURB65 incluye urea, que el contrato actual no recoge: no se afirma
        // que la reevaluación sea completa mientras ese ítem siga UNKNOWN.
        "CURB65" -> Scores.calcular("CURB65", d)?.resuelto == true
        else -> false
    }
}
