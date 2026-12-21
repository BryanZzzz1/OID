// Empaquetador ZIP mínimo (un archivo, sin dependencias). Comprime con deflate si el navegador lo permite (CompressionStream) y
// guarda sin comprimir si no. Sirve para entregar APK/EXE dentro de un .zip, que los navegadores no bloquean.
var OID_CRC = (function () {
  var t = new Uint32Array(256);
  for (var n = 0; n < 256; n++) { var c = n; for (var k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; }
  return t;
})();
function oidCrc32(u8) { var c = 0xFFFFFFFF; for (var i = 0; i < u8.length; i++) c = OID_CRC[(c ^ u8[i]) & 255] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; }

async function oidDeflate(u8) {
  if (typeof CompressionStream === "undefined") return null;
  try { return new Uint8Array(await new Response(new Blob([u8]).stream().pipeThrough(new CompressionStream("deflate-raw"))).arrayBuffer()); } catch (e) { return null; }
}

// Devuelve los bytes de un .zip con un único archivo. fecha: milisegundos (opcional).
async function oidZip(nombre, datos, fecha) {
  var nom = new TextEncoder().encode(nombre), d = new Date(fecha > 0 ? fecha : Date.now());
  var hora = (d.getHours() << 11) | (d.getMinutes() << 5) | (d.getSeconds() >> 1);
  var dia = (Math.max(d.getFullYear(), 1980) - 1980 << 9) | ((d.getMonth() + 1) << 5) | d.getDate();
  var crc = oidCrc32(datos), comp = await oidDeflate(datos), metodo = 8;
  if (!comp || comp.length >= datos.length) { comp = datos; metodo = 0; }
  var loc = new DataView(new ArrayBuffer(30)), cen = new DataView(new ArrayBuffer(46)), fin = new DataView(new ArrayBuffer(22));
  loc.setUint32(0, 0x04034b50, true); loc.setUint16(4, 20, true); loc.setUint16(6, 0x0800, true); loc.setUint16(8, metodo, true);
  loc.setUint16(10, hora, true); loc.setUint16(12, dia, true); loc.setUint32(14, crc, true); loc.setUint32(18, comp.length, true);
  loc.setUint32(22, datos.length, true); loc.setUint16(26, nom.length, true); loc.setUint16(28, 0, true);
  cen.setUint32(0, 0x02014b50, true); cen.setUint16(4, 20, true); cen.setUint16(6, 20, true); cen.setUint16(8, 0x0800, true); cen.setUint16(10, metodo, true);
  cen.setUint16(12, hora, true); cen.setUint16(14, dia, true); cen.setUint32(16, crc, true); cen.setUint32(20, comp.length, true);
  cen.setUint32(24, datos.length, true); cen.setUint16(28, nom.length, true); cen.setUint32(42, 0, true);
  var inicioCen = 30 + nom.length + comp.length;
  fin.setUint32(0, 0x06054b50, true); fin.setUint16(8, 1, true); fin.setUint16(10, 1, true); fin.setUint32(12, 46 + nom.length, true); fin.setUint32(16, inicioCen, true);
  var out = new Uint8Array(inicioCen + 46 + nom.length + 22), p = 0;
  [new Uint8Array(loc.buffer), nom, comp, new Uint8Array(cen.buffer), nom, new Uint8Array(fin.buffer)].forEach(function (b) { out.set(b, p); p += b.length; });
  return out;
}
if (typeof module !== "undefined") module.exports = { oidZip: oidZip, oidCrc32: oidCrc32 };
