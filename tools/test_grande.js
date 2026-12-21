// Prueba de extremo a extremo de archivos grandes: un emisor independiente (hace lo mismo que la app) sube trozos a una pantalla
// que está abierta en un navegador de verdad; la página debe bajarlos, descifrar, descomprimir y mostrar el archivo idéntico.
// Uso: node tools/test_grande.js <codigo de sesión> [MB]
const C = require("../public/cifrado.js"), cr = require("crypto");
const B = "http://localhost:3000", code = Number(process.argv[2]), MB = Number(process.argv[3] || 20);
const j = async (m, u, b) => { const r = await fetch(B + u, { method: m, headers: { "Content-Type": "application/json" }, body: b ? JSON.stringify(b) : undefined }); return [r.status, await r.json().catch(() => ({}))]; };
(async () => {
  const [, ck] = await j("GET", "/api/clave?code=" + code);
  const mitad = Math.floor(MB * 1e6 / 2);
  const datos = Buffer.concat([Buffer.from("OID fila de prueba ñ,1,2,3\n".repeat(Math.ceil(mitad / 28))).subarray(0, mitad), cr.randomBytes(mitad)]);
  const sha = cr.createHash("sha256").update(datos).digest("hex");
  const p = await C.oidPrepararGrande(datos, "datos.csv", "text/csv");
  const id = C.oidHex(C.oidAleatorio(16)), raw = C.oidAleatorio(32), k = await C.oidLlaveTrozos(raw), n = Math.ceil(p.carga.length / C.OID_TROZO);
  console.log(`original ${datos.length} B -> a subir ${p.carga.length} B (${n} trozos, comprimido=${p.z}), sha ${sha.slice(0, 8)}`);
  for (let i = 0; i < n; i++) {
    const t = await C.oidCifrarTrozo(k, id, i, p.carga.subarray(i * C.OID_TROZO, (i + 1) * C.OID_TROZO));
    const [s] = await j("POST", "/api/trozo", { id, i, iv: t.iv, ct: t.ct, code });
    if (s !== 200) throw new Error("trozo " + i + " -> " + s);
  }
  console.log("trozos subidos; la sesión sigue viva:", (await j("GET", "/api/clave?code=" + code))[0] === 200);
  // sobre de extremo a extremo con el manifiesto
  const meta = { k: "big", g: id, c: n, y: C.oidB64(raw), z: p.z, s: datos.length, n: "datos.csv", t: "text/csv", m: 1700000000000, h: sha };
  const kp = await crypto.subtle.generateKey({ name: "ECDH", namedCurve: "P-256" }, true, ["deriveBits"]);
  const pubApp = new Uint8Array(await crypto.subtle.exportKey("raw", kp.publicKey)), pubWeb = C.oidDeB64(ck.pub);
  const peer = await crypto.subtle.importKey("raw", pubWeb, { name: "ECDH", namedCurve: "P-256" }, false, []);
  const hk = await crypto.subtle.importKey("raw", await crypto.subtle.deriveBits({ name: "ECDH", public: peer }, kp.privateKey, 256), "HKDF", false, ["deriveKey"]);
  const llave = await crypto.subtle.deriveKey({ name: "HKDF", hash: "SHA-256", salt: new Uint8Array(32), info: C.oidUne(C.OID_TXT.encode("OID-v1"), pubWeb, pubApp) }, hk, { name: "AES-GCM", length: 256 }, false, ["encrypt"]);
  const iv = C.oidAleatorio(12), m = C.OID_TXT.encode(JSON.stringify(meta)), cab = Buffer.alloc(4); cab.writeUInt32BE(m.length);
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: C.OID_TXT.encode("OID" + code), tagLength: 128 }, llave, Buffer.concat([cab, m])));
  const [s] = await j("POST", "/api/send", { code, enc: { pub: C.oidB64(pubApp), iv: C.oidB64(iv), ct: C.oidB64(ct) } });
  console.log("manifiesto enviado:", s);
})().catch(e => { console.error("FALLÓ:", e.message); process.exit(1); });
