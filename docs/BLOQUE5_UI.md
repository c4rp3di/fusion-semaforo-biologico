# Bloque 5 — UI Compose

## Objetivo

Capa de presentación mobile-first, oscura y sobria. La UI representa datos y resultados; no calcula scores, no interpreta sensores y no decide ni modifica el nivel.

## Navegación

- Barra inferior: Panel, Historial, Chat y Ajustes.
- FAB «Escanear» disponible desde las secciones principales.
- Onboarding inicial antes del Panel.

## Reglas de presentación

- Cabecera persistente: nivel, motivo, cobertura, antigüedad y estado del servicio.
- ROJO abierto: banner fijo en todas las secciones, acceso inmediato al número de emergencias configurado y acuse explícito separado del cierre.
- ROJO reciente: chip limitado a 72 horas desde el cierre, con acceso a emergencias.
- DESACTUALIZADO: estado neutro; nunca reutilizar el color o texto VERDE.
- VERDE: usar literalmente «No se detectaron señales de alerta con los datos disponibles.»
- Falta de datos = incertidumbre visible; nunca convertir UNKNOWN en NO.
- Chat, IA, escáneres y tendencias no cambian el nivel.
- Tendencias solo con al menos siete días comparables y siempre informativas.

## Pantallas

### Onboarding
- Preferir fecha completa de nacimiento; admitir año cuando no haya ambigüedad; opción «No lo sé».
- País de residencia para configurar emergencias.
- Preguntas de red flags con opciones Sí / No / No lo sé.
- Aviso de límites: no diagnostica ni sustituye atención sanitaria.

### Panel
- Hero de nivel, cobertura, antigüedad y estado del servicio.
- Banner ROJO persistente; aviso de datos desactualizados; chip ROJO reciente.
- Acciones de voz (10 s), escáner y captura de variables.
- Recomendación textual, timeline y tendencias Canvas.

### Historial
- Filtros Día / Semana / Mes.
- Episodios ROJO, mediciones y timeline.
- Exportación PDF.
- Gráficos descriptivos, no clínicos.

### Chat
- Cabecera fija con nivel/motivo y texto «El semáforo no cambia desde el chat».
- Respuestas/sugerencias validadas; deshabilitado sin modelo local.
- Alarmas clínicas y autolesión gestionadas por textos fijos, sin LLM.

### Ajustes
- Instalación SAF y verificación SHA-256 del modelo.
- Control explícito de monitorización local (apagada por defecto).
- Número de emergencias, privacidad y gestión de datos locales.
- Modo ampliado desactivado por defecto.

## Accesibilidad y seguridad
- Objetivos táctiles mínimos de 48 dp, contraste suficiente, escalado y TalkBack.
- Sin permiso INTERNET, red, nube, analítica ni telemetría.
- Los permisos de sensores se solicitan solo al activar una función que los necesite; nunca iniciar monitorización de forma automática.
- Persistencia local cifrada con SQLCipher y clave envuelta por Android Keystore.

## Estado del borrador

SemaforoApp.kt y SemaforoTheme.kt son componentes de presentación preparados. No están todavía conectados a repositorios, navegación Android ni ViewModel; tampoco se han compilado con dependencias Compose. La integración se hará en fases posteriores para no simular datos clínicos ni persistir información sensible en almacenamiento no cifrado.
