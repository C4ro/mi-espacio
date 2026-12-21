#!/bin/bash
# =====================================================================
#  Mi Espacio — instalación y optimización de la tablet SoyMomo Pro V1
#
#  Uso (en Terminal):   bash instalar-mac.sh
#  Opciones:
#     --todo-si   responde "sí" a todas las preguntas (modo automático)
#     --rapido    se salta la optimización de apps (paso 9, la más lenta)
#
#  Todo lo que este script desactiva se anota en "desactivadas.txt"
#  y se puede revertir con:   bash deshacer-mac.sh
# =====================================================================
set -u
cd "$(dirname "$0")"
HERE="$(pwd)"
PKG=cl.familia.miespacio
LOG="$HERE/desactivadas.txt"

AUTO=0; RAPIDO=0
for a in "$@"; do
  case "$a" in
    --todo-si) AUTO=1 ;;
    --rapido)  RAPIDO=1 ;;
  esac
done

titulo() { printf "\n\033[1;36m%s\033[0m\n" "$1"; }
ok()     { printf "   \033[32m✓\033[0m %s\n" "$1"; }
aviso()  { printf "   \033[33m!\033[0m %s\n" "$1"; }

preguntar() {   # preguntar "texto" -> 0 si responde sí
  if [ "$AUTO" = 1 ]; then echo "   $1 [s/n]: s (automático)"; return 0; fi
  local r
  read -r -p "   $1 [s/n]: " r
  [ "$r" = "s" ] || [ "$r" = "S" ]
}

# ---------------------------------------------------------------------
titulo "[0/10] Preparando herramientas"
if [ -x "$HERE/platform-tools/adb" ]; then
  ADB="$HERE/platform-tools/adb"
elif command -v adb >/dev/null 2>&1; then
  ADB="$(command -v adb)"
else
  echo "   Descargando las herramientas oficiales de Google (platform-tools)..."
  curl -fsSL -o "$HERE/platform-tools.zip" \
    https://dl.google.com/android/repository/platform-tools-latest-darwin.zip || {
    echo "   No se pudo descargar. Revisa la conexión a internet del Mac."; exit 1; }
  unzip -q -o "$HERE/platform-tools.zip" -d "$HERE" && rm -f "$HERE/platform-tools.zip"
  xattr -dr com.apple.quarantine "$HERE/platform-tools" 2>/dev/null || true
  ADB="$HERE/platform-tools/adb"
fi
ok "adb: $ADB"
[ -f "$HERE/MiEspacio.apk" ] || { echo "   Falta MiEspacio.apk en esta carpeta."; exit 1; }

ash() { "$ADB" shell "$@" | tr -d '\r'; }

# ---------------------------------------------------------------------
titulo "[1/10] Buscando la tablet"
echo "   Si en la tablet aparece \"¿Permitir depuración USB?\", marca"
echo "   \"Permitir siempre\" y toca PERMITIR."
"$ADB" start-server >/dev/null 2>&1
"$ADB" wait-for-device
MODELO=$(ash getprop ro.product.model)
ANDROID=$(ash getprop ro.build.version.release)
ok "Conectada: $MODELO (Android $ANDROID)"
case "$MODELO" in
  *SoyMomo*|*Momo*) ;;
  *) aviso "Este script fue hecho para la SoyMomo Pro V1."
     preguntar "¿Seguir de todas formas?" || exit 1 ;;
esac

LIBRE_ANTES=$(ash df -h /data | awk 'NR==2{print $4}')
ok "Espacio libre antes: $LIBRE_ANTES"
echo "# Apps desactivadas por instalar-mac.sh el $(date '+%Y-%m-%d %H:%M')" >> "$LOG"

desactivar() {  # desactivar paquete "nombre"
  local out
  out=$("$ADB" shell pm disable-user --user 0 "$1" 2>&1 | tr -d '\r')
  if echo "$out" | grep -q "new state: disabled"; then
    echo "$1" >> "$LOG"; ok "Desactivada: $2"
  else
    aviso "No se pudo desactivar $2 ($out)"
  fi
}

# ---------------------------------------------------------------------
titulo "[2/10] Instalando Mi Espacio"
LAUNCHER_ANTERIOR=$(ash cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | cut -d/ -f1)
"$ADB" install -r "$HERE/MiEspacio.apk" | tr -d '\r' | tail -1

titulo "[3/10] Permiso para medir el tiempo de uso"
ash appops set $PKG GET_USAGE_STATS allow; ok "Listo"

titulo "[4/10] Mi Espacio como pantalla de inicio"
ash cmd package set-home-activity $PKG/.MainActivity >/dev/null; ok "Listo"
"$ADB" shell am startservice -n $PKG/.GuardService >/dev/null 2>&1 || true

# ---------------------------------------------------------------------
titulo "[5/10] Apps de SoyMomo"
HABILITADAS=$(ash pm list packages -e | sed 's/^package://')
MOMO=$(echo "$HABILITADAS" | grep -i momo)
if [ -n "$LAUNCHER_ANTERIOR" ] && [ "$LAUNCHER_ANTERIOR" != "$PKG" ] \
   && [ "$LAUNCHER_ANTERIOR" != "android" ] && [ "$LAUNCHER_ANTERIOR" != "com.android.launcher3" ] \
   && ! echo "$MOMO" | grep -qx "$LAUNCHER_ANTERIOR"; then
  MOMO=$(printf "%s\n%s" "$MOMO" "$LAUNCHER_ANTERIOR" | sed '/^$/d')
  echo "   (Se agrega la pantalla de inicio anterior: $LAUNCHER_ANTERIOR)"
fi
if [ -z "$MOMO" ]; then
  ok "No hay apps de SoyMomo activas"
else
  echo "$MOMO" | sed 's/^/     - /'
  if preguntar "¿Desactivar estas apps de SoyMomo?"; then
    for p in $MOMO; do desactivar "$p" "$p"; done
  fi
fi

# ---------------------------------------------------------------------
titulo "[6/10] Apps de fábrica que no necesita (te pregunto una por una)"
echo "   No se toca nada que Android necesite, ni Play Store, ni Chrome"
echo "   (Android 9 lo usa por dentro para mostrar páginas en otras apps)."
LISTA="com.google.android.youtube|YouTube normal (sin filtro infantil; ella usa YouTube Kids)
com.google.android.gm|Gmail
com.google.android.apps.photos|Google Fotos
com.google.android.apps.tachyon|Google Duo / Meet
com.google.android.music|Play Música
com.google.android.apps.youtube.music|YouTube Music
com.google.android.videos|Play Películas
com.google.android.apps.docs|Google Drive
com.google.android.apps.maps|Google Maps
com.google.android.apps.magazines|Google Noticias
com.google.android.apps.books|Play Libros
com.google.android.keep|Google Keep
com.google.android.calendar|Google Calendar
com.google.android.googlequicksearchbox|App de Google y Asistente
com.android.email|Correo
com.android.calendar|Calendario
com.android.music|Música"
while IFS='|' read -r p nombre <&3; do
  if echo "$HABILITADAS" | grep -qx "$p"; then
    if preguntar "¿Desactivar $nombre?"; then desactivar "$p" "$nombre"; fi
  fi
done 3<<EOF_LISTA
$LISTA
EOF_LISTA

# ---------------------------------------------------------------------
titulo "[7/10] Impedir que las apps sigan funcionando en segundo plano"
echo "   Los juegos y YouTube Kids funcionan igual mientras están abiertos;"
echo "   solo se les impide seguir gastando memoria cuando se cierran."
for p in $(ash pm list packages -3 | sed 's/^package://'); do
  [ "$p" = "$PKG" ] && continue
  ash cmd appops set "$p" RUN_IN_BACKGROUND ignore >/dev/null 2>&1
done
ok "Listo"

# ---------------------------------------------------------------------
titulo "[8/10] Ajustes de rendimiento"
ash settings put global window_animation_scale 0.5
ash settings put global transition_animation_scale 0.5
ash settings put global animator_duration_scale 0.5
ok "Animaciones a 0.5x"
ash settings put global wifi_scan_always_enabled 0
ash settings put global ble_scan_always_enabled 0
ok "Búsqueda de Wi-Fi/Bluetooth en segundo plano apagada"
ash pm trim-caches 128G >/dev/null 2>&1
ok "Archivos temporales (caché) borrados"

# ---------------------------------------------------------------------
titulo "[9/10] Optimizar las apps instaladas"
if [ "$RAPIDO" = 1 ]; then
  aviso "Saltado (--rapido)"
else
  echo "   Android \"precompila\" las apps para que abran más rápido."
  echo "   Puede tardar entre 5 y 20 minutos. No desconectes la tablet."
  ash cmd package bg-dexopt-job >/dev/null 2>&1
  ok "Listo"
fi

# ---------------------------------------------------------------------
titulo "[10/10] Resultado"
LIBRE_DESPUES=$(ash df -h /data | awk 'NR==2{print $4}')
ok "Espacio libre: antes $LIBRE_ANTES  ->  ahora $LIBRE_DESPUES"
RAM=$(ash cat /proc/meminfo | awk '/MemAvailable/{printf "%.0f MB", $2/1024}')
ok "Memoria disponible ahora: $RAM"
ash am start -n $PKG/.MainActivity >/dev/null
echo
echo "   ===================== LISTO ====================="
echo "   En la tablet aparece el asistente de Mi Espacio: toca Comenzar"
echo "   y sigue los 4 pasos (apps, tiempo, palabras y PIN)."
echo "   Para revertir todo:  bash deshacer-mac.sh"
