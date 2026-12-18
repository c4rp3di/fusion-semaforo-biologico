package com.tuu.semaforo

/**
 * Orquestador puro del borrado: ejecuta todos los pasos aunque uno falle
 * y devuelve los nombres de los pasos incompletos sin filtrar datos.
 */
internal class BorradoTotalCoordinator(
    private val pasos: List<Pair<String, () -> Boolean>>
) {
    data class Resultado(val completado: Boolean, val fallos: List<String>)

    fun ejecutar(): Resultado {
        val fallos = mutableListOf<String>()
        pasos.forEach { (nombre, accion) ->
            val correcto = runCatching { accion() }.getOrDefault(false)
            if (!correcto) fallos += nombre
        }
        return Resultado(fallos.isEmpty(), fallos)
    }
}
