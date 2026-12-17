package com.tuu.semaforo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservacionVisualTest {

    private fun caso(
        zona: String = "piel",
        calidad: Double = 0.65
    ) = ObservacionVisual(
        id = "observacion-test",
        zona = zona,
        timestampMs = 1_800_000_000_000L,
        elapsedRealtimeMs = 12_345L,
        bootCount = 7,
        anchoPx = 1920,
        altoPx = 1080,
        calidadEstimada = calidad
    )

    @Test
    fun aceptaLasCuatroZonasDeLaUi() {
        listOf("piel", "una", "ojo", "boca").forEach {
            assertTrue("Zona válida: $it", caso(zona = it).esValida())
        }
    }

    @Test
    fun rechazaZonasDesconocidas() {
        assertFalse(caso(zona = "rostro").esValida())
        assertFalse(caso(zona = "").esValida())
    }

    @Test
    fun calidadFueraDeRangoNoEsValida() {
        assertFalse(caso(calidad = -0.01).esValida())
        assertFalse(caso(calidad = 1.01).esValida())
        assertFalse(caso(calidad = Double.NaN).esValida())
        assertFalse(caso(calidad = Double.POSITIVE_INFINITY).esValida())
    }

    @Test
    fun dimensionesYMarcasTemporalesDebenSerValidas() {
        assertFalse(caso().copy(anchoPx = 0).esValida())
        assertFalse(caso().copy(altoPx = -1).esValida())
        assertFalse(caso().copy(timestampMs = 0L).esValida())
        assertFalse(caso().copy(elapsedRealtimeMs = -1L).esValida())
        assertFalse(caso().copy(bootCount = -1).esValida())
    }

    @Test
    fun ausenciaDeModeloSiempreEsNoEvaluable() {
        assertEquals(ObservacionVisual.ESTADO_NO_EVALUABLE, caso().estadoEvaluacion)
        assertFalse(caso().estadoEvaluacion == "NORMAL")
    }

    @Test
    fun guiaTecnicaDisponibleParaLasCuatroZonas() {
        listOf("piel", "una", "ojo", "boca").forEach { zona ->
            assertTrue(GuiaCapturaVisual.instruccion(zona).isNotBlank())
        }
        assertTrue(GuiaCapturaVisual.instruccion("piel").contains("luz ambiental"))
        assertTrue(GuiaCapturaVisual.instruccion("una").contains("UÑA"))
    }

    @Test
    fun nuncaPermiteLinternaEnOjosNiEnZonasDesconocidas() {
        assertFalse(GuiaCapturaVisual.permiteLinterna("ojo"))
        assertFalse(GuiaCapturaVisual.permiteLinterna("desconocida"))
        assertTrue(GuiaCapturaVisual.permiteLinterna("piel"))
        assertTrue(GuiaCapturaVisual.permiteLinterna("una"))
        assertTrue(GuiaCapturaVisual.permiteLinterna("boca"))
    }

}
