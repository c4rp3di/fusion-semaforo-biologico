package com.tuu.semaforo

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fase V1 segura: observación técnica, sin clasificación clínica.
 *
 * El modelo histórico ojo_clinico_v0.tflite no está incluido ni validado.
 * Por tanto, no se carga ningún clasificador y nunca se generan etiquetas
 * diagnósticas ni probabilidades de malignidad. La puntuación de calidad
 * es una heurística experimental, no una medida clínica ni un gate validado.
 */
object OjoClinicoModel {

    fun cargar(context: Context) {
        // Intencionadamente no carga modelos no incluidos/no validados.
    }

    fun liberar() {
        // No hay intérprete/modelo activo en V1.
    }

    fun analizar(context: Context, bitmap: Bitmap, zona: String): String {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "imagen_no_valida"
        }
        val zonaSegura = zona.takeIf { it in setOf("piel", "una", "ojo", "boca") } ?: "desconocida"
        val calidad = calidadImagen(bitmap)
        val bootCount = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Exception) {
            null
        }
        return JSONObject()
            .put("modulo", "vision_observacional")
            .put("versionContrato", "vision_observacion_v1")
            .put("timestampMs", System.currentTimeMillis())
            .put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
            .put("bootCount", bootCount ?: JSONObject.NULL)
            .put("procedencia", "CAMARA")
            .put("zona", zonaSegura)
            .put("estado", "SIN_MODELO_VALIDADO")
            .put("modeloClinicoDisponible", false)
            .put("calidadImagenEstimacion", Math.round(calidad * 100) / 100.0)
            .put("calidadEstado", "HEURISTICA_NO_CALIBRADA")
            .put("observaciones", JSONArray())
            .put("nota", "No es una evaluación médica. La calidad estimada no está calibrada y no permite concluir normalidad.")
            .toString()
    }

    /** Estimación experimental de nitidez e iluminación; no es una validación de captura. */
    private fun calidadImagen(bitmap: Bitmap): Float {
        val m = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        val px = IntArray(64 * 64)
        try {
            m.getPixels(px, 0, 64, 0, 0, 64, 64)
        } finally {
            if (m !== bitmap) m.recycle()
        }
        val g = FloatArray(px.size)
        var brillo = 0f
        for (i in px.indices) {
            val v = ((px[i] shr 16) and 0xFF) * 0.299f +
                    ((px[i] shr 8) and 0xFF) * 0.587f +
                    (px[i] and 0xFF) * 0.114f
            g[i] = v
            brillo += v
        }
        brillo /= px.size
        var lap = 0f
        for (y in 1 until 63) {
            for (x in 1 until 63) {
                val i = y * 64 + x
                lap += kotlin.math.abs(4f * g[i] - g[i - 1] - g[i + 1] - g[i - 64] - g[i + 64])
            }
        }
        val nitidez = (lap / (61f * 61f * 255f) * 8f).coerceIn(0f, 1f)
        val luz = (1f - kotlin.math.abs(brillo / 255f - 0.55f) * 2f).coerceIn(0f, 1f)
        return nitidez * 0.7f + luz * 0.3f
    }
}
