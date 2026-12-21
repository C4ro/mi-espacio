# Mi Espacio: guía de instalación y optimización
### Tablet SoyMomo Pro V1 · Android 9 · 2 GB de RAM

## Qué vamos a hacer

1. **Dejar la tablet limpia** con un restablecimiento de fábrica.
2. **Cambiar la pantalla infantil de SoyMomo por Mi Espacio**, nuestra app.
3. **Optimizarla:** apagar las apps que no usa, impedir que las apps funcionen en segundo plano, acelerar las animaciones, borrar archivos temporales y precompilar las apps.

**Android 9 sigue siendo el sistema operativo.** SoyMomo no es un sistema operativo: son apps que corren encima de Android. Las vamos a apagar y en su lugar queda Mi Espacio, así que no habrá dos "sistemas" funcionando al mismo tiempo.

**Todo se puede deshacer** con un solo comando (al final de la guía).

**Tiempo total:** unos 40 minutos.

---

## Antes de empezar

- [ ] El Mac, con internet.
- [ ] El cable USB de la tablet. Si tu Mac solo tiene puertos USB-C, necesitas un adaptador.
- [ ] La tablet con más de 50% de batería.
- [ ] La carpeta **MiEspacio**, descomprimida desde `MiEspacio-instalador.zip`. Déjala en el **Escritorio**.
- [ ] El correo y la clave de la cuenta de Google que usará la tablet.

---

## Parte 1: en la tablet (15 minutos)

### 1.1 Respaldar
Si hay fotos o dibujos que quieras guardar, pásalos al computador o a Google Fotos. **El paso siguiente borra todo.**

### 1.2 Restablecer de fábrica
1. Abre **Ajustes**.
2. **Sistema → Avanzado → Opciones de restablecimiento → Borrar todos los datos (restablecer estado de fábrica)**.
3. Toca **Restablecer tablet** y luego **Borrar todo**.
4. Espera a que se reinicie (unos 5 minutos).

### 1.3 Configurar de nuevo
1. Elige el idioma y conéctate al **Wi-Fi**.
   - **Si dice "Conectado, sin internet"**, conéctala al **hotspot de tu celular** solo para esta configuración. El Wi-Fi de la casa lo vemos después.
2. Inicia sesión con la cuenta de Google.
3. Salta todo lo opcional (huella, asistente, etc.).
4. Si aparece la pantalla de SoyMomo pidiendo configuración, ciérrala o sáltala. La vamos a reemplazar.

### 1.4 Instalar las apps que usará
1. Abre **Play Store**.
2. Instala **YouTube Kids** y los juegos que quieras.
   Conviene instalarlos ahora, porque después el script los deja optimizados.

### 1.5 Activar el "modo desarrollador"
1. **Ajustes → Acerca de la tablet**.
2. Baja hasta **Número de compilación** y tócalo **7 veces seguidas**.
3. Aparece el mensaje *"Ahora eres desarrollador"*. Si pide el PIN de la tablet, ingrésalo.

### 1.6 Activar la depuración USB
1. **Ajustes → Sistema → Avanzado → Opciones de desarrollador**.
2. Activa **Depuración USB** y toca **Aceptar** en el aviso.

---

## Parte 2: en el Mac (20 minutos, casi todo es esperar)

### 2.1 Conectar la tablet
1. Conecta la tablet al Mac con el cable.
2. **Desbloquea la tablet** y déjala encendida.
3. Si aparece *"¿Permitir depuración USB?"*, marca **"Permitir siempre desde este computador"** y toca **Permitir**.
   Si no aparece, no te preocupes: aparecerá cuando corra el script.

### 2.2 Abrir la Terminal
Presiona **⌘ + Espacio**, escribe **Terminal** y presiona **Enter**.

### 2.3 Correr el instalador
En la Terminal, escribe exactamente esto y presiona **Enter**:

```
bash ~/Desktop/MiEspacio/instalar-mac.sh
```

> Si dejaste la carpeta en otro lugar: escribe `bash ` (con un espacio al final), arrastra el archivo `instalar-mac.sh` a la ventana de la Terminal y presiona Enter.

### 2.4 Qué hace el script, paso a paso

| Paso | Qué hace | ¿Te pregunta algo? |
|---|---|---|
| 0 | Descarga las herramientas oficiales de Google para comunicarse con la tablet (solo la primera vez) | No |
| 1 | Detecta la tablet y anota el espacio libre | No |
| 2 a 4 | Instala Mi Espacio, le da permiso para medir el tiempo de uso y la deja como pantalla de inicio | No |
| 5 | Muestra las apps de SoyMomo y las desactiva | **Sí**: responde `s` |
| 6 | Apps de fábrica que no necesita, **una por una** | **Sí**: mira la tabla de abajo |
| 7 | Impide que las apps sigan funcionando en segundo plano | No |
| 8 | Animaciones más rápidas, apaga búsquedas de Wi-Fi y Bluetooth en segundo plano, borra archivos temporales | No |
| 9 | Precompila las apps para que abran más rápido (**5 a 20 minutos**, no desconectes nada) | No |
| 10 | Muestra el espacio libre antes y después, y la memoria disponible | No |

Para responder, escribe **`s`** (sí) o **`n`** (no) y presiona **Enter**.

### 2.5 Qué responder en el paso 6

| App | Recomendación | Por qué |
|---|---|---|
| YouTube normal | **s** | Ella usa YouTube Kids. El normal no tiene filtro infantil. |
| Gmail | **s** | No lo necesita. |
| Google Fotos | **s**, salvo que respalde fotos | Funciona en segundo plano y gasta memoria. |
| Duo / Meet | **s**, salvo que haga videollamadas | |
| Play Música, YouTube Music, Play Películas, Play Libros, Noticias | **s** | No los usa. |
| Drive, Maps, Keep, Calendar, Correo, Calendario, Música | **s** | No los usa. |
| App de Google y Asistente | **s** | Es de las que más memoria gasta. |

**No aparecen en la lista** (no se tocan): Play Store, Chrome, Ajustes, Cámara, servicios de Google. Android o YouTube Kids los necesitan.

### 2.6 Al terminar
Verás **"LISTO"** en la Terminal. Ya puedes desconectar la tablet.

---

## Parte 3: el asistente de Mi Espacio en la tablet (5 minutos)

Al terminar el script, en la tablet aparece *"¡Hola! Vamos a preparar la tablet"*. Toca **Comenzar** y sigue los 4 pasos:

1. **Apps:** enciende YouTube Kids y los juegos. Toca una app para darle un límite propio. El permiso de uso ya lo dio el script.
2. **Tiempo:** horas de lunes a viernes, de fin de semana, y hora de dormir.
3. **Palabras bloqueadas:** toca **Activar** → **"Mi Espacio: filtro de palabras"** → actívalo y acepta la advertencia de Android. Vuelve con ◀ y ajusta la lista.
4. **PIN:** 4 números, dos veces. **No se lo muestres a ella.**

En el resumen final toca **Ir a la pantalla de inicio**.

Para cambiar algo después: **mantén presionado el candado 🔒** del inicio e ingresa el PIN. Se abre el **modo papás**, con el mismo resumen y botones para editar cada parte.

---

## Uso diario

- **Instalar un juego nuevo:** candado → PIN → **Abrir Play Store** → instalar → vuelve a Mi Espacio → candado → PIN → fila **Apps** → enciéndelo.
- **Dar tiempo extra:** cuando aparece el aviso de "se acabó el tiempo", toca **"Papás: dar más tiempo"** y elige 15, 30 o 60 minutos.
- **Entrar a Ajustes de Android:** candado → PIN → **Abrir Ajustes de Android**. Tienes 15 minutos sin bloqueos.

---

## Si el Wi-Fi de la casa sigue sin internet

1. Mira la IP de tu celular conectado al mismo Wi-Fi: en iPhone, **Ajustes → Wi-Fi → (i)**. Ejemplo: `192.168.1.34`.
2. En la tablet: **Ajustes → Wi-Fi**, mantén presionada la red → **Modificar red → Opciones avanzadas**:
   - **Configuración IP:** Estática
   - **Dirección IP:** los tres primeros números como en tu celular y un último número alto. Ejemplo: `192.168.1.150`
   - **Puerta de enlace:** lo mismo terminado en `.1`. Ejemplo: `192.168.1.1`
   - **Longitud de prefijo:** `24`
   - **DNS 1:** `8.8.8.8` · **DNS 2:** `1.1.1.1`
3. Guarda. Si sigue sin funcionar, el router está bloqueando la tablet: revisa si tiene filtro de dispositivos o control parental.

---

## Deshacer todo

Conecta la tablet y en la Terminal escribe:

```
bash ~/Desktop/MiEspacio/deshacer-mac.sh
```

Esto reactiva todo lo que se desactivó (la lista está en `desactivadas.txt`), devuelve las animaciones normales y desinstala Mi Espacio.

---

## Problemas comunes

| Mensaje o problema | Solución |
|---|---|
| Se queda en "Buscando la tablet" | Desbloquea la tablet, desconecta y conecta el cable, y acepta "Permitir depuración USB". Prueba otro cable: algunos solo cargan. |
| **"unauthorized"** | Lo mismo: falta tocar **Permitir** en la tablet. |
| macOS dice que **"adb" no se puede abrir** porque el desarrollador no se puede verificar | **Ajustes del Sistema → Privacidad y seguridad → "Abrir igualmente"**, y vuelve a correr el script. |
| "No se pudo desactivar" una app de SoyMomo | Es su control parental protegido. En la tablet ve a **Ajustes → Seguridad → Apps de administración del dispositivo**, desactiva la de SoyMomo y vuelve a correr el script. |
| La tablet pregunta qué pantalla de inicio usar | Elige **Mi Espacio** y luego **Siempre**. |
| Un juego no aparece en la lista | Revisa que esté instalado y búscalo en el paso de **Apps** del modo papás. |
| El filtro de palabras no hace nada | En el modo papás, la fila de palabras dice "Filtro sin activar": entra y toca **Activar**. |
