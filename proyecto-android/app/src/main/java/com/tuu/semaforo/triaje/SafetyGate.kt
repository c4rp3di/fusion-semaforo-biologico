package com.tuu.semaforo.triaje

/**
 * Bloque 4.1: Safety Gate con SG-001..SG-014 y SG-014-bis del contrato 1.3.0.
 * Logica Tri: una variable null es U y una
 * regla solo se DISPARA si su condicion es T.
 */
object SafetyGate {

    data class Disparo(val id: String)

    val IDS: List<String> = (1..14).map { "SG-%03d".format(it) } + "SG-014-bis"

    /** Todas las reglas disparadas, en orden de id. */
    fun disparadas(
        d: DatosPaciente,
        requiereConfirmacionAnticoagulantes: Boolean = false
    ): List<Disparo> {
        val out = mutableListOf<Disparo>()
        fun add(id: String, t: Tri) { if (t == Tri.T) out.add(Disparo(id)) }

        val pas = d.tensionSistolica?.toDouble()
        val pad = d.tensionDiastolica?.toDouble()
        val pulso = d.ocrPulso?.toDouble()

        add("SG-001", mayorQue(pas, 180.0))
        add("SG-002", mayorQue(pad, 120.0))
        add("SG-003", menorQue(pas, 90.0))
        add("SG-004", menorIgualQue(pulso, 40.0) or mayorIgualQue(pulso, 131.0))
        val si = indiceShock(d)
        add("SG-005", mayorIgualQue(si, 1.0))
        add("SG-006", menorQue(d.ocrGlucosa?.toDouble(), 54.0))
        add("SG-007", menorQue(d.spo2?.toDouble(), 92.0))
        add("SG-008", mayorQue(d.frecuenciaRespiratoria?.toDouble(), 25.0))
        add("SG-009", menorQue(d.spo2?.toDouble(), 92.0) and
                      mayorQue(d.frecuenciaRespiratoria?.toDouble(), 25.0))
        add("SG-010", Tri.of(d.sintomaAsimetriaFacial) or
                      Tri.of(d.sintomaDebilidadBrazo) or
                      Tri.of(d.sintomaDificultadHabla))
        add("SG-011", Tri.of(d.sintomaDolorToracico))
        add("SG-012", Tri.of(d.sintomaReaccionAlergicaGrave))
        add("SG-013", Tri.of(d.sintomaInfeccionSospechada) and menorQue(pas, 90.0))
        add("SG-014", Tri.of(d.tomaAnticoagulantes) and Tri.of(d.sintomaSangradoActivo))
        // SG-014-bis: sangrado activo con anticoagulación desconocida o sin
        // reconfirmación dentro de 30 días => ROJO conservador.
        if (d.sintomaSangradoActivo == true && requiereConfirmacionAnticoagulantes) {
            out.add(Disparo("SG-014-bis"))
        }
        return out
    }

    /** Compatibilidad: primer disparo o null. */
    fun evaluar(
        d: DatosPaciente,
        requiereConfirmacionAnticoagulantes: Boolean = false
    ): Disparo? = disparadas(d, requiereConfirmacionAnticoagulantes).firstOrNull()

    /** Variable derivada: indice_shock = ocr_pulso / tension_sistolica. */
    fun indiceShock(d: DatosPaciente): Double? {
        val pas = d.tensionSistolica ?: return null
        val fc = d.ocrPulso ?: return null
        if (pas <= 0) return null
        return fc.toDouble() / pas.toDouble()
    }
}
