"""Límites de cada estilo: tamaño mínimo, inclinación y desenfoque máximos. Uso: python limites_estilos.py <carpeta con m_X.png de test_estilos>"""
import os, random, sys
import cv2, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
import oid_detector as D
from degradar import camara
OUT = sys.argv[1]
random.seed(3); np.random.seed(3)
muestra = [0, 33554431, 1234567, 8388608, 21845, 5592405, 777, 31415926, 2718281, 4096, 16777215, 99999]
base = dict(lado=140, tilt=0, blur=1.0, ruido=4, brillo=0, contraste=1.0, brillo_local=0, moire=0)
barridos = {"lado px": ("lado", [30, 40, 50, 60, 75]), "tilt": ("tilt", [80, 100, 120, 140]), "blur": ("blur", [2.5, 3, 3.5, 4]),
            "ruido": ("ruido", [15, 25, 35])}
for e in "ABCDEF":
    img = cv2.imread(os.path.join(OUT, f"m_{e}.png"))
    linea = f"{e}: "
    for nom, (k, vals) in barridos.items():
        celdas = []
        for v in vals:
            ok = tot = 0
            for i, c in enumerate(muestra):
                x, y = (i % 4) * 330, (i // 4) * 330
                rec = img[y:y + 360, x:x + 360].copy()
                for _ in range(4):
                    im = camara(rec, giro=random.uniform(0, 360), **dict(base, **{k: v}))
                    ok += D.detectar(im) == c; tot += 1
            celdas.append(f"{v}:{100 * ok // tot}%")
        linea += f"| {nom} " + " ".join(celdas) + " "
    print(linea, flush=True)
