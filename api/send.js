// La app del móvil llama aquí tras leer el marcador: entrega un sobre cifrado (link, texto o archivo pequeño) a esa sesión. Solo se aceptan sobres cifrados.
const { put } = require("./_store");
const { MAX_ARCHIVO, MAX_SOBRE } = require("./_limites");
const { limitar, fallo } = require("./_limite");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
  const code = Number(req.body && req.body.code);
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25) return res.status(400).json({ error: "Código no válido" });

  // Sobre cifrado de extremo a extremo (lo normal): { pub, iv, ct } en base64. El servidor no puede leer su contenido.
  const e = req.body && req.body.enc;
  if (e && typeof e === "object") {
    const b64 = /^[A-Za-z0-9+/]+={0,2}$/;
    const pubOk = typeof e.pub === "string" && Buffer.from(e.pub, "base64").length === 65;
    const ivOk = typeof e.iv === "string" && Buffer.from(e.iv, "base64").length === 12;
    const ct = typeof e.ct === "string" ? e.ct : "";
    if (!pubOk || !ivOk || !ct || !b64.test(e.pub) || !b64.test(e.iv)) return res.status(400).json({ error: "Sobre cifrado no válido" });
    if (ct.length > MAX_SOBRE) return res.status(413).json({ error: `Es muy grande (máximo ${(MAX_ARCHIVO / 1e6).toFixed(1)} MB)` });
    try {
      if (!(await limitar(req, res, "snd", 30, 60))) return;
      if (!(await put(code, "e:" + JSON.stringify({ p: e.pub, i: e.iv, c: ct })))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
      return res.json({ ok: true });
    } catch (err) { return fallo(res, err); }
  }

  // Texto o link en claro: ya no se aceptan (el servidor no debe ver contenido). Las apps antiguas deben actualizarse.
  return res.status(400).json({ error: "Esta versión de la app envía sin cifrar. Actualiza la app OID." });
};
