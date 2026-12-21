#!/usr/bin/env bash
# Arma dist/MiEspacio-instalador.zip con el APK, las guías y los scripts.
set -euo pipefail
cd "$(dirname "$0")"
[ -f MiEspacio.apk ] || ./build.sh
rm -rf dist && mkdir -p dist/MiEspacio
cp MiEspacio.apk GUIA.md GUIA-SIN-COMPUTADOR.md scripts/* dist/MiEspacio/
sed -i 's/\r\?$/\r/' dist/MiEspacio/*.bat          # Windows necesita fin de línea CRLF
chmod +x dist/MiEspacio/*.sh
(cd dist && zip -qr MiEspacio-instalador.zip MiEspacio)
echo "OK -> $(pwd)/dist/MiEspacio-instalador.zip"
