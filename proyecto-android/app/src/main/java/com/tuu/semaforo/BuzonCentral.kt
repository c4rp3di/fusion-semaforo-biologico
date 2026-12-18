package com.tuu.semaforo

import android.content.ContentValues
import android.database.Cursor
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Bloque 3.5, Buzon Central (capa D minima).
 * Tabla unica "Eventos" cifrada con SQLCipher: ahi llegan los JSON de los
 * modulos satelite (vision, audio_clinico, ocr, ble). La clave del volumen
 * se genera aleatoria al primer uso y queda envuelta por una clave AES-GCM
 * del Android Keystore (no sale del dispositivo; sin INTERNET).
 * El Core del bloque 3 no se toca: este buzon es solo para los satelites. (Reintento: Maven Central devolvio 429 en el run #39.)
 */
object BuzonCentral {
    private const val TAG = "SemaforoBuzon"
    private const val ALIAS = "semaforo_buzon_clave"
    private const val FICHERO_CLAVE = "buzon_clave.bin"

    @Volatile
    private var db: SQLiteDatabase? = null

    data class Evento(
        val id: Long,
        val fechaMs: Long,
        val modulo: String,
        val json: String
    )

    @Synchronized
    fun insertar(context: Context, json: String): Boolean {
        return try {
            val d = abrir(context.applicationContext)
            val modulo = try {
                JSONObject(json).optString("modulo", "desconocido")
            } catch (_: Exception) { "desconocido" }
            val cv = ContentValues()
            cv.put("fecha", System.currentTimeMillis())
            cv.put("modulo", modulo)
            cv.put("json", json)
            val id = d.insert("Eventos", null, cv)
            if (id < 0L) {
                Log.e(TAG, "No se pudo guardar el evento cifrado.")
                false
            } else true
        } catch (_: Exception) {
            // Nunca registrar el JSON clínico ni valores del evento en Logcat.
            Log.e(TAG, "Fallo al guardar un evento en el buzón cifrado.")
            false
        }
    }

    /** Lectura local de eventos ya cifrados, para historial y reconstrucción del snapshot. */
    @Synchronized
    fun listarEventos(
        context: Context,
        desdeMs: Long = 0L,
        modulo: String? = null,
        limite: Int = 500
    ): List<Evento> {
        val d = abrir(context.applicationContext)
        val maximo = limite.coerceIn(1, 5000)
        val sql = if (modulo == null) {
            "SELECT id, fecha, modulo, json FROM Eventos WHERE fecha >= ? ORDER BY fecha DESC, id DESC LIMIT ?"
        } else {
            "SELECT id, fecha, modulo, json FROM Eventos WHERE fecha >= ? AND modulo = ? ORDER BY fecha DESC, id DESC LIMIT ?"
        }
        val args = if (modulo == null) {
            arrayOf(desdeMs.toString(), maximo.toString())
        } else {
            arrayOf(desdeMs.toString(), modulo, maximo.toString())
        }
        val eventos = ArrayList<Evento>()
        val cursor: Cursor = d.rawQuery(sql, args)
        cursor.use {
            while (it.moveToNext()) {
                eventos.add(
                    Evento(
                        id = it.getLong(0),
                        fechaMs = it.getLong(1),
                        modulo = it.getString(2),
                        json = it.getString(3)
                    )
                )
            }
        }
        return eventos
    }

    private fun abrir(context: Context): SQLiteDatabase {
        db?.let { return it }
        System.loadLibrary("sqlcipher")
        val fichero = context.getDatabasePath("eventos.db")
        fichero.parentFile?.mkdirs()
        val d = SQLiteDatabase.openOrCreateDatabase(
            fichero.absolutePath, frase(context), null, null)
        d.execSQL(
            "CREATE TABLE IF NOT EXISTS Eventos(" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "fecha INTEGER NOT NULL, " +
            "modulo TEXT NOT NULL, " +
            "json TEXT NOT NULL)")
        db = d
        return d
    }


    /**
     * Cierra y elimina la base SQLCipher, sus sidecars, la clave envuelta y
     * el alias Android Keystore. No registra contenido clínico en Logcat.
     */
    @Synchronized
    fun borrarTodo(context: Context): Boolean {
        var correcto = true
        try {
            db?.close()
        } catch (_: Exception) {
            correcto = false
        } finally {
            db = null
        }

        val fichero = context.getDatabasePath("eventos.db")
        try {
            if (fichero.exists() && !context.deleteDatabase("eventos.db") && fichero.exists()) {
                correcto = false
            }
        } catch (_: Exception) {
            correcto = false
        }
        listOf("-wal", "-shm", "-journal").forEach { sufijo ->
            val sidecar = File(fichero.absolutePath + sufijo)
            if (sidecar.exists() && !sidecar.delete()) correcto = false
        }

        val ficheroClave = File(context.filesDir, FICHERO_CLAVE)
        if (ficheroClave.exists() && !ficheroClave.delete()) correcto = false

        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        } catch (_: Exception) {
            correcto = false
        }
        return correcto
    }

    /** Frase del volumen: 32 bytes aleatorios envueltos con AES-GCM de Keystore. */
    private fun frase(context: Context): ByteArray {
        val f = File(context.filesDir, FICHERO_CLAVE)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            val gen = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            gen.init(KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            gen.generateKey()
        }
        val clave = (ks.getEntry(ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
        if (!f.exists()) {
            val frase = ByteArray(32)
            SecureRandom().nextBytes(frase)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, clave)
            val iv = c.iv
            val ct = c.doFinal(frase)
            f.writeBytes(iv + ct)
        }
        val blob = f.readBytes()
        val c2 = Cipher.getInstance("AES/GCM/NoPadding")
        c2.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(128, blob, 0, 12))
        return c2.doFinal(blob, 12, blob.size - 12)
    }
}
