package com.tuu.semaforo

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.googlecode.tesseract.android.TessBaseAPI
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executor

/**
 * Bloque 3.5, modulo 3.3: "Importador Clinico" (submodulo OCR).
 * Fotografia con CameraX la pantalla de un tensiometro o un papel de
 * analitica y extrae el texto con Tesseract OFFLINE (spa; los datos de
 * idioma los incrusta la CI en assets). Parseo por regex sobre texto en
 * RAM; solo el JSON de contrato se guarda cifrado en la tabla Eventos.
 * La foto y el texto viven en RAM y mueren al salir. Sin INTERNET.
 */
class ImportadorOCRActivity : ComponentActivity() {

    companion object {
        private const val TAG = "SemaforoOCR"
    }

    private lateinit var previewView: PreviewView
    private lateinit var resultado: TextView
    private lateinit var confirmar: Button
    private lateinit var descartar: Button
    private var pendiente: String? = null
    private var captura: ImageCapture? = null
    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private val execPrincipal = Executor { hiloPrincipal.post(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Se necesita permiso de camara", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val ui = LinearLayout(this)
        ui.orientation = LinearLayout.VERTICAL
        ui.setPadding(24, 48, 24, 24)

        previewView = PreviewView(this)
        previewView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        ui.addView(previewView)

        val capturar = Button(this)
        capturar.text = "Fotografiar y leer"
        capturar.setOnClickListener { capturarFoto() }
        ui.addView(capturar)

        resultado = TextView(this)
        resultado.text = "Encuadra la pantalla del tensiometro."
        resultado.textSize = 13f
        ui.addView(resultado)

        confirmar = Button(this)
        confirmar.text = "Confirmar y guardar lectura"
        confirmar.isEnabled = false
        confirmar.setOnClickListener { confirmarLectura() }
        ui.addView(confirmar)

        descartar = Button(this)
        descartar.text = "Descartar lectura"
        descartar.isEnabled = false
        descartar.setOnClickListener { descartarLectura() }
        ui.addView(descartar)

        setContentView(ui)
        arrancarCamara()
    }

    private fun arrancarCamara() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val casoCaptura = ImageCapture.Builder().build()
                captura = casoCaptura
                provider.unbindAll()
                provider.bindToLifecycle(
                    this@ImportadorOCRActivity,
                    CameraSelector.DEFAULT_BACK_CAMERA, preview, casoCaptura)
            } catch (e: Exception) {
                Log.e(TAG, "camara no disponible: " + e.message)
                resultado.text = "Camara no disponible: " + e.message
            }
        }, execPrincipal)
    }

    private fun capturarFoto() {
        val ic = captura ?: return
        try {
            ic.takePicture(execPrincipal, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bmp: Bitmap? = try { image.toBitmap() } catch (e: Exception) {
                            Log.w(TAG, "frame no convertible: " + e.message); null
                        }
                        image.close()
                        if (bmp != null) procesar(bmp) else resultado.text = "Captura no valida"
                    } catch (e: Exception) {
                        image.close()
                        Log.w(TAG, "proceso fallido: " + e.message)
                    }
                }
                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "captura fallida: " + exception.message)
                    resultado.text = "Captura fallida: " + exception.message
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "captura no lanzada: " + e.message)
        }
    }

    private fun procesar(bmp: Bitmap) {
        resultado.text = "Leyendo imagen..."
        Thread {
            var texto = ""
            try {
                prepararDatosIdioma()
                val tess = TessBaseAPI()
                try {
                    tess.init(filesDir.absolutePath, "spa")
                    tess.setImage(bmp)
                    // getUTF8Text(): Kotlin no genera la propiedad sintetica utf8Text (run #49)
                    texto = tess.getUTF8Text() ?: ""
                } finally {
                    tess.recycle()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "ocr no disponible: " + e.message)
                runOnUiThread { resultado.text = "OCR no disponible (falta datos de idioma)" }
                bmp.recycle()
                return@Thread
            }
            bmp.recycle() // privacidad visual: la foto muere aqui
            val json = parsear(texto)
            // El OCR es provisional: no se persiste hasta la confirmación explícita.
            runOnUiThread {
                val m = JSONObject(json).optJSONObject("medidas") ?: JSONObject()
                val hayLectura = listOf(
                    "tension_sistolica", "tension_diastolica", "ocr_pulso"
                ).any { !m.isNull(it) }
                pendiente = json.takeIf { hayLectura }
                resultado.text = if (hayLectura) resumen(json)
                    else "No se reconocieron valores clínicos. No hay nada que guardar."
                confirmar.isEnabled = hayLectura
                descartar.isEnabled = hayLectura
            }
        }.start()
    }

    /** Copia los datos de idioma de assets a filesDir (solo la primera vez). */
    private fun prepararDatosIdioma() {
        val dir = File(filesDir, "tessdata")
        val destino = File(dir, "spa.traineddata")
        if (destino.exists()) return
        dir.mkdirs()
        assets.open("tessdata/spa.traineddata").use { entrada ->
            FileOutputStream(destino).use { salida -> entrada.copyTo(salida) }
        }
    }

    private fun resumen(json: String): String {
        val medidas = JSONObject(json).optJSONObject("medidas") ?: JSONObject()
        fun valor(clave: String): String =
            if (medidas.isNull(clave)) "No detectado" else medidas.optString(clave)
        return "LECTURA PROVISIONAL — revisa antes de guardar. " +
            "Sistólica: ${valor("tension_sistolica")} mmHg · " +
            "Diastólica: ${valor("tension_diastolica")} mmHg · " +
            "Pulso: ${valor("ocr_pulso")} lpm"
    }

    private fun confirmarLectura() {
        val json = pendiente ?: return
        val guardado = BuzonCentral.insertar(applicationContext, json)
        pendiente = if (guardado) null else json
        confirmar.isEnabled = !guardado
        descartar.isEnabled = true
        resultado.text = if (guardado) {
            "Lectura confirmada y guardada en el almacenamiento cifrado."
        } else {
            "No se pudo guardar la lectura. Sigue pendiente; puedes reintentar o descartarla."
        }
    }

    private fun descartarLectura() {
        pendiente = null
        confirmar.isEnabled = false
        descartar.isEnabled = false
        resultado.text = "Lectura descartada. No se ha guardado ningún dato."
    }

    /**
     * OCR provisional. Los campos ausentes son null, nunca cero; el
     * Sanitizador y la confirmación del usuario deciden si se incorporan.
     */
    private fun parsear(texto: String): String {
        val tension = Regex("(\\d{2,3})\\s*/\\s*(\\d{2,3})").find(texto)
        val pulso = Regex("(\\d{2,3})\\s*(?:ppm|lpm)", RegexOption.IGNORE_CASE).find(texto)
        val sistolica = tension?.groupValues?.getOrNull(1)?.toIntOrNull()
        val diastolica = tension?.groupValues?.getOrNull(2)?.toIntOrNull()
        val frecuencia = pulso?.groupValues?.getOrNull(1)?.toIntOrNull()
        val bootCount = try {
            Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Exception) { null }
        val medidas = JSONObject()
            .put("tension_sistolica", sistolica ?: JSONObject.NULL)
            .put("tension_diastolica", diastolica ?: JSONObject.NULL)
            .put("ocr_pulso", frecuencia ?: JSONObject.NULL)
        return JSONObject()
            .put("modulo", "ocr")
            .put("timestampMs", System.currentTimeMillis())
            .put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
            .put("bootCount", bootCount ?: JSONObject.NULL)
            .put("procedencia", "DISPOSITIVO_OCR")
            .put("medidas", medidas)
            .toString()
    }
}
