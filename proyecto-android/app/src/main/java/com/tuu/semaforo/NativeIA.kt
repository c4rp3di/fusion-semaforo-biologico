package com.tuu.semaforo

// BUNKER: puente unico hacia el motor local (llama.cpp + Vulkan) y el DSP
// de percepcion. Sin permisos de red, sin persistencia de datos crudos.
object NativeIA {
    // Bloqueo de sesión completa: configuración, carga, inferencia, snapshot y liberación.
    internal val engineSessionLock = Any()

    @Volatile private var libraryLoaded = false
    @Volatile private var libraryError: String? = null
    init {
        try {
            System.loadLibrary("engine_jni")
            libraryLoaded = true
            DiagnosticEventLog.record("INFO", "native", "library_loaded")
        } catch (t: Throwable) {
            libraryError = t.javaClass.simpleName
            DiagnosticEventLog.record("ERROR", "native", "library_load_failed", libraryError ?: "unknown")
        }
    }
    fun bibliotecaCargada(): Boolean = libraryLoaded
    fun diagnosticoNativo(): String {
        if (!libraryLoaded) return """{"available":false,"error":"${libraryError ?: "UNAVAILABLE"}"}"""
        return try { nativeDiagnostics() } catch (t: Throwable) {
            DiagnosticEventLog.record("ERROR", "native", "diagnostic_snapshot_failed", t.javaClass.simpleName)
            """{"available":false,"error":"NATIVE_DIAGNOSTICS_FAILED"}"""
        }
    }
    private external fun nativeDiagnostics(): String
    external fun configureBenchmark(gpuLayers: Int, threads: Int, contextSize: Int, disableF16: Boolean)

    // Bloque 2: motor de IA local
    external fun initEngine(modelPath: String): Boolean
    // Formatea system/user con la plantilla ChatML del GGUF vía llama.cpp y
    // aplica el prefijo oficial Qwen3 de thinking desactivado.
    external fun formatQwen3NoThinkingPrompt(systemPrompt: String, userMessage: String): String
    external fun generate(prompt: String, maxTokens: Int): String
    external fun cancelGeneration()
    external fun resetGenerationCancellation()
    external fun freeEngine()

    // Bloque 3, Motor A: DSP de audio (PCM 16-bit mono 16 kHz)
    // Devuelve JSON: {"jitter":..,"shimmer":..,"hnr":..,"rms":..}
    external fun analizarAudio(audioBuffer: ShortArray): String

    // Bloque 3, Motor B: vision pasiva (senales por frame de CameraX)
    // Devuelve JSON: {"perclos":..,"tension":..,"vfc":..}
    external fun analizarVision(meanGreen: FloatArray, darkRatio: FloatArray, timestamps: FloatArray, n: Int): String

    // Bloque 3.5, modulo 3.2: Oido Clinico (espectrograma de Mel + v0)
    // Devuelve JSON: {"modulo":"audio_clinico","tipo":"tos|deglucion",
    //                 "clasificacion":..,"probabilidad":..}
    external fun analizarAudioClinico(audioBuffer: ShortArray, tipo: Int): String
}
