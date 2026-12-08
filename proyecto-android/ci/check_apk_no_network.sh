#!/usr/bin/env bash
# BUNKER - Gate post-build: auditoria binaria del APK fusionado.
# Uso: ci/check_apk_no_network.sh <ruta/al/app-debug.apk>
set -u
APK="$1"
FAIL=0
fail() { echo "FAIL bunker (APK): $1"; FAIL=1; }

if [ -z "${APK:-}" ] || [ ! -f "$APK" ]; then
  echo "FAIL bunker: APK no encontrado: ${APK:-<vacio>}"
  exit 1
fi

WORK=$(mktemp -d)
unzip -q "$APK" -d "$WORK/apk"

# (1) Permiso INTERNET en el manifiesto BINARIO fusionado.
#     Esto es lo que caza dependencias tramposas: una AAR transitiva puede
#     inyectar el permiso sin que aparezca nunca en el fuente.
AAPT2=$(ls "$ANDROID_HOME"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)
if [ -n "$AAPT2" ]; then
  if "$AAPT2" dump permissions "$APK" | grep -q 'INTERNET'; then
    fail "el manifiesto FUSIONADO declara INTERNET (revisar arbol con: gradle -p proyecto-android app:dependencies)"
  fi
else
  echo "AVISO bunker: aapt2 no encontrado, auditoria de permisos omitida"
fi

# (2) Marcadores de red dentro de los DEX
for dex in "$WORK"/apk/classes*.dex; do
  [ -f "$dex" ] || continue
  for marker in "okhttp3" "retrofit2" "com/android/volley" "org/apache/http" "io/ktor"; do
    if grep -qa "$marker" "$dex"; then
      fail "marcador de red '$marker' presente en $(basename "$dex")"
    fi
  done
done

# (3) Librerias nativas enlazadas contra sockets
for so in "$WORK"/apk/lib/*/*.so; do
  [ -f "$so" ] || continue
  if strings "$so" | grep -qE '^socket$'; then
    fail "la libreria nativa $(basename "$so") referencia el simbolo socket"
  fi
done

rm -rf "$WORK"
if [ "$FAIL" -eq 0 ]; then
  echo "OK bunker post-build: el APK es cero-red"
fi
exit "$FAIL"
