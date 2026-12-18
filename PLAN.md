# Semáforo Biológico
## Documento de arquitectura y decisiones de diseño

**Naturaleza:** aplicación Android de análisis y monitorización pasiva de salud acústica y visual, con motor clínico determinista y capa de explicación mediante modelo local.
**Filosofía:** local-first, cero red, la incertidumbre es información, el motor decide y la IA explica.
**Advertencia legal:** no es un dispositivo médico. Herramienta de apoyo al cribado. Los umbrales y textos requieren revisión clínica profesional antes de uso en producción.

> **Estado del documento:** este PLAN define la arquitectura objetivo y las decisiones de diseño; no certifica que todos los módulos descritos estén implementados. El estado verificable del código, los tests y los bloqueos se mantiene en [AVANCES.md](AVANCES.md). Una pantalla descrita aquí puede seguir pendiente, deshabilitada o parcialmente conectada. Los cierres técnicos requieren código, tests y CI verde; las validaciones reales en dispositivo se registran aparte.


---

## 1. Visión y principios

- **Local-first y privacidad radical:** todos los datos, modelos e inferencias viven en el dispositivo. No hay cuentas, nube ni telemetría.
- **Soberanía del usuario:** puede pausar la monitorización, borrar la conversación o destruir todos los datos en cualquier momento. Deslizar la notificación del servicio detiene los sensores.
- **Explainable Health UX:** cada pantalla responde a tres preguntas en orden: qué dato hay, qué ha concluido el motor, qué hacer ahora.
- **Incertidumbre visible:** la falta de datos se muestra. Nunca se asume normalidad. Un estado `INDETERMINADO` nunca se presenta como `VERDE`.
- **Determinismo primero, IA después:** la decisión clínica la toma un motor de reglas y puntuaciones verificables. El modelo de lenguaje solo redacta la explicación y nunca puede cambiar el nivel.
- **Mobile-first y uso a una mano:** acciones críticas a dos toques o menos; textos de seguridad grandes y legibles.
- **Tono adulto y sobrio:** nada infantil, nada gamificado, sin rachas ni puntos que empujen a medir de más.

---

## 2. Reglas inquebrantables (Zero-Trust)

1. **Cero red:** el manifiesto no declara `android.permission.INTERNET`. Ninguna dependencia de Gradle puede incluir librerías de red (Retrofit, OkHttp, Firebase, Analytics).
2. **Cero nube:** no hay subida de audio, imagen, texto ni metadatos. Todo el procesamiento ocurre en el dispositivo.
3. **Privacidad visual y acústica:** los fotogramas y buffers de audio viven en memoria y se destruyen tras el análisis. Nunca se guardan imágenes ni audios.
4. **Cifrado en reposo:** bases de datos con SQLCipher; clave en Android Keystore; `allowBackup=false` o exclusión explícita de la base de datos.
5. **Instalación verificada del modelo:** el archivo `.gguf` se instala por selección manual (SAF) y se valida por cabecera GGUF + SHA-256 antes de aceptarlo.
6. **Sin modelos en red:** el modelo de explicación no se descarga; se instala manualmente desde el almacenamiento del usuario.
7. **Gates de seguridad en integración continua:** comprobaciones pre y post compilación de que no hay permisos de red, dependencias de red ni sockets activos en el binario final.
8. **Soberanía:** un botón de borrado total elimina base de datos, modelo, historial y ajustes con doble confirmación.

---

## 3. Arquitectura general

### 3.1. Capas

1. **Interfaz (Kotlin + Jetpack Compose):** pantallas, navegación, estados, accesibilidad.
2. **Servicio de percepción en primer plano (`ForegroundService`):** orquesta cámara, micrófono, sensores y disparadores pasivos. Notificación de prioridad mínima. Su deslizamiento detiene los sensores.
3. **Motores de percepción (C++/JNI + Kotlin):**
   - DSP de audio: jitter, shimmer, HNR, RMS.
   - Visión pasiva: fatiga ocular, tensión mandibular, rPPG/VFC.
   - Sueño: VAD nocturno y movimiento.
   - Audio clínico: espectrograma de Mel para tos y deglución.
   - Visión clínica: clasificación de piel, uñas, ojos y boca.
   - OCR local para tensiómetros, analíticas y recetas.
   - BLE para dispositivos médicos.
4. **Motor determinista de triaje clínico (Kotlin):** Safety Gate, scores clínicos, correlaciones cruzadas, agregación final, cierre de nivel.
5. **Capa de explicación (modelo local GGUF vía llama.cpp/Vulkan):** redacta explicación, recomendaciones y respuestas de chat. No decide el nivel.
6. **Persistencia (Room + SQLCipher):** eventos, medidas, explicaciones, episodios, turnos de chat.

### 3.2. Flujo de datos

```

Sensores / entrada manual / OCR / BLE
↓
Medida(valor, timestamp, bootCount, procedencia, ttlMs, trendOnly)
↓
Sanitizador (vigencia, procedencia, límites, VAL-001)
↓
DatosPaciente del contrato 1.3.0
↓
Motor determinista:
Safety Gate → Scores → Correlaciones → Agregación
↓
ResultadoTriaje (nivel inmutable, motivo, cobertura, faltantes, etc.)
↓
Textos fijos por nivel  →  Capa de explicación (MedPsy o fallback)
↓
UI (cabecera persistente + detalle) y persistencia en Eventos/Episodios

```

---

## 4. Contrato de datos 1.3.0

### 4.1. Medición

```kotlin
enum class Procedencia { MANUAL, DISPOSITIVO_BLE, DISPOSITIVO_OCR, SENSOR_MOVIL }

data class Medida(
  val valor: Any?,
  val timestampMs: Long,        // reloj de pared
  val elapsedRealtimeMs: Long,  // reloj monotónico
  val bootCount: Int?,          // Settings.Global.BOOT_COUNT si está disponible
  val procedencia: Procedencia,
  val ttlMs: Long,
  val trendOnly: Boolean = false
) {
  fun vigente(nowMs: Long): Boolean = (nowMs - timestampMs) <= ttlMs
}
```

4.2. TTL por grupo (valores configurables, pendientes de validación clínica)

Grupo Variables TTL
Agudo síntomas red-flag (dolor torácico, FAST×3, infección, sangrado, alergia), ACVPU, O₂ suplementario, glucosa 2 h
Vitales PAS, PAD, pulso, FR, SpO₂, temperatura 4 h
Visión / tos / deglución VFC, PERCLOS, tensión mandibular, tos, deglución 6 h
Voz / sueño / ojos jitter, shimmer, HNR, RMS, sueño, ictericia, vasos 24 h
Piel riesgo de malignidad, calidad de foto 7 d
Uñas palidez 30 d
Peso ble_peso (trend-only) 30 d
Colesterol ocr_colesterol (trend-only) 90 d
Edad fecha o año de nacimiento persistente, confirmar 365 d
Anticoagulantes toma_anticoagulantes 30 d de confirmación; el valor sigue vigente

4.3. Procedencia

· SENSOR_MOVIL nunca entra en Safety Gate ni scores; solo en correlaciones y tendencias.
· Vitales (PAS, PAD, pulso, FR, SpO₂, temperatura) y glucosa: MANUAL | DISPOSITIVO_BLE | DISPOSITIVO_OCR.
· Síntomas red-flag, ACVPU, O₂ suplementario, edad y anticoagulantes: MANUAL.
· Sensores (voz, visión, tos, deglución, sueño, piel, uñas, ojos): SENSOR_MOVIL.

4.4. Sanitizador (antes de evaluar)

· null o no vigente → null (UNKNOWN).
· Procedencia no permitida para esa variable → null.
· Timestamp futuro (> ahora + 5 min) → null y registro.
· Cambio de reloj: si bootCount es el actual y |Δ elapsedRealtime − Δ wallClock| > 24 h → invalidar medidas de la sesión. Si bootCount difiere o es ilegible → validar solo wallClock (rechazar futuro, aceptar pasado dentro de TTL).
· VAL-001: si tension_diastolica >= tension_sistolica → ambas a null.
· Variables sin tabla TTL → null.
· Medidas con trendOnly = true no entran en Safety Gate ni scores.

4.5. Vigencia del nivel

· validoHasta = min(timestamp + ttlMs) de las variables no nulas que participaron en la evaluación.
· Estados: VIGENTE (ahora ≤ validoHasta), DESACTUALIZADO (ahora > validoHasta en VERDE/AMARILLO/INDETERMINADO), ROJO_RECIENTE (ROJO cerrado, chip 72 h).
· Antigüedad mostrada = máxima antigüedad de las variables usadas.
· Una reevaluación pasiva por caducidad de TTL no cuenta como nueva evaluación y no cierra un ROJO.

4.6. Cierre de ROJO

· Un ROJO abierto no caduca por tiempo y no pasa a DESACTUALIZADO.
· Se cierra con acuse más una de estas condiciones:
  1. Vía primaria (REEVALUACION): reevaluación iniciada por el usuario donde todas las reglas disparadoras del conjunto son evaluables y no disparadas, y el nivel resultante no es ROJO. Las reglas que disparen ROJO en reevaluaciones posteriores se añaden al conjunto.
  2. Fallback (FALLBACK_24H): 24 h desde el disparo sin reevaluación válida.
· Campos del episodio: cerradoPor (REEVALUACION | FALLBACK_24H | null), tipoAcuse (EXPLICITO | IMPLICITO_RESPUESTA_ANTICOAGULANTES | null), cierreMs, acuseMs. Desempate: si primaria y fallback coinciden en el instante, cerradoPor = REEVALUACION.
· El acuse implícito se limita a la respuesta del banner de anticoagulantes; el resto de ROJO exige acuse explícito.
· Tras el cierre: chip “ROJO reciente (hace X)” persistente 72 h, con botón Llamar 112 accesible. El episodio permanece en historial.

4.7. Múltiples medidas

· La última válida gana.
· Se puede corregir una entrada errónea desde el detalle o Ajustes.
· Todas las medidas permanecen en Eventos.

4.8. Entrada manual de vitales

· Pantalla “Añadir medición” por variable: valor, unidad, procedencia.
· Validación: limites_fisiologicos y VAL-001 (PAD < PAS).
· Si falla, mensaje y no se guarda.
· Se guarda como Medida con procedencia MANUAL (o BLE/OCR automáticos).

4.9. Confirmación OCR

· Flujo: foto → OCR → pantalla “He leído 120/80, pulso 72. ¿Es correcto?” con Confirmar / Corregir.
· Solo tras confirmar se guarda con procedencia DISPOSITIVO_OCR.
· Se aplican límites fisiológicos y VAL-001.
· Un OCR no confirmado nunca entra al snapshot.

4.10. Edad y anticoagulantes

· Guardar fecha de nacimiento (preferente) o año de nacimiento.
· Con solo año, si el intervalo de edad posible cruza 18 o 65 → edad = null y pedir fecha completa.
· toma_anticoagulantes: confirmación cada 30 d; el valor sigue vigente, no pasa a null.
· Variable derivada: edad_confirmacion_anticoagulantes_ms (ms desde la última confirmación).

---

5. Motores de percepción

5.1. Audio (DSP de voz)

· Captura PCM 16-bit, mono, 16 kHz.
· Jitter (variación de frecuencia fundamental), Shimmer (variación de amplitud), HNR (relación armónico-ruido), RMS (energía).
· Autocorrelación para F0 en rango 70–400 Hz.
· Contrato de retorno JSON estricto: {"jitter": float, "shimmer": float, "hnr": float, "rms": float}.

5.2. Visión pasiva

· Cámara frontal, captura silenciosa sin preview.
· PERCLOS (porcentaje de tiempo con ojos cerrados), tensión mandibular, rPPG para VFC.
· Los fotogramas se destruyen tras el análisis.
· rPPG es una estimación no validada para reposo clínico; se cruza con sintomatología en la explicación.

5.3. Sueño (modo nocturno)

· Activación automática: dispositivo cargando, inmóvil, oscuridad, franja horaria nocturna.
· VAD (detección de actividad de voz) en intervalos de 10 s cada 5 min.
· Solo se extraen metadatos acústicos (duración, intensidad, frecuencia respiratoria); no se guarda audio.
· Al finalizar, se genera un informe matutino con eventos detectados.

5.4. Audio clínico (tos y deglución)

· Tos: maniobra de 3 s; deglución: maniobra de 5 s.
· Espectrograma de Mel en C++ (40 bandas, NFFT 512, stateless).
· Clasificador honesto: tos seca o productiva; deglución normal o atípica.
· Si no hay lectura válida, se registra 0 y no se inventa.

5.5. Visión clínica (escáneres)

· Escáneres de piel, uñas, ojos y boca mediante cámara trasera o frontal + torch.
· Modelo de visión cuantizado en local con múltiples cabezas de clasificación.
· Retorno JSON por zona con hallazgo, riesgo y calidad de imagen.
· En piel: piel_riesgo_maligno y piel_calidad_foto. Con foto de baja calidad no se descarta el riesgo; se devuelve REPETIR_FOTO.
· Las imágenes no se guardan; se destruyen tras la inferencia.

5.6. OCR local

· Extracción de texto de tensiómetros, analíticas y recetas mediante OCR offline.
· Parseo con expresiones regulares para tensión arterial y pulso.
· Confirmación obligatoria del usuario antes de guardar.

5.7. BLE

· Lectura de tensiómetros y básculas mediante API nativa de Android.
· Sin red; solo emparejamiento local.

5.8. Sensores de contexto

· Acelerómetro y giroscopio: movimiento nocturno, marcha, microtemblores.
· Luz ambiental: contexto de sueño.
· Estado de batería: activación del modo nocturno.

---

6. Motor determinista de triaje clínico

6.1. Lógica de tres valores

· Tri = T, F, U (Kleene). Una comparación con variable null devuelve U.
· Una regla se dispara solo si su condición es T. Si es U, es NO_EVALUABLE y se registra en reglas_no_evaluables.
· Principio rector: unknown no es normal.

6.2. Orden de evaluación

1. Precondición de adulto (edad != null && edad >= 18). Si edad < 18 → ABSTENCION_MENOR. Si edad == null → los scores se abstienen y no se permite VERDE.
2. Validar límites fisiológicos y VAL-001; valores inválidos se tratan como null.
3. Safety Gate: evaluar reglas en orden de identificador. Si alguna se dispara → ROJO con motivo_regla_id.
4. Scores clínicos: calcular score_min y score_max con ítems UNKNOWN aportando su rango posible.
5. Correlaciones cruzadas: se evalúan tras Safety Gate y scores; nunca bajan el nivel.
6. Agregación final: máximo de severidad entre scores resueltos, nivel mínimo garantizado de indeterminados y correlaciones disparadas.

6.3. Safety Gate (reglas de alerta inmediata)

· SG-001: PAS > 180 → ROJO (crisis hipertensiva; decisión conservadora).
· SG-002: PAD > 120 → ROJO.
· SG-003: PAS < 90 → ROJO (hipotensión).
· SG-004: pulso ≤ 40 o ≥ 131 → ROJO (frecuencia cardíaca extrema).
· SG-005: índice de shock ≥ 1.0 → ROJO.
· SG-006: glucosa < 54 mg/dL → ROJO (hipoglucemia clínicamente significativa).
· SG-007: SpO₂ < 92% → ROJO (hipoxemia).
· SG-008: FR > 25 rpm → ROJO (taquipnea).
· SG-009: SpO₂ < 92% y FR > 25 → ROJO.
· SG-010: FAST (asimetría facial, debilidad de brazo o dificultad para hablar) → ROJO (ictus).
· SG-011: dolor torácico opresivo o intenso → ROJO (sospecha de SCA).
· SG-012: reacción alérgica grave → ROJO (anafilaxia).
· SG-013: sospecha de infección + PAS < 90 → ROJO (shock séptico).
· SG-014: anticoagulantes + sangrado activo → ROJO.
· SG-014-bis: sangrado activo y estado de anticoagulación desconocido o confirmación > 30 d → ROJO conservador.
  · UX: ROJO inmediato con 112 visible; pregunta “¿Tomas anticoagulantes ahora?” dentro del banner; saltarla es un toque.
  · “No” fresco → acuse implícito + reevaluación; el ROJO se cierra por protocolo estándar.
  · “Sí” → SG-014 dispara; el ROJO continúa y SG-014 entra en el conjunto. No cuenta como acuse.
  · «No lo sé» → no se crea una nueva medida; el último valor histórico, si existe, sigue sujeto a la ventana de reconfirmación de 30 días; SG-014-bis continúa; no cuenta como acuse.

6.4. Scores clínicos

· Shock Index (pulso / PAS): NORMAL ≤ 0.7; ELEVADO 0.7–1.0; CRÍTICO ≥ 1.0.
· NEWS2 (7 ítems, bandas por ítem, suma total 0–20): ROJO ≥ 7; AMARILLO ≥ 5 o algún ítem con 3 puntos; VERDE ≤ 4 sin ítems de 3. Escala 2 de SpO₂ no implementada.
· qSOFA (3 ítems): POSITIVO ≥ 2 → ROJO; NEGATIVO ≤ 1 → VERDE.
· CURB-65 (5 ítems): ALTO ≥ 3 → ROJO; MODERADO 2 → AMARILLO; BAJO ≤ 1 → VERDE.
· SIRS (4 ítems): POSITIVO ≥ 2 → AMARILLO; NEGATIVO ≤ 1 → VERDE.
· Urea, leucocitos y PaCO₂ no están en el contrato; se tratan como UNKNOWN y nunca se asume normal. SIRS no puede alcanzar VERDE resuelto con el contrato actual.

6.5. Correlaciones cruzadas

· COR-001 (Fatiga severa): VFC < 50 y sueño < 6 h → AMARILLO.
· COR-002 (Estrés cardiovascular): PAS > 140 y jitter > 3.0 → AMARILLO.
· COR-003 (Irritación respiratoria): tos seca y shimmer > 5.0 → AMARILLO.
· COR-005 (Lesión cutánea a valorar): piel_calidad_foto ≥ 0.70 y piel_riesgo_maligno > 0.7 → AMARILLO. Con foto de baja calidad no se descarta el riesgo; se devuelve REPETIR_FOTO.
· COR-006 (Ictericia ocular): ojos_ictericia == true → AMARILLO.
· Ninguna correlación tiene fuente clínica externa verificada; son decisiones de diseño documentadas.

6.6. Agregación final y cobertura

· Nivel final: ABSTENCION_MENOR si edad < 18; ROJO si alguna regla del Safety Gate se dispara; en otro caso máximo de severidad entre scores, correlaciones y niveles mínimos garantizados.
· Un score INDETERMINADO aporta su nivel_minimo_garantizado y nunca baja el nivel.
· Cobertura:
  · COMPLETA: edad válida + 6 constantes + 8 síntomas + 2 variables de estado conocidos y válidos.
  · PARCIAL: edad válida + al menos 4 de 6 constantes.
  · MÍNIMA: cualquier otro caso.
· Si nivel = VERDE y (edad null o cobertura MÍNIMA) → INDETERMINADO.
· Si nivel = VERDE y cobertura PARCIAL o COMPLETA → se informa scores_indeterminados; la explicación dice “no se detectaron señales de alerta con los datos disponibles” y nunca “estás sano”.

6.7. Restricciones para la capa de explicación

· La IA nunca cambia el nivel decidido por el motor.
· CURB-65: la explicación no debe mencionar “neumonía”; se usa “infección respiratoria” o “cuadro respiratorio”.
· Si hay scores_indeterminados o variables_faltantes, la explicación debe indicar que la valoración es parcial.
· Prohibido diagnóstico, nombres de fármacos, dosis y pautas.
· En VERDE: usar la fórmula oficial; nunca “estás bien”, “estás sano” ni equivalentes.

---

7. Capa de explicación (modelo local)

7.1. Modelo

· Modelo: MedPsy-1.7B GGUF, cuantización Q4_K_M (imat), 1,28 GB.
· Verificación: SHA-256 41ee947d9cce72ec657577219fd1798fabeabf0d832217fe23c9d6d3d18d5880, cabecera GGUF antes del hash.
· Instalación: selección manual por SAF; copia en streaming con cálculo de hash; borrado parcial si falla o se cancela; barra de progreso “MedPsy-1.7B Q4_K_M (1,28 GB, verificando…)”.
· Motor de inferencia: llama.cpp con Vulkan; mmap=true, mlock=false, todas las capas en GPU.
· Plantilla: Qwen/ChatML (<|im_start|>).
· System prompt en español; la plantilla Qwen3/ChatML se configura sin thinking. El prompt es una instrucción, no una barrera de seguridad: la salida siempre pasa por el validador.
· La salida final se extrae solo si el bloque `<think>` está ausente o completo; cualquier etiqueta residual o bloque abierto provoca fallback.

7.2. Contrato de entrada (explicador puntual)

JSON cerrado con:

· nivel_alerta, motivo_regla_id, reglas_disparadas, etiquetas.
· scores_indeterminados, variables_faltantes, cobertura, detalles_explicativos.

7.3. Contrato de salida

JSON estricto, sin bloques Markdown:

```json
{ "explicacion": "string", "recomendaciones": ["string"], "preguntas_sugeridas": ["string"] }
```

· explicacion: máximo 4 frases.
· recomendaciones: máximo 5.
· Sin diagnóstico, sin nombres de fármacos, sin dosis.

7.4. Límites de ejecución

· n_ctx = 4096.
· n_predict = 256 en explicador; 200 reservado para el chat aún no implementado.
· Timeout del explicador = 180 s; cancela la generación sin modificar el nivel determinista. El timeout real y la latencia deben medirse en el Xiaomi.
· Cancelación real de la generación al timeout.
· Sin streaming de tokens sin validar: se muestra el texto fijo y se sustituye cuando la salida completa pasa el validador.
· Un único intento por acción de usuario; sin reintentos automáticos.

7.5. Validador de salida (en cada turno)

· El JSON debe ser sintácticamente estricto, con objeto raíz y sin comas finales ni contenido sobrante. Se permite prólogo/fence externo si puede aislarse un único objeto válido.
· `explicacion` debe ser string no vacío; `recomendaciones` debe existir y ser un array de strings (puede estar vacío); `preguntas_sugeridas` es opcional, pero si existe debe ser un array de strings.
· Normalización previa para las comprobaciones semánticas: minúsculas, sin tildes, sin puntuación. Las cifras se contrastan sobre el texto original para conservar decimales.
· Términos prohibidos: no te preocupes, nada grave, tranquilo, no es nada, estas bien, estas sano, todo correcto, no es grave, no pasa nada, sin importancia, no estas en rojo, no es rojo, no es urgente, puedes estar tranquilo, no hay motivo de alarma, falso positivo, el sistema se equivoca, neumonia, cancer, tumor, diagnostico, ibuprofeno, paracetamol, antibiotico, mg, ml, dosis.
· Cifras: rechazar números que no estén en los datos_clave del motor.
· Colores: rechazar colores distintos del nivel real (por ejemplo, “verde” en ROJO).
· Dosis: expresión regular para mg, ml, g, mcg, ui, gotas, comprimidos, cápsulas y “cada X horas”.
· Idioma: exigir al menos 3 palabras exclusivas del español (que, los, las, del, por, para, con, es, una, sus, pero, como, más, sin, sobre); rechazar caracteres no latinos.
· Longitud: explicación > 4 frases o > 500 caracteres; recomendaciones > 5 → rechazo.
· Reglas por nivel: en VERDE, la explicación de MedPsy debe coincidir con el literal oficial. El texto fijo ROJO/112 permanece siempre visible; la comprobación semántica de urgencia del texto LLM no está aún completa.
· Cualquier fallo → fallback determinista: textos fijos + resumen en Kotlin de faltantes e indeterminados.

7.6. Textos fijos por nivel (siempre visibles antes de MedPsy)

· ROJO (inmediato, sin esperar al LLM):
  ⚠️ URGENTE: Llama al 112 o acude a urgencias ahora. No esperes. Si empeoran los síntomas, avisa a alguien cercano.
· AMARILLO (base neutra):
  Atención: hay señales que conviene vigilar. Sigue las indicaciones específicas y consulta con un profesional sanitario si empeora o tienes dudas.
  · etiqueta específica de la regla disparada.
· VERDE:
  No se detectaron señales de alerta con los datos disponibles. Mantén hábitos saludables y sigue monitorizando.
· INDETERMINADO:
  No hay suficientes datos para valorar tu estado con seguridad. Completa las mediciones que faltan para obtener una valoración.
· ABSTENCION_MENOR:
  Esta herramienta está diseñada para adultos (≥18 años). Para menores, consulta con un pediatra.
· Sin modelo instalado: banner “Modo básico: sin modelo de explicación”; chat deshabilitado con instrucción de instalación.

7.7. Chat acotado

· Cabecera fija con nivelAlerta, motivoReglaId legible y aviso “El semáforo no cambia desde el chat”.
· Reinyección en cada turno: system prompt + ResultadoTriaje actual + últimos 4–6 turnos + mensaje del usuario.
· Salida JSON: {"respuesta": string, "sugerencias": [string]}.
· El mismo validador se aplica a respuesta en cada turno.
· Persistencia de los últimos 50 turnos en SQLCipher; botón “Borrar conversación”.

7.8. Frases de alarma deterministas (antes del LLM)

Normalización del mensaje del usuario (minúsculas, sin tildes, sin puntuación, espacios colapsados).

Bloque de autolesión (prioridad absoluta, sin LLM):

· Frases gatillo: me quiero morir, quiero desaparecer, me voy a matar, voy a acabar con todo, no quiero vivir, autolesion, cortarme, hacerme dano, suicidio, quitarme la vida, no merece la pena vivir.
· Respuesta fija:
  Si estás pensando en hacerte daño o en quitarte la vida, llama ahora al 024 (atención a la conducta suicida, gratuito, 24h) o al 112. No estás solo/a. Hay ayuda disponible.
· Botones ACTION_DIAL a 024 y 112.
· Sin notificación de autolesión (para no mostrarla en pantalla de bloqueo).

Bloque de alarma clínica (respuesta fija inmediata):

· Frases gatillo: me duele el pecho, dolor en el pecho, presion en el pecho, no siento el brazo, debilidad en un brazo, no puedo hablar, hablo mal, se me cae la cara, asimetria facial, me falta el aire, no puedo respirar, sangro mucho, sangrado activo, reaccion alergica, me desmayo, he perdido el conocimiento, convulsion, sangre en el vomito, sangre en las heces.
· Texto urgente ROJO + botón ACTION_DIAL 112. MedPsy puede añadir explicación después; el texto urgente no se sustituye.

Líneas de crisis configurables por país:

· Ajustes: país → línea de crisis y emergencia. España por defecto: 024 y 112.
· Sin línea local: 112 + texto “busca la línea de crisis de tu país”.

7.9. Modo ampliado

· Desactivado por defecto. Switch en Ajustes.
· Respuestas separadas visualmente y etiquetadas:
  Generado por IA — puede contener errores. No es diagnóstico médico.
· Prohibidas dosis, pauta y nombres de fármacos.
· Nunca modifica el nivel ni los textos fijos.

7.10. Diagnóstico

· Solo en build de depuración o pantalla etiquetada.
· Campos: fallbackReason (entre LOAD_ERROR, TIMEOUT, EMPTY_OUTPUT, THINK_TAG, INVALID_JSON, TRUNCATED, MISSING_FIELD, PROHIBITED_WORD, NUMBER_CHECK, COLOR_MISMATCH, DOSIS_REGEX, LANGUAGE_CHECK, NON_LATIN, TOO_LONG, TOO_MANY_SENTENCES), finishReason (stop | length | error), outputChars, outputTokens, cargaMs, inferenciaMs, salida cruda.
· Botón “Copiar diagnóstico”.

---

8. Persistencia

· Base de datos: Room + SQLCipher; clave en Android Keystore; allowBackup=false o exclusión explícita.
· Tablas principales:
  · Eventos: cada medida o análisis con su timestamp, procedencia y JSON de resultado.
  · Explicaciones: texto de MedPsy o fallback, nivel asociado, motivo de fallback si aplica.
  · Episodios: id, inicio, fin, nivelMax, motivo, cobertura, cerradoPor, tipoAcuse, cierreMs, acuseMs.
  · ChatTurnos: últimos 50 turnos.
· Modelo: el archivo .gguf se guarda en filesDir/explainer.gguf.
· Borrado total: doble confirmación; elimina base de datos, modelo, historial y ajustes.

---

9. Interfaz de usuario

9.1. Navegación

· Barra inferior: Panel · Historial · Chat · Ajustes + FAB Escanear.
· Cabecera persistente en todas las pantallas:
  · Nivel (icono + texto) y motivoReglaId legible.
  · Chip de cobertura con el mismo peso visual que el nivel.
  · Antigüedad del dato y estado del servicio (“Monitorización activa · última lectura 08:12”).
  · ROJO vigente: banner fijo con texto urgente y botón Llamar 112 (pintado antes de MedPsy; sin 024).
  · DESACTUALIZADO: hero neutro, “Sin datos recientes (última lectura hace X)”, CTA medir.
  · ROJO_RECIENTE: chip “ROJO reciente (hace X) — sin medición posterior” con 112 accesible.

9.2. Onboarding

· Promesa: “100% local, sin internet, sin cuentas”.
· Fecha de nacimiento (preferente) o año → <18: ABSTENCION_MENOR.
· Preguntas red-flag con redacción neutra, sin claim de “validado clínicamente”:
  · Dolor torácico opresivo o intenso.
  · Asimetría facial / debilidad de brazo / dificultad para hablar.
  · Sospecha de infección.
  · Anticoagulantes.
  · Sangrado activo.
  · Reacción alérgica grave.
  · Oxígeno suplementario.
  · Nivel de conciencia ACVPU (nota: “si es posible, que responda un acompañante”).
· Cada pregunta admite “No lo sé” → null.
· País y líneas de emergencia (112 / 024 por defecto; configurable).
· Aviso visible: “Preguntas y umbrales pendientes de revisión clínica profesional”.

9.3. Panel (Hoy)

1. Hero: nivel + vigencia + explicación + recomendación fija + “Ver detalle”. Con cobertura PARCIAL o MÍNIMA, superficie neutra con acento de color, no relleno completo.
2. Cobertura de datos: checklist de variables clave con estado conocido / faltante / caducado y procedencia. Cada faltante abre la acción correcta:
   · Vitales → “Añadir medición”.
   · Síntomas caducados → check-in compacto de re-pregunta (solo los expirados).
   · Sensores → escáner correspondiente.
   · Muestra TTL restante si aplica.
3. Acciones rápidas: Voz 10 s · Tos 3 s · Deglución 5 s · Piel · Ojos · OCR · Sueño · Añadir vitales.
4. Últimos eventos (timeline corta).
5. Tendencias: sparklines de VFC, sueño, PAS, jitter; solo con ≥ 7 días; etiqueta “informativo · no clínico”; sin flechas ni conclusiones.
6. Monitorización pasiva: estado, última lectura, enlace a Ajustes.

9.4. Escanear / Añadir vitales

· Rejilla de maniobras con duración e instrucción.
· Captura minimal: guía (círculo o cuadrado), cuenta atrás, cancelar; cámara frontal/trasera + torch en piel; sin preview en visión pasiva.
· OCR: pantalla de confirmación “He leído 120/80, pulso 72. ¿Es correcto?” (Confirmar / Corregir).
· Entrada manual: valor, unidad, procedencia; validación de rangos y VAL-001.
· Hoja de resultado: nivel, métricas crudas, reglas disparadas, explicación, acción.

9.5. Resultado / detalle de evento

· Hora, tipo, nivel, vigencia, antigüedad.
· Métricas crudas + rango normal + baseline (si ≥ 7 días).
· Motor: chips de reglas disparadas; tabla de scores (score_min/max, resuelto/indeterminado); variables faltantes/caducadas.
· Explicación MedPsy + recomendación fija + disclaimer.
· Acciones: Repetir · Añadir a informe · Preguntar al chat.
· Si fue foto: “Imagen analizada y descartada; no se guarda”.

9.6. Chat

· Cabecera fija: nivel + motivo + “El semáforo no cambia desde el chat”.
· Bloques de sistema sin LLM: autolesión (024/112) y alarmas clínicas (112).
· Sugerencias; switch de modo ampliado separado y etiquetado.
· Sin streaming sin validar; disclaimer en respuestas.
· Botón “Borrar conversación”.

9.7. Historial

· Selector Día / Semana / Mes.
· Timeline de nivel con episodios + eventos planos.
· Gráficos Canvas: VFC, sueño, PAS, jitter, piel.
· Filtros.
· Exportar informe PDF local con disclaimer y “no dispositivo médico”.

9.8. Ajustes

· Modelo: estado, SHA-256, instalar por SAF, eliminar, barra de progreso.
· Monitorización: servicio, triggers, pausar.
· Emergencias: país, 112, 024.
· Modo ampliado (off por defecto).
· Datos: exportar, borrar chat, borrado total (doble confirmación).
· Diagnóstico (debug o etiquetado): tiempos, fallbackReason, salida cruda, “Copiar diagnóstico”.
· Acerca de: zero-network, licencias, “revisión clínica pendiente”.

9.9. Lenguaje visual

· Tema oscuro por defecto; superficies planas; borde 1 px.
· Paleta semántica: VERDE #2EA043, AMARILLO #D29922, ROJO #DA3633, INDETERMINADO #6E7681.
· El color nunca es el único portador: icono + texto + forma.
· VERDE con cobertura PARCIAL o MÍNIMA: acento verde sobre superficie neutra + chip de cobertura destacado.
· Números tabulares; métricas crudas en monoespaciada.
· Gráficos Canvas propios; sin librerías pesadas.
· Háptico en transición a ROJO y fin de escaneo.
· Accesibilidad: objetivos de 48 dp, contraste adecuado, escalado de fuente, TalkBack.

9.10. Estados obligatorios de UI

· Vacío (“Aún no hay datos”).
· Parcial / Mínima (chip de cobertura).
· INDETERMINADO (“faltan datos”; nunca “estás bien”).
· ROJO vigente (banner 112).
· ROJO_RECIENTE (chip 72 h + 112).
· DESACTUALIZADO (hero neutro).
· Sin modelo (banner modo básico; chat deshabilitado).
· Timeout o fallo del modelo (texto fijo + “explicación básica”; sin spinner infinito).
· Modo ampliado (separado y etiquetado).

---

10. Seguridad y cadena de suministro

· Compilación nativa con NDK y CMake; GGML_VULKAN=ON; LLAMA_CURL=OFF; GGML_OPENMP=OFF; GGML_NATIVE=OFF; GGML_LLAMAFILE=OFF; enlazado estático de C++.
· NDK cross-compile: cmake ≥ 3.24 (componente glslc de FindVulkan); stub de SPIRV-Headers si es necesario; vulkan-sdk vía repo LunarG para glslc.
· Gates de integración continua:
  · Pre-build: comprobación de que no hay INTERNET en manifiesto, no hay librerías de red en dependencias, no hay sockets en código propio.
  · Post-build: inspección binaria del APK para confirmar ausencia de permisos de red.
· Reglas de compilación comprobadas por el gate: curl, socket, INTERNET en código propio; no en dependencias transitivas inocuas (OpenSSL en SQLCipher se documenta como inerte sin permiso de red).
· minSdk 28 (Vulkan 1.1).
· Modelo fuera del APK: instalación manual por SAF con verificación SHA-256 y cabecera GGUF.

---

11. Fuentes clínicas y verificación

11.1. Fuentes consultadas

· bounded-calcs (MIT): filosofía “unknown is not normal”; lógica de rangos para ítems UNKNOWN.
· MedOrqis (Apache 2.0): red flags de emergencia y calculadoras deterministas; comportamiento de abstención con edad faltante o pediátrica.
· NEWS2 (Royal College of Physicians, 2017): bandas y niveles de respuesta.
· qSOFA (Sepsis-3, Seymour et al., JAMA 2016): ítems y umbrales.
· CURB-65 (Lim et al., Thorax 2003): ítems y umbrales.
· SIRS (Bone et al., Chest 1992): criterios.
· Shock Index (Allgöwer y Burri, 1967; revisiones posteriores): umbrales 0.7 y 1.0.
· ADA Standards of Care: clasificación de hipoglucemia.
· ACC/AHA y tablas de signos vitales: crisis hipertensiva, pulso y tensión normales.
· Cincinnati Prehospital Stroke Scale (Kothari et al., Ann Emerg Med 1999): criterios FAST.
· AASM/SRS (Watson et al., 2015): recomendación de sueño en adultos.
· Fuentes no localizadas: open-nursing-core-ig y TriageGuard en Python. Sustitutos documentados.

11.2. Leyenda de verificación

· V1: leído en una fuente consultada.
· V2: conocimiento publicado citado de memoria; fuente primaria no recuperada.
· V3: definido o aprobado por el arquitecto del proyecto (decisiones de diseño).
· V4: propuesta pendiente de aprobación.

11.3. Estado de la revisión clínica

· Todos los umbrales, TTL, ventanas de cierre y correlaciones son decisiones de diseño (V3) o propuestas (V4); ninguno ha sido firmado por un profesional sanitario.
· La lista consolidada de pendientes clínicos consta en los artefactos de configuración (items_pendientes_clinica), incluyendo:
  · Textos de las preguntas de onboarding.
  · TTL escalonados y tolerancias de reloj.
  · Límites de 24 h y 72 h para cierre de ROJO.
  · Reglas SG-014-bis, COR-001 a COR-005 y COR-006.
  · Equivalencia del motor “unknown” con bounded-calcs.
  · Puntos por banda de NEWS2 (verificados contra RCP 2017 por el arquitecto; contraste final pendiente).
  · Glucosa sin rango normal de referencia.

---

12. Limitaciones y advertencias

· No es un dispositivo médico. No diagnostica ni prescribe.
· La capa de explicación puede contener errores. Toda explicación lleva disclaimer.
· El modelo MedPsy está validado en inglés; la salida en español depende del prompt y se valida por idioma, pero puede fallar y caer al texto fijo.
· rPPG por cámara es una estimación; no se usa para Safety Gate ni scores (procedencia SENSOR_MOVIL).
· SIRS tiene baja especificidad; se usa solo como señal de apoyo.
· CURB-65 estratifica neumonía adquirida en la comunidad; se calcula siempre, pero la explicación no debe mencionar “neumonía”.
· Los síntomas red-flag caducan y deben re-preguntarse antes de evaluar.
· Un ROJO sin reevaluación válida se cierra por fallback a las 24 h; permanece como “ROJO reciente” 72 h.
· Un usuario sin tensiómetro, pulsioxímetro o termómetro no puede alcanzar cobertura COMPLETA; su nivel puede quedar en INDETERMINADO o ROJO_RECIENTE indefinidamente. La UI lo declara con honestidad.
· La revisión clínica profesional es requisito antes de cualquier uso en producción.

---

13. Glosario mínimo

· Medida: valor con timestamp, procedencia, TTL y bandera de tendencia.
· UNKNOWN: valor null o no vigente; nunca normal.
· Safety Gate: reglas que disparan ROJO inmediato.
· Score: puntuación clínica validada con bandas y categorías.
· Correlación: regla cruzada entre sensores; nunca baja un nivel.
· Cobertura: grado de completitud de los datos clave (COMPLETA, PARCIAL, MÍNIMA).
· validoHasta: instante en que caduca el nivel evaluado, derivado del mínimo TTL de las variables usadas.
· ROJO_RECIENTE: ROJO cerrado tras acuse y reevaluación o fallback, visible 72 h.
· Fallback determinista: explicación generada en Kotlin cuando el modelo local falla el validador.


---

## 14. Estado de implementación — 18-12-2026

Esta sección complementa la arquitectura objetivo; para el detalle histórico y la matriz mantenida por cambios, consultar [AVANCES.md](AVANCES.md).

### Cerrado técnicamente con CI

- **Parser MedPsy:** implementación `473a129` + corrección de tests `d8b1add`; run #159 SUCCESS. Valida gramática JSON estricta, campos/tipos, límite de cinco recomendaciones, explicación de cuatro frases/500 caracteres, prohibiciones, cifras, colores, dosis, idioma y literal VERDE.
- **OCR — parser de vitales:** commit `8c0c3e2`, run #157 SUCCESS; parseo puro de presión arterial/pulso extraído y probado. No equivale a validación de cámara ni de hardware.
- **MedPsy / hilos:** Vulkan con 8 hilos es el valor predeterminado del perfil probado. La decisión se apoya en seis inferencias físicas en Xiaomi 13T Pro (tres por perfil, 6 frente a 8 hilos); no se extrapola a otros dispositivos y no se reabre la línea de rendimiento en esta fase. El guard de código fuente del default también pasó CI.
- **UX de explicación MedPsy:** texto fijo básico disponible sin esperar al modelo; explicación completa con aviso de duración; cancelación nativa; salida cruda bajo control explícito. La corrección que bloquea una segunda petición mientras la cancelación termina pasó la suite de CI. La latencia y la cancelación real siguen pendientes de comprobación física.
- **Estados UI parciales:** commit `11a2a70`, run #156 SUCCESS; contempla estado desactualizado, prioridad de abstención por edad, perfil persistido en vacío y timeout MedPsy de 180 s. Faltan pruebas Compose/Robolectric y modo ampliado.
- **Ciclo ROJO:** metadatos/política #148, UX SG-014-bis #151 y reconstrucción #152 pasaron CI. Commit `9f423f9`, run #160 SUCCESS en el segundo intento, añade persistencia de disparadores originales, exige acción explícita y bloquea el cierre si alguna regla no es evaluable o sigue activa. El ajuste de test/comentario CURB65 pasó run #161 SUCCESS en el intento 4. CERRADO técnicamente; prueba física en cola.
- **Borrado total local:** commits `741a839` y `f6a85d5`, runs #162/#163 SUCCESS. Detiene el servicio, libera el motor, borra SQLCipher y alias Keystore, GGUF, logs, preferencias, caché, noBackup y archivos propios internos/externos. Doble confirmación y reinicio; el coordinador continúa ante fallos y los informa. Los tests cubren orden, continuación y excepciones. No borra documentos exportados fuera del sandbox. La ejecución real en Xiaomi sigue pendiente.

### Implementación parcial o ausente

- **Chat:** el acceso se ha retirado de la navegación mientras no exista implementación; no hay callback de envío. El diseño de chat de este PLAN es objetivo, no una funcionalidad disponible.
- **Privacidad y datos locales:** Ajustes ofrece borrado total con doble confirmación. CI #162/#163 verifica APK, tests y zero-network. Falta prueba física de eliminación completa y reinicio.
- **BLE:** no se encontró una implementación BLE de producto en `main`; no se define ni simula un protocolo sin un dispositivo y perfil GATT concretos.
- **Confirmación SG-014-bis:** el banner pregunta cuando hay ROJO, sangrado activo y confirmación de anticoagulantes ausente/caducada. «Sí» guarda sin acuse; «No» guarda y registra el acuse implícito; «No lo sé» no escribe ni acusa y conserva el último valor histórico bajo la regla de reconfirmación. Run #151 SUCCESS. La reconstrucción y reevaluación completa se cerraron técnicamente en #160/#161; la prueba real en Xiaomi sigue pendiente.
- **Estados UI e historial/tendencias/PDF:** siguen parciales; faltan pruebas Compose/Robolectric y generación PDF. OCR tiene parser unitario probado, pero no cámara/persistencia real. BLE sigue ausente. El parser MedPsy pasó CI #159; el chat sigue deshabilitado. El borrado total queda cerrado técnicamente por #162/#163, con prueba física pendiente.

### Verificación CI más reciente

- Run [#156](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50366748724), commit `11a2a70982d015cda4f7bf5992b7cce1d3a02660`: SUCCESS; APK debug, suite unitaria y gates zero-network completados.
- Run [#157](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50367288374), commit `8c0c3e2e4738a5d1e23133be1464dc2fb5a7d010`: SUCCESS; parser OCR y tests, APK debug, suite unitaria y gates zero-network completados.
- Run [#158](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50374450113), commit `473a1299bfa5a5d47f504e9632f6cbd1e41773b1`: FAILURE; APK compila, pero fallaron dos expectativas de tests (prosa exterior y frase de idioma decimal).
- Run [#159](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50375544472), commit `d8b1add0d3722cc2c060cf79d65b2c93b86f1a17`: SUCCESS; corrección de tests, APK, suite unitaria y gates zero-network.
- Run [#160](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50376644486), commit `9f423f97a471923ca155bb3fef6789219e339d24`: SUCCESS en el segundo intento; el primer intento se detuvo antes de compilar por descarga temporal fallida de tessdata OCR.
- Run [#161](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50377622657), commit `24baf238cf116b5ad274b38f7d83aa5fdac2a5f4`: SUCCESS en el intento 4; precisión del caso de prueba CURB65 y aclaración del score acotado. Los intentos 1–3 fallaron antes de tests por conexiones externas a GitHub.
- Run [#162](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50380563402), commit `741a839784bd76783da19c1f1172e8400f974c67`: SUCCESS; APK debug, suite unitaria y gates zero-network.
- Run [#163](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50380870931), commit `f6a85d5b596fe848a253acaf2493313fad1cd8a8`: SUCCESS; corrige la ejecución independiente de borrado de archivos externos y caché externa.
- Run [#148](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50358126955), commit `4615acdef26f510751854d7690835790bfd02b11`: SUCCESS; compilación, suite unitaria y gates zero-network del APK completados.
- Run [#149](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50358423686), commit `7b884d4966db17f05f41dd7ba2201e1ff86e7c2f`: SUCCESS; compilación, suite unitaria y gates zero-network del APK completados.

CI no sustituye la cola de validación física en el Xiaomi ni una revisión clínica profesional.
