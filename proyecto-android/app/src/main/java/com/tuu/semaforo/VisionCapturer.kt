package com.tuu.semaforo

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import org.json.JSONObject
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Captura pasiva CameraX sin preview. Los fotogramas se procesan en RAM.
 * Las señales actuales son proxies experimentales, no medidas clínicas.
 */
object VisionCapturer {
    private const val TAG = "SemaforoVision"

    fun permisoConcedido(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun capturar(
        owner: LifecycleOwner,
        context: Context,
        milis: Int,
        sesion: CaptureSession,
        cb: (String) -> Unit
    ) {
        if (!permisoConcedido(context)) { cb(error("permiso_denegado")); return }
        if (sesion.cancelada || owner.lifecycle.currentState == Lifecycle.State.DESTROYED) {
            cb(error("captura_cancelada_o_ciclo_vida_finalizado"))
            return
        }

        val pool = Executors.newSingleThreadExecutor()
        val fin = AtomicBoolean(false)
        val callbackEmitido = AtomicBoolean(false)
        val providerRef = AtomicReference<ProcessCameraProvider?>(null)
        val analysisRef = AtomicReference<ImageAnalysis?>(null)
        val cancelHook = AtomicReference<AutoCloseable?>(null)
        val lock = Any()
        val luminancias = ArrayList<Float>()
        val oscuridades = ArrayList<Float>()
        val marcas = ArrayList<Float>()
        val inicioNs = System.nanoTime()
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val mainExecutor = Executor { command -> mainHandler.post(command) }

        fun terminar(json: String) {
            if (callbackEmitido.compareAndSet(false, true)) {
                cancelHook.getAndSet(null)?.close()
                cb(json)
            }
        }

        fun liberarCamara() {
            fin.set(true)
            mainHandler.post {
                val provider = providerRef.get()
                val analysis = analysisRef.get()
                if (provider != null && analysis != null) runCatching { provider.unbind(analysis) }
            }
            pool.shutdownNow()
        }

        cancelHook.set(sesion.alCancelar {
            liberarCamara()
            terminar(error("captura_cancelada"))
        })
        if (sesion.cancelada) return

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysisRef.set(analysis)
        analysis.setAnalyzer(pool) { img: ImageProxy ->
            try {
                if (!fin.get() && !sesion.cancelada) {
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val w = img.width
                    val h = img.height
                    val stride = plane.rowStride
                    val y0 = (h * 0.20).toInt()
                    val y1 = (h * 0.55).toInt()
                    val x0 = (w * 0.25).toInt()
                    val x1 = (w * 0.75).toInt()
                    var suma = 0.0
                    var oscuros = 0
                    var total = 0
                    var y = y0
                    while (y < y1) {
                        var x = x0
                        while (x < x1) {
                            val v = buffer.get(y * stride + x).toInt() and 0xFF
                            suma += v
                            total++
                            if (v < 60) oscuros++
                            x += 2
                        }
                        y += 2
                    }
                    if (total > 0) synchronized(lock) {
                        if (!fin.get() && !sesion.cancelada) {
                            luminancias.add((suma / total).toFloat())
                            oscuridades.add(oscuros.toFloat() / total)
                            marcas.add((System.nanoTime() - inicioNs) / 1e9f)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "frame descartado: " + e.javaClass.simpleName)
            } finally {
                img.close()
            }
        }

        val future = try {
            ProcessCameraProvider.getInstance(context.applicationContext)
        } catch (_: Exception) {
            liberarCamara()
            terminar(error("camera_provider_no_disponible"))
            return
        }
        future.addListener({
            if (sesion.cancelada || fin.get()) {
                terminar(error("captura_cancelada"))
                return@addListener
            }
            try {
                val provider = future.get()
                providerRef.set(provider)
                if (sesion.cancelada || fin.get()) {
                    liberarCamara()
                    terminar(error("captura_cancelada"))
                    return@addListener
                }
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)

                Thread {
                    try {
                        while (!fin.get() && !sesion.cancelada &&
                            (System.nanoTime() - inicioNs) / 1_000_000L < milis) {
                            Thread.sleep(40)
                        }
                        if (sesion.cancelada) {
                            terminar(error("captura_cancelada"))
                            return@Thread
                        }
                        fin.set(true)
                        mainHandler.post { runCatching { provider.unbind(analysis) } }
                        pool.shutdown()
                        pool.awaitTermination(1, TimeUnit.SECONDS)
                        val l: FloatArray
                        val d: FloatArray
                        val t: FloatArray
                        synchronized(lock) {
                            l = luminancias.toFloatArray()
                            d = oscuridades.toFloatArray()
                            t = marcas.toFloatArray()
                        }
                        val salida = if (l.size < 8 || d.size != l.size || t.size != l.size) {
                            error("captura_insuficiente")
                        } else NativeIA.analizarVision(l, d, t, l.size)
                        if (!sesion.cancelada) terminar(salida)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        terminar(error("captura_interrumpida"))
                    } catch (e: Exception) {
                        Log.e(TAG, "analisis visual fallido: " + e.javaClass.simpleName)
                        terminar(error("analisis_visual_fallido"))
                    }
                }.start()
            } catch (e: Exception) {
                Log.e(TAG, "camara no disponible: " + e.javaClass.simpleName)
                liberarCamara()
                terminar(error("camara_no_disponible"))
            }
        }, mainExecutor)
    }

    private fun error(codigo: String): String =
        JSONObject().put("error", codigo).toString()
}
