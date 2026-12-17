# Auditoría de visión por cámara — Semáforo Biológico

Fecha: 17-12-2026  
Base inspeccionada: `main`, commit `542755aa9c84b9dabd5f6a15c0e30787ee5e5d4a`.  
Alcance: inspección estática de manifiesto, dependencias, navegación, captura CameraX, clasificador TFLite, persistencia cifrada y catálogo de medidas. No se ha compilado ni probado en dispositivo en esta auditoría.

## 1. Resumen ejecutivo

El proyecto ya contiene una primera infraestructura de visión:

- CameraX `1.3.4` (`camera-camera2`, `camera-lifecycle`, `camera-view`).
- `VisionScannerActivity`: captura bajo demanda con cámara frontal/trasera, selección de zona y linterna.
- `OjoClinicoModel`: clasificador TFLite opcional y cálculo heurístico de calidad de imagen.
- `VisionCapturer`: captura frontal pasiva para señales temporales de imagen.
- `BuzonCentral`: persistencia local cifrada de eventos JSON.
- El manifiesto declara CAMERA y no declara INTERNET.

No es correcto describir todavía estos módulos como analizadores clínicos funcionales. Son una base técnica incompleta, sin modelo visual incluido ni contrato de integración coherente.

## 2. Hallazgos comprobados

### V-01 — El escáner visual no está conectado a la navegación principal

`MainActivity.kt` conecta el FAB «Escanear» con `ImportadorOCRActivity`. La acción solicita CAMERA y abre OCR. `VisionScannerActivity` está declarada en el manifiesto, pero no se encontró una ruta desde la UI Compose principal.

**Consecuencia:** la pantalla de visión existe en el código, pero no forma parte del flujo accesible normal de la aplicación.

### V-02 — No hay modelo TFLite visual en el repositorio

`OjoClinicoModel.cargar()` intenta abrir `assets/ojo_clinico_v0.tflite`. El árbol de `assets` inspeccionado solo contiene `tessdata/.gitkeep`; no contiene ese modelo ni otro modelo de visión.

**Consecuencia:** en la compilación actual el clasificador debe caer al modo `pendiente_modelo_v0`. No existe base para afirmar que clasifica piel, uñas, ojos o boca.

### V-03 — Las etiquetas del clasificador son clínicamente demasiado fuertes

El código declara las clases `normal`, `hallazgo_leve`, `hallazgo_grave` y `nevus_atipico`, y guarda la puntuación máxima como `riesgo_maligno`.

**Consecuencia:** la puntuación de una clase no equivale a probabilidad clínica ni riesgo de malignidad calibrado. Además, el mismo clasificador genérico se invoca para zonas distintas. No se debe incorporar ni mostrar como diagnóstico, ni usar para cambiar el semáforo.

**Medida obligatoria:** retirar el nombre/campo `riesgo_maligno` de la salida no validada. Separar observaciones visuales, confianza técnica y calidad de captura; no producir categorías diagnósticas hasta disponer de modelo específico, datos de validación y revisión clínica.

### V-04 — La calidad de imagen se calcula pero no bloquea resultados

`OjoClinicoModel.calidadImagen()` estima nitidez e iluminación. Sin embargo, `analizar()` continúa con la clasificación aunque la calidad sea baja. No hay umbral de aceptación ni resultado explícito de captura no evaluable.

**Medida:** establecer control de calidad previo. Si la imagen no supera criterios técnicos, devolver `NO_EVALUABLE` y pedir repetir; nunca interpretar la ausencia de hallazgos como normalidad.

### V-05 — El evento visual no cumple todavía el contrato temporal/de procedencia

`VisionScannerActivity` guarda el JSON devuelto por `OjoClinicoModel` directamente en `BuzonCentral`. Ese JSON incluye módulo, zona, hallazgo, puntuación y calidad, pero no incorpora timestamp, bootCount, elapsedRealtime ni procedencia. Tampoco se traduce a una `Medida` validada por `Sanitizador`.

El catálogo actual define variables de piel y uñas con TTL, y variables oculares, pero `Procedencia` no contiene `CAMARA`. Las variables existentes admiten conjuntos de procedencia concretos y las desconocidas se rechazan por defecto.

**Consecuencia:** el evento visual queda como JSON satélite; no es una medida clínica válida ni entra de forma controlada en el contrato 1.3.0.

**Medida:** diseñar una extensión versionada del contrato antes de incorporar datos de cámara. No reutilizar `DISPOSITIVO_OCR` ni `SENSOR_MOVIL` para etiquetar fotografías.

### V-06 — No hay seguimiento fotográfico longitudinal

La pantalla procesa un Bitmap en memoria, lo destruye y persiste solo el JSON cifrado. No hay identificador de zona corporal, región de interés, escala física, distancia repetible, alineación ni comparación de fotografías. Por tanto, no puede afirmar crecimiento o cambio de tamaño entre capturas.

**Medida:** incorporar un registro de zona definido por el usuario y una guía de repetición. Las comparaciones deben ser descriptivas y advertir cuando la escala, iluminación o ángulo no permitan comparar.

### V-07 — Persistencia cifrada y privacidad

`BuzonCentral.insertar()` guarda el JSON en SQLCipher con clave envuelta por Android Keystore. El flujo de visión no persiste el Bitmap en el código inspeccionado y lo recicla tras el análisis. CAMERA está declarado y no aparece INTERNET en el manifiesto.

**Pendiente de verificar:** que no se guarden miniaturas/cachés temporales por rutas auxiliares, que se borren los bitmaps también ante excepciones y que la exportación/retención de observaciones visuales respete la política de privacidad.

### V-08 — La visión pasiva no es un analizador de piel/ojos/uñas

`VisionCapturer` toma muestras de luminancia Y de un rectángulo fijo de la imagen frontal y calcula proporciones de píxeles oscuros. El comentario las llama proxies de rPPG/PERCLOS, pero no se detecta localización facial/ocular ni control de movimiento/iluminación.

**Consecuencia:** no debe presentarse como medición de pulso, fatiga o estado ocular validado. Es un prototipo de señal experimental, distinto del escáner visual bajo demanda.

## 3. Arquitectura objetivo

Separar tres capas:

1. **Captura y calidad:** CameraX, permiso bajo demanda, preview, guía de encuadre, enfoque/exposición, control de desenfoque, iluminación, reflejos, movimiento y zona detectada. No persiste imagen por defecto.
2. **Observación visual:** módulos independientes por dominio (piel, uñas, ojos, boca y heridas). Cada módulo declara qué puede observar, requisitos de imagen, incertidumbre y casos no evaluables. Sin etiquetas diagnósticas no validadas.
3. **Contrato y persistencia:** observación con ID, zona, fecha, procedencia `CAMARA`, versión de algoritmo, calidad, campos observados, incertidumbre y política de retención. SQLCipher/Keystore. La imagen solo se conserva si el usuario lo elige expresamente y con borrado explícito.

La IA explicativa no inventa observaciones ni cambia el nivel. Los datos visuales no entran en Safety Gate ni scores hasta que exista una regla normativa, evidencia y pruebas específicas. Las fotografías y las observaciones se mantienen separadas de las medidas fisiológicas.

## 4. Orden de implementación recomendado

### Fase V1 — Seguridad y flujo de captura
- Conectar una entrada explícita «Analizar imagen» sin sustituir el importador OCR.
- Separar OCR de visión en la navegación.
- Permiso CAMERA bajo demanda; sin monitorización silenciosa para estos análisis.
- Guías por zona, captura única, control de calidad y estados `CAPTURA_INSUFICIENTE` / `NO_EVALUABLE`.
- Borrar Bitmap/recursos en `finally`; controlar lifecycle y errores de cámara.
- No ejecutar el clasificador genérico actual ni mostrar `riesgo_maligno`.

### Fase V2 — Contrato de observación visual
- Propuesta de contrato versionado con procedencia `CAMARA`, zona, fecha, algoritmo, calidad, observaciones y grado de incertidumbre.
- Política de caducidad específica por observación; no asumir que la foto equivale a una medida del catálogo.
- Tests de serialización, sanitización, desconocidos, caducidad, calidad insuficiente y exclusión de Safety Gate/scores.
- Actualizar los artefactos normativos 1.3.0 solo mediante cambio coordinado y documentado.

### Fase V3 — Seguimiento sin diagnóstico
- Piel: registro de lesión/zona y evolución descriptiva; ABCDE como lista educativa de señales para solicitar valoración, nunca score de malignidad.
- Uñas: color, forma y superficie observables, sin inferir anemia/oxigenación.
- Ojos: enrojecimiento y rasgos externos visibles, sin inferir presión ocular ni enfermedades internas.
- Boca/lengua y heridas: observación superficial con límites explícitos.
- Comparación temporal solo con capturas comparables; no estimar milímetros sin referencia física calibrada.

### Fase V4 — Modelos, solo si hay evidencia suficiente
- Modelos independientes por tarea y zona; documentar licencia, procedencia, tamaño, SHA-256, entrenamiento y límites.
- Validación externa por población, tonos de piel, dispositivos, iluminación y prevalencia; revisión profesional.
- Calibración y umbrales de abstención; evaluación de falsos negativos y sesgos.
- Sin modelo validado, mantener solo captura, calidad y seguimiento descriptivo.

## 5. Criterios de aceptación antes de activar módulos

- Ninguna salida de baja calidad puede etiquetarse como normal.
- Ninguna confianza de red neuronal se presenta como riesgo clínico.
- Ningún análisis visual modifica por sí solo el semáforo.
- Las observaciones de cámara no se etiquetan como OCR ni como sensor móvil.
- No se guardan fotografías sin consentimiento explícito.
- Permiso solicitado solo al entrar en la función.
- Pruebas automáticas de errores, ciclo de vida, limpieza de memoria, procedencia, TTL y privacidad.
- CI verde no equivale a validación de cámara en el Xiaomi ni a validación clínica.

## 6. Archivos inspeccionados

- `AndroidManifest.xml`
- `app/build.gradle.kts`
- `MainActivity.kt`
- `SemaforoApp.kt`
- `VisionScannerActivity.kt`
- `VisionCapturer.kt`
- `OjoClinicoModel.kt`
- `PercepcionService.kt`
- `BuzonCentral.kt`
- `NativeIA.kt`
- `triaje/CatalogoMedidas.kt`
- `triaje/Medida.kt`
- `docs/BLOQUE5_UI.md`
- Árbol completo de `app/src/main/assets`

## Estado

Auditoría estática completada. No se modificó código de ejecución, no se inició compilación y no se afirma que la cámara se haya probado en dispositivo. Siguiente paso: implementar V1 en un cambio pequeño y probado, manteniendo el OCR actual intacto.


## Addendum — V1a conectada (17-12-2026)

Se implementó una primera ruta observacional segura:

- Acción Compose explícita desde Panel, independiente del FAB OCR.
- Permiso CAMERA bajo demanda y apertura de `VisionScannerActivity`.
- El clasificador histórico se desactiva: no se carga TFLite ni se emiten clases clínicas, scores de malignidad o probabilidades.
- Se registra un evento JSON separado con procedencia CAMARA, zona y metadatos de tiempo; no se transforma en `Medida`.
- Se estima calidad de imagen con la heurística existente, pero se marca expresamente como no calibrada. No se usa para aceptar/rechazar una imagen ni para inferir normalidad.
- El Bitmap se libera en `finally`; se persiste únicamente el evento observacional cifrado, nunca la fotografía.
- La interfaz aclara que no hay diagnóstico ni cambio de semáforo.

**Pendiente:** calibrar calidad con capturas reales; diseñar extensión versionada de procedencia/observación; seguimiento fotográfico; modelos específicos con validación externa y revisión clínica. No se ha validado en dispositivo ni clínicamente.


## Addendum V1b — contrato observacional independiente 1.0.0

La implementación V1a se formaliza como evento técnico versionado. Su módulo es `vision_observacional`, su procedencia `CAMARA` y su resultado es siempre `NO_EVALUABLE` en la versión actual. La calidad de imagen se etiqueta `NO_CALIBRADA`, sin gate.

El evento se conserva cifrado, pero no se persiste la fotografía. `MedidasRepository` ignora explícitamente este módulo para impedir que se transforme accidentalmente en una `Medida`. No se añade `CAMARA` al enum clínico y no se reutilizan variables de piel/uñas/ojos del contrato 1.3.0.

La captura continúa separada de rPPG y de OCR. El contrato completo se documenta en `docs/VISION_OBSERVACIONAL_CONTRATO.md`. El estado `NO_EVALUABLE` no significa ausencia de lesión ni normalidad.


La implementación V1b se integró en el commit `5a495629fd99037e2cf44d5fc199590048072c20`; Run #112 terminó SUCCESS (APK debug, tests unitarios y gates zero-network). La validación en dispositivo sigue pendiente.


La guía de captura por zona y el bloqueo de linterna para la zona ocular se integraron en el commit `39d7c97c0a3d5ff3a01362e2de3ad0af2db330d4`; Run #113 terminó SUCCESS (compilación APK, tests unitarios y gates zero-network). La validación funcional en Xiaomi sigue pendiente.


La integración del evento visual en Historial y PDF se compiló y pasó CI en Run #114 (SUCCESS). La prueba de captura y consulta del Historial en Xiaomi 13T Pro aún no se ha realizado.


La confirmación de estado `NO_EVALUABLE`, bloqueo de pulsación repetida y mensajes de error de captura se incorporaron en `d479a9614a071d37ed852e9e6815fc34d1408395`; Run #115 finalizó SUCCESS. Validación funcional en dispositivo pendiente.
