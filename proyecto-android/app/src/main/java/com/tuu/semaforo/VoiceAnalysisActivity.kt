package com.tuu.semaforo

import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tuu.semaforo.ui.SemaforoTheme
import org.json.JSONObject

/** Captura de voz de 10 s bajo demanda. Solo conserva métricas DSP; nunca audio ni transcripción. */
class VoiceAnalysisActivity : ComponentActivity() {
    private var estado by mutableStateOf("Pulsa para grabar una muestra de 10 segundos.")
    private var procesando by mutableStateOf(false)
    private var resultado by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AudioCapturer.permisoConcedido(this)) {
            estado = "Permiso de micrófono no concedido. No se ha iniciado ninguna captura."
        }
        setContent {
            SemaforoTheme {
                VoiceCaptureScreen(
                    estado = estado,
                    resultado = resultado,
                    procesando = procesando,
                    habilitado = AudioCapturer.permisoConcedido(this),
                    onGrabar = ::grabar,
                    onCerrar = ::finish
                )
            }
        }
    }

    private fun grabar() {
        if (procesando || !AudioCapturer.permisoConcedido(this)) return
        procesando = true
        resultado = null
        estado = "Grabando 10 segundos… Mantén el teléfono cerca y habla con naturalidad."
        Thread {
            var pcm: ShortArray? = null
            try {
                pcm = AudioCapturer.grabar(applicationContext, 10_000)
                if (pcm == null || pcm.size < 160_000) {
                    runOnUiThread {
                        estado = "No se pudo completar la captura. No se ha guardado ningún dato."
                        procesando = false
                    }
                    return@Thread
                }
                val bruto = NativeIA.analizarAudio(pcm)
                val dsp = JSONObject(bruto)
                val medidas = JSONObject()
                listOf("jitter", "shimmer", "hnr", "rms").forEach { clave ->
                    if (dsp.has(clave) && !dsp.isNull(clave)) {
                        val valor = dsp.optDouble(clave, Double.NaN)
                        if (valor.isFinite()) medidas.put(clave, valor)
                    }
                }
                if (medidas.length() == 0) {
                    runOnUiThread {
                        estado = "El análisis no devolvió métricas válidas. No se ha guardado nada."
                        procesando = false
                    }
                    return@Thread
                }
                val bootCount = try {
                    Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT)
                } catch (_: Exception) { null }
                val evento = JSONObject()
                    .put("modulo", "voz")
                    .put("timestampMs", System.currentTimeMillis())
                    .put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
                    .put("bootCount", bootCount ?: JSONObject.NULL)
                    .put("procedencia", "SENSOR_MOVIL")
                    .put("duracionMs", 10_000)
                    .put("medidas", medidas)
                val guardado = BuzonCentral.insertar(applicationContext, evento.toString())
                runOnUiThread {
                    if (guardado) {
                        resultado = medidas.toString(2)
                        estado = "Análisis local completado. El audio temporal se ha descartado."
                    } else {
                        estado = "El análisis terminó, pero no se pudo guardar en el buzón cifrado."
                    }
                    procesando = false
                }
            } catch (_: Throwable) {
                runOnUiThread {
                    estado = "No se pudo completar el análisis. No se ha guardado ningún dato."
                    procesando = false
                }
            } finally {
                pcm?.fill(0)
            }
        }.start()
    }
}

@Composable
private fun VoiceCaptureScreen(
    estado: String,
    resultado: String?,
    procesando: Boolean,
    habilitado: Boolean,
    onGrabar: () -> Unit,
    onCerrar: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Análisis de voz", style = MaterialTheme.typography.headlineMedium)
        Text("Captura local de 10 segundos. No se transcribe ni se conserva el audio.")
        Text(estado)
        Button(onClick = onGrabar, enabled = habilitado && !procesando, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (procesando) "Analizando…" else "Grabar 10 segundos")
        }
        resultado?.let {
            Card(Modifier.fillMaxWidth()) {
                Text(it, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onCerrar, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Volver") }
    }
}
