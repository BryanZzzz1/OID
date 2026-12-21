// Temas de color de OID: solo cambian el tono (acento) de la web y de los marcadores, nunca el diseño ni los datos.
// ex: estilos de marcador que se excluyen con ese color porque, con poca luz, la detección bajaba del 95 % (ver README).
// Cada acento es lo bastante claro sobre negro para que la cámara siga leyendo el marcador (se comprobó con la detección).
var OID_TEMAS = [
  { id: "blanco",  nombre: "Blanco",  ac: "#F4F4F1", rgb: "255,255,255" },
  { id: "rosa",    nombre: "Rosa",    ac: "#FF6FB5", rgb: "255,111,181", ex: "BF" },
  { id: "rojo",    nombre: "Rojo",    ac: "#FF7A70", rgb: "255,122,112", ex: "BF" },
  { id: "purpura", nombre: "Púrpura", ac: "#C9A0FF", rgb: "201,160,255", ex: "B" },
  { id: "limon",   nombre: "Limón",   ac: "#D8FF3D", rgb: "216,255,61" },
  { id: "cian",    nombre: "Cian",    ac: "#5CEBFF", rgb: "92,235,255" },
  { id: "naranja", nombre: "Naranja", ac: "#FFA94D", rgb: "255,169,77", ex: "B" },
  // Paletas con el blanco como principal: la tinta, los textos y los botones siguen en blanco y el color solo acentúa líneas, etiquetas, rayas y microtextos
  { id: "b-rosa", nombre: "Blanco y rosa", ac: "#F4F4F1", rgb: "255,255,255", sec: "#FF6FB5", secRgb: "255,111,181" },
  { id: "b-rojo", nombre: "Blanco y rojo", ac: "#F4F4F1", rgb: "255,255,255", sec: "#FF7A70", secRgb: "255,122,112" },
  { id: "b-purpura", nombre: "Blanco y púrpura", ac: "#F4F4F1", rgb: "255,255,255", sec: "#C9A0FF", secRgb: "201,160,255" },
  { id: "b-limon", nombre: "Blanco y limón", ac: "#F4F4F1", rgb: "255,255,255", sec: "#D8FF3D", secRgb: "216,255,61" },
  { id: "b-cian", nombre: "Blanco y cian", ac: "#F4F4F1", rgb: "255,255,255", sec: "#5CEBFF", secRgb: "92,235,255" },
  { id: "b-naranja", nombre: "Blanco y naranja", ac: "#F4F4F1", rgb: "255,255,255", sec: "#FFA94D", secRgb: "255,169,77" }
  ,
  // Temas claros: toda la página con los colores invertidos (fondo blanco, letras negras). En los claros con color, el color brillante (el mismo del marcador)
  // va en los rellenos (botones, franjas, líneas) y las letras siguen negras: "sec" y "fill" son su inverso porque la página se invierte entera.
  // El marcador no se invierte: mk es el color de su tinta (el mismo de los temas oscuros, ya probado con la detección).
  { id: "claro", nombre: "Claro", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#0B0B0E" },
  { id: "c-rosa", nombre: "Claro rosa", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#FF6FB5", mk: "#FF6FB5", sec: "#00904A", secRgb: "0,144,74", fill: "#00904A", onFill: "#FFFFFF", ex: "BF" },
  { id: "c-rojo", nombre: "Claro rojo", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#FF7A70", mk: "#FF7A70", sec: "#00858F", secRgb: "0,133,143", fill: "#00858F", onFill: "#FFFFFF", ex: "BF" },
  { id: "c-purpura", nombre: "Claro púrpura", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#C9A0FF", mk: "#C9A0FF", sec: "#365F00", secRgb: "54,95,0", fill: "#365F00", onFill: "#FFFFFF", ex: "B" },
  { id: "c-limon", nombre: "Claro limón", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#D8FF3D", mk: "#D8FF3D", sec: "#2700C2", secRgb: "39,0,194", fill: "#2700C2", onFill: "#FFFFFF" },
  { id: "c-cian", nombre: "Claro cian", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#5CEBFF", mk: "#5CEBFF", sec: "#A31400", secRgb: "163,20,0", fill: "#A31400", onFill: "#FFFFFF" },
  { id: "c-naranja", nombre: "Claro naranja", ac: "#F4F4F1", rgb: "255,255,255", claro: true, deep: "#FFA94D", mk: "#FFA94D", sec: "#0056B2", secRgb: "0,86,178", fill: "#0056B2", onFill: "#FFFFFF", ex: "B" }
];
// Estilos de marcador permitidos con el tema actual
function oidEstilosPermitidos(todos) {
  var id = document.documentElement.getAttribute("data-tema"), ex = "";
  for (var i = 0; i < OID_TEMAS.length; i++) if (OID_TEMAS[i].id === id) ex = OID_TEMAS[i].ex || "";
  return todos.filter(function (e) { return ex.indexOf(e) < 0; });
}
function oidAplicaTema(id) {
  var t = OID_TEMAS[0];
  for (var i = 0; i < OID_TEMAS.length; i++) if (OID_TEMAS[i].id === id) t = OID_TEMAS[i];
  var r = document.documentElement.style;
  r.setProperty("--ac", t.ac); r.setProperty("--ac-rgb", t.rgb);
  r.setProperty("--sec", t.sec || t.ac); r.setProperty("--sec-rgb", t.secRgb || t.rgb);
  r.setProperty("--fill", t.fill || t.ac); r.setProperty("--on-fill", t.onFill || "#000");
  if (t.fill) r.setProperty("--g2", "rgba(" + t.rgb + ",.55)"); else r.removeProperty("--g2");     // etiquetas: con relleno de color siguen siendo neutras y legibles
  var m = document.querySelector('meta[name="theme-color"]'); if (m) m.setAttribute("content", "#000000");
  if (typeof oidColor === "function") oidColor(t.mk || t.ac, t.sec);
  if (t.claro) document.documentElement.setAttribute("data-claro", "1"); else document.documentElement.removeAttribute("data-claro");
  try { localStorage.setItem("oid-tema", t.id); } catch (e) {}
  document.documentElement.setAttribute("data-tema", t.id);
  document.dispatchEvent(new CustomEvent("oid-tema", { detail: t }));
  return t;
}
(function () {
  var guardado = null;
  try { guardado = localStorage.getItem("oid-tema"); } catch (e) {}
  oidAplicaTema(guardado || "blanco");
})();

// Selector de color desplegable: un botón con el tema actual que abre un panel con las paletas agrupadas
function oidMuestra(t) { return t.claro ? "linear-gradient(135deg,#ffffff 50%," + (t.mk || t.deep) + " 50%)" : t.sec ? "linear-gradient(135deg," + t.ac + " 50%," + t.sec + " 50%)" : t.ac; }
function oidMontaTemas(contenedor) {
  var GRUPOS = [["Un color", function (t) { return !t.claro && !t.sec; }], ["Blanco y color", function (t) { return !!t.sec; }], ["Claros", function (t) { return !!t.claro; }]];
  var boton = document.createElement("button"), panel = document.createElement("div");
  boton.type = "button"; boton.className = "tema-boton"; boton.setAttribute("aria-haspopup", "true"); boton.setAttribute("aria-expanded", "false");
  boton.innerHTML = '<i></i><span>Color</span>';
  panel.className = "tema-panel"; panel.hidden = true; panel.setAttribute("role", "group"); panel.setAttribute("aria-label", "Paletas de color");
  var botones = [];
  GRUPOS.forEach(function (g) {
    var h = document.createElement("p"); h.textContent = g[0]; panel.appendChild(h);
    var fila = document.createElement("div"); fila.className = "tema-fila"; panel.appendChild(fila);
    OID_TEMAS.filter(g[1]).forEach(function (t) {
      var b = document.createElement("button");
      b.type = "button"; b.style.background = oidMuestra(t); b.title = t.nombre; b.setAttribute("aria-label", "Color " + t.nombre); b.setAttribute("data-id", t.id);
      b.onclick = function () { oidAplicaTema(t.id); marca(); abre(false); };
      fila.appendChild(b); botones.push(b);
    });
  });
  function marca() {
    var id = document.documentElement.getAttribute("data-tema"), t = OID_TEMAS[0];
    OID_TEMAS.forEach(function (x) { if (x.id === id) t = x; });
    botones.forEach(function (b) { b.className = b.getAttribute("data-id") === id ? "on" : ""; });
    boton.firstChild.style.background = oidMuestra(t); boton.lastChild.textContent = t.nombre;
  }
  function abre(si) { panel.hidden = !si; boton.setAttribute("aria-expanded", si ? "true" : "false"); }
  boton.onclick = function (e) { e.stopPropagation(); abre(panel.hidden); };
  panel.onclick = function (e) { e.stopPropagation(); };
  document.addEventListener("click", function () { abre(false); });
  document.addEventListener("keydown", function (e) { if (e.key === "Escape") abre(false); });
  contenedor.appendChild(boton); contenedor.appendChild(panel); marca();
}
