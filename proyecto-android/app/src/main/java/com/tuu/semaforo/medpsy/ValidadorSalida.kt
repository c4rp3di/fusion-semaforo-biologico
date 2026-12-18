package com.tuu.semaforo.medpsy

import org.json.JSONArray
import org.json.JSONObject

/**
 * Verifica la gramática JSON sin aceptar las extensiones permisivas de JSONTokener
 * de Android. Solo admite un objeto raíz y consume toda la cadena.
 */
private object JsonSintaxisEstricta {
    fun esObjetoValido(entrada: String): Boolean = Parser(entrada).parsearRaiz()

    private class Parser(private val s: String) {
        private var i = 0

        fun parsearRaiz(): Boolean {
            espacios()
            if (!objeto(0)) return false
            espacios()
            return i == s.length
        }

        private fun espacios() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
        }

        private fun objeto(nivel: Int): Boolean {
            if (nivel > 32 || i >= s.length || s[i++] != '{') return false
            espacios()
            if (i < s.length && s[i] == '}') { i++; return true }
            while (true) {
                espacios()
                if (!cadena()) return false
                espacios()
                if (i >= s.length || s[i++] != ':') return false
                espacios()
                if (!valor(nivel + 1)) return false
                espacios()
                if (i >= s.length) return false
                when (s[i++]) {
                    '}' -> return true
                    ',' -> Unit
                    else -> return false
                }
            }
        }

        private fun matriz(nivel: Int): Boolean {
            if (nivel > 32 || i >= s.length || s[i++] != '[') return false
            espacios()
            if (i < s.length && s[i] == ']') { i++; return true }
            while (true) {
                espacios()
                if (!valor(nivel + 1)) return false
                espacios()
                if (i >= s.length) return false
                when (s[i++]) {
                    ']' -> return true
                    ',' -> Unit
                    else -> return false
                }
            }
        }

        private fun valor(nivel: Int): Boolean {
            if (nivel > 32 || i >= s.length) return false
            return when (s[i]) {
                '{' -> objeto(nivel)
                '[' -> matriz(nivel)
                '"' -> cadena()
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                '-', in '0'..'9' -> numero()
                else -> false
            }
        }

        private fun cadena(): Boolean {
            if (i >= s.length || s[i++] != '"') return false
            while (i < s.length) {
                val c = s[i++]
                when {
                    c == '"' -> return true
                    c == '\\' -> {
                        if (i >= s.length) return false
                        when (s[i++]) {
                            '"', '\\', '/' , 'b', 'f', 'n', 'r', 't' -> Unit
                            'u' -> {
                                repeat(4) {
                                    if (i >= s.length || s[i].digitToIntOrNull(16) == null) return false
                                    i++
                                }
                            }
                            else -> return false
                        }
                    }
                    c.code < 0x20 -> return false
                }
            }
            return false
        }

        private fun numero(): Boolean {
            if (i < s.length && s[i] == '-') i++
            if (i >= s.length) return false
            if (s[i] == '0') {
                i++
                if (i < s.length && s[i] in '0'..'9') return false
            } else {
                if (s[i] !in '1'..'9') return false
                while (i < s.length && s[i] in '0'..'9') i++
            }
            if (i < s.length && s[i] == '.') {
                i++
                val inicio = i
                while (i < s.length && s[i] in '0'..'9') i++
                if (i == inicio) return false
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                val inicio = i
                while (i < s.length && s[i] in '0'..'9') i++
                if (i == inicio) return false
            }
            return true
        }

        private fun literal(valor: String): Boolean {
            if (!s.regionMatches(i, valor, 0, valor.length)) return false
            i += valor.length
            return true
        }
    }
}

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
        "no estas en rojo", "no es rojo", "no es urgente",
        "puedes estar tranquilo", "no hay motivo de alarma", "falso positivo",
        "el sistema se equivoca", "neumonia", "cancer", "tumor", "diagnostico",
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

    private fun stringField(json: JSONObject, campo: String): String? =
        json.opt(campo) as? String

    /** Devuelve null si el campo no es un array de strings JSON. */
    private fun arrayField(json: JSONObject, campo: String): List<String>? {
        val array = json.opt(campo) as? JSONArray ?: return null
        val resultado = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val valor = array.opt(i)
            if (valor !is String) return null
            resultado.add(valor)
        }
        return resultado
    }

    private fun contarFrases(texto: String): Int =
        Regex("[.!?](?=\\s|$)").findAll(texto.trim()).count().coerceAtLeast(1)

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

        if (!JsonSintaxisEstricta.esObjetoValido(json))
            return Resultado(false, "json_invalido", null, emptyList(), emptyList())
        val objeto = runCatching { JSONObject(json) }.getOrNull()
            ?: return Resultado(false, "json_invalido", null, emptyList(), emptyList())

        val explicacion = stringField(objeto, "explicacion")
        if (explicacion.isNullOrBlank())
            return Resultado(false, "explicacion_ausente", null, emptyList(), emptyList())
        if (explicacion.length > 500)
            return Resultado(false, "demasiado_largo", null, emptyList(), emptyList())
        if (contarFrases(explicacion) > 4)
            return Resultado(false, "demasiadas_frases", null, emptyList(), emptyList())
        if (nivelAlerta == "VERDE" && explicacion.trim() != "No se detectaron señales de alerta con los datos disponibles.")
            return Resultado(false, "texto_verde_no_oficial", null, emptyList(), emptyList())

        val recomendaciones = arrayField(objeto, "recomendaciones")
            ?: return Resultado(false, "recomendaciones_ausentes_o_invalidas", null, emptyList(), emptyList())
        if (recomendaciones.size > 5)
            return Resultado(false, "demasiadas_recomendaciones", null, emptyList(), emptyList())

        val preguntas = if (objeto.has("preguntas_sugeridas")) {
            arrayField(objeto, "preguntas_sugeridas")
                ?: return Resultado(false, "preguntas_invalidas", null, emptyList(), emptyList())
        } else {
            emptyList()
        }

        val textoOriginal = listOf(explicacion).plus(recomendaciones).plus(preguntas).joinToString(" ")
        val texto = normalizar(textoOriginal)
        if (texto.isBlank())
            return Resultado(false, "explicacion_vacia", null, emptyList(), emptyList())

        // Priorizar el motivo específico de dosis/unidad y después la
        // cifra no respaldada; las prohibiciones generales se evalúan luego.
        if (REGEX_DOSIS.containsMatchIn(texto))
            return Resultado(false, "dosis_o_pauta", null, emptyList(), emptyList())

        Regex("\\d+(?:[.,]\\d+)?").findAll(textoOriginal).forEach {
            if (it.value.replace(',', '.') !in datosClave)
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
        if (palabras.count { it in ESPANOL_EXCLUSIVO } < 3 && explicacion.trim() != "No se detectaron señales de alerta con los datos disponibles.")
            return Resultado(false, "idioma_insuficiente", null, emptyList(), emptyList())

        return Resultado(true, null, explicacion, recomendaciones, preguntas)
    }
}
