package com.tuu.semaforo.triaje

/**
 * Bloque 4.0, paso 4: correlaciones COR-001..COR-006 con logica Tri.
 * Si se disparan, SOLO pueden subir el nivel final; jamas bajan el nivel
 * fijado por el Safety Gate o los scores. STUB honesto hasta inyeccion.
 */
object Correlations {

    data class Disparo(val id: String)

    val IDS: List<String> = (1..6).map { "COR-%03d".format(it) }

    fun evaluar(d: DatosPaciente): List<Disparo> {
        val salida = mutableListOf<Disparo>()
        for (id in IDS) {
            // COR-001..COR-006: pendientes de los JSON finales (stub: F)
            val resultado: Tri = Tri.F
            if (resultado == Tri.T) salida.add(Disparo(id))
        }
        return salida
    }
}
