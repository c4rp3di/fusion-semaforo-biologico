package com.tuu.semaforo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Estado de presentación. No calcula ni modifica el nivel clínico. */
enum class NivelUi { VACIO, VERDE, AMARILLO, ROJO, INDETERMINADO, DESACTUALIZADO, ROJO_RECIENTE, ABSTENCION_MENOR }
enum class SeccionUi { PANEL, HISTORIAL, AJUSTES }

internal fun seccionesNavegacionDisponibles(): List<Pair<SeccionUi, String>> = listOf(
    SeccionUi.PANEL to "Panel",
    SeccionUi.HISTORIAL to "Historial",
    SeccionUi.AJUSTES to "Ajustes"
)

data class PuntoTendenciaUi(val etiqueta: String, val valor: Float)
data class EventoHistorialUi(val timestampMs: Long, val fecha: String, val titulo: String, val detalle: String)

data class SemaforoUiState(
    val nivel: NivelUi = NivelUi.VACIO,
    val motivo: String? = null,
    val cobertura: String = "Sin evaluar",
    val antiguedad: String? = null,
    val estadoServicio: String = "Sensores detenidos",
    val numeroEmergencias: String = "112",
    val recomendacion: String? = null,
    val rojoAbierto: Boolean = false,
    val rojoAcusado: Boolean = false,
    val preguntarAnticoagulantes: Boolean = false,
    val rojoRecienteHastaMs: Long? = null,
    val eventos: List<EventoHistorialUi> = emptyList(),
    val tendencias: List<PuntoTendenciaUi> = emptyList(),
    val diasConDatos: Int = 0,
    val monitorizacionActiva: Boolean = false,
    val modeloInstalado: Boolean = false,
    val chatDisponible: Boolean = false,
    val confirmacionesPendientes: List<String> = emptyList(),
    val onboardingCompletado: Boolean = false,
    val chatMensajes: List<String> = emptyList(),
    val chatSugerencias: List<String> = emptyList(),
    val diagnosticoTexto: String? = null,
    val diagnosticoGenerando: Boolean = false,
    val medPsy: MedPsyUiState = MedPsyUiState()
)

@Composable
fun SemaforoApp(
    state: SemaforoUiState,
    onEscanear: () -> Unit,
    onAnalizarImagen: () -> Unit,
    onAnalizarVoz: () -> Unit,
    onIntroducirMedidas: () -> Unit,
    onMonitorizacionChange: (Boolean) -> Unit,
    onInstalarModelo: () -> Unit,
    onAbrirEmergencias: () -> Unit,
    onAcusarRojo: () -> Unit,
    onReevaluarRojo: () -> Unit,
    onResponderAnticoagulantes: (Boolean?) -> Unit,
    onGuardarOnboarding: (String?, Int?, String, Map<String, String>) -> Unit,
    onExportarPdf: () -> Unit,
    onNumeroEmergenciasChange: (String) -> Unit,
    onGenerarDiagnostico: () -> Unit,
    onCopiarDiagnostico: () -> Unit,
    onExportarDiagnostico: () -> Unit,
    onExplicacionBasica: () -> Unit,
    onGenerarExplicacionCompleta: () -> Unit,
    onCancelarExplicacion: () -> Unit,
    onToggleSalidaCruda: (Boolean) -> Unit,
    onBorrarDatos: () -> Unit
) {
    var seccion by rememberSaveable { mutableStateOf(SeccionUi.PANEL) }
    var mostrarAcuse by remember { mutableStateOf(false) }
    var mostrarAvisoMedPsy by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.navigationBars,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                seccionesNavegacionDisponibles().forEach { (destino, etiqueta) ->
                    NavigationBarItem(
                        selected = seccion == destino,
                        onClick = { seccion = destino },
                        icon = { Text(etiqueta.take(1), fontWeight = FontWeight.Bold) },
                        label = { Text(etiqueta) }
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onEscanear,
                modifier = Modifier.semantics { contentDescription = "Escanear un dato" }
            ) { Text("Escanear", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // La alerta ROJA permanece visible aunque se navegue a otra sección.
            if (state.rojoAbierto || state.nivel == NivelUi.ROJO) {
                BannerRojo(state.numeroEmergencias, onAbrirEmergencias, { mostrarAcuse = true }, state.preguntarAnticoagulantes, state.rojoAcusado, onResponderAnticoagulantes, onReevaluarRojo)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!state.onboardingCompletado) {
                    OnboardingScreen(Modifier.fillMaxSize(), onGuardarOnboarding)
                } else when (seccion) {
                    SeccionUi.PANEL -> PanelScreen(state, Modifier.fillMaxSize(), onAnalizarVoz, onAnalizarImagen, onIntroducirMedidas, onAbrirEmergencias, onExplicacionBasica, { mostrarAvisoMedPsy = true }, onCancelarExplicacion, onToggleSalidaCruda)
                    SeccionUi.HISTORIAL -> HistorialScreen(state, Modifier.fillMaxSize(), onExportarPdf, onAbrirEmergencias)
                    SeccionUi.AJUSTES -> AjustesScreen(
                        state, Modifier.fillMaxSize(), onMonitorizacionChange,
                        onInstalarModelo, onAbrirEmergencias,
                        onNumeroEmergenciasChange,
                        onGenerarDiagnostico, onCopiarDiagnostico, onExportarDiagnostico, onBorrarDatos
                    )
                }
            }
        }
    }

    if (mostrarAvisoMedPsy) {
        AlertDialog(
            onDismissRequest = { mostrarAvisoMedPsy = false },
            title = { Text("Explicación completa") },
            text = { Text("La explicación local puede tardar hasta 3 minutos. Si supera ese límite, se cancela automáticamente. Puedes cancelarla antes. El nivel del semáforo no cambiará.") },
            confirmButton = { TextButton(onClick = { mostrarAvisoMedPsy = false; onGenerarExplicacionCompleta() }) { Text("Continuar") } },
            dismissButton = { TextButton(onClick = { mostrarAvisoMedPsy = false }) { Text("Ahora no") } }
        )
    }

    if (mostrarAcuse) {
        AlertDialog(
            onDismissRequest = { mostrarAcuse = false },
            title = { Text("Confirmación de lectura") },
            text = { Text("Confirmas que has leído el aviso. Esto no cierra por sí solo el episodio ROJO ni sustituye una reevaluación.") },
            confirmButton = {
                TextButton(onClick = {
                    mostrarAcuse = false
                    onAcusarRojo()
                }) { Text("He leído el aviso") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarAcuse = false }) { Text("Ahora no") }
            }
        )
    }
}

@Composable
private fun PanelScreen(
    state: SemaforoUiState,
    modifier: Modifier,
    onAnalizarVoz: () -> Unit,
    onAnalizarImagen: () -> Unit,
    onIntroducirMedidas: () -> Unit,
    onEmergencias: () -> Unit,
    onExplicacionBasica: () -> Unit,
    onPedirExplicacionCompleta: () -> Unit,
    onCancelarExplicacion: () -> Unit,
    onToggleSalidaCruda: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(8.dp)) }
        item { CabeceraPersistente(state) }
        if (state.nivel == NivelUi.DESACTUALIZADO) item { HeroDesactualizado() }
        if (state.rojoRecienteHastaMs?.let { it > System.currentTimeMillis() } == true) {
            item { ChipRojoReciente(state.rojoRecienteHastaMs, state.numeroEmergencias, onEmergencias) }
        }
        item { TarjetaNivel(state) }
        item { CoberturaCard(state) }
        if (state.confirmacionesPendientes.isNotEmpty()) item { ConfirmacionesCard(state.confirmacionesPendientes) }
        item { AccionesCard(onAnalizarVoz, onAnalizarImagen, onIntroducirMedidas) }
        item { RecomendacionCard(state.recomendacion) }
        item { ExplicacionCard(state.medPsy, state.modeloInstalado, onExplicacionBasica, onPedirExplicacionCompleta, onCancelarExplicacion, onToggleSalidaCruda) }
        item { TimelineCard(state.eventos.take(4)) }
        item { TendenciasCard(state.tendencias, state.diasConDatos) }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun CabeceraPersistente(state: SemaforoUiState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("SEMÁFORO BIOLÓGICO", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text("Nivel: ${textoNivel(state.nivel)} · ${state.motivo ?: "Sin motivo evaluado"}", style = MaterialTheme.typography.bodyMedium)
            Text("Cobertura: ${state.cobertura} · ${state.antiguedad ?: "Sin antigüedad disponible"}", style = MaterialTheme.typography.bodySmall)
            Text(state.estadoServicio, style = MaterialTheme.typography.labelSmall)
        }
    }

}
@Composable
private fun BannerRojo(
    numero: String,
    onEmergencias: () -> Unit,
    onAcuse: () -> Unit,
    preguntarAnticoagulantes: Boolean,
    acuseRegistrado: Boolean,
    onResponderAnticoagulantes: (Boolean?) -> Unit,
    onReevaluar: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF5B171B))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ATENCIÓN URGENTE", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Text("Se ha activado una señal de alerta. No esperes a la aplicación para pedir ayuda.", color = Color.White)
            Button(onClick = onEmergencias, modifier = Modifier.fillMaxWidth()) { Text("Llamar al $numero") }
            if (preguntarAnticoagulantes) {
                Text("¿Tomas anticoagulantes ahora?", color = Color.White, fontWeight = FontWeight.Bold)
                Text("La respuesta ayuda a actualizar este aviso. Si no lo sabes, el episodio ROJO permanece abierto.", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onResponderAnticoagulantes(true) }, modifier = Modifier.weight(1f)) { Text("Sí") }
                    OutlinedButton(onClick = { onResponderAnticoagulantes(false) }, modifier = Modifier.weight(1f)) { Text("No", color = Color.White) }
                }
                TextButton(onClick = { onResponderAnticoagulantes(null) }, modifier = Modifier.fillMaxWidth()) { Text("No lo sé", color = Color.White) }
            } else if (acuseRegistrado) {
                Button(onClick = onReevaluar, modifier = Modifier.fillMaxWidth()) { Text("Reevaluar ahora") }
            } else {
                OutlinedButton(onClick = onAcuse, modifier = Modifier.fillMaxWidth()) { Text("He leído el aviso", color = Color.White) }
            }
        }
    }
}

@Composable
private fun HeroDesactualizado() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp)) {
            Text("DATOS DESACTUALIZADOS", fontWeight = FontWeight.Bold)
            Text("Este resultado ya no está vigente. No se mostrará como VERDE. Añade mediciones nuevas y vuelve a evaluar.")
        }
    }
}

@Composable
private fun ChipRojoReciente(hastaMs: Long?, numero: String, onEmergencias: () -> Unit) {
    val horasRestantes = hastaMs?.let {
        ((it - System.currentTimeMillis()).coerceAtLeast(0L) + 3_599_999L) / 3_600_000L
    }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF4A2528))) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ROJO reciente", color = Color.White, fontWeight = FontWeight.Bold)
                Text(
                    if (horasRestantes != null) "Episodio cerrado · ${horasRestantes} h en el historial" else "Episodio cerrado. Consulta el historial.",
                    color = Color.White
                )
            }
            Button(onClick = onEmergencias) { Text(numero) }
        }
    }
}

@Composable
private fun TarjetaNivel(state: SemaforoUiState) {
    val (color, titulo, descripcion) = when (state.nivel) {
        NivelUi.VERDE -> Triple(Color(0xFF1E6848), "VERDE", "No se detectaron señales de alerta con los datos disponibles.")
        NivelUi.AMARILLO -> Triple(Color(0xFF795719), "AMARILLO", "Hay señales que conviene revisar.")
        NivelUi.ROJO -> Triple(Color(0xFF7A2028), "ROJO", "Se requiere atención urgente.")
        NivelUi.INDETERMINADO -> Triple(Color(0xFF51545B), "INDETERMINADO", "Los datos no permiten establecer un nivel con suficiente cobertura.")
        NivelUi.ABSTENCION_MENOR -> Triple(Color(0xFF51545B), "SIN CLASIFICAR", "Este sistema no emite un nivel de triaje para menores de 18 años.")
        NivelUi.DESACTUALIZADO -> Triple(Color(0xFF51545B), "DESACTUALIZADO", "El resultado necesita nuevas mediciones.")
        NivelUi.ROJO_RECIENTE -> Triple(Color(0xFF4A2528), "ROJO RECIENTE", "Consulta el episodio en el historial.")
        NivelUi.VACIO -> Triple(MaterialTheme.colorScheme.surfaceVariant, "SIN EVALUACIÓN", "Completa los datos iniciales para obtener una evaluación.")
    }
    Card(colors = CardDefaults.cardColors(containerColor = color), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ESTADO ACTUAL", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
            Text(titulo, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(descripcion, color = Color.White)
            if (state.motivo != null) Text("Motivo: ${state.motivo}", color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CoberturaCard(state: SemaforoUiState) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Cobertura de datos", fontWeight = FontWeight.Bold)
            Text(state.cobertura)
            Text("La ausencia de un dato no se interpreta como normal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ConfirmacionesCard(pendientes: List<String>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Datos que necesitan confirmación", fontWeight = FontWeight.Bold)
            pendientes.forEach { Text("• $it") }
            Text("Un dato pendiente no se interpreta como una respuesta negativa.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AccionesCard(onAnalizarVoz: () -> Unit, onAnalizarImagen: () -> Unit, onIntroducirMedidas: () -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Añadir información", fontWeight = FontWeight.Bold)
            Button(onClick = onAnalizarVoz, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Analizar mi voz · 10 segundos")
            }
            OutlinedButton(onClick = onAnalizarImagen, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Observar piel, uñas, ojos o boca")
            }
            OutlinedButton(onClick = onIntroducirMedidas, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Introducir constantes y síntomas")
            }
            Text("La cámara se activa solo al solicitarla. La fotografía se analiza en memoria y se descarta; esta versión no emite diagnósticos.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RecomendacionCard(texto: String?) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Interpretación y acción", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(texto ?: "Aún no hay una recomendación disponible. La explicación automática nunca modifica el nivel del semáforo.")
        }
    }
}

@Composable
private fun TimelineCard(eventos: List<EventoHistorialUi>) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Actividad reciente", fontWeight = FontWeight.Bold)
            if (eventos.isEmpty()) Text("Todavía no hay eventos registrados.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            eventos.forEach {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(it.fecha, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(it.titulo, fontWeight = FontWeight.SemiBold)
                    Text(it.detalle, style = MaterialTheme.typography.bodySmall)
                    Divider()
                }
            }
        }
    }
}

@Composable
private fun TendenciasCard(puntos: List<PuntoTendenciaUi>, dias: Int) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tendencias", fontWeight = FontWeight.Bold)
            if (dias < 7 || puntos.size < 2) {
                Text("Se mostrarán cuando existan al menos 7 días de datos comparables.", style = MaterialTheme.typography.bodySmall)
            } else {
                val lineColor = MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Gráfico informativo de tendencias" }) {
                    val min = puntos.minOf { it.valor }
                    val max = puntos.maxOf { it.valor }.let { if (it == min) min + 1f else it }
                    val path = Path()
                    puntos.forEachIndexed { index, p ->
                        val x = size.width * index / (puntos.size - 1).toFloat()
                        val y = size.height - ((p.valor - min) / (max - min)) * size.height
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                }
                Text("Orientativo: las tendencias no modifican el nivel de triaje.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun HistorialScreen(state: SemaforoUiState, modifier: Modifier, onExportarPdf: () -> Unit, onEmergencias: () -> Unit) {
    var periodo by rememberSaveable { mutableStateOf("Semana") }
    val ventanaMs = when (periodo) {
        "Día" -> 24L * 60L * 60L * 1000L
        "Mes" -> 30L * 24L * 60L * 60L * 1000L
        else -> 7L * 24L * 60L * 60L * 1000L
    }
    val eventosFiltrados = state.eventos.filter { it.timestampMs >= System.currentTimeMillis() - ventanaMs }
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Historial", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Día", "Semana", "Mes").forEach { p ->
                if (periodo == p) Button(onClick = { periodo = p }) { Text(p) }
                else OutlinedButton(onClick = { periodo = p }) { Text(p) }
            }
        }
        if (state.rojoRecienteHastaMs?.let { it > System.currentTimeMillis() } == true) {
            ChipRojoReciente(state.rojoRecienteHastaMs, state.numeroEmergencias, onEmergencias)
        }
        if (eventosFiltrados.isEmpty()) {
            Text("No hay episodios ni mediciones en este periodo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(eventosFiltrados) { evento ->
                    Card {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(evento.fecha, style = MaterialTheme.typography.labelSmall)
                            Text(evento.titulo, fontWeight = FontWeight.Bold)
                            Text(evento.detalle, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = onExportarPdf, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Exportar historial PDF") }
        Text("Los gráficos son descriptivos y no constituyen una interpretación clínica.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OnboardingScreen(
    modifier: Modifier,
    onGuardar: (String?, Int?, String, Map<String, String>) -> Unit
) {
    var fechaNacimiento by rememberSaveable { mutableStateOf("") }
    var anioNacimiento by rememberSaveable { mutableStateOf("") }
    var nacimientoNoLoSe by rememberSaveable { mutableStateOf(false) }
    var pais by rememberSaveable { mutableStateOf("") }
    val respuestas = remember { mutableStateMapOf<String, String>() }
    val fechaValida = remember(fechaNacimiento) {
        runCatching { LocalDate.parse(fechaNacimiento).isAfter(LocalDate.now()).not() }.getOrDefault(false)
    }
    val anioValido = (anioNacimiento.toIntOrNull() ?: -1) in 1880..LocalDate.now().year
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
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Antes de empezar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item { Text("Tus datos permanecen en el dispositivo. Puedes responder «No lo sé» cuando no tengas certeza.") }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fecha de nacimiento", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        fechaNacimiento,
                        { fechaNacimiento = it.take(10); nacimientoNoLoSe = false; anioNacimiento = "" },
                        enabled = !nacimientoNoLoSe && anioNacimiento.isBlank(),
                        label = { Text("AAAA-MM-DD (preferido)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        anioNacimiento,
                        { anioNacimiento = it.filter(Char::isDigit).take(4); nacimientoNoLoSe = false; fechaNacimiento = "" },
                        enabled = !nacimientoNoLoSe && fechaNacimiento.isBlank(),
                        label = { Text("Solo año, si no sabes la fecha completa") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = nacimientoNoLoSe, onCheckedChange = {
                            nacimientoNoLoSe = it
                            if (it) { fechaNacimiento = ""; anioNacimiento = "" }
                        })
                        Text("No lo sé")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("País", fontWeight = FontWeight.Bold)
                    OutlinedTextField(pais, { pais = it.take(80) }, label = { Text("País de residencia") }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        items(preguntas) { (id, pregunta) ->
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(pregunta, fontWeight = FontWeight.SemiBold)
                    listOf("SI" to "Sí", "NO" to "No", "UNKNOWN" to "No lo sé").forEach { (valor, etiqueta) ->
                        Row(Modifier.fillMaxWidth().height(48.dp).clickable { respuestas[id] = valor }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = respuestas[id] == valor, onClick = { respuestas[id] = valor })
                            Text(etiqueta)
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text("Aviso: esta aplicación no diagnostica ni sustituye la atención sanitaria. Si crees que existe una emergencia, llama al servicio de emergencias de tu país.", Modifier.padding(14.dp))
            }
        }
        item {
            Button(
                onClick = {
                    onGuardar(
                        fechaNacimiento.takeIf { it.isNotBlank() && !nacimientoNoLoSe },
                        anioNacimiento.toIntOrNull().takeIf { !nacimientoNoLoSe },
                        pais,
                        respuestas.toMap()
                    )
                },
                enabled = (nacimientoNoLoSe || fechaValida || anioValido) && pais.isNotBlank() && preguntas.all { respuestas.containsKey(it.first) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("Guardar y continuar") }
        }
    }
}

@Composable
private fun AjustesScreen(
    state: SemaforoUiState,
    modifier: Modifier,
    onMonitorizacionChange: (Boolean) -> Unit,
    onInstalarModelo: () -> Unit,
    onEmergencias: () -> Unit,
    onNumeroEmergenciasChange: (String) -> Unit,
    onGenerarDiagnostico: () -> Unit,
    onCopiarDiagnostico: () -> Unit,
    onExportarDiagnostico: () -> Unit,
    onBorrarDatos: () -> Unit
) {
    var mostrarAvisoBorrado by remember { mutableStateOf(false) }
    var confirmarBorrado by remember { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Ajustes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            Card {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Monitorización local", fontWeight = FontWeight.Bold)
                        Text("Los sensores solo se activan con tu consentimiento explícito.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = state.monitorizacionActiva, onCheckedChange = onMonitorizacionChange, modifier = Modifier.size(48.dp))
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Modelo de explicación local", fontWeight = FontWeight.Bold)
                    Text(if (state.modeloInstalado) "Modelo instalado y disponible." else "Sin modelo: se utilizarán textos fijos deterministas.")
                    OutlinedButton(onClick = onInstalarModelo, modifier = Modifier.fillMaxWidth()) { Text("Instalar o verificar modelo (SAF)") }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Número de emergencias", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = state.numeroEmergencias,
                        onValueChange = { onNumeroEmergenciasChange(it.filter { c -> c.isDigit() || c == '+' }.take(18)) },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        label = { Text("Número local") }
                    )
                    OutlinedButton(onClick = onEmergencias, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Abrir llamada · ${state.numeroEmergencias}") }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Privacidad y datos locales", fontWeight = FontWeight.Bold)
                    Text(
                        "El borrado total elimina historial cifrado, clave de Keystore, modelo local, diagnósticos, preferencias, caché y archivos propios de la aplicación. No elimina documentos que hayas exportado fuera de su almacenamiento.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = { mostrarAvisoBorrado = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Borrar todos los datos locales")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Diagnóstico técnico", fontWeight = FontWeight.Bold)
                    Text("Genera un informe completo del estado actual, incluso si no has ejecutado una prueba. No incluye datos clínicos ni historial.")
                    Button(onClick = onGenerarDiagnostico, enabled = !state.diagnosticoGenerando,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.diagnosticoGenerando) "Generando informe…" else "Generar volcado de diagnóstico completo")
                    }
                    state.diagnosticoTexto?.let {
                        Text("Informe listo · ${it.length} caracteres", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onCopiarDiagnostico, modifier = Modifier.weight(1f)) { Text("Copiar") }
                            OutlinedButton(onClick = onExportarDiagnostico, modifier = Modifier.weight(1f)) { Text("Guardar TXT") }
                        }
                    }
                }
            }
        }
        item { Text("Modo ampliado: desactivado por defecto.", style = MaterialTheme.typography.bodySmall) }
        item { Spacer(Modifier.height(80.dp)) }
    }

    if (mostrarAvisoBorrado) {
        AlertDialog(
            onDismissRequest = { mostrarAvisoBorrado = false },
            title = { Text("Borrado total de datos locales") },
            text = {
                Text(
                    "Esta acción es irreversible. Se eliminarán la base cifrada y su clave, el modelo MedPsy, el historial, los diagnósticos, las preferencias y los archivos internos de la aplicación. Los documentos exportados manualmente a otras ubicaciones no se pueden borrar desde aquí."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    mostrarAvisoBorrado = false
                    confirmarBorrado = true
                }) { Text("Continuar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarAvisoBorrado = false }) { Text("Cancelar") }
            }
        )
    }

    if (confirmarBorrado) {
        AlertDialog(
            onDismissRequest = { confirmarBorrado = false },
            title = { Text("Confirmación final") },
            text = { Text("¿Borrar permanentemente todos los datos locales de Semáforo Biológico? La aplicación se reiniciará sin el perfil ni el modelo instalados.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarBorrado = false
                    onBorrarDatos()
                }) { Text("Borrar permanentemente") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarBorrado = false }) { Text("Cancelar") }
            }
        )
    }

}

private fun textoNivel(nivel: NivelUi): String = when (nivel) {
    NivelUi.VACIO -> "Sin evaluación"
    NivelUi.VERDE -> "VERDE"
    NivelUi.AMARILLO -> "AMARILLO"
    NivelUi.ROJO -> "ROJO"
    NivelUi.INDETERMINADO -> "INDETERMINADO"
    NivelUi.DESACTUALIZADO -> "DESACTUALIZADO"
    NivelUi.ROJO_RECIENTE -> "ROJO reciente"
    NivelUi.ABSTENCION_MENOR -> "Abstención por edad"

}


@Composable
private fun ExplicacionCard(
    state: MedPsyUiState,
    modeloInstalado: Boolean,
    onBasica: () -> Unit,
    onCompleta: () -> Unit,
    onCancelar: () -> Unit,
    onToggleSalidaCruda: (Boolean) -> Unit
) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Explicación del resultado", fontWeight = FontWeight.Bold)
            Button(onClick = onBasica, modifier = Modifier.fillMaxWidth()) {
                Text("Explicación básica (texto fijo)")
            }
            if (!modeloInstalado) {
                Text("Sin modelo instalado: la explicación básica sigue disponible. Puedes instalar o verificar el modelo desde Ajustes.")
            }
            OutlinedButton(
                onClick = onCompleta,
                enabled = modeloInstalado && state.estado !in setOf(MedPsyEstadoUi.GENERANDO, MedPsyEstadoUi.CANCELANDO),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Explicación completa · límite 3 min") }
            if (state.estado == MedPsyEstadoUi.GENERANDO) {
                Text("Generando explicación local… El nivel clínico permanece sin cambios.")
                OutlinedButton(onClick = onCancelar, modifier = Modifier.fillMaxWidth()) { Text("Cancelar explicación") }
            } else if (state.estado == MedPsyEstadoUi.CANCELANDO) {
                Text(state.texto ?: "Cancelando la inferencia local…")
            }
            if (!state.texto.isNullOrBlank()) {
                Text(state.texto)
                Text(
                    when (state.estado) {
                        MedPsyEstadoUi.BASICA -> "Texto fijo · vía rápida"
                        MedPsyEstadoUi.FALLBACK -> "Texto fijo · MedPsy no disponible o salida rechazada"
                        MedPsyEstadoUi.CANCELADO -> "Generación cancelada"
                        MedPsyEstadoUi.TIMEOUT -> "Límite de tiempo agotado · texto fijo disponible"
                        else -> state.fuente ?: "Explicación local"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.salidaCruda != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mostrar salida cruda de diagnóstico", modifier = Modifier.weight(1f))
                    Switch(checked = state.mostrarSalidaCruda, onCheckedChange = onToggleSalidaCruda)
                }
                if (state.mostrarSalidaCruda) Text(state.salidaCruda, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
