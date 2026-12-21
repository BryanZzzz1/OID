// La web pregunta aquí si llegó un link a su sesión. Exige el token privado. Se entrega una sola vez.
const { take, peek, ack, tokenOk, subiendo } = require("./_store");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const q = new URL(req.url, "http://x").searchParams;
  const code = Number(q.get("code")), token = String(q.get("token") || "");
  if (!Number.isInteger(code) || code < 0 || code >= 2 ** 25 || !/^[a-f0-9]{32}$/.test(token)) return res.status(400).json({ error: "Sesión no válida" });
  try {
    if (!(await tokenOk(code, token))) return res.status(410).json({ error: "Sesión caducada" });
    // ?ack=1: la pantalla confirma que recibió y descifró; ahora sí se borra
    if (q.get("ack") === "1") { await ack(code); return res.json({ ok: true }); }
    // Lo cifrado se lee sin borrar (se borra con ack); lo demás (apps antiguas, en claro) se entrega y borra como siempre
    let v = await peek(code);
    if (v && !v.startsWith("e:")) v = await take(code);
    if (!v) return res.json({ url: null, subiendo: await subiendo(code) });   // subiendo: el móvil está subiendo un archivo grande a esta sesión
    if (v.startsWith("t:")) return res.json({ text: v.slice(2) });
    if (v.startsWith("e:")) { const o = JSON.parse(v.slice(2)); return res.json({ enc: { pub: o.p, iv: o.i, ct: o.c } }); }
    res.json({ url: v.startsWith("u:") ? v.slice(2) : v });
  } catch (e) { res.status(500).json({ error: e.message }); }
};
