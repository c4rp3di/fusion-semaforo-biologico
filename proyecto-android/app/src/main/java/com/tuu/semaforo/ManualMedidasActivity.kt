package com.tuu.semaforo

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tuu.semaforo.ui.SemaforoTheme
import com.tuu.semaforo.triaje.MedidasRepository
import com.tuu.semaforo.triaje.Procedencia

class ManualMedidasActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SemaforoTheme {
                ManualMedidasScreen(
                    onGuardar = { valores ->
                        val ok = MedidasRepository.guardarMedidas(this, valores, Procedencia.MANUAL)
                        if (ok) {
                            Toast.makeText(this, "Medidas guardadas de forma cifrada.", Toast.LENGTH_LONG).show()
                            finish()
                        } else Toast.makeText(this, "No se pudo guardar. Revisa los datos.", Toast.LENGTH_LONG).show()
                    },
                    onCancelar = ::finish
                )
            }
        }
    }
}

@Composable
private fun ManualMedidasScreen(
    onGuardar: (Map<String, Any>) -> Unit,
    onCancelar: () -> Unit
) {
    var sistolica by rememberSaveable { mutableStateOf("") }
    var diastolica by rememberSaveable { mutableStateOf("") }
    var pulso by rememberSaveable { mutableStateOf("") }
    var respiratoria by rememberSaveable { mutableStateOf("") }
    var spo2 by rememberSaveable { mutableStateOf("") }
    var temperatura by rememberSaveable { mutableStateOf("") }
    var glucosa by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val respuestas = remember { mutableStateMapOf<String, String>() }
    val preguntas = listOf(
        "sintoma_dolor_toracico" to "¿Tienes dolor o presión en el pecho?",
        "sintoma_asimetria_facial" to "¿Notas asimetría repentina en la cara?",
        "sintoma_debilidad_brazo" to "¿Notas debilidad repentina en un brazo?",
        "sintoma_dificultad_habla" to "¿Tienes dificultad repentina para hablar?",
        "sintoma_infeccion_sospechada" to "¿Tienes una infección que te preocupe?",
        "sintoma_sangrado_activo" to "¿Tienes un sangrado activo?",
        "sintoma_reaccion_alergica_grave" to "¿Tienes una reacción alérgica grave?",
        "toma_anticoagulantes" to "¿Tomas anticoagulantes?"
    )

    fun guardar() {
        val valores = linkedMapOf<String, Any>()
        fun entero(clave: String, texto: String): Boolean {
            if (texto.isBlank()) return true
            val n = texto.toIntOrNull() ?: return false
            valores[clave] = n
            return true
        }
        if (!entero("tension_sistolica", sistolica) || !entero("tension_diastolica", diastolica) ||
            !entero("ocr_pulso", pulso) || !entero("frecuencia_respiratoria", respiratoria) ||
            !entero("spo2", spo2) || !entero("ocr_glucosa", glucosa)) {
            error = "Hay un valor numérico que no se puede interpretar."
            return
        }
        if (temperatura.isNotBlank()) {
            val t = temperatura.replace(',', '.').toFloatOrNull()
            if (t == null) {
                error = "La temperatura no es válida."
                return
            }
            valores["temperatura"] = t
        }
        val pas = valores["tension_sistolica"] as? Int
        val pad = valores["tension_diastolica"] as? Int
        if (pas != null && pad != null && pad >= pas) {
            error = "La diastólica debe ser inferior a la sistólica."
            return
        }
        respuestas.forEach { (clave, respuesta) ->
            when (respuesta) {
                "SI" -> valores[clave] = true
                "NO" -> valores[clave] = false
                "UNKNOWN" -> Unit
            }
        }
        if (valores.isEmpty()) {
            error = "Introduce al menos una medida o una respuesta."
            return
        }
        error = null
        onGuardar(valores)
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Introducir medidas", style = MaterialTheme.typography.headlineMedium) }
        item { Text("Los campos vacíos y «No lo sé» se conservan como desconocidos; no se convierten en cero ni en No.") }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Constantes", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    CampoNumero("Presión sistólica · mmHg", sistolica, { sistolica = it.filter(Char::isDigit).take(3) })
                    CampoNumero("Presión diastólica · mmHg", diastolica, { diastolica = it.filter(Char::isDigit).take(3) })
                    CampoNumero("Pulso · lpm", pulso, { pulso = it.filter(Char::isDigit).take(3) })
                    CampoNumero("Frecuencia respiratoria · rpm", respiratoria, { respiratoria = it.filter(Char::isDigit).take(3) })
                    CampoNumero("SpO₂ · %", spo2, { spo2 = it.filter(Char::isDigit).take(3) })
                    CampoNumero("Temperatura · °C", temperatura, { temperatura = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5) }, decimal = true)
                    CampoNumero("Glucosa · mg/dL", glucosa, { glucosa = it.filter(Char::isDigit).take(4) })
                }
            }
        }
        item { Text("Síntomas y antecedentes", style = MaterialTheme.typography.titleMedium) }
        items(preguntas) { (clave, pregunta) ->
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(pregunta)
                    listOf("SI" to "Sí", "NO" to "No", "UNKNOWN" to "No lo sé").forEach { (valor, etiqueta) ->
                        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = respuestas[clave] == valor, onClick = { respuestas[clave] = valor })
                            Text(etiqueta)
                        }
                    }
                }
            }
        }
        item {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = ::guardar, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Guardar medidas") }
            OutlinedButton(onClick = onCancelar, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Cancelar") }
            Spacer(Modifier.height(72.dp))
        }
    }
}

@Composable
private fun CampoNumero(
    etiqueta: String,
    valor: String,
    onChange: (String) -> Unit,
    decimal: Boolean = false
) {
    OutlinedTextField(
        value = valor,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(etiqueta) },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        singleLine = true
    )
}
