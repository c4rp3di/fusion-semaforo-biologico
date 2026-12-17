package com.tuu.semaforo
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.tuu.semaforo.medpsy.MedPsyExplainer
import com.tuu.semaforo.medpsy.ModelInstaller
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object VolcadoDiagnostico {
    @Suppress("DEPRECATION")
    fun generar(context: Context): String {
        val app = context.applicationContext
        DiagnosticEventLog.initialize(app)
        val fecha = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date())
        val pm = app.packageManager
        val info = pm.getPackageInfo(app.packageName, 0)
        val versionCode = info.longVersionCode
        val debug = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val modelFile = File(ModelInstaller.rutaModelo(app))
        val exists = modelFile.isFile
        val sha = ModelInstaller.sha256Verificado(app)
        val verifiedAt = ModelInstaller.verificadoEnMs(app)
        val nativeRaw = NativeIA.diagnosticoNativo()
        val nativeJson = runCatching { JSONObject(nativeRaw) }.getOrNull()
        val nativePretty = nativeJson?.toString(2) ?: nativeRaw
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val pssKb = runCatching { Debug.getPss() }.getOrDefault(-1)
        val runtime = Runtime.getRuntime()
        val internet = runCatching {
            pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.contains("android.permission.INTERNET") == true
        }.getOrDefault(false)
        val nativeLoaded = NativeIA.bibliotecaCargada()
        val events = DiagnosticEventLog.snapshot()
        val errors = DiagnosticEventLog.errores()
        val lastLoad = events.lastOrNull { it.component == "medpsy" && it.event == "model_load" }
        val lastInference = events.lastOrNull { it.component == "medpsy" && it.event == "inference" }
        return buildString {
            appendLine("SEMÁFORO BIOLÓGICO — VOLCADO DE DIAGNÓSTICO COMPLETO")
            appendLine("Generado: $fecha")
            appendLine("Informe técnico. No incluye respuestas, medidas, síntomas ni historial clínico.")
            appendLine()
            appendLine("[APLICACIÓN]")
            appendLine("Paquete: ${app.packageName}")
            appendLine("Versión: ${info.versionName ?: "unknown"} ($versionCode)")
            appendLine("Build: ${if (debug) "debug" else "release"}")
            appendLine("Android: ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
            appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Arquitectura preferida: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "no disponible"}")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine()
            appendLine("[MODELO]")
            appendLine("Instalado: ${if (exists) "sí" else "no"}")
            appendLine("Nombre lógico: ${ModelInstaller.DESTINO}")
            appendLine("Ruta lógica: almacenamiento privado de la app/files/${ModelInstaller.DESTINO}")
            appendLine("Tamaño: ${if (exists) "${modelFile.length()} bytes (${modelFile.length() / (1024.0 * 1024.0)} MiB)" else "no disponible"}")
            appendLine("SHA-256 verificado: ${sha ?: "NO REGISTRADO"}")
            appendLine("SHA-256 esperado: ${MedPsyExplainer.SHA256_ESPERADO}")
            appendLine("Verificación registrada: ${if (verifiedAt > 0) SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date(verifiedAt)) else "sin registro"}")
            appendLine("No se fuerza la carga del modelo para generar este informe.")
            appendLine()
            appendLine("[MOTOR NATIVO]")
            appendLine("Biblioteca JNI cargada: $nativeLoaded")
            appendLine(nativePretty)
            appendLine("Las capas GPU se declaran no verificables si el backend no expone confirmación.")
            appendLine()
            appendLine("[RENDIMIENTO]")
            appendLine("Última carga MedPsy: ${lastLoad?.durationMs?.toString() ?: "sin datos"} ms")
            appendLine("Última inferencia MedPsy: ${lastInference?.durationMs?.toString() ?: "sin datos"} ms")
            appendLine("Tokens, tokens/s, contexto y finish reason: last_generation en el bloque nativo.")
            appendLine("Sin inferencia previa: finish_reason=NOT_RUN.")
            appendLine()
            appendLine("[MEMORIA]")
            appendLine("RAM total: ${mem.totalMem / (1024L * 1024L)} MiB")
            appendLine("RAM disponible: ${mem.availMem / (1024L * 1024L)} MiB")
            appendLine("Umbral de memoria baja: ${mem.threshold / (1024L * 1024L)} MiB")
            appendLine("PSS del proceso: ${if (pssKb >= 0) "$pssKb KiB" else "no disponible"}")
            appendLine("Heap Java usado: ${(runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)} MiB")
            appendLine("Heap Java máximo: ${runtime.maxMemory() / (1024L * 1024L)} MiB")
            appendLine()
            appendLine("[ÚLTIMOS ERRORES Y FALLBACK]")
            if (errors.isEmpty()) appendLine("Sin errores/avisos técnicos registrados.")
            else errors.takeLast(40).forEach { appendLine(it.asText()) }
            appendLine()
            appendLine("[INTEGRIDAD]")
            appendLine("Biblioteca JNI: ${if (nativeLoaded) "OK" else "FALLO/NO DISPONIBLE"}")
            appendLine("Modelo GGUF: ${if (exists && modelFile.length() > 0) "OK" else "NO DISPONIBLE"}")
            appendLine("SHA de instalación: ${if (sha != null) "registrado" else "no registrado"}")
            appendLine("Permiso INTERNET declarado: ${if (internet) "SÍ — revisar zero-network" else "NO"}")
            appendLine("Eventos técnicos en búfer: ${events.size}/200")
            appendLine()
            appendLine("[EVENTOS RECIENTES]")
            if (events.isEmpty()) appendLine("Sin eventos técnicos.")
            else events.takeLast(100).forEach { appendLine(it.asText()) }
            appendLine()
            appendLine("[PRIVACIDAD Y LÍMITES]")
            appendLine("No lee Logcat completo ni exporta historial clínico.")
            appendLine("No incluye prompts ni salida cruda del modelo.")
            appendLine("Vulkan disponible no equivale a capas descargadas: el offload efectivo se informa solo si puede confirmarse.")
        }
    }
}
