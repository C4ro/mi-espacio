#!/bin/bash
# Deja la tablet como estaba: reactiva todo lo que desactivó el instalador,
# devuelve los permisos de segundo plano y quita Mi Espacio.
cd "$(dirname "$0")"
HERE="$(pwd)"
ADB=adb
[ -x "$HERE/platform-tools/adb" ] && ADB="$HERE/platform-tools/adb"
"$ADB" wait-for-device

if [ -f desactivadas.txt ]; then
  LISTA=$(grep -v '^#' desactivadas.txt | sort -u)
else
  LISTA=$("$ADB" shell pm list packages -d | tr -d '\r' | grep -i momo | sed 's/^package://')
fi
for p in $LISTA; do echo "Reactivando $p"; "$ADB" shell pm enable "$p" >/dev/null; done

for p in $("$ADB" shell pm list packages -3 | tr -d '\r' | sed 's/^package://'); do
  "$ADB" shell cmd appops set "$p" RUN_IN_BACKGROUND allow >/dev/null 2>&1
done
for k in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$ADB" shell settings put global $k 1.0
done

"$ADB" uninstall cl.familia.miespacio
[ -f desactivadas.txt ] && mv desactivadas.txt "desactivadas-revertidas-$(date +%Y%m%d%H%M).txt"
echo "Listo. Si la tablet pregunta qué pantalla de inicio usar, elige la de SoyMomo."
