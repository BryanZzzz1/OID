// La app del móvil llama aquí tras escanear el QR: entrega el link a esa sesión.
const { put } = require("./_store");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
  const id = String((req.body && req.body.id) || "");
  if (!/^[a-f0-9]{32}$/.test(id)) return res.status(400).json({ error: "QR no válido" });

  let url = String((req.body && req.body.url) || "").trim();
  if (url && !/^[a-z][a-z0-9+.-]*:/i.test(url)) url = "https://" + url;
  let u;
  try { u = new URL(url); } catch { return res.status(400).json({ error: "Link no válido" }); }
  if (!["http:", "https:"].includes(u.protocol)) return res.status(400).json({ error: "Solo http o https" });

  try { await put(id, u.href); res.json({ ok: true }); }
  catch (e) { res.status(500).json({ error: e.message }); }
};
