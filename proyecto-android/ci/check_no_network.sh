#!/usr/bin/env bash
# BUNKER - Gate pre-build: ninguna API de red en fuente ni en dependencias.
# Se ejecuta desde la raiz del repo.
set -u
FAIL=0
fail() { echo "FAIL bunker: $1"; FAIL=1; }

SRC=proyecto-android/app/src
if [ ! -d "$SRC" ]; then
  fail "no existe $SRC"
  exit 1
fi

# (1) APIs de red en codigo fuente (Kotlin/Java/C++)
#     NOTA: se excluye ci/ para no marcarnos a nosotros mismos.
if grep -RnE \
  'HttpURLConnection|OkHttp|Retrofit|Volley|ktor-client|java\.net\.(Socket|ServerSocket|DatagramSocket)|WebSocket|URLConnection|\bURL\s*\(' \
  --include='*.kt' --include='*.java' --include='*.cpp' --include='*.h' \
  --exclude-dir='ci' \
  . ; then
  fail "API de red encontrada en el codigo fuente (ver lineas arriba)"
fi

# (2) Dependencias de red conocidas en cualquier script Gradle
if grep -RniE \
  'okhttp|retrofit|com\.android\.volley|io\.ktor|com\.squareup|firebase' \
  --include='*.gradle' --include='*.gradle.kts' --include='*.toml' \
  --exclude-dir='ci' --exclude-dir='.git' \
  . ; then
  fail "dependencia con capacidad de red declarada en Gradle"
fi

# (3) El manifiesto FUENTE no pide INTERNET (el APK fusionado lo audita el
#     gate post-build: ahi se cazan las AARs tramposas)
if grep -q 'android.permission.INTERNET' "$SRC/main/AndroidManifest.xml"; then
  fail "el manifiesto fuente declara android.permission.INTERNET"
fi

# (4) Sin backdoors de red declarativos
if grep -nE 'usesCleartextTraffic' "$SRC/main/AndroidManifest.xml"; then
  fail "configuracion de trafico de red presente en el manifiesto"
fi

# (5) El codigo nativo PROPIO no llama a APIs de red. llama.cpp se baja por
#     FetchContent en build (no vive en el repo); aqui se audita lo nuestro:
#     engine_jni.cpp y su CMakeLists.txt. Se buscan llamadas concretas,
#     no palabras sueltas, para no dispararnos por comentarios.
if [ -d "$SRC/main/cpp" ]; then
  if grep -RniE \
    'curl_easy|curl_global|curl_multi|getaddrinfo|gethostbyname|inet_addr|socket\s*\(' \
    "$SRC/main/cpp" \
    --include='*.cpp' --include='*.h' --include='*.c' --include='CMakeLists.txt' ; then
    fail "llamada de red detectada en el codigo nativo propio"
  fi
fi

if [ "$FAIL" -eq 0 ]; then
  echo "OK bunker pre-build: fuente y dependencias limpias"
fi
exit "$FAIL"
