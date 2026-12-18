package com.tuu.semaforo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persistencia del episodio ROJO: el tiempo por sí solo nunca lo cierra. */
object EpisodiosRojoRepository {
    private const val MODULO = "episodio_rojo"
    private const val DIA_MS = 86_400_000L
    private const val VENTANA_RECIENTE_MS = 72 * DIA_MS

    data class Estado(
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

    private fun texto(json: JSONObject, campo: String): String? =
        if (!json.has(campo) || json.isNull(campo)) null
        else json.optString(campo).takeIf { it.isNotBlank() && it != "null" }

    private fun numero(json: JSONObject, campo: String): Long? =
        if (!json.has(campo) || json.isNull(campo)) null else json.optLong(campo)

    fun estado(context: Context, nowMs: Long = System.currentTimeMillis()): Estado {
        val eventos = BuzonCentral.listarEventos(context, modulo = MODULO, limite = 5000)
        val persistidos = eventos.mapNotNull { evento ->
            runCatching {
                val json = JSONObject(evento.json)
                EpisodioRojoPolicy.EventoPersistido(
                    id = evento.id,
                    fechaMs = evento.fechaMs,
                    estado = texto(json, "estado"),
                    tipo = texto(json, "tipo"),
                    episodioId = texto(json, "episodioId"),
                    timestampMs = numero(json, "timestampMs"),
                    abiertoDesdeMs = numero(json, "abiertoDesdeMs"),
                    acuseMs = numero(json, "acuseMs"),
                    cierreMs = numero(json, "cierreMs"),
                    tipoAcuse = texto(json, "tipoAcuse"),
                    cerradoPor = texto(json, "cerradoPor"),
                    motivoCierre = texto(json, "motivoCierre"),
                    reglasDisparadas = json.optJSONArray("reglasDisparadas")?.let { array ->
                        (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }
                    } ?: emptyList()
                )
            }.getOrNull()
        }
        val reconstruido = EpisodioRojoPolicy.reconstruirEstado(persistidos, nowMs)
        return Estado(
            abierto = reconstruido.abierto,
            episodioId = reconstruido.episodioId,
            abiertoDesdeMs = reconstruido.abiertoDesdeMs,
            acuseMs = reconstruido.acuseMs,
            cierreMs = reconstruido.cierreMs,
            recienteHastaMs = reconstruido.recienteHastaMs,
            tipoAcuse = reconstruido.tipoAcuse,
            cerradoPor = reconstruido.cerradoPor,
            reglasDisparadas = reconstruido.reglasDisparadas
        )
    }

    fun acusar(context: Context, nowMs: Long = System.currentTimeMillis(), tipoAcuse: String = "LECTURA"): Boolean {
        val tipoValidado = EpisodioRojoPolicy.tipoAcuseValido(tipoAcuse) ?: return false
        val actual = estado(context, nowMs)
        val id = actual.episodioId ?: return false
        if (!actual.abierto || actual.acuseMs != null) return false
        return BuzonCentral.insertar(
            context,
            JSONObject().put("modulo", MODULO).put("tipo", "acuse")
                .put("episodioId", id).put("timestampMs", nowMs)
                .put("tipoAcuse", tipoValidado).toString()
        )
    }

    /** Registra nuevos disparadores ROJOS y solo cierra tras acción explícita o fallback. */
    fun actualizarTrasEvaluacion(
        context: Context,
        nivel: String,
        reevaluacionSolicitada: Boolean,
        reevaluacionCompleta: Boolean,
        motivo: String?,
        reglasDisparadasActuales: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): Estado {
        var actual = estado(context, nowMs)
        if (nivel == "ROJO") {
            val reglasUnidas = if (actual.abierto) {
                (actual.reglasDisparadas + reglasDisparadasActuales).toSortedSet()
            } else reglasDisparadasActuales.toSortedSet()
            if (!actual.abierto) {
                val id = nowMs.toString()
                val array = JSONArray().apply { reglasUnidas.forEach { put(it) } }
                BuzonCentral.insertar(
                    context,
                    JSONObject().put("modulo", MODULO).put("estado", "abierto")
                        .put("episodioId", id).put("timestampMs", nowMs)
                        .put("motivo", motivo ?: JSONObject.NULL)
                        .put("reglasDisparadas", array).toString()
                )
                actual = estado(context, nowMs)
            } else if (reglasUnidas != actual.reglasDisparadas) {
                val array = JSONArray().apply { reglasUnidas.forEach { put(it) } }
                BuzonCentral.insertar(
                    context,
                    JSONObject().put("modulo", MODULO).put("tipo", "reglas_actualizadas")
                        .put("episodioId", actual.episodioId).put("timestampMs", nowMs)
                        .put("reglasDisparadas", array).toString()
                )
                actual = estado(context, nowMs)
            }
            return actual
        }
        if (!actual.abierto) return actual

        val decision = EpisodioRojoPolicy.decidirCierre(
            nivel, reevaluacionSolicitada, reevaluacionCompleta, actual.acuseMs, nowMs
        )
        if (decision != null) {
            val array = JSONArray().apply { actual.reglasDisparadas.sorted().forEach { put(it) } }
            BuzonCentral.insertar(
                context,
                JSONObject().put("modulo", MODULO).put("estado", "cerrado")
                    .put("episodioId", actual.episodioId).put("timestampMs", nowMs)
                    .put("cierreMs", nowMs)
                    .put("abiertoDesdeMs", actual.abiertoDesdeMs ?: JSONObject.NULL)
                    .put("acuseMs", actual.acuseMs ?: JSONObject.NULL)
                    .put("tipoAcuse", actual.tipoAcuse ?: "LECTURA")
                    .put("cerradoPor", decision.cerradoPor)
                    .put("motivoCierre", decision.motivo)
                    .put("reglasDisparadas", array)
                    .toString()
            )
            actual = estado(context, nowMs)
        }
        return actual
    }
}
