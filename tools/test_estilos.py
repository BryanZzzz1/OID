"""Pruebas de los 6 estilos del marcador OID. Uso: python test_estilos.py <carpeta_salida> [estilos] [--guardar N]
Renderiza cada estilo con el navegador, lo degrada como una cámara y comprueba que el detector lee el código correcto."""
import os, random, subprocess, sys
import cv2, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import oid_detector as D
from degradar import camara

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TINTA = sys.argv[sys.argv.index("--tinta") + 1] if "--tinta" in sys.argv else None   # color de la tinta del tema (#RRGGBB)
GRIS = sys.argv[sys.argv.index("--gris") + 1] if "--gris" in sys.argv else None     # color de los microtextos (paletas con blanco principal)
args = [a for a in sys.argv[1:] if not a.startswith("--") and a not in (TINTA, GRIS)]
OUT = args[0]; ESTILOS = args[1] if len(args) > 1 else "ABCDEF"
INVERTIR = "--invertir" in sys.argv      # tema claro: toda la imagen con los colores invertidos
GUARDAR = int(sys.argv[sys.argv.index("--guardar") + 1]) if "--guardar" in sys.argv else 0
os.makedirs(OUT, exist_ok=True)
random.seed(7); np.random.seed(7)
muestra = [0, 33554431, 1234567, 8388608, 21845, 5592405, 777, 31415926, 2718281, 4096, 16777215, 99999]
edge = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))

def render(estilo):
    html = ["<body style='margin:0;background:#fff'>"]
    for i, c in enumerate(muestra):
        svg = subprocess.run(["node", "-e", f"const o=require('./public/oid.js'); {'o.oidColor(' + repr(TINTA or '#F4F4F1') + ',' + repr(GRIS) + ');' if (TINTA or GRIS) else ''} console.log(o.generarOidSvg({c},'{estilo}'))"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8").stdout
        x, y = (i % 4) * 330 + 15, (i // 4) * 330 + 15
        html.append(f"<div style='position:absolute;left:{x}px;top:{y}px;width:300px;height:300px;background:#fff;padding:30px;box-sizing:border-box'>{svg}</div>")
    h = os.path.join(OUT, f"m_{estilo}.html"); open(h, "w", encoding="utf-8").write("".join(html))
    png = os.path.join(OUT, f"m_{estilo}.png")
    subprocess.run([edge, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", f"--user-data-dir={OUT}/prof",
                    "--window-size=1340,1000", f"--screenshot={png}", "file:///" + h.replace("\\", "/")], capture_output=True)
    return cv2.imread(png)

base = dict(lado=140, tilt=0, blur=1.0, ruido=4, brillo=0, contraste=1.0, brillo_local=0, moire=0)
casos = {"limpio": dict(base, lado=240, blur=0, ruido=0), "p90": dict(base, lado=90, blur=.8), "p60": dict(base, lado=60, blur=.8),
         "incl": dict(base, tilt=60, blur=.8), "blur2": dict(base, blur=2.0), "oscuro": dict(base, contraste=.5, brillo=-30, ruido=8),
         "moire": dict(base, moire=.5), "reflejo": dict(base, brillo_local=140),
         "dificil": dict(lado=100, tilt=40, blur=1.4, ruido=8, brillo=-15, contraste=.7, brillo_local=80, moire=.3)}
print(f"{'estilo':8s}{'captura':>9s}" + "".join(f"{n:>9s}" for n in casos))
for e in ESTILOS:
    img = render(e)
    if INVERTIR: img = 255 - img
    cap = D.detectar_todos(img)
    fila = [f"{len(set(cap) & set(muestra))}/12"]
    for nombre, p in casos.items():
        ok = tot = 0
        for i, c in enumerate(muestra):
            x, y = (i % 4) * 330, (i // 4) * 330
            rec = img[y:y + 360, x:x + 360].copy()
            for n in range(6):
                im = camara(rec, giro=random.uniform(0, 360), **p)
                ok += D.detectar(im) == c; tot += 1
                if n < GUARDAR:
                    cv2.imwrite(os.path.join(OUT, f"c{c}_{e}{nombre}_{n}.png"), im)
        fila.append(f"{100 * ok // tot}%")
    print(f"{e:8s}{fila[0]:>9s}" + "".join(f"{f:>9s}" for f in fila[1:]), flush=True)
fp = 0
for _ in range(300):
    im = np.random.randint(0, 256, (400, 400, 3), np.uint8)
    for _ in range(6):
        x, y, w, h = np.random.randint(10, 250, 2).tolist() + np.random.randint(40, 140, 2).tolist()
        cv2.rectangle(im, (x, y), (x + w, y + h), tuple(np.random.randint(0, 256, 3).tolist()), -1)
    fp += len(D.detectar_todos(im))
print(f"Falsos positivos en 300 imágenes de ruido: {fp}")
