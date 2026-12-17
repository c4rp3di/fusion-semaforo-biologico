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
import android.widget.Toast
import java.util.concurrent.Executors

/** Entrada Compose. Los permisos se solicitan solo al activar la función que los necesita. */
class MainActivity : ComponentActivity() {
    private lateinit var controller: SemaforoController
    private var uiState by mutableStateOf(SemaforoUiState())
    private var accionPendiente: String? = null
    private val executor = Executors.newSingleThreadExecutor()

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
            "monitor" -> activarMonitorizacion()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = SemaforoController(this)
        setContent {
            SemaforoTheme {
                SemaforoApp(
                    state = uiState,
                    onEscanear = { ejecutarConPermiso("escanear", arrayOf(Manifest.permission.CAMERA)) },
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
                            runOnUiThread { uiState = nuevo }
                        }
                    },
                    onAbrirPrivacidad = {
                        Toast.makeText(this, "Los eventos se guardan cifrados en este dispositivo.", Toast.LENGTH_LONG).show()
                    },
                    onGuardarOnboarding = { fecha, anio, pais, respuestas ->
                        executor.execute {
                            val guardado = controller.guardarOnboarding(fecha, anio, pais, respuestas)
                            val nuevo = if (guardado) controller.estadoActual() else null
                            runOnUiThread {
                                if (nuevo != null) uiState = nuevo
                                else Toast.makeText(this, "No se pudo guardar el perfil. Revisa los datos.", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onEnviarChat = { },
                    onExportarPdf = {
                        pdfLauncher.launch("Semaforo-Biologico-Historial.pdf")
                    },
                    onNumeroEmergenciasChange = { numero ->
                        controller.guardarNumeroEmergencias(numero)
                        uiState = uiState.copy(numeroEmergencias = numero)
                    }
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

    private fun actualizarEstado() {
        if (!::controller.isInitialized) return
        executor.execute {
            val nuevo = controller.estadoActual()
            runOnUiThread { uiState = nuevo }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
