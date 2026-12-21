"""Detector de referencia del marcador musical OID "Surco" (prototipo). Especificación: public/oid-musica.js"""
import base64, math, zlib
import cv2
import numpy as np
import oid_detector as D

TIPO, TIPO_ENLACE, N, A0, PASO, L, GROSOR, LARGO = 10, 11, 92, 29.0, 11.5, 14.0, 8.0, 10.0
VENT = 9                                           # vecinas a cada lado para el umbral local
RC, NC = 2, 360                                    # píxeles por unidad y lado de la imagen normalizada


def id_a_bytes(vid):
    bits = "".join(format("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".index(c), "06b") for c in vid)
    return bytes(int(bits[i * 8:i * 8 + 8], 2) for i in range(8))


def bytes_a_id(b):
    bits = "".join(format(x, "08b") for x in b) + "00"
    abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    return "".join(abc[int(bits[i * 6:i * 6 + 6], 2)] for i in range(11))


def codificar(vid, tipo=TIPO):
    """Independiente de oid-musica.js: los 92 bits."""
    b = id_a_bytes(vid)
    crc = zlib.crc32(bytes([tipo]) + b)
    return format(tipo, "04b") + "".join(format(x, "08b") for x in b) + format(crc & 0xFFFFFF, "024b")


def decodificar_bits(bits):
    """Devuelve (tipo, id) o None. tipo 10 = canción, 11 = código de enlace."""
    if len(bits) != N or int(bits[:4], 2) not in (TIPO, TIPO_ENLACE):
        return None
    tipo = int(bits[:4], 2)
    b = bytes(int(bits[4 + i * 8:12 + i * 8], 2) for i in range(8))
    return (tipo, bytes_a_id(b)) if (zlib.crc32(bytes([tipo]) + b) & 0xFFFFFF) == int(bits[68:], 2) else None


def _slots():
    b = PASO / (2 * math.pi); phi = 0.0; A, R = [], []
    for _ in range(N):
        r = A0 + b * phi; d = L / math.sqrt(r * r + b * b); c = phi + d / 2
        A.append(c); R.append(A0 + b * c); phi += d
    return np.array(A), np.array(R)


_A, _R = _slots()
_DS = np.linspace(-2.8, 2.8, 5)                       # a lo largo de la rayita (unidades)
_DR = np.array([-0.22, 0, 0.22]) * GROSOR             # de lado


def _tabla(theta):
    """theta: (360,) radianes de giro. Devuelve índices y, x con forma (360, N, 15)."""
    a = _A[None, :, None, None] + theta[:, None, None, None] + (_DS[None, None, :, None] / _R[None, :, None, None])
    r = _R[None, :, None, None] + _DR[None, None, None, :]
    a, r = np.broadcast_arrays(a, r)
    x = np.rint(NC / 2 + RC * r * np.sin(a)).astype(int).clip(0, NC - 1)
    y = np.rint(NC / 2 - RC * r * np.cos(a)).astype(int).clip(0, NC - 1)
    return y.reshape(len(theta), N, -1), x.reshape(len(theta), N, -1)


_YY, _XX = _tabla(np.radians(np.arange(360.0)))


def _leer(gray, centro, ejes, ang):
    cx, cy = centro
    ca, sa = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    k1, k2 = 87.5 * RC / (ejes[0] / 2), 87.5 * RC / (ejes[1] / 2)
    M = np.float64([[k1 * ca, k1 * sa, 0], [-k2 * sa, k2 * ca, 0]])
    M[:, 2] = NC / 2 - M[:, :2] @ np.float64([cx, cy])
    w = cv2.warpAffine(gray, M, (NC, NC), flags=cv2.INTER_AREA).astype(np.float32)
    v = w[_YY, _XX].mean(2)                                   # (360, N)
    # Variante 1: un umbral para todo el marcador (2-medias por giro). Variante 2: umbral local por tramos de la espiral
    # (reflejos y degradados de luz cambian despacio a lo largo de la espiral, así que cada rayita se compara con sus vecinas).
    lo, hi = v.min(1), v.max(1)
    for _ in range(6):
        t = ((lo + hi) / 2)[:, None]
        m = v > t
        lo = np.where((~m).any(1), (v * ~m).sum(1) / np.maximum((~m).sum(1), 1), lo)
        hi = np.where(m.any(1), (v * m).sum(1) / np.maximum(m.sum(1), 1), hi)
    glob = v > ((lo + hi) / 2)[:, None]
    ok_glob = (hi - lo) >= 35
    idx = np.arange(N)[:, None] + np.arange(-VENT, VENT + 1)[None, :]
    ven = v[:, np.clip(idx, 0, N - 1)]                          # (360, N, 2*VENT+1)
    p_lo, p_hi = np.percentile(ven, 10, axis=2), np.percentile(ven, 90, axis=2)
    local = v > (p_lo + p_hi) / 2
    ok_loc = ((p_hi - p_lo) >= 30).all(1)
    for th in range(360):
        for bits_arr, ok in ((glob[th], ok_glob[th]), (local[th], ok_loc[th])):
            if not ok:
                continue
            r = decodificar_bits("".join("1" if x else "0" for x in bits_arr))
            if r:
                return r
    return None


def detectar_todos(img):
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY) if img.ndim == 3 else img
    h, w = gray.shape
    g = cv2.GaussianBlur(gray, (3, 3), 0)
    bs = max(15, (min(h, w) // 16) | 1)
    cands = [cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY_INV, bs, 7),
             cv2.threshold(g, 0, 255, cv2.THRESH_BINARY_INV | cv2.THRESH_OTSU)[1]]
    hallados = []
    for th in cands:
        cs, _ = cv2.findContours(th, cv2.RETR_LIST, cv2.CHAIN_APPROX_NONE)
        for c in cs:
            if cv2.contourArea(c) < 0.0015 * h * w:
                continue
            e = D._es_circulo(c)
            if e is None:
                continue
            r = _leer(g, *e)
            if r and r not in hallados:
                hallados.append(r)
    return hallados


def detectar(img):
    r = detectar_todos(img)
    return r[0] if r else None
