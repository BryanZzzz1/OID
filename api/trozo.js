// Trozos cifrados de un archivo grande (hasta ~50 MB, partido en trozos de 2 MB).
//   POST { id, i, iv, ct, code? }  guarda el trozo i (code: sesión de la pantalla; alarga su vida mientras se sube)
//   GET  ?id=&i=                   devuelve { iv, ct }
//   POST { id, n, ack: true }      borra los n trozos (ya descargados)
// El servidor solo ve bytes cifrados: la clave va dentro del sobre cifrado de extremo a extremo que se entrega aparte.
const { trozoPut, trozoGet, trozoDel, tocar } = require("./_store");
const { MAX_TROZOS, MAX_TROZO_B64 } = require("./_limites");
const { limitar, fallo } = require("./_limite");

const ID = /^[0-9a-f]{32}$/;
const b64 = /^[A-Za-z0-9+/]+={0,2}$/;

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  try {
    if (req.method === "GET") {
      if (!(await limitar(req, res, "trg", 120, 60))) return;
      const q = req.query || Object.fromEntries(new URL(req.url, "http://x").searchParams);
      const i = Number(q.i);
      if (!ID.test(String(q.id || "")) || !Number.isInteger(i) || i < 0 || i >= MAX_TROZOS) return res.status(400).json({ error: "Trozo no válido" });
      const v = await trozoGet(q.id, i);
      if (!v) return res.status(404).json({ error: "El trozo ya no está (caducó o ya se descargó)" });
      return res.json(JSON.parse(v));
    }
    if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
    const b = req.body || {};
    if (!ID.test(String(b.id || ""))) return res.status(400).json({ error: "Identificador no válido" });
    if (b.ack === true) {
      const n = Number(b.n);
      if (!Number.isInteger(n) || n < 1 || n > MAX_TROZOS) return res.status(400).json({ error: "Cantidad no válida" });
      await trozoDel(b.id, n);
      return res.json({ ok: true });
    }
    const i = Number(b.i), iv = typeof b.iv === "string" ? b.iv : "", ct = typeof b.ct === "string" ? b.ct : "";
    if (!Number.isInteger(i) || i < 0 || i >= MAX_TROZOS) return res.status(400).json({ error: "Número de trozo no válido" });
    if (!iv || !ct || !b64.test(iv) || !b64.test(ct) || Buffer.from(iv, "base64").length !== 12) return res.status(400).json({ error: "Trozo cifrado no válido" });
    if (ct.length > MAX_TROZO_B64) return res.status(413).json({ error: "El trozo es demasiado grande" });
    if (!(await limitar(req, res, "trp", 120, 60))) return;
    if (!(await limitar(req, res, "trb", 100e6, 3600, ct.length))) return;   // bytes por hora y por IP
    if (b.code !== undefined) {
      const code = Number(b.code);
      if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25) return res.status(400).json({ error: "Código no válido" });
      if (!(await tocar(code))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
    }
    if (!(await trozoPut(b.id, i, JSON.stringify({ iv, ct })))) return res.status(409).json({ error: "Ese trozo ya existe" });
    res.json({ ok: true });
  } catch (e) { fallo(res, e); }
};
