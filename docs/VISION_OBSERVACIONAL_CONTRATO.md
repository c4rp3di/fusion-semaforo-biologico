# Contrato de observación visual — 1.0.0

**Estado:** contrato técnico observacional, no clínico.  
**Ámbito:** fotografías capturadas expresamente por el usuario para piel, uñas, ojos o boca.  
**Implementación:** `ObservacionVisual.kt` y `VisionObservacional.kt`.  
**Persistencia:** evento cifrado en `BuzonCentral`; no se persiste la fotografía.

## 1. Propósito y límites

Este contrato registra que se realizó una captura y conserva metadatos técnicos mínimos para poder auditarla. No interpreta síntomas, no identifica lesiones, no estima malignidad, no descarta enfermedad y no decide el nivel del Semáforo.

El resultado de la versión actual es siempre `NO_EVALUABLE`, porque no existe un modelo clínico visual específico, incluido y validado para cada zona. Una lista `hallazgos=[]` o `observaciones=[]` **no significa que la zona esté normal ni que no existan lesiones**.

## 2. Separación respecto al contrato clínico 1.3.0

- La procedencia de este evento es `CAMARA`; no se convierte en `SENSOR_MOVIL`, `MANUAL` ni otra procedencia clínica.
- `CAMARA` no se añade al enum `Procedencia` ni al catálogo `CatalogoMedidas`.
- El evento se almacena como `modulo=vision_observacional` en el buzón cifrado.
- `MedidasRepository` lo ignora expresamente al reconstruir medidas. No genera `piel_riesgo_maligno`, `piel_calidad_foto`, `unas_palidez` ni `ojos_ictericia`.
- No llega a `Sanitizador`, `SafetyGate`, `Scores` ni `Correlations`; por tanto, no altera nivel, cobertura, scores o correlaciones.
- El canal antiguo `modulo=vision` (métricas rPPG/visión pasiva) es independiente y conserva las reglas del contrato 1.3.0. Este contrato no cambia ni amplía ese canal.

Cualquier futura integración clínica requerirá una nueva decisión normativa versionada, procedencia específica, catálogo y TTL, sanitización, trazabilidad, pruebas y revisión clínica profesional. No se debe reutilizar la calidad heurística como `piel_calidad_foto`.

## 3. Esquema del evento

Campos obligatorios:

| Campo | Tipo | Regla |
|---|---|---|
| `modulo` | string | Siempre `vision_observacional`. |
| `tipoEvento` | string | Siempre `OBSERVACION_VISUAL`. |
| `versionContrato` | string | `1.0.0`. |
| `id` | UUID/string | Identificador local único del evento. |
| `timestampMs` | long | Wall clock de la captura, UTC epoch ms. |
| `elapsedRealtimeMs` | long | Reloj monotónico del mismo dispositivo. |
| `bootCount` | int/null | Contador del arranque; null si Android no lo expone. |
| `procedencia` | string | Siempre `CAMARA`. |
| `zona` | string | `piel`, `una`, `ojo` o `boca`. |
| `captura.anchoPx/altoPx` | int | Dimensiones del Bitmap analizado. |
| `captura.calidad` | object | Estimación experimental marcada como no calibrada y sin gate. |
| `evaluacion.estado` | string | Siempre `NO_EVALUABLE` en 1.0.0. |
| `evaluacion.motivo` | string | `SIN_MODELO_CLINICO_VALIDADO`. |
| `evaluacion.modelo` | null | No existe modelo activo para esta versión. |
| `evaluacion.hallazgos` | array | Vacío; no equivale a resultado normal. |
| `retencion.imagenPersistida` | boolean | Siempre false. |
| `retencion.metadatosPersistidos` | boolean | true si BuzonCentral confirma la inserción. |

Ejemplo abreviado:

```json
{
  "modulo": "vision_observacional",
  "tipoEvento": "OBSERVACION_VISUAL",
  "versionContrato": "1.0.0",
  "id": "uuid-local",
  "timestampMs": 1800000000000,
  "elapsedRealtimeMs": 123456,
  "bootCount": 7,
  "procedencia": "CAMARA",
  "zona": "piel",
  "captura": {
    "anchoPx": 1920,
    "altoPx": 1080,
    "calidad": {
      "valorEstimado": 0.65,
      "escala": "0..1",
      "metodo": "LAPLACIANO_LUMINANCIA_EXPERIMENTAL_V1",
      "estado": "NO_CALIBRADA",
      "gateActivo": false,
      "aptaParaEvaluacion": null
    }
  },
  "evaluacion": {
    "estado": "NO_EVALUABLE",
    "motivo": "SIN_MODELO_CLINICO_VALIDADO",
    "modelo": null,
    "hallazgos": []
  },
  "retencion": {
    "imagenPersistida": false,
    "metadatosPersistidos": true,
    "cifrado": "SQLCIPHER"
  }
}
```

## 4. Calidad de captura

La puntuación actual combina una estimación de nitidez por Laplaciano y una estimación de iluminación sobre una imagen reducida a 64×64. Se conserva solo como dato técnico experimental.

- No está calibrada por zona, dispositivo, distancia, tono de piel, óptica ni condiciones de luz.
- No existe umbral de aprobación/rechazo.
- `gateActivo=false` y `aptaParaEvaluacion=null` son deliberados.
- No se convierte a porcentaje de probabilidad ni a medida clínica.
- No se debe mostrar como calidad diagnóstica ni usar para afirmar que una foto permite descartar enfermedad.

## 5. Guía técnica de captura por zona

La pantalla ofrece indicaciones de encuadre para reducir errores de uso, no para certificar calidad clínica:

- **Piel:** iluminación ambiental difusa, evitar reflejos/filtros/zoom digital y mantener la cámara estable.
- **Uña:** encuadrar la uña completa y piel circundante; esmalte o uñas artificiales pueden ocultar el aspecto natural. No se exige retirarlos.
- **Ojo:** usar luz ambiental indirecta y cómoda. La linterna queda deshabilitada para esta zona y el controlador rechaza igualmente su activación. No dirigir luz intensa al ojo.
- **Boca:** luz ambiental; abrir solo hasta donde resulte cómodo; no introducir objetos ni tocar la zona para obtener la imagen.

Estas indicaciones no diagnostican, no puntúan la zona y no convierten una captura en evaluable. La guía no actúa como gate de aceptación. Durante la captura y persistencia el botón se deshabilita para evitar dobles registros; tras guardar, la pantalla informa de `NO_EVALUABLE`, del carácter no calibrado de la estimación y de que la foto se ha descartado.

## 6. Retención y privacidad

1. La imagen se mantiene en memoria durante el procesamiento.
2. El Bitmap se libera incluso si falla el procesamiento.
3. No se guardan fotos, miniaturas, rutas de archivo ni imágenes temporales en el contrato 1.0.0.
4. Se guarda únicamente el evento JSON técnico a través del buzón SQLCipher y su clave protegida por Android Keystore.
5. El evento no debe contener nombre, identificadores externos, síntomas, inferencias ni valores clínicos.
6. No hay envío de red ni servicio remoto.

El seguimiento longitudinal de una lesión, la retención voluntaria de fotografías y la comparación entre capturas no forman parte de 1.0.0.

## 7. Condiciones para futuros modelos

No se conectará un modelo hasta disponer, por cada zona y tarea, de:
- Identificador, versión, licencia, procedencia, hash SHA-256 y tamaño verificable.
- Población y conjunto de evaluación representativos para el uso previsto.
- Sensibilidad, especificidad, calibración, intervalos de confianza y análisis de errores por subgrupos pertinentes.
- Criterios de calidad y abstención predefinidos, validados por separado.
- Revisión clínica profesional y nueva aprobación/versionado del contrato.

La ausencia de detección nunca debe convertirse en «normal», «sin lesión» o «riesgo bajo». Una captura insuficiente o un modelo no disponible debe producir abstención explícita.

## 8. Presentación en historial y PDF

Los eventos `vision_observacional` se muestran en el Historial con el nombre de la zona y el estado `NO_EVALUABLE`. El detalle recuerda que ese estado no indica normalidad ni ausencia de lesión y que la fotografía no se conserva. La exportación PDF muestra la misma información descriptiva; nunca adjunta imágenes ni inventa hallazgos.

## 9. Pruebas y estado

Pruebas unitarias previstas/añadidas:
- Solo se aceptan las cuatro zonas expuestas en la UI.
- Dimensiones, timestamps, bootCount y calidad deben respetar sus dominios.
- La ausencia de modelo conserva `NO_EVALUABLE`.
- La guía presenta instrucciones para las cuatro zonas.
- La linterna está prohibida para la zona ocular, también en el controlador y no solo en la UI.

La compilación CI no sustituye la prueba funcional en Xiaomi 13T Pro ni una validación clínica.

- Run #113 (17-12-2026): SUCCESS. Siete pruebas unitarias, compilación APK y gates zero-network pre/post-build: success. Artefacto SHA-256 `834eeffd2aee37f2fd721d32dffba84ed4937b5791f45e07749ce2228057ac9b`.

## Validación de implementación

- Commit de implementación: `5a495629fd99037e2cf44d5fc199590048072c20`.
- Run #112 (17-12-2026): SUCCESS. Compilación APK, cinco pruebas unitarias, gates zero-network pre/post-build y publicación del artefacto: success.
- La prueba funcional de cámara/persistencia en Xiaomi y cualquier revisión clínica siguen pendientes.


## Validación de historial — Run #114

- Commit: `c904db221f5d6f3bf379128f1a858f6b86669096`.
- Run #114: SUCCESS. Compilación APK, tests unitarios y gates zero-network pre/post-build: success.
- Artefacto SHA-256: `b369b606c5a6cf69d01b992caddb64d2e0b1a6ff87365d4daca9df0bcfc610dd`.
- El Historial y PDF presentan zona y abstención visual sin almacenar ni exportar fotografías.


## Validación de captura — Run #115

- Commit: `d479a9614a071d37ed852e9e6815fc34d1408395`.
- Run #115 (17-12-2026): SUCCESS. Compilación APK, tests unitarios y gates zero-network pre/post-build: success.
- Artefacto SHA-256: `0bedb8d8e5907b4d9837bd2cdb98d73d0f0986e3bc78bad385254f453b42cdab`.
- La pantalla comunica `NO_EVALUABLE`, el carácter experimental/no calibrado de la calidad y el descarte de la foto; el botón evita capturas simultáneas mediante bloqueo temporal.
- La validación funcional en Xiaomi 13T Pro sigue pendiente.
