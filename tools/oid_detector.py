"""Detector de referencia del marcador OID v2 (mismo algoritmo que debe portarse a Kotlin/Swift).
Especificación: ver public/oid.js"""
import cv2
import numpy as np

VERSION, G, S = 2, 7, 24          # S = píxeles por celda tras corregir la perspectiva
T = G + 2
N = T * S
ESQ = {(0, 0), (0, G - 1), (G - 1, 0), (G - 1, G - 1)}


def crc16(data):
    crc = 0xFFFF
    for b in data:
        crc ^= b << 8
        for _ in range(8):
            crc = ((crc << 1) ^ 0x1021) & 0xFFFF if crc & 0x8000 else (crc << 1) & 0xFFFF
    return crc


def codificar(code):
    """Independiente de oid.js: devuelve la rejilla 7x7 (0/1)."""
    payload = (VERSION << 25) | code
    bits = format(payload, "029b") + format(crc16(payload.to_bytes(4, "big")), "016b")
    m, k = np.zeros((G, G), np.uint8), 0
    for r in range(G):
        for c in range(G):
            if (r, c) in ESQ:
                m[r, c] = 0 if (r, c) == (G - 1, G - 1) else 1
            else:
                m[r, c] = int(bits[k]); k += 1
    return m


def decodificar_rejilla(m):
    for _ in range(4):                       # prueba las 4 rotaciones
        if m[0, 0] and m[0, G - 1] and m[G - 1, 0] and not m[G - 1, G - 1]:
            bits = "".join(str(int(m[r, c])) for r in range(G) for c in range(G) if (r, c) not in ESQ)
            val, crc = int(bits[:29], 2), int(bits[29:], 2)
            if val >> 25 == VERSION and crc16(val.to_bytes(4, "big")) == crc:
                return val & (2 ** 25 - 1)
        m = np.rot90(m)
    return None


def _niveles(w):
    """Nivel de negro (marco) y de blanco (hueco) junto a cada celda, en los 4 lados. Absorbe reflejos y degradados de luz."""
    R = S // 2
    n = {k: np.zeros((2, G)) for k in "tblr"}          # [negro, blanco] por cada celda a lo largo del lado
    for k in range(G):
        a, e = (k + 1) * S + 2, (k + 2) * S - 2
        n["t"][:, k] = w[3:R - 3, a:e].mean(), w[R + 2:S - 2, a:e].mean()
        n["b"][:, k] = w[N - R + 3:N - 3, a:e].mean(), w[N - S + 2:N - R - 2, a:e].mean()
        n["l"][:, k] = w[a:e, 3:R - 3].mean(), w[a:e, R + 2:S - 2].mean()
        n["r"][:, k] = w[a:e, N - R + 3:N - 3].mean(), w[a:e, N - S + 2:N - R - 2].mean()
    return n


def _leer(gray, quad):
    c = quad.reshape(4, 2).astype(np.float32)
    ctr = c.mean(0)
    c = c[np.argsort(np.arctan2(c[:, 1] - ctr[1], c[:, 0] - ctr[0]))]   # orden cíclico consistente (sin espejo)
    dst = np.float32([[0, 0], [N, 0], [N, N], [0, N]])
    w = cv2.warpPerspective(gray, cv2.getPerspectiveTransform(c, dst), (N, N), flags=cv2.INTER_AREA).astype(np.float32)
    n = _niveles(w)
    # Cada lado debe mostrar marco oscuro + hueco claro con contraste suficiente
    for k in "tblr":
        if ((n[k][1] - n[k][0]) > 15).mean() < 0.85 or (n[k][1] - n[k][0]).mean() < 30:
            return None
    m = np.zeros((G, G), np.uint8)
    q = S // 4
    for r in range(G):
        for cc in range(G):
            cy, cx = (r + 1) * S + S / 2, (cc + 1) * S + S / 2
            pesos = {"t": 1 / cy ** 2, "b": 1 / (N - cy) ** 2, "l": 1 / cx ** 2, "r": 1 / (N - cx) ** 2}
            idx = {"t": cc, "b": cc, "l": r, "r": r}
            tot = sum(pesos.values())
            negro = sum(pesos[k] * n[k][0, idx[k]] for k in "tblr") / tot
            blanco = sum(pesos[k] * n[k][1, idx[k]] for k in "tblr") / tot
            y0, x0 = (r + 1) * S + q, (cc + 1) * S + q
            m[r, cc] = 1 if w[y0:y0 + 2 * q, x0:x0 + 2 * q].mean() < (negro + blanco) / 2 else 0
    return decodificar_rejilla(m)


def detectar_todos(img):
    """Devuelve la lista de códigos encontrados en la imagen (BGR o gris)."""
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY) if img.ndim == 3 else img
    h, w = gray.shape
    g = cv2.GaussianBlur(gray, (3, 3), 0)
    bs = max(15, (min(h, w) // 16) | 1)
    cands = [cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY_INV, bs, 7),
             cv2.threshold(g, 0, 255, cv2.THRESH_BINARY_INV | cv2.THRESH_OTSU)[1]]
    hallados = []
    for th in cands:
        cs, _ = cv2.findContours(th, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)   # LIST: el marcador puede estar dentro de otra forma
        for c in cs:
            if cv2.contourArea(c) < 0.0015 * h * w:
                continue
            ap = cv2.approxPolyDP(c, 0.03 * cv2.arcLength(c, True), True)
            if len(ap) != 4 or not cv2.isContourConvex(ap):
                continue
            r = cv2.minAreaRect(ap)
            if min(r[1]) == 0 or max(r[1]) / min(r[1]) > 1.6:
                continue
            code = _leer(g, ap)
            if code is not None and code not in hallados:
                hallados.append(code)
    return hallados


def detectar(img):
    r = detectar_todos(img)
    return r[0] if r else None
