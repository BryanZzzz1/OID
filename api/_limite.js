// Límites por IP para que nadie agote el servicio gratuito, y respuesta de error genérica.
const { contar } = require("./_store");

function ip(req) {
  const h = req.headers || {};
  const f = String(h["x-vercel-forwarded-for"] || h["x-real-ip"] || String(h["x-forwarded-for"] || "").split(",")[0] || "").trim();
  return (f || (req.socket && req.socket.remoteAddress) || "?").slice(0, 64);
}

// Devuelve true si puede seguir. Si no, ya respondió 429.
//   nombre: qué se limita · max: cuántas veces (o bytes) por ventana · peso: lo que cuesta esta petición
async function limitar(req, res, nombre, max, ventana, peso = 1) {
  const n = await contar(`${nombre}:${ip(req)}`, ventana, peso);
  if (n <= max) return true;
  res.setHeader("Retry-After", String(ventana));
  res.status(429).json({ error: "Demasiadas peticiones. Espera un momento e inténtalo de nuevo." });
  return false;
}

// Los detalles internos (nombre del servicio, códigos) quedan en el registro del servidor, no en la respuesta.
function fallo(res, e) {
  console.error(e);
  return res.status(500).json({ error: "Error del servidor. Inténtalo de nuevo." });
}

module.exports = { limitar, fallo };
