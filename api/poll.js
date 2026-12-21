// La web pregunta aquí si llegó un link a su sesión. Exige el token privado. Se entrega una sola vez.
const { peek, ack, tokenOk, subiendo } = require("./_store");
const { fallo } = require("./_limite");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const q = new URL(req.url, "http://x").searchParams;
  const code = Number(q.get("code")), token = String(q.get("token") || "");
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25 || !/^[a-f0-9]{32}$/.test(token)) return res.status(400).json({ error: "Sesión no válida" });
  try {
    if (!(await tokenOk(code, token))) return res.status(410).json({ error: "Sesión caducada" });
    // ?ack=1: la pantalla confirma que recibió y descifró; ahora sí se borra
    if (q.get("ack") === "1") { await ack(code); return res.json({ ok: true }); }
    // Solo se entregan sobres cifrados; se leen sin borrar y se borran con ack
    const v = await peek(code);
    if (!v || !v.startsWith("e:")) return res.json({ url: null, subiendo: await subiendo(code) });   // subiendo: el móvil está subiendo un archivo grande a esta sesión
    const o = JSON.parse(v.slice(2));
    res.json({ enc: { pub: o.p, iv: o.i, ct: o.c } });
  } catch (e) { fallo(res, e); }
};
