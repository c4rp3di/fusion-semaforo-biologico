package com.tuu.semaforo.triaje

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bloque 4.0: pruebas dummy de la logica Tri (Kleene). Los 15 casos
 * clinicos reales se inyectan cuando lleguen los JSON finales.
 */
class TriajeEngineTest {

    @Test
    fun null_mayor_que_5_es_U() {
        assertEquals(Tri.U, mayorQue(null, 5.0))
    }

    @Test
    fun diez_mayor_que_5_es_T() {
        assertEquals(Tri.T, mayorQue(10.0, 5.0))
    }

    @Test
    fun tres_mayor_que_5_es_F() {
        assertEquals(Tri.F, mayorQue(3.0, 5.0))
    }

    @Test
    fun kleene_and() {
        assertEquals(Tri.T, Tri.T and Tri.T)
        assertEquals(Tri.F, Tri.T and Tri.F)
        assertEquals(Tri.U, Tri.T and Tri.U)
        assertEquals(Tri.F, Tri.U and Tri.F)
    }

    @Test
    fun kleene_not() {
        assertEquals(Tri.F, Tri.T.not())
        assertEquals(Tri.T, Tri.F.not())
        assertEquals(Tri.U, Tri.U.not())
    }
}
