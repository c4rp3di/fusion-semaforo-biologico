package com.tuu.semaforo

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guard de contrato de la configuración JNI: protege el valor predeterminado
 * que se resuelve en C++ antes de crear llama_context_params.
 *
 * Es una prueba de fuente ejecutable en CI, no sustituye la lectura del
 * snapshot nativo en un dispositivo real.
 */
class NativeThreadDefaultTest {
    @Test fun native_engine_uses_eight_threads_by_default() {
        val source = File("src/main/cpp/engine_jni.cpp").readText()
        assertTrue(
            "initEngine debe resolver el perfil por defecto a ocho hilos",
            source.contains("const int requested_threads = g_bench_threads > 0 ? g_bench_threads : (hw > 0 ? std::min(8, hw) : 8);")
        )
        assertTrue(
            "n_threads del contexto llama debe recibir el mismo valor",
            source.contains("cparams.n_threads       = g_bench_threads > 0 ? g_bench_threads : (hw > 0 ? std::min(8, hw) : 8);")
        )
        assertTrue(
            "n_threads_batch debe seguir la configuración efectiva",
            source.contains("cparams.n_threads_batch = cparams.n_threads;")
        )
    }
}
