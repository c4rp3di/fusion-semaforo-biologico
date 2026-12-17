package com.tuu.semaforo.triaje

/**
 * Bloque 4.0/4.1: motor determinista de triaje (SIN IA). Flujo de
 * triaje_rules.json > orden_de_evaluacion y salida_motor > regla_nivel_final,
 * con el addendum 4.1 vinculado. Determinista: mismas entradas, misma salida.
 */
class TriajeEngine {

    companion object {
        val SEVERIDAD = listOf("VERDE", "AMARILLO", "ROJO")

        fun maxSeveridad(a: String?, b: String?): String? = when {
            a == null -> b
            b == null -> a
            else -> if (SEVERIDAD.indexOf(a) >= SEVERIDAD.indexOf(b)) a else b
        }

        private val RANGO_EDAD = 0..120
        private val RANGO_FR = 0..100
        private val RANGO_SPO2 = 50..100
        private val RANGO_SISTOLICA = 21..350
        private val RANGO_DIASTOLICA = 10..250
        private val RANGO_PULSO = 20..300
        private val RANGO_GLUCOSA = 10..1000
        private val RANGO_TEMP = 25f..45f
    }

    private class Sanitizado(val datos: DatosPaciente, val fueraDeRango: List<String>)

    fun evaluar(\n        entrada: DatosPaciente,\n        requiereConfirmacionAnticoagulantes: Boolean = false\n    ): ResultadoTriaje {
        // ---- 1) ABSTENCION_MENOR: no se emite nivel ----
        if (entrada.edad != null && entrada.edad < 18) {
            return ResultadoTriaje("ABSTENCION_MENOR", null, "MINIMA",
                emptyList(), emptyList())
        }

        // ---- 2) limites fisiologicos y validaciones cruzadas ----
        val s = sanitizar(entrada)
        val d = s.datos

        // ---- 3) Safety Gate ----
        val disparos = SafetyGate.disparadas(d, requiereConfirmacionAnticoagulantes)
        if (disparos.isNotEmpty()) {
            return ResultadoTriaje(
                "ROJO", disparos.first().id, cobertura(d), s.fueraDeRango,
                scoresIndeterminadosSiAbstencion(d),
                variablesFaltantes(d), emptyList(), emptyList(),
                banderasExplicacion())
        }

        // ---- 4) scores y correlaciones ----
        var nivel: String? = null
        val indeterminados = mutableListOf<String>()
        if (entrada.edad == null) {
            // PRE-001: abstencion de datos para todos los scores
            indeterminados.addAll(Scores.IDS)
        } else {
            for (id in Scores.IDS) {
                val r = Scores.calcular(id, d)
                if (r == null) {
                    indeterminados.add(id)
                    continue
                }
                // RESUELTO aporta su nivel; INDETERMINADO su nivel_minimo_garantizado
                nivel = maxSeveridad(nivel, r.nivelMin)
                if (!r.resuelto) indeterminados.add(id)
            }
        }

        val cors = Correlations.evaluar(d)
        for (c in cors.resultados) {
            if (c.disparada) nivel = maxSeveridad(nivel, c.nivelAlerta)
        }

        // ---- 5) regla_nivel_final ----
        if (nivel == null) nivel = "VERDE"
        val cob = cobertura(d)
        if (nivel == "VERDE" && (entrada.edad == null || cob == "MINIMA")) {
            nivel = "INDETERMINADO"
        }

        return ResultadoTriaje(
            nivel, null, cob, s.fueraDeRango, indeterminados,
            variablesFaltantes(d), cors.resultados, cors.noEvaluables,
            banderasExplicacion())
    }

    /** Convierte a null todo valor fuera de rango (UNKNOWN) + VAL-001. */
    private fun sanitizar(e: DatosPaciente): Sanitizado {
        val fuera = mutableListOf<String>()
        fun san(o: Int?, r: IntRange, id: String): Int? =
            if (o == null) null else if (o in r) o else { fuera.add(id); null }
        fun sanF(o: Float?, r: ClosedFloatingPointRange<Float>, id: String): Float? =
            if (o == null) null else if (o in r) o else { fuera.add(id); null }

        var pas = san(e.tensionSistolica, RANGO_SISTOLICA, "tension_sistolica")
        var pad = san(e.tensionDiastolica, RANGO_DIASTOLICA, "tension_diastolica")
        // VAL-001: coherencia fisiologica PAD < PAS
        if (pas != null && pad != null && pad >= pas) {
            fuera.add("tension_sistolica")
            fuera.add("tension_diastolica")
            pas = null
            pad = null
        }
        val acvpu = e.nivelConcienciaAcvpu?.takeIf { it == "Alert" || it == "CVPU" }
        return Sanitizado(e.copy(
            edad = san(e.edad, RANGO_EDAD, "edad"),
            frecuenciaRespiratoria = san(e.frecuenciaRespiratoria, RANGO_FR, "frecuencia_respiratoria"),
            spo2 = san(e.spo2, RANGO_SPO2, "spo2"),
            temperatura = sanF(e.temperatura, RANGO_TEMP, "temperatura"),
            tensionSistolica = pas,
            tensionDiastolica = pad,
            ocrPulso = san(e.ocrPulso, RANGO_PULSO, "ocr_pulso"),
            ocrGlucosa = san(e.ocrGlucosa, RANGO_GLUCOSA, "ocr_glucosa"),
            nivelConcienciaAcvpu = acvpu), fuera)
    }

    /**
     * Cobertura de salida_motor: COMPLETA = edad adulta + 6 constantes +
     * 8 sintomas + 2 estado; PARCIAL = edad adulta + >=4 de 6 constantes.
     */
    private fun cobertura(d: DatosPaciente): String {
        val adulto = d.edad != null && d.edad >= 18
        val constantes = listOf(
            d.tensionSistolica, d.tensionDiastolica, d.ocrPulso,
            d.frecuenciaRespiratoria, d.spo2, d.temperatura).count { it != null }
        val sintomas = listOf(
            d.sintomaDolorToracico, d.sintomaAsimetriaFacial, d.sintomaDebilidadBrazo,
            d.sintomaDificultadHabla, d.sintomaInfeccionSospechada, d.tomaAnticoagulantes,
            d.sintomaSangradoActivo, d.sintomaReaccionAlergicaGrave).count { it != null }
        val estado = listOf(d.nivelConcienciaAcvpu, d.oxigenoSuplementario).count { it != null }
        return when {
            adulto && constantes == 6 && sintomas == 8 && estado == 2 -> "COMPLETA"
            adulto && constantes >= 4 -> "PARCIAL"
            else -> "MINIMA"
        }
    }

    /** Addendum 4.1 seccion 5: nombres exactos; no se anaden campos al contrato. */
    private fun variablesFaltantes(d: DatosPaciente): List<String> {
        val out = mutableListOf<String>()
        out.add("urea")
        out.add("leucocitos")
        if (d.frecuenciaRespiratoria != null && d.frecuenciaRespiratoria <= 20) {
            out.add("paco2")
        }
        return out
    }

    /** Banderas para que MedPsy (4.2) respete las restricciones de explicacion. */
    private fun banderasExplicacion(): Map<String, String> = mapOf(
        "curb65_no_mencionar_neumonia" to "usar_infeccion_respiratoria_o_cuadro_respiratorio",
        "explicacion_no_modifica_nivel" to "true")

    private fun scoresIndeterminadosSiAbstencion(d: DatosPaciente): List<String> =
        if (d.edad == null) Scores.IDS else emptyList()
}
