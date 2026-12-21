// Buzón temporal por código de sesión (25 bits, el que lleva el marcador OID).
// Con LOCAL_MOCK=1 usa memoria. En Vercel usa Upstash Redis con caducidad.
const TTL = 120; // segundos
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
  exports.ofrecer = async (id, v) => { if (vivo(ofertas, id)) return false; ofertas.set(id, { v, exp: exp() }); return true; };
  exports.ver = async (id) => { const o = vivo(ofertas, id); return o ? o.v : null; };
  exports.borrar = async (id) => { ofertas.delete(id); return true; };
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
