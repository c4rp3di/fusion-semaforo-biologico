package com.tuu.semaforo.triaje

/**
 * Bloque 4.0, paso 2: Safety Gate (reglas de rojo inmediato SG-001..SG-014).
 * Estructura lista para recibir las reglas exactas desde los JSON finales.
 * STUB honesto: mientras no lleguen, cada regla devuelve F (no dispara);
 * no se inventa ninguna regla clinica.
 */
object SafetyGate {

    data class Disparo(val id: String)

    val IDS: List<String> = (1..14).map { "SG-%03d".format(it) }

    /** Devuelve el primer disparo T, o null si ninguno (o todo U/F). */
    fun evaluar(d: DatosPaciente): Disparo? {
        for (id in IDS) {
            val resultado: Tri = regla(id, d)
            if (resultado == Tri.T) return Disparo(id)
        }
        return null
    }

    /** Punto unico de inyeccion de reglas (stub: siempre F). */
    private fun regla(id: String, d: DatosPaciente): Tri = when (id) {
        // SG-001..SG-014: pendientes de los JSON finales de Claude
        else -> Tri.F
    }
}
