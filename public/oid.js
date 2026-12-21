// Marcador OID v2 (QR-LINK). Especificación (el detector en cualquier plataforma debe cumplirla):
//  - Cuadrado de 9x9 celdas: anillo negro de 1 celda + rejilla de 7x7 celdas de datos.
//  - Orientación: esquinas de la rejilla (0,0), (0,6), (6,0) = negro y (6,6) = blanco.
//  - Quedan 45 celdas de datos, en orden de filas, saltando las 4 esquinas:
//      29 bits = versión (4 bits, =2) + código de sesión (25 bits)
//      16 bits = CRC-16/CCITT-FALSE de esos 29 bits, tomados como entero de 32 bits big-endian.
//  - Celda negra = 1.
var OID_VERSION = 2, OID_G = 7;

function oidCrc16(bytes) {
  var crc = 0xFFFF;
  for (var i = 0; i < bytes.length; i++) {
    crc ^= bytes[i] << 8;
    for (var b = 0; b < 8; b++) crc = (crc & 0x8000) ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF;
  }
  return crc;
}

// Devuelve las 49 celdas (7x7, por filas) como 0/1.
function oidCeldas(code) {
  if (!(code >= 0 && code < 33554432) || Math.floor(code) !== code) throw new Error("código fuera de rango");
  var payload = ((OID_VERSION * 33554432) + code) >>> 0;         // versión en los bits 25..28
  var crc = oidCrc16([(payload >>> 24) & 255, (payload >>> 16) & 255, (payload >>> 8) & 255, payload & 255]);
  var bits = payload.toString(2).padStart(29, "0") + crc.toString(2).padStart(16, "0");
  var celdas = [], k = 0;
  for (var r = 0; r < OID_G; r++) for (var c = 0; c < OID_G; c++) {
    var esq = (r === 0 || r === OID_G - 1) && (c === 0 || c === OID_G - 1);
    if (esq) celdas.push(r === OID_G - 1 && c === OID_G - 1 ? 0 : 1);
    else celdas.push(bits[k++] === "1" ? 1 : 0);
  }
  return celdas;
}

function generarOidSvg(code) {
  var cell = 20, total = (OID_G + 2) * cell, cs = oidCeldas(code);
  var s = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + total + " " + total + '" width="100%" height="100%" shape-rendering="crispEdges">' +
    '<rect width="' + total + '" height="' + total + '" fill="#000"/>' +
    '<rect x="' + cell + '" y="' + cell + '" width="' + OID_G * cell + '" height="' + OID_G * cell + '" fill="#fff"/>';
  for (var i = 0; i < cs.length; i++) if (cs[i]) {
    s += '<rect x="' + ((i % OID_G + 1) * cell) + '" y="' + ((Math.floor(i / OID_G) + 1) * cell) + '" width="' + cell + '" height="' + cell + '" fill="#000"/>';
  }
  return s + "</svg>";
}
if (typeof module !== "undefined") module.exports = { generarOidSvg: generarOidSvg, oidCeldas: oidCeldas, oidCrc16: oidCrc16 };
