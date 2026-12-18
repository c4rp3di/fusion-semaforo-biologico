package com.tuu.semaforo
import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
/** Registro técnico limitado: no admite prompts, respuestas ni datos clínicos. */
object DiagnosticEventLog {
    data class Entry(val timestampMs: Long, val severity: String, val component: String,
        val event: String, val code: String, val durationMs: Long) {
        fun asText(): String {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date(timestampMs))
            return "$stamp [$severity] $component/$event code=$code durationMs=$durationMs"
        }
    }
    private const val PREFS = "semaforo_diagnostic_events"
    private const val KEY = "ring"
    private const val MAX_EVENTS = 200
    private const val MAX_CHARS = 24000
    private val entries = ArrayDeque<Entry>()
    @Volatile private var enabled = true
    @Volatile private var appContext: Context? = null
    @Synchronized fun initialize(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val stored = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (!stored.isNullOrBlank()) stored.lineSequence().toList().takeLast(MAX_EVENTS).forEach { line ->
            val p = line.split('|')
            if (p.size == 6) entries.addLast(Entry(
                p[0].toLongOrNull() ?: return@forEach, p[1], p[2], p[3], p[4], p[5].toLongOrNull() ?: 0L))
        }
        while (entries.size > MAX_EVENTS) entries.removeFirst()
    }
    @Synchronized fun record(severity: String, component: String, event: String,
        code: String = "-", durationMs: Long = 0L) {
        if (!enabled) return
        fun clean(value: String) = value.replace('|', '_').replace('\n', '_').replace('\r', '_').take(80)
        entries.addLast(Entry(System.currentTimeMillis(), clean(severity.uppercase(Locale.ROOT)),
            clean(component), clean(event), clean(code), durationMs.coerceAtLeast(0L)))
        while (entries.size > MAX_EVENTS) entries.removeFirst()
        persistLocked()
    }
    @Synchronized fun snapshot(): List<Entry> = entries.toList()
    @Synchronized fun errores(): List<Entry> = entries.filter { it.severity == "ERROR" || it.severity == "WARN" }
    @Synchronized private fun persistLocked() {
        if (!enabled) return
        val ctx = appContext ?: return
        var serialized = entries.joinToString("\n") {
            listOf(it.timestampMs, it.severity, it.component, it.event, it.code, it.durationMs).joinToString("|")
        }
        if (serialized.length > MAX_CHARS) {
            serialized = serialized.takeLast(MAX_CHARS)
            serialized = serialized.substringAfter('\n', serialized)
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, serialized).apply()
    }
    @Synchronized fun suspender() {
        enabled = false
        entries.clear()
    }

    /** Borra también el fichero persistido; el ring permanece vacío en memoria. */
    @Synchronized fun borrar(context: Context): Boolean {
        entries.clear()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cleared = runCatching { prefs.edit().clear().commit() }.getOrDefault(false)
        val fichero = File(context.applicationInfo.dataDir, "shared_prefs/$PREFS.xml")
        val deleted = !fichero.exists() || fichero.delete()
        return cleared && deleted
    }

    @Synchronized fun reanudar(context: Context) {
        appContext = context.applicationContext
        enabled = true
    }

    @Synchronized internal fun resetForTests() {
        entries.clear()
        appContext = null
        enabled = true
    }
}
