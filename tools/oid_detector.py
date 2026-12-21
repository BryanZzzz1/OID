"""Detector de referencia del marcador OID v2, estilos A-F (mismo algoritmo que debe portarse a Kotlin/Swift).
Especificación: ver public/oid.js"""
import math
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
    # Modo clásico (estilo D): marco oscuro + hueco claro con contraste suficiente en los 4 lados
    clasico = True
    for k in "tblr":
        if ((n[k][1] - n[k][0]) > 15).mean() < 0.85 or (n[k][1] - n[k][0]).mean() < 30:
            clasico = False
    q = S // 4
    negro_c, blanco_c = np.zeros((G, G)), np.zeros((G, G))
    media = np.zeros((G, G))
    for r in range(G):
        for cc in range(G):
            cy, cx = (r + 1) * S + S / 2, (cc + 1) * S + S / 2
            pesos = {"t": 1 / cy ** 2, "b": 1 / (N - cy) ** 2, "l": 1 / cx ** 2, "r": 1 / (N - cx) ** 2}
            idx = {"t": cc, "b": cc, "l": r, "r": r}
            tot = sum(pesos.values())
            negro_c[r, cc] = sum(pesos[k] * n[k][0, idx[k]] for k in "tblr") / tot
            blanco_c[r, cc] = sum(pesos[k] * n[k][1, idx[k]] for k in "tblr") / tot
            y0, x0 = (r + 1) * S + q, (cc + 1) * S + q
            media[r, cc] = w[y0:y0 + 2 * q, x0:x0 + 2 * q].mean()
    if clasico:
        m = (media < (negro_c + blanco_c) / 2).astype(np.uint8)
        cod = decodificar_rejilla(m)
        if cod is not None:
            return cod
    # Modo oscuro (estilos A, B, C y F): la tinta es clara y el fondo, oscuro. Nivel de fondo = marco de cada zona.
    x = media - negro_c
    amp = np.sort([x[0, 0], x[0, G - 1], x[G - 1, 0], x[G - 1, G - 1]])[1:].mean()   # 3 de las 4 esquinas son tinta
    if amp < 30:
        return None
    return decodificar_rejilla((x > amp / 2).astype(np.uint8))


# ---------- Estilo E (sello radial) ----------
RC, NC = 2, 360                                # píxeles por unidad y lado de la imagen normalizada
ANILLOS = [(62, 13, 24), (46, 13, 15), (31, 11, 6)]   # (radio, grosor, segmentos)
HUECO = 3                                      # grados de hueco a cada lado de un segmento
NR, NA = 90, 720                               # radios (1 unidad) y ángulos (0,5°) de la tabla polar


def _polar(w):
    """w: imagen normalizada NCxNC (centro en NC/2). Devuelve tabla [ángulo][radio]; ángulo horario desde arriba."""
    a = np.arange(NA) * 0.5 * math.pi / 180
    rad = (np.arange(NR) + 0.5) * RC
    yy = np.rint(NC / 2 - np.outer(np.cos(a), rad)).astype(int).clip(0, NC - 1)
    xx = np.rint(NC / 2 + np.outer(np.sin(a), rad)).astype(int).clip(0, NC - 1)
    return w[yy, xx]


def _banda(rc, ancho):
    return [i for i in range(NR) if abs(i + 0.5 - rc) <= ancho]


def _leer_sello(gray, centro, ejes, ang):
    cx, cy = centro
    ca, sa = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    k1, k2 = 87.5 * RC / (ejes[0] / 2), 87.5 * RC / (ejes[1] / 2)
    M = np.float64([[k1 * ca, k1 * sa, 0], [-k2 * sa, k2 * ca, 0]])
    M[:, 2] = NC / 2 - M[:, :2] @ np.float64([cx, cy])
    w = cv2.warpAffine(gray, M, (NC, NC), flags=cv2.INTER_AREA).astype(np.float32)
    pol = _polar(w)
    # perfil angular medio de cada anillo y nivel de fondo (huecos entre anillos)
    prof = []
    for rc, an, _ in ANILLOS:
        prof.append(pol[:, _banda(rc, 0.3 * an)].mean(1))
    oscuro = np.mean([pol[:, _banda(rc, ar)].mean() for rc, ar in ((54, .8), (37.9, .7), (21.5, 2.5))])
    cum = [np.concatenate([[0], np.cumsum(np.concatenate([p, p]))]) for p in prof]
    for th in range(360):
        v = []
        for (rc, an, n), cu in zip(ANILLOS, cum):
            ancho = 360 / n
            mitad = 0.3 * (ancho - 2 * HUECO)
            for j in range(n):
                c0 = (th + (j + 0.5) * ancho) % 360
                a0, a1 = int(math.floor((c0 - mitad) * 2)), int(math.ceil((c0 + mitad) * 2))
                a0 %= NA
                a1 = a0 + (a1 - int(math.floor((c0 - mitad) * 2)))
                v.append((cu[a1] - cu[a0]) / (a1 - a0))
        v = np.array(v)
        lo, hi = float(v.min()), float(v.max())
        if hi - lo < 40:
            continue
        for _ in range(6):                     # 2-medias
            t = (lo + hi) / 2
            lo, hi = float(v[v <= t].mean()), float(v[v > t].mean())
        t = (lo + hi) / 2
        if hi - lo < 40 or (np.abs(v - t) < 0.15 * (hi - lo)).sum() > 5 or lo - oscuro > 0.5 * (hi - lo):
            continue
        bits = "".join("1" if x > t else "0" for x in v)
        val, crc = int(bits[:29], 2), int(bits[29:], 2)
        if val >> 25 == VERSION and crc16(val.to_bytes(4, "big")) == crc:
            return val & (2 ** 25 - 1)
    return None


def _cuadrilatero(c):
    """Esquinas del cuadrado oscuro aunque tenga esquinas cortadas: aproximación + 4 rectas ajustadas a los lados (tramo central)."""
    ap = cv2.approxPolyDP(c, 0.03 * cv2.arcLength(c, True), True)
    if len(ap) != 4 or not cv2.isContourConvex(ap):
        return None
    q = ap.reshape(4, 2).astype(np.float64)
    pts = c.reshape(-1, 2).astype(np.float64)
    lado = np.mean([np.hypot(*(q[(i + 1) % 4] - q[i])) for i in range(4)])
    rectas = []
    for i in range(4):
        a, b = q[i], q[(i + 1) % 4]
        d = b - a
        L = np.hypot(*d)
        u = d / L
        rel = pts - a
        t = rel @ u / L
        dist = np.abs(rel[:, 0] * u[1] - rel[:, 1] * u[0])
        sel = pts[(t > 0.2) & (t < 0.8) & (dist < 0.045 * lado)]
        if len(sel) < 8:
            return ap
        for _ in range(2):                       # ajuste y recorte de atípicos
            vx, vy, x0, y0 = cv2.fitLine(sel.astype(np.float32), cv2.DIST_L2, 0, 0.01, 0.01).ravel()
            r = np.abs((sel[:, 0] - x0) * vy - (sel[:, 1] - y0) * vx)
            sel = sel[r <= max(1.5, 2 * r.mean())] if (r <= max(1.5, 2 * r.mean())).sum() >= 8 else sel
        rectas.append((vx, vy, x0, y0))
    out = []
    for i in range(4):
        (ax, ay, px, py), (bx, by, qx, qy) = rectas[i - 1], rectas[i]     # esquina i = lado anterior con lado actual
        det = ax * (-by) - ay * (-bx)
        if abs(det) < 1e-6:
            return ap
        k = ((qx - px) * (-by) - (qy - py) * (-bx)) / det
        out.append([px + k * ax, py + k * ay])
    out = np.float32(out)
    if np.abs(out - q).max() > 0.2 * lado:
        return ap
    return out.reshape(4, 1, 2)


def _es_circulo(c):
    if len(c) < 20:
        return None
    (cx, cy), (a, b), ang = cv2.fitEllipse(c)
    if min(a, b) < 10 or max(a, b) / min(a, b) > 1.8:
        return None
    ca, sa = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    p = c.reshape(-1, 2).astype(np.float64) - [cx, cy]
    u, vv = (p[:, 0] * ca + p[:, 1] * sa) / (a / 2), (-p[:, 0] * sa + p[:, 1] * ca) / (b / 2)
    rr = np.hypot(u, vv)
    if np.abs(rr - 1).mean() > 0.04 or np.abs(rr - 1).max() > 0.15:
        return None
    return (cx, cy), (a, b), ang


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
        cs, _ = cv2.findContours(th, cv2.RETR_LIST, cv2.CHAIN_APPROX_NONE)   # LIST: el marcador puede estar dentro de otra forma
        for c in cs:
            if cv2.contourArea(c) < 0.0015 * h * w:
                continue
            ap = _cuadrilatero(c)
            if ap is not None:
                r = cv2.minAreaRect(ap)
                if min(r[1]) == 0 or max(r[1]) / min(r[1]) > 1.6:
                    continue
                code = _leer(g, ap)
            else:
                e = _es_circulo(c)
                if e is None:
                    continue
                code = _leer_sello(g, *e)
            if code is not None and code not in hallados:
                hallados.append(code)
    return hallados


def detectar(img):
    r = detectar_todos(img)
    return r[0] if r else None
