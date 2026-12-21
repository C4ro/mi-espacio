@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
REM =====================================================================
REM  Mi Espacio - instalacion y optimizacion de la tablet SoyMomo Pro V1
REM  Uso: doble clic.   Opcion: instalar-windows.bat --rapido (salta paso 9)
REM  Lo desactivado se anota en desactivadas.txt; deshacer-windows.bat lo revierte.
REM =====================================================================
cd /d "%~dp0"
set PKG=cl.familia.miespacio
set LOG=%~dp0desactivadas.txt
set RAPIDO=0
if /i "%~1"=="--rapido" set RAPIDO=1

echo.
echo [0/10] Preparando herramientas
set ADB=
if exist "platform-tools\adb.exe" set ADB=platform-tools\adb.exe
if not defined ADB (
  echo    Descargando las herramientas oficiales de Google ^(platform-tools^)...
  curl -fsSL -o platform-tools.zip https://dl.google.com/android/repository/platform-tools-latest-windows.zip || goto :error_descarga
  powershell -NoProfile -Command "Expand-Archive -Force platform-tools.zip ." || goto :error_descarga
  del platform-tools.zip
  set ADB=platform-tools\adb.exe
)
if not exist MiEspacio.apk ( echo    Falta MiEspacio.apk en esta carpeta. & goto :fin_error )

echo.
echo [1/10] Buscando la tablet
echo    Si aparece "Permitir depuracion USB", marca "Permitir siempre" y toca PERMITIR.
%ADB% start-server >nul 2>&1
%ADB% wait-for-device
for /f "delims=" %%m in ('%ADB% shell getprop ro.product.model') do set MODELO=%%m
echo    Conectada: !MODELO!
for /f "skip=1 tokens=4" %%f in ('%ADB% shell df -h /data') do set LIBRE_ANTES=%%f
echo    Espacio libre antes: !LIBRE_ANTES!
echo # Apps desactivadas por instalar-windows.bat el %date% %time%>> "%LOG%"

echo.
echo [2/10] Instalando Mi Espacio
for /f "tokens=1 delims=/" %%l in ('%ADB% shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') do set LAUNCHER_ANTERIOR=%%l
%ADB% install -r MiEspacio.apk || goto :fin_error

echo [3/10] Permiso para medir el tiempo de uso
%ADB% shell appops set %PKG% GET_USAGE_STATS allow

echo [4/10] Mi Espacio como pantalla de inicio
%ADB% shell cmd package set-home-activity %PKG%/.MainActivity >nul

%ADB% shell pm list packages -e > "%TEMP%\me_hab.txt"

echo.
echo [5/10] Apps de SoyMomo
set COUNT=0
for /f "tokens=2 delims=:" %%p in ('findstr /i "momo" "%TEMP%\me_hab.txt"') do (
  echo      - %%p
  set /a COUNT+=1
)
if not "!LAUNCHER_ANTERIOR!"=="" if /i not "!LAUNCHER_ANTERIOR!"=="%PKG%" if /i not "!LAUNCHER_ANTERIOR!"=="android" if /i not "!LAUNCHER_ANTERIOR!"=="com.android.launcher3" (
  echo !LAUNCHER_ANTERIOR! | findstr /i "momo" >nul || echo      - !LAUNCHER_ANTERIOR!  ^(pantalla de inicio anterior^)
)
set /p OK="   Desactivar estas apps de SoyMomo? [s/n]: "
if /i "!OK!"=="s" (
  for /f "tokens=2 delims=:" %%p in ('findstr /i "momo" "%TEMP%\me_hab.txt"') do call :desactivar %%p %%p
  echo !LAUNCHER_ANTERIOR! | findstr /i "momo launcher3 android %PKG%" >nul || if not "!LAUNCHER_ANTERIOR!"=="" call :desactivar !LAUNCHER_ANTERIOR! !LAUNCHER_ANTERIOR!
)

echo.
echo [6/10] Apps de fabrica que no necesita (te pregunto una por una)
echo    No se toca nada que Android necesite, ni Play Store, ni Chrome.
call :ofrecer com.google.android.youtube "YouTube normal (sin filtro infantil)"
call :ofrecer com.google.android.gm "Gmail"
call :ofrecer com.google.android.apps.photos "Google Fotos"
call :ofrecer com.google.android.apps.tachyon "Google Duo / Meet"
call :ofrecer com.google.android.music "Play Musica"
call :ofrecer com.google.android.apps.youtube.music "YouTube Music"
call :ofrecer com.google.android.videos "Play Peliculas"
call :ofrecer com.google.android.apps.docs "Google Drive"
call :ofrecer com.google.android.apps.maps "Google Maps"
call :ofrecer com.google.android.apps.magazines "Google Noticias"
call :ofrecer com.google.android.apps.books "Play Libros"
call :ofrecer com.google.android.keep "Google Keep"
call :ofrecer com.google.android.calendar "Google Calendar"
call :ofrecer com.google.android.googlequicksearchbox "App de Google y Asistente"
call :ofrecer com.android.email "Correo"
call :ofrecer com.android.calendar "Calendario"
call :ofrecer com.android.music "Musica"

echo.
echo [7/10] Impedir que las apps sigan funcionando en segundo plano
for /f "tokens=2 delims=:" %%p in ('%ADB% shell pm list packages -3') do (
  if /i not "%%p"=="%PKG%" %ADB% shell cmd appops set %%p RUN_IN_BACKGROUND ignore >nul 2>&1
)
echo    Listo

echo.
echo [8/10] Ajustes de rendimiento
%ADB% shell settings put global window_animation_scale 0.5
%ADB% shell settings put global transition_animation_scale 0.5
%ADB% shell settings put global animator_duration_scale 0.5
%ADB% shell settings put global wifi_scan_always_enabled 0
%ADB% shell settings put global ble_scan_always_enabled 0
%ADB% shell pm trim-caches 128G >nul 2>&1
echo    Animaciones 0.5x, busqueda Wi-Fi/Bluetooth apagada, cache borrada

echo.
echo [9/10] Optimizar las apps instaladas
if "%RAPIDO%"=="1" (
  echo    Saltado ^(--rapido^)
) else (
  echo    Puede tardar entre 5 y 20 minutos. No desconectes la tablet.
  %ADB% shell cmd package bg-dexopt-job >nul 2>&1
  echo    Listo
)

echo.
echo [10/10] Resultado
for /f "skip=1 tokens=4" %%f in ('%ADB% shell df -h /data') do set LIBRE_DESPUES=%%f
echo    Espacio libre: antes !LIBRE_ANTES!  -^>  ahora !LIBRE_DESPUES!
%ADB% shell am start -n %PKG%/.MainActivity >nul
echo.
echo ===================== LISTO =====================
echo En la tablet aparece el asistente de Mi Espacio: toca Comenzar
echo y sigue los 4 pasos (apps, tiempo, palabras y PIN).
echo Para revertir todo: deshacer-windows.bat
pause
exit /b 0

:ofrecer
findstr /b /c:"package:%~1" "%TEMP%\me_hab.txt" >nul || exit /b 0
set R=
set /p R="   Desactivar %~2? [s/n]: "
if /i "!R!"=="s" call :desactivar %~1 "%~2"
exit /b 0

:desactivar
%ADB% shell pm disable-user --user 0 %~1 | findstr /c:"new state: disabled" >nul
if errorlevel 1 (
  echo    ! No se pudo desactivar %~2
) else (
  echo %~1>> "%LOG%"
  echo    Desactivada: %~2
)
exit /b 0

:error_descarga
echo    No se pudo descargar platform-tools. Revisa la conexion a internet.
:fin_error
echo.
echo Algo fallo. Revisa que la tablet este conectada y desbloqueada.
pause
exit /b 1
