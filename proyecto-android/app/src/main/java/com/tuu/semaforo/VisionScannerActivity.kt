package com.tuu.semaforo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import java.util.concurrent.Executor

/**
 * Captura visual observacional bajo demanda.
 * La foto solo vive en RAM; se conserva un evento técnico cifrado.
 * No ejecuta modelos ni crea medidas clínicas ni modifica el semáforo.
 */
class VisionScannerActivity : ComponentActivity() {

    companion object {
        private const val TAG = "SemaforoOjo"
        private val ZONAS = arrayOf("piel", "una", "ojo", "boca")
    }

    private var captura: ImageCapture? = null
    private var camara: Camera? = null
    private var proveedor: ProcessCameraProvider? = null
    private var frontal = false
    private var linterna = false
    private var zona = "piel"
    private var botonLinterna: Button? = null
    private var botonCaptura: Button? = null
    private lateinit var previewView: PreviewView
    private lateinit var guiaZona: TextView
    private lateinit var resultado: TextView
    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private val execPrincipal = Executor { hiloPrincipal.post(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.CAMERA) !=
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
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        ui.addView(previewView)

        val filaZonas = LinearLayout(this)
        filaZonas.orientation = LinearLayout.HORIZONTAL
        for (z in ZONAS) {
            val b = Button(this)
            b.text = z
            b.setOnClickListener {
                zona = z
                actualizarGuiaZona()
                resultado.text = "Zona seleccionada: " + z
            }
            filaZonas.addView(b, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        ui.addView(filaZonas)

        guiaZona = TextView(this)
        guiaZona.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        guiaZona.text = GuiaCapturaVisual.instruccion(zona)
        ui.addView(guiaZona)

        val filaControles = LinearLayout(this)
        filaControles.orientation = LinearLayout.HORIZONTAL

        val cambiar = Button(this)
        cambiar.text = "Cambiar cámara"
        cambiar.setOnClickListener {
            apagarLinterna()
            frontal = !frontal
            arrancarCamara()
        }
        filaControles.addView(cambiar, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val flash = Button(this)
        botonLinterna = flash
        flash.text = "Linterna"
        flash.setOnClickListener { alternarLinterna() }
        filaControles.addView(flash, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actualizarGuiaZona()
        ui.addView(filaControles)

        val capturar = Button(this)
        botonCaptura = capturar
        capturar.text = "Registrar observación visual"
        capturar.setOnClickListener { capturarFoto() }
        ui.addView(capturar)

        resultado = TextView(this)
        resultado.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        resultado.text = "Zona: piel. Encuadra la zona con buena luz y enfoque. Esta versión solo registra la captura y su calidad técnica; no diagnostica."
        ui.addView(resultado)

        setContentView(ui)
    }

    private fun arrancarCamara() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                proveedor = provider
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val casoCaptura = ImageCapture.Builder().build()
                captura = casoCaptura
                provider.unbindAll()
                val selector = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                camara = provider.bindToLifecycle(
                    this@VisionScannerActivity, selector, preview, casoCaptura)
            } catch (e: Exception) {
                Log.e(TAG, "camara no disponible: " + e.message)
                resultado.text = "Camara no disponible: " + e.message
            }
        }, execPrincipal)
    }

    private fun alternarLinterna() {
        if (!GuiaCapturaVisual.permiteLinterna(zona)) {
            apagarLinterna()
            Toast.makeText(this, "No uses la linterna para fotografiar el ojo.", Toast.LENGTH_SHORT).show()
            return
        }
        val c = camara ?: return
        val nuevoEstado = !linterna
        try {
            c.cameraControl.enableTorch(nuevoEstado)
            linterna = nuevoEstado
            actualizarTextoLinterna()
        } catch (e: Exception) {
            linterna = false
            actualizarTextoLinterna()
            Toast.makeText(this, "Esta cámara no tiene linterna", Toast.LENGTH_SHORT).show()
        }
    }

    private fun apagarLinterna() {
        if (linterna) {
            try { camara?.cameraControl?.enableTorch(false) } catch (e: Exception) { /* ya apagada */ }
        }
        linterna = false
        actualizarTextoLinterna()
    }

    private fun actualizarGuiaZona() {
        if (!::guiaZona.isInitialized) return
        guiaZona.text = GuiaCapturaVisual.instruccion(zona)
        if (!GuiaCapturaVisual.permiteLinterna(zona)) {
            apagarLinterna()
        } else {
            actualizarTextoLinterna()
        }
    }

    private fun actualizarTextoLinterna() {
        botonLinterna?.apply {
            isEnabled = GuiaCapturaVisual.permiteLinterna(zona)
            text = when {
                !GuiaCapturaVisual.permiteLinterna(zona) -> "No usar en ojos"
                linterna -> "Apagar linterna"
                else -> "Linterna"
            }
        }
    }

    private fun capturarFoto() {
        if (botonCaptura?.isEnabled == false) return
        val ic = captura
        if (ic == null) {
            resultado.text = "La cámara todavía no está preparada. Inténtalo de nuevo."
            return
        }
        // Congelar la zona en el instante de captura: el usuario puede cambiarla
        // mientras CameraX entrega/procesa el frame.
        val zonaCapturada = zona
        botonCaptura?.isEnabled = false
        resultado.text = "Capturando localmente…"
        try {
            ic.takePicture(execPrincipal, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bmp: Bitmap? = try { image.toBitmap() } catch (e: Exception) {
                            Log.w(TAG, "frame no convertible: " + e.message); null
                        }
                        image.close()
                        if (bmp != null) {
                            procesar(bmp, zonaCapturada)
                        } else {
                            resultado.text = "Captura no válida. No se ha guardado ningún registro."
                            botonCaptura?.isEnabled = true
                        }
                    } catch (e: Exception) {
                        image.close()
                        Log.w(TAG, "proceso fallido: " + e.message)
                        resultado.text = "No se pudo procesar la captura. No se ha guardado ningún registro."
                        botonCaptura?.isEnabled = true
                    }
                }
                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "captura fallida: " + exception.message)
                    resultado.text = "Captura fallida. No se ha guardado ningún registro."
                    botonCaptura?.isEnabled = true
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "captura no lanzada: " + e.message)
            resultado.text = "No se pudo iniciar la captura. Inténtalo de nuevo."
            botonCaptura?.isEnabled = true
        }
    }

    private fun procesar(bmp: Bitmap, zonaCapturada: String) {
        Thread {
            val json = try {
                VisionObservacional.crearRegistro(applicationContext, bmp, zonaCapturada)
            } catch (_: Exception) {
                """{"error":"analisis_fallido"}"""
            } finally {
                // La imagen nunca se conserva. También se libera si falla el análisis.
                if (!bmp.isRecycled) bmp.recycle()
            }
            val datos = try { org.json.JSONObject(json) } catch (_: Exception) { org.json.JSONObject().put("error", "resultado_invalido") }
            val hayError = datos.has("error")
            val guardado = !hayError && BuzonCentral.insertar(applicationContext, json)
            hiloPrincipal.post {
                resultado.text = when {
                    hayError -> "No se pudo procesar la captura. No se ha guardado ningún registro."
                    guardado -> DetalleVisualHistorial.mensajeCapturaGuardada()
                    else -> "No se pudo guardar la observación. La fotografía se ha descartado."
                }
                botonCaptura?.isEnabled = true
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        arrancarCamara()
    }

    override fun onPause() {
        // Orden del blueprint 4.2 Fase A: apagar torch -> stopRepeating ->
        // unbindAll (cierra la sesion) -> soltar referencias, ANTES de que
        // el ciclo de vida suelte la Surface (evita "Device error 3" y
        // "BufferQueue has been abandoned" del logcat del APK #64).
        apagarLinterna()
        soltarCamara()
        super.onPause()
    }

    private fun soltarCamara() {
        // CameraX: unbindAll detiene las sesiones y libera la Surface de forma ordenada
        try { proveedor?.unbindAll() } catch (e: Exception) {
            Log.w(TAG, "unbindAll: " + e.message)
        }
        captura = null
        camara = null
        proveedor = null
    }

    override fun onDestroy() {
        soltarCamara()
        super.onDestroy()
    }
}
