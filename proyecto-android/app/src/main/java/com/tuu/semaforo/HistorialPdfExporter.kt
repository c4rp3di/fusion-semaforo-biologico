package com.tuu.semaforo

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Exportación PDF bajo petición del usuario; nunca comparte ni transmite automáticamente. */
object HistorialPdfExporter {
    fun exportar(context: Context, destino: Uri): Boolean {
        val eventos = BuzonCentral.listarEventos(context.applicationContext, limite = 5000).asReversed()
        val documento = PdfDocument()
        val ancho = 595
        val alto = 842
        val margen = 40f
        val anchoTexto = ancho - margen * 2
        var numeroPagina = 1
        var pagina = documento.startPage(PdfDocument.PageInfo.Builder(ancho, alto, numeroPagina).create())
        var y = 52f

        fun nuevaPagina() {
            documento.finishPage(pagina)
            numeroPagina++
            pagina = documento.startPage(PdfDocument.PageInfo.Builder(ancho, alto, numeroPagina).create())
            y = 52f
        }

        fun linea(texto: String, tamano: Float = 11f, negrita: Boolean = false, espacio: Float = 18f) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                textSize = tamano
                typeface = if (negrita) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    else Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val palabras = texto.split(Regex("\\s+"))
            var actual = ""
            palabras.forEach { palabra ->
                val candidata = if (actual.isEmpty()) palabra else "$actual $palabra"
                if (paint.measureText(candidata) > anchoTexto && actual.isNotEmpty()) {
                    if (y > alto - 55f) nuevaPagina()
                    pagina.canvas.drawText(actual, margen, y, paint)
                    y += espacio
                    actual = palabra
                } else actual = candidata
            }
            if (actual.isNotEmpty()) {
                if (y > alto - 55f) nuevaPagina()
                pagina.canvas.drawText(actual, margen, y, paint)
                y += espacio
            }
        }

        fun valorLegible(valor: Any?): String = when (valor) {
            null, JSONObject.NULL -> "No disponible"
            is Boolean -> if (valor) "Sí" else "No"
            is JSONObject -> {
                val v = valor.opt("valor")
                if (v == null || v == JSONObject.NULL) "No disponible" else valorLegible(v)
            }
            else -> valor.toString()
        }

        try {
            linea("SEMÁFORO BIOLÓGICO — HISTORIAL", 18f, true, 26f)
            linea("Exportado: ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())}", 10f)
            linea("Registros: ${eventos.size}", 10f)
            linea("", 6f, false, 10f)
            if (eventos.isEmpty()) linea("No hay eventos guardados.")

            eventos.forEach { evento ->
                val root = runCatching { JSONObject(evento.json) }.getOrNull()
                val timestamp = root?.optLong("timestampMs", evento.fechaMs) ?: evento.fechaMs
                val fecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
                linea("$fecha · ${titulo(evento.modulo)}", 12f, true, 20f)

                if (evento.modulo == "vision_observacional") {
                    val zona = root?.optString("zona")
                    val estado = root?.optJSONObject("evaluacion")?.optString("estado")
                    linea("  " + DetalleVisualHistorial.formatear(zona, estado), 10f, false, 15f)
                }

                val medidas = root?.optJSONObject("medidas") ?: root?.optJSONObject("datos")
                if (medidas != null) {
                    val keys = medidas.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        linea("  $key: ${valorLegible(medidas.opt(key))}", 10f, false, 15f)
                    }
                }
                root?.optString("estado")?.takeIf { it.isNotBlank() }?.let { linea("  Estado del episodio: $it", 10f) }
                root?.optString("tipo")?.takeIf { it.isNotBlank() }?.let { linea("  Acción: $it", 10f) }
                root?.optString("motivo")?.takeIf { it.isNotBlank() && it != "null" }?.let { linea("  Motivo: $it", 10f) }
                root?.optString("motivoCierre")?.takeIf { it.isNotBlank() }?.let { linea("  Cierre: $it", 10f) }
                linea("", 5f, false, 9f)
            }
            linea("Documento generado localmente a petición del usuario. No es un diagnóstico ni sustituye la valoración sanitaria.", 9f, false, 14f)
            documento.finishPage(pagina)
            val salida = context.contentResolver.openOutputStream(destino) ?: return false
            salida.use { documento.writeTo(it) }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            documento.close()
        }
    }

    private fun titulo(modulo: String): String = when (modulo) {
        "onboarding" -> "Perfil inicial"
        "medidas_lote" -> "Medición manual"
        "ocr" -> "Lectura OCR"
        "voz" -> "Análisis de voz"
        "voz_nocturna" -> "Análisis acústico"
        "vision" -> "Análisis visual"
        "vision_observacional" -> "Observación visual (no diagnóstica)"
        "episodio_rojo" -> "Episodio ROJO"
        else -> "Evento local"
    }
}
