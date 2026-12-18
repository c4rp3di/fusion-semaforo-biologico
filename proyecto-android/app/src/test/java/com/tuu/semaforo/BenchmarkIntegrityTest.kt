package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkIntegrityTest {
    private fun snapshot(threads: Int = 6, initialized: Boolean = true): String = """
        {
          "available":true,
          "engine_initialized":$initialized,
          "backend_initialized":$initialized,
          "backend_requested":"Vulkan",
          "gpu_layers_requested":99,
          "gpu_layers_offloaded":29,
          "gpu_layers_total_reported":29,
          "vulkan_model_buffer_seen":true,
          "last_generation_backend_initialized":true,
          "chat_template_applied":true,
          "no_think_prefix_added":true,
          "last_generation":{
            "finish_reason":"EOG",
            "last_error":"NONE",
            "generated_tokens":120,
            "effective_threads":$threads,
            "tokens_per_second":1.62
          }
        }
    """.trimIndent()
    @Test fun acepta_snapshot_coherente_con_vulkan_y_hilos_solicitados() {
        val result = BenchmarkIntegrity.validar(snapshot(), 6, 99)
        assertTrue(result.valido)
        assertEquals("OK", result.motivo)
    }
    @Test fun acepta_configuracion_de_ocho_hilos() {
        val result = BenchmarkIntegrity.validar(snapshot(threads = 8), 8, 99)
        assertTrue(result.valido)
        assertEquals("OK", result.motivo)
    }
    @Test fun invalida_hilos_efectivos_distintos_de_los_solicitados() {
        val result = BenchmarkIntegrity.validar(snapshot(threads = 4), 6, 99)
        assertFalse(result.valido)
        assertTrue(result.motivo.contains("HILOS_NO_COINCIDEN"))
    }
    @Test fun invalida_snapshot_capturado_despues_de_liberar_motor() {
        val result = BenchmarkIntegrity.validar(snapshot(initialized = false), 6, 99)
        assertFalse(result.valido)
        assertTrue(result.motivo.contains("MOTOR_NO_ACTIVO_EN_SNAPSHOT"))
    }
    @Test fun invalida_offload_vulkan_incompleto() {
        val invalid = snapshot().replace("\"gpu_layers_offloaded\":29", "\"gpu_layers_offloaded\":28")
        val result = BenchmarkIntegrity.validar(invalid, 6, 99)
        assertFalse(result.valido)
        assertTrue(result.motivo.contains("OFFLOAD_VULKAN_INCOMPLETO"))
    }
}