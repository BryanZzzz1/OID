// Web -> móvil. La web cifra el archivo o texto con una clave que sale del código largo (PBKDF2) y lo deja aquí bajo un
// identificador que sale del mismo cálculo. El servidor no tiene el código ni la clave: solo ve el identificador y bytes cifrados.
//   POST { id, iv, ct }          deja el sobre (120 s)
//   POST { id, ack: true }       el móvil confirma que lo descifró: se borra
//   GET  ?id=                    el móvil lo pide
const { ofrecer, ver, borrar } = require("./_store");
const { MAX_ARCHIVO, MAX_SOBRE } = require("./_limites");
const { limitar, fallo } = require("./_limite");

const ID = /^[0-9a-f]{32}$/;
const b64 = /^[A-Za-z0-9+/]+={0,2}$/;

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  try {
    if (req.method === "GET") {
      if (!(await limitar(req, res, "ofg", 60, 60))) return;
      const id = String((req.query && req.query.id) || new URL(req.url, "http://x").searchParams.get("id") || "");
      if (!ID.test(id)) return res.status(400).json({ error: "Código no válido" });
      const v = await ver(id);
      if (!v) return res.status(404).json({ error: "No hay nada con ese código (o ya caducó)" });
      if (String((req.query && req.query.existe) || new URL(req.url, "http://x").searchParams.get("existe") || "") === "1") return res.json({ vivo: true });   // la web de origen solo quiere saber si sigue ahí
      return res.json(JSON.parse(v));
    }
    if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
    const b = req.body || {};
    if (!ID.test(String(b.id || ""))) return res.status(400).json({ error: "Código no válido" });
    if (b.ack === true) { await borrar(b.id); return res.json({ ok: true }); }
    const iv = typeof b.iv === "string" ? b.iv : "", ct = typeof b.ct === "string" ? b.ct : "";
    if (!iv || !ct || !b64.test(iv) || !b64.test(ct) || Buffer.from(iv, "base64").length !== 12) return res.status(400).json({ error: "Sobre cifrado no válido" });
    if (ct.length > MAX_SOBRE) return res.status(413).json({ error: `Es muy grande (máximo ${(MAX_ARCHIVO / 1e6).toFixed(1)} MB)` });
    if (!(await limitar(req, res, "ofp", 20, 60))) return;
    if (!(await limitar(req, res, "ofb", 100e6, 3600, ct.length))) return;   // bytes por hora y por IP
    if (!(await ofrecer(b.id, JSON.stringify({ iv, ct })))) return res.status(409).json({ error: "Ese código ya está en uso, genera otro" });
    res.json({ ok: true });
  } catch (e) { fallo(res, e); }
};
