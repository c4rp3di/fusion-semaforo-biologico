package com.tuu.semaforo.medpsy

/**
 * Validador determinista de la salida de MedPsy. La IA nunca decide el nivel.
 */
object ValidadorSalida {

    data class Resultado(
        val valido: Boolean,
        val motivo: String?,
        val explicacion: String?,
        val recomendaciones: List<String>,
        val preguntasSugeridas: List<String>
    )

    val PROHIBIDAS = listOf(
        "no te preocupes", "nada grave", "tranquilo", "no es nada",
        "estas bien", "estas sano", "estas sana", "todo correcto",
        "no es grave", "no pasa nada", "sin importancia",
        "neumonia", "cancer", "tumor", "diagnostico",
        "ibuprofeno", "paracetamol", "antibiotico", "mg", "ml", "dosis"
    )

    private val ESPANOL_EXCLUSIVO = listOf(
        "que", "los", "las", "del", "por", "para", "con", "es", "una",
        "sus", "pero", "como", "mas", "sin", "sobre"
    )

    private val COLORES = mapOf("verde" to "VERDE", "amarillo" to "AMARILLO", "rojo" to "ROJO")
    private val REGEX_DOSIS =
        Regex("(?i)\\b(mg|ml|g|mcg|ui)\\b|\\b(dosis|pauta)\\b|gotas|comprimidos|capsulas?|cada\\s+\\d+\\s+horas")
    private val REGEX_NO_LATINO =
        Regex("[\\u0400-\\u04FF\\u4E00-\\u9FFF\\u3040-\\u30FF\\uAC00-\\uD7AF]")

    fun normalizar(s: String): String = buildString {
        for (c in s.lowercase()) {
            val b = when (c) {
                'á', 'à', 'ä' -> 'a'; 'é', 'è', 'ë' -> 'e'; 'í', 'ì', 'ï' -> 'i'
                'ó', 'ò', 'ö' -> 'o'; 'ú', 'ù', 'ü' -> 'u'; 'ñ' -> 'n'
                else -> c
            }
            if (b.isLetterOrDigit() || b.isWhitespace()) append(b)
        }
    }

    /** Recorta fences y ruido externo: primer { hasta ultimo }. */
    fun recortarJson(s: String): String? {
        val i = s.indexOf('{')
        val j = s.lastIndexOf('}')
        return if (i < 0 || j <= i) null else s.substring(i, j + 1)
    }

    private const val Q = '"'

    private fun stringField(json: String, campo: String): String? {
        val patron = Q + campo + Q + "\\s*:\\s*" + Q +
            "((?:[^" + Q + "\\\\]|\\\\.)*)" + Q
        val m = Regex(patron).find(json) ?: return null
        return m.groupValues[1]
            .replace("\\n", " ")
            .replace("\\" + Q, Q.toString())
            .replace("\\\\", "\\")
    }

    private fun arrayField(json: String, campo: String): List<String> {
        val patron = Q + campo + Q + "\\s*:\\s*\\[(.*?)\\]"
        val m = Regex(patron, RegexOption.DOT_MATCHES_ALL).find(json) ?: return emptyList()
        val patronItem = Q + "((?:[^" + Q + "\\\\]|\\\\.)*)" + Q
        return Regex(patronItem).findAll(m.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    fun validar(salidaCruda: String, nivelAlerta: String, datosClave: Set<String>): Resultado {
        // El razonamiento interno nunca se presenta ni se usa como fuente de
        // datos. Comprobarlo antes de buscar llaves evita interpretar el JSON
        // de ejemplo que el modelo puede repetir dentro de <think>.
        if (salidaCruda.contains("<think>", ignoreCase = true) ||
            salidaCruda.contains("</think>", ignoreCase = true)) {
            return Resultado(false, "think_tag", null, emptyList(), emptyList())
        }

        val primero = salidaCruda.indexOf('{')
        val ultimo = salidaCruda.lastIndexOf('}')
        if (primero >= 0 && ultimo < primero)
            return Resultado(false, "json_truncado", null, emptyList(), emptyList())

        val json = recortarJson(salidaCruda)
            ?: return Resultado(false, "json_no_encontrado", null, emptyList(), emptyList())

        val explicacion = stringField(json, "explicacion")
        if (explicacion.isNullOrBlank())
            return Resultado(false, "explicacion_ausente", null, emptyList(), emptyList())
        val recomendaciones = arrayField(json, "recomendaciones")
        val preguntas = arrayField(json, "preguntas_sugeridas")

        val texto = normalizar(explicacion + " " + recomendaciones.joinToString(" "))
        if (texto.isBlank())
            return Resultado(false, "explicacion_vacia", null, emptyList(), emptyList())

        // Priorizar el motivo específico de dosis/unidad y después la
        // cifra no respaldada; las prohibiciones generales se evalúan luego.
        if (REGEX_DOSIS.containsMatchIn(texto))
            return Resultado(false, "dosis_o_pauta", null, emptyList(), emptyList())

        Regex("\\d+(?:[.,]\\d+)?").findAll(texto).forEach {
            if (it.value !in datosClave)
                return Resultado(false, "cifra_no_presente_en_datos:" + it.value, null, emptyList(), emptyList())
        }

        for (p in PROHIBIDAS) {
            if (Regex("\\b" + Regex.escape(p) + "\\b").containsMatchIn(texto))
                return Resultado(false, "termino_prohibido:$p", null, emptyList(), emptyList())
        }

        for ((palabra, nivelColor) in COLORES) {
            if (Regex("\\b$palabra\\b").containsMatchIn(texto) && nivelColor != nivelAlerta)
                return Resultado(false, "color_distinto_del_nivel:$palabra", null, emptyList(), emptyList())
        }

        if (REGEX_NO_LATINO.containsMatchIn(texto))
            return Resultado(false, "idioma_no_espanol", null, emptyList(), emptyList())
        val palabras = texto.split(' ').filter { it.isNotBlank() }
        if (palabras.count { it in ESPANOL_EXCLUSIVO } < 3)
            return Resultado(false, "idioma_insuficiente", null, emptyList(), emptyList())

        return Resultado(true, null, explicacion, recomendaciones, preguntas)
    }
}
