package com.tuu.semaforo

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Contrato independiente para metadatos de una captura visual.
 *
 * No representa un diagnóstico, una medida clínica ni una evaluación negativa.
 * La ausencia de observaciones siempre acompaña a estado NO_EVALUABLE mientras
 * no exista un modelo específico validado y autorizado para esa zona.
 */
data class ObservacionVisual(
    val zona: String,
    val timestampMs: Long,
    val elapsedRealtimeMs: Long,
    val bootCount: Int?,
    val anchoPx: Int,
    val altoPx: Int,
    val calidadEstimada: Double,
    val id: String = UUID.randomUUID().toString()
) {
    val estadoEvaluacion: String
        get() = ESTADO_NO_EVALUABLE

    fun esValida(): Boolean =
        id.isNotBlank() &&
            id.length <= 64 &&
            zona in ZONAS_VALIDAS &&
            timestampMs > 0L &&
            elapsedRealtimeMs >= 0L &&
            (bootCount == null || bootCount >= 0) &&
            anchoPx > 0 &&
            altoPx > 0 &&
            calidadEstimada.isFinite() &&
            calidadEstimada in 0.0..1.0

    fun aJson(): String {
        require(esValida()) { "observacion_visual_no_valida" }

        val calidad = JSONObject()
            .put("valorEstimado", Math.round(calidadEstimada * 100.0) / 100.0)
            .put("escala", "0..1")
            .put("metodo", METODO_CALIDAD)
            .put("estado", "NO_CALIBRADA")
            .put("gateActivo", false)
            .put("aptaParaEvaluacion", JSONObject.NULL)

        val captura = JSONObject()
            .put("anchoPx", anchoPx)
            .put("altoPx", altoPx)
            .put("calidad", calidad)

        val evaluacion = JSONObject()
            .put("estado", ESTADO_NO_EVALUABLE)
            .put("motivo", "SIN_MODELO_CLINICO_VALIDADO")
            .put("modelo", JSONObject.NULL)
            .put("hallazgos", JSONArray())

        val retencion = JSONObject()
            .put("imagenPersistida", false)
            .put("metadatosPersistidos", true)
            .put("cifrado", "SQLCIPHER")

        return JSONObject()
            .put("modulo", MODULO)
            .put("tipoEvento", "OBSERVACION_VISUAL")
            .put("versionContrato", VERSION_CONTRATO)
            .put("id", id)
            .put("timestampMs", timestampMs)
            .put("elapsedRealtimeMs", elapsedRealtimeMs)
            .put("bootCount", bootCount ?: JSONObject.NULL)
            .put("procedencia", "CAMARA")
            .put("zona", zona)
            // Campos planos conservados para compatibilidad con los registros V1a.
            .put("calidadImagenEstimacion", Math.round(calidadEstimada * 100.0) / 100.0)
            .put("calidadEstado", "HEURISTICA_NO_CALIBRADA")
            .put("modeloClinicoDisponible", false)
            .put("captura", captura)
            .put("evaluacion", evaluacion)
            .put("observaciones", JSONArray())
            .put("retencion", retencion)
            .put(
                "nota",
                "No es una evaluación médica. NO_EVALUABLE no significa normalidad ni ausencia de lesión."
            )
            .toString()
    }

    companion object {
        const val MODULO = "vision_observacional"
        const val VERSION_CONTRATO = "1.0.0"
        const val ESTADO_NO_EVALUABLE = "NO_EVALUABLE"
        const val METODO_CALIDAD = "LAPLACIANO_LUMINANCIA_EXPERIMENTAL_V1"
        val ZONAS_VALIDAS = setOf("piel", "una", "ojo", "boca")
    }
}
