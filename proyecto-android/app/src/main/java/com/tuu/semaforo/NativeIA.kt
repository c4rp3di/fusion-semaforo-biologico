package com.tuu.semaforo

// BUNKER: puente unico hacia el motor local (llama.cpp + Vulkan) y el DSP
// de percepcion. Sin permisos de red, sin persistencia de datos crudos.
object NativeIA {
    init {
        System.loadLibrary("engine_jni")
    }

    // Bloque 2: motor de IA local
    external fun initEngine(modelPath: String): Boolean
    external fun generate(prompt: String, maxTokens: Int): String
    external fun freeEngine()

    // Bloque 3, Motor A: DSP de audio (PCM 16-bit mono 16 kHz)
    // Devuelve JSON: {"jitter":..,"shimmer":..,"hnr":..,"rms":..}
    external fun analizarAudio(audioBuffer: ShortArray): String

    // Bloque 3, Motor B: vision pasiva (senales por frame de CameraX)
    // Devuelve JSON: {"perclos":..,"tension":..,"vfc":..}
    external fun analizarVision(meanGreen: FloatArray, darkRatio: FloatArray, timestamps: FloatArray, n: Int): String
}
    // Bloque 3.5, modulo 3.2: Oido Clinico (espectrograma de Mel + v0)
    // Devuelve JSON: {"modulo":"audio_clinico","tipo":"tos|deglucion",
    //                 "clasificacion":..,"probabilidad":..}
    external fun analizarAudioClinico(audioBuffer: ShortArray, tipo: Int): String
}
