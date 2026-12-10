package com.tuu.semaforo

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Bloque 3.5, modulo 3.1: clasificador del Ojo Clinico.
 * Regla de memoria: se CARGA al abrir el escaner y se LIBERA al cerrarlo.
 * Si existe assets/ojo_clinico_v0.tflite se usa (entrada 1x224x224x3 float
 * RGB, salida 1x4); si no, modo heuristico v0 honesto: solo se evalua la
 * CALIDAD de la imagen (nitidez+iluminacion) y el hallazgo queda marcado
 * como pendiente de modelo, con riesgo 0.0 (no se inventa diagnostico).
 */
object OjoClinicoModel {
    private const val TAG = "SemaforoOjo"
    private const val MODELO = "ojo_clinico_v0.tflite"
    private val ETIQUETAS = arrayOf("normal", "hallazgo_leve", "hallazgo_grave", "nevus_atipico")

    @Volatile
    private var interprete: Interpreter? = null

    fun cargar(context: Context) {
        if (interprete != null) return
        interprete = try {
            val afd = context.assets.openFd(MODELO)
            val canal = FileInputStream(afd.fileDescriptor).channel
            val modelo = canal.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
            Log.i(TAG, "modelo TFLite cargado desde assets")
            Interpreter(modelo)
        } catch (e: Exception) {
            Log.i(TAG, "sin modelo en assets (" + e.message + "); modo heuristico v0")
            null
        }
    }

    fun liberar() {
        try { interprete?.close() } catch (e: Exception) { /* ya cerrado */ }
        interprete = null
    }

    fun analizar(bitmap: Bitmap, zona: String): String {
        val calidad = calidadImagen(bitmap)
        val hallazgo: String
        val riesgo: Float
        val itp = interprete
        if (itp != null) {
            val entrada = ByteBuffer.allocateDirect(1 * 224 * 224 * 3 * 4)
                .order(ByteOrder.nativeOrder())
            val escalado = Bitmap.createScaledBitmap(bitmap, 224, 224, true)
            val px = IntArray(224 * 224)
            escalado.getPixels(px, 0, 224, 0, 0, 224, 224)
            for (v in px) {
                entrada.putFloat(((v shr 16) and 0xFF) / 255f)
                entrada.putFloat(((v shr 8) and 0xFF) / 255f)
                entrada.putFloat((v and 0xFF) / 255f)
            }
            if (escalado !== bitmap) escalado.recycle()
            val salida = Array(1) { FloatArray(ETIQUETAS.size) }
            itp.run(entrada, salida)
            var mejor = 0
            for (i in 1 until ETIQUETAS.size) {
                if (salida[0][i] > salida[0][mejor]) mejor = i
            }
            hallazgo = ETIQUETAS[mejor]
            riesgo = salida[0][mejor]
        } else {
            hallazgo = "pendiente_modelo_v0"
            riesgo = 0f
        }
        return JSONObject()
            .put("modulo", "vision")
            .put("zona", zona)
            .put("hallazgo", hallazgo)
            .put("riesgo_maligno", riesgo.toDouble())
            .put("calidad_imagen", Math.round(calidad * 100) / 100.0)
            .toString()
    }

    /** Nitidez (varianza del laplaciano simplificado) + iluminacion media. */
    private fun calidadImagen(bitmap: Bitmap): Float {
        val m = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        val px = IntArray(64 * 64)
        m.getPixels(px, 0, 64, 0, 0, 64, 64)
        if (m !== bitmap) m.recycle()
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
                val v = Math.abs(4f * g[i] - g[i - 1] - g[i + 1] - g[i - 64] - g[i + 64])
                lap += v
            }
        }
        val nitidez = (lap / (61f * 61f * 255f) * 8f).coerceIn(0f, 1f)
        val luz = (1f - Math.abs(brillo / 255f - 0.55f) * 2f).coerceIn(0f, 1f)
        return nitidez * 0.7f + luz * 0.3f
    }
}
