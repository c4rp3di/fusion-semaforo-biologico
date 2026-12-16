# logica_correlacion.md: Reglas cruzadas entre sensores

**Proyecto:** Semáforo Biológico · **Versión:** 1.2.4-final · **Contrato de datos:** 1.3.0 · **Fecha:** 2026-12-15
**Destino:** Vibe (Kotlin). **La IA no decide:** estas reglas las evalúa el motor determinista. MedPsy solo explica el resultado ya decidido.

**Estado de revisión:** aprobado por el arquitecto (v1.2.4-final, alineado con el contrato 1.3.0; sin cambios de lógica respecto a v1.0.0-final). **Revisión clínica profesional: PENDIENTE.** No es un dispositivo médico.

## 0. Leyenda de verificación

| Código | Significado |
|---|---|
| V1 | Leído en una fuente consultada |
| V2 | Conocimiento publicado citado de memoria, fuente primaria no recuperada |
| V3 | Definido o aprobado por el arquitecto (incluye propuestas de Claude aprobadas) |
| V4 | Propuesta de Claude pendiente de aprobación |

Los umbrales de sensor (jitter, shimmer, VFC) vienen del Contrato de Datos del arquitecto (V3). **Ninguna regla de este archivo tiene respaldo clínico externo verificado de su combinación.**

## 1. Convenciones

1. **Unknown no es normal.** Las condiciones se evalúan en lógica de tres valores (`Tri = T, F, U`, ver `triaje_rules.json > convenciones > logica_tres_valores`). Una regla se dispara solo si su condición es `T`. Si es `U` es `NO_EVALUABLE`: no se dispara y se anota en `reglas_no_evaluables`.
2. **Agregación.** `nivel_alerta_final` sigue `triaje_rules.json > salida_motor > regla_nivel_final`. Una correlación nunca baja un nivel y nunca anula el Safety Gate.
3. **Mapeo de nombres.** Usar siempre los nombres exactos del contrato:

| Alias del encargo | Variable del contrato |
|---|---|
| `vfc_pulso` | `vision_vfc` |
| `horas_sueno` | `sueno_horas` |
| `piel_riesgo` | `piel_riesgo_maligno` |

4. **Constante de configuración:** `UMBRAL_CALIDAD_FOTO = 0.70` (Float). Definida por el arquitecto como consenso técnico de visión artificial (V3).

5. **Estado de las correlaciones (decisión de diseño, V3).** COR-001, COR-002, COR-003 y COR-005: decisión de diseño del arquitecto. Ninguna combinación tiene validación clínica externa verificada. Pendientes de revisión clínica profesional (ver `items_pendientes_clinica` en `triaje_rules.json`). COR-006 (ictericia) no es una combinación y no tiene umbral.

6. **Variables saneadas (contrato 1.3.0).** Las correlaciones reciben las variables ya saneadas (ver `triaje_rules.json > contrato_datos_v1_3_0`). `SENSOR_MOVIL` está permitido en las correlaciones y en las tendencias. Una variable caducada o de procedencia no permitida llega como `null`: la regla queda `NO_EVALUABLE`. Es una consecuencia del sanitizador, no un cambio de lógica. `ocr_colesterol` y `ble_peso` (`trend_only`) nunca entran en una correlación.

## 2. Reglas activas

### COR-001. Fatiga severa

```kotlin
SI vision_vfc != null && sueno_horas != null
   && vision_vfc < 50 && sueno_horas < 6
ENTONCES nivel_alerta = AMARILLO, etiqueta = "Fatiga severa"
```

- **Variables:** `vision_vfc` (Float, ms), `sueno_horas` (Float, h).
- **Fuente:** `vision_vfc < 50` (estrés) y `sueno_horas < 6`: Contrato de Datos (V3).
- **Contexto (V2):** el consenso AASM/SRS (Watson et al., 2015) recomienda 7 h o más de sueño en adultos. La VFC (SDNN) < 50 ms se cita como baja en la literatura, pero depende de ventana, edad y método.
- **Nota:** `vision_vfc` es una estimación por cámara (rPPG) no validada para reposo clínico. Para la explicación se sugiere "Indicios de fatiga". `vision_perclos` (contrato: fatiga severa > 0.40) no se usa.

### COR-002. Estrés cardiovascular

```kotlin
SI tension_sistolica != null && voz_jitter != null
   && tension_sistolica > 140 && voz_jitter > 3.0
ENTONCES nivel_alerta = AMARILLO, etiqueta = "Estrés cardiovascular"
```

- **Variables:** `tension_sistolica` (Int, mmHg), `voz_jitter` (Float, %).
- **Fuente:** PAS ≥ 140 es hipertensión de etapa 2 en la tabla de signos vitales de adulto (V1, fuente F8). `voz_jitter > 3.0`: Contrato de Datos (V3). La combinación y el nivel: arquitecto (V3).
- **Resolución:** el nivel pasa de ROJO a **AMARILLO** (recomendación de Claude aceptada por el arquitecto).
- **Notas:** el ROJO por PAS > 180 o PAD > 120 ya lo cubren SG-001 y SG-002. El jitter es inespecífico (tos, ronquera, ruido). La explicación no debe hablar de "emergencia".

### COR-003. Irritación respiratoria

```kotlin
SI tos_tipo != null && voz_shimmer != null
   && tos_tipo == "seca" && voz_shimmer > 5.0
ENTONCES nivel_alerta = AMARILLO, etiqueta = "Irritación respiratoria"
```

- **Variables:** `tos_tipo` (String: `"seca"` o `"humeda"`), `voz_shimmer` (Float, %).
- **Fuente:** arquitecto (V3). `voz_shimmer > 5.0`: umbral de inflamación/fatiga del contrato.
- **Nota:** no hay fuente clínica que combine estos marcadores. La etiqueta no es un diagnóstico; la explicación debe evitar términos como "infección".

### COR-005. Lesión cutánea a valorar (antes COR-P01)

```kotlin
SI piel_riesgo_maligno != null && piel_calidad_foto != null
   && piel_calidad_foto >= UMBRAL_CALIDAD_FOTO      // 0.70
   && piel_riesgo_maligno > 0.7
ENTONCES nivel_alerta = AMARILLO, etiqueta = "Lesión cutánea a valorar por dermatología"
```

- **Variables:** `piel_riesgo_maligno` (Float, 0.0 a 1.0), `piel_calidad_foto` (Float, 0.0 a 1.0).
- **Fuente:** activada como regla oficial por el arquitecto. `UMBRAL_CALIDAD_FOTO = 0.70` y `piel_riesgo_maligno > 0.7`: V3.
- **Independiente de la VFC y de cualquier otro sensor.**
- **Foto de baja calidad:** SI `piel_calidad_foto != null && piel_calidad_foto < UMBRAL_CALIDAD_FOTO` ENTONCES la regla es `NO_EVALUABLE` y el motor devuelve `accion_ui = "REPETIR_FOTO"`. **No** se interpreta como riesgo bajo.
- **Nota:** si la foto es de baja calidad y `piel_riesgo_maligno > 0.7`, el motor no sube de nivel pero debe indicarlo en `reglas_no_evaluables` con el motivo `"foto_baja_calidad_riesgo_alto_no_descartado"`. El valor 0.70 no tiene fuente externa verificada.

### COR-006. Ictericia ocular (antes COR-P02)

```kotlin
SI ojos_ictericia != null && ojos_ictericia == true
ENTONCES nivel_alerta = AMARILLO, etiqueta = "Posible ictericia a valorar"
```

- **Variables:** `ojos_ictericia` (Boolean).
- **Fuente:** activada como regla oficial por el arquitecto (V3). No se leyó ninguna fuente que defina umbral.
- **Notas:** `ojos_ictericia == false` solo significa "no detectada", no descarta ictericia. La explicación debe recomendar valoración médica y no atribuir causa.

## 3. Salida requerida por regla

```text
{ id, evaluada: Boolean, disparada: Boolean, nivel_alerta,
  etiqueta, variables_usadas: Map<String, valor>,
  accion_ui: String? }
```

El conjunto devuelve además `reglas_no_evaluables: List<{id, motivo}>`.

## 4. Pruebas mínimas sugeridas para Vibe

| Caso | Entrada | Resultado esperado |
|---|---|---|
| COR-001 dispara | `vision_vfc=45`, `sueno_horas=5.0` | AMARILLO |
| COR-001 sin dato | `vision_vfc=45`, `sueno_horas=null` | NO_EVALUABLE |
| COR-002 dispara | `tension_sistolica=150`, `voz_jitter=3.5` | AMARILLO (no ROJO) |
| COR-002 límite | `tension_sistolica=140`, `voz_jitter=3.5` | No dispara |
| COR-003 dispara | `tos_tipo="seca"`, `voz_shimmer=5.5` | AMARILLO |
| COR-005 dispara | `piel_riesgo_maligno=0.8`, `piel_calidad_foto=0.9` | AMARILLO |
| COR-005 límite de calidad | `piel_riesgo_maligno=0.8`, `piel_calidad_foto=0.70` | AMARILLO |
| COR-005 baja calidad | `piel_riesgo_maligno=0.8`, `piel_calidad_foto=0.5` | NO_EVALUABLE, `REPETIR_FOTO` |
| COR-006 dispara | `ojos_ictericia=true` | AMARILLO |
| COR-006 false | `ojos_ictericia=false` | No dispara |

## 5. Cambios

- v1.2.4-final: alineado con triaje_rules.json v1.2.4-final (IV-11 a V3 y forma del registro del episodio ROJO). Sin cambios de lógica ni de umbrales.

- v1.2.3-final: alineado con triaje_rules.json v1.2.3-final (IV-10 a V3 y campo `cerradoPor` del episodio ROJO). Sin cambios de lógica ni de umbrales.

- v1.2.2-final: alineado con triaje_rules.json v1.2.2-final (`SG-014-bis` pasa de V4 a V3). Sin cambios de lógica ni de umbrales.

- v1.2.1-final: alineado con triaje_rules.json v1.2.1-final (SG-014-bis y sección 7 actualizada). Sin cambios de lógica ni de umbrales.

- v1.2.0-final: alineado con el contrato 1.3.0 (versión y contrato de datos). Añadidos la convención 1.6 y la sección 7. Sin cambios de lógica ni de umbrales.

- v1.1.2-final: `[REVISAR]` sustituidos por la nota de decisión de diseño (V3) del punto 1.5. Sin cambios de lógica ni de umbrales.

### Respecto al borrador (v1.0.0-final)

- COR-002: nivel ROJO → AMARILLO.
- Regla de piel dependiente de la VFC: **eliminada por completo** por producir un falso negativo peligroso. El identificador COR-004 **no se reutiliza**.
- COR-P01 → COR-005 y COR-P02 → COR-006, ambas oficiales.

## 6. Límites del documento

- No se localizaron `open-nursing-core-ig` ni `TriageGuard` (versión Python). Ninguna regla de este archivo depende de ellos.
- No se leyó el código fuente de MedOrqis ni de bounded-calcs; solo documentación pública.
- Estas reglas no sustituyen la valoración de un profesional sanitario.

## 7. Pendientes de revisión clínica

**Referencia canónica:** `triaje_rules.json > meta > estado_revision > items_pendientes_clinica` (v1.2.0-final). Todos sus items aplican también a este archivo.

**Añadidos locales:**

- COR-001, COR-002, COR-003 y COR-005: umbrales y combinaciones de diseño del arquitecto (V3), sin validación clínica externa.
- `UMBRAL_CALIDAD_FOTO = 0.70` (V3).
- Las variables de sensor caducan según los TTL del contrato 1.3.0 (6 h, 24 h, 7 d, 30 d). Una variable caducada deja la regla en `NO_EVALUABLE` (V3, consecuencia del sanitizador).
- `SG-014-bis` (sangrado activo sin estado de anticoagulación confirmado) es una regla del Safety Gate: ROJO inmediato. Ninguna correlación puede anularla ni bajarla (convención 1.2). V3 `[REVISAR]` clínico.
