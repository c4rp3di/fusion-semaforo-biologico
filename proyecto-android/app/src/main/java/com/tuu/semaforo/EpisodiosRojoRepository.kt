package com.tuu.semaforo

import android.content.Context
import org.json.JSONObject

/** Persistencia del episodio ROJO: el tiempo por sí solo nunca lo cierra. */
object EpisodiosRojoRepository {
    private const val MODULO = "episodio_rojo"
    private const val DIA_MS = 86_400_000L
    private const val VENTANA_RECIENTE_MS = 72 * DIA_MS
    private const val FALLBACK_CIERRE_MS = DIA_MS

    data class Estado(
        val abierto: Boolean = false,
        val episodioId: String? = null,
        val abiertoDesdeMs: Long? = null,
        val acuseMs: Long? = null,
        val cerradoMs: Long? = null,
        val recienteHastaMs: Long? = null
    )

    fun estado(context: Context, nowMs: Long = System.currentTimeMillis()): Estado {
        val eventos = BuzonCentral.listarEventos(context, modulo = MODULO, limite = 5000)
        val ultimo = eventos.firstOrNull { evento ->
            runCatching { JSONObject(evento.json).optString("estado") in setOf("abierto", "cerrado") }
                .getOrDefault(false)
        } ?: return Estado()
        return try {
            val json = JSONObject(ultimo.json)
            val id = json.optString("episodioId").takeIf { it.isNotBlank() }
            when (json.optString("estado")) {
                "abierto" -> {
                    val acuse = if (id == null) null else eventos.asSequence()
                        .mapNotNull { runCatching { JSONObject(it.json) }.getOrNull() }
                        .firstOrNull { it.optString("tipo") == "acuse" && it.optString("episodioId") == id }
                        ?.optLong("timestampMs")
                    Estado(true, id, json.optLong("timestampMs"), acuse)
                }
                "cerrado" -> {
                    val cierre = json.optLong("timestampMs")
                    Estado(
                        abierto = false,
                        episodioId = id,
                        abiertoDesdeMs = json.optLong("abiertoDesdeMs").takeIf { it > 0L },
                        cerradoMs = cierre,
                        recienteHastaMs = (cierre + VENTANA_RECIENTE_MS).takeIf { it > nowMs }
                    )
                }
                else -> Estado()
            }
        } catch (_: Exception) { Estado() }
    }

    fun acusar(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val actual = estado(context, nowMs)
        val id = actual.episodioId ?: return false
        if (!actual.abierto || actual.acuseMs != null) return false
        return BuzonCentral.insertar(
            context,
            JSONObject().put("modulo", MODULO).put("tipo", "acuse")
                .put("episodioId", id).put("timestampMs", nowMs).toString()
        )
    }

    /** Llamar tras cada evaluación determinista y su validación de vigencia. */
    fun actualizarTrasEvaluacion(
        context: Context,
        nivel: String,
        evaluacionValida: Boolean,
        motivo: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Estado {
        var actual = estado(context, nowMs)
        if (nivel == "ROJO") {
            if (!actual.abierto) {
                val id = nowMs.toString()
                BuzonCentral.insertar(
                    context,
                    JSONObject().put("modulo", MODULO).put("estado", "abierto")
                        .put("episodioId", id).put("timestampMs", nowMs)
                        .put("motivo", motivo ?: JSONObject.NULL).toString()
                )
                actual = estado(context, nowMs)
            }
            return actual
        }
        if (!actual.abierto) return actual

        val reevaluacionNoRoja = evaluacionValida && nivel in setOf("VERDE", "AMARILLO")
        val fallback24hTrasAcuse = actual.acuseMs?.let { nowMs - it >= FALLBACK_CIERRE_MS } == true
        if (actual.acuseMs != null && (reevaluacionNoRoja || fallback24hTrasAcuse)) {
            BuzonCentral.insertar(
                context,
                JSONObject().put("modulo", MODULO).put("estado", "cerrado")
                    .put("episodioId", actual.episodioId).put("timestampMs", nowMs)
                    .put("abiertoDesdeMs", actual.abiertoDesdeMs ?: JSONObject.NULL)
                    .put("motivoCierre", if (reevaluacionNoRoja) "REEVALUACION_NO_ROJA" else "FALLBACK_24H_TRAS_ACUSE")
                    .toString()
            )
            actual = estado(context, nowMs)
        }
        return actual
    }
}
