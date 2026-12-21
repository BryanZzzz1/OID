// La app del móvil llama aquí tras leer el marcador: entrega el link a esa sesión.
const { put } = require("./_store");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
  const code = Number(req.body && req.body.code);
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25) return res.status(400).json({ error: "Código no válido" });

  let url = String((req.body && req.body.url) || "").trim();
  if (url && !/^[a-z][a-z0-9+.-]*:/i.test(url)) url = "https://" + url;
  let u;
  try { u = new URL(url); } catch { return res.status(400).json({ error: "Link no válido" }); }
  if (!["http:", "https:"].includes(u.protocol)) return res.status(400).json({ error: "Solo http o https" });

  try {
    if (!(await put(code, u.href))) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
    res.json({ ok: true });
  } catch (e) { res.status(500).json({ error: e.message }); }
};
