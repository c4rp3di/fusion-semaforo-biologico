package com.tuu.semaforo

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
            Log.i(TAG, "OCR texto: " + texto.take(400))
            val json = parsear(texto)
            BuzonCentral.insertar(applicationContext, json)
            runOnUiThread { resultado.text = json }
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

    /**
     * Regex clinicas (blueprint 3.5, modulo 3.3):
     *   tension: \\d{2,3}/\\d{2,3}   pulso: \\d{2,3} ppm|lpm
     * Valores 0 = no encontrado (honesto; no se inventa la lectura).
     */
    private fun parsear(texto: String): String {
        val tension = Regex("(\\d{2,3})\\s*/\\s*(\\d{2,3})").find(texto)
        val pulso = Regex("(\\d{2,3})\\s*(?:ppm|lpm)", RegexOption.IGNORE_CASE).find(texto)
        val sistolica = tension?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val diastolica = tension?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        val p = pulso?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return JSONObject()
            .put("modulo", "ocr")
            .put("sistolica", sistolica)
            .put("diastolica", diastolica)
            .put("pulso", p)
            .toString()
    }
}
