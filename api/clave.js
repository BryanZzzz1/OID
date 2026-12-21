// La app pide aquí la clave pública de la pantalla (la que ya muestra el marcador) para cifrar lo que envía.
const { clave } = require("./_store");
const { limitar, fallo } = require("./_limite");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const code = Number(new URL(req.url, "http://x").searchParams.get("code"));
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25) return res.status(400).json({ error: "Código no válido" });
  try {
    if (!(await limitar(req, res, "cla", 40, 60))) return;
    const c = await clave(code);
    if (!c.viva) return res.status(404).json({ error: "Esa pantalla ya no está esperando" });
    res.json({ pub: c.pub });
  } catch (e) { fallo(res, e); }
};
