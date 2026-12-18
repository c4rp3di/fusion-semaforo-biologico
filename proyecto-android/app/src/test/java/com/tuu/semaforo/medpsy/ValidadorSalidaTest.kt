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
        val r = ValidadorSalida.validar("{\"recomendaciones\": [\"Consulta con un profesional sanitario\"]}", "VERDE", datos)
        assertFalse(r.valido); assertEquals("explicacion_ausente", r.motivo)
    }

    @Test fun fallback_por_neumonia_en_curb65() {
        val salida = "{\"explicacion\": \"Hay una valoracion que apunta a neumonia y por eso los datos que los medicos ven del cuadro respiratorio son limitados, pero sin diagnostico.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("termino_prohibido:neumonia", r.motivo)
    }

    @Test fun fallback_por_estas_sano_en_verde() {
        val salida = "{\"explicacion\": \"Todo parece indicar que estas sano y con las cifras del dia en su sitio, pero sin diagnostico de ningun tipo por nuestra parte.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "VERDE", datos)
        assertFalse(r.valido); assertEquals("texto_verde_no_oficial", r.motivo)
    }

    @Test fun fallback_por_color_incorrecto() {
        val salida = "{\"explicacion\": \"El resultado del semaforo esta en verde y los datos del dia son las cifras que ya conoces del historial, sin cambios respecto a lo dicho.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "ROJO", datos)
        assertFalse(r.valido); assertEquals("color_distinto_del_nivel:verde", r.motivo)
    }

    @Test fun fallback_por_dosis() {
        val salida = "{\"explicacion\": \"Seria posible que el profesional sanitario ajuste una dosis con los datos del dia que ya conoces del historial y las cifras previas.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("dosis_o_pauta", r.motivo)
    }

    @Test fun fallback_por_unidades_y_pautas_de_dosis() {
        val unidades = listOf("mg", "ml", "g", "mcg", "ui", "gotas", "comprimidos", "capsulas", "cada 8 horas")
        unidades.forEach { unidad ->
            val salida = "{\"explicacion\": \"La valoración requiere revisión profesional y no constituye una indicación: $unidad.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
            val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
            assertFalse("unidad=$unidad", r.valido)
            assertEquals("unidad=$unidad", "dosis_o_pauta", r.motivo)
        }
    }

    @Test fun fallback_por_cifra_no_presente() {
        val salida = "{\"explicacion\": \"El registro de 145 mmHg aparece en las tablas que reviso, pero los datos del dia no lo muestran y sin diagnostico no es una cifra.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertTrue(r.motivo!!.startsWith("cifra_no_presente"))
    }

    @Test fun fallback_por_idioma_no_espanol() {
        val salida = "{\"explicacion\": \"Результат показывает что данные стабильны и это не диагноз медицинский.\", \"recomendaciones\": [\"Consulta con un profesional sanitario\"]}"
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido); assertEquals("idioma_no_espanol", r.motivo)
    }

    @Test fun textos_fijos_verde_exacto() {
        assertEquals(
            "No se detectaron señales de alerta con los datos disponibles. Mantén hábitos saludables y sigue monitorizando.",
            TextosFijos.texto("VERDE"))
    }


    @Test fun json_malformado_se_rechaza_aunque_tenga_campos_aparentes() {
        val salida = """{"explicacion": "Se recomienda que revises los datos diarios con calma.", "recomendaciones" ["Consulta con un profesional"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("json_invalido", r.motivo)
    }

    @Test fun rechaza_comas_finales_y_acepta_prosa_externa() {
        val conComa = """{"explicacion":"Se recomienda que revises los datos del día con calma.","recomendaciones":["Consulta con un profesional sanitario",]}"""
        val conProsaFinal = """{"explicacion":"Se recomienda que revises los datos del día con calma.","recomendaciones":["Consulta con un profesional sanitario"]} Gracias por revisar."""
        assertEquals("json_invalido", ValidadorSalida.validar(conComa, "AMARILLO", datos).motivo)
        assertTrue(ValidadorSalida.validar(conProsaFinal, "AMARILLO", datos).valido)
    }

    @Test fun recomendaciones_son_obligatorias_pero_pueden_estar_vacias() {
        val ausentes = """{"explicacion": "Se recomienda que revises los datos del día con calma."}"""
        val a = ValidadorSalida.validar(ausentes, "AMARILLO", datos)
        assertFalse(a.valido)
        assertEquals("recomendaciones_ausentes_o_invalidas", a.motivo)

        val vacias = """{"explicacion": "Se recomienda que revises los datos del día con calma.", "recomendaciones": []}"""
        val v = ValidadorSalida.validar(vacias, "AMARILLO", datos)
        assertTrue(v.motivo, v.valido)
        assertTrue(v.recomendaciones.isEmpty())
    }

    @Test fun recomendaciones_deben_ser_un_array_de_cadenas() {
        val salida = """{"explicacion": "Se recomienda que revises los datos del día con calma.", "recomendaciones": [12]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("recomendaciones_ausentes_o_invalidas", r.motivo)
    }

    @Test fun limita_recomendaciones_a_cinco() {
        val salida = """{"explicacion":"Se recomienda que revises los datos del día con calma.","recomendaciones":["Consulta profesional","Revisa el registro","Anota cambios","Mantén seguimiento","Pide ayuda","Actualiza datos"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("demasiadas_recomendaciones", r.motivo)
    }

    @Test fun limita_explicacion_a_500_caracteres() {
        val larga = "Los datos que has registrado permiten revisar la evolución con calma. " + "x".repeat(470)
        val salida = """{"explicacion": "${larga}", "recomendaciones": ["Consulta con un profesional sanitario"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("demasiado_largo", r.motivo)
    }

    @Test fun limita_explicacion_a_cuatro_frases() {
        val salida = """{"explicacion": "Revisa los datos del día. Mantén un registro. Consulta si empeoras. Comparte las mediciones. Pide ayuda si aparecen dudas.", "recomendaciones": ["Consulta con un profesional sanitario"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("demasiadas_frases", r.motivo)
    }

    @Test fun valida_cifras_y_terminos_tambien_en_preguntas_sugeridas() {
        val salida = """{"explicacion": "Se recomienda que revises los datos del día y mantengas un registro estable.", "recomendaciones": ["Consulta con un profesional sanitario"], "preguntas_sugeridas": ["¿Debo tomar 30 mg?"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("dosis_o_pauta", r.motivo)
    }

    @Test fun decimal_respaldo_se_compara_sin_perder_el_punto() {
        val salida = """{"explicacion":"El indice 0.9 figura en los datos y conviene revisar el contexto con un profesional por si cambia.","recomendaciones":[]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertTrue(r.motivo, r.valido)
    }

    @Test fun cifras_y_prohibiciones_se_validan_tambien_en_preguntas() {
        val salida = """{"explicacion":"Se recomienda que revises los datos del día y mantengas un registro estable.","recomendaciones":[],"preguntas_sugeridas":["¿Debo tomar 30 mg?"]}"""
        val r = ValidadorSalida.validar(salida, "AMARILLO", datos)
        assertFalse(r.valido)
        assertEquals("dosis_o_pauta", r.motivo)
    }

    @Test fun verde_exige_el_literal_oficial() {
        val ok = """{"explicacion":"No se detectaron señales de alerta con los datos disponibles.","recomendaciones":[]}"""
        assertTrue(ValidadorSalida.validar(ok, "VERDE", datos).valido)
        val mal = """{"explicacion":"Todo parece estar bien con los datos disponibles.","recomendaciones":[]}"""
        assertEquals("texto_verde_no_oficial", ValidadorSalida.validar(mal, "VERDE", datos).motivo)
    }

    @Test fun textos_fijos_cubren_todos_los_niveles() {
        assertEquals(TextosFijos.ROJO, TextosFijos.texto("ROJO"))
        assertEquals(TextosFijos.AMARILLO, TextosFijos.texto("AMARILLO"))
        assertEquals(TextosFijos.VERDE, TextosFijos.texto("VERDE"))
        assertEquals(TextosFijos.INDETERMINADO, TextosFijos.texto("INDETERMINADO"))
        assertEquals(TextosFijos.ABSTENCION_MENOR, TextosFijos.texto("ABSTENCION_MENOR"))
        assertEquals(TextosFijos.INDETERMINADO, TextosFijos.texto("DESCONOCIDO"))
    }

    @Test fun textos_fijos_rojo_112() {
        assertTrue(TextosFijos.texto("ROJO").contains("112"))
    }
}
