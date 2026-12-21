// Buzón temporal por código de sesión (25 bits, el que lleva el marcador OID).
// Con LOCAL_MOCK=1 usa memoria. En Vercel usa Upstash Redis con caducidad.
const TTL = 120; // segundos
const TTL_COMPARTIR = 30 * 86400; // lo compartido con un marcador o enlace dura 30 días
const TTL_TROZO = 600; // los trozos de archivos grandes viven más: subir 50 MB desde el móvil tarda
const URL_ = process.env.KV_REST_API_URL || process.env.UPSTASH_REDIS_REST_URL;
const TOKEN = process.env.KV_REST_API_TOKEN || process.env.UPSTASH_REDIS_REST_TOKEN;

if (process.env.LOCAL_MOCK === "1") {
  const ses = new Map(), links = new Map();
  const vivo = (m, k) => { const v = m.get(k); if (v && v.exp <= Date.now()) { m.delete(k); return null; } return v || null; };
  const exp = () => Date.now() + TTL * 1000;
  exports.crear = async (code, token, pub) => { if (vivo(ses, code)) return false; ses.set(code, { v: token, pub: pub || null, exp: exp() }); return true; };
  exports.clave = async (code) => { const s = vivo(ses, code); return s ? { viva: true, pub: s.pub } : { viva: false, pub: null }; };
  exports.tokenOk = async (code, token) => { const s = vivo(ses, code); return !!s && s.v === token; };
  exports.put = async (code, url) => { if (!vivo(ses, code)) return false; links.set(code, { v: url, exp: exp() }); return true; };
  exports.peek = async (code) => { const l = vivo(links, code); return l ? l.v : null; };
  exports.ack = async (code) => { links.delete(code); ses.delete(code); return true; };
  exports.take = async (code) => { const l = vivo(links, code); links.delete(code); if (l) ses.delete(code); return l ? l.v : null; };
  const ofertas = new Map();   // web -> móvil: sobres cifrados con una clave derivada del código largo
  const trozos = new Map(), subidas = new Map();
  exports.trozoPut = async (id, i, v) => { if (vivo(trozos, id + ":" + i)) return false; trozos.set(id + ":" + i, { v, exp: Date.now() + TTL_TROZO * 1000 }); return true; };
  exports.trozoGet = async (id, i) => { const t = vivo(trozos, id + ":" + i); return t ? t.v : null; };
  exports.trozoDel = async (id, n) => { for (let i = 0; i < n; i++) trozos.delete(id + ":" + i); return true; };
  exports.tocar = async (code) => { const s = vivo(ses, code); if (!s) return false; s.exp = Date.now() + 180000; subidas.set(code, { v: 1, exp: Date.now() + 30000 }); return true; };
  exports.subiendo = async (code) => !!vivo(subidas, code);
  exports.ofrecer = async (id, v) => { if (vivo(ofertas, id)) return false; ofertas.set(id, { v, exp: exp() }); return true; };
  exports.ver = async (id) => { const o = vivo(ofertas, id); return o ? o.v : null; };
  exports.borrar = async (id) => { ofertas.delete(id); return true; };
  const compartidos = new Map();   // enlaces/marcadores para compartir (canciones, búsquedas, playlists de ONX)
  exports.compartir = async (c, v) => { if (vivo(compartidos, c)) return false; compartidos.set(c, { v, exp: Date.now() + TTL_COMPARTIR * 1000 }); return true; };
  exports.leerCompartido = async (c) => { const x = vivo(compartidos, c); return x ? x.v : null; };
  const cuentas = new Map();   // limitador: contador con caducidad
  exports.contar = async (k, ventana, peso) => { let c = vivo(cuentas, k); if (!c) { c = { v: 0, exp: Date.now() + ventana * 1000 }; cuentas.set(k, c); } c.v += peso; return c.v; };
  return;
}

async function call(path) {
  if (!URL_ || !TOKEN) throw new Error("Falta conectar la base de datos (Upstash Redis)");
  const r = await fetch(`${URL_}${path}`, { headers: { Authorization: `Bearer ${TOKEN}` } });
  if (!r.ok) throw new Error(`Redis respondió ${r.status}`);
  return (await r.json()).result;
}

// Comando por POST con cuerpo JSON: el valor (texto de hasta 2000 caracteres) no cabe de forma segura en la URL
async function cmd(args) {
  if (!URL_ || !TOKEN) throw new Error("Falta conectar la base de datos (Upstash Redis)");
  const r = await fetch(URL_, { method: "POST", headers: { Authorization: `Bearer ${TOKEN}`, "Content-Type": "application/json" }, body: JSON.stringify(args) });
  if (!r.ok) throw new Error(`Redis respondió ${r.status}`);
  return (await r.json()).result;
}

exports.crear = async (code, token, pub) => {
  if ((await call(`/set/s:${code}/${token}/NX/EX/${TTL}`)) !== "OK") return false;
  if (pub) await cmd(["SET", `k:${code}`, pub, "EX", TTL]);       // clave pública de la pantalla (no es secreta)
  return true;
};
exports.clave = async (code) => {
  if ((await call(`/exists/s:${code}`)) !== 1) return { viva: false, pub: null };
  return { viva: true, pub: (await call(`/get/k:${code}`)) || null };
};
exports.tokenOk = async (code, token) => (await call(`/get/s:${code}`)) === token;
exports.put = async (code, url) => {
  if ((await call(`/exists/s:${code}`)) !== 1) return false; // solo hay buzón si la pantalla abrió esa sesión
  await cmd(["SET", `l:${code}`, url, "EX", TTL]);
  return true;
};
// Los envíos cifrados se leen sin borrarlos y se borran cuando la pantalla confirma que los descifró (ack): si la descarga falla, no se pierden.
exports.peek = async (code) => (await call(`/get/l:${code}`)) || null;
exports.ack = async (code) => { await call(`/del/l:${code}`); await call(`/del/s:${code}`); await call(`/del/k:${code}`); return true; };
exports.take = async (code) => {
  const v = await call(`/getdel/l:${code}`);
  if (v) { await call(`/del/s:${code}`); await call(`/del/k:${code}`); }
  return v;
};

// Web -> móvil: la web deja un sobre cifrado bajo un identificador derivado del código largo; el móvil lo pide con ese identificador.
exports.ofrecer = async (id, v) => (await cmd(["SET", `o:${id}`, v, "NX", "EX", TTL])) === "OK";
exports.ver = async (id) => (await call(`/get/o:${id}`)) || null;
exports.borrar = async (id) => { await call(`/del/o:${id}`); return true; };

// Compartir: guarda un JSON bajo un código de 64 bits al azar (no se puede adivinar). Solo se crea si el código está libre.
exports.compartir = async (c, v) => (await cmd(["SET", `c:${c}`, v, "NX", "EX", TTL_COMPARTIR])) === "OK";
exports.leerCompartido = async (c) => (await cmd(["GET", `c:${c}`])) || null;

// Limitador: suma "peso" a un contador que caduca a los "ventana" segundos y devuelve el total.
exports.contar = async (k, ventana, peso) => {
  const n = await cmd(["INCRBY", `r:${k}`, peso]);
  if (n === peso) await cmd(["EXPIRE", `r:${k}`, ventana]);
  return n;
};

// Trozos cifrados de archivos grandes (ids de 128 bits al azar: no se pueden adivinar; el contenido va cifrado de extremo a extremo)
exports.trozoPut = async (id, i, v) => (await cmd(["SET", `g:${id}:${i}`, v, "NX", "EX", TTL_TROZO])) === "OK";
exports.trozoGet = async (id, i) => (await call(`/get/g:${id}:${i}`)) || null;
exports.trozoDel = async (id, n) => { if (n > 0) await cmd(["DEL", ...Array.from({ length: n }, (_, i) => `g:${id}:${i}`)]); return true; };
// Mientras el móvil sube trozos a una sesión, esa sesión se alarga y la pantalla lo sabe (para no renovar el marcador a mitad de la subida)
exports.tocar = async (code) => {
  if ((await call(`/exists/s:${code}`)) !== 1) return false;
  await call(`/expire/s:${code}/180`); await call(`/expire/k:${code}/180`); await cmd(["SET", `u:${code}`, "1", "EX", 30]);
  return true;
};
exports.subiendo = async (code) => (await call(`/exists/u:${code}`)) === 1;
