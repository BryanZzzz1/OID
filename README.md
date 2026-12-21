# QR-LINK

Envía un link desde tu móvil a **cualquier pantalla con navegador**, sin iniciar sesión ni instalar nada en esa pantalla. Funciona como el emparejamiento de WhatsApp Web, pero para links.

En vez de un QR usa un **marcador propio (OID v2)** que solo entiende la app de QR-LINK.

## Cómo funciona

```
Pantalla (web)                         Móvil (app)
  1. pide sesión  --------------->  servidor (/api/session)
  2. dibuja el marcador con el código
                                       3. eliges el link y apuntas la cámara
                                       4. la app lee el código  ---> /api/send {código, link}
  5. pregunta (/api/poll) <---- buzón temporal (120 s, se borra al entregarse)
  6. recibe el link y lo abre
```

No se guarda nada: el link pasa por un buzón que caduca a los 120 s y se borra al entregarse.

| Ruta | Qué hace |
|---|---|
| `/` | Web que muestra el marcador y espera el link. |
| `/api/session` | `POST`. Crea una sesión: devuelve un código de 25 bits (va en el marcador) y un token privado (solo lo conoce esa pantalla). |
| `/api/send` | `POST {code, url}`. La app deja el link en el buzón de esa sesión. Solo `http` y `https`. |
| `/api/poll` | `GET ?code=&token=`. La web recoge el link una sola vez. Exige el token. |
| `/app/` | Página de pruebas para enviar escribiendo el código. La lectura con cámara es de la app nativa. |

## El marcador OID v2

Especificación completa en [`public/oid.js`](public/oid.js).

- Cuadrado de 9×9 celdas: marco oscuro redondeado, hueco blanco y rejilla de 7×7 con celdas redondeadas (la celda ancla lleva un punto blanco).
- Tres esquinas negras y una blanca fijan la orientación (se lee girado en cualquier ángulo).
- 29 bits (versión + código de 25 bits) + CRC-16.

Detector de referencia en [`tools/oid_detector.py`](tools/oid_detector.py) y pruebas en [`tools/test_oid.py`](tools/test_oid.py):

```bash
pip install opencv-python numpy
python tools/test_oid.py <carpeta_de_salida>
```

Resultado medido con imágenes **simuladas** (no con cámara real): se lee hasta ~40 px de lado, con desenfoque, poca luz, ruido, moiré y reflejos moderados. El umbral de cada celda se calcula con el marco y el hueco que la rodean, no con uno global. Un reflejo muy fuerte o un radio de esquina mayor a 8 reducen la fiabilidad.

## Probar en local

```bash
node dev.js        # http://localhost:3000  (guarda en memoria, sin Redis)
```

No hay dependencias que instalar.

## Desplegar en Vercel

1. Importa este repo en [vercel.com](https://vercel.com) y pulsa *Deploy* sin cambiar nada.
2. En el proyecto: *Storage* → añade **Upstash Redis** y conéctalo. Crea solas `KV_REST_API_URL` y `KV_REST_API_TOKEN`.
3. *Redeploy* para que tome las variables.
4. Abre la URL: debe mostrar el marcador. Sin Redis conectado, `/api/session` responde error.

## Pendiente (seguridad)

- Limitar intentos en `/api/send` (hoy se puede probar códigos de 25 bits).
- Pedir confirmación en la pantalla antes de abrir el link (hoy se abre solo tras 1,2 s).
- Revisar la caducidad y el límite de tamaño de los links.

## Notas para el asistente que continúe este proyecto

- Node serverless de Vercel con CommonJS, sin dependencias. Frontend HTML plano sin build.
- Almacén: Upstash Redis por REST (`api/_store.js`); con `LOCAL_MOCK=1` usa memoria.
- Idioma de la interfaz: español.
- Si cambias el formato del marcador, actualiza a la vez `public/oid.js`, `tools/oid_detector.py` y el detector de la app.
