package com.tuu.semaforo

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.tuu.semaforo.triaje.EvaluadorTriaje130
import com.tuu.semaforo.triaje.CatalogoMedidas
import com.tuu.semaforo.triaje.Procedencia
import com.tuu.semaforo.medpsy.ModelInstaller
import com.tuu.semaforo.triaje.MedidasRepository
import com.tuu.semaforo.ui.EventoHistorialUi
import com.tuu.semaforo.ui.NivelUi
import com.tuu.semaforo.ui.NivelUiPolicy
import com.tuu.semaforo.ui.PuntoTendenciaUi
import com.tuu.semaforo.ui.SemaforoUiState
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Orquesta repositorios y motor determinista; Compose solo recibe un snapshot de presentación. */
class SemaforoController(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("semaforo_local_settings", Context.MODE_PRIVATE)

    fun guardarOnboarding(
        fechaNacimiento: String?,
        anioNacimiento: Int?,
        pais: String,
        respuestas: Map<String, String>
    ): Boolean = MedidasRepository.guardarOnboarding(app, fechaNacimiento, anioNacimiento, pais, respuestas)

    fun acusarRojo(): Boolean = EpisodiosRojoRepository.acusar(app)

    enum class ResultadoReevaluacionRojo {
        CERRADO_POR_REEVALUACION, CERRADO_POR_FALLBACK, SIGUE_ROJO,
        NO_EVALUABLE, SIN_ACUSE, SIN_EPISODIO
    }

    /** Solo esta acción explícita puede cerrar por reevaluación; onResume no cierra. */
    fun reevaluarRojo(): ResultadoReevaluacionRojo {
        val now = System.currentTimeMillis()
        val episodio = EpisodiosRojoRepository.estado(app, now)
        if (!episodio.abierto) return ResultadoReevaluacionRojo.SIN_EPISODIO
        if (episodio.acuseMs == null) return ResultadoReevaluacionRojo.SIN_ACUSE

        val elapsed = SystemClock.elapsedRealtime()
        val boot = try { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT) }
            catch (_: Exception) { null }
        val snapshot = MedidasRepository.cargarSnapshot(app, now, elapsed, boot)
        val evaluacion = EvaluadorTriaje130().evaluar(snapshot.vigentes, now, elapsed, boot)
        val datos = evaluacion.sanitizacion.datos
        val nivel = evaluacion.triaje.nivelAlerta
        val reglasActuales = if (nivel == "ROJO") {
            ReglasDisparadorasPolicy.detectar(datos, evaluacion.sanitizacion.requiereConfirmacionAnticoagulantes)
        } else emptySet()
        val completa = nivel != "ROJO" && ReglasDisparadorasPolicy.reevaluacionCompleta(
            episodio.reglasDisparadas,
            datos,
            evaluacion.sanitizacion.requiereConfirmacionAnticoagulantes
        )
        val actualizado = EpisodiosRojoRepository.actualizarTrasEvaluacion(
            app,
            nivel,
            reevaluacionSolicitada = true,
            reevaluacionCompleta = completa,
            motivo = evaluacion.triaje.motivoReglaId,
            reglasDisparadasActuales = reglasActuales,
            nowMs = now
        )
        if (!actualizado.abierto) {
            return if (actualizado.cerradoPor == EpisodioRojoPolicy.CERRADO_POR_REEVALUACION) {
                ResultadoReevaluacionRojo.CERRADO_POR_REEVALUACION
            } else ResultadoReevaluacionRojo.CERRADO_POR_FALLBACK
        }
        return if (nivel == "ROJO") ResultadoReevaluacionRojo.SIGUE_ROJO
        else ResultadoReevaluacionRojo.NO_EVALUABLE
    }

    enum class ResultadoRespuestaAnticoagulantes {
        SIN_RESPUESTA, GUARDADA, GUARDADA_CON_ACUSE_IMPLICITO, ERROR_GUARDADO, ACUSE_NO_REGISTRADO
    }

    /** "No" guarda y acusa implícitamente; "Sí" guarda sin acuse; null no escribe. */
    fun responderAnticoagulantes(respuesta: Boolean?): ResultadoRespuestaAnticoagulantes {
        if (respuesta == null) return ResultadoRespuestaAnticoagulantes.SIN_RESPUESTA
        val guardada = MedidasRepository.guardarMedida(app, "toma_anticoagulantes", respuesta, Procedencia.MANUAL)
        if (!guardada) return ResultadoRespuestaAnticoagulantes.ERROR_GUARDADO
        if (respuesta) return ResultadoRespuestaAnticoagulantes.GUARDADA
        val acuse = EpisodiosRojoRepository.acusar(
            app, tipoAcuse = EpisodioRojoPolicy.TIPO_ACUSE_IMPLICITO_ANTICOAGULANTES
        )
        return if (acuse) ResultadoRespuestaAnticoagulantes.GUARDADA_CON_ACUSE_IMPLICITO
        else ResultadoRespuestaAnticoagulantes.ACUSE_NO_REGISTRADO
    }

    data class DatosParaExplicacion(val triaje: com.tuu.semaforo.triaje.ResultadoTriaje, val datosClave: Set<String>)

    /** Snapshot determinista de solo lectura para explicar el resultado actual. */
    fun datosParaExplicacion(): DatosParaExplicacion {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val boot = try { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT) } catch (_: Exception) { null }
        val medidas = MedidasRepository.cargarMedidas(app, now, elapsed, boot)
        val triaje = EvaluadorTriaje130().evaluar(medidas, now, elapsed, boot).triaje
        val claves = medidas.values.mapNotNull { (it.valor as? Number)?.toString() }.toSet()
        return DatosParaExplicacion(triaje, claves)
    }

    fun estadoActual(): SemaforoUiState {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val boot = try { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT) }
            catch (_: Exception) { null }
        val perfil = MedidasRepository.cargarPerfil(app)
        val snapshotMedidas = MedidasRepository.cargarSnapshot(app, now, elapsed, boot)
        val medidas = snapshotMedidas.vigentes
        val evaluacion = EvaluadorTriaje130().evaluar(medidas, now, elapsed, boot)
        val nivelMotor = evaluacion.triaje.nivelAlerta
        val preguntarAnticoagulantes = EpisodioRojoPolicy.debePreguntarAnticoagulantes(
            nivelMotor,
            evaluacion.sanitizacion.datos.sintomaSangradoActivo,
            evaluacion.sanitizacion.requiereConfirmacionAnticoagulantes
        )
        val reglasDisparadas = if (nivelMotor == "ROJO") {
            ReglasDisparadorasPolicy.detectar(
                evaluacion.sanitizacion.datos,
                evaluacion.sanitizacion.requiereConfirmacionAnticoagulantes
            )
        } else emptySet()
        val episodio = EpisodiosRojoRepository.actualizarTrasEvaluacion(
            app,
            nivelMotor,
            reevaluacionSolicitada = false,
            reevaluacionCompleta = false,
            motivo = evaluacion.triaje.motivoReglaId,
            reglasDisparadasActuales = reglasDisparadas,
            nowMs = now
        )
        val variablesClinicas = CatalogoMedidas.todas
            .filterValues { !it.trendOnly && !it.persistente }
            .keys
        val hayMedidasClinicasVigentes = evaluacion.sanitizacion.medidasValidas.keys.any { it in variablesClinicas }
        val hayMedidasClinicasCaducadas = snapshotMedidas.caducadas.any { it in variablesClinicas }
        val nivel = NivelUiPolicy.resolver(
            nivelMotor = nivelMotor,
            onboardingCompleto = perfil?.onboardingCompleto == true,
            hayMedidasVigentes = medidas.isNotEmpty(),
            hayMedidasClinicasVigentes = hayMedidasClinicasVigentes,
            hayMedidasClinicasCaducadas = hayMedidasClinicasCaducadas,
            episodioRojoAbierto = episodio.abierto
        )
        val monitor = prefs.getBoolean("monitorizacion_activa", false)
        val modeloInstalado = ModelInstaller.modeloInstalado(app)
        val numero = prefs.getString("numero_emergencias", "112") ?: "112"
        val pendientes = buildList {
            if (evaluacion.sanitizacion.requiereConfirmacionEdad) add("Confirma la fecha de nacimiento.")
            if (evaluacion.sanitizacion.requiereConfirmacionAnticoagulantes) add("Confirma si tomas anticoagulantes.")
        }
        val antiguedad = evaluacion.sanitizacion.antiguedadMaxMs?.let(::formatearAntiguedad)
        val eventos = BuzonCentral.listarEventos(app, limite = 100).map { evento ->
            val json = runCatching { JSONObject(evento.json) }.getOrNull()
            val modulo = evento.modulo
            val fecha = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(evento.fechaMs))
            EventoHistorialUi(
                timestampMs = json?.optLong("timestampMs", evento.fechaMs) ?: evento.fechaMs,
                fecha = fecha,
                titulo = tituloEvento(modulo),
                detalle = detalleEvento(modulo, json)
            )
        }
        val tendencias = evaluacion.sanitizacion.tendencias.mapNotNull { (clave, valor) ->
            (valor as? Number)?.let { PuntoTendenciaUi(clave, it.toFloat()) }
        }
        return SemaforoUiState(
            nivel = if (perfil?.onboardingCompleto != true && medidas.isEmpty()) NivelUi.VACIO else nivel,
            motivo = evaluacion.triaje.motivoReglaId,
            cobertura = "${evaluacion.triaje.cobertura} · ${evaluacion.sanitizacion.medidasValidas.size} medidas válidas",
            antiguedad = antiguedad,
            estadoServicio = if (monitor) "Monitorización local activa" else "Sensores detenidos",
            numeroEmergencias = numero,
            recomendacion = recomendacion(nivel),
            rojoAbierto = episodio.abierto,
            rojoAcusado = episodio.acuseMs != null,
            preguntarAnticoagulantes = preguntarAnticoagulantes,
            rojoRecienteHastaMs = episodio.recienteHastaMs,
            eventos = eventos,
            tendencias = tendencias,
            diasConDatos = 0,
            monitorizacionActiva = monitor,
            modeloInstalado = modeloInstalado,
            chatDisponible = false,
            confirmacionesPendientes = pendientes,
            onboardingCompletado = perfil?.onboardingCompleto == true
        )
    }

    fun guardarNumeroEmergencias(numero: String) {
        val limpio = numero.filter { it.isDigit() || it == '+' }.take(18)
        prefs.edit().putString("numero_emergencias", limpio).apply()
    }

    fun guardarMonitorizacionActiva(activa: Boolean) {
        prefs.edit().putBoolean("monitorizacion_activa", activa).apply()
    }

    private fun formatearAntiguedad(ms: Long): String = when {
        ms < 60_000L -> "menos de 1 min"
        ms < 3_600_000L -> "hace ${ms / 60_000L} min"
        ms < 86_400_000L -> "hace ${ms / 3_600_000L} h"
        else -> "hace ${ms / 86_400_000L} días"
    }

    private fun recomendacion(nivel: NivelUi): String = when (nivel) {
        NivelUi.VERDE -> "No se detectaron señales de alerta con los datos disponibles."
        NivelUi.AMARILLO -> "Hay señales que conviene revisar y seguir según las indicaciones del profesional sanitario."
        NivelUi.ROJO -> "Se ha activado una señal de alerta. Contacta con el servicio de emergencias configurado."
        NivelUi.ABSTENCION_MENOR -> "Este sistema no emite un nivel de triaje para menores de 18 años."
        NivelUi.DESACTUALIZADO -> "Los datos necesitan actualizarse antes de una nueva evaluación."
        else -> "No hay datos suficientes para establecer un nivel con seguridad."
    }

    private fun tituloEvento(modulo: String): String = when (modulo) {
        "onboarding" -> "Perfil inicial"
        "medidas_lote" -> "Medición manual"
        "ocr" -> "Lectura OCR confirmada"
        "voz" -> "Análisis de voz"
        "voz_nocturna" -> "Análisis acústico local"
        "vision" -> "Análisis visual local"
        "vision_observacional" -> "Observación visual (no diagnóstica)"
        "episodio_rojo" -> "Episodio ROJO"
        else -> "Evento local"
    }

    private fun detalleEvento(modulo: String, json: JSONObject?): String = when (modulo) {
        "onboarding" -> "Datos iniciales guardados de forma cifrada."
        "ocr" -> "Lectura confirmada por el usuario."
        "voz", "voz_nocturna", "vision" -> "Métricas derivadas guardadas localmente."
        "vision_observacional" -> DetalleVisualHistorial.formatear(
            json?.optString("zona"),
            json?.optJSONObject("evaluacion")?.optString("estado")
        )
        "episodio_rojo" -> "Registro de estado o acuse del episodio."
        else -> "Evento almacenado en el dispositivo."
    }
}
