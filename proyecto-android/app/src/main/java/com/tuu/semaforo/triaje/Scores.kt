package com.tuu.semaforo.triaje

/**
 * Bloque 4.0, paso 3: scores clinicos con bounded-calcs. Cada item aporta
 * score_min y score_max (los items U aportan su rango completo); si
 * min == max el score se resuelve, si no es INDETERMINADO.
 * STUB honesto: hasta recibir los JSON finales, ningun score es calculable
 * y todos se declaran indeterminados.
 */
object Scores {

    data class Bounded(val min: Int, val max: Int) {
        val resuelto: Boolean get() = min == max
    }

    val IDS: List<String> = listOf("SHOCK_INDEX", "NEWS2", "QSOFA", "CURB65", "SIRS")

    /** null = score INDETERMINADO (no calculable con los datos actuales). */
    fun calcular(id: String, d: DatosPaciente): Bounded? = when (id) {
        // SHOCK_INDEX/NEWS2/QSOFA/CURB65/SIRS: pendientes de los JSON finales
        else -> null
    }
}
