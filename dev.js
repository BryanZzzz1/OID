// Maqueta local: node dev.js  ->  http://localhost:3000
// Imita a Vercel (rutas /api/send, /api/poll, archivos de public/) con memoria en vez de Redis.
process.env.LOCAL_MOCK = "1";

const http = require("http");
const fs = require("fs");
const path = require("path");

const send = require("./api/send");
const poll = require("./api/poll");
const session = require("./api/session");
const limites = require("./api/limites");
const clave = require("./api/clave");
const oferta = require("./api/oferta");
const trozo = require("./api/trozo");
const compartir = require("./api/compartir");
const PUBLIC = path.join(__dirname, "public");
const TYPES = { ".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8", ".js": "text/javascript", ".json": "application/json", ".png": "image/png", ".svg": "image/svg+xml" };

http.createServer(async (req, res) => {
  // Mismos atajos que da Vercel: res.status(), res.json()
  res.status = (c) => { res.statusCode = c; return res; };
  res.json = (o) => { res.setHeader("Content-Type", "application/json"); res.end(JSON.stringify(o)); };

  const p = new URL(req.url, "http://x").pathname;
  if (p === "/api/poll") return poll(req, res);
  if (p === "/api/session") {
    const t = []; for await (const c of req) t.push(c);
    try { req.body = JSON.parse(Buffer.concat(t).toString("utf8") || "{}"); } catch { req.body = {}; }
    return session(req, res);
  }
  if (p === "/api/limites") return limites(req, res);
  if (p === "/api/clave") return clave(req, res);
  if (p === "/api/trozo") {
    const t = []; for await (const c of req) t.push(c);
    const raw = Buffer.concat(t).toString("utf8");
    if (raw.length > 4500000) { res.statusCode = 413; return res.json({ error: "Cuerpo demasiado grande" }); }
    try { req.body = raw ? JSON.parse(raw) : {}; } catch { req.body = {}; }
    req.query = Object.fromEntries(new URL(req.url, "http://x").searchParams);
    return trozo(req, res);
  }
  if (p === "/api/compartir") {
    const t = []; for await (const c of req) t.push(c);
    const raw = Buffer.concat(t).toString("utf8");
    if (raw.length > 100000) { res.statusCode = 413; return res.json({ error: "Cuerpo demasiado grande" }); }
    try { req.body = raw ? JSON.parse(raw) : {}; } catch { req.body = {}; }
    req.query = Object.fromEntries(new URL(req.url, "http://x").searchParams);
    return compartir(req, res);
  }
  if (/^\/c\/[^/]+\/?$/.test(p)) req.url = "/c.html";      // igual que la reescritura de vercel.json
  if (p === "/api/oferta") {
    const t = []; for await (const c of req) t.push(c);
    const raw = Buffer.concat(t).toString("utf8");
    if (raw.length > 4500000) { res.statusCode = 413; return res.json({ error: "Cuerpo demasiado grande" }); }
    try { req.body = raw ? JSON.parse(raw) : {}; } catch { req.body = {}; }
    req.query = Object.fromEntries(new URL(req.url, "http://x").searchParams);
    return oferta(req, res);
  }
  if (p === "/api/send") {
    const trozos = [];
    for await (const c of req) trozos.push(c);          // Buffers: así un emoji partido entre dos trozos no se rompe
    const raw = Buffer.concat(trozos).toString("utf8");
    if (raw.length > 4500000) { res.statusCode = 413; return res.json({ error: "Cuerpo demasiado grande" }); }
    try { req.body = raw ? JSON.parse(raw) : {}; } catch { req.body = {}; }
    return send(req, res);
  }

  const p2 = new URL(req.url, "http://x").pathname;
  let f = path.join(PUBLIC, p2.endsWith("/") ? p2 + "index.html" : p2);
  if (!f.startsWith(PUBLIC) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) { res.statusCode = 404; return res.end("No encontrado"); }
  res.setHeader("Content-Type", TYPES[path.extname(f)] || "application/octet-stream");
  fs.createReadStream(f).pipe(res);
}).listen(3000, () => console.log("Maqueta en http://localhost:3000  (app del móvil: /app/)"));
