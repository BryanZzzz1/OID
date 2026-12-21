"""Pruebas del marcador OID v2. Uso: python test_oid.py <carpeta_salida>"""
import json, os, random, subprocess, sys
import cv2, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import oid_detector as D

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
random.seed(7); np.random.seed(7)

# 1) El generador JS y el codificador Python (independientes) deben dar la misma rejilla
codes = [0, 1, 255, 256, 33554431, 33554430, 16777216] + random.sample(range(33554432), 300)
js = subprocess.run(["node", "-e", "const o=require('./public/oid.js');console.log(JSON.stringify(%s.map(c=>o.oidCeldas(c))))" % json.dumps(codes)],
                    cwd=ROOT, capture_output=True, text=True, check=True).stdout
mal = sum(1 for c, cel in zip(codes, json.loads(js)) if D.codificar(c).ravel().tolist() != cel)
print(f"[1] JS vs Python: {len(codes)} códigos, {mal} diferencias")
# ida y vuelta a nivel de bits, con rotaciones
fallos = sum(1 for c in codes for k in range(4) if D.decodificar_rejilla(np.rot90(D.codificar(c), k)) != c)
print(f"[2] Rejilla -> código con 4 rotaciones: {len(codes)*4} casos, {fallos} fallos")

# 2) Marcadores reales (SVG de la web) renderizados en un navegador
muestra = [0, 33554431, 1234567, 8388608, 21845, 5592405, 777, 31415926, 2718281, 4096, 16777215, 99999]
html = ["<body style='margin:0;background:#fff'>"]
for i, c in enumerate(muestra):
    svg = subprocess.run(["node", "-e", f"console.log(require('./public/oid.js').generarOidSvg({c}))"], cwd=ROOT, capture_output=True, text=True).stdout
    x, y = (i % 4) * 330 + 15, (i // 4) * 330 + 15
    html.append(f"<div style='position:absolute;left:{x}px;top:{y}px;width:300px;height:300px;background:#fff;padding:30px;box-sizing:border-box'>{svg}</div>")
open(os.path.join(OUT, "m.html"), "w").write("".join(html))
edge = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))
png = os.path.join(OUT, "m.png")
subprocess.run([edge, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", f"--user-data-dir={OUT}/prof",
                "--window-size=1340,1000", f"--screenshot={png}", "file:///" + os.path.join(OUT, "m.html").replace("\\", "/")], capture_output=True)
img = cv2.imread(png)
hallados = D.detectar_todos(img)
print(f"[3] Captura real del SVG: esperados {len(muestra)}, leídos bien {len(set(hallados) & set(muestra))}, extra/falsos {len(set(hallados) - set(muestra))}")

# 3) Degradaciones tipo cámara sobre cada marcador
def recorte(i):
    x, y = (i % 4) * 330, (i // 4) * 330
    return img[y:y + 360, x:x + 360].copy()

def camara(base, lado, giro, tilt, blur, ruido, brillo, contraste, brillo_local, moire):
    s = lado / 240.0
    h, w = base.shape[:2]
    c = cv2.resize(base, None, fx=s, fy=s, interpolation=cv2.INTER_AREA)
    H, W = c.shape[:2]
    canvas = np.full((int(H * 2.2), int(W * 2.2), 3), 215, np.uint8)             # fondo gris claro (pared / mesa)
    ox, oy = (canvas.shape[1] - W) // 2, (canvas.shape[0] - H) // 2
    canvas[oy:oy + H, ox:ox + W] = c
    M = cv2.getRotationMatrix2D((canvas.shape[1] / 2, canvas.shape[0] / 2), giro, 1)
    canvas = cv2.warpAffine(canvas, M, canvas.shape[1::-1], borderValue=(215, 215, 215))
    ch, cw = canvas.shape[:2]
    d = tilt / 100.0 * cw * 0.25                                                  # inclinación (perspectiva)
    src = np.float32([[0, 0], [cw, 0], [cw, ch], [0, ch]])
    dst = np.float32([[d, d * 0.6], [cw - d, 0], [cw - d * 0.4, ch - d], [0, ch]])
    canvas = cv2.warpPerspective(canvas, cv2.getPerspectiveTransform(src, dst), (cw, ch), borderValue=(215, 215, 215))
    f = canvas.astype(np.float32) * contraste + brillo
    if brillo_local:                                                              # reflejo/brillo en un lado
        gx = np.linspace(0, 1, cw)[None, :, None]
        f += brillo_local * np.exp(-((gx - 0.7) ** 2) / 0.02)
    if moire:                                                                     # rayas finas, tipo moiré de pantalla
        yy = np.arange(ch)[:, None, None]
        f *= 1 - moire * 0.5 * (1 + np.sin(yy * 1.9))
    f = cv2.GaussianBlur(f, (0, 0), blur) if blur else f
    f += np.random.normal(0, ruido, f.shape)
    return np.clip(f, 0, 255).astype(np.uint8)

casos = {
    "limpio, 0-360°":              dict(lado=240, tilt=0,  blur=0,   ruido=0,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0),
    "pequeño (90 px)":             dict(lado=90,  tilt=0,  blur=0.8, ruido=4,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0),
    "muy pequeño (60 px)":         dict(lado=60,  tilt=0,  blur=0.8, ruido=4,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0),
    "inclinado ~30°":              dict(lado=140, tilt=60, blur=0.8, ruido=4,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0),
    "desenfocado (blur 2)":        dict(lado=140, tilt=0,  blur=2.0, ruido=4,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0),
    "poca luz / bajo contraste":   dict(lado=140, tilt=0,  blur=1.0, ruido=8,  brillo=-30, contraste=0.5, brillo_local=0,  moire=0),
    "reflejo en pantalla":         dict(lado=140, tilt=0,  blur=1.0, ruido=4,  brillo=0,   contraste=1.0, brillo_local=140, moire=0),
    "moiré":                       dict(lado=140, tilt=0,  blur=1.0, ruido=4,  brillo=0,   contraste=1.0, brillo_local=0,  moire=0.5),
    "todo junto (difícil)":        dict(lado=100, tilt=40, blur=1.4, ruido=8,  brillo=-15, contraste=0.7, brillo_local=80,  moire=0.3),
}
print("[4] Degradaciones (cada caso: 12 marcadores x 6 giros al azar = 72 intentos)")
for nombre, p in casos.items():
    ok = tot = 0
    for i, c in enumerate(muestra):
        for _ in range(6):
            im = camara(recorte(i), giro=random.uniform(0, 360), **p)
            ok += D.detectar(im) == c; tot += 1
    print(f"    {nombre:28s} {ok:3d}/{tot}  ({100*ok/tot:.0f}%)")

# 4) Falsos positivos: imágenes sin marcador
fp = 0
for _ in range(300):
    im = np.random.randint(0, 256, (400, 400, 3), np.uint8)
    for _ in range(6):
        x, y, w, h = np.random.randint(10, 250, 2).tolist() + np.random.randint(40, 140, 2).tolist()
        cv2.rectangle(im, (x, y), (x + w, y + h), tuple(np.random.randint(0, 256, 3).tolist()), -1)
    fp += len(D.detectar_todos(im))
print(f"[5] Falsos positivos en 300 imágenes de ruido con rectángulos: {fp}")
