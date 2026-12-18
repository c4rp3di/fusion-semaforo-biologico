package com.tuu.semaforo

/** Política pura del ciclo de vida ROJO. No decide ni modifica el nivel clínico. */
internal object EpisodioRojoPolicy {
    const val TIPO_ACUSE_LECTURA = "LECTURA"
    const val TIPO_ACUSE_IMPLICITO_ANTICOAGULANTES = "IMPLICITO_RESPUESTA_ANTICOAGULANTES"

    fun tipoAcuseValido(tipo: String): String? = when (tipo) {
        TIPO_ACUSE_LECTURA, TIPO_ACUSE_IMPLICITO_ANTICOAGULANTES -> tipo
        else -> null
    }

    /** La pregunta solo corresponde al disparo conservador SG-014-bis. */
    fun debePreguntarAnticoagulantes(
        nivel: String,
        sangradoActivo: Boolean?,
        requiereConfirmacionAnticoagulantes: Boolean
    ): Boolean = nivel == "ROJO" && sangradoActivo == true && requiereConfirmacionAnticoagulantes
    const val CERRADO_POR_REEVALUACION = "REEVALUACION"
    const val CERRADO_POR_FALLBACK = "FALLBACK_24H"
    const val MOTIVO_REEVALUACION = "REEVALUACION_NO_ROJA"
    const val MOTIVO_FALLBACK = "FALLBACK_24H_TRAS_ACUSE"
    const val VENTANA_FALLBACK_MS = 86_400_000L

    data class DecisionCierre(val cerradoPor: String, val motivo: String)

    const val VENTANA_ROJO_RECIENTE_MS = 72L * 86_400_000L

    data class EventoPersistido(
        val id: Long,
        val fechaMs: Long,
        val estado: String? = null,
        val tipo: String? = null,
        val episodioId: String? = null,
        val timestampMs: Long? = null,
        val abiertoDesdeMs: Long? = null,
        val acuseMs: Long? = null,
        val cierreMs: Long? = null,
        val tipoAcuse: String? = null,
        val cerradoPor: String? = null,
        val motivoCierre: String? = null,
        val reglasDisparadas: List<String> = emptyList()
    )

    data class EstadoReconstruido(
        val abierto: Boolean = false,
        val episodioId: String? = null,
        val abiertoDesdeMs: Long? = null,
        val acuseMs: Long? = null,
        val cierreMs: Long? = null,
        val recienteHastaMs: Long? = null,
        val tipoAcuse: String? = null,
        val cerradoPor: String? = null,
        val reglasDisparadas: Set<String> = emptySet()
    )

    /**
     * Reconstruye el último episodio usando fecha de inserción y, en empate,
     * el id AUTOINCREMENT de Eventos. Un acuse solo se asocia a su episodio.
     */
    fun reconstruirEstado(eventos: List<EventoPersistido>, ahoraMs: Long): EstadoReconstruido {
        val ordenados = eventos.sortedWith(
            compareByDescending<EventoPersistido> { it.fechaMs }.thenByDescending { it.id }
        )
        val ultimo = ordenados.firstOrNull { it.estado == "abierto" || it.estado == "cerrado" }
            ?: return EstadoReconstruido()
        val id = ultimo.episodioId?.takeIf { it.isNotBlank() }
        val acuse = if (id == null) null else ordenados.firstOrNull {
            it.tipo == "acuse" && it.episodioId == id
        }
        val acuseMs = acuse?.timestampMs ?: ultimo.acuseMs
        val tipoAcuse = acuse?.tipoAcuse?.takeIf { it.isNotBlank() }
            ?: if (acuse != null) TIPO_ACUSE_LECTURA
            else ultimo.tipoAcuse?.takeIf { it.isNotBlank() }
        val reglasDisparadas = if (id == null) emptySet() else ordenados
            .filter { it.episodioId == id }
            .flatMap { it.reglasDisparadas }
            .filter { it.isNotBlank() }
            .toSet()

        return when (ultimo.estado) {
            "abierto" -> EstadoReconstruido(
                abierto = true,
                episodioId = id,
                abiertoDesdeMs = ultimo.timestampMs ?: ultimo.abiertoDesdeMs ?: ultimo.fechaMs,
                acuseMs = acuseMs,
                tipoAcuse = tipoAcuse,
                reglasDisparadas = reglasDisparadas
            )
            "cerrado" -> {
                val cierre = ultimo.cierreMs ?: ultimo.timestampMs ?: ultimo.fechaMs
                val cerradoPor = ultimo.cerradoPor?.takeIf { it.isNotBlank() }
                    ?: when (ultimo.motivoCierre) {
                        MOTIVO_REEVALUACION -> CERRADO_POR_REEVALUACION
                        MOTIVO_FALLBACK -> CERRADO_POR_FALLBACK
                        else -> null
                    }
                EstadoReconstruido(
                    abierto = false,
                    episodioId = id,
                    abiertoDesdeMs = ultimo.abiertoDesdeMs,
                    acuseMs = acuseMs,
                    cierreMs = cierre,
                    recienteHastaMs = runCatching {
                        Math.addExact(cierre, VENTANA_ROJO_RECIENTE_MS)
                    }.getOrDefault(Long.MAX_VALUE).takeIf { it > ahoraMs },
                    tipoAcuse = tipoAcuse,
                    cerradoPor = cerradoPor,
                    reglasDisparadas = reglasDisparadas
                )
            }
            else -> EstadoReconstruido()
        }
    }

    /**
     * REEVALUACION tiene prioridad si coincide temporalmente con el fallback.
     * Sin acuse no se cierra automáticamente.
     */
    fun decidirCierre(
        nivel: String,
        reevaluacionSolicitada: Boolean,
        reevaluacionCompleta: Boolean,
        acuseMs: Long?,
        ahoraMs: Long
    ): DecisionCierre? {
        if (acuseMs == null) return null
        if (reevaluacionSolicitada && reevaluacionCompleta && nivel in setOf("VERDE", "AMARILLO")) {
            return DecisionCierre(CERRADO_POR_REEVALUACION, MOTIVO_REEVALUACION)
        }
        if (ahoraMs - acuseMs >= VENTANA_FALLBACK_MS) {
            return DecisionCierre(CERRADO_POR_FALLBACK, MOTIVO_FALLBACK)
        }
        return null
    }
}
