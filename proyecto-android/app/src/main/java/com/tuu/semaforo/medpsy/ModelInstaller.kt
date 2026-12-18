package com.tuu.semaforo.medpsy

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import com.tuu.semaforo.DiagnosticEventLog

/**
 * Bloque 4.2 B1: instalacion del GGUF de MedPsy por SAF (sin permiso
 * INTERNET). Copia en streaming a filesDir, comprueba la cabecera "GGUF"
 * ANTES del hash, calcula SHA-256 durante la copia y borra el parcial si
 * algo falla o se cancela.
 */
object ModelInstaller {

    const val DESTINO = "explainer.gguf"
    const val TAMANO_REFERENCIA_BYTES = 1280L * 1024 * 1024 // 1,28 GB (para progreso)

    data class Resultado(val ok: Boolean, val mensaje: String, val sha256: String?)

    fun rutaModelo(context: Context): String = File(context.filesDir, DESTINO).absolutePath

    fun modeloInstalado(context: Context): Boolean = File(context.filesDir, DESTINO).exists()
    private fun metadata(context: Context) =
        context.getSharedPreferences("semaforo_diagnostic_metadata", Context.MODE_PRIVATE)
    fun sha256Verificado(context: Context): String? = metadata(context).getString("model_sha256", null)
    fun verificadoEnMs(context: Context): Long = metadata(context).getLong("model_verified_at_ms", 0L)

    /** Elimina modelo, instalación parcial y metadatos de verificación. */
    fun eliminarModelo(context: Context): Boolean {
        var correcto = true
        listOf(
            File(context.filesDir, DESTINO),
            File(context.filesDir, DESTINO + ".part")
        ).forEach { fichero ->
            if (fichero.exists() && !fichero.delete()) correcto = false
        }
        val metadataOk = runCatching { metadata(context).edit().clear().commit() }.getOrDefault(false)
        return correcto && metadataOk
    }

    fun instalar(context: Context, uri: Uri, sha256Esperado: String, progreso: (Int) -> Unit): Resultado {
        val tmp = File(context.filesDir, DESTINO + ".part")
        val dest = File(context.filesDir, DESTINO)
        tmp.delete()
        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return Resultado(false, "No se pudo abrir el fichero seleccionado", null)
            val md = MessageDigest.getInstance("SHA-256")
            var leidos = 0L
            var cabeceraValida = true
            val buf = ByteArray(1 shl 20)
            input.use { ins ->
                tmp.outputStream().use { out ->
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        if (leidos == 0L) {
                            // Cabecera GGUF: magic "GGUF" en los 4 primeros bytes
                            cabeceraValida = n >= 4 && buf[0] == 'G'.code.toByte() &&
                                buf[1] == 'G'.code.toByte() && buf[2] == 'U'.code.toByte() &&
                                buf[3] == 'F'.code.toByte()
                            if (!cabeceraValida) break
                        }
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                        leidos += n
                        progreso(((leidos * 100) / TAMANO_REFERENCIA_BYTES).toInt().coerceIn(0, 99))
                    }
                }
            }
            if (!cabeceraValida) {
                tmp.delete()
                return Resultado(false, "El fichero no es un modelo GGUF", null)
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (leidos == 0L) {
                tmp.delete()
                return Resultado(false, "Fichero vacío", null)
            }
            if (hex != sha256Esperado) {
                tmp.delete()
                return Resultado(false, "SHA-256 no coincide (fichero corrupto o equivocado)", hex)
            }
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                return Resultado(false, "No se pudo finalizar la instalación", hex)
            }
            metadata(context).edit().putString("model_sha256", hex)
                .putLong("model_verified_at_ms", System.currentTimeMillis()).apply()
            DiagnosticEventLog.record("INFO", "model", "install_verified", "sha256_ok")
            progreso(100)
            Resultado(true, "Modelo instalado y verificado", hex)
        } catch (e: Exception) {
            tmp.delete()
            DiagnosticEventLog.record("ERROR", "model", "install_failed", e.javaClass.simpleName)
            Resultado(false, "Instalación cancelada: " + (e.message ?: "error"), null)
        }
    }
}