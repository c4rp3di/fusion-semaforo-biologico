package com.tuu.semaforo.triaje

/**
 * Selección de la última medida admisible para el motor.
 * La caducidad se conserva solo como metadato de UI y nunca entra en `vigentes`.
 */
internal object MedidasSnapshotPolicy {
    data class Resultado(
        val vigentes: Map<String, Medida>,
        val caducadas: Set<String>
    )

    fun seleccionar(
        candidatas: Map<String, List<Medida>>,
        nowMs: Long,
        elapsedRealtimeMs: Long?,
        bootCount: Int?
    ): Resultado {
        val vigentes = linkedMapOf<String, Medida>()
        val caducadas = linkedSetOf<String>()
        candidatas.forEach { (variable, lista) ->
            val ordenadas = lista.sortedByDescending { it.timestampMs }
            val elegida = ordenadas.firstOrNull { medida ->
                variable in Sanitizador.sanitizar(
                    mapOf(variable to medida), nowMs, elapsedRealtimeMs, bootCount
                ).medidasValidas
            }
            if (elegida != null) {
                vigentes[variable] = elegida
            } else {
                val masReciente = ordenadas.firstOrNull()
                val motivo = masReciente?.let { medida ->
                    Sanitizador.sanitizar(
                        mapOf(variable to medida), nowMs, elapsedRealtimeMs, bootCount
                    ).descartadas[variable]
                }
                if (motivo == "MEDIDA_CADUCADA") caducadas.add(variable)
            }
        }
        return Resultado(vigentes.toMap(), caducadas.toSet())
    }
}
