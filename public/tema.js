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
  { id: "naranja", nombre: "Naranja", ac: "#FFA94D", rgb: "255,169,77", ex: "B" }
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
  var m = document.querySelector('meta[name="theme-color"]'); if (m) m.setAttribute("content", "#000000");
  if (typeof oidColor === "function") oidColor(t.ac);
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

// Fila de muestras de color (una por tema) dentro de [contenedor]
function oidMontaTemas(contenedor) {
  function marca() { var id = document.documentElement.getAttribute("data-tema"); for (var i = 0; i < contenedor.children.length; i++) contenedor.children[i].className = contenedor.children[i].getAttribute("data-id") === id ? "on" : ""; }
  OID_TEMAS.forEach(function (t) {
    var b = document.createElement("button");
    b.type = "button"; b.style.background = t.ac; b.title = t.nombre; b.setAttribute("aria-label", "Color " + t.nombre); b.setAttribute("data-id", t.id);
    b.onclick = function () { oidAplicaTema(t.id); marca(); };
    contenedor.appendChild(b);
  });
  marca();
}
