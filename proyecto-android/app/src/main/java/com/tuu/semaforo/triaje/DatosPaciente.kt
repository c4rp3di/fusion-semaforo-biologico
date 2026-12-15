package com.tuu.semaforo.triaje

/**
 * Bloque 4.0/4.1, contrato de datos 1.2.0: entrada del motor (onboarding +
 * sensores de los bloques 3/3.5). Todo opcional: la ausencia es U.
 */
data class DatosPaciente(
    // Variables clinicas del Onboarding
    val edad: Int? = null,
    val frecuenciaRespiratoria: Int? = null,
    val spo2: Int? = null,
    val temperatura: Float? = null,
    val nivelConcienciaAcvpu: String? = null, // "Alert" o "CVPU"; otro valor -> null
    val oxigenoSuplementario: Boolean? = null,

    // Sintomas (Red Flags)
    val sintomaDolorToracico: Boolean? = null,
    val sintomaAsimetriaFacial: Boolean? = null,
    val sintomaDebilidadBrazo: Boolean? = null,
    val sintomaDificultadHabla: Boolean? = null,
    val sintomaInfeccionSospechada: Boolean? = null,
    val tomaAnticoagulantes: Boolean? = null,
    val sintomaSangradoActivo: Boolean? = null,
    val sintomaReaccionAlergicaGrave: Boolean? = null,

    // Sensores (bloques 3 / 3.5)
    val tensionSistolica: Int? = null,
    val tensionDiastolica: Int? = null,
    val ocrPulso: Int? = null,
    val ocrGlucosa: Int? = null,
    val visionVfc: Float? = null,
    val suenoHoras: Float? = null,
    val vozJitter: Float? = null,
    val vozShimmer: Float? = null,
    val tosTipo: String? = null,
    val pielRiesgoMaligno: Float? = null,
    val pielCalidadFoto: Float? = null,
    val ojosIctericia: Boolean? = null
)

/** Salida del motor (campos obligatorios de salida_motor + addendum 4.1). */
data class ResultadoTriaje(
    val nivelAlerta: String, // VERDE, AMARILLO, ROJO, INDETERMINADO, ABSTENCION_MENOR
    val motivoReglaId: String?,
    val cobertura: String, // COMPLETA, PARCIAL, MINIMA
    val reglasNoEvaluables: List<String>,
    val scoresIndeterminados: List<String>,
    val variablesFaltantes: List<String> = emptyList(),
    val correlaciones: List<CorrelacionResultado> = emptyList(),
    val correlacionesNoEvaluables: List<CorrelacionNoEvaluable> = emptyList(),
    val detallesExplicativos: Map<String, String> = emptyMap()
)

/** Salida por regla COR (addendum 4.1, seccion 3). */
data class CorrelacionResultado(
    val id: String,
    val evaluada: Boolean,
    val disparada: Boolean,
    val nivelAlerta: String?,
    val etiqueta: String?,
    val variablesUsadas: Map<String, String>,
    val accionUi: String? = null
)

data class CorrelacionNoEvaluable(val id: String, val motivo: String)
