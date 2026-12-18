# Registro de avances — Semáforo Biológico

## Bloque 4.3 — contrato de datos 1.3.0

- Base de trabajo: rama main.
- Run #96: success, commit 8d7e5c0b51d65947671a6c24c76f04fd3c8682d6.
- Commit fase 1: 25286e55564742a643b9ff2d5199f6bdeb3ebdf9; run #97: success.
- Sanitizador valida tos_tipo contra seca|humeda y los valores de piel contra [0,1].
- Los casos de demostración MedPsy de AjustesActivity pasan por EvaluadorTriaje130, no llaman directamente a TriajeEngine.
- Commit fase 2: 6964b33fa58d76ecdbc056e9d59a5bfad228fb2c; run #98: success.
- Sanitizador.Resultado expone todas las medidas aceptadas y las antigüedades de confirmación de nacimiento/anticoagulantes; pruebas de retención de datos auxiliares, confirmación a 30/365 días y TTL de glucosa OCR.
- El catálogo ejecutable de TTL/procedencias cotejado contra triaje_rules.json > contrato_datos_v1_3_0 > ttl_y_procedencia coincide en los grupos G1–G9.
- SENSOR_MOVIL queda limitado al canal de correlaciones; trend_only se separa del snapshot de triaje.
- Auditoría de rutas: no se encontró un flujo productivo de evaluación conectado todavía; la integración funcional con captura, persistencia y presentación pertenece a la siguiente capa de aplicación/UI.
- El bloque 4.3 queda cerrado como capa ejecutable del contrato. No equivale a validación clínica ni prueba en dispositivo real.

## Bloque 5 — base visual Compose

- Commit UI base: 4e1ce1abf3abd9ee858dbdfaa973c929d3bf9c97.
- Run #99 falló por el import de KeyboardOptions; corrección en 398a4eca1f065f28b50d112225f89401c73af56d.
- Run #100: success; compilación APK, tests, gate de red y publicación completados.
- Preparados Panel, Historial, Chat, Ajustes, navegación inferior y FAB Escanear.
- Cabecera persistente, banner ROJO global, chip ROJO reciente, estados neutros y literal VERDE del contrato.
- Onboarding con fecha/año de nacimiento, país y respuestas trivalentes Sí/No/No lo sé.
- Historial Día/Semana/Mes, eventos y exportación PDF pendiente de conectar; tendencias solo con siete días.
- Chat con nivel/motivo fijos, sugerencias y envío deshabilitado sin modelo local.
- Ajustes con monitorización, modelo local, número de emergencias y privacidad.
- La base visual aún no está conectada a MainActivity, repositorios ni ViewModel.

## Bloque 5 — captura y privacidad, fase de integración

- Preparada VoiceAnalysisActivity: captura local de 10 s, DSP jitter/shimmer/HNR/RMS, sin transcripción ni persistencia PCM; borra el buffer y conserva solo métricas derivadas.
- BuzonCentral deja de volcar JSON clínico a Logcat, añade lectura ordenada de eventos cifrados y devuelve el resultado de escritura.
- OCR queda provisional y solo se guarda tras confirmación explícita; campos no reconocidos son null, nunca cero; no se registra texto OCR en Logcat.
- PercepcionService persiste métricas derivadas en BuzonCentral, elimina logs de JSON y borra buffers PCM tras analizarlos.
- VisionCapturer devuelve errores explícitos ante fallos/capturas insuficientes, nunca métricas cero que pudieran parecer medidas válidas.
- Run #101: success. La captura local, persistencia cifrada, OCR con confirmación y eliminación de logs sensibles compilaron y pasaron los gates configurados.
- Fase B2 en preparación: MedidasRepository reconstruye la última medida válida por variable desde eventos cifrados; EpisodiosRojoRepository conserva ROJO abierto hasta acuse más reevaluación válida no ROJA (o fallback de 24 h tras acuse), y conserva el chip durante 72 h tras cierre.
- Se endurecen los resultados DSP: audio/visión insuficientes devuelven error explícito, nunca ceros que parezcan medidas.
- Run #102: success; compilación, tests, gate de red y publicación completados.

## Límites de validación

- CI verde verifica compilación, tests configurados y gate de red del APK; no equivale a prueba en dispositivo real ni validación clínica.
- La revisión clínica profesional de umbrales y reglas sigue pendiente.


## Bloque 5 — integración de MainActivity y motor

- MainActivity pasa a Compose y se conecta a SemaforoController.
- SemaforoController carga el perfil y las medidas cifradas, invoca EvaluadorTriaje130 y construye el estado de presentación sin lógica clínica en Compose.
- Onboarding persiste fecha/año, país y respuestas trivalentes en un único evento cifrado.
- El FAB Escanear solicita CAMERA solo al abrir el importador OCR; Analizar voz solicita RECORD_AUDIO solo al abrir la captura de 10 s.
- La monitorización queda apagada por defecto y solo se inicia desde Ajustes tras consentimiento y permisos de cámara/micrófono/notificaciones. Si se revoca un permiso, se detiene.
- El episodio ROJO se actualiza tras la evaluación; el acuse no lo cierra por sí solo.
- Run #103: success; MainActivity Compose, controlador, permisos bajo demanda y evaluación real compilan y pasan gates.
- Run #104: success; exportación PDF mediante selector SAF y estado real del modelo conectado a ModelInstaller.
- El PDF se genera localmente, sin permisos de almacenamiento ni transmisión; incluye eventos y valores que el usuario decide exportar.
- Chat sigue deshabilitado hasta implementar y validar su contrato específico.
- Pendiente: tendencias con al menos siete días comparables y validación del flujo completo en dispositivo.


## Bloque 5 — entrada manual de constantes (fase en preparación)

- Añadida pantalla para presión sistólica/diastólica, pulso, frecuencia respiratoria, SpO2, temperatura y glucosa.
- Permite actualizar los síntomas y anticoagulantes con Sí / No / No lo sé; UNKNOWN se omite y nunca se convierte en falso.
- Guarda el conjunto como un único lote MANUAL en SQLCipher; campos vacíos no se convierten en cero.


- Run #105: fallo de compilación por dos imports en ManualMedidasActivity (rememberSaveable y SemaforoTheme). Causa localizada en el log; corrección puntual preparada para el siguiente run.

## Diagnóstico de dispositivo — MedPsy (17-12-2026)

- Prueba real en Xiaomi 13T Pro: caso sano/VERDE terminó en FALLBACK tras 180.478 ms combinados de carga e inferencia.
- La salida bruta (1.080 caracteres) comenzaba con `<think>`, razonamiento en inglés, y terminaba sin cerrar el JSON.
- Hallazgo de parser: se buscaban las primeras/últimas llaves antes de detectar `<think>`; podía interpretar el ejemplo JSON del razonamiento como respuesta final y devolver `explicacion_ausente`.
- Hallazgo de diagnóstico: `outputLen` medía la longitud del texto de fallback, no la salida del modelo. El tiempo total tampoco separaba carga de inferencia.
- Corrección preparada: prompt de sistema en español, rechazo explícito de etiquetas `<think>` antes del parseo, clasificación de JSON abierto como truncado y medición separada de carga e inferencia.
- Run #107: SUCCESS (17-12-2026), workflow bunker-ci, commit `dabb8dd5e43f24d15eca0373383dcb14326ee0be`. Compilación, APK debug, tests unitarios, gates zero-network pre/post-build, marcado y publicación del APK: success.
- La corrección de código queda integrada y compilada en CI; todavía no está validada en el Xiaomi. Pendiente repetir una prueba controlada y comprobar si MedPsy deja de producir `<think>`/FALLBACK. El rendimiento real y el uso efectivo de Vulkan siguen sin estar demostrados por este diagnóstico.


## Diagnóstico general — alcance acordado (17-12-2026)

- El usuario solicita ampliar el botón de diagnóstico: no limitarlo a la última prueba de MedPsy, sino generar un volcado técnico general aunque no se haya ejecutado una prueba.
- Alcance propuesto para la siguiente fase: snapshot de app/dispositivo/Android/build; estado e integridad conocida del modelo; estado del motor nativo y backend; tiempos, tokens, finish reason y contexto cuando el backend los exponga; memoria y errores técnicos recientes; comprobaciones de arranque.
- Fuente de datos: registro técnico propio de la app (Kotlin y JNI/C++), limitado y rotatorio. No prometer lectura completa de Logcat: Android no la permite a una app ordinaria sin privilegios especiales.
- Privacidad por defecto: excluir respuestas, medidas, datos personales, historial clínico y prompts. La salida cruda del modelo solo podrá incluirse mediante opción separada y advertencia explícita.
- No afirmar que Vulkan está usando GPU por el mero hecho de estar compilado/solicitado: distinguir compilado, disponible, solicitado y confirmado; si no hay confirmación fiable, declararlo como no verificable.
- UX prevista: pantalla de diagnóstico integrada en Compose, acciones Copiar diagnóstico y Exportar TXT. La pantalla Ajustes actual es una Activity clásica; su migración/integración requiere revisar antes el flujo y conservar las acciones existentes.
- Estado: especificación de alcance registrada; implementación aún no iniciada. Se agrupará con la auditoría de JNI/C++, motor y pantalla de Ajustes para evitar runs innecesarios.
- Próximos pasos: inspeccionar NativeIA.kt, engine_jni.cpp, CMakeLists.txt, ModelInstaller.kt, MainActivity.kt, SemaforoApp.kt y AjustesActivity.kt; diseñar registro técnico sin datos clínicos; añadir pruebas de redacción/rotación/formato; después commit agrupado y un único run CI.


## Volcado de diagnóstico completo — implementación en preparación (17-12-2026)

- Se inspeccionó el puente JNI, el motor C++, CMake, instalador, explicador MedPsy, MainActivity, UI Compose y Ajustes clásico.
- Hallazgos: JNI solo devolvía texto; no conservaba tokens, tokens/s ni finish reason. n_gpu_layers=99 era una solicitud, no confirmación del offload real. El instalador calculaba SHA-256 pero no persistía el resultado verificado.
- Diseño: informe TXT desde Ajustes Compose, generado sin ejecutar inferencia, con copia y exportación SAF; registro técnico rotatorio y persistente (máximo 200 eventos); datos de memoria del sistema/proceso; snapshot JNI de backend, dispositivos, estado del motor y métricas de última generación.
- Privacidad: excluir por defecto contenido clínico, medidas, respuestas, historial, prompts y salida cruda del modelo. No intentar leer Logcat completo.
- Vulkan y capas: se informa compilación, disponibilidad comprobable y número de capas solicitado; las capas realmente descargadas se marcarán como no expuestas por la API pública si no existe confirmación fiable.
- SHA-256: se guardará el hash realmente verificado en nuevas instalaciones. Para modelos instalados antes de esta mejora, el informe distingue hash esperado de hash verificado no registrado.
- El botón antiguo queda etiquetado como diagnóstico de la última prueba MedPsy; el nuevo volcado general se integra en Ajustes Compose.
- Implementación integrada en el commit `8f9914026a0378ab618a002abfcb462ba8caab1a`; Run #108 detectó un error de compilación Kotlin en la lectura del Sequence. Corrección en `54329e1ba933a1fddff7c24dfac4945ea8f89ec4`.

- Run #108 (ID 50032999200): FAILURE en compileDebugKotlin. Causa única localizada en DiagnosticEventLog.kt:25: takeLast se aplicaba directamente a Sequence, que no ofrece esa operación. No se detectaron errores C++ en el resumen de fallos.
- Corrección: materializar la secuencia de líneas con toList() antes de takeLast(200). Se agrupa la corrección y el registro del fallo en este commit antes de repetir CI.


- Run #109 (ID 50033405822): SUCCESS sobre commit 54329e1ba933a1fddff7c24dfac4945ea8f89ec4. Compilación APK, tests unitarios, gates zero-network pre/post-build, marcado y publicación: success.
- El informe se genera sin invocar inferencia; el snapshot nativo conserva métricas de la última ejecución tras liberar el motor.
- Revisión post-CI: se detectó que onResume podía refrescar el estado de pantalla y borrar el texto del informe antes de completar la exportación SAF. Se preserva ahora el texto/estado del diagnóstico al aplicar un nuevo estado del controlador.
- Pendiente tras la siguiente compilación: prueba real en Xiaomi 13T Pro de generación, copia y guardado TXT; verificar en el informe el estado Vulkan/modelo en el dispositivo. CI verde no sustituye esa comprobación.


- Run #110 (ID 50034624353): SUCCESS sobre commit e1f7944e4bae8f66b8bfa1c543b14e0b7c521223. APK debug, tests unitarios, gates zero-network pre/post-build, marcado de commit y publicación: success.
- La corrección de conservación del informe al volver de SAF está compilada y cubierta por CI; falta validarla en el dispositivo con una exportación real.
- Estado de la función: implementada en código y CI verde. Validación en Xiaomi pendiente. No afirmar que Vulkan descarga capas reales: la API pública consultada no expone ese dato.


## Auditoría de cámara y visión — 17-12-2026

- Se inspeccionó el estado real de `main`: ya existían CameraX, `VisionScannerActivity`, `VisionCapturer`, `OjoClinicoModel` y persistencia SQLCipher.
- El FAB principal sigue abriendo `ImportadorOCRActivity`; el escáner visual está declarado en el manifiesto pero no conectado a la navegación Compose.
- El árbol de assets no contiene `ojo_clinico_v0.tflite`; por tanto, el clasificador no está disponible en esta compilación. No se debe presentar la salida provisional como resultado médico.
- Hallazgo de seguridad semántica: el clasificador genérico asignaría la puntuación máxima de clase a `riesgo_maligno`, aunque no es una probabilidad clínica calibrada y el mismo clasificador se usa para zonas distintas.
- La calidad de imagen se calcula pero no bloquea la clasificación. El evento visual carece de metadatos temporales/procedencia del contrato y no se transforma en `Medida`.
- `Procedencia` no incluye CAMARA. No reutilizar OCR ni SENSOR_MOVIL; requiere extensión coordinada del contrato.
- `VisionCapturer` es un prototipo separado de visión pasiva basado en luminancia, sin detección facial/ocular fiable; no presentarlo como medición clínica validada.
- Informe completo: `docs/VISION_CAMARA_AUDITORIA.md`.
- Decisión: no activar ni ampliar el clasificador actual. Próxima fase V1: conectar una entrada de cámara separada del OCR, captura bajo demanda, guía por zona, control de calidad y abstención explícita; conservar el OCR actual intacto. Después, contrato visual versionado y seguimiento descriptivo de piel/uñas/ojos/boca/heridas.
- Esta auditoría es estática; no se modificó código ejecutable ni se lanzó CI. No equivale a prueba en el Xiaomi ni validación clínica.


## Visión V1a — flujo observacional conectado (17-12-2026)

- Se conectó una acción explícita «Observar piel, uñas, ojos o boca» desde Panel a `VisionScannerActivity`, separada del FAB OCR y con permiso CAMERA bajo demanda.
- Se desactivó la clasificación TFLite no validada: el modelo no está en assets y sus etiquetas/confianza no justifican un campo `riesgo_maligno`. No se emiten hallazgos clínicos ni probabilidades.
- La captura genera un evento observacional separado (`procedencia=CAMARA`, timestamp, reloj monotónico, bootCount opcional, zona y calidad heurística marcada como no calibrada). No se convierte en `Medida` ni entra en Safety Gate/scores.
- Se garantiza liberación del Bitmap en `finally`; se guarda solo el JSON observacional cifrado en BuzonCentral, nunca la fotografía. La UI informa que no hay diagnóstico ni cambio de semáforo.
- Esta entrega es infraestructura de captura/registro V1a, no un analizador de piel/uñas/ojos ni un gate de calidad validado. La calibración de calidad y el contrato clínico versionado quedan pendientes.


## Run #111 y contrato visual 1.0.0 (17-12-2026)

- Run #111 (ID `50037776951`) sobre el commit `80ca3082f4b58db27002117dde6565d607cf1450`: SUCCESS. Compilación Kotlin, APK debug, tests unitarios, gates zero-network pre/post-build, marcado de commit y publicación: success.
- Artefacto publicado: `semaforo-debug-80ca3082f4b58db27002117dde6565d607cf1450`, 35.219.238 bytes, SHA-256 `4076301c1253e317a31dacbb115c32c40ad43fd9e86aee2bd414580d82cfb921`.
- Contrato observacional visual 1.0.0: evento con ID local, zona, timestamp wall-clock/monotónico/bootCount, dimensiones, calidad técnica experimental y evaluación `NO_EVALUABLE` mientras no haya modelo clínico validado.
- Se sustituye el objeto provisional `OjoClinicoModel` por `VisionObservacional`; no carga TFLite ni produce diagnósticos. La fotografía sigue sin persistirse; solo se guarda el evento JSON cifrado.
- `MedidasRepository` declara explícitamente que `vision_observacional` no se convierte en `Medida`; no entra en SafetyGate, Scores ni Correlations. No se altera el canal antiguo `vision` del contrato 1.3.0.
- La zona queda congelada al disparar la captura para evitar que un cambio de selector durante el procesamiento atribuya la foto a otra zona.
- Añadidas pruebas unitarias de zona, calidad, dimensiones, marcas temporales y estado de abstención.
- CI de este cambio y prueba funcional en Xiaomi: pendientes. La V1a/1.0.0 no es un analizador médico.


- Run #112 (ID `50040166739`): SUCCESS sobre commit `5a495629fd99037e2cf44d5fc199590048072c20`. Compilación Kotlin, APK debug, tests unitarios, gates zero-network pre/post-build, marcado, publicación y limpieza: success.
- Artefacto: `semaforo-debug-5a495629fd99037e2cf44d5fc199590048072c20`, 35.227.033 bytes; SHA-256 `0998ad86dcd0e14ff41fc7ce1ae5d80449266255632a3c5a8db804a7f743b7e7`.
- Las cinco pruebas de `ObservacionVisualTest` pasaron dentro del job de tests unitarios.
- Estado: contrato observacional 1.0.0 implementado y compilado en CI. Pendiente prueba funcional de captura/persistencia en Xiaomi 13T Pro. CI verde no equivale a validación clínica.


## Guía de captura visual por zona — implementación en preparación (17-12-2026)

- Se añaden instrucciones de encuadre para piel, uñas, ojos y boca; son recomendaciones técnicas de fotografía, no criterios clínicos ni un gate de calidad.
- La linterna queda deshabilitada para la zona ocular y el método de activación incluye una segunda comprobación, aunque se invoque fuera del botón.
- La guía de ojo indica iluminación indirecta cómoda y no dirigir linterna/flash al ojo.
- Se amplían pruebas unitarias para comprobar que las cuatro zonas tienen guía y que solo la zona ocular (además de zonas desconocidas) bloquea la linterna.
- Cambios agrupados en un único commit; Run #113 (ID `50041728408`): SUCCESS. Compilación Kotlin, APK debug, siete tests unitarios del contrato visual, gate zero-network pre/post-build, marcado y publicación: success. Artefacto `semaforo-debug-39d7c97c0a3d5ff3a01362e2de3ad0af2db330d4`, 35.227.839 bytes; SHA-256 `834eeffd2aee37f2fd721d32dffba84ed4937b5791f45e07749ce2228057ac9b`. No probado aún en el Xiaomi.


## Historial de observaciones visuales — implementación en preparación (17-12-2026)

- Los eventos `vision_observacional` se etiquetan en Historial como observaciones visuales no diagnósticas.
- El detalle extrae solo zona y estado; fija la interpretación en `NO_EVALUABLE` y aclara que no significa normalidad/ausencia de lesión ni que la fotografía se conserve.
- El PDF local incluye la misma nota descriptiva y no adjunta imágenes.
- Se añaden pruebas unitarias del formato de detalle y de zonas desconocidas.
- Cambios agrupados; Run #114 (ID `50042852804`): SUCCESS. Compilación, APK debug, tests unitarios, gates zero-network pre/post-build, marcado, publicación y limpieza: success. Artefacto `semaforo-debug-c904db221f5d6f3bf379128f1a858f6b86669096`, 35.227.816 bytes; SHA-256 `b369b606c5a6cf69d01b992caddb64d2e0b1a6ff87365d4daca9df0bcfc610dd`. Sin validación en dispositivo.


## Estado de captura explícito — implementación en preparación (17-12-2026)

- El botón de captura se deshabilita durante el proceso para impedir registros duplicados por pulsaciones repetidas.
- La pantalla comunica los estados de captura fallida, no preparada y registro guardado.
- Tras guardar, la confirmación muestra `NO_EVALUABLE`, explica que la calidad es experimental y que no indica normalidad/ausencia de lesión, informa de que la foto se ha descartado y confirma que el semáforo no cambia.
- Añadida prueba unitaria de esa confirmación. Run #115 (ID `50044115605`): SUCCESS. Compilación Kotlin, APK debug, tests unitarios, gates zero-network pre/post-build, marcado, publicación y limpieza: success. Artefacto `semaforo-debug-d479a9614a071d37ed852e9e6815fc34d1408395`, 35.227.220 bytes; SHA-256 `0bedb8d8e5907b4d9837bd2cdb98d73d0f0986e3bc78bad385254f453b42cdab`.


## Auditoría de correspondencia con PLAN.md — 17-12-2026

- Se leyó PLAN.md directamente desde main y se contrastó con el código Kotlin, JNI/C++, manifiesto, Gradle, UI y workflow CI.
- Auditoría estática registrada en `docs/AUDITORIA_PLAN_MAIN_2026-12-17.md`, sobre el estado de main anterior a este commit.
- Hallazgos prioritarios: cancelación incompleta de capturas ya iniciadas al detener PercepcionService; triggers de ACTION_USER_PRESENT se ejecutan en cada desbloqueo; VisionCapturer usa plano Y/luminancia y ROI fija, no canal verde ni ROI facial/ocular detectada; MedPsy no está integrado en la recomendación del Panel; Chat permanece desconectado; BLE no está implementado; modo sueño es actualmente un umbral RMS básico.
- Aclaración: OCR usa `spa.traineddata` descargado por el workflow CI y empaquetado en APK; su ausencia en Git no demuestra ausencia en el binario.
- El contrato visual manual registra NO_EVALUABLE y no ejecuta modelo. No se considera cumplido el motor de visión clínica del plan.
- Secuencia priorizada: (1) soberanía/cancelación efectiva del servicio, (2) fiabilidad y política de captura pasiva, (3) contratos de señal, (4) integración MedPsy, (5) chat, (6) motores pendientes y (7) persistencia longitudinal.
- No se modificó código de aplicación ni se pidió prueba en dispositivo en esta auditoría. Último run consultado: #115 SUCCESS; no equivale a validación funcional en Xiaomi.
- `PLAN.md` queda como especificación arquitectónica principal; decisiones posteriores aprobadas por el usuario prevalecen.


## Bloque de soberanía — cancelación efectiva de capturas (en preparación)

- Auditoría de PLAN.md identificó que detener PercepcionService no cancelaba explícitamente un hilo de captura ya iniciado por ACTION_USER_PRESENT.
- Se prepara una sesión cancelable compartida por AudioRecord y CameraX; la parada del servicio libera el recurso activo y evita guardar resultados después de la cancelación.
- VisionCapturer deja de usar unbindAll() (que podía afectar a otros casos de uso CameraX) y pasa a liberar solo su ImageAnalysis; se añade sincronización de muestras y cierre del executor.
- La notificación pasa a IMPORTANCE_LOW para seguir siendo visible como notificación FGS sin sonido; conserva el gesto de deslizar y acción explícita de detener.
- Se añaden pruebas unitarias puras para cancelación idempotente, registro tardío y liberación de callbacks.
- Pendiente: revisar diff, ejecutar CI y verificar logs del run. La política de frecuencia de ACTION_USER_PRESENT y la semántica de señales visuales quedan fuera de este cambio.


## Corrección de Run #116 y refuerzo de cancelación — en preparación

- Se elimina el cierre duplicado del hilo nocturno que bloqueó compileDebugKotlin en Run #116.
- CaptureSession añade una sección crítica ejecutarSiActiva: una inserción en BuzonCentral que ya empezó termina antes de que cancelar() retorne; una inserción pendiente queda bloqueada después de cancelar.
- PercepcionService sincroniza creación/finalización de sesiones con el ciclo de vida del servicio y pasa la sesión a cada escritura derivada.
- Workflow bunker-ci pasa de ejecutar solo tests *Triaje* a ejecutar la suite completa testDebugUnitTest, incluyendo CaptureSessionTest.
- Se amplían pruebas de la sesión para operaciones permitidas antes de cancelar y bloqueadas después.
- Run #117 (ID 50129685848): FAILURE en compileDebugKotlin. Causa localizada: faltaba la llave final de cierre de la clase PercepcionService.kt (línea 280). La compilación no llegó a tests ni gate APK. Corrección preparada para el siguiente run.

- Corrección posterior a Run #117: se añade la llave final de cierre de PercepcionService.kt. Se conserva la suite completa en CI; pendiente Run #118.

- Nota de corrección: el commit documental b021065553d2ed788e3c85492cc5fbfc8bd7d369 no cambió el Kotlin: la comprobación automática confundió el cierre de la última función con el cierre de la clase. No se disparó CI por ser un cambio solo Markdown. Se añade ahora el cierre de clase de forma explícita.


## Run #118 — compilación y ampliación de tests

- Run #118 (ID 50130464952), commit b021.../94fc...: compilación APK debug SUCCESS.
- La suite completa se ejecutó por primera vez y reveló 3 fallos preexistentes que el filtro anterior `--tests "*Triaje*"` ocultaba:
  1. `MedPsyExplainerTest.entrada_json_tiene_campos_b2`: esperaba cobertura COMPLETA aunque no proporcionaba los 8 síntomas; el resultado correcto según TriajeEngine es PARCIAL.
  2. `ValidadorSalidaTest.fallback_por_dosis`: el validador clasificaba la palabra "dosis" como término prohibido antes de ejecutar la regla específica DOSIS_REGEX.
  3. `ValidadorSalidaTest.fallback_por_cifra_no_presente`: un término prohibido posterior adelantaba el motivo y ocultaba NUMBER_CHECK.
- Corrección: test de cobertura alineado con el contrato; validador prioriza dosis/unidades, después cifras no respaldadas y después prohibiciones generales. REGEX_DOSIS cubre mg, ml, g, mcg, ui, gotas, comprimidos, cápsulas, dosis, pauta y "cada X horas".
- Se añade prueba parametrizada para esas unidades/pautas. Pendiente Run #119.


## Run #119 — suite completa y cierre de fallos de validación

- Run #119 (ID `50131558026`), commit `c12c36b8dc849eb0f9d539448f690c139bdfc9de`: SUCCESS.
- Pasaron compilación, APK debug, suite completa de tests unitarios, gates zero-network pre-build y post-build, marcado y publicación del APK.
- Se corrigió la precedencia de motivos del validador para que dosis/unidades y cifras no respaldadas no queden ocultas por prohibiciones generales. Se alineó un test de cobertura con el resultado PARCIAL real del motor; no se modificó el umbral del motor.
- El usuario probó este APK en Xiaomi 13T Pro. MedPsy siguió en FALLBACK: 256/256 tokens, `MAX_TOKENS`, 174103 ms, 1.47039 tokens/s, salida iniciada por `<think>` y sin JSON final. SHA del modelo verificado.
- Diagnóstico: el prompt se construía como ChatML manual y `/no_think` se añadía al texto del usuario; no se aplicaba el interruptor duro de Qwen3. El diagnóstico de backend se consultaba después de liberar el motor, por lo que `backend_initialized=false` describía el estado inactivo posterior y no probaba CPU durante la inferencia. Las capas GPU reales tampoco estaban registradas.
- Próximo cambio: usar la plantilla ChatML detectada desde los metadatos GGUF mediante API llama.cpp y añadir el bloque vacío/cerrado `<think>\n\n</think>\n\n`, equivalente a `enable_thinking=false` en la plantilla Qwen3; conservar `n_predict=256` y el validador estricto. Añadir extracción únicamente después de un `</think>` completo, rechazando bloques abiertos.
- Se añade captura de los mensajes de carga de llama.cpp para informar las capas realmente descargadas y la presencia de buffer Vulkan, además de conservar el estado del backend al inicio de la última generación. No se etiquetará CPU/GPU sin evidencia del log.
- Estado de este cambio: preparado para Run #120; todavía no compilado ni probado en dispositivo.


## Run #120 — plantilla Qwen3 y diagnóstico Vulkan (17-12-2026)

- Run #120 (ID `50141019607`), commit `4823643c4d3da6747d8b861481af5cf9d1af399c`: SUCCESS.
- Pasaron los pasos de compilación nativa/Kotlin, APK debug, suite completa de tests, gates zero-network pre-build y post-build, marcado y publicación del artefacto.
- Artefacto Actions: `semaforo-debug-4823643c4d3da6747d8b861481af5cf9d1af399c`, 35.226.679 bytes; digest publicado por GitHub `sha256:f2f8eb5bc6b9e866150d3e87d79691c4f244607f075d2a29b582289cb4f041cf`.
- El cambio aplica la plantilla de chat GGUF/Qwen3 con prefijo de no-thinking, mantiene el validador estricto y añade instrumentación de offload/backend durante generación. CI verde no demuestra todavía respuesta válida de MedPsy ni offload Vulkan efectivo.
- Primer intento de ApkRunner: el enlace directo al artefacto privado de Actions devolvió HTTP 401. El APK se descargó mediante GitHub y se extrajo, pero el instalador remoto exigía una subida desde un shell local. Se detuvo el dispositivo sin consumir más tiempo.
- Próximo paso: publicación temporal y explícita del APK como asset de GitHub Release, solo para el commit marcado `[apkrunner-public]`; instalar y ejecutar la batería funcional en ApkRunner. Retirar el release temporal después de la prueba. No equivale a validación en Xiaomi.


## Prueba real Xiaomi — MedPsy Qwen3 y offload Vulkan (17-12-2026, 21:47 +0100)

- El usuario ejecutó en Xiaomi 13T Pro (Android 15/API 35) el APK 0.1.0-bunker (1), con el modelo `explainer.gguf` instalado (1.282.439.360 bytes) y SHA-256 verificado: `41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880`.
- MedPsy cargó correctamente en 4.776 ms y completó una inferencia en 138.057 ms. Generó 130 tokens, terminó por `EOG` (no por límite de tokens), con 0,941641 tokens/s. El evento técnico fue `medpsy/generation_validated code=ok`; no se registraron errores ni fallback.
- El diagnóstico confirma `chat_template_applied=true` y `no_think_prefix_added=true`. En esta ejecución ya no aparece el problema previo de razonamiento `<think>` en inglés ni la salida truncada. La corrección de plantilla Qwen3 queda validada en dispositivo real para esta ejecución.
- Evidencia Vulkan durante la generación: `last_generation_backend_initialized=true`, `vulkan_model_buffer_seen=true`, `gpu_layers_confirmed=LLAMA_LOAD_LOG_CONFIRMED`, registro de offload `29/29`. Es evidencia del uso del backend Vulkan y del offload registrado por llama.cpp; no extrapolarla a otros dispositivos/modelos.
- Discrepancia pendiente de aclaración: el snapshot informa `model_layers_total=28`, mientras el log de llama.cpp informa `gpu_layers_offloaded=29` y `gpu_layers_total_reported=29`. Revisar si ambos contadores usan convenciones distintas (p. ej. capas de bloque frente a capas/tensores de ejecución) y corregir etiquetas si no son comparables; no asumir error ni equivalencia sin revisar el código y el log original.
- Rendimiento aún insuficiente para interacción ágil: 0,94 tokens/s y 138 s para 130 tokens. No modificar todavía `n_predict`, contexto ni cuantización sin contrastar primero con `PLAN.md` y medir el coste de carga/inferencia de forma separada. La carga de modelo fue 4.776 ms.
- Privacidad/integridad del informe: no incluye datos clínicos ni salida cruda; JNI/modelo OK; no declara permiso INTERNET.
- Esta es una prueba funcional real del motor MedPsy y evidencia de Vulkan en el Xiaomi. No demuestra por sí sola la calidad semántica de la explicación, el cumplimiento de todas las reglas de salida más allá de la validación registrada, ni el comportamiento de otras funciones de la app.


## Runs #121–#122 — publicación temporal ApkRunner (17-12-2026)

- Run #121 (ID `50146425164`), commit `6073c88549fc4738ecc313b6b388a28bb02874f4`: SUCCESS. Validó el cambio inicial del workflow; no publicó Release porque el mensaje de ese commit no llevaba la marca `[apkrunner-public]`.
- Run #122 (ID `50146485653`), commit `53c6966af5b5784fa835d5b1e15a81ac47e37dd2`: SUCCESS. Compilación, suite completa, gates zero-network pre/post-build, marcado, publicación temporal y artefacto estándar: success.
- Release temporal creado: `apkrunner-53c6966af5b5784fa835d5b1e15a81ac47e37dd2`; APK `semaforo-debug-53c6966.apk`, 104.027.223 bytes, SHA-256 `bad6a0ef81a9630cd68219647dcdb67a18a7c7f383f9741bef7ff3f64b9b79d6`.
- ApkRunner Android 15 instaló y abrió el APK. Batería de humo: onboarding/perfil inicial, cuestionario trivalente, Panel, Historial, exportación PDF por SAF, generación y guardado del diagnóstico TXT, Ajustes y estado deshabilitado del Chat sin modelo instalado. El historial mostró el evento Perfil inicial; no se observó un evento de evaluación guardado en esta prueba.
- Resultado del cuestionario sintético: `INDETERMINADO`, cobertura mínima, pendiente de confirmar fecha de nacimiento. Se verificó que el dato de edad no se inventa. No es una prueba clínica.
- PDF `Semaforo-Biologico-Historial.pdf` apareció en Descargas (51,69 kB). El diagnóstico informó `Informe listo · 2679 caracteres` y el selector SAF guardó `Semaforo-Biologico-Diagnostico.txt`.
- Logcat filtrado por errores: sin líneas. ApkRunner: `No crashes so far`. El dispositivo remoto se detuvo al terminar. No se probó cámara, micrófono, MedPsy ni rendimiento Vulkan en ApkRunner; esos puntos se deben probar en el Xiaomi real.
- El Release es temporal y debe eliminarse ahora que la batería terminó. No reutilizar su URL para distribuciones permanentes.


## Auditoría de rendimiento MedPsy — previa al experimento (17-12-2026)

Alcance: lectura de `PLAN.md`, `CMakeLists.txt`, `engine_jni.cpp`, `NativeIA.kt`, `MedPsyExplainer.kt`, `AjustesActivity.kt`, Gradle y workflow en `main`. No se modificaron parámetros ni código de inferencia en esta auditoría.

### Hechos confirmados
- llama.cpp está fijado en `v1.1.1`; `GGML_VULKAN=ON`, `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`. CMake no define explícitamente `GGML_CPU_ARM_ARCH` ni `GGML_CPU_ALL_VARIANTS`; por tanto no hay evidencia en la configuración del proyecto de que el backend CPU se compile con dotprod/i8mm habilitados explícitamente.
- JNI fija `n_gpu_layers=99` y calcula `n_threads = min(hardware_concurrency, 4)` (con fallback 2 si no se informa); batch threads igual. En Xiaomi con más de cuatro hilos lógicos, la configuración efectiva actual es 4, no 1.
- `GGML_VK_DISABLE_F16` sí existe en el código oficial llama.cpp v1.1.1; se consulta al inicializar el dispositivo Vulkan. La variable debe establecerse antes de `llama_backend_init()` para que la comparación sea válida.
- El CMake de llama.cpp genera shaders Vulkan durante el build mediante `vulkan-shaders-gen` y `glslc`. Esto no descarta inicialización/compilación de pipelines del controlador en la primera inferencia.
- llama.cpp v1.1.1 expone `llama_perf_context()` (prompt eval y token eval) y `llama_perf_sampler()` (sampling). Es posible registrar esas duraciones sin almacenar prompts ni texto generado.
- El cronómetro JNI actual comienza antes de tokenizar y acaba después del bucle de generación; el dato `generation_ms` actual mezcla tokenización, primera evaluación del prompt, generación y sampling. No permite atribuir los 138.057 ms a generación pura.
- El contexto actual es 2048 y `N_PREDICT_EXPLICADOR=256`. Esto difiere del PLAN.md vigente, que especifica `n_ctx=4096` y `n_predict=160` para el explicador. No cambiarlo durante la fase de medición; registrar la desviación para resolverla tras el benchmark.
- La carga de modelo y la generación se ejecutan en llamadas distintas; Kotlin registra carga e inferencia totales. No hay medición específica de prompt-eval/sampling en el informe actual.

### Experimento pendiente (sin cambios de parámetros por defecto)
Implementar instrumentación diagnóstica que permita ejecutar el mismo caso de prueba y prompt con configuraciones aisladas: CPU (n_gpu_layers=0) 4 y 6 hilos; Vulkan (n_gpu_layers=99) 4 y 6 hilos; Vulkan con `GGML_VK_DISABLE_F16=1`. Registrar carga, tokenización, prompt-eval, token-eval, sampling, total, tokens/s, finish reason, hilos solicitados/efectivos, capas solicitadas/offload y primer/segundo pase. La configuración normal de la app debe permanecer sin cambios hasta comparar resultados reales en el Xiaomi.

### Orden confirmado
1. Rendimiento y benchmark controlado.
2. Calidad de salida: toggle de diagnóstico explícito para mostrar/copiar salida cruda solo en build debug, sin incluirla en el volcado técnico normal ni persistirla.
3. Contadores 28/29 (prioridad baja; usuario confirma que la diferencia corresponde benignamente a output layer).
4. Resto de tareas.

No se declara resuelto el rendimiento ni se atribuye el cuello de botella a CPU/Vulkan, hilos, ISA o shaders hasta tener comparaciones del mismo dispositivo y caso.


## Auditoría inicial del bloqueo de rendimiento MedPsy — 17-12-2026 22:xx +0100

- Se verificó el HEAD de main antes de modificar código: `db03578b1890f6fe91bc0f87bb3ed66de1ab676b` (commit documental de auditoría de rendimiento).
- Ruta real del proyecto Android: `proyecto-android/`; no existe `app/` en la raíz. Los fuentes activos están bajo `proyecto-android/app/src/main/`.
- Auditoría de `CMakeLists.txt`: llama.cpp v1.1.1, `GGML_VULKAN=ON`, `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`; no se fija `GGML_CPU_ARM_ARCH` ni se ven opciones explícitas dotprod/i8mm. No cambiar aún: primero medir baseline y revisar las opciones admitidas por la versión fijada.
- Auditoría de `engine_jni.cpp`: `n_gpu_layers=99`; `n_threads` y `n_threads_batch` se fijan en min(hardware_concurrency, 4), con fallback 2; no es un caso de 1 hilo salvo que el sistema informe un hardware_concurrency anómalo (se añadirá registro del valor efectivo). No existe parámetro para comparar CPU (0 capas) con Vulkan (99) ni 4 frente a 6.
- La medición actual envuelve toda la llamada a `llama_decode` en un único cronómetro: el primer decode procesa el prompt completo y los siguientes generan un token. No separa prompt-eval, generación ni muestreo. Se requiere instrumentación por fases sin guardar prompt ni salida.
- El build actual no tiene una opción diagnóstica para alternar `GGML_VK_DISABLE_F16`; se investigará cómo pasar la opción en la versión fijada y si requiere rebuild separado. No se cambiará el comportamiento por defecto sin comparar.
- La prueba Xiaomi del usuario confirma EOG/130 tokens/validador OK/Vulkan offload; baseline de referencia: carga 4.776 ms, inferencia 138.057 ms, 0,941641 tok/s, prompt 346 tokens. Se repetirá el mismo caso y la misma salida lógica; no se compararán ejecuciones con prompts distintos.
- Plan acordado: (1) añadir benchmark explícito y seguro para CPU n_gpu_layers=0 frente a Vulkan 99, hilos 4 y 6, orden alternado y mediciones desglosadas; (2) mantener los resultados en diagnóstico técnico sin PII ni datos clínicos; (3) toggle separado para mostrar/exportar salida cruda solo bajo acción explícita del usuario y advertencia, con exclusión por defecto; (4) revisar build ARM y shaders/F16 a partir de evidencia; (5) probar n_ctx 1024 solo como variable aislada si el prompt cabe.
- No se ha modificado el motor, el modelo, el validador ni los parámetros de producción en esta auditoría. Ningún benchmark CPU/Vulkan nuevo se ha ejecutado aún; requiere APK y dispositivo.


## Instrumentación de benchmark MedPsy — preparada para CI

- El JNI actual fija hasta 4 hilos; no es 1 por defecto. Se añade configuración temporal para CPU (0 capas GPU) o Vulkan (99), 4/6 hilos, contexto y desactivación F16 antes de inicializar el backend.
- Se separan tiempos de prompt-eval (primer decode), decodificación de tokens posteriores y muestreo; se conserva el tiempo total de inferencia.
- Ajustes incorpora ejecuciones individuales CPU 4/6, Vulkan 4/6 y Vulkan 4 con F16 desactivado. Todas usan el mismo caso sepsis, prompt y máximo de 256 tokens; se ejecutan por separado para evitar calentamiento acumulado.
- La salida cruda deja de volcarse automáticamente a Logcat/diagnóstico; solo se muestra o copia si el usuario activa expresamente el toggle, desactivado por defecto.
- El perfil normal se restablece tras cada ejecución. El snapshot técnico conserva la configuración y métricas de la última generación.
- Estado: cambio pendiente de CI y prueba real en Xiaomi. No hay resultados nuevos ni se ha cambiado el perfil normal.


- Revisión inmediata del diff: se corrigió la ubicación de los campos nuevos dentro del JSON de diagnóstico nativo (no en el bloque de variables globales); `backend_requested` ahora distingue CPU/Vulkan. El setter aplica y limpia `GGML_VK_DISABLE_F16` antes de la inicialización del backend.
- Se bloquea el lanzamiento de pruebas simultáneas desde Ajustes para evitar carreras sobre la configuración global del JNI. Pendiente verificar compilación en CI.


## Revisión de optimizaciones ARM en llama.cpp v1.1.1 — 17-12-2026

- La CMake upstream fijada define `GGML_CPU_ARM_ARCH` con valor por defecto vacío y `GGML_CPU_ALL_VARIANTS=OFF`. En el CMake de ggml-cpu, si no se activa `GGML_NATIVE`, ni se define `GGML_CPU_ARM_ARCH` ni `GGML_CPU_ALL_VARIANTS`, no se añade una arquitectura ARM explícita ni se construyen variantes runtime.
- Por tanto, el proyecto actual no demuestra que la ruta CPU compile dotprod/i8mm; tampoco se debe afirmar que esas instrucciones están ausentes del todo sin revisar el log real del compilador y los flags finales del runner.
- `GGML_CPU_ALL_VARIANTS` requiere `GGML_BACKEND_DL`; no se activará a ciegas porque el proyecto enlaza llama.cpp estáticamente. Para el Xiaomi 13T Pro se valorará una arquitectura fija compatible solo tras medir CPU y decidir si el APK debe seguir siendo portable a otros ARM64.
- Esta revisión es de la fuente upstream v1.1.1; no modifica CMake ni el binario.


## Runs de instrumentación de benchmark — seguimiento

- Commit `257a205270f84796de403b98a89b133ab3ae446a`; Run #125 (ID `50159534038`): FAILURE en compilación C++. El bloque de nuevas métricas quedó insertado por error junto a las declaraciones globales, provocando `expected unqualified-id` en línea 55 y referencias no declaradas a `g_last_tokens_per_second`. El fallo quedó localizado en el log; no llegó a tests ni gates del APK.
- Corrección en commit `a5ad42a01a2af6b3038b2ca28630b7a26334a98d`: mover el bloque de métricas al JSON de `nativeDiagnostics()` y distinguir `backend_requested=CPU|Vulkan`. Run #126 (ID `50159633327`): pendiente de resultado.
- Endurecimiento adicional en commit `4b27a744ee24e6ad72f57e86916c69ee57ba9605`: limpieza de la variable F16 al restablecer configuración y bloqueo de pruebas simultáneas. Run #127 (ID `50159829742`): pendiente de resultado.
- Ninguno de estos runs ha producido todavía un APK validado. No se debe instalar ni probar el commit fallido #125.


- Corrección de UI detectada al revisar el diff de #127: faltaba activar `pruebaEnCurso` al iniciar (la protección existía pero permanecía siempre falsa). Se activa antes de lanzar el hilo, y se hace Ajustes desplazable para que los controles de benchmark/copia sean accesibles en móvil. Se corrige el salto de línea de la ventana de salida cruda.
- Run #128 será el CI de esta corrección; #126 y #127 siguen pendientes al registrar esta nota.


- Run #126 (ID `50159633327`), commit `a5ad42a01a2af6b3038b2ca28630b7a26334a98d`: SUCCESS. Compilación Kotlin/C++, APK debug, suite completa de tests, gate zero-network pre-build y post-build, marcado y publicación: success. Artefacto `semaforo-debug-a5ad42a01a2af6b3038b2ca28630b7a26334a98d`, 35.228.258 bytes; digest `sha256:d8a51f687254f80290bdbc2580539b3305423ea9b09a6c469ac43ca20bd4f355`. Esta versión contiene la configuración CPU/Vulkan, hilos, F16 y métricas desglosadas, pero no incluye aún el guard de concurrencia y ajuste de entorno añadido en #127.


- Run #127 (ID `50159829742`), commit `4b27a744ee24e6ad72f57e86916c69ee57ba9605`: SUCCESS. Compilación, suite completa, gates zero-network pre/post-build, marcado y publicación: success. Artefacto `semaforo-debug-4b27a744ee24e6ad72f57e86916c69ee57ba9605`, 35.229.061 bytes; digest `sha256:474e63048f40999295ce36be288063acdfe93ffd8109774d9891ea8ba6b41f36`.
- Revisión posterior del diff detectó que el guard `pruebaEnCurso` se consultaba y se liberaba, pero no se activaba al inicio; además, los controles de Ajustes podían quedar fuera de pantalla en móviles. Corrección en commit `51278a7b417f6898187431c67cfd838e3cea638e`; Run #128 pendiente. No recomendar instalar #127 como APK final del benchmark hasta validar #128.


- Run #128 (ID `50160592566`), commit `51278a7b417f6898187431c67cfd838e3cea638e`: SUCCESS verificado en GitHub. Todos los pasos aplicables completados correctamente: gates zero-network pre/post-build, compilación C++/Kotlin, APK debug, suite completa de tests, marcado y publicación.
- Artefacto: `semaforo-debug-51278a7b417f6898187431c67cfd838e3cea638e`; 35.229.025 bytes; SHA-256 `f1d2143f0f43f152a6cd0e207d7fd146b94a52614a79bb3115baf58d5661e955`.
- Esta versión corrige la activación del guard de pruebas simultáneas y hace desplazable la pantalla de Ajustes. CI verde no equivale a prueba en Xiaomi. Próximo paso: batería comparativa CPU/Vulkan en el dispositivo y recogida de métricas por configuración.



## Batería automática de rendimiento MedPsy — 17-12-2026

- El usuario propuso sustituir los cinco botones de benchmark por una sola acción que ejecute todas las configuraciones y produzca un informe copiable. Se acepta como criterio de UX para experimentos acotados.
- En Ajustes se sustituyen los controles manuales CPU 4/6, Vulkan 4/6 y Vulkan F16 OFF por un único botón «Ejecutar batería completa de rendimiento» y una acción «Copiar informe completo» que se habilita al finalizar.
- Orden de ejecución alternado para reducir sesgo por orden: CPU 4, Vulkan 4, CPU 6, Vulkan 6, Vulkan 4 con F16 desactivado. Se reutiliza el mismo ResultadoTriaje sintético y el mismo prompt para las cinco configuraciones; contexto 2048 y greedy sin modificar los defaults de producción.
- Cada perfil inicializa/libera el motor y registra backend solicitado, capas GPU confirmadas/no observadas, hilos efectivos, carga, inferencia, prompt-eval, generación, sampling, tokens/s, finish reason, errores, fallback, snapshot nativo y estado térmico Android al inicio/fin. Pausa de 5 s entre perfiles; los perfiles restantes se omiten si Android informa estado térmico SEVERE o superior.
- El informe excluye salida cruda, prompt y medidas clínicas. Incluye ranking de tokens/s y mejor medición; copia íntegra mediante portapapeles. El botón queda bloqueado durante la batería para evitar ejecuciones simultáneas. Se restablece el perfil normal 99/0/2048/F16 normal y se libera el motor en finally.
- Commits de implementación en main: `69d9e30a9887eac078491954364322f2a1c4c758` (primera integración), `e5af78f8f3edef051dccb6d11448dd5715959ccc` (resumen comparativo/estado térmico) y `4a11480a8bd1ac00380be492eeb261a7f5ac2ab2` (corrección de cierre de clase detectada en revisión estática).
- Estado al registrar: pendiente de verificar el run CI asociado al último commit y de prueba real en Xiaomi 13T Pro. No instalar hasta confirmar CI verde. CI no demuestra rendimiento en dispositivo.
- Nota de ejecución: las cinco inferencias pueden tardar muchos minutos porque cada perfil vuelve a cargar el GGUF y el caso de referencia ha tardado ~138 s en Vulkan. Mantener el teléfono despierto y no usar otras funciones durante el benchmark. La lectura térmica es el estado térmico global de Android, no una temperatura exacta del chip.


- Ajuste adicional en commit `548c1e5b0fd7abaeb350d0a5f333fe023ed4871a`: pantalla permanece activa durante la batería, barra de progreso refleja el perfil en curso, estado térmico se registra también al finalizar cada inferencia y la restauración de configuración JNI queda protegida ante errores de enlace. Run #132 (ID `50165878205`) encolado/en curso al registrar; no hay resultado CI todavía.


## Benchmark MedPsy real en Xiaomi 13T Pro — 18-12-2026

Informe aportado por el usuario desde la batería automática V1. Dispositivo Xiaomi 23078PND5G, Android API 35. Modelo `medpsy-1.7b-q4_k_m-imat.gguf`, SHA256 esperado coincide con el configurado. Caso sintético sepsis, prompt de 346 tokens, contexto 2048, greedy, máximo 256 tokens. Estado térmico Android 0 al inicio y final de los cinco perfiles. Todas las inferencias terminaron EOG, fuente MEDPSY, sin fallback ni error.

| Perfil | Inferencia ms | tok/s | tokens generados | capas GPU |
|---|---:|---:|---:|---:|
| CPU 4 hilos | 741074 | 0.183517 | 136 | 0 |
| Vulkan 4 hilos | 63296 | 1.29551 | 82 | 29 |
| CPU 6 hilos | 262224 | 0.312714 | 82 | 0 |
| Vulkan 6 hilos | 55733 | 1.4713 | 82 | 29 |
| Vulkan 4 hilos F16 OFF | 65377 | 1.25426 | 82 | 29 |

- Mejor resultado medido: Vulkan 6 hilos, F16 normal, 1.4713 tok/s y 55.7 s de inferencia. Mejora ~13.6% frente a Vulkan 4 hilos (1.29551 tok/s), ~4.70x frente a CPU 6 hilos y ~8.02x frente a CPU 4 hilos.
- F16 OFF no ayuda: Vulkan 4 hilos F16 OFF queda ~3.2% por debajo de Vulkan 4 hilos normal.
- Vulkan real confirmado en ambas ejecuciones: 29 capas offloaded / 29 reportadas, buffer Vulkan visto, dispositivo Mali-G715-Immortalis MC11.
- CPU 4 hilos muestra anomalía de duración (741 s frente a 262 s con 6 hilos) y generó 136 tokens frente a 82 en los otros perfiles. Aunque el prompt y caso eran iguales, la salida greedy varió en longitud entre backends; la comparación tok/s es útil pero no garantiza igualdad de contenido/trabajo generado. Conviene conservar esta observación y repetir el perfil CPU 4 si vuelve a ser relevante.
- No se cambia todavía la configuración de producción: el benchmark es diagnóstico y el ganador es candidato a validar, no prueba suficiente para alterar defaults.
- Siguiente experimento recomendado: repetir Vulkan 6 hilos y Vulkan 4 hilos normal 3 veces con orden alternado, mismo caso, para medir dispersión y confirmar que la ventaja se mantiene. Después validar calidad/validador con las salidas generadas, sin relajar reglas ni modificar motor determinista.
- CI de la batería automática: Run #131 ID `50165789840` SUCCESS y Run #132 ID `50165878205` SUCCESS, ambos comprobados en GitHub. La prueba anterior en Xiaomi corresponde al usuario; no confundir CI con validación en dispositivo.

## Benchmark MedPsy V2 — seis inferencias Vulkan — 18-12-2026

- El usuario ejecutó la batería V2 en Xiaomi 23078PND5G / Android API 35 con el GGUF MedPsy esperado (41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880), mismo caso sintético sepsis, prompt de 346 tokens, contexto 2048, greedy y máximo 256 tokens. Las seis pruebas terminaron EOG, fuente MEDPSY, sin fallback ni error, estado térmico Android 0 al inicio y final.
- Vulkan 4 hilos solicitados: media 1.3843 tok/s, mediana 1.4150, desviación 0.0461, rango 1.3192–1.4187 (7.19% de la media).
- Vulkan 6 hilos solicitados: media 1.6010 tok/s, mediana 1.6125, desviación 0.0476, rango 1.5378–1.6528 (7.18% de la media).
- Ventaja observada de 6 hilos: +15.66% de media. Generation compute medio: 81.47 s (4 hilos) frente a 58.70 s (6 hilos), pero la longitud generada varió y no se debe comparar solo latencia total.
- La variabilidad de ambos perfiles es muy parecida; la ventaja de 6 hilos se repite en las tres mediciones. Vulkan sigue confirmado por log de carga: 29/29 capas offloaded, buffer Vulkan y Mali-G715-Immortalis MC11.
- Hallazgo crítico de instrumentación: effective_threads no coincide siempre con hilos_solicitados: perfiles 4 hilos registraron 6,6 y 4; perfiles 6 hilos registraron 6,4 y 6. Esto impide afirmar que cada medición representa exactamente la configuración pedida.
- Revisión del código actual en engine_jni.cpp: configureBenchmark() guarda el valor en g_bench_threads; initEngine() lo copia directamente a cparams.n_threads y a g_last_effective_threads. En ejecución aislada esos valores deberían coincidir. Además, MedPsyExplainer.explicar() libera el motor en su bloque finally antes de que AjustesActivity llame a diagnosticoNativo(). El diagnóstico usa variables globales compartidas y no devuelve una instantánea atómica vinculada a esa inferencia. Las banderas chat_template_applied y last_generation_backend_initialized aparecen falsas en cinco snapshots pese a inferencias MEDPSY EOG, y verdaderas solo en el último; es evidencia adicional de que el snapshot puede no corresponder de forma coherente a la inferencia recién medida.
- Hipótesis principal a verificar: otra operación del motor puede intercalarse entre configuración, inferencia, liberación y lectura de diagnóstico, sobrescribiendo las métricas globales; también debe comprobarse que el APK instalado corresponde al commit de la batería. No atribuir aún la diferencia de rendimiento exclusivamente al número de hilos.
- Próximo trabajo: auditar todos los puntos de uso de NativeIA y los servicios/tareas en segundo plano; diseñar exclusión mutua de toda la secuencia benchmark (configurar → cargar → formatear → generar → capturar snapshot → liberar) o capturar un resultado nativo inmutable antes de liberar el motor. Añadir comprobación explícita de que effective_threads == requested_threads; marcar la repetición como inválida si no coincide. No cambiar defaults de producción ni el motor determinista/validador hasta resolverlo.
- CI de la batería V2: commit ca7f5dacf93e6dd71320fd4781f897481b70b459, Run #134 (ID 50282520646) SUCCESS; compilación, suite y gates del workflow completados. Artefacto semaforo-debug-ca7f5dacf93e6dd71320fd4781f897481b70b459, 35,244,255 bytes, SHA-256 09a4838cc7b80cf7e170390877c196938f9ae1bf8165fbef669720a34627eace. Run #133 (ID 50282484838) del commit intermedio e5079f86aba240f18f527d8e91595bd2eeae24ba terminó FAILURE; la versión final es la de #134. CI verde no equivale a validación funcional ni de rendimiento en el Xiaomi.


## Corrección de integridad de sesiones MedPsy y benchmark V3 — 18-12-2026

- Auditoría de llamadas Kotlin: las llamadas al motor generativo (initEngine, formatQwen3NoThinkingPrompt, generate, freeEngine) están concentradas en MedPsyExplainer; AjustesActivity configura el benchmark. PercepcionService, VoiceAnalysisActivity, VisionCapturer y AudioClinicoActivity usan únicamente funciones DSP de audio/visión, no cargan ni generan con MedPsy.
- Se confirmó que formatQwen3NoThinkingPrompt() ya estaba protegido por g_mutex; no se duplicó ese bloqueo. El problema no era una ausencia de mutex JNI por llamada, sino que los bloqueos JNI individuales no hacían indivisible toda la sesión Kotlin.
- NativeIA.engineSessionLock serializa la secuencia completa. MedPsyExplainer mantiene el bloqueo desde la carga hasta la captura del diagnóstico y la liberación. La batería toma el mismo bloqueo al configurar el perfil y ejecutar cada inferencia.
- Explicacion ahora transporta diagnosticoNativo, capturado antes de freeEngine(). El finally abarca también el fallo de plantilla/prompts vacíos, que antes podía retornar antes del bloque de liberación.
- JNI registra la configuración activa (GPU, hilos, contexto y F16). Si se solicita reutilizar un motor ya activo con una configuración distinta, rechaza la operación con ENGINE_CONFIG_MISMATCH en lugar de devolver éxito silenciosamente. El snapshot incorpora hilos activos y solicitados.
- Nueva validación BenchmarkIntegrity: exige snapshot tomado con motor/backend activos, plantilla y no-think confirmados, Vulkan y offload completo, EOG, ausencia de error, tokens y TPS válidos, y coincidencia exacta de hilos solicitados/efectivos. Una repetición inválida se muestra como INVALIDO_INTEGRIDAD y queda excluida de medias/rankings.
- Tests añadidos: snapshot íntegro, mismatch de hilos, snapshot post-liberación y offload Vulkan incompleto. No se modifican el motor determinista, Safety Gate, validador clínico, modelo ni parámetros de producción; el perfil de trabajo se mantiene Vulkan 6 hilos.
- Estado CI de esta revisión: superado en Run #138 (compilación Kotlin/C++, suite unitaria y gates zero-network). Aún no hay prueba real en Xiaomi de esta instrumentación.


- Revisión previa al primer CI: se endureció además la admisión de resultados para exigir fuente MEDPSY (un JSON nativo EOG no basta si el validador de salida terminó en fallback). La limpieza del motor en la ruta catch del benchmark también usa el bloqueo de sesión compartido.

- Ajuste de ciclo de vida antes de cerrar CI: el explicador solo llama a freeEngine() si initEngine() devolvió éxito. Los fallos de inicialización ya limpian los recursos parciales en JNI; así se evita una segunda llamada a llama_backend_free() tras un init fallido. Los fallos posteriores a una carga correcta (incluida plantilla vacía) sí liberan siempre el motor.


- Run #136 (ID 50290389586), commit fb798be5bf49f089c6cc40fd75f8acec05cdaf3e: FAILURE en compileDebugKotlin. Error exacto: MedPsyExplainer.kt:164, función con block body requería expresión return. Los gates de fuente zero-network y preparación del runner sí pasaron; APK, tests y gate binario se omitieron. Corrección: añadir return al resultado de la expresión try/catch/finally de explicarEnSesion(). Run #137 (ID 50290530308) se lanzó para el commit 88aa573, pero contiene la misma línea; queda como ejecución intermedia, no entregable.


- Run #137 (ID 50290530308), commit 88aa5737698bcd3cdf9723e830b197c667d8663e: FAILURE en compileDebugKotlin por el mismo error de return documentado en #136. No se generó APK; corregido en 30fe59cc.
- Run #138 (ID 50290852323), commit 30fe59ccab2040b36331ccee3b85f3dc181eb80e: SUCCESS verificado. Compilación Kotlin/C++, suite completa de tests unitarios y gates zero-network de fuente y APK completados correctamente; artefacto publicado.
- Artefacto Run #138: semaforo-debug-30fe59ccab2040b36331ccee3b85f3dc181eb80e, 35,248,013 bytes, SHA-256 e700436d5a50c4cda04b0f8b3c9a1cb06a9f2547ae140f6fa5b6c527600517a5. Descarga disponible desde la pestaña Artifacts del run #138.
- Alcance de validación: este CI demuestra compilación, tests y auditoría de red del APK. No demuestra todavía rendimiento, estabilidad de inferencia ni coincidencia real de hilos en el Xiaomi 13T Pro; la batería V3 de seis inferencias deberá ejecutarse en el dispositivo después de instalar esta versión.

- APK extraído del artefacto #138 y verificado por SHA-256 local: e853fc59be0294698255a1fbb34df95b6fb497cbbbc9411b67870885337930fb. Archivo directo preparado para instalación en el Xiaomi.


## Ajuste de liberación nativa del benchmark — 18-12-2026

- Revisión adicional de los puntos de uso de NativeIA: PercepcionService, VoiceAnalysisActivity, VisionCapturer y AudioClinicoActivity solo llaman a los analizadores DSP de audio/visión; no inicializan ni liberan el motor generativo MedPsy.
- Detectada doble liberación en AjustesActivity: MedPsyExplainer ya es propietario del ciclo de vida y ejecuta freeEngine() en finally tras una inicialización correcta, pero el catch y el finally externos de la batería volvían a llamar freeEngine(). En JNI, freeEngine() invocaba llama_backend_free() incluso cuando el contexto ya estaba liberado. Se elimina la liberación duplicada; MedPsyExplainer mantiene la propiedad del motor y AjustesActivity restaura únicamente el perfil normal 99/0/2048/F16 normal.
- Se mantiene el bloqueo compartido engineSessionLock alrededor de configuración + explicación + snapshot. No se modifican Vulkan 6 hilos provisional, motor determinista, Safety Gate, validador clínico ni modelo.
- Commit de corrección: 44b6a4cc44644a189a668362054ac23fbc61f941. CI pendiente de ejecución/verificación; no instalar hasta confirmar el resultado. La prueba real de la batería V3 sigue pendiente en Xiaomi.


## Benchmark MedPsy V3 — validación en Xiaomi tras corregir ciclo de vida — 18-12-2026

- El usuario ejecutó la batería V2 de seis inferencias en el Xiaomi 23078PND5G / Android API 35, con el modelo `medpsy-1.7b-q4_k_m-imat.gguf` y SHA-256 esperado coincidente (`41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880`). Mismo caso sintético sepsis, mismo ResultadoTriaje/prompt (346 tokens), contexto 2048, greedy, máximo 256 tokens y orden alternado 4,6 / 6,4 / 4,6.
- Las seis ejecuciones fueron COMPLETADO, integridad VALIDA/OK, fuente MEDPSY, fallback NONE, finish EOG, last_error NONE. Estado térmico Android 0 al inicio y final de cada inferencia.
- Vulkan confirmado en las seis: compilado y disponible, buffer Vulkan visto, 29/29 capas offloaded; dispositivo `Vulkan0: Mali-G715-Immortalis MC11`.
- **La anomalía de hilos de la V2 anterior desaparece:** en las tres ejecuciones solicitadas a 4 hilos, `effective_threads=4`; en las tres solicitadas a 6, `effective_threads=6`. Los campos `active_threads`, `threads_requested` y `last_generation.effective_threads` de cada snapshot coinciden.
- Los seis snapshots son coherentes con la inferencia correspondiente: motor y backend inicializados, última carga correcta, generación backend inicializado, plantilla ChatML aplicada y prefijo no-think añadido. Los valores del snapshot de última generación coinciden con las métricas de la ejecución.
- Vulkan 4 hilos: 1.75077, 1.40723 y 1.41608 tok/s; media 1.5247, mediana 1.4161, desviación estándar poblacional 0.1599, rango 1.4072–1.7508 (22.53% de la media).
- Vulkan 6 hilos: 1.80879, 1.69630 y 1.52461 tok/s; media 1.6766, mediana 1.6963, desviación estándar poblacional 0.1169, rango 1.5246–1.8088 (16.95% de la media).
- Ventaja de Vulkan 6 frente a Vulkan 4: +9.96% por media y +19.79% por mediana. En las tres comparaciones emparejadas, 6 hilos obtuvo mayor tok/s: +3.31%, +20.55% y +7.66%, respectivamente. La dispersión es todavía apreciable, especialmente en Vulkan 4; conviene considerar la muestra pequeña (n=3) y no extrapolar el resultado a otros dispositivos.
- Desglose temporal: prompt-eval medio prácticamente igual (10.79 s en 4 hilos; 10.71 s en 6) y sampling medio también similar (4.21 s frente a 4.17 s). El tramo generation-compute acumuló 217.63 s para 396 tokens en Vulkan 4 (549.57 ms/token) y 178.84 s para 378 tokens en Vulkan 6 (473.11 ms/token): rendimiento de cómputo de generación agrupado de 1.820 frente a 2.114 tokens/s, +16.16% a favor de 6 hilos. En las tres parejas, el coste compute por token fue menor con 6 hilos (+4.30%, +17.40% y +17.44% de mejora). Esto localiza la diferencia principalmente en el decode por token, no en prompt-eval ni sampling; sigue siendo una muestra pequeña y no identifica por sí sola la causa de bajo rendimiento absoluto.
- La longitud generada varió (Vulkan 4: 130/130/136 tokens; Vulkan 6: 130/166/82). El indicador tok/s normaliza parcialmente la diferencia de longitud, pero no demuestra equivalencia semántica/calidad de las respuestas; no se aportó salida cruda y no se ha auditado aquí la calidad de cada generación.
- Conclusión: la comparación de hilos ya es interpretable y Vulkan 6 mantiene la ventaja en esta muestra. Se conserva Vulkan 6 como perfil de trabajo provisional; no se cambia el motor determinista, Safety Gate, validador clínico ni otros parámetros de producción.
- Esta es una prueba real aportada por el usuario en Xiaomi. No confundirla con CI. El CI de la instrumentación/ciclo de vida corresponde al Run #139 (ID `50314814598`), SUCCESS, sobre el commit `44b6a4cc44644a189a668362054ac23fbc61f941`; compilación, tests y gates zero-network completados. Artefacto publicado: `semaforo-debug-44b6a4cc44644a189a668362054ac23fbc61f941`, 35,248,062 bytes, digest ZIP `sha256:6f92f11194d8689c287a6198c802b751d43aae1d0652a9dbbf1368c3b2b8c954`.
- Siguiente paso: mantener Vulkan 6 como configuración provisional y auditar el coste real de generación (especialmente separación prompt-eval/generation-compute/sampling y el efecto de longitud/terminación), sin tocar el motor clínico ni activar optimizaciones ARM no medidas. Cualquier cambio de configuración de producción requerirá prueba funcional y de calidad independiente.

## Benchmark MedPsy V3 — cierre Vulkan 6 vs 8 hilos — 18-12-2026

- El usuario ejecutó en Xiaomi 23078PND5G / Android API 35 seis inferencias con el modelo esperado (medpsy-1.7b-q4_k_m-imat.gguf, SHA-256 41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880), mismo caso sintético, mismo ResultadoTriaje/prompt de 346 tokens, contexto 2048, greedy y máximo 256 tokens. Orden alternado: 6,8 / 8,6 / 6,8.
- Las seis ejecuciones terminaron COMPLETADO, integridad VALIDA/OK, fuente MEDPSY, sin fallback, EOG y last_error NONE. Vulkan confirmado en las seis con 29/29 capas offloaded y dispositivo Mali-G715 Immortalis MC11. Hilos efectivos coincidieron con los solicitados (6 o 8). Estado térmico Android 0 al inicio y final.
- Vulkan 6 hilos: 1.63908, 1.51916 y 1.65414 tok/s; media 1.6041, mediana 1.6391, desviación estándar 0.0604, rango 1.5192–1.6541 (8.41% de la media).
- Vulkan 8 hilos: 1.68887, 1.84626 y 1.81976 tok/s; media 1.7850, mediana 1.8198, desviación estándar 0.0688, rango 1.6889–1.8463 (8.82% de la media).
- Ventaja de 8 hilos: +11.27% en media tok/s; ganó en las tres comparaciones emparejadas. Generation-compute agrupado: 177100.4 ms / 360 tokens = 491.95 ms/token (2.0327 tok/s) con 6 hilos; 148339.5 ms / 348 tokens = 426.26 ms/token (2.3460 tok/s) con 8 hilos. Mejora compute por pareja: +14.79%, +13.10% y +12.05%.
- La longitud generada varió entre 82 y 142 tokens. La comparación de tok/s y coste compute/token reduce el efecto de esa variación, pero esta batería no evalúa equivalencia semántica ni calidad de las respuestas. No se aportó salida cruda ni historial clínico.
- DECISIÓN: cerrar la comparación de hilos y adoptar Vulkan con 8 hilos como configuración predeterminada de MedPsy en este dispositivo/perfil. No realizar más benchmarks ni optimizaciones de rendimiento en esta fase. La decisión se basa en esta muestra n=3 por perfil y no se extrapola a otros dispositivos.
- Cambio aplicado en engine_jni.cpp: el valor por defecto de hilos pasa a min(8, hardware_concurrency) (8 si el sistema no informa de concurrencia), tanto al validar la configuración activa como al crear el contexto llama. Los perfiles explícitos del benchmark siguen usando los hilos solicitados. No se modifica el motor determinista, contrato 1.3.0, Safety Gate, validador clínico ni parámetros de contexto/muestreo.
- Commit del cambio de configuración: bd1b87eb1a5c4d4e0d2ad6a06520d0d895211618. CI de este commit pendiente de verificación.
- La propuesta UX para tiempos largos (explicación cancelable, texto fijo rápido y explicación completa con aviso de duración) queda como mejora pendiente, no implementada ni validada.
- Cierre de la línea de rendimiento: el siguiente trabajo se centra en auditoría end-to-end de la aplicación en el Xiaomi: onboarding → datos → evaluación determinista → resultado → historial. CI verde no sustituye esa prueba física; el estado del flujo debe clasificarse con evidencia como funcional, parcial, simulado o pendiente.

 
## Matriz de cierre — estado vigente tras runs #156–#163

| Bloque | Estado actual | Evidencia / pendiente |
|---|---|---|
| MedPsy 6 vs 8 hilos | CERRADO | Benchmark V3 físico; Vulkan 8 adoptado. Commit `bd1b87e`, run #144 SUCCESS; guard de default en `bd80b35`, run #146 SUCCESS. Sin más tuning en esta fase. |
| UX MedPsy (básica/completa/cancelar/diagnóstico) | CERRADO técnicamente | Commit `34a64c5`, run #147 SUCCESS; corrección de carrera en `7b884d4`, run #149 SUCCESS. Prueba real de latencia/cancelación aún en cola Xiaomi. |
| Integración pantallas/controlador/repositorios | PARCIAL | Flujo principal conectado parcialmente. Chat sigue deshabilitado sin callback de envío. Ajustes ya ejecuta borrado total con doble confirmación (CI #162/#163); falta prueba real de borrado y recorrido de navegación/persistencia en Xiaomi. |
| Ciclo ROJO/reevaluación | CERRADO TÉCNICAMENTE (#160/#161) | Commit `9f423f9`, run #160 SUCCESS en el segundo intento; test/comentario CURB65 `24baf23`, run #161 SUCCESS en el intento 4. Persiste el conjunto de disparadores originales, acumula reglas añadidas durante el episodio, exige acción explícita y reevaluación completa; legacy sin IDs no cierra por reevaluación. Prueba física en cola. |
| Estados UI obligatorios | PARCIAL | Commit `11a2a70`, run #156 SUCCESS: prioridad de abstención por edad, separación de medidas caducadas/vigentes, perfil persistido en vacío y timeout MedPsy de 180 s. Faltan pruebas sistemáticas Compose/Robolectric y modo ampliado. |
| Historial/tendencias/PDF | PARCIAL | Exportador PDF y pantallas presentes; falta prueba de generación y comprobar el recorrido/persistencia completo. |
| OCR/BLE | PARCIAL / AUSENTE | OCR parser extraído y probado: commit `8c0c3e2`, run #157 SUCCESS. Falta validar cámara/persistencia y hardware. BLE no tiene implementación de producto ni perfil GATT definido. |
| Borrado total | CERRADO TÉCNICAMENTE (#162/#163) | `BorradoTotalLocal` detiene servicio, libera motor, elimina SQLCipher/alias Keystore, GGUF, logs, SharedPreferences, archivos internos, cache, noBackup y almacenamiento externo propio. Doble confirmación; el coordinador continúa y reporta fallos. Runs #162/#163 SUCCESS. Prueba física de eliminación/reinicio sigue en cola Xiaomi. |
| Textos fijos/validador/chat | PARCIAL | Parser estricto MedPsy cerrado técnicamente en run #159; textos fijos con tests. Chat deshabilitado; no se considera integrado. |
| Parser MedPsy | CERRADO TÉCNICAMENTE | Commit `473a129` + corrección de tests `d8b1add`; run #159 SUCCESS. Gramática JSON estricta, campos/tipos, límites, decimales, fences/prosa, think, cifras, colores, dosis, idioma y literal VERDE. |
| Documentación/matriz | CERRADO en este commit | README, PLAN y esta matriz sincronizados con el estado verificado, no con la arquitectura objetivo. |

### Cola exclusiva de validación en dispositivo (no ejecutar en esta fase)

- Recorrido real Xiaomi: onboarding → datos → evaluación → resultado → historial.
- ROJO real: banner 112, episodio abierto, acuse y cierre por reevaluación; confirmar UX SG-014-bis.
- OCR/BLE contra hardware real; BLE solo tras definir dispositivo/perfil GATT.
- Cámara/micrófono reales, permisos y borrado efectivo.
- Revisión de salida cruda, latencia y cancelación de MedPsy.

### Regla de cierre

Ningún bloque se marca CERRADO solo por existir una pantalla o compilar. Para los cierres sin dispositivo se exige implementación, tests y CI verde; las pruebas físicas se etiquetan separadamente.



## Ciclo de vida ROJO — ampliación de contrato y tests — en CI

- El estado persistido ahora incorpora explícitamente `tipoAcuse`, `acuseMs`, `cierreMs` y `cerradoPor`; los eventos antiguos se leen mediante compatibilidad con `timestampMs` y `motivoCierre`.
- El acuse de la UI se registra como `tipoAcuse=LECTURA`.
- La política pura separa decisión de cierre del motor clínico: requiere acuse; una reevaluación válida VERDE/AMARILLO gana al fallback si coinciden; si no hay reevaluación válida, el fallback se activa 24 h desde `acuseMs`.
- Tests unitarios añadidos para ausencia de acuse, reevaluación, ROJO/invalidez, límite de 24 h y desempate.
- SG-014-bis existente y sus tests de triaje no se han modificado. La UX específica de confirmación de anticoagulantes queda pendiente de integración en pantalla.
- Run #148 (ID `50358126955`), commit `4615acdef26f510751854d7690835790bfd02b11`: SUCCESS verificado; compilación, suite unitaria completa y gates zero-network de fuente/APK superados. La política y persistencia quedan cerradas técnicamente; siguen pendientes reconstrucción de eventos y UX SG-014-bis.


## UX MedPsy cancelable — cierre técnico de implementación — 18-12-2026

- Commit `34a64c516870fffcfbb0ecb15c62bec870d00eee`, run #147 SUCCESS: compilación Kotlin/JNI, suite unitaria completa y gate zero-network APK superados.
- Incluye texto fijo básico inmediato, explicación completa con aviso de duración, salida cruda bajo toggle etiquetado, cancelación nativa mediante bandera atómica sin esperar al mutex de inferencia, y tests de estados generar/cancelar/fallback/éxito.
- Corrección adicional: estado CANCELANDO bloquea reinicio hasta que el hilo nativo termina; evita que una segunda solicitud borre la señal de cancelación de la primera. El estado MedPsy se conserva al refrescar el snapshot de pantalla.
- Corrección commit `7b884d4966db17f05f41dd7ba2201e1ff86e7c2f`; Run #149 (ID `50358423686`): SUCCESS verificado. Compilación, suite unitaria completa y gates zero-network de fuente/APK superados.
- Validación física de latencia/cancelación en Xiaomi: queda en la cola de dispositivo; no se ha ejecutado.


## Sincronización documental y confirmación de runs — 18-12-2026

- Se sincroniza `README.md` con el estado verificado: perfil Vulkan 8 hilos, UX MedPsy implementada y aprobada por CI, limitaciones conocidas y cola física.
- `PLAN.md` queda identificado explícitamente como arquitectura objetivo y no como inventario de funciones ya implementadas. Se añade una sección de estado vigente con los cierres CI y las ausencias conocidas.
- La matriz de este `AVANCES.md` sustituye la matriz anterior. Se corrigen los estados de UX MedPsy y del ciclo ROJO a la luz de los runs #147–#149, manteniendo su validación física pendiente.
- Run #148 — commit `4615acdef26f510751854d7690835790bfd02b11`: SUCCESS. Pasos de compilación, tests unitarios y gates zero-network completados.
- Run #149 — commit `7b884d4966db17f05f41dd7ba2201e1ff86e7c2f`: SUCCESS. Pasos de compilación, tests unitarios y gates zero-network completados.
- Esta actualización documental no altera código de aplicación, motor determinista, contrato 1.3.0, Safety Gate ni modelo.


## Integración UI — eliminación de acciones aparentes — en CI

- Se retiró Chat de la navegación y se eliminó el callback de envío vacío. La funcionalidad no se anuncia ni se puede abrir desde el menú hasta que exista una implementación real.
- Se retiró el Toast que afirmaba que los eventos estaban cifrados sin que la acción demostrara ese hecho. Ajustes presenta ahora una nota no interactiva que informa de que la gestión completa y el borrado total no están disponibles.
- Se añadió `SemaforoNavegacionTest` para fijar las únicas secciones expuestas: Panel, Historial y Ajustes.
- Esta corrección no implementa chat, administración de datos ni borrado; evita ofrecer acciones engañosas mientras esos bloques sigan pendientes.


## UX SG-014-bis — confirmación de anticoagulantes en banner ROJO — en CI

- El banner pregunta «¿Tomas anticoagulantes ahora?» únicamente cuando el motor devuelve ROJO, hay sangrado activo y el sanitizador exige confirmación por ausencia/caducidad.
- «Sí»: guarda una confirmación manual reciente; no registra acuse, por lo que el episodio permanece abierto bajo SG-014.
- «No»: guarda una confirmación manual reciente y registra el acuse implícito `IMPLICITO_RESPUESTA_ANTICOAGULANTES`; la reevaluación posterior sigue gobernada por la política ROJO existente.
- «No lo sé»: no guarda dato ni acuse; el ROJO y la pregunta permanecen. El botón 112 sigue visible en todas las variantes.
- La política permite solo `LECTURA` y `IMPLICITO_RESPUESTA_ANTICOAGULANTES` como tipos de acuse; se añaden tests puros para la condición de aparición y los valores permitidos.
- No se modifican Safety Gate, motor determinista ni contrato 1.3.0. El bloque sigue parcialmente abierto hasta CI verde y validación de persistencia/reconstrucción; pruebas físicas en Xiaomi permanecen en cola.


## Verificación UX SG-014-bis y sincronización — 18-12-2026

- Commit `fc5617385824a2da513c1b17bf95017e45549465`, run #151 (ID `50362345713`): **SUCCESS**. APK debug compilada, suite unitaria completa y gates zero-network de fuente/APK superados; publicación completada.
- La UX muestra la pregunta solo para ROJO + sangrado activo + confirmación de anticoagulantes ausente/caducada. «Sí» guarda sin acuse; «No» guarda y registra acuse implícito; «No lo sé» no escribe ni acusa. El 112 permanece visible.
- Se sincroniza README y PLAN con el comportamiento real, y se corrige la semántica documentada de «No lo sé» para no afirmar que se borra un valor histórico persistente.
- El ciclo ROJO se mantiene PARCIAL: faltan tests puros de reconstrucción de eventos y demostrar la condición de cierre basada en todas las reglas disparadoras originales evaluables y no disparadas. No se toca Safety Gate ni el motor en esta actualización.


## Reconstrucción determinista de episodios ROJOS — CERRADA TÉCNICAMENTE (CI #152)

- La consulta de eventos usa `ORDER BY fecha DESC, id DESC` para resolver empates de inserción de forma estable.
- Se extrae un reductor puro que ordena por fecha/id, selecciona el último evento de estado y asocia un acuse solo al mismo `episodioId`.
- El reductor conserva compatibilidad con cierres legacy (`timestampMs` y `motivoCierre`), recupera `acuseMs` y `tipoAcuse` del evento de acuse o del evento de cierre y calcula la ventana ROJO reciente de 72 h.
- Tests añadidos para episodio abierto, acuse implícito vinculado, acuse de otro episodio, empate de ID, cierre legacy, expiración del chip y lista vacía.
- No se cambia el motor ni Safety Gate. Sigue abierta la demostración de que una reevaluación válida comprueba todas las reglas disparadoras del episodio original antes del cierre.


## Cierre CI de reconstrucción ROJO — 18-12-2026

- Commit `946982a13a7c45d86ed8b90723b9e323d80baa99`, run #152 (ID `50363650836`): **SUCCESS**. APK debug compilada, suite unitaria completa y gates zero-network de fuente/APK superados; publicación completada.
- La reconstrucción pura y los tests de asociación de acuse, desempate por ID, compatibilidad legacy y ventana de 72 h quedan cerrados técnicamente.
- Nota histórica anterior a los commits #160/#161: entonces faltaba conservar y reevaluar el conjunto completo de reglas. La limitación quedó cerrada técnicamente por #160/#161; no se modificaron motor, Safety Gate ni contrato 1.3.0.


## Estados UI — corrección de prioridad y timeout — CI #156

- Commit `11a2a70982d015cda4f7bf5992b7cce1d3a02660`, run #156 (ID `50366748724`): **SUCCESS**.
- Ajusta la prioridad de `ABSTENCION_MENOR`, la presentación separada de medidas vigentes/caducadas y la conservación del perfil en el estado vacío.
- Timeout del explicador MedPsy fijado en 180 s; el texto fijo sigue disponible y la explicación completa se desactiva si no hay modelo.
- La CI confirma compilación APK, suite unitaria y gates zero-network. No añade una suite Compose/Robolectric completa ni valida tiempos reales en el Xiaomi.
- Estado del bloque UI: PARCIAL.

## OCR — extracción del parser de vitales — CI #157

- Commit `8c0c3e2e4738a5d1e23133be1464dc2fb5a7d010`, run #157 (ID `50367288374`): **SUCCESS**.
- Extraído `OcrVitalParser.kt` como parser puro, sin cambiar las expresiones regulares existentes para tensión arterial y pulso.
- Seis tests unitarios cubren presión+pulsación, espacios/unidades en mayúsculas, ausencia de valores como null, pulso aislado, primera coincidencia y rechazo de unidad no admitida.
- `ImportadorOCRActivity` usa el parser y conserva el flujo de confirmación manual antes de persistir.
- Cierre técnico limitado al parser; no demuestra OCR real por cámara ni hardware. Persistencia completa y prueba física siguen pendientes.

## Parser estricto MedPsy — implementación y corrección de tests — runs #158/#159

- Commit de implementación `473a1299bfa5a5d47f504e9632f6cbd1e41773b1`; run #158 (ID `50374450113`): **FAILURE**. La APK compiló; fallaron dos expectativas de tests: prosa externa tras el JSON (comportamiento admitido por el extractor) y un texto decimal que no alcanzaba el umbral de idioma.
- Añade una comprobación de gramática JSON estricta con objeto raíz, consumo completo, límite de profundidad y rechazo de comas finales/sintaxis incompleta antes de usar `JSONObject`.
- Exige `explicacion` y `recomendaciones` con tipos correctos; la lista de recomendaciones puede estar vacía y no superar cinco elementos. `preguntas_sugeridas` es opcional, pero si existe debe ser un array de cadenas.
- Aplica prohibiciones y validaciones a explicación, recomendaciones y preguntas; conserva los decimales al comparar cifras; limita explicación a 500 caracteres/cuatro frases y exige el literal oficial de VERDE.
- Dependencia `org.json:json:20250517` añadida solo a tests locales; el APK usa el `org.json` de Android. No añade red ni dependencias runtime.
- Corrección de tests commit `d8b1add0d3722cc2c060cf79d65b2c93b86f1a17`; run #159 (ID `50375544472`): **SUCCESS**. APK debug, suite unitaria y gates zero-network completados.
- Estado: CERRADO TÉCNICAMENTE por CI. No implica validación semántica clínica ni prueba física de la calidad del modelo.


## Corrección de expectativas del parser MedPsy — CI #159

- Commit `d8b1add0d3722cc2c060cf79d65b2c93b86f1a17`; run #159 (ID `50375544472`): **SUCCESS**.
- El extractor acepta prosa/fences exteriores y analiza estrictamente el objeto JSON aislado; el test se ajustó para fijar ese comportamiento, manteniendo el rechazo de comas finales.
- La frase de prueba decimal se amplió para superar el umbral de idioma, sin relajar la comparación exacta de cifras originales.
- La compilación APK, suite unitaria y gates zero-network finalizaron SUCCESS.

## Reevaluación explícita y trazabilidad de disparadores ROJOS — CI #160 SUCCESS

- Commit `9f423f97a471923ca155bb3fef6789219e339d24`; run #160 (ID `50376644486`): **SUCCESS en el intento 2**. El intento 1 falló antes de compilar por descarga temporal de `spa.traineddata`.
- Se persisten los IDs de todas las reglas Safety Gate disparadas o scores cuyo `nivelMin` produjo ROJO; los eventos de actualización acumulan el conjunto dentro del mismo `episodioId`.
- Nueva política pura comprueba dependencias de cada regla original. No permite reevaluación completa con IDs legacy ausentes, identificadores desconocidos, entradas faltantes, reglas que siguen activas o un nuevo disparador ROJO.
- NEWS2 y QSOFA requieren score resuelto. CURB65 solo permite cierre si el score acotado resuelve el mismo nivel en sus límites mínimo y máximo; si la urea UNKNOWN puede cambiar el nivel, no se considera reevaluable y queda el fallback tras acuse.
- Se elimina el cierre por el mero refresco de pantalla. El cierre por reevaluación exige botón explícito «Reevaluar ahora» y acuse registrado; el fallback de 24 h sigue separado.
- No se modifica SafetyGate, Scores, EvaluadorTriaje130 ni contrato 1.3.0; se reutilizan sus resultados/funciones.
- Estado: CERRADO TÉCNICAMENTE por CI #160 SUCCESS en el segundo intento y #161 SUCCESS en el intento 4. Intentos #161 1–3 fallaron antes de tests por conexiones externas (Vulkan-Headers, checkout, tessdata). Prueba real de banner, acuse, actualización de reglas y cierre sigue en cola Xiaomi.


## Ajuste de precisión del score CURB65 — CI #161 SUCCESS

- Commit `24baf238cf116b5ad274b38f7d83aa5fdac2a5f4`; run #161 (ID `50377622657`): **SUCCESS en el intento 4**. Intento 1 falló al descargar Vulkan-Headers por TLS; intento 2 falló en checkout de GitHub; intento 3 falló al descargar tessdata OCR. El intento 4 completó APK debug, suite unitaria, gate zero-network y publicación.
- Aclara la regla: CURB65 puede considerarse reevaluable si el score acotado tiene el mismo nivel en mínimo y máximo; si el UNKNOWN de urea permite que el nivel cambie, no se cierra por reevaluación.
- El test usa el caso de límite que mantiene incertidumbre de nivel (CVPU + edad ≥65 con urea UNKNOWN).
- No cambia umbrales, motor ni contrato 1.3.0.

## Historial de CI del ciclo ROJO

- Run #160, intento 1: FAILURE antes de compilar; descarga de `spa.traineddata` desde GitHub falló con `wget` exit code 4.
- Run #160, intento 2: SUCCESS; APK debug, suite unitaria, gate zero-network y publicación completados.


## Borrado total local — commits y CI #162/#163

- Commit de implementación `741a839784bd76783da19c1f1172e8400f974c67`; run #162 (ID `50380563402`): **SUCCESS**.
- Commit de corrección `f6a85d5b596fe848a253acaf2493313fad1cd8a8`; run #163 (ID `50380870931`): **SUCCESS**.
- Ajustes presenta dos confirmaciones explícitas y advierte que documentos exportados fuera del almacenamiento de la app no se eliminan.
- `BuzonCentral.borrarTodo` cierra SQLCipher, elimina `eventos.db`, sidecars, fichero de clave y alias Android Keystore.
- `ModelInstaller.eliminarModelo` elimina GGUF, instalación parcial y metadatos. `DiagnosticEventLog` se suspende durante el borrado, vacía el ring en memoria y elimina su persistencia.
- `BorradoTotalLocal` detiene `PercepcionService`, cancela/libera el motor nativo, limpia SharedPreferences conocidas y enumeradas, archivos internos, bases de datos, caché, noBackup y almacenamiento externo propio de la app.
- El coordinador continúa con todos los pasos aunque alguno devuelva false o lance excepción; devuelve etiquetas de los pasos fallidos. #163 corrige que se intenten borrar ambos destinos externos sin cortocircuito.
- Tres tests unitarios cubren orden, continuación tras fallo y captura de excepciones. CI completó APK debug, suite unitaria y gates zero-network.
- Estado: CERRADO TÉCNICAMENTE por CI #162/#163. No se ha ejecutado el borrado real en Xiaomi; verificar que la app reinicia en onboarding vacío, el modelo desaparece y no quedan eventos/clave. Los documentos SAF exportados fuera del sandbox quedan fuera de alcance.

## Sincronización de documentación — commit actual

- README, PLAN y AVANCES sincronizados con los commits/runs #156–#163 y con la matriz real de bloques cerrados, parciales y pendientes.
- El cambio es solo Markdown; `.github/workflows/bunker-ci.yml` ignora cambios exclusivamente `.md`, por lo que no se espera un run CI nuevo para esta sincronización.
