"""Pruebas del marcador musical "Surco". Uso: python test_surco.py <carpeta_salida> [semilla]"""
import json, os, random, subprocess, sys
import cv2, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import oid_surco as S
from degradar import camara

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
SEMILLA = int(sys.argv[2]) if len(sys.argv) > 2 else 7
random.seed(SEMILLA); np.random.seed(SEMILLA)

ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
def id_al_azar():
    return "".join(random.choice(ABC) for _ in range(10)) + random.choice("AEIMQUYcgkosw048")   # el último carácter solo admite 16 valores

ids = ["dQw4w9WgXcQ", "9bZkp7q19f0", "kJQP7kiw5Fk", "JGwWNGJdvx8"] + [id_al_azar() for _ in range(8)]

# 1) JS y Python (independientes) dan los mismos bits; ida y vuelta de ID
mal = 0
muestras = ids + [id_al_azar() for _ in range(300)]
js = subprocess.run(["node", "-e", "const o=require('./public/oid-musica.js');console.log(JSON.stringify(%s.map(i=>[o.oidMusicaBits(i).join(''),o.oidBytesAId(o.oidIdABytes(i))])))" % json.dumps(muestras)],
                    cwd=ROOT, capture_output=True, text=True, check=True).stdout
for i, (bits, vuelta) in zip(muestras, json.loads(js)):
    mal += (bits != S.codificar(i)) + (vuelta != i) + (S.decodificar_bits(bits) != (10, i))

js11 = subprocess.run(["node", "-e", "const o=require('./public/oid-musica.js');console.log(JSON.stringify(%s.map(i=>o.oidMusicaBits(i,11).join(''))))" % json.dumps(muestras[:60])],
                      cwd=ROOT, capture_output=True, text=True, check=True).stdout
mal += sum((bits != S.codificar(i, 11)) + (S.decodificar_bits(bits) != (11, i)) for i, bits in zip(muestras[:60], json.loads(js11)))
print(f"[1] JS vs Python: {len(muestras)} IDs (tipo canción) + 60 (tipo enlace), {mal} diferencias")

# 2) Marcadores reales (SVG) renderizados en un navegador
html = ["<body style='margin:0;background:#fff'>"]
for i, vid in enumerate(ids):
    svg = subprocess.run(["node", "-e", f"console.log(require('./public/oid-musica.js').oidMusicaSvg('{vid}'))"], cwd=ROOT, capture_output=True, text=True).stdout
    x, y = (i % 4) * 330 + 15, (i // 4) * 330 + 15
    html.append(f"<div style='position:absolute;left:{x}px;top:{y}px;width:300px;height:300px;background:#fff;padding:30px;box-sizing:border-box'>{svg}</div>")
open(os.path.join(OUT, "s.html"), "w", encoding="utf-8").write("".join(html))
edge = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))
png = os.path.join(OUT, "s.png")
subprocess.run([edge, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", f"--user-data-dir={OUT}/prof",
                "--window-size=1340,1000", f"--screenshot={png}", "file:///" + os.path.join(OUT, "s.html").replace("\\", "/")], capture_output=True)
img = cv2.imread(png)
hallados = S.detectar_todos(img)
hallados = [h[1] for h in hallados]
print(f"[2] Captura real del SVG: esperados {len(ids)}, leídos bien {len(set(hallados) & set(ids))}, extra/falsos {len(set(hallados) - set(ids))}")

def recorte(i):
    x, y = (i % 4) * 330, (i // 4) * 330
    return img[y:y + 360, x:x + 360].copy()

def whatsapp(im, calidad, ancho):
    """Reducción + JPEG: lo que pasa cuando una captura se envía por mensajería."""
    h, w = im.shape[:2]
    im = cv2.resize(im, (ancho, int(h * ancho / w)), interpolation=cv2.INTER_AREA)
    return cv2.imdecode(cv2.imencode(".jpg", im, [cv2.IMWRITE_JPEG_QUALITY, calidad])[1], 1)

base = dict(tilt=0, blur=0, ruido=0, brillo=0, contraste=1.0, brillo_local=0, moire=0)
casos = {
    "limpio, 0-360°":            dict(base, lado=240),
    "grande (140 px)":           dict(base, lado=140, blur=0.8, ruido=4),
    "pequeño (90 px)":           dict(base, lado=90, blur=0.8, ruido=4),
    "muy pequeño (60 px)":       dict(base, lado=60, blur=0.8, ruido=4),
    "inclinado ~30°":            dict(base, lado=140, tilt=60, blur=0.8, ruido=4),
    "desenfocado (blur 2)":      dict(base, lado=140, blur=2.0, ruido=4),
    "poca luz / bajo contraste": dict(base, lado=140, blur=1.0, ruido=8, brillo=-30, contraste=0.5),
    "reflejo en pantalla":       dict(base, lado=140, blur=1.0, ruido=4, brillo_local=140),
    "moiré":                     dict(base, lado=140, blur=1.0, ruido=4, moire=0.5),
    "todo junto (difícil)":      dict(base, lado=100, tilt=40, blur=1.4, ruido=8, brillo=-15, contraste=0.7, brillo_local=80, moire=0.3),
}
print("[3] Degradaciones (cada caso: 12 marcadores x 6 giros al azar = 72 intentos)")
resultados = {}
for nombre, p in casos.items():
    ok = tot = 0
    for i, vid in enumerate(ids):
        for _ in range(6):
            im = camara(recorte(i), giro=random.uniform(0, 360), **p)
            ok += S.detectar(im) == (10, vid); tot += 1
    resultados[nombre] = ok / tot
    print(f"    {nombre:28s} {ok:3d}/{tot}  ({100*ok/tot:.0f}%)")

print("[4] Captura enviada por mensajería (reducida + JPEG), marcador a ~200 px")
for calidad, ancho in ((80, 1080), (60, 720), (40, 540), (30, 400)):
    ok = tot = 0
    for i, vid in enumerate(ids):
        for _ in range(6):
            im = camara(recorte(i), giro=random.uniform(0, 360), **dict(base, lado=200, blur=0.6, ruido=2))
            ok += S.detectar(whatsapp(im, calidad, ancho)) == (10, vid); tot += 1
    print(f"    JPEG {calidad} a {ancho} px de ancho: {ok:3d}/{tot}  ({100*ok/tot:.0f}%)")

fp = 0
for _ in range(300):
    im = np.random.randint(0, 256, (400, 400, 3), np.uint8)
    for _ in range(6):
        x, y, w, h = np.random.randint(10, 250, 2).tolist() + np.random.randint(40, 140, 2).tolist()
        cv2.circle(im, (x + w // 2, y + h // 2), w // 2, tuple(np.random.randint(0, 256, 3).tolist()), -1)
    fp += len(S.detectar_todos(im))
print(f"[5] Falsos positivos en 300 imágenes de ruido con círculos: {fp}")
