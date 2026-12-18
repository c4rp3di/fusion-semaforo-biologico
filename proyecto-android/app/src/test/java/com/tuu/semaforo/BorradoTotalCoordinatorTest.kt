package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BorradoTotalCoordinatorTest {

    @Test fun ejecuta_todos_los_pasos_en_orden() {
        val ejecutados = mutableListOf<String>()
        val coordinator = BorradoTotalCoordinator(
            listOf(
                "sensores" to { ejecutados += "sensores"; true },
                "motor" to { ejecutados += "motor"; true },
                "base_datos" to { ejecutados += "base_datos"; true },
                "modelo" to { ejecutados += "modelo"; true },
                "preferencias" to { ejecutados += "preferencias"; true }
            )
        )
        val resultado = coordinator.ejecutar()
        assertTrue(resultado.completado)
        assertTrue(resultado.fallos.isEmpty())
        assertEquals(listOf("sensores", "motor", "base_datos", "modelo", "preferencias"), ejecutados)
    }

    @Test fun un_fallo_no_impide_ejecutar_los_pasos_siguientes() {
        val ejecutados = mutableListOf<String>()
        val coordinator = BorradoTotalCoordinator(
            listOf(
                "base_datos" to { ejecutados += "base_datos"; false },
                "modelo" to { ejecutados += "modelo"; true },
                "preferencias" to { ejecutados += "preferencias"; true }
            )
        )
        val resultado = coordinator.ejecutar()
        assertFalse(resultado.completado)
        assertEquals(listOf("base_datos"), resultado.fallos)
        assertEquals(listOf("base_datos", "modelo", "preferencias"), ejecutados)
    }

    @Test fun una_excepcion_se_registra_como_fallo_y_no_interrumpe() {
        val ejecutados = mutableListOf<String>()
        val coordinator = BorradoTotalCoordinator(
            listOf(
                "clave" to { throw IllegalStateException("no mostrar detalle") },
                "archivos" to { ejecutados += "archivos"; true }
            )
        )
        val resultado = coordinator.ejecutar()
        assertFalse(resultado.completado)
        assertEquals(listOf("clave"), resultado.fallos)
        assertEquals(listOf("archivos"), ejecutados)
    }
}
