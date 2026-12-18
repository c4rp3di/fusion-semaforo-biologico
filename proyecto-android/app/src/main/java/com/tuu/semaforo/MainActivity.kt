package com.tuu.semaforo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.tuu.semaforo.ui.SemaforoApp
import com.tuu.semaforo.ui.SemaforoTheme
import com.tuu.semaforo.ui.SemaforoUiState
import com.tuu.semaforo.ui.MedPsyUiState
import com.tuu.semaforo.ui.MedPsyEstadoUi
import com.tuu.semaforo.medpsy.MedPsyExplainer
import com.tuu.semaforo.medpsy.ModelInstaller
import com.tuu.semaforo.medpsy.TextosFijos
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Entrada Compose. Los permisos se solicitan solo al activar la función que los necesita. */
class MainActivity : ComponentActivity() {
    private lateinit var controller: SemaforoController
    private var uiState by mutableStateOf(SemaforoUiState())
    private var accionPendiente: String? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val borradoTotalEnCurso = AtomicBoolean(false)
    private val medPsyExecutor = Executors.newSingleThreadExecutor()
    private val cancelarMedPsy = AtomicBoolean(false)
    private val medPsyStopReason = AtomicInteger(0) // 0=ninguna, 1=usuario, 2=timeout, 3=finalizada
    private val medPsyTimeoutExecutor = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var medPsyTimeoutTask: ScheduledFuture<*>? = null
    @Volatile private var medPsyRunning = false
    private val anticoagulantesRespuestaEnCurso = AtomicBoolean(false)

    private val diagnosticoLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) exportarDiagnosticoTxt(uri) }

    private val pdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) exportarHistorialPdf(uri)
    }

    private val permisosLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { resultado ->
        val accion = accionPendiente
        accionPendiente = null
        val concedidos = resultado.values.all { it }
        if (!concedidos) {
            Toast.makeText(this, "Permiso no concedido; no se ha iniciado ninguna captura.", Toast.LENGTH_LONG).show()
            actualizarEstado()
            return@registerForActivityResult
        }
        when (accion) {
            "voz" -> startActivity(Intent(this, VoiceAnalysisActivity::class.java))
            "escanear" -> startActivity(Intent(this, ImportadorOCRActivity::class.java))

            "vision" -> startActivity(Intent(this, VisionScannerActivity::class.java))
            "monitor" -> activarMonitorizacion()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticEventLog.initialize(applicationContext)
        controller = SemaforoController(this)
        setContent {
            SemaforoTheme {
                SemaforoApp(
                    state = uiState,
                    onEscanear = { ejecutarConPermiso("escanear", arrayOf(Manifest.permission.CAMERA)) },
                    onAnalizarImagen = { ejecutarConPermiso("vision", arrayOf(Manifest.permission.CAMERA)) },
                    onAnalizarVoz = { ejecutarConPermiso("voz", arrayOf(Manifest.permission.RECORD_AUDIO)) },
                    onIntroducirMedidas = { startActivity(Intent(this, ManualMedidasActivity::class.java)) },
                    onMonitorizacionChange = { activar ->
                        if (activar) {
                            val permisos = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= 33) permisos.add(Manifest.permission.POST_NOTIFICATIONS)
                            ejecutarConPermiso("monitor", permisos.toTypedArray())
                        } else desactivarMonitorizacion()
                    },
                    onInstalarModelo = { startActivity(Intent(this, AjustesActivity::class.java)) },
                    onAbrirEmergencias = ::abrirEmergencias,
                    onAcusarRojo = {
                        executor.execute {
                            controller.acusarRojo()
                            val nuevo = controller.estadoActual()
                            runOnUiThread { aplicarEstado(nuevo) }
                        }
                    },
                    onReevaluarRojo = {
                        executor.execute {
                            val resultado = controller.reevaluarRojo()
                            val nuevo = controller.estadoActual()
                            runOnUiThread {
                                aplicarEstado(nuevo)
                                val mensaje = when (resultado) {
                                    SemaforoController.ResultadoReevaluacionRojo.CERRADO_POR_REEVALUACION ->
                                        "Episodio cerrado tras comprobar los disparadores originales."
                                    SemaforoController.ResultadoReevaluacionRojo.CERRADO_POR_FALLBACK ->
                                        "Episodio cerrado por el plazo de 24 horas tras el acuse."
                                    SemaforoController.ResultadoReevaluacionRojo.SIGUE_ROJO ->
                                        "El resultado sigue ROJO. El 112 permanece disponible."
                                    SemaforoController.ResultadoReevaluacionRojo.NO_EVALUABLE ->
                                        "No se puede cerrar: faltan datos vigentes para comprobar todos los disparadores originales."
                                    SemaforoController.ResultadoReevaluacionRojo.SIN_ACUSE ->
                                        "Primero confirma que has leído el aviso."
                                    SemaforoController.ResultadoReevaluacionRojo.SIN_EPISODIO ->
                                        "No hay un episodio ROJO abierto."
                                }
                                Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onResponderAnticoagulantes = { respuesta ->
                        if (anticoagulantesRespuestaEnCurso.compareAndSet(false, true)) {
                            executor.execute {
                                val resultado = controller.responderAnticoagulantes(respuesta)
                                val nuevo = controller.estadoActual()
                                runOnUiThread {
                                    anticoagulantesRespuestaEnCurso.set(false)
                                    aplicarEstado(nuevo)
                                    when (resultado) {
                                        SemaforoController.ResultadoRespuestaAnticoagulantes.ERROR_GUARDADO ->
                                            Toast.makeText(this, "No se pudo guardar la confirmación. El aviso ROJO continúa.", Toast.LENGTH_LONG).show()
                                        SemaforoController.ResultadoRespuestaAnticoagulantes.ACUSE_NO_REGISTRADO ->
                                            Toast.makeText(this, "Confirmación guardada, pero no se pudo registrar el acuse. Usa «He leído el aviso» cuando corresponda.", Toast.LENGTH_LONG).show()
                                        else -> Unit
                                    }
                                }
                            }
                        }
                    },
                    onGuardarOnboarding = { fecha, anio, pais, respuestas ->
                        executor.execute {
                            val guardado = controller.guardarOnboarding(fecha, anio, pais, respuestas)
                            val nuevo = if (guardado) controller.estadoActual() else null
                            runOnUiThread {
                                if (nuevo != null) aplicarEstado(nuevo)
                                else Toast.makeText(this, "No se pudo guardar el perfil. Revisa los datos.", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onExportarPdf = {
                        pdfLauncher.launch("Semaforo-Biologico-Historial.pdf")
                    },
                    onNumeroEmergenciasChange = { numero ->
                        controller.guardarNumeroEmergencias(numero)
                        uiState = uiState.copy(numeroEmergencias = numero)
                    },
                    onGenerarDiagnostico = ::generarVolcadoDiagnostico,
                    onCopiarDiagnostico = ::copiarVolcadoDiagnostico,
                    onExportarDiagnostico = {
                        if (!uiState.diagnosticoTexto.isNullOrBlank()) diagnosticoLauncher.launch("Semaforo-Biologico-Diagnostico.txt")
                    },
                    onBorrarDatos = {
                        if (borradoTotalEnCurso.compareAndSet(false, true)) {
                            executor.execute {
                                val resultado = runCatching {
                                    BorradoTotalLocal.ejecutar(applicationContext)
                                }.getOrElse {
                                    BorradoTotalCoordinator.Resultado(false, listOf("error_general"))
                                }
                                runOnUiThread {
                                    if (resultado.completado) {
                                        Toast.makeText(this, "Datos locales borrados. Reiniciando…", Toast.LENGTH_LONG).show()
                                        val reinicio = Intent(this, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                        }
                                        startActivity(reinicio)
                                        finish()
                                    } else {
                                        borradoTotalEnCurso.set(false)
                                        Toast.makeText(
                                            this,
                                            "Borrado parcial. Pasos pendientes: ${resultado.fallos.joinToString()}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        }
                    },
                    onExplicacionBasica = ::mostrarExplicacionBasica,
                    onGenerarExplicacionCompleta = ::generarExplicacionCompleta,
                    onCancelarExplicacion = ::cancelarExplicacionCompleta,
                    onToggleSalidaCruda = { mostrar -> uiState = uiState.copy(medPsy = uiState.medPsy.alternarSalidaCruda(mostrar)) }
                )
            }
        }
        reanudarMonitorizacionSiOptada()
    }

    override fun onResume() {
        super.onResume()
        if (::controller.isInitialized) {
            comprobarPermisosMonitorizacion()
            actualizarEstado()
        }
    }

    private fun ejecutarConPermiso(accion: String, permisos: Array<String>) {
        val faltantes = permisos.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (faltantes.isEmpty()) {
            when (accion) {
                "voz" -> startActivity(Intent(this, VoiceAnalysisActivity::class.java))
                "escanear" -> startActivity(Intent(this, ImportadorOCRActivity::class.java))

                "vision" -> startActivity(Intent(this, VisionScannerActivity::class.java))
                "monitor" -> activarMonitorizacion()
            }
        } else {
            accionPendiente = accion
            permisosLauncher.launch(faltantes.toTypedArray())
        }
    }

    private fun activarMonitorizacion() {
        controller.guardarMonitorizacionActiva(true)
        ContextCompat.startForegroundService(this, Intent(this, PercepcionService::class.java))
        actualizarEstado()
    }

    private fun desactivarMonitorizacion() {
        controller.guardarMonitorizacionActiva(false)
        stopService(Intent(this, PercepcionService::class.java))
        actualizarEstado()
    }

    private fun reanudarMonitorizacionSiOptada() {
        val prefs = getSharedPreferences("semaforo_local_settings", MODE_PRIVATE)
        if (!prefs.getBoolean("monitorizacion_activa", false)) return
        val permisos = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) permisos.add(Manifest.permission.POST_NOTIFICATIONS)
        if (permisos.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            ContextCompat.startForegroundService(this, Intent(this, PercepcionService::class.java))
        } else {
            controller.guardarMonitorizacionActiva(false)
            stopService(Intent(this, PercepcionService::class.java))
        }
    }

    private fun comprobarPermisosMonitorizacion() {
        val prefs = getSharedPreferences("semaforo_local_settings", MODE_PRIVATE)
        if (!prefs.getBoolean("monitorizacion_activa", false)) return
        val permisos = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) permisos.add(Manifest.permission.POST_NOTIFICATIONS)
        if (permisos.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            controller.guardarMonitorizacionActiva(false)
            stopService(Intent(this, PercepcionService::class.java))
        }
    }

    private fun abrirEmergencias() {
        val numero = uiState.numeroEmergencias.filter { it.isDigit() || it == '+' }
        if (numero.isNotBlank()) {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", numero, null)))
        }
    }

    private fun mostrarExplicacionBasica() {
        val nivel = when (uiState.nivel) {
            com.tuu.semaforo.ui.NivelUi.VERDE -> "VERDE"
            com.tuu.semaforo.ui.NivelUi.AMARILLO -> "AMARILLO"
            com.tuu.semaforo.ui.NivelUi.ROJO -> "ROJO"
            com.tuu.semaforo.ui.NivelUi.ABSTENCION_MENOR -> "ABSTENCION_MENOR"
            else -> "INDETERMINADO"
        }
        uiState = uiState.copy(medPsy = MedPsyUiState(estado = MedPsyEstadoUi.BASICA, texto = TextosFijos.texto(nivel), fuente = "TEXTO_FIJO"))
    }

    private fun generarExplicacionCompleta() {
        if (medPsyRunning) return

        medPsyRunning = true
        cancelarMedPsy.set(false)
        medPsyStopReason.set(0)
        medPsyTimeoutTask?.cancel(false)
        uiState = uiState.copy(medPsy = uiState.medPsy.iniciar())

        medPsyTimeoutTask = medPsyTimeoutExecutor.schedule({
            if (medPsyStopReason.compareAndSet(0, 2)) {
                cancelarMedPsy.set(true)
                runCatching { NativeIA.cancelGeneration() }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && medPsyRunning) {
                        uiState = uiState.copy(medPsy = uiState.medPsy.timeoutPendiente())
                    }
                }
            }
        }, MedPsyExplainer.TIMEOUT_EXPLICADOR_MS, TimeUnit.MILLISECONDS)

        medPsyExecutor.execute {
            try {
                val explicacion = runCatching {
                    val datos = controller.datosParaExplicacion()
                    MedPsyExplainer().explicar(
                        ModelInstaller.rutaModelo(applicationContext),
                        datos.triaje,
                        datos.datosClave
                    ) {
                        cancelarMedPsy.get()
                    }
                }.getOrElse { error ->
                    val datos = runCatching { controller.datosParaExplicacion() }.getOrNull()
                    if (datos != null) {
                        MedPsyExplainer.fallback(
                            datos.triaje,
                            "excepcion:${error.javaClass.simpleName}"
                        )
                    } else {
                        null
                    }
                }

                medPsyStopReason.compareAndSet(0, 3)
                medPsyTimeoutTask?.cancel(false)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val nuevoEstado = when (medPsyStopReason.get()) {
                            2 -> uiState.medPsy.finalizarTimeout()
                            1 -> uiState.medPsy.finalizarCancelacion()
                            else -> {
                                when {
                                    cancelarMedPsy.get() || explicacion?.cancelada == true ->
                                        uiState.medPsy.finalizarCancelacion()

                                    explicacion != null ->
                                        uiState.medPsy.completar(
                                            explicacion.explicacion,
                                            explicacion.fuente,
                                            explicacion.salidaCruda
                                        )

                                    else ->
                                        uiState.medPsy.fallback(
                                            "No se pudo obtener el resultado actual. Completa o actualiza los datos y vuelve a intentarlo."
                                        )
                                }
                            }
                        }
                        uiState = uiState.copy(medPsy = nuevoEstado)
                    }
                }
            } finally {
                medPsyTimeoutTask?.cancel(false)
                medPsyRunning = false
            }
        }
    }

    private fun cancelarExplicacionCompleta() {
        if (!medPsyStopReason.compareAndSet(0, 1)) return
        medPsyTimeoutTask?.cancel(false)
        cancelarMedPsy.set(true)
        runCatching { NativeIA.cancelGeneration() }
        uiState = uiState.copy(medPsy = uiState.medPsy.cancelar())
    }

    private fun generarVolcadoDiagnostico() {
        uiState = uiState.copy(diagnosticoGenerando = true, diagnosticoTexto = null)
        executor.execute {
            val informe = runCatching { VolcadoDiagnostico.generar(applicationContext) }
                .getOrElse { error ->
                    DiagnosticEventLog.record("ERROR", "diagnostics", "report_generation_failed", error.javaClass.simpleName)
                    "SEMÁFORO BIOLÓGICO — VOLCADO DE DIAGNÓSTICO\nError al generar informe: ${error.javaClass.simpleName}\n"
                }
            runOnUiThread {
                uiState = uiState.copy(diagnosticoGenerando = false, diagnosticoTexto = informe)
                Toast.makeText(this, "Volcado generado (${informe.length} caracteres).", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun copiarVolcadoDiagnostico() {
        val informe = uiState.diagnosticoTexto ?: return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Semaforo-Diagnostico", informe))
        Toast.makeText(this, "Diagnóstico copiado.", Toast.LENGTH_SHORT).show()
    }

    private fun exportarDiagnosticoTxt(destino: Uri) {
        val informe = uiState.diagnosticoTexto ?: return
        executor.execute {
            val correcto = runCatching {
                contentResolver.openOutputStream(destino)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(informe) }
                    ?: error("No se pudo abrir el destino")
            }.isSuccess
            runOnUiThread {
                Toast.makeText(this, if (correcto) "Diagnóstico TXT guardado." else "No se pudo guardar el diagnóstico.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun exportarHistorialPdf(destino: Uri) {
        executor.execute {
            val correcto = HistorialPdfExporter.exportar(this, destino)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (correcto) "Historial PDF exportado." else "No se pudo exportar el historial.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun aplicarEstado(nuevo: SemaforoUiState) {
        val actual = uiState
        uiState = nuevo.copy(
            diagnosticoTexto = actual.diagnosticoTexto,
            diagnosticoGenerando = actual.diagnosticoGenerando,
            medPsy = actual.medPsy
        )
    }

    private fun actualizarEstado() {
        if (!::controller.isInitialized) return
        executor.execute {
            val nuevo = controller.estadoActual()
            runOnUiThread { aplicarEstado(nuevo) }
        }
    }

    override fun onDestroy() {
        medPsyStopReason.compareAndSet(0, 1)
        medPsyTimeoutTask?.cancel(false)
        cancelarMedPsy.set(true)
        runCatching { NativeIA.cancelGeneration() }
        medPsyExecutor.shutdownNow()
        medPsyTimeoutExecutor.shutdownNow()
        executor.shutdown()
        super.onDestroy()
    }
}
