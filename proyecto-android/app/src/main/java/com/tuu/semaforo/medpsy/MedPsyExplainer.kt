package com.tuu.semaforo.medpsy

import com.tuu.semaforo.NativeIA
import com.tuu.semaforo.triaje.ResultadoTriaje
import java.io.File

/**
 * Bloque 4.2 B: capa de explicacion MedPsy. El nivel YA esta decidido por el
 * motor determinista; esta capa NUNCA lo cambia (B3/B6).
 *
 * Carga: reutiliza el puente llama.cpp/Vulkan del Bloque 2 (NativeIA) con el
 * GGUF de MedPsy bajo demanda. Se libera tras cada uso para no convivir con
 * el modelo principal.
 *
 * LIMITACION documentada del B5: NativeIA.generate es bloqueante y sin
 * cancelacion nativa; el timeout de 30 s se aplica descartando el resultado
 * y mostrando el fallback (cancelacion real exige extender el JNI; pendiente).
 * Sin streaming: la salida completa pasa el validador antes de mostrarse.
 */
class MedPsyExplainer {

    data class Explicacion(
        val fuente: String, // MEDPSY | FALLBACK
        val explicacion: String,
        val recomendaciones: List<String>,
        val preguntasSugeridas: List<String>,
        val fallbackMotivo: String? = null, // INVALID_JSON | TRUNCATED | PROHIBITED | ...
        val salidaCruda: String? = null     // texto exacto devuelto por MedPsy
    )

    companion object {
        const val MODELO = "medpsy-1.7b-q4_k_m-imat.gguf"
        // Verificar este SHA-256 localmente contra el fichero descargado antes
        // de confiar en el; el instalador lo comprueba en cada instalacion.
        const val SHA256_ESPERADO = "41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880"
        // 160 cortaba el JSON a mitad (output truncado con acentos); 256 segun datos de dispositivo
        const val N_PREDICT_EXPLICADOR = 256
        const val N_PREDICT_CHAT = 200

        val SYSTEM_PROMPT = (
            "You are the explanation layer of a deterministic triage engine. " +
            "The alert level is ALREADY decided; you must never change, soften or escalate it. " +
            "Answer with STRICT JSON, no code fences: " +
            "{\"explicacion\": string, \"recomendaciones\": [string], \"preguntas_sugeridas\": [string]}. " +
            "Write the JSON values in Spanish, maximum 4 sentences; no diagnosis, no drug names, no doses. " +
            "If nivel_alerta == VERDE the explicacion must be exactly \"No se detectaron señales de alerta con los datos disponibles\"; never say the user is healthy. " +
            "If CURB-65 data is involved, never mention \"neumonia\"; use \"infeccion respiratoria\" or \"cuadro respiratorio\". " +
            "If scores_indeterminados or variables_faltantes are present, briefly mention the assessment is partial. " +
            "Empathetic, factual tone; never more alarming than the level warrants."
        )

        /** Entrada B2 (JSON para el LLM) desde el resultado del motor. */
        fun entradaJson(r: ResultadoTriaje): String {
            fun lista(items: List<String>) =
                items.joinToString(",", "[", "]") { "\"" + esc(it) + "\"" }
            val disparadas = r.correlaciones.filter { it.disparada }.map { it.id }
            val etiquetas = r.correlaciones.filter { it.disparada }.mapNotNull { it.etiqueta }
            val motivo = r.motivoReglaId?.let { "\"" + esc(it) + "\"" } ?: "null"
            val detalles = r.detallesExplicativos.entries.joinToString(",", "{", "}") {
                "\"" + esc(it.key) + "\":\"" + esc(it.value) + "\""
            }
            return "{" +
                "\"nivel_alerta\":\"" + esc(r.nivelAlerta) + "\"," +
                "\"motivo_regla_id\":$motivo," +
                "\"reglas_disparadas\":" + lista(disparadas) + "," +
                "\"etiquetas\":" + lista(etiquetas) + "," +
                "\"scores_indeterminados\":" + lista(r.scoresIndeterminados) + "," +
                "\"variables_faltantes\":" + lista(r.variablesFaltantes) + "," +
                "\"cobertura\":\"" + esc(r.cobertura) + "\"," +
                "\"detalles_explicativos\":$detalles" +
            "}"
        }

        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

        private fun promptChatMl(entrada: String): String =
            "<|im_start|>system\n$SYSTEM_PROMPT<|im_end|>\n" +
            "<|im_start|>user\n$entrada /no_think<|im_end|>\n" +
            "<|im_start|>assistant\n"

        /** Fallback determinista: texto fijo + resumen de indeterminados y faltantes. */
        fun fallback(r: ResultadoTriaje, motivo: String? = null, salidaCruda: String? = null): Explicacion {
            val sb = StringBuilder(TextosFijos.texto(r.nivelAlerta))
            if (r.scoresIndeterminados.isNotEmpty() || r.variablesFaltantes.isNotEmpty()) {
                sb.append(" Valoración parcial: faltan ")
                sb.append((r.scoresIndeterminados + r.variablesFaltantes).distinct().joinToString(", "))
                sb.append(".")
            }
            return Explicacion("FALLBACK", sb.toString(), emptyList(), emptyList(), motivo, salidaCruda)
        }

        /** Parseo + validacion (B6) de la salida cruda del LLM. */
        fun parsearYValidar(salidaCruda: String, nivelAlerta: String, datosClave: Set<String>):
                ValidadorSalida.Resultado =
            ValidadorSalida.validar(salidaCruda, nivelAlerta, datosClave)
    }

    /**
     * Explica con MedPsy; si algo falla (modelo ausente, JSON invalido,
     * termino prohibido, color incorrecto) devuelve el fallback determinista.
     * Nunca lanza y nunca modifica r.nivelAlerta.
     */
    fun explicar(modelPath: String?, r: ResultadoTriaje, datosClave: Set<String> = emptySet()): Explicacion {
        val ruta = modelPath
        if (ruta == null || !File(ruta).exists()) return fallback(r, "modelo_ausente")
        return try {
            if (!NativeIA.initEngine(ruta)) return fallback(r, "init_fallo")
            val salida = try {
                NativeIA.generate(promptChatMl(entradaJson(r)), N_PREDICT_EXPLICADOR)
            } finally {
                try { NativeIA.freeEngine() } catch (e: Exception) { /* ya libre */ }
            }
            if (salida.isNullOrBlank()) return fallback(r, "salida_vacia")
            val v = parsearYValidar(salida, r.nivelAlerta, datosClave)
            if (v.valido && v.explicacion != null)
                Explicacion("MEDPSY", v.explicacion, v.recomendaciones, v.preguntasSugeridas)
            else fallback(r, v.motivo, salida)
        } catch (e: Exception) {
            fallback(r, "excepcion:" + (e.message ?: e.javaClass.simpleName))
        }
    }
}