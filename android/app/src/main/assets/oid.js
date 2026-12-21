// Marcador OID v2 (QR-LINK). Los 6 estilos (A-F) llevan exactamente el mismo dato; solo cambia el dibujo.
// Especificación (el detector en cualquier plataforma debe cumplirla):
//  - Cuadrado de 9x9 celdas (de 20 unidades). Marco negro de media celda de grosor, un hueco blanco de media celda y
//    la rejilla de 7x7 celdas de datos (las celdas se dibujan redondeadas y con 2 unidades de margen).
//  - Orientación: esquinas de la rejilla (0,0), (0,6), (6,0) = negro y (6,6) = blanco.
//  - Quedan 45 celdas de datos, en orden de filas, saltando las 4 esquinas:
//      29 bits = versión (4 bits, =2) + código de sesión (25 bits)
//      16 bits = CRC-16/CCITT-FALSE de esos 29 bits, tomados como entero de 32 bits big-endian.
//  - Celda con tinta = 1 (tinta oscura en el estilo D, tinta clara sobre fondo oscuro en A, B, C y F).
//  - Estilo E (sello): los mismos 45 bits, en orden, sobre 3 anillos de 24 + 15 + 6 segmentos (sentido horario desde arriba,
//    el anillo exterior primero). Sin celdas de orientación: el lector prueba todos los giros y valida con el CRC.
//  - Silueta: cuadrado oscuro de 9x9 celdas (grilla en el desplazamiento 20) o disco oscuro de radio 88; siempre sobre zona blanca.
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

var OID_ESTILOS = { A: "Bloque", B: "Cinta", C: "Terminal", D: "Barras", E: "Sello", F: "Cruces" };
var OID_ANILLOS = [[62, 13, 24], [46, 13, 15], [31, 11, 6]];   // [radio, grosor, segmentos]
var OID_TINTA = "#F4F4F1", OID_FONDO = "#0A0A0B", OID_GRIS = "#8A8A8A";

// Los 45 bits de datos en orden (sin las 4 esquinas de orientación).
function oidBitsDatos(code) {
  var cs = oidCeldas(code), bits = [];
  for (var i = 0; i < cs.length; i++) {
    var r = Math.floor(i / OID_G), c = i % OID_G;
    if (!((r === 0 || r === OID_G - 1) && (c === 0 || c === OID_G - 1))) bits.push(cs[i]);
  }
  return bits;
}

function oidSvg(vb, cuerpo, defs) {
  return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="' + vb + '" width="100%" height="100%"><defs>' + (defs || "") + "</defs>" + cuerpo + "</svg>";
}
function oidRayas(id, w, a, b) {
  return '<pattern id="' + id + '" width="' + w + '" height="' + w + '" patternUnits="userSpaceOnUse" patternTransform="rotate(-45)">' +
    '<rect width="' + w + '" height="' + w + '" fill="' + b + '"/><rect width="' + (w / 2) + '" height="' + w + '" fill="' + a + '"/></pattern>';
}
function oidTexto(x, y, t, extra) {
  return '<text x="' + x + '" y="' + y + '" font-family="Consolas,Menlo,monospace" font-size="6" letter-spacing="1" fill="' + OID_GRIS + '" ' + (extra || "") + ">" + t + "</text>";
}
function oidEsq(r, c) { return (r === 0 || r === OID_G - 1) && (c === 0 || c === OID_G - 1); }

// Recorre las 49 celdas llamando a f(x, y, r, c, activa) con (x, y) = esquina de la celda.
function oidRecorre(cs, f) {
  for (var r = 0; r < OID_G; r++) for (var c = 0; c < OID_G; c++) f((c + 1) * 20, (r + 1) * 20, r, c, cs[r * OID_G + c] === 1);
}

var OID_SILUETA = "0,0 172,0 180,8 180,180 8,180 0,172";   // cuadrado con dos esquinas cortadas (corte de 8: el lector lo tolera)

function oidEstiloA(code) {
  var cs = oidCeldas(code), s = '<polygon points="' + OID_SILUETA + '" fill="' + OID_FONDO + '"/>' +
    '<polygon points="8.5,8.5 155.5,8.5 171.5,24.5 171.5,171.5 24.5,171.5 8.5,155.5" fill="none" stroke="' + OID_TINTA + '" stroke-opacity=".55" stroke-width="1.2"/>';
  oidRecorre(cs, function (x, y, r, c, on) {
    if (on) {
      s += '<polygon points="' + [x + 2, y + 2, x + 18, y + 2, x + 18, y + 13, x + 13, y + 18, x + 2, y + 18].reduce(function (a, v, i) { return a + (i % 2 ? "," : " ") + v; }, "").trim() + '" fill="' + OID_TINTA + '"/>';
      if (r === 0 && c === 0) s += '<rect x="' + (x + 7.5) + '" y="' + (y + 7.5) + '" width="5" height="5" fill="' + OID_FONDO + '"/>';
    } else if (r === 6 && c === 6) s += '<rect x="' + (x + 3) + '" y="' + (y + 3) + '" width="14" height="14" fill="none" stroke="' + OID_TINTA + '" stroke-width="1.2" stroke-dasharray="3 2"/>';
  });
  return oidSvg("0 0 180 180", s + '<rect x="20" y="163" width="140" height="5" fill="url(#oidhz)"/>' + oidTexto(20, 14, "OID / REV.02") + oidTexto(124, 14, "25·BIT"), oidRayas("oidhz", 8, OID_TINTA, OID_FONDO));
}

function oidEstiloB(code) {
  var cs = oidCeldas(code), s = '<path d="M-20 -20H200V200H-20ZM-8 -8V188H188V-8Z" fill-rule="evenodd" fill="url(#oidhz)"/>' +
    '<rect width="180" height="180" fill="' + OID_FONDO + '"/>' +
    '<rect x="8.5" y="8.5" width="163" height="163" fill="none" stroke="' + OID_TINTA + '" stroke-opacity=".55" stroke-width="1.2"/>';
  oidRecorre(cs, function (x, y, r, c, on) {
    if (on) {
      s += '<rect x="' + (x + 2) + '" y="' + (y + 2) + '" width="16" height="16" fill="' + OID_TINTA + '"/>';
      if (r === 0 && c === 0) s += '<rect x="' + (x + 6) + '" y="' + (y + 6) + '" width="8" height="8" fill="' + OID_FONDO + '"/><rect x="' + (x + 8.5) + '" y="' + (y + 8.5) + '" width="3" height="3" fill="' + OID_TINTA + '"/>';
    } else if (r === 6 && c === 6) s += '<rect x="' + (x + 4) + '" y="' + (y + 4) + '" width="12" height="12" fill="none" stroke="' + OID_TINTA + '" stroke-width="1.2"/>';
  });
  return oidSvg("-22 -22 224 224", s, oidRayas("oidhz", 12, OID_FONDO, "#FFFFFF"));
}

function oidEstiloC(code) {
  var cs = oidCeldas(code), s = '<rect width="180" height="180" fill="' + OID_FONDO + '"/>', i;
  for (i = 0; i <= 7; i++) s += '<path d="M' + (20 + i * 20) + " 20V160M20 " + (20 + i * 20) + 'H160" stroke="' + OID_TINTA + '" stroke-opacity=".2" stroke-width=".6"/>';
  "ABCDEFG".split("").forEach(function (l, k) { s += oidTexto(27 + k * 20, 15, l); });
  for (i = 0; i < 7; i++) s += oidTexto(10.5, 33 + i * 20, String(i + 1));
  oidRecorre(cs, function (x, y, r, c, on) {
    if (on) {
      s += '<rect x="' + (x + 3) + '" y="' + (y + 3) + '" width="14" height="14" fill="' + OID_TINTA + '"/>';
      if (r === 0 && c === 0) s += '<rect x="' + (x + 8) + '" y="' + (y + 8) + '" width="4" height="4" fill="' + OID_FONDO + '"/>';
    } else if (r === 6 && c === 6) s += '<path d="M' + (x + 3) + " " + (y + 10) + "h14M" + (x + 10) + " " + (y + 3) + 'v14" stroke="' + OID_TINTA + '" stroke-width="1"/>';
  });
  [[6, 6, 1, 1], [174, 6, -1, 1], [6, 174, 1, -1], [174, 174, -1, -1]].forEach(function (m) {
    s += '<path d="M' + m[0] + " " + (m[1] + 9 * m[3]) + "V" + m[1] + "H" + (m[0] + 9 * m[2]) + '" fill="none" stroke="' + OID_TINTA + '" stroke-opacity=".9" stroke-width="2"/>';
  });
  return oidSvg("0 0 180 180", s + oidTexto(20, 169, "ID " + String(code).replace(/\B(?=(\d{3})+(?!\d))/g, " ") + "  \u25B8  OK"));
}

function oidEstiloD(code) {
  var cs = oidCeldas(code), s = '<polygon points="' + OID_SILUETA + '" fill="' + OID_FONDO + '"/>' +
    '<polygon points="10,10 160,10 170,20 170,170 20,170 10,160" fill="' + OID_TINTA + '"/>';
  for (var r = 0; r < OID_G; r++) {                       // celdas contiguas de una fila: una sola barra
    var c = 0;
    while (c < OID_G) {
      if (!cs[r * OID_G + c]) { c++; continue; }
      var e = c; while (e < OID_G && cs[r * OID_G + e]) e++;
      var x = (c + 1) * 20, y = (r + 1) * 20;
      s += '<rect x="' + (x + 1) + '" y="' + (y + 3) + '" width="' + ((e - c) * 20 - 2) + '" height="14" fill="' + OID_FONDO + '"/>';
      if (r === 0 && c === 0) s += '<rect x="' + (x + 6) + '" y="' + (y + 7) + '" width="6" height="6" fill="' + OID_TINTA + '"/>';
      c = e;
    }
  }
  return oidSvg("0 0 180 180", s);
}

function oidPunto(r, a) { var t = (a - 90) * Math.PI / 180; return [90 + r * Math.cos(t), 90 + r * Math.sin(t)]; }
function oidSector(r, w, a0, a1) {
  var f = function (p) { return p[0].toFixed(2) + " " + p[1].toFixed(2); }, ro = r + w / 2, ri = r - w / 2;
  return "M" + f(oidPunto(ro, a0)) + "A" + ro + " " + ro + " 0 0 1 " + f(oidPunto(ro, a1)) + "L" + f(oidPunto(ri, a1)) + "A" + ri + " " + ri + " 0 0 0 " + f(oidPunto(ri, a0)) + "Z";
}
function oidEstiloE(code) {
  var bits = oidBitsDatos(code), k = 0, s = '<circle cx="90" cy="90" r="88" fill="' + OID_FONDO + '"/>' +
    '<circle cx="90" cy="90" r="80" fill="none" stroke="url(#oidhz)" stroke-width="5"/>';
  OID_ANILLOS.forEach(function (a) {
    for (var i = 0; i < a[2]; i++, k++) {
      var a0 = i * 360 / a[2] + 3, a1 = (i + 1) * 360 / a[2] - 3;
      s += bits[k] ? '<path d="' + oidSector(a[0], a[1], a0, a1) + '" fill="' + OID_TINTA + '"/>'
                   : '<path d="' + oidSector(a[0], a[1], a0, a1) + '" fill="none" stroke="' + OID_TINTA + '" stroke-opacity=".22" stroke-width=".8"/>';
    }
  });
  s += '<path d="M90 3L96 15H84Z" fill="' + OID_TINTA + '"/><circle cx="90" cy="90" r="14" fill="none" stroke="' + OID_TINTA + '" stroke-width="2.4"/>' +
    oidTexto(90.3, 90, "OID", 'text-anchor="middle" dominant-baseline="central" font-weight="700" fill="' + OID_TINTA + '" font-size="9.5" letter-spacing=".6"');
  return oidSvg("0 0 180 180", s, oidRayas("oidhz", 5, OID_TINTA, OID_FONDO));
}

function oidEstiloF(code) {
  var cs = oidCeldas(code), s = '<polygon points="' + OID_SILUETA + '" fill="' + OID_FONDO + '"/>';
  oidRecorre(cs, function (x, y, r, c, on) {
    var cx = x + 10, cy = y + 10;
    if (oidEsq(r, c)) {
      if (on) s += '<rect x="' + (cx - 8) + '" y="' + (cy - 8) + '" width="16" height="16" fill="' + OID_TINTA + '"/><rect x="' + (cx - 3) + '" y="' + (cy - 3) + '" width="6" height="6" fill="' + OID_FONDO + '"/>';
      else s += '<rect x="' + (cx - 7) + '" y="' + (cy - 7) + '" width="14" height="14" fill="none" stroke="' + OID_TINTA + '" stroke-width="1.2"/>';
    } else if (on) s += '<path d="M' + (cx - 8) + " " + cy + "H" + (cx + 8) + "M" + cx + " " + (cy - 8) + "V" + (cy + 8) + '" stroke="' + OID_TINTA + '" stroke-width="5.5"/>';
    else s += '<circle cx="' + cx + '" cy="' + cy + '" r="1.3" fill="' + OID_TINTA + '" opacity=".35"/>';
  });
  return oidSvg("0 0 180 180", s + oidTexto(20, 14, "OID \u253C REV.02"));
}

var OID_GENERADORES = { A: oidEstiloA, B: oidEstiloB, C: oidEstiloC, D: oidEstiloD, E: oidEstiloE, F: oidEstiloF };

function generarOidSvg(code, estilo) {
  var g = OID_GENERADORES[estilo || "A"];
  if (!g) throw new Error("estilo desconocido");
  return g(code);
}
function oidColor(tinta, gris) { OID_TINTA = tinta; OID_GRIS = gris || "#8A8A8A"; }    // tema de color: solo cambia el tono de la tinta; el dibujo y los datos son los mismos
if (typeof module !== "undefined") module.exports = { oidColor: oidColor, generarOidSvg: generarOidSvg, oidCeldas: oidCeldas, oidCrc16: oidCrc16, oidBitsDatos: oidBitsDatos, OID_ESTILOS: OID_ESTILOS };
