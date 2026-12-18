package com.tuu.semaforo.triaje

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.tuu.semaforo.BuzonCentral
import org.json.JSONObject
import java.time.LocalDate

/** Persistencia local cifrada de capturas. Cada lote queda como un evento inmutable. */
object MedidasRepository {
    data class Perfil(val pais: String, val onboardingCompleto: Boolean)

    private fun leerBootCount(context: Context): Int? = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (_: Exception) { null }

    fun guardarOnboarding(
        context: Context,
        fechaNacimiento: String?,
        anioNacimiento: Int?,
        pais: String,
        respuestas: Map<String, String>
    ): Boolean {
        val medidas = linkedMapOf<String, Any>()
        if (fechaNacimiento != null) {
            val fecha = runCatching { LocalDate.parse(fechaNacimiento) }.getOrNull() ?: return false
            if (fecha.isAfter(LocalDate.now())) return false
            medidas["fecha_nacimiento"] = fecha.toString()
        } else if (anioNacimiento != null) {
            if (anioNacimiento !in 1880..LocalDate.now().year) return false
            medidas["anio_nacimiento"] = anioNacimiento
        }
        respuestas.forEach { (variable, respuesta) ->
            when (respuesta) {
                "SI" -> medidas[variable] = true
                "NO" -> medidas[variable] = false
                "UNKNOWN" -> Unit
            }
        }
        val now = System.currentTimeMillis()
        val lote = crearLote(medidas, now, context)
            .put("modulo", "onboarding")
            .put("pais", pais.trim())
            .put("onboardingCompleto", true)
        return BuzonCentral.insertar(context.applicationContext, lote.toString())
    }

    fun guardarMedidas(
        context: Context,
        valores: Map<String, Any>,
        procedencia: Procedencia = Procedencia.MANUAL,
        fuenteValor: String? = null
    ): Boolean {
        if (valores.isEmpty() || valores.keys.any { !CatalogoMedidas.todas.containsKey(it) }) return false
        val now = System.currentTimeMillis()
        val lote = crearLote(valores, now, context, procedencia, fuenteValor)
            .put("modulo", "medidas_lote")
        return BuzonCentral.insertar(context.applicationContext, lote.toString())
    }

    fun guardarMedida(
        context: Context,
        variable: String,
        valor: Any,
        procedencia: Procedencia,
        fuenteValor: String? = null
    ): Boolean = guardarMedidas(context, mapOf(variable to valor), procedencia, fuenteValor)

    private fun crearLote(
        medidas: Map<String, Any>,
        timestampMs: Long,
        context: Context,
        procedencia: Procedencia = Procedencia.MANUAL,
        fuenteValor: String? = null
    ): JSONObject {
        val boot = leerBootCount(context)
        val elapsed = SystemClock.elapsedRealtime()
        val items = JSONObject()
        medidas.forEach { (variable, valor) ->
            val politica = CatalogoMedidas.todas[variable] ?: return@forEach
            items.put(
                variable,
                JSONObject()
                    .put("valor", valor)
                    .put("timestampMs", timestampMs)
                    .put("procedencia", procedencia.name)
                    .put("ttlMs", politica.ttlMs ?: JSONObject.NULL)
                    .put("fuenteValor", fuenteValor ?: JSONObject.NULL)
                    .put("elapsedRealtimeMs", elapsed)
                    .put("bootCount", boot ?: JSONObject.NULL)
            )
        }
        return JSONObject().put("timestampMs", timestampMs).put("medidas", items)
    }

    fun cargarPerfil(context: Context): Perfil? {
        val evento = BuzonCentral.listarEventos(
            context.applicationContext, modulo = "onboarding", limite = 20
        ).firstOrNull() ?: return null
        return try {
            val json = JSONObject(evento.json)
            Perfil(json.optString("pais", ""), json.optBoolean("onboardingCompleto", false))
        } catch (_: Exception) { null }
    }

    /** Snapshot filtrado para el motor y metadatos separados de caducidad para la UI. */
    fun cargarMedidas(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        bootCount: Int? = leerBootCount(context)
    ): Map<String, Medida> = cargarSnapshot(context, nowMs, elapsedRealtimeMs, bootCount).vigentes

    /**
     * Las medidas caducadas se exponen solo como metadato de presentación.
     * Nunca se reenvían al motor: `vigentes` conserva la selección histórica.
     */
    internal fun cargarSnapshot(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        bootCount: Int? = leerBootCount(context)
    ): MedidasSnapshotPolicy.Resultado {
        val candidatas = linkedMapOf<String, MutableList<Medida>>()
        val eventos = BuzonCentral.listarEventos(context.applicationContext, limite = 5000)
        eventos.forEach { evento ->
            try {
                val root = JSONObject(evento.json)
                when (evento.modulo) {
                    "onboarding", "medidas_lote" -> {
                        val obj = root.optJSONObject("medidas") ?: return@forEach
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val item = obj.optJSONObject(key) ?: continue
                            agregar(candidatas, key, item)
                        }
                    }
                    "ocr" -> {
                        val obj = root.optJSONObject("medidas") ?: return@forEach
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val valor = obj.opt(key)
                            if (valor != null && valor != JSONObject.NULL) agregarEventoSensor(candidatas, key, valor, root)
                        }
                    }
                    "voz", "voz_nocturna" -> {
                        val obj = root.optJSONObject("medidas") ?: root.optJSONObject("datos") ?: return@forEach
                        val mapa = mapOf("jitter" to "voz_jitter", "shimmer" to "voz_shimmer", "hnr" to "voz_hnr", "rms" to "voz_rms")
                        mapa.forEach { (origen, destino) ->
                            val valor = obj.opt(origen)
                            if (valor is Number) agregarEventoSensor(candidatas, destino, valor, root)
                        }
                    }
                    "vision" -> {
                        val obj = root.optJSONObject("datos") ?: return@forEach
                        val mapa = mapOf("perclos" to "vision_perclos", "tension" to "vision_tension_mandibular", "vfc" to "vision_vfc")
                        mapa.forEach { (origen, destino) ->
                            val valor = obj.opt(origen)
                            if (valor is Number) agregarEventoSensor(candidatas, destino, valor, root)
                        }
                    }
                    "vision_observacional" -> {
                        // Contrato visual independiente. No convertir zonas/fotos/calidad
                        // en Medida ni alimentar SafetyGate, Scores o Correlations.
                        Unit
                    }
                }
            } catch (_: Exception) {
                // Un evento mal formado no invalida el resto del historial.
            }
        }
        return MedidasSnapshotPolicy.seleccionar(candidatas, nowMs, elapsedRealtimeMs, bootCount)
    }

    private fun agregar(
        candidatas: MutableMap<String, MutableList<Medida>>,
        variable: String,
        item: JSONObject
    ) {
        val valor = item.opt("valor")
        if (valor == null || valor == JSONObject.NULL) return
        val proc = runCatching { Procedencia.valueOf(item.optString("procedencia")) }.getOrNull() ?: return
        val politica = CatalogoMedidas.todas[variable] ?: return
        val medida = Medida(
            valor = valor,
            timestampMs = item.optLong("timestampMs", 0L),
            procedencia = proc,
            ttlMs = politica.ttlMs,
            fuenteValor = if (item.isNull("fuenteValor")) null else item.optString("fuenteValor").takeIf { it.isNotBlank() },
            elapsedRealtimeMs = if (item.isNull("elapsedRealtimeMs")) null else item.optLong("elapsedRealtimeMs", -1L).takeIf { it >= 0L },
            bootCount = if (item.isNull("bootCount")) null else item.optInt("bootCount", -1).takeIf { it >= 0 }
        )
        candidatas.getOrPut(variable) { mutableListOf() }.add(medida)
    }

    private fun agregarEventoSensor(
        candidatas: MutableMap<String, MutableList<Medida>>,
        variable: String,
        valor: Any,
        root: JSONObject
    ) {
        val proc = runCatching { Procedencia.valueOf(root.optString("procedencia")) }.getOrNull() ?: return
        val politica = CatalogoMedidas.todas[variable] ?: return
        val medida = Medida(
            valor = valor,
            timestampMs = root.optLong("timestampMs", 0L),
            procedencia = proc,
            ttlMs = politica.ttlMs,
            fuenteValor = root.optString("modulo").takeIf { it.isNotBlank() },
            elapsedRealtimeMs = if (root.isNull("elapsedRealtimeMs")) null else root.optLong("elapsedRealtimeMs", -1L).takeIf { it >= 0L },
            bootCount = if (root.isNull("bootCount")) null else root.optInt("bootCount", -1).takeIf { it >= 0 }
        )
        candidatas.getOrPut(variable) { mutableListOf() }.add(medida)
    }
}
