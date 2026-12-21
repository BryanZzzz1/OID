// La app del móvil llama aquí tras leer el marcador: entrega un sobre cifrado (link, texto o archivo pequeño) a esa sesión. El texto o link en claro se mantiene solo por compatibilidad con apps antiguas.
const { put } = require("./_store");
const { MAX_TEXTO, MAX_ARCHIVO, MAX_SOBRE } = require("./_limites");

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
      if (!(await put(code, "e:" + JSON.stringify({ p: e.pub, i: e.iv, c: ct })))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
      return res.json({ ok: true });
    } catch (err) { return res.status(500).json({ error: err.message }); }
  }

  // Texto: se entrega tal cual (hasta MAX_TEXTO caracteres). La pantalla lo muestra, nunca lo abre.
  const texto = req.body && typeof req.body.text === "string" ? req.body.text : "";
  if (texto) {
    if (texto.trim() === "") return res.status(400).json({ error: "El texto está vacío" });
    if ([...texto].length > MAX_TEXTO) return res.status(413).json({ error: `El texto es muy largo (máximo ${MAX_TEXTO} caracteres)` });
    try {
      if (!(await put(code, "t:" + texto))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
      return res.json({ ok: true });
    } catch (e) { return res.status(500).json({ error: e.message }); }
  }

  let url = String((req.body && req.body.url) || "").trim();
  if (url && !/^[a-z][a-z0-9+.-]*:/i.test(url)) url = "https://" + url;
  let u;
  try { u = new URL(url); } catch { return res.status(400).json({ error: "Link no válido" }); }
  if (!["http:", "https:"].includes(u.protocol)) return res.status(400).json({ error: "Solo http o https" });

  try {
    if (!(await put(code, "u:" + u.href))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
    res.json({ ok: true });
  } catch (e) { res.status(500).json({ error: e.message }); }
};
