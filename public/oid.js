// Marcador OID v2 (QR-LINK). Especificación (el detector en cualquier plataforma debe cumplirla):
//  - Cuadrado de 9x9 celdas (de 20 unidades). Marco negro de media celda de grosor, un hueco blanco de media celda y
//    la rejilla de 7x7 celdas de datos (las celdas se dibujan redondeadas y con 2 unidades de margen).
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

var OID_RX = 8; // radio de las esquinas del marco exterior (muy redondeado desplaza la lectura de las celdas del borde)

function generarOidSvg(code) {
  var cell = 20, total = (OID_G + 2) * cell, cs = oidCeldas(code), mitad = cell / 2;
  var s = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + total + " " + total + '" width="100%" height="100%">' +
    '<rect width="' + total + '" height="' + total + '" rx="' + OID_RX + '" fill="#0A0A0A"/>' +
    '<rect x="' + mitad + '" y="' + mitad + '" width="' + (total - cell) + '" height="' + (total - cell) + '" rx="8" fill="#FFFFFF"/>';
  for (var i = 0; i < cs.length; i++) if (cs[i]) {
    var x = (i % OID_G + 1) * cell, y = (Math.floor(i / OID_G) + 1) * cell;
    if (i === 0) { // celda ancla (arriba a la izquierda): lleva el punto blanco de la firma visual
      s += '<rect x="' + (x + 2) + '" y="' + (y + 2) + '" width="16" height="16" rx="4" fill="#0A0A0A"/>' +
           '<circle cx="' + (x + 10) + '" cy="' + (y + 10) + '" r="3" fill="#FFFFFF"/>';
    } else {
      s += '<rect x="' + (x + 2) + '" y="' + (y + 2) + '" width="16" height="16" rx="5" fill="#0A0A0A"/>';
    }
  }
  return s + "</svg>";
}
if (typeof module !== "undefined") module.exports = { generarOidSvg: generarOidSvg, oidCeldas: oidCeldas, oidCrc16: oidCrc16 };
