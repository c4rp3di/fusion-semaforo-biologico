package com.tuu.semaforo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.os.SystemClock
import android.util.Log
import com.tuu.semaforo.medpsy.MedPsyExplainer
import com.tuu.semaforo.medpsy.TextosFijos
import com.tuu.semaforo.triaje.DatosPaciente
import com.tuu.semaforo.triaje.ResultadoTriaje
import com.tuu.semaforo.triaje.CatalogoMedidas
import com.tuu.semaforo.triaje.EvaluadorTriaje130
import com.tuu.semaforo.triaje.Medida
import com.tuu.semaforo.triaje.Procedencia
import java.time.LocalDate
import com.tuu.semaforo.medpsy.ModelInstaller
import java.io.File

/**
 * Bloque 4.2 B1 (UI): instalacion del modelo de explicacion MedPsy por SAF.
 * Sin permiso INTERNET: el usuario elige el GGUF con ACTION_OPEN_DOCUMENT;
 * la app lo copia en streaming a filesDir, comprueba la cabecera GGUF,
 * calcula SHA-256 durante la copia y borra el parcial si falla o se cancela.
 */
class AjustesActivity : Activity() {

    companion object {
        private const val REQ_GGUF = 41
    }

    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private lateinit var estado: TextView
    private lateinit var progreso: ProgressBar
    private lateinit var boton: Button
    private val diagnostico = StringBuilder() // log acumulado para copiar (solo debug)
    private lateinit var mostrarSalidaCruda: CheckBox
    private var pruebaEnCurso = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cont = LinearLayout(this)
        cont.orientation = LinearLayout.VERTICAL
        cont.setPadding(48, 96, 48, 48)

        val titulo = TextView(this)
        titulo.text = "Ajustes — Modelo de explicación"
        titulo.textSize = 18f
        cont.addView(titulo)

        estado = TextView(this)
        estado.textSize = 13f
        cont.addView(estado)

        progreso = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progreso.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        progreso.max = 100
        cont.addView(progreso)

        boton = Button(this)
        boton.text = "Instalar modelo MedPsy…"
        boton.setOnClickListener { elegirFichero() }
        cont.addView(boton)

        val salida = TextView(this)
        salida.textSize = 13f
        cont.addView(salida)

        val btnProbar = Button(this)
        btnProbar.text = "Probar explicación (caso sepsis de ejemplo)"
        btnProbar.setOnClickListener { probarExplicacion(salida) }
        cont.addView(btnProbar)

        mostrarSalidaCruda = CheckBox(this).apply { text = "Mostrar salida cruda de MedPsy (incluye razonamiento; solo bajo petición)"; isChecked = false }
        cont.addView(mostrarSalidaCruda)
        val btnCpu4 = Button(this).apply { text = "Benchmark CPU · 4 hilos"; setOnClickListener { probarExplicacion(salida, gpuLayers = 0, threads = 4) } }; cont.addView(btnCpu4)
        val btnCpu6 = Button(this).apply { text = "Benchmark CPU · 6 hilos"; setOnClickListener { probarExplicacion(salida, gpuLayers = 0, threads = 6) } }; cont.addView(btnCpu6)
        val btnVk4 = Button(this).apply { text = "Benchmark Vulkan · 4 hilos"; setOnClickListener { probarExplicacion(salida, gpuLayers = 99, threads = 4) } }; cont.addView(btnVk4)
        val btnVk6 = Button(this).apply { text = "Benchmark Vulkan · 6 hilos"; setOnClickListener { probarExplicacion(salida, gpuLayers = 99, threads = 6) } }; cont.addView(btnVk6)
        val btnVkNoF16 = Button(this).apply { text = "Benchmark Vulkan · 4 hilos · F16 desactivado"; setOnClickListener { probarExplicacion(salida, gpuLayers = 99, threads = 4, disableF16 = true) } }; cont.addView(btnVkNoF16)

        val btnProbarVerde = Button(this)
        btnProbarVerde.text = "Probar explicación (caso sano de ejemplo)"
        btnProbarVerde.setOnClickListener { probarExplicacion(salida, sano = true) }
        cont.addView(btnProbarVerde)

        val btnDiag = Button(this)
        btnDiag.text = "Copiar última prueba MedPsy (debug)"
        btnDiag.setOnClickListener {
            if (diagnostico.isEmpty()) {
                Toast.makeText(this, "Sin diagnóstico aún: ejecuta una prueba", Toast.LENGTH_SHORT).show()
            } else {
                val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cb.setPrimaryClip(android.content.ClipData.newPlainText("semaforo-diag", diagnostico.toString()))
                Toast.makeText(this, "Diagnóstico copiado (" + diagnostico.length + " caracteres)", Toast.LENGTH_SHORT).show()
            }
        }
        cont.addView(btnDiag)

        setContentView(android.widget.ScrollView(this).apply { addView(cont) })
        refrescarEstado()
    }

    private fun refrescarEstado(instalando: Boolean = false, pct: Int = 0) {
        val f = File(ModelInstaller.rutaModelo(this))
        if (instalando) {
            progreso.progress = pct
            estado.text = "MedPsy-1.7B Q4_K_M (1,28 GB, verificando…) " + pct + "%"
            boton.isEnabled = false
            return
        }
        boton.isEnabled = true
        progreso.progress = 0
        if (f.exists()) {
            val mb = f.length() / (1024 * 1024)
            estado.text = "Modelo instalado: " + f.name + " (" + mb + " MB)\n" +
                "SHA-256 verificado contra " + MedPsyExplainer.SHA256_ESPERADO
        } else {
            estado.text = "Sin modelo instalado: la app funciona en Modo básico " +
                "(textos fijos, chat deshabilitado).\n" +
                "Descarga " + MedPsyExplainer.MODELO + " (1,28 GB) y selecciónalo aquí."
        }
    }

    private fun elegirFichero() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_GGUF)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_GGUF || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        Thread {
            val r = ModelInstaller.instalar(
                this, uri, MedPsyExplainer.SHA256_ESPERADO
            ) { pct ->
                hiloPrincipal.post { refrescarEstado(instalando = true, pct = pct) }
            }
            hiloPrincipal.post {
                Toast.makeText(this, r.mensaje, Toast.LENGTH_LONG).show()
                refrescarEstado()
            }
        }.start()
    }

    // ---- Bloque 4.2: prueba de MedPsy con un ResultadoTriaje real del motor ----
    // Fase B en dispositivo: textos fijos + salida MedPsy o fallback, con
    // metricas de carga/inferencia en el log (tag Semaforo, solo debug).

    private fun casoEjemplo(sano: Boolean): ResultadoTriaje {
        // Incluso los casos de demostración atraviesan el contrato 1.3.0.
        val now = System.currentTimeMillis()
        val medidas = linkedMapOf<String, Medida>()
        fun add(variable: String, valor: Any) {
            val politica = CatalogoMedidas.todas.getValue(variable)
            medidas[variable] = Medida(
                valor = valor,
                timestampMs = now,
                procedencia = Procedencia.MANUAL,
                ttlMs = politica.ttlMs
            )
        }
        add("fecha_nacimiento", LocalDate.of(if (sano) 1986 else 1956, 1, 1))
        add("frecuencia_respiratoria", if (sano) 14 else 26)
        add("spo2", if (sano) 97 else 91)
        add("temperatura", if (sano) 36.8 else 38.5)
        add("tension_sistolica", if (sano) 120 else 95)
        add("tension_diastolica", if (sano) 80 else 55)
        add("ocr_pulso", if (sano) 70 else 115)
        add("nivel_conciencia_acvpu", "Alert")
        add("oxigeno_suplementario", false)
        return EvaluadorTriaje130().evaluar(medidas, now).triaje
    }

    private fun probarExplicacion(salida: TextView, sano: Boolean = false, gpuLayers: Int = 99, threads: Int = 0, disableF16: Boolean = false) {
        if (pruebaEnCurso) { Toast.makeText(this, "Ya hay una prueba en curso", Toast.LENGTH_SHORT).show(); return }
        if (!ModelInstaller.modeloInstalado(this)) {
            Toast.makeText(this, TextosFijos.BANNER_SIN_MODELO, Toast.LENGTH_LONG).show()
            return
        }
        pruebaEnCurso = true
        salida.text = "Textos fijos:\n" + TextosFijos.DISCLAIMER + "\nEjecutando MedPsy…"
        val debug = (applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val caso = if (sano) "sano" else "sepsis"
        val incluirCruda = mostrarSalidaCruda.isChecked
        Thread {
            NativeIA.configureBenchmark(gpuLayers, threads, 2048, disableF16)
            val r = casoEjemplo(sano)
            val fijos = TextosFijos.texto(r.nivelAlerta)
            val t0 = SystemClock.elapsedRealtime()
            val e = MedPsyExplainer().explicar(
                ModelInstaller.rutaModelo(this), r, emptySet())
            val cargaMs = SystemClock.elapsedRealtime() - t0
            val cruda = e.salidaCruda ?: ""
            val nativeSnapshot = NativeIA.diagnosticoNativo()
            NativeIA.configureBenchmark(99, 0, 2048, false)
            if (debug) {
                val terminaLlave = cruda.trimEnd().endsWith("}")
                val linea = "MEDPSY caso=$caso nivel=" + r.nivelAlerta +
                    " fuente=" + e.fuente +
                    " carga_mas_inferencia_ms=" + cargaMs +
                    " cargaMs=" + e.cargaMs +
                    " inferenciaMs=" + e.inferenciaMs +
                    " inputLen=" + MedPsyExplainer.entradaJson(r).length +
                    " outputLen=" + cruda.length +
                    " fallbackTextLen=" + e.explicacion.length +
                    " rawLen=" + cruda.length +
                    " terminaEnLlave=$terminaLlave" +
                    " fallbackMotivo=" + (e.fallbackMotivo ?: "-") +
                    " contieneThinkTag=" + cruda.contains("<think>") +
                    " benchmarkGpuLayers=$gpuLayers benchmarkThreads=$threads context=2048 disableF16=$disableF16"
                Log.d("Semaforo", linea)
                diagnostico.append(linea).append('\n')
                diagnostico.append("NATIVE_DIAGNOSTICS ").append(nativeSnapshot).append('\n')
                if (incluirCruda && cruda.isNotEmpty()) diagnostico.append("MEDPSY_RAW caso=$caso: ").append(cruda).append('\n')
            }
            if (incluirCruda && cruda.isNotEmpty()) {
                hiloPrincipal.post {
                    val caja = TextView(this@AjustesActivity).apply { textSize = 11f; setTextIsSelectable(true); text = "Salida cruda de MedPsy (puede contener razonamiento interno):\\n\\n" + cruda }
                    val scroll = android.widget.ScrollView(this@AjustesActivity); scroll.addView(caja)
                    android.app.AlertDialog.Builder(this@AjustesActivity).setTitle("Salida cruda — revisión manual").setView(scroll).setPositiveButton("Cerrar", null).show()
                }
            }
            hiloPrincipal.post {
                salida.text =
                    "Nivel (motor, inmutable): " + r.nivelAlerta + "\n" +
                    "Textos fijos:\n" + fijos + "\n\n" +
                    "Fuente: " + e.fuente + "\n" +
                    "Explicación:\n" + e.explicacion +
                    (if (e.recomendaciones.isEmpty()) "" else "\n\nRecomendaciones:\n- " +
                        e.recomendaciones.joinToString("\n- ")) +
                    "\n\nDiagnóstico nativo:\n" + nativeSnapshot + "\n\n" + TextosFijos.DISCLAIMER
                pruebaEnCurso = false
            }
        }.start()
    }
}