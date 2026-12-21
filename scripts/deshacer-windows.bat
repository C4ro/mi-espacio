@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
REM Deja la tablet como estaba: reactiva lo desactivado, devuelve los
REM permisos de segundo plano y quita Mi Espacio.
cd /d "%~dp0"
set ADB=adb.exe
if exist "platform-tools\adb.exe" set ADB=platform-tools\adb.exe
%ADB% wait-for-device

if exist desactivadas.txt (
  for /f "usebackq eol=# delims=" %%p in ("desactivadas.txt") do (
    echo Reactivando %%p
    %ADB% shell pm enable %%p >nul
  )
  ren desactivadas.txt desactivadas-revertidas.txt
) else (
  for /f "tokens=2 delims=:" %%p in ('%ADB% shell pm list packages -d ^| findstr /i "momo"') do (
    echo Reactivando %%p
    %ADB% shell pm enable %%p >nul
  )
)
for /f "tokens=2 delims=:" %%p in ('%ADB% shell pm list packages -3') do (
  %ADB% shell cmd appops set %%p RUN_IN_BACKGROUND allow >nul 2>&1
)
%ADB% shell settings put global window_animation_scale 1.0
%ADB% shell settings put global transition_animation_scale 1.0
%ADB% shell settings put global animator_duration_scale 1.0
%ADB% uninstall cl.familia.miespacio
echo Listo. Si la tablet pregunta que pantalla de inicio usar, elige la de SoyMomo.
pause
