package com.tuu.semaforo.triaje

/**
 * Bloque 4.0, contrato de datos 1.2.0: entrada del motor (onboarding +
 * sensores de los bloques 3/3.5). Todo opcional: la ausencia es U.
 */
data class DatosPaciente(
    // Variables clinicas del Onboarding
    val edad: Int? = null,
    val frecuenciaRespiratoria: Int? = null,
    val spo2: Int? = null,
    val temperatura: Float? = null,
    val nivelConcienciaAcvpu: String? = null, // "Alert" o "CVPU"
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

/** Salida del motor. */
data class ResultadoTriaje(
    val nivelAlerta: String, // VERDE, AMARILLO, ROJO, INDETERMINADO, ABSTENCION_MENOR
    val motivoReglaId: String?,
    val cobertura: String, // COMPLETA, PARCIAL, MINIMA
    val reglasNoEvaluables: List<String>,
    val scoresIndeterminados: List<String>
)
