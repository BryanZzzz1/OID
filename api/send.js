// La app del móvil llama aquí tras leer el marcador: entrega el link (o un texto) a esa sesión.
const { put } = require("./_store");
const MAX_TEXTO = 2000;

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
  const code = Number(req.body && req.body.code);
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25) return res.status(400).json({ error: "Código no válido" });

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
