package com.tuu.semaforo.triaje

/**
 * Bloque 4.1: scores clinicos con bounded-calcs (scores_clinicos.json
 * v1.1.0-final). "Unknown no es normal": score_min = items PRESENT (o
 * puntos conocidos); score_max = score_min + aportacion maxima de UNKNOWN.
 * Si nivel_min == nivel_max, RESUELTO.
 */
object Scores {

    const val VERDE = "VERDE"
    const val AMARILLO = "AMARILLO"
    const val ROJO = "ROJO"

    data class ResultadoScore(
        val id: String,
        val scoreMin: Int,
        val scoreMax: Int,
        val nivelMin: String,
        val nivelMax: String,
        val indice: Double? = null
    ) {
        val resuelto: Boolean get() = nivelMin == nivelMax
    }

    val IDS: List<String> = listOf("SHOCK_INDEX", "NEWS2", "QSOFA", "CURB65", "SIRS")

    /** null = score no calculable (formula con datos ausentes). */
    fun calcular(id: String, d: DatosPaciente): ResultadoScore? = when (id) {
        "SHOCK_INDEX" -> shockIndex(d)
        "NEWS2" -> news2(d)
        "QSOFA" -> qsofa(d)
        "CURB65" -> curb65(d)
        "SIRS" -> sirs(d)
        else -> null
    }

    // ---- SHOCK_INDEX (formula) ----
    private fun shockIndex(d: DatosPaciente): ResultadoScore? {
        val pas = d.tensionSistolica ?: return null
        val fc = d.ocrPulso ?: return null
        if (pas <= 0) return null
        val si = fc.toDouble() / pas.toDouble()
        val nivel = when {
            si >= 1.0 -> ROJO
            si > 0.7 -> AMARILLO
            else -> VERDE
        }
        return ResultadoScore("SHOCK_INDEX", 0, 0, nivel, nivel, si)
    }

    // ---- NEWS2 (suma de componentes, escala 1) ----
    private fun news2(d: DatosPaciente): ResultadoScore {
        var min = 0
        var maxExtra = 0
        var rojoSeguro = false
        var rojoPosible = false

        fun item(puntos: Int?, maxPosibles: Int) {
            if (puntos == null) {
                maxExtra += maxPosibles
                if (maxPosibles >= 3) rojoPosible = true
            } else {
                min += puntos
                if (puntos >= 3) { rojoSeguro = true; rojoPosible = true }
            }
        }

        val fr = d.frecuenciaRespiratoria
        item(when {
            fr == null -> null
            fr <= 8 -> 3
            fr <= 11 -> 1
            fr <= 20 -> 0
            fr <= 24 -> 2
            else -> 3
        }, 3)

        val sp = d.spo2
        item(when {
            sp == null -> null
            sp <= 91 -> 3
            sp <= 93 -> 2
            sp <= 95 -> 1
            else -> 0
        }, 3)

        val ox = d.oxigenoSuplementario
        item(when {
            ox == null -> null
            ox -> 2
            else -> 0
        }, 2)

        val pas = d.tensionSistolica
        item(when {
            pas == null -> null
            pas <= 90 -> 3
            pas <= 100 -> 2
            pas <= 110 -> 1
            pas <= 219 -> 0
            else -> 3
        }, 3)

        val fc2 = d.ocrPulso
        item(when {
            fc2 == null -> null
            fc2 <= 40 -> 3
            fc2 <= 50 -> 1
            fc2 <= 90 -> 0
            fc2 <= 110 -> 1
            fc2 <= 130 -> 2
            else -> 3
        }, 3)

        val acvpu = d.nivelConcienciaAcvpu
        item(when {
            acvpu == null -> null
            acvpu == "CVPU" -> 3
            acvpu == "Alert" -> 0
            else -> null
        }, 3)

        val t = d.temperatura
        item(when {
            t == null -> null
            t <= 35.0f -> 3
            t <= 36.0f -> 1
            t <= 38.0f -> 0
            t <= 39.0f -> 1
            else -> 2
        }, 3)

        fun nivel(score: Int, rojo: Boolean): String = when {
            score >= 7 -> ROJO
            score >= 5 || rojo -> AMARILLO
            else -> VERDE
        }
        val nMin = nivel(min, rojoSeguro)
        val nMax = nivel(min + maxExtra, rojoPosible)
        return ResultadoScore("NEWS2", min, min + maxExtra, nMin, nMax)
    }

    // ---- Scores de conteo ----
    private fun conteo(id: String, items: List<Tri>, nivelDe: (Int) -> String): ResultadoScore {
        val min = items.count { it == Tri.T }
        val max = min + items.count { it == Tri.U }
        return ResultadoScore(id, min, max, nivelDe(min), nivelDe(max))
    }

    private fun qsofa(d: DatosPaciente): ResultadoScore {
        val items = listOf(
            when {
                d.frecuenciaRespiratoria == null -> Tri.U
                d.frecuenciaRespiratoria >= 22 -> Tri.T
                else -> Tri.F
            },
            when {
                d.nivelConcienciaAcvpu == null -> Tri.U
                d.nivelConcienciaAcvpu == "CVPU" -> Tri.T
                d.nivelConcienciaAcvpu == "Alert" -> Tri.F
                else -> Tri.U // valor invalido se rechaza y se trata como null (contrato 1.2.0)
            },
            when {
                d.tensionSistolica == null -> Tri.U
                d.tensionSistolica <= 100 -> Tri.T
                else -> Tri.F
            }
        )
        return conteo("QSOFA", items) { if (it >= 2) ROJO else VERDE }
    }

    private fun curb65(d: DatosPaciente): ResultadoScore {
        val items = listOf(
            when {
                d.nivelConcienciaAcvpu == null -> Tri.U
                d.nivelConcienciaAcvpu == "CVPU" -> Tri.T
                d.nivelConcienciaAcvpu == "Alert" -> Tri.F
                else -> Tri.U // valor invalido se rechaza y se trata como null (contrato 1.2.0)
            },
            Tri.U, // urea: UNKNOWN permanente (laboratorio)
            when {
                d.frecuenciaRespiratoria == null -> Tri.U
                d.frecuenciaRespiratoria >= 30 -> Tri.T
                else -> Tri.F
            },
            (menorQue(d.tensionSistolica?.toDouble(), 90.0)) or
                (menorIgualQue(d.tensionDiastolica?.toDouble(), 60.0)),
            when {
                d.edad == null -> Tri.U
                d.edad >= 65 -> Tri.T
                else -> Tri.F
            }
        )
        return conteo("CURB65", items) {
            when {
                it >= 3 -> ROJO
                it == 2 -> AMARILLO
                else -> VERDE
            }
        }
    }

    private fun sirs(d: DatosPaciente): ResultadoScore {
        val items = listOf(
            when {
                d.temperatura == null -> Tri.U
                d.temperatura > 38.0f || d.temperatura < 36.0f -> Tri.T
                else -> Tri.F
            },
            when {
                d.ocrPulso == null -> Tri.U
                d.ocrPulso > 90 -> Tri.T
                else -> Tri.F
            },
            // FR/PaCO2: PaCO2 no esta en el contrato; solo PRESENT si FR > 20
            if (d.frecuenciaRespiratoria != null && d.frecuenciaRespiratoria > 20) Tri.T else Tri.U,
            Tri.U // leucocitos: UNKNOWN permanente
        )
        return conteo("SIRS", items) { if (it >= 2) AMARILLO else VERDE }
    }
}
