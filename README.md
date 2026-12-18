# Semáforo Biológico

Aplicación Android **local-first** que combina entradas manuales y módulos locales de percepción con un motor determinista de triaje. El motor decide el nivel; el modelo local MedPsy solo puede explicar el resultado y nunca modificarlo.

> **Advertencia:** no es un dispositivo médico ni ofrece diagnóstico o tratamiento. Los umbrales, reglas, correlaciones y textos requieren revisión clínica profesional antes de cualquier uso en producción.

## Principios

- Procesamiento local y diseño zero-network: no se pretende depender de cuentas, nube ni telemetría.
- La ausencia o caducidad de datos se representa como incertidumbre; no se convierte en normalidad.
- Las reglas deterministas y el Safety Gate son independientes de la generación de lenguaje.
- MedPsy es opcional: el texto fijo de seguridad debe estar disponible aunque no exista modelo o la inferencia falle.
- El modelo GGUF se incorpora manualmente por el usuario; no se distribuye dentro del APK ni se descarga automáticamente.

## Estado actual verificado

**Último commit de código:** `24baf238cf116b5ad274b38f7d83aa5fdac2a5f4` (run #161 SUCCESS en el intento 4).

- Perfil MedPsy predeterminado: Vulkan, 8 hilos. Se eligió tras una batería física V3 en Xiaomi 13T Pro (n=3 por perfil, 6 frente a 8 hilos); el resultado no debe extrapolarse a otros dispositivos. La línea de benchmark queda cerrada en esta fase.
- UX MedPsy implementada y pasada por CI: texto fijo básico, explicación completa con aviso de duración, cancelación nativa y salida cruda opcional. La corrección de la carrera de cancelación también pasó CI.
- Ciclo ROJO: metadatos, UX SG-014-bis y reconstrucción determinista de eventos han pasado CI (#148, #151 y #152). La reconstrucción desempata por ID y asocia el acuse solo al episodio correspondiente. El cierre completo sigue parcial: falta validar la reevaluación frente a todas las reglas disparadoras originales.
- Estados UI: commit `11a2a709`, run #156 SUCCESS; se ajustaron prioridad de abstención por edad, estado desactualizado y timeout de explicación MedPsy a 180 s. La cobertura de pruebas Compose/Robolectric y el modo ampliado siguen pendientes.
- OCR: commit `8c0c3e2`, run #157 SUCCESS; parser puro de presión/pulso extraído y cubierto con tests. Esto no demuestra lectura real de cámara ni persistencia física.
- Parser MedPsy: implementación en `473a129` y corrección de pruebas en `d8b1add`; run #159 SUCCESS. Se valida gramática JSON estricta, campos/tipos, límites, decimales, prohibiciones y literal VERDE.
- Ciclo ROJO: commit `9f423f9`, run #160 SUCCESS; guarda los disparadores originales y exige acción explícita más reevaluación completa antes de cerrar. Los refrescos de pantalla ya no cierran por reevaluación. El ajuste de la prueba CURB65 está en el run #161.
- El workflow CI compila la APK, ejecuta la suite unitaria y verifica los gates zero-network de fuente y APK.

Runs recientes verificados:
- [#148 — política/campos de episodio ROJO](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50358126955): SUCCESS.
- [#149 — carrera de cancelación MedPsy](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50358423686): SUCCESS.
- [#151 — UX SG-014-bis en banner ROJO](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50362345713): SUCCESS.
- [#152 — reconstrucción determinista del episodio ROJO](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50363650836): SUCCESS.
- [#156 — estados UI y timeout MedPsy](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50366748724): SUCCESS.
- [#157 — extracción y tests del parser OCR](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50367288374): SUCCESS.
- [#158 — parser estricto MedPsy, primer intento](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50374450113): FAILURE (dos expectativas de test corregidas en #159).
- [#159 — corrección de pruebas del parser MedPsy](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50375544472): SUCCESS.
- [#160 — reevaluación explícita y reglas originales ROJO](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50376644486): SUCCESS en el segundo intento; el primer intento falló al descargar un asset OCR.
- [#161 — precisión de prueba del score CURB65](https://github.com/c4rp3di/fusion-semaforo-biologico/actions/runs/50377622657): en ejecución.

## Limitaciones conocidas

No presentar como terminadas funciones que siguen siendo parciales o están ausentes:

- El acceso a Chat se ha retirado de la navegación mientras no exista implementación; no hay callback de envío ni se aceptan mensajes.
- Ajustes muestra una nota no interactiva sobre la gestión de privacidad pendiente. No existe aún una pantalla de administración ni un borrado total disponible.
- No se encontró una implementación BLE de producto en `main`. No se inventará un protocolo sin modelo de dispositivo y perfil GATT definidos.
- En SG-014-bis, la pregunta «Sí / No / No lo sé» y la reconstrucción persistida pasaron CI. La nueva implementación conserva los disparadores y exige reevaluación explícita; CI #160 y #161 SUCCESS. La prueba física en Xiaomi sigue en cola.
- Estados UI: hay correcciones de estado y timeout en CI, pero faltan pruebas sistemáticas Compose/Robolectric y modo ampliado.
- Historial/PDF: las pantallas y el exportador existen; faltan tests de generación y recorrido completo.
- OCR: el parser de tensión/pulso ya tiene tests unitarios; lectura real de cámara y persistencia necesitan pruebas adicionales. BLE sigue ausente y sin perfil GATT definido.
- El parser MedPsy estricto pasó CI #159. El borrado total sigue pendiente.
- La CI no demuestra funcionamiento real de cámara, micrófono, BLE, rendimiento, latencia o cancelación en el teléfono.

## Validación pendiente en dispositivo

- Recorrido completo en Xiaomi: onboarding → datos → evaluación determinista → resultado → historial.
- ROJO real: banner 112, episodio, acuse y cierre por reevaluación.
- OCR/BLE con hardware real y perfil BLE definido.
- Permisos reales de cámara/micrófono y borrado efectivo.
- Calidad de la salida cruda MedPsy, latencia y cancelación reales.

## Documentación del proyecto

- [PLAN.md](PLAN.md): arquitectura objetivo, contratos y decisiones de diseño.
- [AVANCES.md](AVANCES.md): historial de commits/runs, tests, estado por bloques y cola de pruebas.
- [Workflow CI](.github/workflows/bunker-ci.yml).

Un estado «CERRADO» en AVANCES.md significa cierre técnico según los tests y CI indicados; no sustituye pruebas físicas ni validación clínica.
