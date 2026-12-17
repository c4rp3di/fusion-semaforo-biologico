# Registro de avances — Semáforo Biológico

## Bloque 4.3 — contrato de datos 1.3.0

- Base de trabajo: rama main.
- Último CI completamente verde antes de esta revisión: run #96, commit 8d7e5c0b51d65947671a6c24c76f04fd3c8682d6.
- Commit fase 1: 25286e55564742a643b9ff2d5199f6bdeb3ebdf9; run #97: success.
- Sanitizador valida tos_tipo contra seca|humeda y los valores de piel contra [0,1].
- Los casos de demostración MedPsy de AjustesActivity pasan por EvaluadorTriaje130, no llaman directamente a TriajeEngine.
- Commit fase 2: 6964b33fa58d76ecdbc056e9d59a5bfad228fb2c; run #98: success.
- Sanitizador.Resultado expone todas las medidas aceptadas y las antigüedades de confirmación de nacimiento/anticoagulantes; pruebas de retención de datos auxiliares, confirmación a 30/365 días y TTL de glucosa OCR.
- El catálogo ejecutable de TTL/procedencias cotejado contra triaje_rules.json > contrato_datos_v1_3_0 > ttl_y_procedencia coincide en los grupos G1–G9.
- SENSOR_MOVIL queda limitado al canal de correlaciones; trend_only se separa del snapshot de triaje.
- Auditoría de rutas: no se encontró un flujo productivo de evaluación conectado todavía; la UI principal sigue siendo un menú de módulos. La integración funcional con captura, persistencia y presentación pertenece a la siguiente capa de aplicación/UI.

## Bloque 5 — UI Compose (fase de base visual)

- Preparados componentes de Panel, Historial, Chat y Ajustes, navegación inferior y FAB Escanear.
- Cabecera persistente, banner ROJO global con acceso al número de emergencias y acuse explícito separado del cierre.
- Estados neutros para vacío/desactualizado/indeterminado; VERDE usa el literal del contrato.
- Onboarding con fecha/año de nacimiento, país y respuestas trivalentes Sí/No/No lo sé.
- Historial con filtros Día/Semana/Mes, eventos y acción de exportación PDF (pendiente de conectar); tendencias solo con al menos siete días.
- Chat acotado: muestra nivel y motivo fijos, sugerencias y envío deshabilitado sin modelo local.
- Ajustes con control de monitorización, instalación/verificación del modelo, número de emergencias y privacidad.
- Esta fase es solo la base visual; aún no conecta MainActivity, repositorios ni ViewModel.

## Límites de validación

- CI verde verifica compilación, tests configurados y gate de red del APK; no equivale a prueba en dispositivo real ni validación clínica.
- La revisión clínica profesional de umbrales y reglas sigue pendiente.
