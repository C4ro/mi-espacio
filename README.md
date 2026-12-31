# Mi Espacio

Pantalla de inicio infantil para la tablet **SoyMomo Pro V1** (Android 9, 2 GB de RAM).
Reemplaza la interfaz de SoyMomo sin modificar el sistema operativo y deja la tablet optimizada.

## Qué hace

- **Asistente de configuración** en 4 pasos: apps permitidas, tiempo de pantalla, palabras bloqueadas y PIN de papás.
- **Apps permitidas:** solo se ven y se pueden abrir las apps elegidas. Si se abre otra, la tablet vuelve sola al inicio. Cada app puede tener su propio límite diario.
- **Tiempo de pantalla:** un límite para lunes a viernes y otro para el fin de semana, más hora de dormir con las noches que se elijan.
- **Uso seguido máximo:** dentro del tiempo del día, cuánto puede usarla sin parar (por ejemplo 1 hora) y luego un descanso obligatorio (5 a 30 minutos). Avisa 5 minutos antes.
- **Palabras bloqueadas:** si se escribe una (por ejemplo "roblox" o "mr beast") en un buscador o cuadro de texto, se borra y aparece un aviso. Usa el servicio de accesibilidad de Android, no guarda ni envía lo que se escribe y no lee contraseñas.
- **Modo papás:** se abre manteniendo presionado el candado 🔒 del inicio. Pide el PIN y da 15 minutos sin bloqueos para entrar a Ajustes o Play Store.
- **Tiempo extra:** cuando se acaba el tiempo, un adulto puede dar 15, 30 o 60 minutos con el PIN.

## Instalación

| Forma | Guía |
|---|---|
| Con un Mac o PC por cable USB (incluye optimizaciones automáticas) | [GUIA.md](GUIA.md) |
| Solo desde la tablet, con el APK | [GUIA-SIN-COMPUTADOR.md](GUIA-SIN-COMPUTADOR.md) |

Descarga siempre la última versión desde [Releases](https://github.com/C4ro/mi-espacio/releases/latest) o directo en la tablet con:

```
https://github.com/C4ro/mi-espacio/releases/latest/download/MiEspacio.apk
```

## Control remoto desde el celular

Página para papás: **https://c4ro.github.io/mi-espacio/** (se puede agregar a la pantalla de inicio del iPhone).

1. En la tablet: candado 🔒 → PIN → **Vincular celular**. Aparece un código QR que vence en 10 minutos y sirve una sola vez.
2. En el iPhone: escanear el QR con la Cámara, tocar **Vincular** y luego Compartir → **Agregar a inicio**.
3. Desde el celular se ve el uso de hoy, el de los últimos 7 días y los avisos (búsquedas bloqueadas, descansos, apps no permitidas). También se puede dar tiempo extra, pausar la tablet y cambiar límites, hora de dormir, apps y palabras.

Cómo funciona: la tablet se sincroniza con un servidor Supabase cada 30 segundos con la pantalla encendida y cada 5 minutos con la pantalla apagada. El servidor guarda todo en el esquema `mi_espacio`, que la API no expone, y solo responde a las funciones `me_*` ([`servidor/001_control_remoto.sql`](servidor/001_control_remoto.sql)). Esas funciones exigen el secreto de la tablet o el token del celular, y ambos se guardan como hash. Sin internet, la tablet sigue aplicando la configuración guardada. Los celulares vinculados se pueden quitar desde el modo papás.

## Actualizaciones automáticas

1. Cada cambio en `app/` que llega a `main` activa el flujo [`publicar.yml`](.github/workflows/publicar.yml): compila, firma con el secreto `FIRMA_JKS_BASE64` y publica un release `v<número>` con `MiEspacio.apk`.
2. La tablet consulta una vez al día la API de GitHub (`releases/latest`). Si hay un número de versión mayor, avisa con una notificación.
3. En el modo papás, sección **Actualizaciones**, se descarga e instala con el instalador de Android. Se conserva la configuración porque la firma es la misma.

Requisitos: repositorio **público** (la tablet descarga sin iniciar sesión) y el secreto `FIRMA_JKS_BASE64` con la clave en base64 (`base64 -i mi-espacio.jks | pbcopy` en Mac).

## Scripts (`scripts/`)

| Script | Qué hace |
|---|---|
| `instalar-mac.sh` / `instalar-windows.bat` | Instala la app, da el permiso de uso, la deja como pantalla de inicio, desactiva SoyMomo y las apps de fábrica que se elijan, restringe el segundo plano, acelera las animaciones, borra la caché y precompila las apps. Anota lo desactivado en `desactivadas.txt`. |
| `deshacer-mac.sh` / `deshacer-windows.bat` | Revierte todo lo anterior y desinstala Mi Espacio. |

Opciones de `instalar-mac.sh`: `--todo-si` (responde sí a todo) y `--rapido` (se salta la precompilación).

## Compilar

Requiere JDK 17 o superior y el Android SDK (`platforms;android-34` y `build-tools;36.0.0`). No usa Gradle ni Android Studio.

```bash
export ANDROID_HOME=/ruta/al/android-sdk
./build.sh            # genera MiEspacio.apk
./empaquetar.sh       # genera dist/MiEspacio-instalador.zip (APK + guías + scripts)
```

`build.sh` firma con `firma/mi-espacio.jks` y, si no existe, crea una clave nueva. **Esa carpeta no se sube al repositorio.** Guarda la clave en un lugar seguro: las versiones nuevas deben firmarse con la misma clave para instalarse encima de la anterior sin perder la configuración.

## Estructura

```
app/
  AndroidManifest.xml
  res/                      ícono, textos y configuración del filtro de palabras
  src/cl/familia/miespacio/
    MainActivity.java       pantalla de inicio infantil
    SetupActivity.java      asistente (bienvenida, apps, tiempo, palabras, PIN, resumen) y modo papás
    GuardService.java       vigila la app abierta y aplica límites y hora de dormir
    WordFilterService.java  filtro de palabras (servicio de accesibilidad)
    BlockedWordActivity.java aviso de palabra bloqueada
    TimeUpActivity.java     aviso de tiempo terminado y tiempo extra
    Remote.java             sincronización con el servidor del control remoto
    PairActivity.java       código QR para vincular el celular
    Updater.java            busca, descarga e instala versiones nuevas desde GitHub
    UpdateReceiver.java     resultado del instalador de Android
    Prefs.java, Usage.java  configuración guardada y cálculo del tiempo de uso
    Ui.java, FlowLayout.java componentes de interfaz
mockups/                    diseños de las pantallas (HTML y PNG)
docs/                       página para papás (GitHub Pages)
servidor/                   esquema y funciones del servidor (Supabase)
scripts/                    instaladores para Mac y Windows
```

## Límites conocidos

- El panel de notificaciones (Wi-Fi, brillo) sigue accesible: bloquearlo requiere modificar el sistema.
- El filtro de palabras no lee el texto dibujado dentro de juegos (por ejemplo el chat de Roblox) ni la búsqueda por voz. Tampoco filtra lo que aparece en pantalla, solo lo que se escribe.
- No hay control remoto desde el celular. Para eso se puede usar Google Family Link en paralelo.
