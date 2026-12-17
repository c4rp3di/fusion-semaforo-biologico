package com.tuu.semaforo

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import org.json.JSONObject
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Motor B: captura pasiva con CameraX. Camara frontal, 5 s, SIN preview:
 * nada se muestra y nada se guarda. Por frame se extraen dos senales
 * compactas (RAM) y el frame se destruye:
 *   - meanGreen: luminancia media del ROI facial (proxy canal verde, rPPG)
 *   - darkRatio: fraccion de pixeles oscuros en el ROI de ojos (PERCLOS)
 */
object VisionCapturer {
    private const val TAG = "SemaforoVision"

    fun permisoConcedido(context: Context): Boolean {
        return context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("RestrictedApi")
    fun capturar(owner: LifecycleOwner, context: Context, milis: Int, cb: (String) -> Unit) {
        if (!permisoConcedido(context)) {
            cb("{\"error\":\"permiso_denegado\"}")
            return
        }
        if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) {
            cb("{\"error\":\"ciclo_vida_finalizado\"}")
            return
        }
        val pool: ExecutorService = Executors.newSingleThreadExecutor()
        val fin = AtomicBoolean(false)
        val greens = ArrayList<Float>()
        val darks = ArrayList<Float>()
        val stamps = ArrayList<Float>()
        val t0 = System.nanoTime()


        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

        // CameraX exige hilo principal: getInstance y bindToLifecycle se
        // ejecutan aqui; el analizador corre en su pool y el cierre en el
        // hilo de espera, como antes.
        mainHandler.post {
            try {
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(pool, ImageAnalysis.Analyzer { img: ImageProxy ->
            if (!fin.get()) {
                try {
                    val planoY = img.planes[0]
                    val buf = planoY.buffer
                    val w = img.width
                    val h = img.height
                    val stride = planoY.rowStride
                    val y0 = (h * 0.20).toInt()
                    val y1 = (h * 0.55).toInt()
                    val x0 = (w * 0.25).toInt()
                    val x1 = (w * 0.75).toInt()
                    var suma = 0.0
                    var cuenta = 0
                    var oscuros = 0
                    var total = 0
                    var y = y0
                    while (y < y1) {
                        var x = x0
                        while (x < x1) {
                            val v = buf.get(y * stride + x).toInt() and 0xFF
                            suma += v
                            cuenta++
                            total++
                            if (v < 60) {
                                oscuros++
                            }
                            x += 2
                        }
                        y += 2
                    }
                    if (cuenta > 0) {
                        greens.add((suma / cuenta).toFloat())
                        darks.add((oscuros.toDouble() / total).toFloat())
                        stamps.add((System.nanoTime() - t0) / 1e9f)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "frame descartado: " + e.message)
                }
            }
            img.close()
            if (!fin.get() && stamps.size >= 2 &&
                (System.nanoTime() - t0) / 1e6 >= milis) {
                fin.set(true)
            }
        })

                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    mainHandler.post {
                        try {
                            val provider = future.get()
                            provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                Thread {
                    while (!fin.get() && (System.nanoTime() - t0) / 1e6 < milis) {
                        Thread.sleep(50)
                    }
                    fin.set(true)
                    try {
                        provider.unbindAll()
                    } catch (e: Exception) {
                        // ya desligado
                    }
                    pool.shutdown()
                    val json = if (stamps.size < 2) {
                        JSONObject().put("error", "captura_insuficiente").toString()
                    } else {
                        NativeIA.analizarVision(
                            greens.toFloatArray(), darks.toFloatArray(),
                            stamps.toFloatArray(), stamps.size
                        )
                    }
                    cb(json)
                }.start()
                        } catch (e: Exception) {
                            Log.e(TAG, "camara no disponible: " + e.message)
                            fin.set(true)
                            pool.shutdown()
                            cb("{\"error\":\"camara_no_disponible\"}")
                        }
                    }
                }, java.util.concurrent.Executors.newSingleThreadExecutor())
            } catch (e: Exception) {
                Log.e(TAG, "camara no disponible: " + e.message)
                fin.set(true)
                pool.shutdown()
                cb("{\"error\":\"camara_no_disponible\"}")
            }
        }
    }
}
