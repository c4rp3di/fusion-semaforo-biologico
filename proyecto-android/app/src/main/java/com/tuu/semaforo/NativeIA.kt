package com.tuu.semaforo

// BUNKER: puente unico hacia el motor local (llama.cpp + Vulkan).
// Sin permisos, sin red: el modelo se lee del almacen del equipo.
object NativeIA {
    init {
        System.loadLibrary("engine_jni")
    }

    external fun initEngine(modelPath: String): Boolean
    external fun generate(prompt: String, maxTokens: Int): String
    external fun freeEngine()
}
