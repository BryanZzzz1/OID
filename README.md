<div align="center">

<img src="public/logo.svg" alt="OID" width="110">

# OID

**Un marcador visual propio que lleva información de una pantalla a un móvil — y de un móvil a una pantalla — sin cuentas y sin instalar nada en la pantalla.**

[Cómo funciona](#cómo-funciona) · [El marcador](#el-marcador) · [Qué puede hacer](#qué-puede-hacer-oid) · [App Android](#app-android) · [Probar y desplegar](#probar-y-desplegar) · [Límites](#límites)

<br>

<img src="docs/img/web-inicio.png" alt="Web de OID mostrando el marcador" width="760">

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

## El marcador

<table>
<tr>
<td width="260" align="center"><img src="docs/img/marcador-ejemplo.svg" alt="Marcador OID de ejemplo" width="240"><br><sub>Ejemplo: código 1 234 567</sub></td>
<td>

| | |
|---|---|
| **Estructura** | Marco oscuro redondeado, hueco blanco y rejilla de 7×7 celdas redondeadas |
| **Identificador** | 25 bits → 33.554.432 códigos |
| **Orientación** | Tres esquinas negras y una blanca: se lee **girado en cualquier ángulo** |
| **Versión** | 4 bits (formato actual: 2) |
| **Integridad** | CRC-16/CCITT-FALSE: descarta lecturas erróneas |
| **Firma visual** | Punto blanco en la celda ancla |

</td>
</tr>
</table>

**Cómo se lee** (en el propio dispositivo, sin internet):

1. La cámara captura un fotograma y OpenCV lo pasa a blanco y negro.
2. Busca cuadriláteros y corrige la perspectiva.
3. Lee cada celda comparándola con el marco y el hueco blanco que la rodean, no con un umbral global, así aguanta mejor los reflejos de pantalla.
4. Prueba las 4 rotaciones y comprueba orientación, versión y CRC.
5. Devuelve el identificador. En la app, debe salir igual en dos fotogramas seguidos.

La especificación exacta del formato está en [`public/oid.js`](public/oid.js).

## Qué puede hacer OID

- **Emparejar pantallas y móviles** para pasar links, como en esta web.
- **Identificar objetos**: cada marcador es un código único ligado a un serial, un nombre, notas y hasta 5 atributos personalizados.
- **Generarse sin red**: el marcador se dibuja en SVG en el propio móvil y se puede exportar.
- **Guardarse en la nube o en local**: una bóveda local en el móvil (SQLite) o un servidor, según un interruptor.
- **Funcionar sin internet**: leer el marcador no necesita red; la búsqueda prueba primero la nube y cae a la bóveda local.
- **Convivir con QR y texto**: el escáner tiene tres modos — OID, QR/códigos de barras y OCR para leer texto en placas o etiquetas dañadas.
- **Llevar un historial de eventos** por OID (creación y lectura, con dispositivo y hora).
- **Entrar por escritura manual**: el código numérico sirve cuando no se puede escanear.

Todo esto con más detalle en las [preguntas frecuentes](https://qqrlinkk.vercel.app/faq.html) de la web.

## App Android

App nativa en Kotlin, en [`android/`](android). Lee el marcador con la cámara y envía el link.

- Recibe el link desde **Compartir** de Chrome o con **Pegar**.
- Modo **Escanear** (visor con línea de escaneo) y modo **Código** (escribir los números).
- Cargador con aspecto de carretera mientras envía, y confirmación con vibración.
- El servidor es configurable en *Ajustes del servidor*.
- Diseño de vidrio sobre negro, igual que la web.

```bash
cd android
./gradlew assembleDebug        # APK en app/build/outputs/apk/debug/
```

Requisitos: JDK 17, Android SDK (plataforma 36) y un archivo `android/local.properties` con `sdk.dir=<ruta del SDK>`. El APK es de depuración y solo para móviles de 64 bits (arm64).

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
| `/api/session` | `POST`. Crea una sesión: devuelve el código de 25 bits y un token privado. |
| `/api/send` | `POST {code, url}`. Deja el link en el buzón de esa sesión. Solo `http` y `https`. |
| `/api/poll` | `GET ?code=&token=`. La pantalla recoge el link una sola vez. |
| `/app/` | Página de pruebas para enviar escribiendo el código. |

## Pruebas del marcador

El detector de referencia ([`tools/oid_detector.py`](tools/oid_detector.py)) y sus pruebas ([`tools/test_oid.py`](tools/test_oid.py)):

```bash
pip install opencv-python numpy pillow
python tools/test_oid.py <carpeta_de_salida>
```

Comprueban que el generador y el detector coinciden, que se lee en las 4 rotaciones, que una celda corrupta se rechaza (nunca se lee como otro código) y cómo responde la lectura a degradaciones simuladas.

## Límites

Estas cifras salen de **imágenes simuladas**, no de cámaras reales.

- Se lee bien desde unos **40 px de lado** en la imagen.
- Aguanta desenfoque, poca luz, ruido, moiré y reflejos moderados. Un **reflejo muy fuerte** sobre la pantalla lo hace fallar: ayuda bajar el brillo y mantener el móvil a 20–40 cm.
- **El CRC no es una firma.** Detecta errores de lectura, pero cualquiera puede dibujar un marcador válido para cualquier código.
- Un historial de eventos no es inmutable por sí mismo: depende de las reglas de acceso del servidor, y sin red el evento no se guarda.

**Pendiente de seguridad:**

- Limitar intentos en `/api/send` (hoy se pueden probar códigos de 25 bits).
- Pedir confirmación en la pantalla antes de abrir el link (hoy se abre solo tras una barra de carga de 2,6 s).
- Revisar la caducidad y el tamaño máximo de los links.

## Estructura

```
api/        funciones serverless: session, send, poll y el buzón temporal (_store)
public/     web (inicio y FAQ), marcador (oid.js), logo y página de pruebas /app
tools/      detector de referencia y pruebas del marcador (Python)
android/    app nativa (Kotlin) y verificador del detector
docs/       imágenes de este README
dev.js      servidor local
```

## Notas para quien continúe el proyecto

- Node serverless de Vercel con CommonJS, sin dependencias. Frontend HTML plano, sin build.
- Almacén: Upstash Redis por REST (`api/_store.js`); con `LOCAL_MOCK=1` usa memoria.
- Idioma de la interfaz: español.
- Si cambias el formato del marcador, actualiza a la vez `public/oid.js`, `tools/oid_detector.py` y `android/.../OidDetector.kt`, y vuelve a correr las pruebas.
