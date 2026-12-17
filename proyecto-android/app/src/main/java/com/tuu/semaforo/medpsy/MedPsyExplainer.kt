package com.tuu.semaforo.medpsy

import com.tuu.semaforo.NativeIA
import com.tuu.semaforo.DiagnosticEventLog
import com.tuu.semaforo.triaje.ResultadoTriaje
import java.io.File

/**
 * Capa de explicacion MedPsy. El nivel ya esta decidido por el motor
 * determinista y esta clase nunca lo modifica.
 */
class MedPsyExplainer {

    data class Explicacion(
        val fuente: String,
        val explicacion: String,
        val recomendaciones: List<String>,
        val preguntasSugeridas: List<String>,
        val fallbackMotivo: String? = null,
        val salidaCruda: String? = null,
        val cargaMs: Long = 0,
        val inferenciaMs: Long = 0
    )

    companion object {
        const val MODELO = "medpsy-1.7b-q4_k_m-imat.gguf"
        const val SHA256_ESPERADO = "41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880"
        const val N_PREDICT_EXPLICADOR = 256
        const val N_PREDICT_CHAT = 200

        // El prompt se mantiene en español y pide una respuesta final breve.
        // La validacion determinista sigue siendo obligatoria: el prompt no es
        // una barrera de seguridad ni una fuente de autoridad clinica.
        val SYSTEM_PROMPT = (
            "Eres la capa que explica el resultado de un motor de triaje determinista. " +
            "El nivel de alerta YA esta decidido: no lo cambies, suavices ni aumentes. " +
            "Devuelve exclusivamente un objeto JSON valido, sin Markdown ni texto externo, " +
            "con esta estructura exacta: " +
            "{\"explicacion\":\"texto en espanol\",\"recomendaciones\":[\"texto\"],\"preguntas_sugeridas\":[\"texto\"]}. " +
            "No escribas razonamiento, analisis, etiquetas <think> ni explicaciones en ingles. " +
            "Maximo 4 frases en explicacion; recomendaciones y preguntas breves. " +
            "No incluyas diagnosticos, nombres de medicamentos ni dosis. " +
            "Si nivel_alerta es VERDE, explicacion debe ser exactamente: " +
            "\"No se detectaron señales de alerta con los datos disponibles.\" " +
            "Nunca afirmes que la persona esta sana. " +
            "Si aparecen scores_indeterminados o variables_faltantes, indica que la valoracion es parcial. " +
            "Tono empatico y factual, sin alarmar mas de lo que corresponde al nivel."
        )

        fun entradaJson(r: ResultadoTriaje): String {
            fun lista(items: List<String>) =
                items.joinToString(",", "[", "]") { "\""+esc(it)+"\"" }
            val disparadas = r.correlaciones.filter { it.disparada }.map { it.id }
            val etiquetas = r.correlaciones.filter { it.disparada }.mapNotNull { it.etiqueta }
            val motivo = r.motivoReglaId?.let { "\""+esc(it)+"\"" } ?: "null"
            val detalles = r.detallesExplicativos.entries.joinToString(",", "{", "}") {
                "\""+esc(it.key)+"\":\""+esc(it.value)+"\""
            }
            return "{" +
                "\"nivel_alerta\":\""+esc(r.nivelAlerta)+"\"," +
                "\"motivo_regla_id\":$motivo," +
                "\"reglas_disparadas\":"+lista(disparadas)+"," +
                "\"etiquetas\":"+lista(etiquetas)+"," +
                "\"scores_indeterminados\":"+lista(r.scoresIndeterminados)+"," +
                "\"variables_faltantes\":"+lista(r.variablesFaltantes)+"," +
                "\"cobertura\":\""+esc(r.cobertura)+"\"," +
                "\"detalles_explicativos\":$detalles" +
            "}"
        }

        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

        /**
         * Extrae la respuesta final solo si el bloque <think> está completo.
         * Un bloque abierto o mal formado sigue siendo un rechazo (THINK_TAG).
         */
        internal fun extraerRespuestaFinal(salida: String): String? {
            val inicio = salida.indexOf("<think>", ignoreCase = true)
            val cierre = salida.lastIndexOf("</think>", ignoreCase = true)
            if (inicio >= 0) {
                if (cierre < inicio) return null
                return salida.substring(cierre + "</think>".length).trimStart()
            }
            if (cierre >= 0) return null
            return salida
        }

        fun fallback(
            r: ResultadoTriaje,
            motivo: String? = null,
            salidaCruda: String? = null,
            cargaMs: Long = 0,
            inferenciaMs: Long = 0
        ): Explicacion {
            DiagnosticEventLog.record("WARN", "medpsy", "fallback", motivo ?: "unspecified")
            val sb = StringBuilder(TextosFijos.texto(r.nivelAlerta))
            if (r.scoresIndeterminados.isNotEmpty() || r.variablesFaltantes.isNotEmpty()) {
                sb.append(" Valoración parcial: faltan ")
                sb.append((r.scoresIndeterminados + r.variablesFaltantes).distinct().joinToString(", "))
                sb.append(".")
            }
            return Explicacion(
                "FALLBACK", sb.toString(), emptyList(), emptyList(),
                motivo, salidaCruda, cargaMs, inferenciaMs
            )
        }

        fun parsearYValidar(salidaCruda: String, nivelAlerta: String, datosClave: Set<String>):
                ValidadorSalida.Resultado =
            ValidadorSalida.validar(salidaCruda, nivelAlerta, datosClave)
    }

    fun explicar(modelPath: String?, r: ResultadoTriaje, datosClave: Set<String> = emptySet()): Explicacion {
        val ruta = modelPath
        if (ruta == null || !File(ruta).exists()) return fallback(r, "modelo_ausente")

        var cargaMs = 0L
        var inferenciaMs = 0L
        return try {
            val inicioCarga = System.nanoTime()
            val inicializado = NativeIA.initEngine(ruta)
            cargaMs = (System.nanoTime() - inicioCarga) / 1_000_000L
            if (!inicializado) {
                DiagnosticEventLog.record("ERROR", "medpsy", "engine_init_failed", "init_false", cargaMs)
                return fallback(r, "init_fallo", cargaMs = cargaMs)
            }
            DiagnosticEventLog.record("INFO", "medpsy", "model_load", "ok", cargaMs)

            val prompt = NativeIA.formatQwen3NoThinkingPrompt(SYSTEM_PROMPT, entradaJson(r))
            if (prompt.isBlank()) {
                return fallback(r, "chat_template_error", cargaMs = cargaMs)
            }

            val inicioInferencia = System.nanoTime()
            val salida = try {
                NativeIA.generate(prompt, N_PREDICT_EXPLICADOR)
            } finally {
                inferenciaMs = (System.nanoTime() - inicioInferencia) / 1_000_000L
                try { NativeIA.freeEngine() } catch (_: Exception) { }
            }
            DiagnosticEventLog.record("INFO", "medpsy", "inference", "finished", inferenciaMs)
            if (salida.isNullOrBlank())
                return fallback(r, "salida_vacia", salida, cargaMs, inferenciaMs)

            // Salvaguarda estricta: solo se puede validar el texto posterior a
            // un </think> real. Si el bloque queda abierto o mal formado,
            // se conserva THINK_TAG y no se intenta rescatar el JSON de ejemplo.
            val candidato = extraerRespuestaFinal(salida)
                ?: return fallback(r, "think_tag", salida, cargaMs, inferenciaMs)

            val v = parsearYValidar(candidato, r.nivelAlerta, datosClave)
            if (v.valido && v.explicacion != null) {
                DiagnosticEventLog.record("INFO", "medpsy", "generation_validated", "ok", inferenciaMs)
                Explicacion("MEDPSY", v.explicacion, v.recomendaciones, v.preguntasSugeridas,
                    salidaCruda = salida, cargaMs = cargaMs, inferenciaMs = inferenciaMs)
            } else {
                fallback(r, v.motivo, salida, cargaMs, inferenciaMs)
            }
        } catch (e: Exception) {
            DiagnosticEventLog.record("ERROR", "medpsy", "explanation_exception", e.javaClass.simpleName)
            fallback(r, "excepcion:" + e.javaClass.simpleName,
                cargaMs = cargaMs, inferenciaMs = inferenciaMs)
        }
    }
}
