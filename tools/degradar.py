"""Degradaciones tipo cámara para probar el detector (compartidas por las pruebas)."""
import cv2
import numpy as np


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
