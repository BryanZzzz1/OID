// La web de la PC pregunta aquí si ya llegó un link a su sesión. Se entrega una sola vez.
const { take } = require("./_store");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const id = String(new URL(req.url, "http://x").searchParams.get("id") || "");
  if (!/^[a-f0-9]{32}$/.test(id)) return res.status(400).json({ error: "Sesión no válida" });
  try { res.json({ url: (await take(id)) || null }); }
  catch (e) { res.status(500).json({ error: e.message }); }
};
