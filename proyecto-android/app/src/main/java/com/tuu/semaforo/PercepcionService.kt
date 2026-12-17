package com.tuu.semaforo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.LifecycleService
import java.util.Calendar
import org.json.JSONObject

/**
 * Orquestador de percepcion (Blueprint bloques 3/6).
 * - Notificacion persistente SILENCIOSA; si el usuario la desliza
 *   (deleteIntent) o pulsa Detener, TODOS los sensores se apagan aqui.
 * - Trigger matutino: ACTION_USER_PRESENT -> 5 s de voz -> DSP audio.
 * - Trigger diurno: mismo evento -> 5 s de camara frontal silenciosa.
 * - Trigger nocturno: cargando + inmóvil + oscuridad + hora -> VAD:
 *   10 s de audio cada 5 min; solo se analizan los que superan umbral.
 * Nada se persiste: buffers en RAM, destruidos al salir de cada analisis.
 */
class PercepcionService : LifecycleService() {

    companion object {
        const val TAG = "SemaforoPercepcion"
        const val CANAL_ID = "percepcion_silenciosa"
        const val ACCION_PARAR = "com.tuu.semaforo.PARAR_SENSORES"
        private const val UMBRAL_RONQUIDO = 0.008f
    }

    @Volatile
    private var corriendo = true
    private var receptorTrigger: BroadcastReceiver? = null
    private var receptorParada: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        notificar()
        registrarTriggers()
        motorNocturno().start()
        Log.i(TAG, "Servicio de percepcion activo")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        corriendo = false
        if (receptorTrigger != null) {
            unregisterReceiver(receptorTrigger)
            receptorTrigger = null
        }
        if (receptorParada != null) {
            unregisterReceiver(receptorParada)
            receptorParada = null
        }
        Log.i(TAG, "Servicio de percepcion apagado")
        super.onDestroy()
    }

    // -------- notificacion silenciosa, deslizable = apagar todo --------
    private fun notificar() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val canal = NotificationChannel(
            CANAL_ID, "Percepcion", NotificationManager.IMPORTANCE_NONE
        )
        canal.setSound(null, null)
        nm.createNotificationChannel(canal)

        val parar = Intent(ACCION_PARAR)
        val pIntent = PendingIntent.getBroadcast(
            this, 0, parar,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = Notification.Builder(this, CANAL_ID)
            .setContentTitle("Semaforo Biologico")
            .setContentText("Sensores activos. Desliza o pulsa Detener para apagar.")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(false)
            .addAction(0, "Detener sensores", pIntent)
            .setDeleteIntent(pIntent)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                1, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(1, n)
        }
    }

    private fun registrarTriggers() {
        receptorParada = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                Log.i(TAG, "Soberania del usuario: apagando todos los sensores")
                stopSelf()
            }
        }
        registrarInterno(receptorParada, android.content.IntentFilter(ACCION_PARAR))

        receptorTrigger = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_USER_PRESENT) {
                    return
                }
                Thread {
                    // Trigger matutino: 5 s de voz -> DSP audio -> logcat
                    try {
                        val buf = AudioCapturer.grabar(applicationContext, 5000)
                        if (buf != null && buf.size > 8000) {
                            try {
                                guardarEvento("voz", NativeIA.analizarAudio(buf), 5000)
                                Log.i(TAG, "Análisis acústico completado.")
                            } finally {
                                buf.fill(0)
                            }
                        } else {
                            Log.w(TAG, "AUDIO: captura insuficiente")
                            buf?.fill(0)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "AUDIO: " + e.message)
                    }
                    // Trigger diurno: 5 s de camara frontal silenciosa
                    try {
                        VisionCapturer.capturar(this@PercepcionService, applicationContext, 5000) { json ->
                            guardarEvento("vision", json, 5000)
                            Log.i(TAG, "Análisis visual completado.")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "VISION: " + e.message)
                    }
                }.start()
            }
        }
        val filtro = IntentFilter(Intent.ACTION_USER_PRESENT)
        registrarInterno(receptorTrigger, filtro)
    }

    // Android 14 exige declarar si un receiver dinámico es exportado o no.
    // Ambos receivers son internos: el sistema puede entregarles sus
    // broadcasts protegidos (USER_PRESENT) y la app sus propios intents.
    private fun registrarInterno(r: BroadcastReceiver?, f: IntentFilter) {
        if (r == null) return
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(r, f)
        }
    }

    /** Persiste solo métricas derivadas; nunca buffers PCM ni JSON clínico en Logcat. */
    private fun guardarEvento(modulo: String, json: String, duracionMs: Int) {
        val datos = try { JSONObject(json) } catch (_: Exception) { return }
        if (datos.has("error")) return
        val bootCount = try {
            Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Exception) { null }
        val evento = JSONObject()
            .put("modulo", modulo)
            .put("timestampMs", System.currentTimeMillis())
            .put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
            .put("bootCount", bootCount ?: JSONObject.NULL)
            .put("procedencia", "SENSOR_MOVIL")
            .put("duracionMs", duracionMs)
            .put("datos", datos)
        BuzonCentral.insertar(applicationContext, evento.toString())
    }

    // -------- Motor C: noche --------
    private fun motorNocturno(): Thread {
        return Thread {
            while (corriendo) {
                try {
                    if (esNoche() && cargando() && oscuro() && inmobil()) {
                        val buf = AudioCapturer.grabar(applicationContext, 10000)
                        if (buf != null) {
                            try {
                                if (buf.size >= 8000 && AudioCapturer.rms(buf) > UMBRAL_RONQUIDO) {
                                    Log.i(TAG, "Evento acústico nocturno detectado.")
                                    guardarEvento("voz_nocturna", NativeIA.analizarAudio(buf), 10000)
                                }
                            } finally {
                                buf.fill(0)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "noche: " + e.message)
                }
                var dormido = 0
                while (corriendo && dormido < 300) {
                    Thread.sleep(1000)
                    dormido++
                }
            }
        }
    }

    private fun esNoche(): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return h >= 23 || h < 7
    }

    private fun cargando(): Boolean {
        val bm = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false
        val estado = bm.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return estado == BatteryManager.BATTERY_STATUS_CHARGING ||
            estado == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun oscuro(): Boolean {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return false
        var lux = Float.MAX_VALUE
        val oyente = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                lux = e.values[0]
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(oyente, sensor, SensorManager.SENSOR_DELAY_UI)
        try {
            Thread.sleep(300)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        sm.unregisterListener(oyente)
        return lux < 5.0f
    }

    private fun inmobil(): Boolean {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return true
        val datos = ArrayList<Float>()
        val oyente = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val mag = Math.sqrt(
                    (e.values[0] * e.values[0] +
                     e.values[1] * e.values[1] +
                     e.values[2] * e.values[2]).toDouble()
                ).toFloat()
                synchronized(datos) { datos.add(mag) }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(oyente, sensor, SensorManager.SENSOR_DELAY_UI)
        try {
            Thread.sleep(2000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        sm.unregisterListener(oyente)
        synchronized(datos) {
            if (datos.size < 10) {
                return true
            }
            var m = 0.0
            for (v in datos) m += v
            m /= datos.size
            var varianza = 0.0
            for (v in datos) varianza += (v - m) * (v - m)
            varianza /= datos.size
            return varianza < 0.05
        }
    }
}
