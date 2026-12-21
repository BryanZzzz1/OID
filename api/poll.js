// La web pregunta aquí si llegó un link a su sesión. Exige el token privado. Se entrega una sola vez.
const { take, tokenOk } = require("./_store");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const q = new URL(req.url, "http://x").searchParams;
  const code = Number(q.get("code")), token = String(q.get("token") || "");
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25 || !/^[a-f0-9]{32}$/.test(token)) return res.status(400).json({ error: "Sesión no válida" });
  try {
    if (!(await tokenOk(code, token))) return res.status(410).json({ error: "Sesión caducada" });
    res.json({ url: (await take(code)) || null });
  } catch (e) { res.status(500).json({ error: e.message }); }
};
