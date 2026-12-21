// Compartir desde ONX con un marcador OID o un enlace corto. El marcador lleva solo un código de 64 bits (11 caracteres);
// lo que se comparte (una canción, una búsqueda o una playlist) se guarda aquí 30 días. No es un acortador de links: solo acepta
// esos tres tipos, con datos de forma fija, y nunca una dirección web cualquiera.
//   POST { tipo: "cancion",  id, t?, a? }                    -> { codigo, url }
//   POST { tipo: "busqueda", q }                              -> { codigo, url }
//   POST { tipo: "playlist", n, ids?: [11 caracteres], ts?: [títulos, uno por canción], pl? }  -> { codigo, url }
//   GET  ?c=<código>                                          -> { tipo, ...datos }
const crypto = require("crypto");
const { compartir, leerCompartido } = require("./_store");
const { limitar, fallo } = require("./_limite");

const ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
const CODIGO = /^[A-Za-z0-9_-]{10}[AEIMQUYcgkosw048]$/;      // el último carácter solo lleva 4 bits útiles: así el código cabe exacto en 64 bits
const ID_VIDEO = /^[A-Za-z0-9_-]{11}$/;
const ID_LISTA = /^[A-Za-z0-9_-]{10,64}$/;
const MAX_IDS = 200;

function codigoNuevo() {
  const b = crypto.randomBytes(8);
  let bits = ""; for (const x of b) bits += x.toString(2).padStart(8, "0");
  bits += "00";
  let s = ""; for (let i = 0; i < 11; i++) s += ABC[parseInt(bits.substr(i * 6, 6), 2)];
  return s;
}
// Texto corto y limpio: sin caracteres de control ni saltos de línea
const texto = (v, max) => typeof v === "string" ? v.replace(/[\u0000-\u001f\u007f\u2028\u2029]/g, " ").replace(/\s+/g, " ").trim().slice(0, max) : "";

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  try {
    if (req.method === "GET") {
      const q = req.query || Object.fromEntries(new URL(req.url, "http://x").searchParams);
      const c = String(q.c || "");
      if (!CODIGO.test(c)) return res.status(400).json({ error: "Código no válido" });
      if (!(await limitar(req, res, "cmg", 60, 60))) return;
      const v = await leerCompartido(c);
      if (!v) return res.status(404).json({ error: "Este enlace ya no existe (los enlaces duran 30 días)." });
      return res.json(JSON.parse(v));
    }
    if (req.method !== "POST") return res.status(405).json({ error: "Método no permitido" });
    const b = req.body || {};
    let datos;
    if (b.tipo === "cancion") {
      if (!ID_VIDEO.test(String(b.id || ""))) return res.status(400).json({ error: "ID de canción no válido" });
      datos = { tipo: "cancion", id: b.id, t: texto(b.t, 120), a: texto(b.a, 120) };
    } else if (b.tipo === "busqueda") {
      const q = texto(b.q, 100);
      if (!q) return res.status(400).json({ error: "La búsqueda está vacía" });
      datos = { tipo: "busqueda", q };
    } else if (b.tipo === "playlist") {
      const n = texto(b.n, 80);
      const ids = Array.isArray(b.ids) ? b.ids : [];
      if (ids.length > MAX_IDS || !ids.every((x) => typeof x === "string" && ID_VIDEO.test(x))) return res.status(400).json({ error: `Lista no válida (máximo ${MAX_IDS} canciones)` });
      const pl = b.pl === undefined || b.pl === "" ? "" : String(b.pl);
      if (pl && !ID_LISTA.test(pl)) return res.status(400).json({ error: "ID de playlist no válido" });
      if (!ids.length && !pl) return res.status(400).json({ error: "La playlist no tiene canciones" });
      const ts = Array.isArray(b.ts) && b.ts.length === ids.length ? b.ts.map((x) => texto(x, 120)) : [];   // títulos opcionales, uno por canción
      datos = { tipo: "playlist", n: n || "Playlist", ids, ts, pl };
    } else return res.status(400).json({ error: "Tipo no válido" });

    const json = JSON.stringify(datos);
    if (!(await limitar(req, res, "cmp", 30, 3600))) return;                    // enlaces nuevos por hora y por IP
    if (!(await limitar(req, res, "cmb", 2e6, 3600, json.length))) return;      // bytes por hora y por IP
    for (let i = 0; i < 5; i++) {
      const codigo = codigoNuevo();
      if (await compartir(codigo, json)) return res.json({ codigo, url: `https://oid-marker.vercel.app/c/${codigo}` });
    }
    res.status(503).json({ error: "Intenta de nuevo" });
  } catch (e) { fallo(res, e); }
};
