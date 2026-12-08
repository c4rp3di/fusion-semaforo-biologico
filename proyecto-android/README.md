# Semáforo Biológico — BÚNKER v1

Analizador acústico local-first para Android. Cero-red: la app no puede enviar
un byte al exterior porque el permiso INTERNET no existe en ningún nivel del
proyecto, y el pipeline CI lo verifica compilando.

## Bloque actual (BÚNKER v1)

- `.github/workflows/bunker-ci.yml` — 3 gates: pre-build (fuente+Gradle),
  compilación, post-build (auditoría binaria del APK).
- `ci/check_no_network.sh` — gate pre-build.
- `ci/check_apk_no_network.sh` — gate post-build (manifiesto fusionado con
  aapt2, marcadores de red en DEX, símbolos de socket en .so).
- `proyecto-android/` — app mínima que compila y marca su build en pantalla.

## Cómo se verifica el búnker

1. Gate pre-build falla si hay APIs de red en fuente o dependencias Gradle.
2. Gate post-build falla si el APK final declara INTERNET (captura permisos
   inyectados por AARs transitivas) o arrastra okhttp/retrofit/volley en DEX.
3. El APK publicado lleva nombre único por commit y marca visible en UI.

## Siguiente bloque (BÚNKER v2 / motor)

- `app/src/main/cpp/`: llama.cpp + Vulkan vía CMake, mmap del .gguf,
  `engine_jni.cpp`. No incluido en v1 a propósito: primero CI verde.
