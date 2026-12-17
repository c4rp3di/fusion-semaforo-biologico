package com.tuu.semaforo

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings

/**
 * Constructor de eventos visuales no clínicos.
 * No carga TFLite, no infiere hallazgos y no produce medidas para el motor.
 */
object VisionObservacional {

    fun crearRegistro(context: Context, bitmap: Bitmap, zona: String): String {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "imagen_no_valida"
        }
        require(zona in ObservacionVisual.ZONAS_VALIDAS) { "zona_visual_no_valida" }

        val bootCount = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Exception) {
            null
        }

        val observacion = ObservacionVisual(
            zona = zona,
            timestampMs = System.currentTimeMillis(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            bootCount = bootCount,
            anchoPx = bitmap.width,
            altoPx = bitmap.height,
            calidadEstimada = calidadImagen(bitmap).toDouble()
        )
        return observacion.aJson()
    }

    /**
     * Estimación experimental de nitidez e iluminación.
     * Se conserva solo como dato técnico no calibrado; nunca actúa como gate.
     */
    private fun calidadImagen(bitmap: Bitmap): Float {
        val reducido = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        val px = IntArray(64 * 64)
        try {
            reducido.getPixels(px, 0, 64, 0, 0, 64, 64)
        } finally {
            if (reducido !== bitmap) reducido.recycle()
        }

        val grises = FloatArray(px.size)
        var brillo = 0f
        for (i in px.indices) {
            val valor = ((px[i] shr 16) and 0xFF) * 0.299f +
                ((px[i] shr 8) and 0xFF) * 0.587f +
                (px[i] and 0xFF) * 0.114f
            grises[i] = valor
            brillo += valor
        }
        brillo /= px.size

        var laplaciano = 0f
        for (y in 1 until 63) {
            for (x in 1 until 63) {
                val i = y * 64 + x
                laplaciano += kotlin.math.abs(
                    4f * grises[i] - grises[i - 1] - grises[i + 1] -
                        grises[i - 64] - grises[i + 64]
                )
            }
        }

        val nitidez = (laplaciano / (61f * 61f * 255f) * 8f).coerceIn(0f, 1f)
        val luz = (1f - kotlin.math.abs(brillo / 255f - 0.55f) * 2f)
            .coerceIn(0f, 1f)
        return (nitidez * 0.7f + luz * 0.3f).coerceIn(0f, 1f)
    }
}
