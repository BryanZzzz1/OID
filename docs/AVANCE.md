# OID — avance del proyecto

Estado a **21 de diciembre de 2026**. App **0.41**, web en <https://oid-marker.vercel.app>, repositorio `BryanZzzz1/OID` (rama de trabajo `android`, `master` es la que despliega Vercel).

> Pensado para decidir cómo reutilizar OID como función dentro de otros proyectos. La parte de integración está al final.

---

## 1. Qué es hoy

Un sistema para pasar **texto, links y documentos** entre dispositivos sin cuentas y sin guardar nada: un **marcador visual propio** (no es un QR) con un código de sesión de 25 bits, una app Android nativa que lo lee con la cámara y una web que lo muestra. Todo va **cifrado de extremo a extremo** y el servidor solo guarda datos cifrados durante 2 minutos.

| Camino | Quién muestra el marcador | Quién lo lee | Dónde |
|---|---|---|---|
| Móvil → pantalla (web) | Web | App | Pestaña Enviar → Enviar con marcador · Enviar con código |
| Web → móvil / PC | — (código de 10 caracteres) | App o web | Web: Enviar con código · App: Recibir |
| Móvil → móvil con código | — | App | Ofrecer → Ofrecer con código · Recibir → Recibir con el código |
| Móvil → móvil, marcador del que ofrece | App que ofrece | App que recibe | Ofrecer → Ofrecer con marcador · Recibir → Recibir con marcador |
| Móvil → móvil, marcador del que recibe | App que recibe | App que envía | Recibir → Mostrar mi marcador · Enviar → Enviar con marcador |

## 2. Qué se ha hecho (por bloques)

- **Marcador v2**: 4 bits de versión + 25 de código + CRC-16, rejilla 7×7, 6 estilos (A–F) con el mismo dato, lectura en cualquier rotación. Generador en JS (`public/oid.js`), detector en Python (referencia) y Kotlin/OpenCV (app).
- **Web**: marcador con renovación automática, envío con código, recibir con código (PC a PC), visor de lo recibido con huella SHA-256, 20 temas de color con selector desplegable, FAQ.
- **Cifrado**: ECDH P-256 + HKDF-SHA256 + AES-256-GCM con verificación de 4 dígitos (marcador); PBKDF2 (200 000 iteraciones) + AES-256-GCM con código de 10 caracteres (ofertas). Verificado de forma cruzada web ↔ Kotlin en las dos direcciones.
- **Archivos**: hasta 10 MB, compresión deflate si conviene, trozos cifrados de 2 MB (hasta 40), sin programas (APK, EXE…). En Ofrecer solo texto, links y PDF/Word/Excel.
- **App Android** (Kotlin, CameraX, OpenCV): pestañas Enviar, Recibir, Ofrecer y Ajustes (cada una con código o con marcador); escáner a pantalla completa; 20 temas; tutorial animado y preguntas frecuentes dentro de la app; widgets de inicio; actualizador integrado (GitHub Releases + `version.json`).
- **Móvil a móvil** (versiones 0.19–0.25; la 0.26 es de seguridad): Ofrecer y Recibir como páginas completas; marcador propio dibujado con `oid.js` en un WebView; flujo inverso (el que recibe escanea el marcador del que envía) sin cambios en el servidor.

Historial reciente de la app: 0.27 lee el marcador musical Surco · 0.28–0.37 menú reorganizado (Enviar para la web, Ofrecer y Recibir con código o marcador) y ventana «Añadir» · 0.38–0.39 tutorial animado y FAQ interactiva · 0.40 al compartir hacia OID se elige marcador o código · 0.41 widgets. Antes: 0.19 móvil a móvil · 0.20 Ofrecer con ventana propia · 0.21 Ofrecer como página, flujo inverso con marcador · 0.22 marcador grande y fijo, menos texto · 0.23 escáner a pantalla completa · 0.24 Recibir más claro · 0.25 Recibir como página. · 0.26 revisión de seguridad

## 3. Qué está probado y qué no

**Probado (en el PC, con datos simulados o en el servidor local):**

- Cifrado app ↔ web: sobres de sesión (Kotlin cifra, web descifra), ofertas por código (las dos direcciones), archivos en trozos con y sin compresión, y la verificación de 4 dígitos coincide.
- Receptor de la app: ida y vuelta de cifrado/descifrado, rechazo con código de sesión distinto, y claves, verificación e identificador de entrega iguales en los dos extremos del flujo inverso.
- API: cadena completa del flujo inverso (sesión → "quiero recibir" → entrega → borrado) contra el servidor local.
- Marcador: los 6 estilos, dibujados desde la misma página que usa el WebView, los lee el detector; 0 falsos positivos en 300 imágenes de ruido en las pruebas de color.
- Builds: cada APK firmado con la clave esperada, con su `versionCode` y su SHA-256 verificados contra lo publicado.

**No probado:**

- La interfaz nueva (Ofrecer, Recibir, escáner a pantalla completa, marcador en WebView) **no la he ejecutado en ningún dispositivo ni emulador**: aquí no hay ninguno. Se ha visto alguna pantalla en tu móvil por capturas, pero no hay un recorrido completo comprobado.
- La **lectura con cámara real de un móvil a la pantalla de otro móvil** (todas las cifras de detección son de imágenes simuladas).
- Guardado en `Descargas/OID`, descarga de archivos grandes desde la app y el actualizador en un teléfono real.
- iOS: no existe.

## 3b. Compartir con ONX (21-dic-2026)

Marcador musical «Surco» (`public/oid-musica.js`, detectores en `tools/oid_surco.py` y `OidSurcoDetector.kt`) y servidor de enlaces `api/compartir.js` + página `/c/<código>`. **Hecho y probado por el autor en un móvil:** ONX crea el marcador de una canción, una playlist o una búsqueda; la app OID (0.27 en adelante) lo lee, dice qué es y pregunta antes de abrir ONX (`onx://cancion/<id>`, `onx://c/<código>`); en escritorio ONX recibe por **Recibir por código**. La integración vive en la rama `marcador-musical` de ONX (aún sin fusionar). **Pendiente:** registrar `onx://` en Windows y Linux, compartir canciones locales sin ID de YouTube (idea: como búsqueda) y fusionar la rama.

## 4. Pendiente

**Seguridad**
- Hecho en la 0.26 tras la revisión de seguridad: límites por IP (incluido `/api/send` y `/api/clave`), links que ya no se abren solos, fin del envío sin cifrar, ejecutables rechazados al recibir, tope a la descompresión, actualizador estricto y cabeceras (CSP). Queda por probar en un móvil real y en Chrome con la CSP (vista previa de PDF).
- En el flujo inverso, quien recibe escanea y quien envía confirma con la verificación de 4 dígitos; un tercero que vea el marcador podría pedir recibir antes, por eso la confirmación es obligatoria.
- Sin R8 ni verificación de dependencias de Gradle (riesgo aceptado: no se pudo probar en un dispositivo).
- El CRC no es una firma: cualquiera puede dibujar un marcador válido.

**Producto**
- Prueba completa en un teléfono real y ajustes de la interfaz que salgan de ahí.
- Prueba de cámara móvil ↔ pantalla de móvil con distintos brillos.
- Respaldar la clave de firma (el `.jks` y `android/keystore.properties`, fuera de Git) en dos sitios seguros: sin ella no se puede actualizar encima.
- iOS, si hace falta.

**Plataforma**
- Plan gratuito de Vercel y de Upstash: tope de peticiones y de tamaño (por eso el límite de 10 MB). Un uso intensivo exige plan de pago o servidor propio.

## 5. Reutilizar OID dentro de otros proyectos

### 5.1 Piezas y dependencias

| Pieza | Archivos | Dependencias | Para qué |
|---|---|---|---|
| Dibujar el marcador | `public/oid.js` | ninguna | Genera el SVG de un código (6 estilos, color configurable con `oidColor`). Se puede copiar solo |
| Cifrado (web) | `public/cifrado.js` | WebCrypto (https) | Claves de sesión, descifrar, ofertas por código, archivos en trozos |
| Cifrado (Kotlin) | `android/.../Cifrado.kt` | solo Java estándar | Lo mismo en Android/JVM. Probado con `android/verificador` |
| Leer el marcador (Kotlin) | `android/.../OidDetector.kt` | OpenCV | Detector con 4 rotaciones y CRC. Referencia en `tools/oid_detector.py` |
| Servidor | `api/*.js` | Node (CommonJS), Upstash Redis (REST) | Buzón temporal, ofertas, trozos. Sin dependencias npm |
| Interfaz de ejemplo | `public/index.html`, `android/.../MainActivity.kt` | — | Cómo se usan las piezas |

### 5.2 Contrato del servidor (todas las rutas)

| Ruta | Cuerpo / parámetros | Respuesta |
|---|---|---|
| `POST /api/session` | `{pub}` (clave pública ECDH en base64, 65 bytes) | `{code, token}` |
| `GET /api/clave?code=` | — | `{pub}` de esa sesión (404 si ya no existe) |
| `POST /api/send` | `{code, enc:{pub, iv, ct}}` | `{ok:true}` |
| `GET /api/poll?code=&token=` | `&ack=1` para confirmar y borrar | `{enc}` · `{url:null, subiendo}` · (apps antiguas: `{text}` / `{url}`) |
| `POST /api/oferta` | `{id, iv, ct}` ó `{id, ack:true}` | `{ok}` · `GET ?id=[&existe=1]` devuelve el sobre |
| `POST /api/trozo` | `{id, i, iv, ct[, code]}` · `{id, n, ack:true}` | `{ok}` · `GET ?id=&i=` devuelve el trozo |
| `GET /api/limites` | — | `{texto, archivo, grande, trozo, cifrado}` |

Todo dura 120 s (trozos 600 s) y el servidor nunca recibe ni claves ni contenido en claro.

### 5.3 Tres formas de integrarlo

**A. Pantalla web que recibe (la más simple).** Copia `oid.js` y `cifrado.js` a tu proyecto y apunta a un servidor OID:

```html
<script src="oid.js"></script><script src="cifrado.js"></script>
<div id="marcador" style="background:#fff;padding:6%;width:320px"></div>
<script>
(async () => {
  const claves = await oidNuevaClave(false);
  const s = await (await fetch("/api/session", { method: "POST", headers: { "Content-Type": "application/json" },
                   body: JSON.stringify({ pub: claves.pub }) })).json();
  document.getElementById("marcador").innerHTML = generarOidSvg(s.code, "A");   // el marcador necesita margen blanco
  const t = setInterval(async () => {
    const d = await (await fetch(`/api/poll?code=${s.code}&token=${s.token}`)).json();
    if (!d.enc) return;
    clearInterval(t);
    const r = await oidDescifrar(claves, s.code, d.enc);        // { meta, datos, sas }
    fetch(`/api/poll?code=${s.code}&token=${s.token}&ack=1`);
    console.log(r.meta, r.sas);                                  // meta.k: "text" | "url" | "file" | "big"
  }, 2000);
})();
</script>
```

**B. App Android que envía a una pantalla.** Copia `Cifrado.kt` y `OidDetector.kt` (paquete `com.qrlink.app`, ajústalo), añade OpenCV y CameraX. Al leer un código: `GET /api/clave?code=` → `Cifrado.cifrar(pub, code, Cifrado.empaquetar(metaJson, datos))` → `POST /api/send`.

**C. Usar el servicio ya desplegado.** Funciona sin montar nada, pero comparte el plan gratuito, sin autenticación ni garantías. Para un proyecto real, despliega tu propia copia (Vercel + Upstash, ver el README) y cambia la URL.

### 5.4 Decisiones que conviene tomar antes

1. **¿Servidor propio?** Recomendado: es un solo repositorio sin dependencias npm; solo necesita las dos variables de Upstash.
2. **¿Qué tipos de envío necesitas?** Si solo es "pantalla ↔ móvil con links y texto", bastan `oid.js`, `cifrado.js` y las rutas `session`, `clave`, `send`, `poll`. Archivos grandes y ofertas por código añaden `oferta`, `trozo` y `limites`.
3. **¿Con qué UI?** Todo lo visual (temas, páginas) está separado de las piezas; no hace falta llevarlo.
4. **Seguridad antes de producción:** limitar intentos en `/api/send` y `/api/clave`, y confirmar en pantalla antes de abrir links.
5. **Si cambias el formato del marcador**, actualiza a la vez `oid.js` (y su copia en `android/app/src/main/assets/`), `tools/oid_detector.py` y `OidDetector.kt`, y repite las pruebas.

### 5.5 Qué no cubre aún
- iOS, y una librería empaquetada (AAR/npm): hoy se integra copiando archivos.
- Pruebas automáticas de la interfaz; las del marcador y el cifrado se lanzan a mano (`tools/`, `android/verificador`).
