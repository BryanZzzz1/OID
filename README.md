<div align="center">

<img src="public/logo.svg" alt="OID" width="110">

# OID

**Un marcador visual propio que lleva información de una pantalla a un móvil — y de un móvil a una pantalla — sin cuentas y sin instalar nada en la pantalla.**

[Cómo funciona](#cómo-funciona) · [Diseño](#diseño) · [El marcador](#el-marcador) · [Qué puede hacer](#qué-puede-hacer-oid) · [App Android](#app-android) · [Probar y desplegar](#probar-y-desplegar) · [Límites](#límites) · [Avance y reutilización](docs/AVANCE.md)

<br>

<img src="docs/img/web-inicio.png" alt="Web de OID: bloque del marcador a la izquierda e instrucciones a la derecha, en negro" width="760">

</div>

---

## ¿Qué es?

OID es un **marcador visual propio**: una rejilla de celdas redondeadas dentro de un marco oscuro que codifica un identificador de 25 bits (**33.554.432** combinaciones). **No es un QR** ni usa su estándar: solo lo leen las apps que conocen su formato.

Aquí se usa para algo concreto: **enviar un link de tu móvil a cualquier pantalla con navegador**, igual que se empareja WhatsApp Web, pero para links. La pantalla no necesita sesión, cuenta ni instalar nada.

## Cómo funciona

```mermaid
sequenceDiagram
    participant P as Pantalla (web)
    participant S as Servidor
    participant M as Móvil (app)
    P->>S: POST /api/session
    S-->>P: código de 25 bits + token privado
    P->>P: dibuja el marcador con ese código
    M->>M: lee el marcador con la cámara
    M->>S: POST /api/send {código, link}
    loop cada 1,5 s
        P->>S: GET /api/poll (con el token)
    end
    S-->>P: el link, una sola vez
    P->>P: barra de carga y abre el link
```

- El marcador lleva **solo el código de sesión**, nunca el link.
- El link espera en un buzón temporal de **2 minutos** y se borra al entregarse. No se guarda nada más.
- Solo la pantalla que abrió la sesión puede recoger el link, porque es la única que tiene el token.
- Si no se puede escanear, también se puede **escribir el código** que aparece bajo el marcador.

<div align="center">
<img src="docs/img/web-recibido.png" alt="Pantalla de link recibido con la barra de carga" width="640">
</div>

## Diseño

La interfaz sigue una línea de **diseño gráfico en negro**, inspirada en el estilo *Graphic Realism* de Marathon (Bungie): el diseño gráfico como lenguaje del mundo, con jerarquía clara y poca superficie decorativa. Aquí se traduce a un solo color: **negro, blanco hueso y grises**.

**Rasgos del estilo**

- **Bloques de bordes duros** con dos esquinas cortadas, en lugar de tarjetas redondeadas.
- **Tipografía pesada en mayúsculas** para los títulos, y **microtexto técnico** en monoespaciada para etiquetas, contadores y estados (`EN ESCUCHA`, `SESIÓN 120 S`, `REV. 02`).
- **Rayas de advertencia** como motivo gráfico (la barra de carga de antes ya no existe: los links ya no se abren solos).
- **Fondo vivo:** rejilla que se desplaza despacio, ruido fino y una barra de escaneo que baja por la pantalla. Se detiene si el sistema pide "reducir movimiento".
- **Botones de bloque blanco** con una esquina cortada.
- **Código de barras decorativo** y numeración (`01`, `02`, `03`) en los pasos y en las preguntas.

**Web**

- Dos bloques del mismo tamaño: el marcador y las instrucciones; en el móvil se apilan con el mismo ancho.
- El marcador va sobre un cuadro blanco, porque la cámara necesita ese margen claro para leerlo. El resto del bloque es negro.
- La barra del navegador del móvil es negra como la página, así que no se nota ninguna franja.
- **Preguntas frecuentes** con estilo de documentación: temas en un lateral (en el móvil pasan a una fila deslizable), buscador que resalta lo encontrado, contador por tema y botón para expandir o contraer todo. La tecla `/` enfoca el buscador y `Esc` lo limpia.

<div align="center">
<img src="docs/img/web-recibido.png" alt="Pantalla de link recibido con la barra de rayas de advertencia" width="640"><br>
<img src="docs/img/web-faq.png" alt="Preguntas frecuentes: temas a un lado, buscador y filas numeradas" width="560">
<img src="docs/img/web-movil.png" alt="La web en un móvil" width="250">
</div>

**Logo:** un bloque negro de esquinas cortadas con las letras OID en blanco hueso, una marca de esquina y una franja de advertencia. Está en [`public/logo.svg`](public/logo.svg) y se repite en el ícono de la app y en los íconos de la web.

<div align="center"><img src="docs/img/logo.svg" alt="Logo de OID" width="120"></div>

**App Android:** mismo negro, bloques rectos y microtexto, con un **menú inferior** de cuatro pestañas (Enviar, Recibir, Ofrecer y Ajustes). La pestaña activa es un bloque blanco. Más abajo se describe.

La base visual compartida de la web está en [`public/oid.css`](public/oid.css).

## El marcador

<table>
<tr>
<td width="260" align="center"><img src="docs/img/marcador-ejemplo.svg" alt="Marcador OID de ejemplo" width="240"><br><sub>Ejemplo: código 1 234 567</sub></td>
<td>

| | |
|---|---|
| **Estructura** | Silueta oscura (cuadrada o circular) sobre zona blanca y rejilla de 7×7 celdas (o 3 anillos en el estilo Sello) |
| **Identificador** | 25 bits → 33.554.432 códigos |
| **Orientación** | Tres esquinas con tinta y una vacía: se lee **girado en cualquier ángulo** |
| **Versión** | 4 bits (formato actual: 2) |
| **Integridad** | CRC-16/CCITT-FALSE: descarta lecturas erróneas |
| **Estilos** | 6 (A Bloque, B Cinta, C Terminal, D Barras, E Sello, F Cruces), con el **mismo dato**; la web elige uno distinto en cada sesión y no se puede escoger a mano |

</td>
</tr>
</table>

**Cómo se lee** (en el propio dispositivo, sin internet):

1. La cámara captura un fotograma y OpenCV lo pasa a blanco y negro.
2. Busca cuadriláteros y corrige la perspectiva.
3. Lee cada celda comparándola con el marco que la rodea, no con un umbral global (tinta oscura en el estilo D, clara sobre fondo oscuro en A, B, C y F), así aguanta mejor los reflejos de pantalla. El estilo E se lee por anillos.
4. Prueba las 4 rotaciones (en el sello, todos los giros) y comprueba orientación, versión y CRC.
5. Devuelve el identificador. En la app, debe salir igual en dos fotogramas seguidos.

La especificación exacta del formato está en [`public/oid.js`](public/oid.js).

## Qué puede hacer OID

- **Emparejar pantallas y móviles** para pasar links, textos (hasta 2.000 caracteres) y archivos de hasta 10 MB (imágenes, PDF, documentos, ZIP; no se envían programas como APK o EXE…), como en esta web. Los archivos de más de 3 MB se comprimen si conviene y viajan en trozos cifrados de 2 MB; las imágenes grandes se convierten a WebP en el móvil. La pantalla nunca abre nada sola: muestra el texto y ofrece descargar los archivos con su huella SHA-256. También funciona al revés: la web cifra el envío en el navegador y muestra un código de 10 caracteres que se escribe en **Recibir** en la app (caduca en 2 minutos y se borra al descargarlo).
- **Enviar y recibir con código**: la web cifra el envío en el navegador y muestra un código de 10 caracteres (clave por PBKDF2). Se recibe escribiéndolo en **Recibir** de la app o en **Recibir con código** de otra web (PC a PC). El archivo se descarga con un botón y se guarda en `Descargas/OID`; caduca en 2 minutos y se borra al descargarlo.
- **Temas de color**: 20 paletas, en un selector desplegable (botón **Color**, arriba a la derecha en la web; Ajustes en la app): siete de un solo color, seis con el blanco como principal y un acento, y siete **claras** con los colores invertidos (fondo blanco y letras negras; en las de color, el color brillante del marcador va en botones, franjas y líneas). Solo cambian el tono, no el diseño. En los temas de un color el marcador también toma el color; en los de blanco principal sigue en blanco; en los claros no se invierte.
- **Cifrado de extremo a extremo**: ECDH P-256 + HKDF-SHA256 + AES-256-GCM. El servidor solo guarda datos cifrados durante 2 minutos. Detalle y límites en [`public/cifrado.js`](public/cifrado.js) y en el FAQ; prueba cruzada app↔web en [`tools/test_cifrado.js`](tools/test_cifrado.js).
- **Identificar objetos**: cada marcador es un código único ligado a un serial, un nombre, notas y hasta 5 atributos personalizados.
- **Generarse sin red**: el marcador se dibuja en SVG en el propio móvil y se puede exportar.
- **Guardarse en la nube o en local**: una bóveda local en el móvil (SQLite) o un servidor, según un interruptor.
- **Funcionar sin internet**: leer el marcador no necesita red; la búsqueda prueba primero la nube y cae a la bóveda local.
- **Convivir con QR y texto**: el escáner tiene tres modos — OID, QR/códigos de barras y OCR para leer texto en placas o etiquetas dañadas.
- **Llevar un historial de eventos** por OID (creación y lectura, con dispositivo y hora).
- **Entrar por escritura manual**: el código numérico sirve cuando no se puede escanear.

Todo esto con más detalle en las [preguntas frecuentes](https://oid-marker.vercel.app/faq.html) de la web.

## App Android

App nativa en Kotlin, en [`android/`](android). Es el lado del móvil: lee el marcador de la pantalla con la cámara y le envía el link. Se llama **OID**, con el mismo logo que la web.

**Qué hace**

- El menú inferior tiene **cuatro pestañas**: Enviar, Recibir, Ofrecer y Ajustes. Cada una de las tres primeras ofrece lo mismo en dos formas: **con código** o **con marcador**.
- **Enviar** (pensada para la **versión web de escritorio**): botón **+ Añadir link, texto o archivo** (abre una ventana con Pegar, Link, Texto, Imagen, PDF u otro archivo) y luego **Enviar con marcador** (abre solo el escáner y se apunta al marcador de la web) o **Enviar con código** (se escribe el número que muestra la web). Junto al distintivo «Para la versión web» está la dirección de la web con botones **Copiar** y **Abrir**.
- **Ofrecer** (móvil a móvil, página completa): texto, links y documentos PDF, Word o Excel (hasta 10 MB; no fotos ni programas). **Ofrecer con código** da 10 caracteres que el otro escribe en Recibir; **Ofrecer con marcador** muestra el marcador propio (dibujado con `oid.js` en un WebView, con los 6 estilos y los colores de la web).
- **Recibir** (página completa): **Recibir con el código** (10 caracteres), **Recibir con marcador** (escáner a pantalla completa para leer el marcador de quien ofrece) o **Mostrar mi marcador** (quien envía lo escanea con *Enviar con marcador*). Ambos comparan una verificación de 4 dígitos. Lo recibido se muestra o se guarda en `Descargas/OID` con **Descargar** y **Abrir**.
- **Compartir desde otras apps**: al compartir un link, texto, foto o archivo hacia OID aparece primero una vista para elegir **marcador** (abre la cámara) o **código** (muestra la dirección de la web y pide el número), cada una con un ejemplo animado.
- **Marcadores musicales de ONX («Surco»)**: los escáneres también leen el marcador de una canción, playlist o búsqueda de [ONX](https://github.com/BryanZzzz1/ONX); la app dice qué es y **pregunta antes de abrir ONX** (`onx://…`). Ver la sección del marcador musical.
- **Ajustes → Ayuda**: un **tutorial** de 7 pasos con demostraciones gráficas animadas (y botones «Probar» que llevan a cada pestaña) y **preguntas frecuentes** dentro de la app, con buscador. Más el selector de color y las actualizaciones.
- **Widgets** de la pantalla de inicio: *Accesos de OID* (4×1: Enviar, Recibir, Ofrecer, Escanear) y *Rápido de OID* (2×1: Pegar y enviar, Escanear).
- Mientras envía muestra un cargador con aspecto de carretera, y el resultado en una tarjeta de estado. Pantalla completa (barras del sistema transparentes), diseño negro de bloques rectos y microtexto técnico, como la web.
- **Actualizador integrado**: se actualiza sin desinstalar (ver más abajo).

**Cómo está hecha**

| Archivo | Qué hace |
|---|---|
| `MainActivity.kt` | Una sola actividad con cuatro pestañas y el escáner a pantalla completa. Envía con `POST /api/send` y `POST /api/oferta`; recibe con `GET /api/poll` y `GET /api/oferta`; lee enlaces compartidos con `GET /api/compartir`. |
| `Cifrado.kt` | Cifrado de extremo a extremo (sesión por ECDH, ofertas por código, archivos en trozos). Solo usa Java estándar; se prueba en el PC con `android/verificador`. |
| `ImagenWebp.kt` | Convierte imágenes grandes a WebP antes de enviarlas. |
| `OidDetector.kt` | Lector del marcador OID con OpenCV: contornos, perspectiva y umbral local por celda. Mismo algoritmo que `tools/oid_detector.py`. |
| `OidSurcoDetector.kt` | Lector del marcador musical «Surco» (espiral). Mismo algoritmo que `tools/oid_surco.py`. |
| `AyudaContenido.kt`, `TutorialDemoView.kt` | Textos del tutorial y de las preguntas frecuentes, y las demostraciones animadas del tutorial (se dibujan con `Canvas`). |
| `OidWidgets.kt` | Los dos widgets de la pantalla de inicio y los atajos que abren la app. |
| `VisorView.kt`, `CarreteraView.kt` | Marco de escaneo sobre la cámara y cargador de rayas de advertencia. |
| `Actualizador.kt` | Busca, descarga, verifica e instala versiones nuevas. |

**Datos técnicos**

- Cámara con CameraX 1.3, lectura con OpenCV 4.11, Material 3. `minSdk 26`, `targetSdk 35`, compilada con SDK 36.
- Solo arm64 (casi todos los móviles actuales). El APK release pesa unos 28 MB.
- Permisos: cámara, internet e instalar paquetes (solo para el actualizador). Los widgets no piden permisos: el portapapeles se lee con la app abierta.
- La build **release** está firmada con una clave propia, no es depurable y solo habla por https (`usesCleartextTraffic` es `false`). La build *debug* sí permite http, para probar contra el PC por wifi. Para una tienda como Google Play falta generar un `.aab` y revisar la política de instalación de paquetes del actualizador.

**Qué está probado y qué no**

- El lector de Kotlin da los mismos resultados que el de Python sobre cientos de imágenes simuladas (marcador OID y Surco), y la web y la app coinciden en el formato.
- El autor ha probado en un móvil real las versiones recientes: el menú nuevo, leer un marcador de canción de ONX y abrirlo, compartir playlists, el tutorial y los widgets. No se han probado en dispositivo todos los flujos (por ejemplo Ofrecer/Recibir móvil a móvil con dos teléfonos o el actualizador en cada versión) y no hay emulador aquí; el cifrado y las llamadas al servidor sí se prueban en el PC. Detalle en [`docs/AVANCE.md`](docs/AVANCE.md).

**APK ya compilado:** versión 0.41 en las [*Releases*](https://github.com/BryanZzzz1/OID/releases) del repositorio (archivo `OID-release.apk`). 

```bash
cd android
./gradlew assembleDebug        # APK de depuración en app/build/outputs/apk/debug/
./gradlew assembleRelease      # APK release, firmado (ver "Firmar la app")
```

Requisitos: JDK 17, Android SDK (plataforma 36) y un archivo `android/local.properties` con `sdk.dir=<ruta del SDK>`.

### Actualizar la app sin desinstalarla

La app trae un actualizador: al abrirla consulta `<servidor>/app/version.json` y, si hay una versión mayor, ofrece descargarla e instalarla encima. Android solo la acepta si está **firmada con la misma clave** que la instalada, así que no se puede colar un APK ajeno.

Para publicar una versión nueva:

1. Sube `versionCode` y `versionName` en `android/app/build.gradle.kts` y compila.
2. Crea una *Release* en GitHub (por ejemplo `v0.3`) y adjunta el APK.
3. Actualiza `public/app/version.json` con el nuevo `versionCode`, `versionName`, `apkUrl` y el SHA-256 del APK (`Get-FileHash <apk>`), y despliega la web.

### Firmar la app

La build release se firma con una clave propia que **no está en el repositorio**. Los datos van en `android/keystore.properties` (ignorado por Git):

```properties
storeFile=F:/ruta/a/oid-release.jks
storePassword=...
keyAlias=oid
keyPassword=...
```

Sin ese archivo, `assembleRelease` genera un APK sin firmar. **Guarda una copia segura de la clave `.jks` y de sus contraseñas:** Android solo instala una actualización firmada con la misma clave que la instalada. Si se pierde, los usuarios tendrían que desinstalar la app para instalar una versión firmada con otra clave.

La versión de depuración que se instaló antes usa otra clave, así que **no se actualiza encima** con la release: hay que desinstalarla una vez.

El detector de Kotlin se verifica en el PC con el proyecto [`android/verificador`](android/verificador), que ejecuta el mismo `OidDetector.kt` sobre imágenes.

## Probar y desplegar

**En local** (sin dependencias, guarda en memoria):

```bash
node dev.js        # http://localhost:3000
```

**En Vercel:**

1. Importa este repositorio y pulsa *Deploy* sin cambiar nada.
2. En *Storage* añade **Upstash Redis** y conéctalo al proyecto (crea `KV_REST_API_URL` y `KV_REST_API_TOKEN`).
3. Haz *Redeploy* para que tome las variables. Sin Redis, `/api/session` responde con error.

| Ruta | Qué hace |
|---|---|
| `/` | Muestra el marcador y espera el link. |
| `/faq.html` | Preguntas frecuentes sobre OID. |
| `/api/session` | `POST {pub}`. Crea una sesión: devuelve el código de 25 bits y un token privado. |
| `/api/clave` | `GET ?code=`. Clave pública de esa sesión, para cifrar. |
| `/api/send` | `POST {code, enc}`. Deja el envío cifrado en el buzón de esa sesión (`url` o `text` en claro solo por compatibilidad con apps antiguas). |
| `/api/poll` | `GET ?code=&token=[&ack=1]`. La pantalla recoge el envío; `ack` lo confirma y borra. |
| `/api/oferta` | `POST {id, iv, ct}` deja un sobre cifrado con código; `GET ?id=` lo recoge; `POST {id, ack}` lo borra. |
| `/api/trozo` | Trozos cifrados de archivos grandes (`POST`, `GET ?id=&i=`, `POST {id, n, ack}`). |
| `/api/limites` | `GET`. Límites de texto, archivo y trozo. |
| `/app/` | Página de pruebas para enviar escribiendo el código. |

## Marcador musical «Surco» y enlaces para compartir

Para compartir con [ONX](https://github.com/BryanZzzz1/ONX) (el reproductor del mismo autor) hay un segundo marcador, **Surco**: un disco con 92 rayitas en espiral que lleva 4 bits de tipo, 64 bits y 24 bits de verificación. Con el tipo `10` el marcador lleva el ID de una canción de YouTube (no caduca); con el tipo `11` lleva un **código de enlace** de 11 caracteres que apunta a una playlist o una búsqueda guardada en el servidor.

- **Servidor:** `POST /api/compartir` guarda 30 días una canción, una búsqueda o una playlist (solo esos tres tipos, con datos de forma fija; nunca direcciones web) y devuelve el código. `GET /api/compartir?c=<código>` lo devuelve. Límites por IP: 30 enlaces y 2 MB por hora. Usa el mismo Upstash que el resto, sin variables nuevas.
- **Página `/c/<código>`:** muestra lo compartido como texto, con «Abrir en ONX» (`onx://c/<código>`) y la descarga de OID y de ONX. Nunca se abre sola.
- **App OID:** los escáneres leen el Surco, muestran qué es (canción, playlist o búsqueda) y **preguntan antes de abrir ONX**. Todo lo que llega se trata como dato no confiable: se valida el formato y nada se abre solo.
- **ONX** crea el marcador y el código al compartir y abre `onx://cancion/<id>` y `onx://c/<código>` en Android; en escritorio se recibe con **Recibir por código**. El registro de `onx://` en Windows y Linux sigue pendiente.
- **Código:** generador en `public/oid-musica.js`, detector de referencia en `tools/oid_surco.py` (pruebas: `tools/test_surco.py`) y su versión Kotlin en `OidSurcoDetector.kt`. En imágenes simuladas lee 100 % en limpio, pequeño, inclinado, desenfocado, poca luz y capturas comprimidas; con reflejo fuerte 75–97 % y 62–85 % con todo mal a la vez (varía entre muestras). Con cámara real se probó en un móvil (canciones y playlists).

## Pruebas del marcador

El detector de referencia ([`tools/oid_detector.py`](tools/oid_detector.py)) y sus pruebas ([`tools/test_oid.py`](tools/test_oid.py)):

```bash
pip install opencv-python numpy pillow
python tools/test_oid.py <carpeta_de_salida>
```

Para los 6 estilos: [`tools/test_estilos.py`](tools/test_estilos.py) (degradaciones tipo cámara) y [`tools/limites_estilos.py`](tools/limites_estilos.py) (tamaño, inclinación y desenfoque máximos). Con imágenes simuladas, los 6 se leen al 100 % en las 9 degradaciones salvo D con reflejo fuerte (97 %), con 0 falsos positivos; el tamaño mínimo ronda 40 px (50 px en B) y el sello tolera menos inclinación. Las pruebas generales comprueban que el generador y el detector coinciden, que se lee en las 4 rotaciones, que una celda corrupta se rechaza (nunca se lee como otro código) y cómo responde la lectura a degradaciones simuladas.

### Marcadores de color

**Temas claros (invertidos).** Se probó invertir también el marcador (tinta negra sobre blanco). Con imágenes simuladas, A, B y C dejan de leerse (0 %), y D se lee limpio pero cae a 36–47 % con tamaño pequeño o condiciones difíciles. Por eso en los temas claros la web invierte todo salvo el marcador (que mantiene el color de tinta ya probado en los temas oscuros), que se mantiene con tinta clara sobre fondo oscuro. Para invertirlo de verdad habría que enseñar al detector la polaridad contraria.

`test_estilos.py` acepta `--tinta "#RRGGBB"`. Con imágenes simuladas (9 degradaciones, 12 códigos, 6 pasadas cada una, 0 falsos positivos en 300 imágenes de ruido):

| Color | Resultado |
|---|---|
| Cian, limón | Todos los estilos ≥ 98 % en todo |
| Naranja, púrpura | Estilo B (Cinta) falla con poca luz (66 % y 19 %): se excluye con esos colores |
| Rosa, rojo | B y F (Sello radial) fallan con poca luz (0–5 %): se excluyen; E con reflejo fuerte baja a 83–87 % |

Las seis paletas con blanco principal mantienen la tinta del marcador en blanco, así que leen igual que el blanco (solo se tiñen los microtextos); probadas con rosa, rojo, púrpura y limón. Un tono más oscuro (probé rojo `#FF3B30` y púrpura `#A66BFF`) falla ya con poca luz en el estilo A, por eso los acentos son claros. Son imágenes simuladas, no cámaras reales: conviene probarlo con el móvil.

## Límites

Estas cifras salen de **imágenes simuladas**, no de cámaras reales.

- Se lee bien desde unos **40 px de lado** en la imagen.
- **Archivos**: hasta 10 MB y sin programas (APK, EXE…), para no agotar el plan gratuito de la base de datos. Esa restricción de tipos la aplican la web y la app: el servidor no ve los nombres porque todo va cifrado, solo limita el tamaño.
- Aguanta desenfoque, poca luz, ruido, moiré y reflejos moderados. Un **reflejo muy fuerte** sobre la pantalla lo hace fallar: ayuda bajar el brillo y mantener el móvil a 20–40 cm.
- **El CRC no es una firma.** Detecta errores de lectura, pero cualquiera puede dibujar un marcador válido para cualquier código.
- Un historial de eventos no es inmutable por sí mismo: depende de las reglas de acceso del servidor, y sin red el evento no se guarda.

**Seguridad (revisión de diciembre de 2026):** se revisó la web, la API y la app con la metodología de auditoría de Cloudflare (`security-audit-skill`). Corregido en la 0.26:

- La web **ya no abre sola** los links recibidos: muestra el destino y hay que pulsar *Abrir*.
- **Límites por IP** en todas las rutas de escritura (peticiones por minuto y megabytes por hora) y errores genéricos en vez de detalles internos.
- **Se eliminó el envío sin cifrar**: el servidor solo acepta sobres cifrados (las apps anteriores a la 0.26 deben actualizarse).
- La app **rechaza ejecutables al recibir**, decide el tipo al abrir por la extensión y solo ofrece *Abrir* para PDF, Office, texto e imágenes.
- **Tope a la descompresión** (app y web) contra archivos que se expanden de más.
- El actualizador exige SHA-256, solo descarga de los lanzamientos oficiales de GitHub y limita el tamaño.
- Cabeceras de seguridad (CSP, `nosniff`, sin incrustación) en `vercel.json`; la app ignora `file://` en *Compartir*, marca el código copiado como sensible y el WebView del marcador no navega ni usa la red.

Límites que se mantienen: el código de sesión es de 25 bits (por eso nada se abre solo y hay verificación de 4 cifras), el servidor puede sustituir la clave de la pantalla (solo lo detecta esa verificación), y la app no está ofuscada (sin R8). Sin probar en un teléfono real ni en Chrome con la CSP (la vista previa de PDF e imágenes depende de ello).

## Estructura

```
api/        funciones serverless: session, clave, send, poll, oferta (envío por código), trozo (archivos grandes), compartir (enlaces de ONX), limites y el buzón temporal (_store)
public/     web (inicio, FAQ y /c/<código>), estilos (oid.css), temas de color (tema.js), cifrado (cifrado.js), marcadores (oid.js y oid-musica.js), logo y /app
tools/      detector de referencia y pruebas del marcador (Python)
android/    app nativa (Kotlin) y verificador del detector
docs/       imágenes de este README y AVANCE.md (estado del proyecto y guía para reutilizarlo en otros proyectos)
dev.js      servidor local
```

## Notas para quien continúe el proyecto

- Node serverless de Vercel con CommonJS, sin dependencias. Frontend HTML plano, sin build.
- Almacén: Upstash Redis por REST (`api/_store.js`); con `LOCAL_MOCK=1` usa memoria.
- Idioma de la interfaz: español.
- **Guarda la clave de firma** (`.jks` y `keystore.properties`) en dos sitios seguros y fuera de Git: si se pierde, nadie podría actualizar la app sin desinstalarla.
- Si cambias el formato del marcador, actualiza a la vez `public/oid.js` (y su copia `android/app/src/main/assets/oid.js`, que la app usa para dibujar su propio marcador), `tools/oid_detector.py` y `android/.../OidDetector.kt`, y vuelve a correr las pruebas.
