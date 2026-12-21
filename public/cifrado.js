// Cifrado de extremo a extremo de OID (lado web). El servidor solo ve la clave pública y bytes cifrados.
//  - Cada sesión: par ECDH P-256 nuevo; la clave privada nunca sale del navegador (no extraíble).
//  - La app genera su par efímero, acuerda el secreto (ECDH) y lo convierte en clave con HKDF-SHA256:
//      info = "OID-v1" + pubWeb(65) + pubApp(65)   ->  clave AES-256-GCM
//      info = "OID-SAS" + pubWeb + pubApp          ->  4 primeros bytes = código de verificación (4 cifras)
//  - AES-GCM, IV de 12 bytes, etiqueta de 128 bits, datos adicionales = "OID" + código de sesión.
//  - Texto claro = [4 bytes longitud N, big-endian][N bytes JSON de metadatos][bytes del archivo, si hay].
var OID_TXT = new TextEncoder();

function oidB64(u8) {
  var s = "";
  for (var i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000));
  return btoa(s);
}
function oidDeB64(b) {
  var s = atob(b), u = new Uint8Array(s.length);
  for (var i = 0; i < s.length; i++) u[i] = s.charCodeAt(i);
  return u;
}
function oidUne() {
  var n = 0, i;
  for (i = 0; i < arguments.length; i++) n += arguments[i].length;
  var o = new Uint8Array(n), p = 0;
  for (i = 0; i < arguments.length; i++) { o.set(arguments[i], p); p += arguments[i].length; }
  return o;
}
function oidSoportaCifrado() {
  return !!(typeof crypto !== "undefined" && crypto.subtle && (typeof isSecureContext === "undefined" || isSecureContext));
}

// extraible solo se usa en las pruebas; en la web la clave privada es no extraíble.
async function oidNuevaClave(extraible) {
  var kp = await crypto.subtle.generateKey({ name: "ECDH", namedCurve: "P-256" }, !!extraible, ["deriveBits"]);
  var raw = new Uint8Array(await crypto.subtle.exportKey("raw", kp.publicKey));
  return { priv: kp.privateKey, pubRaw: raw, pub: oidB64(raw) };
}

async function oidDerivar(claves, pubApp) {
  var peer = await crypto.subtle.importKey("raw", pubApp, { name: "ECDH", namedCurve: "P-256" }, false, []);
  var secreto = await crypto.subtle.deriveBits({ name: "ECDH", public: peer }, claves.priv, 256);
  var hk = await crypto.subtle.importKey("raw", secreto, "HKDF", false, ["deriveBits", "deriveKey"]);
  var sal = new Uint8Array(32);
  var llave = await crypto.subtle.deriveKey({ name: "HKDF", hash: "SHA-256", salt: sal, info: oidUne(OID_TXT.encode("OID-v1"), claves.pubRaw, pubApp) },
    hk, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
  var sas = new Uint8Array(await crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: sal, info: oidUne(OID_TXT.encode("OID-SAS"), claves.pubRaw, pubApp) }, hk, 32));
  var n = ((sas[0] * 16777216) + (sas[1] << 16) + (sas[2] << 8) + sas[3]) % 10000;
  return { llave: llave, sas: ("000" + n).slice(-4) };
}

// sobre = { pub, iv, ct } en base64. Devuelve { meta, datos, sas }. Lanza error si no autentica (manipulado o clave equivocada).
async function oidDescifrar(claves, codigo, sobre) {
  var d = await oidDerivar(claves, oidDeB64(sobre.pub));
  var pt = new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: oidDeB64(sobre.iv), additionalData: OID_TXT.encode("OID" + codigo), tagLength: 128 }, d.llave, oidDeB64(sobre.ct)));
  var n = new DataView(pt.buffer, pt.byteOffset, pt.byteLength).getUint32(0);
  if (n > pt.length - 4) throw new Error("formato");
  return { meta: JSON.parse(new TextDecoder().decode(pt.subarray(4, 4 + n))), datos: pt.subarray(4 + n), sas: d.sas };
}

// ---------- Archivos grandes (hasta ~50 MB): compresión + trozos cifrados ----------
//  El archivo se comprime con deflate (raw, RFC 1951) si merece la pena y el resultado se parte en trozos de OID_TROZO bytes.
//  Cada trozo: AES-256-GCM con una clave aleatoria de 32 bytes, IV de 12 bytes, datos adicionales = "OID-trozo:" + id + ":" + i.
//  El sobre normal (cifrado de extremo a extremo) lleva solo el manifiesto: { k:"big", g:id(32 hex), c:nº de trozos, y:clave(base64),
//  z:1 si va comprimido, s:tamaño original, n,t,m: nombre/tipo/fecha, h: SHA-256 del original }. El servidor solo ve trozos cifrados.
var OID_TROZO = 2000000;
var OID_YA_COMPRIMIDO = /\.(jpe?g|png|gif|webp|avif|heic|mp[34]|m4[av]|mkv|mov|avi|webm|ogg|opus|aac|flac|zip|rar|7z|gz|bz2|xz|zst|apk|aab|jar|docx|xlsx|pptx|odt|pdf)$/i;
function oidAleatorio(n) { return crypto.getRandomValues(new Uint8Array(n)); }
function oidHex(u8) { var h = ""; for (var i = 0; i < u8.length; i++) h += ("0" + u8[i].toString(16)).slice(-2); return h; }
async function oidFlujo(u8, flujo) { return new Uint8Array(await new Response(new Blob([u8]).stream().pipeThrough(flujo)).arrayBuffer()); }
// Devuelve { z, carga }: carga = bytes a trocear (comprimidos si ganan al menos un 5 %)
async function oidPrepararGrande(datos, nombre, tipo) {
  if (typeof CompressionStream === "undefined" || OID_YA_COMPRIMIDO.test(nombre || "") || /^(image|video|audio)\//.test(tipo || "")) return { z: 0, carga: datos };
  try { var c = await oidFlujo(datos, new CompressionStream("deflate-raw")); if (c.length < datos.length * 0.95) return { z: 1, carga: c }; } catch (e) {}
  return { z: 0, carga: datos };
}
// Descomprime con tope de tamaño: una "bomba" (pocos MB que se expanden a GB) se corta en cuanto pasa del límite.
async function oidDescomprimir(u8, tope) {
  var lector = new Blob([u8]).stream().pipeThrough(new DecompressionStream("deflate-raw")).getReader(), partes = [], total = 0;
  for (;;) {
    var r = await lector.read();
    if (r.done) break;
    total += r.value.length;
    if (total > tope) { lector.cancel().catch(function () {}); throw new Error("tamaño"); }
    partes.push(r.value);
  }
  var sal = new Uint8Array(total), pos = 0;
  partes.forEach(function (p) { sal.set(p, pos); pos += p.length; });
  return sal;
}
async function oidLlaveTrozos(raw) { return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]); }
async function oidCifrarTrozo(llave, id, i, bytes) {
  var iv = oidAleatorio(12);
  var ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: iv, additionalData: OID_TXT.encode("OID-trozo:" + id + ":" + i), tagLength: 128 }, llave, bytes));
  return { iv: oidB64(iv), ct: oidB64(ct) };
}
async function oidDescifrarTrozo(llave, id, i, sobre) {
  return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: oidDeB64(sobre.iv), additionalData: OID_TXT.encode("OID-trozo:" + id + ":" + i), tagLength: 128 }, llave, oidDeB64(sobre.ct)));
}
// Junta los trozos descifrados (en orden) y descomprime si hace falta. descargar(i) debe devolver { iv, ct }.
async function oidRecibirGrande(m, descargar, progreso) {
  var n = Number(m.c), id = String(m.g), llave = await oidLlaveTrozos(oidDeB64(String(m.y)));
  if (!/^[0-9a-f]{32}$/.test(id) || !(n >= 1 && n <= 40)) throw new Error("manifiesto");
  var partes = [], total = 0;
  for (var i = 0; i < n; i++) {
    if (progreso) progreso(i, n);
    var p = await oidDescifrarTrozo(llave, id, i, await descargar(i));
    partes.push(p); total += p.length;
  }
  var todo = new Uint8Array(total), pos = 0;
  partes.forEach(function (p) { todo.set(p, pos); pos += p.length; });
  var declarado = Number(m.s), tope = declarado > 0 && declarado <= 52000000 ? declarado : 52000000;   // nunca más de lo que el emisor declaró (ni de 52 MB)
  var sal = m.z ? await oidDescomprimir(todo, tope) : todo;
  if (sal.length > tope) throw new Error("tamaño");
  return sal;
}

// ---------- Web -> móvil: código largo ----------
//  El código (10 caracteres de un alfabeto de 32, 50 bits) es la contraseña de ese envío.
//  PBKDF2-HMAC-SHA256(código, sal "OID-oferta", 200000 vueltas, 48 bytes): los 16 primeros son el identificador que ve el servidor
//  (32 hex); los 32 siguientes, la clave AES-256-GCM. IV de 12 bytes, datos adicionales = "OID-oferta".
//  El servidor nunca recibe el código ni la clave; las 200000 vueltas encarecen adivinarlo a partir del identificador.
var OID_ALFABETO = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
function oidCodigoLargo() {
  var r = crypto.getRandomValues(new Uint8Array(10)), c = "";
  for (var i = 0; i < 10; i++) c += OID_ALFABETO.charAt(r[i] & 31);
  return c;
}
function oidNormalizaCodigo(t) { return String(t || "").toUpperCase().replace(/[\s-]/g, ""); }
function oidCodigoValido(c) { return /^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{10}$/.test(c); }
function oidFormatoCodigo(c) { return c.slice(0, 5) + "-" + c.slice(5); }
async function oidDerivaOferta(codigo) {
  var base = await crypto.subtle.importKey("raw", OID_TXT.encode(codigo), "PBKDF2", false, ["deriveBits"]);
  var bits = new Uint8Array(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: OID_TXT.encode("OID-oferta"), iterations: 200000 }, base, 384));
  var id = ""; for (var i = 0; i < 16; i++) id += ("0" + bits[i].toString(16)).slice(-2);
  var llave = await crypto.subtle.importKey("raw", bits.subarray(16, 48), "AES-GCM", false, ["encrypt", "decrypt"]);
  return { id: id, llave: llave };
}
// plano = oidEmpaqueta(meta, datos). Devuelve { id, iv, ct } listo para POST /api/oferta.
async function oidCifrarOferta(codigo, plano) {
  var d = await oidDerivaOferta(codigo), iv = crypto.getRandomValues(new Uint8Array(12));
  var ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: iv, additionalData: OID_TXT.encode("OID-oferta"), tagLength: 128 }, d.llave, plano));
  return { id: d.id, iv: oidB64(iv), ct: oidB64(ct) };
}
function oidEmpaqueta(meta, datos) {
  var m = OID_TXT.encode(JSON.stringify(meta)), cab = new Uint8Array(4);
  new DataView(cab.buffer).setUint32(0, m.length);
  return oidUne(cab, m, datos || new Uint8Array(0));
}
async function oidDescifrarOferta(codigo, sobre) {
  var d = await oidDerivaOferta(codigo);
  var pt = new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: oidDeB64(sobre.iv), additionalData: OID_TXT.encode("OID-oferta"), tagLength: 128 }, d.llave, oidDeB64(sobre.ct)));
  var n = new DataView(pt.buffer, pt.byteOffset, pt.byteLength).getUint32(0);
  if (n > pt.length - 4) throw new Error("formato");
  return { meta: JSON.parse(new TextDecoder().decode(pt.subarray(4, 4 + n))), datos: pt.subarray(4 + n) };
}

if (typeof module !== "undefined") module.exports = { oidPrepararGrande: oidPrepararGrande, oidLlaveTrozos: oidLlaveTrozos, oidCifrarTrozo: oidCifrarTrozo, oidRecibirGrande: oidRecibirGrande, oidDescomprimir: oidDescomprimir, oidAleatorio: oidAleatorio, oidHex: oidHex, OID_TROZO: OID_TROZO, oidCodigoLargo: oidCodigoLargo, oidNormalizaCodigo: oidNormalizaCodigo, oidCodigoValido: oidCodigoValido, oidDerivaOferta: oidDerivaOferta, oidCifrarOferta: oidCifrarOferta, oidEmpaqueta: oidEmpaqueta, oidDescifrarOferta: oidDescifrarOferta, oidNuevaClave: oidNuevaClave, oidDescifrar: oidDescifrar, oidB64: oidB64, oidDeB64: oidDeB64, oidUne: oidUne, oidDerivar: oidDerivar, OID_TXT: OID_TXT };

