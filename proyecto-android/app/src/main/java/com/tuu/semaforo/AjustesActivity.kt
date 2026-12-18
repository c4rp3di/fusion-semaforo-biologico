package com.tuu.semaforo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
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
import org.json.JSONObject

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
    private val diagnostico = StringBuilder()
    private lateinit var btnBateria: Button
    private lateinit var btnCopiar: Button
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
        salida.setTextIsSelectable(true)
        cont.addView(salida)

        val nota = TextView(this).apply {
            textSize = 12f
            text = "Batería automática MedPsy: 6 inferencias Vulkan (3 con 6 hilos y 3 con 8), mismo caso y mismo prompt. Compara velocidad total y coste de cómputo por token. Puede tardar varios minutos; mantén el teléfono despierto y evita usarlo durante la prueba."
        }
        cont.addView(nota)

        btnBateria = Button(this).apply {
            text = "Ejecutar batería completa de rendimiento"
            setOnClickListener { ejecutarBateria(salida) }
        }
        cont.addView(btnBateria)

        btnCopiar = Button(this).apply {
            text = "Copiar informe completo"
            isEnabled = false
            setOnClickListener {
                if (diagnostico.isEmpty()) {
                    Toast.makeText(this@AjustesActivity, "Todavía no hay resultados", Toast.LENGTH_SHORT).show()
                } else {
                    val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cb.setPrimaryClip(android.content.ClipData.newPlainText("semaforo-benchmark", diagnostico.toString()))
                    Toast.makeText(this@AjustesActivity, "Informe copiado (" + diagnostico.length + " caracteres)", Toast.LENGTH_LONG).show()
                }
            }
        }
        cont.addView(btnCopiar)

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

    private data class PerfilBenchmark(
        val nombre: String,
        val gpuLayers: Int,
        val threads: Int,
        val repeticion: Int
    )

    private data class MedicionCompute(
        val perfil: String,
        val repeticion: Int,
        val tokens: Int,
        val computeMs: Double
    )

    /**
     * Repite Vulkan 6/8 hilos tres veces, alternando el orden por parejas.
     * Cada inferencia crea y libera el motor; la configuración se aplica antes
     * de cada carga. El mismo caso ResultadoTriaje se reutiliza en las seis.
     */
    private fun ejecutarBateria(salida: TextView) {
        if (pruebaEnCurso) return
        if (!ModelInstaller.modeloInstalado(this)) {
            Toast.makeText(this, TextosFijos.BANNER_SIN_MODELO, Toast.LENGTH_LONG).show()
            return
        }

        // Tres repeticiones por configuración. El orden de cada pareja se
        // alterna para compensar calentamiento/deriva temporal: (6,8),(8,6),(6,8).
        val perfiles = listOf(
            PerfilBenchmark("VULKAN_6_HILOS", 99, 6, 1),
            PerfilBenchmark("VULKAN_8_HILOS", 99, 8, 1),
            PerfilBenchmark("VULKAN_8_HILOS", 99, 8, 2),
            PerfilBenchmark("VULKAN_6_HILOS", 99, 6, 2),
            PerfilBenchmark("VULKAN_6_HILOS", 99, 6, 3),
            PerfilBenchmark("VULKAN_8_HILOS", 99, 8, 3)
        )
        pruebaEnCurso = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        progreso.max = perfiles.size
        progreso.progress = 0
        btnBateria.isEnabled = false
        btnCopiar.isEnabled = false
        diagnostico.setLength(0)
        salida.text = "Preparando batería Vulkan 6 vs 8 hilos (6 inferencias)…\nNo cierres la aplicación ni cambies de pantalla."

        Thread {
            val inicioTotal = SystemClock.elapsedRealtime()
            val informe = StringBuilder()
            val resultadosVelocidad = mutableListOf<Triple<String, Int, Double>>()
            val resultadosCompute = mutableListOf<MedicionCompute>()
            val power = getSystemService(POWER_SERVICE) as PowerManager
            val caso = casoEjemplo(false) // mismo ResultadoTriaje para las seis inferencias
            informe.append("SEMAFORO_BIOLOGICO_MEDPSY_BENCHMARK_V3_6_VS_8_HILOS\n")
            informe.append("fecha_epoch_ms=").append(System.currentTimeMillis()).append('\n')
            informe.append("modelo=").append(MedPsyExplainer.MODELO).append('\n')
            informe.append("modelo_sha256_esperado=").append(MedPsyExplainer.SHA256_ESPERADO).append('\n')
            informe.append("dispositivo=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            informe.append("android_api=").append(Build.VERSION.SDK_INT).append('\n')
            informe.append("caso_prueba=sepsis_ejemplo_sintetico; mismo ResultadoTriaje y prompt en las seis ejecuciones\n")
            informe.append("diseno=3 repeticiones por perfil; orden alternado (6,8),(8,6),(6,8); pausa 5s entre inferencias\n")
            informe.append("contexto=2048; max_tokens=").append(MedPsyExplainer.N_PREDICT_EXPLICADOR).append("; muestreo=greedy\n")
            informe.append("nota=No se incluyen medidas, prompt, respuesta cruda ni historial clinico.\n\n")

            try {
                perfiles.forEachIndexed { index, perfil ->
                    val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else -1
                    if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
                        informe.append("PERFIL ").append(perfil.nombre)
                            .append("\nESTADO=OMITIDO_THERMAL_SEVERE; thermal_status=").append(thermal).append("\n\n")
                        return@forEachIndexed
                    }
                    if (index > 0) {
                        // Pausa breve para reducir contaminación térmica entre perfiles.
                        SystemClock.sleep(5000)
                    }
                    hiloPrincipal.post {
                        progreso.progress = index + 1
                        salida.text = "Prueba " + (index + 1) + "/" + perfiles.size +
                            ": " + perfil.nombre + "\nTemperatura Android (estado térmico): " + thermal +
                            "\nNo cierres la aplicación."
                    }

                    val inicioPerfil = SystemClock.elapsedRealtime()
                    informe.append("PERFIL ").append(perfil.nombre).append('\n')
                    informe.append("repeticion=").append(perfil.repeticion).append('\n')
                    informe.append("backend_solicitado=Vulkan")
                        .append("; gpu_layers_solicitadas=").append(perfil.gpuLayers)
                        .append("; hilos_solicitados=").append(perfil.threads).append('\n')
                    informe.append("thermal_status_inicio=").append(thermal).append('\n')

                    try {
                        val sesion = synchronized(NativeIA.engineSessionLock) {
                            NativeIA.configureBenchmark(perfil.gpuLayers, perfil.threads, 2048, false)
                            val explicacion = MedPsyExplainer().explicar(ModelInstaller.rutaModelo(this), caso, emptySet())
                            val snapshot = explicacion.diagnosticoNativo ?: NativeIA.diagnosticoNativo()
                            Pair(explicacion, snapshot)
                        }
                        val e = sesion.first
                        val snapshot = sesion.second
                        val wallMs = SystemClock.elapsedRealtime() - inicioPerfil
                        val native = try { JSONObject(snapshot) } catch (_: Exception) { JSONObject() }
                        val gen = native.optJSONObject("last_generation") ?: JSONObject()
                        val integridadNativa = BenchmarkIntegrity.validar(snapshot, perfil.threads, perfil.gpuLayers)
                        val integridad = if (e.fuente == "MEDPSY") integridadNativa
                            else BenchmarkIntegrity.Resultado(false, "FUENTE_NO_MEDPSY_" + (e.fallbackMotivo ?: "FALLBACK"))
                        informe.append("estado=").append(if (integridad.valido) "COMPLETADO" else "INVALIDO_INTEGRIDAD").append('\n')
                        informe.append("integridad=").append(if (integridad.valido) "VALIDA" else "INVALIDA").append("; motivo=").append(integridad.motivo).append('\n')
                        informe.append("fuente=").append(e.fuente).append("; fallback_motivo=").append(e.fallbackMotivo ?: "NINGUNO").append('\n')
                        informe.append("wall_ms=").append(wallMs).append("; carga_ms=").append(e.cargaMs).append("; inferencia_ms=").append(e.inferenciaMs).append('\n')
                        informe.append("hilos_solicitados=").append(perfil.threads).append("; effective_threads=").append(gen.optInt("effective_threads", -1)).append('\n')
                        informe.append("finish_reason=").append(gen.optString("finish_reason", "NO_DISPONIBLE")).append("; last_error=").append(gen.optString("last_error", "NO_DISPONIBLE")).append('\n')
                        informe.append("prompt_tokens=").append(gen.optInt("prompt_tokens", -1)).append("; generated_tokens=").append(gen.optInt("generated_tokens", -1)).append('\n')
                        val tps = gen.optDouble("tokens_per_second", -1.0)
                        val generatedTokens = gen.optInt("generated_tokens", -1)
                        val computeMs = gen.optDouble("generation_compute_ms", -1.0)
                        val computeTps = if (generatedTokens > 0 && computeMs > 0.0) generatedTokens * 1000.0 / computeMs else -1.0
                        val computeMsPerToken = if (generatedTokens > 0 && computeMs > 0.0) computeMs / generatedTokens else -1.0
                        if (integridad.valido && tps > 0.0) resultadosVelocidad.add(Triple(perfil.nombre, perfil.repeticion, tps))
                        if (integridad.valido && generatedTokens > 0 && computeMs > 0.0) {
                            resultadosCompute.add(MedicionCompute(perfil.nombre, perfil.repeticion, generatedTokens, computeMs))
                        }
                        informe.append("prompt_eval_ms=").append(gen.optDouble("prompt_eval_ms", -1.0))
                            .append("; generation_compute_ms=").append(computeMs)
                            .append("; generation_compute_ms_per_token=").append(computeMsPerToken)
                            .append("; generation_compute_tokens_per_second=").append(computeTps)
                            .append("; sampling_ms=").append(gen.optDouble("sampling_ms", -1.0))
                            .append("; tokens_per_second=").append(tps).append('\n')
                        val thermalFin = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else -1
                        informe.append("thermal_status_fin=").append(thermalFin).append('\n')
                        informe.append("gpu_layers_confirmed=").append(native.optString("gpu_layers_confirmed", "NO_DISPONIBLE")).append("; gpu_layers_offloaded=").append(native.optInt("gpu_layers_offloaded", -1)).append("; gpu_layers_total_reported=").append(native.optInt("gpu_layers_total_reported", -1)).append('\n')
                        informe.append("vulkan_compiled=").append(native.optBoolean("vulkan_compiled", false)).append("; vulkan_available=").append(native.optBoolean("vulkan_available", false)).append("; vulkan_model_buffer_seen=").append(native.optBoolean("vulkan_model_buffer_seen", false)).append('\n')
                        informe.append("engine_initialized_en_snapshot=").append(native.optBoolean("engine_initialized", false)).append("; backend_initialized_en_snapshot=").append(native.optBoolean("backend_initialized", false)).append('\n')
                        informe.append("native_snapshot=").append(snapshot).append('\n')
                    } catch (t: Throwable) {
                        informe.append("estado=ERROR; tipo=").append(t.javaClass.simpleName)
                            .append("; mensaje=").append(t.message ?: "sin detalle").append('\n')
                        // MedPsyExplainer owns the native session and always releases
                        // the engine in its finally block after a successful init.
                        // Do not call freeEngine() again from the benchmark catch.
                    }
                    informe.append('\n')
                }
            } catch (t: Throwable) {
                informe.append("\nERROR_GENERAL=").append(t.javaClass.simpleName)
                    .append("; mensaje=").append(t.message ?: "sin detalle").append('\n')
            } finally {
                // MedPsyExplainer owns engine teardown. Restore only the normal
                // profile here; a second freeEngine() would double-release the backend.
                synchronized(NativeIA.engineSessionLock) {
                    try { NativeIA.configureBenchmark(99, 0, 2048, false) } catch (_: Throwable) { }
                }
            }

            informe.append("RESUMEN_ESTADISTICO_POR_PERFIL\n")
            if (resultadosVelocidad.isEmpty()) {
                informe.append("Sin velocidades válidas para comparar.\n")
            } else {
                resultadosVelocidad.groupBy { it.first }.forEach { (nombre, filas) ->
                    val valores = filas.map { it.third }.sorted()
                    val media = valores.average()
                    val mediana = if (valores.size % 2 == 1) valores[valores.size / 2]
                        else (valores[valores.size / 2 - 1] + valores[valores.size / 2]) / 2.0
                    val varianza = valores.map { (it - media) * (it - media) }.average()
                    val desviacion = kotlin.math.sqrt(varianza)
                    informe.append(nombre).append(": n=").append(valores.size)
                        .append("; media_tok_s=").append(String.format(java.util.Locale.US, "%.4f", media))
                        .append("; mediana_tok_s=").append(String.format(java.util.Locale.US, "%.4f", mediana))
                        .append("; desviacion_std_tok_s=").append(String.format(java.util.Locale.US, "%.4f", desviacion))
                        .append("; min_tok_s=").append(String.format(java.util.Locale.US, "%.4f", valores.first()))
                        .append("; max_tok_s=").append(String.format(java.util.Locale.US, "%.4f", valores.last()))
                        .append("; rango_pct_media=").append(String.format(java.util.Locale.US, "%.2f", (valores.last() - valores.first()) / media * 100.0))
                        .append('\n')
                    filas.sortedBy { it.second }.forEach { fila ->
                        informe.append("  repeticion_").append(fila.second).append('=')
                            .append(String.format(java.util.Locale.US, "%.4f", fila.third)).append(" tok/s\n")
                    }
                }
                val filasVelocidad = resultadosVelocidad.groupBy { it.first }
                val medias = filasVelocidad.mapValues { it.value.map { v -> v.third }.average() }
                if (filasVelocidad["VULKAN_6_HILOS"]?.size == 3 && filasVelocidad["VULKAN_8_HILOS"]?.size == 3) {
                    val m6 = medias.getValue("VULKAN_6_HILOS")
                    val m8 = medias.getValue("VULKAN_8_HILOS")
                    informe.append("diferencia_media_8_vs_6_pct=")
                        .append(String.format(java.util.Locale.US, "%.2f", (m8 - m6) / m6 * 100.0)).append('\n')
                    informe.append("mejor_media=").append(if (m8 > m6) "VULKAN_8_HILOS" else "VULKAN_6_HILOS").append('\n')
                } else {
                    informe.append("comparacion_media=INCOMPLETA; revisar perfiles omitidos o fallidos\n")
                }
                resultadosCompute.groupBy { it.perfil }.forEach { (nombre, filas) ->
                    val totalTokens = filas.sumOf { it.tokens }
                    val totalComputeMs = filas.sumOf { it.computeMs }
                    val pooledTps = if (totalComputeMs > 0.0) totalTokens * 1000.0 / totalComputeMs else 0.0
                    val mediaMsToken = if (totalTokens > 0) totalComputeMs / totalTokens else 0.0
                    informe.append("GENERATION_COMPUTE_").append(nombre)
                        .append(": n=").append(filas.size)
                        .append("; tokens_totales=").append(totalTokens)
                        .append("; compute_ms_total=").append(String.format(java.util.Locale.US, "%.1f", totalComputeMs))
                        .append("; compute_ms_por_token=").append(String.format(java.util.Locale.US, "%.2f", mediaMsToken))
                        .append("; compute_tok_s_agrupado=").append(String.format(java.util.Locale.US, "%.4f", pooledTps))
                        .append('\n')
                }
                val compute6 = resultadosCompute.filter { it.perfil == "VULKAN_6_HILOS" }
                val compute8 = resultadosCompute.filter { it.perfil == "VULKAN_8_HILOS" }
                if (compute6.size == 3 && compute8.size == 3) {
                    val map6 = compute6.associateBy { it.repeticion }
                    val map8 = compute8.associateBy { it.repeticion }
                    (1..3).forEach { rep ->
                        val a = map6[rep]
                        val b = map8[rep]
                        if (a != null && b != null && a.computeMs > 0.0 && b.computeMs > 0.0 && a.tokens > 0 && b.tokens > 0) {
                            val ms6 = a.computeMs / a.tokens
                            val ms8 = b.computeMs / b.tokens
                            informe.append("pareja_").append(rep).append("_mejora_compute_8_vs_6_pct=")
                                .append(String.format(java.util.Locale.US, "%.2f", (ms6 - ms8) / ms6 * 100.0)).append('\n')
                        }
                    }
                }
            }
            informe.append("duracion_total_ms=").append(SystemClock.elapsedRealtime() - inicioTotal).append('\n')
            informe.append("FIN_INFORME\n")
            val textoFinal = informe.toString()
            hiloPrincipal.post {
                diagnostico.append(textoFinal)
                salida.text = textoFinal
                btnCopiar.isEnabled = diagnostico.isNotEmpty()
                btnBateria.isEnabled = true
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                pruebaEnCurso = false
                Toast.makeText(this, "Batería terminada. Ya puedes copiar el informe.", Toast.LENGTH_LONG).show()
            }
        }.start()
    }
}