package com.tuu.semaforo

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import com.tuu.semaforo.medpsy.ModelInstaller

/**
 * Borrado irreversible de los datos locales de la aplicación.
 * No elimina documentos que el usuario haya exportado fuera del sandbox.
 */
internal object BorradoTotalLocal {

    fun ejecutar(context: Context): BorradoTotalCoordinator.Resultado {
        val app = context.applicationContext
        DiagnosticEventLog.suspender()
        return try {
            val pasos = listOf(
                "detener_sensores" to {
                    app.stopService(Intent(app, PercepcionService::class.java))
                    true
                },
                "liberar_motor_nativo" to {
                    if (!NativeIA.bibliotecaCargada()) {
                        true
                    } else {
                        var correcto = true
                        runCatching { NativeIA.cancelGeneration() }
                            .onFailure { correcto = false }
                        runCatching {
                            synchronized(NativeIA.engineSessionLock) {
                                NativeIA.freeEngine()
                            }
                        }.onFailure { correcto = false }
                        correcto
                    }
                },
                "base_datos_y_clave_keystore" to { BuzonCentral.borrarTodo(app) },
                "modelo_y_metadatos" to { ModelInstaller.eliminarModelo(app) },
                "preferencias" to { borrarPreferencias(app) },
                "archivos_internos" to { borrarContenido(app.filesDir) },
                "bases_de_datos" to { borrarContenido(app.getDatabasePath("eventos.db").parentFile) },
                "cache" to { borrarContenido(app.cacheDir) },
                "no_backup" to { borrarContenido(app.noBackupFilesDir) },
                "archivos_externos_de_app" to {
                    var correcto = true
                    if (!borrarContenido(app.getExternalFilesDir(null))) correcto = false
                    if (!borrarContenido(app.externalCacheDir)) correcto = false
                    correcto
                },
                "diagnosticos" to { DiagnosticEventLog.borrar(app) }
            )
            BorradoTotalCoordinator(pasos).ejecutar()
        } finally {
            DiagnosticEventLog.reanudar(app)
        }
    }

    private fun borrarPreferencias(context: Context): Boolean {
        val directorio = File(context.applicationInfo.dataDir, "shared_prefs")
        val nombres = mutableSetOf(
            "semaforo_local_settings",
            "semaforo_diagnostic_metadata",
            "semaforo_diagnostic_events"
        )
        directorio.listFiles()?.filter { it.isFile && it.name.endsWith(".xml") }?.forEach {
            nombres += it.name.removeSuffix(".xml")
        }

        var correcto = true
        nombres.forEach { nombre ->
            val limpiado = runCatching {
                context.getSharedPreferences(nombre, Context.MODE_PRIVATE).edit().clear().commit()
            }.getOrDefault(false)
            if (!limpiado) correcto = false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val borrado = runCatching { context.deleteSharedPreferences(nombre) }.getOrDefault(false)
                val fichero = File(directorio, "$nombre.xml")
                if (!borrado && fichero.exists()) correcto = false
            }
        }
        if (!borrarContenido(directorio)) correcto = false
        return correcto
    }

    /** Borra el contenido, pero conserva el directorio raíz de Android. */
    private fun borrarContenido(directorio: File?): Boolean {
        if (directorio == null || !directorio.exists()) return true
        val hijos = directorio.listFiles() ?: return false
        var correcto = true
        hijos.forEach { if (!borrarRecursivo(it)) correcto = false }
        return correcto
    }

    private fun borrarRecursivo(fichero: File): Boolean {
        var correcto = true
        if (fichero.isDirectory) {
            val hijos = fichero.listFiles() ?: return false
            hijos.forEach { if (!borrarRecursivo(it)) correcto = false }
        }
        if (fichero.exists() && !fichero.delete()) correcto = false
        return correcto
    }
}
