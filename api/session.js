// La web pide aquí una sesión: un código de 25 bits (va en el marcador) y un token privado (solo lo tiene esa pantalla).
const crypto = require("crypto");
const { crear } = require("./_store");
const { limitar, fallo } = require("./_limite");

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
  // Clave pública ECDH P-256 de la pantalla (65 bytes, 0x04 + X + Y, en base64). Con ella la app cifra de extremo a extremo.
  let pub = req.body && typeof req.body.pub === "string" ? req.body.pub : null;
  if (pub) {
    const raw = Buffer.from(pub, "base64");
    if (raw.length !== 65 || raw[0] !== 4 || raw.toString("base64") !== pub) return res.status(400).json({ error: "Clave no válida" });
  }
  try {
    if (!(await limitar(req, res, "ses", 30, 60))) return;
    for (let i = 0; i < 10; i++) {
      const code = crypto.randomInt(0, 2 ** 25);
      const token = crypto.randomBytes(16).toString("hex");
      if (await crear(code, token, pub)) return res.json({ code, token });
    }
    res.status(503).json({ error: "Intenta de nuevo" });
  } catch (e) { fallo(res, e); }
};
