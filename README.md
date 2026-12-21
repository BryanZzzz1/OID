# QR redireccionable (Vercel + GitHub)

Una web muestra **un QR fijo en pantalla**. Desde una **app en el móvil** (PWA) cambias a qué link redirige. Quien escanee el QR llega al destino que hayas puesto en ese momento. El QR nunca cambia; solo cambia el destino.

No hay cuentas, ni historial, ni archivos. Se guarda **un solo link**.

## Cómo funciona

```
Web (PC/pantalla)            Tu móvil (PWA /app)
  muestra QR -> /go   <----   pegas link + clave -> POST /api/set
        |                                |
   alguien escanea                       v
        |                         guarda 1 link en Redis
        v                                |
   GET /go  --- lee el link --------------
        |
   307 -> destino actual
```

| Ruta | Qué hace |
|---|---|
| `/` | Muestra el QR (apunta a `https://tu-web/go`). Es la "web del QR". |
| `/go` | Lee el destino guardado y redirige (307, sin caché). |
| `/api/set` | `GET` devuelve el destino actual, `POST {url}` lo cambia. Requiere cabecera `x-admin-key`. |
| `/app/` | App móvil instalable (PWA): campo de link, botón Pegar, botón Guardar. |

## Estructura

```
api/
  _store.js     Lee/escribe el link en Upstash Redis (REST, sin dependencias)
  go.js         Redirección
  set.js        Cambiar destino (protegido por ADMIN_KEY)
public/
  index.html    Página con el QR
  qrcode.js     Librería qrcode-generator (incluida, sin CDN)
  app/          PWA móvil (index.html, manifest.json, sw.js, iconos)
vercel.json     Reescribe /go -> /api/go
```

No hay `package.json` ni dependencias que instalar.

## Desplegar (unos 10 minutos)

1. **Sube el proyecto a GitHub** (repo nuevo, puede ser privado).
2. En [vercel.com](https://vercel.com) → *Add New → Project* → importa ese repo. No cambies nada de la configuración y pulsa *Deploy*.
3. En el proyecto de Vercel: *Storage* (o *Marketplace*) → añade **Upstash Redis** (plan gratis) y conéctalo al proyecto. Esto crea solas las variables `KV_REST_API_URL` y `KV_REST_API_TOKEN`.
4. En *Settings → Environment Variables* crea **`ADMIN_KEY`** con una clave larga que inventes tú.
5. Haz *Redeploy* para que tome las variables.
6. Abre `https://tu-proyecto.vercel.app/app/` en el móvil, escribe la clave una vez, pega un link y guarda.
7. Instálala: menú del navegador → *Añadir a pantalla de inicio*.
8. Abre `https://tu-proyecto.vercel.app/` en cualquier pantalla: ese es tu QR.

## Probar

- `https://tu-proyecto.vercel.app/go` debe llevarte al link guardado.
- Por terminal:
  ```bash
  curl -X POST https://tu-proyecto.vercel.app/api/set \
    -H "x-admin-key: TU_CLAVE" -H "Content-Type: application/json" \
    -d '{"url":"https://example.com"}'
  ```

## Decisiones importantes

- La redirección es **307**, no 301. Un 301 lo cachea el navegador y el QR seguiría yendo al destino viejo.
- `/go` y `/api/set` envían `Cache-Control: no-store`.
- Solo se aceptan links `http` y `https`. Si escribes `google.com` se guarda como `https://google.com`.
- La clave se compara en tiempo constante (`timingSafeEqual`). Si `ADMIN_KEY` no está definida, nadie puede cambiar el destino.
- La clave se guarda en `localStorage` del móvil. Es un candado simple para uso personal, no un login completo.

## Ideas para seguir

- Varios QR en una misma web (`/go/:id`) con un destino por cada uno.
- Contador de escaneos (un `INCR` en Redis por visita).
- Botón para descargar el QR como PNG o SVG.
- Limitar intentos de clave (rate limit) en `/api/set`.
- Un dominio propio en Vercel para que la dirección del QR sea más corta.

## Notas para el asistente que continúe este proyecto

- Node serverless de Vercel con CommonJS (`module.exports`), sin dependencias.
- Base de datos: Upstash Redis por REST (`/get/<key>`, `/set/<key>/<valor>`), una sola clave `qr:destino`.
- El frontend es HTML plano sin build. Mantenerlo así salvo que se pida otra cosa.
- Idioma de la interfaz: español.
