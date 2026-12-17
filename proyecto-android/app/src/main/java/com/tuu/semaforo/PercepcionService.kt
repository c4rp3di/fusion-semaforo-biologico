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
import androidx.lifecycle.LifecycleService
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/** Orquestador local. La sesión activa comparte cancelación con AudioRecord y CameraX. */
class PercepcionService : LifecycleService() {
    companion object {
        const val TAG = "SemaforoPercepcion"
        const val CANAL_ID = "percepcion_silenciosa"
        const val ACCION_PARAR = "com.tuu.semaforo.PARAR_SENSORES"
        private const val UMBRAL_RONQUIDO = 0.008f
    }

    @Volatile private var corriendo = true
    private val capturaEnCurso = AtomicBoolean(false)
    private val lifecycleLock = Any()
    private val sesionActiva = AtomicReference<CaptureSession?>(null)
    private var receptorTrigger: BroadcastReceiver? = null
    private var receptorParada: BroadcastReceiver? = null
    @Volatile private var hiloTrigger: Thread? = null
    @Volatile private var hiloNoche: Thread? = null

    override fun onCreate() {
        super.onCreate()
        notificar()
        registrarTriggers()
        hiloNoche = motorNocturno().also { it.start() }
        DiagnosticEventLog.record("INFO", "perception", "service_started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        val sesion = synchronized(lifecycleLock) {
            corriendo = false
            sesionActiva.getAndSet(null)
        }
        sesion?.cancelar()
        hiloTrigger?.interrupt()
        hiloNoche?.interrupt()
        receptorTrigger?.let { runCatching { unregisterReceiver(it) } }
        receptorTrigger = null
        receptorParada?.let { runCatching { unregisterReceiver(it) } }
        receptorParada = null
        DiagnosticEventLog.record("INFO", "perception", "service_stopped")
        super.onDestroy()
    }

    private fun notificar() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val canal = NotificationChannel(
            CANAL_ID, "Percepción local", NotificationManager.IMPORTANCE_LOW
        ).apply { setSound(null, null) }
        nm.createNotificationChannel(canal)
        val parar = Intent(ACCION_PARAR).setPackage(packageName)
        val pIntent = PendingIntent.getBroadcast(
            this, 0, parar,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = Notification.Builder(this, CANAL_ID)
            .setContentTitle("Semáforo Biológico")
            .setContentText("Monitorización local activa. Desliza o pulsa Detener para apagar.")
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
        } else startForeground(1, n)
    }

    private fun registrarTriggers() {
        receptorParada = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                DiagnosticEventLog.record("INFO", "perception", "user_stop_requested")
                stopSelf()
            }
        }
        registrarInterno(receptorParada, IntentFilter(ACCION_PARAR))
        receptorTrigger = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_PRESENT) iniciarCapturaDesbloqueo()
            }
        }
        registrarInterno(receptorTrigger, IntentFilter(Intent.ACTION_USER_PRESENT))
    }

    private fun iniciarCapturaDesbloqueo() {
        val sesion = synchronized(lifecycleLock) {
            if (!corriendo || !capturaEnCurso.compareAndSet(false, true)) return
            CaptureSession().also { sesionActiva.set(it) }
        }
        val worker = Thread({
            try {
                val pcm = AudioCapturer.grabar(applicationContext, 5000, sesion)
                if (pcm != null) {
                    try {
                        if (!sesion.cancelada && corriendo) guardarEvento("voz", NativeIA.analizarAudio(pcm), 5000, sesion)
                    } finally { pcm.fill(0) }
                }
                if (!sesion.cancelada && corriendo) {
                    val latch = CountDownLatch(1)
                    VisionCapturer.capturar(this, applicationContext, 5000, sesion) { json ->
                        try {
                            if (!sesion.cancelada && corriendo) guardarEvento("vision", json, 5000, sesion)
                        } finally { latch.countDown() }
                    }
                    if (!latch.await(8, TimeUnit.SECONDS)) sesion.cancelar()
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                sesion.cancelar()
            } catch (e: Exception) {
                DiagnosticEventLog.record("WARN", "perception", "unlock_capture_failed", e.javaClass.simpleName)
            } finally {
                finalizarSesion(sesion)
            }
        }, "Semaforo-Trigger-Desbloqueo")
        hiloTrigger = worker
        worker.start()
    }

    private fun finalizarSesion(sesion: CaptureSession) {
        synchronized(lifecycleLock) {
            sesionActiva.compareAndSet(sesion, null)
            capturaEnCurso.set(false)
        }
        if (hiloTrigger === Thread.currentThread()) hiloTrigger = null
    }

    private fun registrarInterno(r: BroadcastReceiver?, f: IntentFilter) {
        if (r == null) return
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(r, f)
    }

    /** Persiste solo métricas derivadas; nunca buffers PCM ni JSON clínico en Logcat. */
    private fun guardarEvento(
        modulo: String,
        json: String,
        duracionMs: Int,
        sesion: CaptureSession
    ) {
        val datos = try { JSONObject(json) } catch (_: Exception) { return }
        if (datos.has("error")) return
        // La inserción queda protegida respecto a cancelar(): al detener,
        // ninguna escritura pendiente puede comenzar después de la parada.
        sesion.ejecutarSiActiva {
            if (corriendo) {
                val bootCount = try { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT) }
                    catch (_: Exception) { null }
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
        }
    }

    private fun motorNocturno(): Thread = Thread({
        while (corriendo && !Thread.currentThread().isInterrupted) {
            try {
                if (esNoche() && cargando() && oscuro() && inmobil()) capturarMuestraNocturna()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            } catch (e: Exception) {
                DiagnosticEventLog.record("WARN", "perception", "night_cycle_failed", e.javaClass.simpleName)
            }
            try {
                var dormido = 0
                while (corriendo && !Thread.currentThread().isInterrupted && dormido < 300) {
                    Thread.sleep(1000)
                    dormido++
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
    }, "Semaforo-Monitor-Nocturno")

    private fun capturarMuestraNocturna() {
        val sesion = synchronized(lifecycleLock) {
            if (!corriendo || !capturaEnCurso.compareAndSet(false, true)) return
            CaptureSession().also { sesionActiva.set(it) }
        }
        try {
            val pcm = AudioCapturer.grabar(applicationContext, 10000, sesion)
            if (pcm != null) {
                try {
                    if (!sesion.cancelada && corriendo && AudioCapturer.rms(pcm) > UMBRAL_RONQUIDO) {
                        guardarEvento("voz_nocturna", NativeIA.analizarAudio(pcm), 10000, sesion)
                    }
                } finally { pcm.fill(0) }
            }
        } finally { finalizarSesion(sesion) }
    }

    private fun esNoche(): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return h >= 23 || h < 7
    }

    private fun cargando(): Boolean {
        val bm = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val estado = bm.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return estado == BatteryManager.BATTERY_STATUS_CHARGING ||
            estado == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun oscuro(): Boolean {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return false
        var lux = Float.MAX_VALUE
        val oyente = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { lux = e.values[0] }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(oyente, sensor, SensorManager.SENSOR_DELAY_UI)
        try { Thread.sleep(300) } finally { sm.unregisterListener(oyente) }
        return lux < 5.0f
    }

    private fun inmobil(): Boolean {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return true
        val datos = ArrayList<Float>()
        val oyente = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val mag = Math.sqrt(
                    (e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble()
                ).toFloat()
                synchronized(datos) { datos.add(mag) }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(oyente, sensor, SensorManager.SENSOR_DELAY_UI)
        try { Thread.sleep(2000) } finally { sm.unregisterListener(oyente) }
        synchronized(datos) {
            if (datos.size < 10) return true
            val media = datos.sum().toDouble() / datos.size
            val varianza = datos.sumOf { (it - media) * (it - media) } / datos.size
            return varianza < 0.05
        }
    }
}
