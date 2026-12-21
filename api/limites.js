// La app pregunta aquí cuánto se puede enviar, para adaptarse sin tener que actualizarse.
const { MAX_TEXTO, MAX_ARCHIVO } = require("./_limites");
module.exports = (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  res.json({ texto: MAX_TEXTO, archivo: MAX_ARCHIVO, cifrado: true });
};
