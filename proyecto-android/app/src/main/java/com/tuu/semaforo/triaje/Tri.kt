package com.tuu.semaforo.triaje

/**
 * Bloque 4.0: logica de tres valores de Kleene.
 * T = verdadero, F = falso, U = indeterminado (variable ausente o fuera de
 * rango fisiologico). Regla de oro del motor: si una variable es null, el
 * resultado de su regla es U, jamas falso.
 */
enum class Tri {
    T, F, U;

    infix fun and(o: Tri): Tri =
        if (this == F || o == F) F else if (this == T && o == T) T else U

    infix fun or(o: Tri): Tri =
        if (this == T || o == T) T else if (this == F && o == F) F else U

    fun not(): Tri = when (this) {
        T -> F
        F -> T
        U -> U
    }

    companion object {
        fun of(b: Boolean?): Tri = if (b == null) U else if (b) T else F
    }
}

/** Comparadores tri-valued: null -> U. */
fun mayorIgualQue(valor: Double?, limite: Double): Tri =
    if (valor == null) Tri.U else if (valor >= limite) Tri.T else Tri.F

fun menorIgualQue(valor: Double?, limite: Double): Tri =
    if (valor == null) Tri.U else if (valor <= limite) Tri.T else Tri.F

fun mayorQue(valor: Double?, limite: Double): Tri =
    if (valor == null) Tri.U else if (valor > limite) Tri.T else Tri.F

fun menorQue(valor: Double?, limite: Double): Tri =
    if (valor == null) Tri.U else if (valor < limite) Tri.T else Tri.F

fun entreIncluido(valor: Double?, min: Double, max: Double): Tri =
    if (valor == null) Tri.U else if (valor in min..max) Tri.T else Tri.F
