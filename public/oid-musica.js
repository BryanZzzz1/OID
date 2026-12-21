// Marcador musical OID "Surco" (prototipo). Lleva el ID de una canción de YouTube (11 caracteres, 64 bits).
// Especificación (el detector en cualquier plataforma debe cumplirla):
//  - Disco oscuro de radio 88 centrado en (90, 90) dentro de un viewBox de 180x180, siempre sobre zona blanca (igual que el estilo E).
//  - 92 rayitas sobre una espiral de Arquímedes, de dentro hacia fuera y en sentido horario desde arriba, con la MISMA longitud de arco entre
//    rayitas (si fuera el mismo ángulo, las de la vuelta interior se pisarían). r(φ) = 29 + 11,5·φ/(2π), φ = 0 arriba, creciendo en horario.
//    Los centros se calculan con esta recurrencia (φ0 = 0): r = 29 + b·φ · dφ = 14 / √(r² + b²) · centro = φ + dφ/2 · φ += dφ   (b = 11,5/(2π)).
//    Cada rayita mide 10 unidades de largo (con las puntas redondas) y 8 de grosor. Rayita con tinta = 1.
//  - Datos, en orden (92 bits):
//      4 bits  = tipo: 1010 (10) = ID de una canción de YouTube; 1011 (11) = código de enlace (api/compartir: canción, búsqueda o playlist)
//      64 bits = los 11 caracteres base64url (ID de YouTube o código de enlace) decodificados a 8 bytes (big-endian)
//      24 bits = los 24 bits bajos del CRC-32 (zlib) de 9 bytes: [tipo, ...los 8 bytes]
//  - Sin marca de orientación obligatoria: el lector prueba los 360 giros y valida con el CRC.
//  - Centro: disco con "ONX ♪". Sobre el disco hay un triángulo arriba (solo adorno).
var OID_M_TIPO = 10, OID_M_TIPO_ENLACE = 11, OID_M_N = 92, OID_M_A = 29, OID_M_PASO = 11.5, OID_M_L = 14, OID_M_GROSOR = 8, OID_M_LARGO = 10;

// Centros de las rayitas: [{a: ángulo (rad, horario desde arriba), r: radio}]
function oidMusicaSlots() {
  var b = OID_M_PASO / (2 * Math.PI), phi = 0, out = [];
  for (var i = 0; i < OID_M_N; i++) {
    var r = OID_M_A + b * phi, d = OID_M_L / Math.sqrt(r * r + b * b), c = phi + d / 2;
    out.push({ a: c, r: OID_M_A + b * c });
    phi += d;
  }
  return out;
}

function oidCrc32(bytes) {
  var crc = 0xFFFFFFFF;
  for (var i = 0; i < bytes.length; i++) {
    crc ^= bytes[i];
    for (var b = 0; b < 8; b++) crc = (crc & 1) ? ((crc >>> 1) ^ 0xEDB88320) : (crc >>> 1);
  }
  return (crc ^ 0xFFFFFFFF) >>> 0;
}

// ID de YouTube -> 8 bytes. Lanza error si no tiene la forma de un ID.
function oidIdABytes(id) {
  if (!/^[A-Za-z0-9_-]{11}$/.test(id)) throw new Error("ID de video no válido");
  var abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_", bits = "";
  for (var i = 0; i < 11; i++) bits += abc.indexOf(id[i]).toString(2).padStart(6, "0");
  var out = [];
  for (var j = 0; j < 8; j++) out.push(parseInt(bits.substr(j * 8, 8), 2));
  return out;                                           // sobran 2 bits al final (siempre se descartan)
}
function oidBytesAId(bytes) {
  var abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_", bits = "", s = "";
  bytes.forEach(function (b) { bits += b.toString(2).padStart(8, "0"); });
  bits += "00";
  for (var i = 0; i < 11; i++) s += abc[parseInt(bits.substr(i * 6, 6), 2)];
  return s;
}

// Los 100 bits del marcador.
function oidMusicaBits(id, tipo) {
  tipo = tipo || OID_M_TIPO;
  var bytes = oidIdABytes(id), crc = oidCrc32([tipo].concat(bytes));
  var bits = tipo.toString(2).padStart(4, "0");
  bytes.forEach(function (b) { bits += b.toString(2).padStart(8, "0"); });
  bits += (crc & 0xFFFFFF).toString(2).padStart(24, "0");
  return bits.split("").map(Number);
}

function oidMusicaSvg(id, opc) {
  opc = opc || {};    // opc.tipo: 10 (canción, por defecto) u 11 (código de enlace)
  var tinta = opc.tinta || "#F4F4F1", fondo = opc.fondo || "#0A0A0B", bits = oidMusicaBits(id, opc.tipo), s = "";
  s += '<circle cx="90" cy="90" r="88" fill="' + fondo + '"/><circle cx="90" cy="90" r="83" fill="none" stroke="' + tinta + '" stroke-width="1.6" stroke-opacity=".55"/>';
  var slots = oidMusicaSlots();
  // Surco: una pista tenue y continua que sigue la espiral por debajo de las rayitas (solo adorno: se ve como un disco de vinilo)
  var bb = OID_M_PASO / (2 * Math.PI), fin = slots[OID_M_N - 1].a + OID_M_L / slots[OID_M_N - 1].r / 2, pista = "";
  for (var ph = 0; ph <= fin + 0.001; ph += 0.06) { var rr = OID_M_A + bb * ph; pista += (ph ? "L" : "M") + (90 + rr * Math.sin(ph)).toFixed(1) + " " + (90 - rr * Math.cos(ph)).toFixed(1); }
  s += '<path d="' + pista + '" fill="none" stroke="' + tinta + '" stroke-opacity=".09" stroke-width="' + (OID_M_GROSOR + 1.6) + '" stroke-linecap="round" stroke-linejoin="round"/>';
  for (var i = 0; i < OID_M_N; i++) {
    var r = slots[i].r, a = slots[i].a, m = (OID_M_LARGO - OID_M_GROSOR) / 2 / r;          // el largo útil de la línea es el total menos las dos puntas redondas
    var x0 = 90 + r * Math.sin(a - m), y0 = 90 - r * Math.cos(a - m), x1 = 90 + r * Math.sin(a + m), y1 = 90 - r * Math.cos(a + m);
    s += '<path d="M' + x0.toFixed(2) + " " + y0.toFixed(2) + " A" + r.toFixed(2) + " " + r.toFixed(2) + " 0 0 1 " + x1.toFixed(2) + " " + y1.toFixed(2) + '" fill="none" stroke="' + tinta +
      '" stroke-width="' + OID_M_GROSOR + '" stroke-linecap="round"' + (bits[i] ? "" : ' stroke-opacity=".16"') + "/>";
  }
  s += '<path d="M90 2.5L95.5 13H84.5Z" fill="' + tinta + '"/><circle cx="90" cy="90" r="22" fill="' + tinta + '"/>' +
    '<text x="90" y="88" text-anchor="middle" font-family="Arial Black,Arial,sans-serif" font-weight="900" font-size="11" fill="' + fondo + '">ONX</text>' +
    '<text x="90" y="103" text-anchor="middle" font-family="Arial,sans-serif" font-size="13" fill="' + fondo + '">&#9834;</text>';
  return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 180 180" width="100%" height="100%">' + s + "</svg>";
}

if (typeof module !== "undefined") module.exports = { oidMusicaBits: oidMusicaBits, oidMusicaSvg: oidMusicaSvg, oidIdABytes: oidIdABytes, oidBytesAId: oidBytesAId, oidMusicaSlots: oidMusicaSlots, oidCrc32: oidCrc32 };
