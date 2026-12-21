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

if (typeof module !== "undefined") module.exports = { oidNuevaClave: oidNuevaClave, oidDescifrar: oidDescifrar, oidB64: oidB64, oidDeB64: oidDeB64, oidUne: oidUne, oidDerivar: oidDerivar, OID_TXT: OID_TXT };
