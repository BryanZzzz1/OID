// Buzón temporal: guarda el link unos segundos y se borra al entregarlo.
// Con LOCAL_MOCK=1 usa memoria. En Vercel usa Upstash Redis con caducidad.
const TTL = 120; // segundos
const URL_ = process.env.KV_REST_API_URL || process.env.UPSTASH_REDIS_REST_URL;
const TOKEN = process.env.KV_REST_API_TOKEN || process.env.UPSTASH_REDIS_REST_TOKEN;

if (process.env.LOCAL_MOCK === "1") {
  const mem = new Map();
  exports.put = async (id, url) => { mem.set(id, { url, exp: Date.now() + TTL * 1000 }); };
  exports.take = async (id) => {
    const v = mem.get(id);
    if (!v) return null;
    mem.delete(id);
    return v.exp > Date.now() ? v.url : null;
  };
  return;
}

async function call(path) {
  if (!URL_ || !TOKEN) throw new Error("Falta conectar la base de datos (Upstash Redis)");
  const r = await fetch(`${URL_}${path}`, { headers: { Authorization: `Bearer ${TOKEN}` } });
  if (!r.ok) throw new Error(`Redis respondió ${r.status}`);
  return (await r.json()).result;
}

exports.put = (id, url) => call(`/set/qr:${id}/${encodeURIComponent(url)}/EX/${TTL}`);
exports.take = (id) => call(`/getdel/qr:${id}`);
