package com.tuu.semaforo

/** Validación de integridad del snapshot de una inferencia de benchmark. */
internal object BenchmarkIntegrity {
    data class Resultado(val valido: Boolean, val motivo: String)

    fun validar(snapshot: String, hilosEsperados: Int, capasGpuEsperadas: Int): Resultado {
        val fallos = mutableListOf<String>()
        fun rawValue(key: String): String? {
            val marker = "\"$key\""
            val index = snapshot.indexOf(marker)
            if (index < 0) return null
            val colon = snapshot.indexOf(':', index + marker.length)
            return if (colon < 0) null else snapshot.substring(colon + 1).trimStart()
        }
        fun intField(key: String): Int? =
            rawValue(key)?.takeWhile { it == '-' || it.isDigit() }?.toIntOrNull()
        fun stringField(key: String): String? =
            rawValue(key)?.takeIf { it.startsWith("\"") }?.drop(1)?.takeWhile { it != '"' }
        fun boolField(key: String): Boolean? = when {
            rawValue(key)?.startsWith("true") == true -> true
            rawValue(key)?.startsWith("false") == true -> false
            else -> null
        }
        if (snapshot.isBlank() || boolField("available") != true) fallos += "SNAPSHOT_NO_DISPONIBLE"
        if (stringField("backend_requested") != "Vulkan") fallos += "BACKEND_NO_ES_VULKAN"
        if (intField("gpu_layers_requested") != capasGpuEsperadas) fallos += "GPU_LAYERS_SOLICITADAS_NO_COINCIDEN"
        val efectivos = intField("effective_threads")
        if (efectivos == null) fallos += "HILOS_EFECTIVOS_AUSENTES"
        else if (efectivos != hilosEsperados) fallos += "HILOS_NO_COINCIDEN_SOLICITADOS_" + hilosEsperados + "_EFECTIVOS_" + efectivos
        if (boolField("engine_initialized") != true) fallos += "MOTOR_NO_ACTIVO_EN_SNAPSHOT"
        if (boolField("backend_initialized") != true) fallos += "BACKEND_NO_ACTIVO_EN_SNAPSHOT"
        if (boolField("last_generation_backend_initialized") != true) fallos += "BACKEND_NO_CONFIRMADO_EN_GENERACION"
        if (boolField("chat_template_applied") != true) fallos += "PLANTILLA_NO_CONFIRMADA"
        if (boolField("no_think_prefix_added") != true) fallos += "NO_THINK_NO_CONFIRMADO"
        if (boolField("vulkan_model_buffer_seen") != true) fallos += "BUFFER_VULKAN_NO_CONFIRMADO"
        val offloaded = intField("gpu_layers_offloaded")
        val total = intField("gpu_layers_total_reported")
        if (offloaded == null || total == null || offloaded <= 0 || offloaded != total) fallos += "OFFLOAD_VULKAN_INCOMPLETO"
        if (stringField("finish_reason") != "EOG") fallos += "GENERACION_NO_TERMINO_EOG"
        if (stringField("last_error") != "NONE") fallos += "ERROR_NATIVO"
        if ((intField("generated_tokens") ?: 0) <= 0) fallos += "SIN_TOKENS_GENERADOS"
        val tps = rawValue("tokens_per_second")?.takeWhile {
            it.isDigit() || it == '.' || it == '-' || it == 'e' || it == 'E' || it == '+'
        }?.toDoubleOrNull()
        if (tps == null || !tps.isFinite() || tps <= 0.0) fallos += "TPS_NO_VALIDO"
        return Resultado(fallos.isEmpty(), if (fallos.isEmpty()) "OK" else fallos.joinToString(","))
    }
}