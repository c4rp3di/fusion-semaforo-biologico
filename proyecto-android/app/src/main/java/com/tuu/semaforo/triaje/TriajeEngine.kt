package com.tuu.semaforo.triaje

/**
 * Bloque 4.0: motor determinista de triaje (SIN IA). Flujo estricto:
 * 1) precondiciones y limites, 2) Safety Gate, 3) scores, 4) correlaciones,
 * 5) agregacion final. Determinista: mismas entradas, misma salida.
 */
class TriajeEngine {

    companion object {
        /** Orden creciente de severidad (indice = severidad). */
        val SEVERIDAD = listOf("VERDE", "INDETERMINADO", "ABSTENCION_MENOR", "AMARILLO", "ROJO")

        fun maxSeveridad(a: String, b: String): String =
            if (SEVERIDAD.indexOf(a) >= SEVERIDAD.indexOf(b)) a else b

        // Rangos fisiologicos (fuera de rango -> null -> U)
        private val RANGO_EDAD = 0..130
        private val RANGO_FR = 4..70
        private val RANGO_SPO2 = 50..100
        private val RANGO_SISTOLICA = 21..350
        private val RANGO_DIASTOLICA = 11..200
        private val RANGO_TEMP = 30f..45f

        private val VARIABLES_CLAVE = listOf(
            "edad", "frecuenciaRespiratoria", "spo2", "temperatura",
            "nivelConcienciaAcvpu", "tensionSistolica", "tensionDiastolica")
    }

    private class Sanitizado(val datos: DatosPaciente, val fueraDeRango: List<String>)

    fun evaluar(entrada: DatosPaciente): ResultadoTriaje {
        // ---- Paso 1: precondiciones y limites ----
        if (entrada.edad != null && entrada.edad < 18) {
            return ResultadoTriaje(
                "ABSTENCION_MENOR", null, coberturaMinima(entrada),
                emptyList(), emptyList())
        }
        val s = sanitizar(entrada)
        val d = s.datos
        // Si la edad es null, el nivel nunca podra ser VERDE
        var nivel = if (entrada.edad == null) "INDETERMINADO" else "VERDE"

        // ---- Paso 2: Safety Gate (rojo inmediato) ----
        val disparo = SafetyGate.evaluar(d)
        if (disparo != null) {
            return ResultadoTriaje(
                "ROJO", disparo.id, cobertura(d), s.fueraDeRango,
                scoresIndeterminados(d))
        }

        // ---- Paso 3: scores (bounded-calcs) ----
        val indeterminados = mutableListOf<String>()
        for (id in Scores.IDS) {
            val b = Scores.calcular(id, d)
            if (b == null || !b.resuelto) indeterminados.add(id)
            // Los scores resueltos fijaran nivel cuando lleguen las reglas
            // de severidad por score en los JSON finales.
        }

        // ---- Paso 4: correlaciones (solo pueden subir el nivel) ----
        val correlaciones = Correlations.evaluar(d)
        for (c in correlaciones) {
            nivel = maxSeveridad(nivel, "INDETERMINADO") // stub hasta inyeccion
        }

        // ---- Paso 5: agregacion final ----
        if (indeterminados.isNotEmpty()) {
            nivel = maxSeveridad(nivel, "INDETERMINADO")
        }
        var cob = cobertura(d)
        if (nivel == "VERDE" && cob == "MINIMA") nivel = "INDETERMINADO"

        return ResultadoTriaje(nivel, null, cob, s.fueraDeRango, indeterminados)
    }

    /** Convierte a null todo valor fuera de rango fisiologico (UNKNOWN). */
    private fun sanitizar(e: DatosPaciente): Sanitizado {
        val fuera = mutableListOf<String>()
        fun san(o: Int?, r: IntRange, id: String): Int? =
            if (o == null) null else if (o in r) o else { fuera.add(id); null }
        fun sanF(o: Float?, r: ClosedFloatingPointRange<Float>, id: String): Float? =
            if (o == null) null else if (o in r) o else { fuera.add(id); null }
        val datos = e.copy(
            edad = san(e.edad, RANGO_EDAD, "edad"),
            frecuenciaRespiratoria = san(e.frecuenciaRespiratoria, RANGO_FR, "frecuenciaRespiratoria"),
            spo2 = san(e.spo2, RANGO_SPO2, "spo2"),
            temperatura = sanF(e.temperatura, RANGO_TEMP, "temperatura"),
            tensionSistolica = san(e.tensionSistolica, RANGO_SISTOLICA, "tensionSistolica"),
            tensionDiastolica = san(e.tensionDiastolica, RANGO_DIASTOLICA, "tensionDiastolica"))
        return Sanitizado(datos, fuera)
    }

    private fun presentes(d: DatosPaciente): Int = listOf(
        d.edad, d.frecuenciaRespiratoria, d.spo2, d.temperatura,
        d.nivelConcienciaAcvpu, d.tensionSistolica, d.tensionDiastolica)
        .count { it != null }

    private fun cobertura(d: DatosPaciente): String {
        val ratio = presentes(d).toFloat() / VARIABLES_CLAVE.size
        return when {
            ratio >= 0.7f -> "COMPLETA"
            ratio >= 0.3f -> "PARCIAL"
            else -> "MINIMA"
        }
    }

    private fun coberturaMinima(e: DatosPaciente): String = cobertura(e)

    private fun scoresIndeterminados(d: DatosPaciente): List<String> =
        Scores.IDS.filter { val b = Scores.calcular(it, d); b == null || !b.resuelto }
}
