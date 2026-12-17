package com.tuu.semaforo.medpsy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidadorSalidaTest {

    private val datos = setOf("120", "80", "0.9")

    @Test fun parseo_con_fences_ok() {
        val salida = "Aqui tienes:\n```json\n{\"explicacion\": \"Se recomienda que vigiles las cifras del dia por la tarde, ya que los valores pueden variar y con eso la valoracion del historial es mas fina.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"], \"preguntas_sugeridas\": []}\n```"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertTrue(r.motivo, r.valido)
        assertTrue(r.explicacion!!.startsWith("Se recomienda"))
    }

    @Test fun fallback_por_json_invalido() {
        val r = ValidadorSalida.validar("texto sin json", "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("json_no_encontrado", r.motivo)
    }

    @Test fun think_se_rechaza_antes_de_buscar_el_json_interno() {
        val salida = "<think>We need JSON: {\"explicacion\": string}</think> respuesta truncada"
        val r = ValidadorSalida.validar(salida, "VERDE", datos)
        assertFalse(r.valido)
        assertEquals("think_tag", r.motivo)
    }

    @Test fun json_abierto_sin_cierre_se_clasifica_como_truncado() {
        val salida = "{\"explicacion\":\"No se detectaron señales"
        val r = ValidadorSalida.validar(salida, "VERDE", datos)
        assertFalse(r.valido)
        assertEquals("json_truncado", r.motivo)
    }

    @Test fun fallback_por_explicacion_ausente() {
        val r = ValidadorSalida.validar("{\"recomendaciones\": []}", "VERDE", datos)
        assertFalse(r.valido); assertEquals("explicacion_ausente", r.motivo)
    }

    @Test fun fallback_por_neumonia_en_curb65() {
        val salida = "{\"explicacion\": \"Hay una valoracion que apunta a neumonia y por eso los datos que los medicos ven del cuadro respiratorio son limitados, pero sin diagnostico.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("termino_prohibido:neumonia", r.motivo)
    }

    @Test fun fallback_por_estas_sano_en_verde() {
        val salida = "{\"explicacion\": \"Todo parece indicar que estas sano y con las cifras del dia en su sitio, pero sin diagnostico de ningun tipo por nuestra parte.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "VERDE", datos)
        assertFalse(r.valido); assertTrue(r.motivo!!.startsWith("termino_prohibido"))
    }

    @Test fun fallback_por_color_incorrecto() {
        val salida = "{\"explicacion\": \"El resultado del semaforo esta en verde y los datos del dia son las cifras que ya conoces del historial, sin cambios respecto a lo dicho.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "ROJO", datos)
        assertFalse(r.valido); assertEquals("color_distinto_del_nivel:verde", r.motivo)
    }

    @Test fun fallback_por_dosis() {
        val salida = "{\"explicacion\": \"Seria posible que el profesional sanitario ajuste una dosis con los datos del dia que ya conoces del historial y las cifras previas.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("dosis_o_pauta", r.motivo)
    }

    @Test fun fallback_por_unidades_y_pautas_de_dosis() {
        val unidades = listOf("mg", "ml", "g", "mcg", "ui", "gotas", "comprimidos", "capsulas", "cada 8 horas")
        unidades.forEach { unidad ->
            val salida = "{\"explicacion\": \"La valoración requiere revisión profesional y no constituye una indicación: $unidad.\", \"recomendaciones\": []}"
            val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
            assertFalse("unidad=$unidad", r.valido)
            assertEquals("unidad=$unidad", "dosis_o_pauta", r.motivo)
        }
    }

    @Test fun fallback_por_cifra_no_presente() {
        val salida = "{\"explicacion\": \"El registro de 145 mmHg aparece en las tablas que reviso, pero los datos del dia no lo muestran y sin diagnostico no es una cifra.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertTrue(r.motivo!!.startsWith("cifra_no_presente"))
    }

    @Test fun fallback_por_idioma_no_espanol() {
        val salida = "{\"explicacion\": \"Результат показывает что данные стабильны и это не диагноз медицинский.\", \"recomendaciones\": []}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("idioma_no_espanol", r.motivo)
    }

    @Test fun textos_fijos_verde_exacto() {
        assertEquals(
            "No se detectaron señales de alerta con los datos disponibles. Mantén hábitos saludables y sigue monitorizando.",
            TextosFijos.texto("VERDE"))
    }

    @Test fun textos_fijos_rojo_112() {
        assertTrue(TextosFijos.texto("ROJO").contains("112"))
    }
}
