# Auditoría de correspondencia entre PLAN.md y main
**Fecha:** 17-12-2026  
**Base inspeccionada:** rama `main`, commit `379d9b6b74030a3a2bd0853eb06f774f0ba07fa8`.  
**Alcance:** lectura estática del manifiesto, Kotlin, JNI/C++, Gradle, UI, contrato visual y workflow CI. No se ha modificado código de aplicación ni se ha probado en dispositivo.

## Resumen ejecutivo

La arquitectura del plan está representada parcialmente en el repositorio. Existe una base funcional de triaje determinista, almacenamiento cifrado, instalación manual de MedPsy, UI Compose y un servicio de percepción en primer plano. Sin embargo, la aplicación todavía no materializa el sistema completo de monitorización y análisis multimodal descrito en PLAN.md. Algunas piezas son prototipos, otras están desconectadas y otras no están implementadas.

**No se debe interpretar el estado actual como monitorización pasiva completa.** El servicio y los motores existen, pero hay limitaciones de ciclo de vida, precisión de las señales, integración y control de parada que deben resolverse antes de pedir una prueba global en el Xiaomi.

## Matriz de correspondencia

| Área de PLAN.md | Estado en main | Evidencia / diferencia |
|---|---|---|
| Cero red | Implementado en manifiesto y gates CI | No se declara INTERNET. El workflow audita fuente y APK. Las descargas de dependencias/modelos de OCR ocurren en CI, no en runtime. |
| Cifrado local | Implementado parcialmente | BuzonCentral usa SQLCipher y envuelve su clave con Android Keystore. Backup está desactivado. Debe auditarse el resto de ajustes/archivos locales y borrado total. |
| Servicio de percepción | Prototipo integrado | PercepcionService es ForegroundService con tipos microphone/camera y notificación. Tiene triggers de desbloqueo y un bucle nocturno. No equivale aún a una planificación robusta y verificable de todos los sensores. |
| Control de parada | Incompleto / riesgo confirmado | onDestroy marca corriendo=false, pero no conserva ni cancela el hilo de captura disparado por ACTION_USER_PRESENT. Una captura ya iniciada puede continuar y guardar un evento después de solicitar detener el servicio. |
| Audio DSP | Implementación inicial | AudioRecord PCM mono 16 kHz y JNI extraen RMS, jitter, shimmer y HNR. La captura manual de voz guarda métricas derivadas, no audio. Requiere robustecer validación de señal y asociar calidad/condiciones de captura. |
| Audio pasivo | Parcial | El servicio graba 5 s al recibir ACTION_USER_PRESENT y 10 s cada 5 min en condiciones nocturnas. El trigger de desbloqueo se ejecuta en cada desbloqueo, no en una ventana matutina configurada. El bucle nocturno usa RMS como umbral VAD simple; no implementa aún análisis respiratorio/sueño completo ni un informe matutino. |
| Visión pasiva | Prototipo, señal no equivalente a la especificada | VisionCapturer analiza el plano Y (luminancia) de CameraX, no el canal verde RGB. La región central fija no es una ROI facial/ocular detectada. darkRatio no demuestra cierre palpebral y su variación no mide tensión mandibular. rPPG/VFC es por tanto un proxy experimental, no una medición validada de esas variables. |
| Visión clínica piel/uñas/ojos/boca | Captura observacional, análisis pendiente | El escáner manual guarda un evento técnico NO_EVALUABLE y descarta la imagen. No hay un modelo de visión conectado. La abstención es correcta para el estado actual, pero todavía no cumple la función de análisis visual descrita en el plan. |
| Tos/deglución | Prototipo heurístico | audio_clinico.cpp calcula espectrograma Mel y aplica reglas heurísticas. No hay clasificador entrenado. El campo llamado probabilidad se deriva de márgenes de reglas y no debe interpretarse como confianza calibrada. AudioClinicoActivity tampoco limpia explícitamente el ShortArray en un finally. |
| OCR local | Integrado en CI, pendiente de verificación funcional | ImportadorOCRActivity usa Tesseract offline y exige confirmación. El workflow descarga spa.traineddata durante la compilación y lo incluye en el APK; el repositorio solo conserva .gitkeep. |
| BLE | No localizado en el código de la aplicación | No hay módulo/cliente BLE ni permisos Bluetooth en el manifiesto actual. |
| Sensores de contexto | Parcial | Se consultan luz y acelerómetro para decidir si se cumplen condiciones nocturnas. No se registra una serie de movimiento/sueño ni se presenta un informe de contexto. |
| Motor determinista 1.3.0 | Implementado | Existen Sanitizador, SafetyGate, Scores, Correlations, TriajeEngine, EvaluadorTriaje130 y pruebas. |
| MedPsy local | Infraestructura y explicador implementados; integración de producto incompleta | Instalador SAF con SHA y puente llama.cpp/Vulkan existen. MedPsyExplainer existe, pero SemaforoController no lo invoca para construir la recomendación de Panel; la UI sigue mostrando textos fijos. |
| Vulkan | Compilado/solicitado, offload real no demostrado | CMake define GGML_VULKAN y JNI solicita n_gpu_layers=99. La solicitud no demuestra que todas las capas se descarguen en la GPU. El diagnóstico debe conservar esta distinción. |
| Chat acotado | No implementado | MainActivity pasa onEnviarChat vacío y SemaforoController fija chatDisponible=false. No hay persistencia ni validación de turnos del chat. |
| Tendencias | Parcial / bloqueadas por estado fijo | SemaforoController asigna diasConDatos=0. Los datos de tendencias proceden del snapshot del sanitizador, no de una reconstrucción longitudinal suficiente de eventos. |
| Historial/PDF | Parcialmente implementado | Se muestran eventos recientes y existe exportación PDF. Falta completar filtros, series históricas comparables y análisis longitudinal. |
| Borrado total | No verificado / pendiente | El plan exige borrar DB, modelo, historial y ajustes con doble confirmación. No se localizó un flujo completo equivalente en las pantallas revisadas. |
| Diagnóstico técnico | Implementado | Existe volcado técnico local con copia/exportación; excluye por defecto contenido clínico y no ejecuta inferencia. |

## Hallazgos prioritarios

### P0 — Soberanía: parada efectiva de sensores
El servicio detiene su bucle nocturno al cambiar `corriendo`, pero el hilo creado por el receiver de `ACTION_USER_PRESENT` no se guarda ni recibe una señal de cancelación. Si se desliza la notificación durante una captura, el hilo puede continuar y llegar a persistir métricas. Esto contradice la promesa de que deslizar la notificación apaga todos los sensores.

**Trabajo requerido:** token de cancelación compartido con AudioCapturer y VisionCapturer; detener AudioRecord/CameraX y evitar cualquier persistencia posterior a la cancelación; registrar el estado real del servicio y de cada sensor. Añadir pruebas de la lógica de sesión/cancelación y comprobar los caminos de error.

### P1 — Fiabilidad de visión pasiva
El nombre `meanGreen` no coincide con los datos: VisionCapturer lee el plano Y de YUV, que representa luminancia. El ROI es una caja fija central y no hay detección facial ni de ojos. El cálculo nativo no puede afirmar PERCLOS ni tensión mandibular a partir de esos proxies.

**Trabajo requerido:** corregir primero el contrato y el nombre de las señales para no presentar proxies como métricas fisiológicas; después diseñar captura de color/ROI facial y detección local, con calidad y abstención explícitas. No conectar los valores actuales a Safety Gate ni scores hasta que el contrato de datos y la procedencia estén reconciliados.

### P1 — Semántica y frecuencia de los disparadores
El trigger `ACTION_USER_PRESENT` ejecuta audio y cámara cada vez que se desbloquea el teléfono. El comentario lo describe como matutino/diurno, pero el código no limita por franja horaria ni evita repetición por desbloqueos consecutivos.

**Trabajo requerido:** convertir los triggers en política explícita y configurable, respetando la arquitectura del plan: ventanas, frecuencia, condiciones de batería/uso, exclusiones y registro de última captura. No cambiar unilateralmente la política; documentar parámetros como decisiones de implementación sujetas al plan.

### P1 — MedPsy y chat desconectados de la UI
La UI principal no consume explicaciones MedPsy: SemaforoController construye recomendación fija y `chatDisponible=false`; MainActivity conecta `onEnviarChat` a una lambda vacía.

**Trabajo requerido:** integrar primero el explicador puntual tras el resultado determinista y conservar siempre el texto fijo como base inmediata; luego implementar el chat con su contrato, validadores, límites y persistencia definidos en PLAN.md. El nivel no puede cambiar desde IA.

### P2 — Motores y datos faltantes
BLE no está implementado. El modo sueño solo tiene un detector RMS básico y no genera el informe matutino descrito. El audio clínico usa reglas proxy, no un clasificador entrenado. OCR está empaquetado por CI, pero falta prueba funcional en dispositivo.

## Secuencia técnica recomendada

1. **Cerrar soberanía y ciclo de vida de monitorización:** cancelación efectiva, limpieza de buffers, errores explícitos, estado real del servicio y pruebas.
2. **Estabilizar captura pasiva:** revisar disparadores y frecuencias, manejo de CameraX, sincronización de muestras, liberación de recursos y permisos/FGS en Android 15.
3. **Corregir contratos de señal:** distinguir luminancia de canal verde, proxy de medición, calidad de captura y estado evaluable. No alimentar el triaje con señales no autorizadas por contrato.
4. **Integrar MedPsy en Panel:** explicación asíncrona con texto fijo inmediato, validación estricta, timeout/cancelación real y diagnóstico.
5. **Implementar chat acotado:** contrato JSON, alarmas deterministas previas al LLM, historial cifrado y borrado.
6. **Completar motores pendientes:** sueño, audio clínico, BLE y visión específica por zona, en módulos separados.
7. **Cerrar persistencia longitudinal, tendencias, informes y borrado total.**

## Estado de validación

- La auditoría es estática sobre el código de `main`; no ejecuta la aplicación.
- Último run de aplicación consultado: #115, SUCCESS, commit `d479a9614a071d37ed852e9e6815fc34d1408395`.
- El workflow CI compila APK debug, ejecuta tests de triaje y gates zero-network pre/post-build. No prueba cámara/micrófono en segundo plano, comportamiento de Android 15, GPU real, calidad DSP ni validez clínica.
- No se solicita todavía una prueba global en Xiaomi. Se preparará cuando el servicio, los motores y la UI estén más integrados, tal como ha indicado el usuario.

## Regla de arquitectura

`PLAN.md` es la especificación principal. Las decisiones posteriores expresamente aprobadas por el usuario prevalecen sobre el texto anterior. Esta auditoría identifica diferencias; no autoriza a eliminar capacidades previstas ni a cambiar decisiones de arquitectura. Cualquier ajuste que afecte al comportamiento de monitorización debe justificarse y documentarse.
