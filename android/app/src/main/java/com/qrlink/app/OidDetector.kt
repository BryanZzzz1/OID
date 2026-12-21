package com.qrlink.app

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Detector del marcador OID v2 de QR-LINK, estilos A-F.
 * Port de tools/oid_detector.py. Especificación del formato: public/oid.js.
 *  - Estilo D: tinta oscura sobre fondo claro (modo clásico, con niveles de negro/blanco del marco).
 *  - Estilos A, B, C y F: tinta clara sobre fondo oscuro (modo oscuro).
 *  - Estilo E: sello radial; se prueban todos los giros y el CRC valida.
 * No usa clases de Android: solo OpenCV, para poder probarlo también en el PC.
 */
object OidDetector {
    const val VERSION = 2
    private const val G = 7          // rejilla de datos 7x7
    private const val S = 24         // píxeles por celda tras corregir la perspectiva
    private const val T = G + 2      // + anillo
    private const val N = T * S

    private fun esEsquina(r: Int, c: Int) = (r == 0 || r == G - 1) && (c == 0 || c == G - 1)

    fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }

    /** Rotación de 90° de la rejilla 7x7. */
    private fun rotar(m: Array<IntArray>): Array<IntArray> =
        Array(G) { r -> IntArray(G) { c -> m[G - 1 - c][r] } }

    /** Prueba las 4 rotaciones; devuelve el código si el patrón de esquinas, la versión y el CRC cuadran. */
    fun decodificarRejilla(rejilla: Array<IntArray>): Int? {
        var m = rejilla
        repeat(4) {
            if (m[0][0] == 1 && m[0][G - 1] == 1 && m[G - 1][0] == 1 && m[G - 1][G - 1] == 0) {
                val bits = StringBuilder()
                for (r in 0 until G) for (c in 0 until G) if (!esEsquina(r, c)) bits.append(m[r][c])
                val valor = bits.substring(0, 29).toLong(2)
                val crc = bits.substring(29).toInt(2)
                if ((valor shr 25).toInt() == VERSION) {
                    val bytes = ByteArray(4) { i -> ((valor shr (24 - 8 * i)) and 0xFF).toByte() }
                    if (crc16(bytes) == crc) return (valor and ((1L shl 25) - 1)).toInt()
                }
            }
            m = rotar(m)
        }
        return null
    }

    private fun media(w: Mat, r0: Int, r1: Int, c0: Int, c1: Int): Double {
        val sub = w.submat(r0, r1, c0, c1)
        val v = Core.mean(sub).`val`[0]
        sub.release()
        return v
    }

    /**
     * Nivel de negro (marco) y de blanco (hueco) junto a cada celda, en los 4 lados [0=arriba, 1=abajo, 2=izq., 3=der.].
     * Absorbe reflejos y degradados de luz: cada celda se compara con los niveles de su zona, no con un umbral global.
     */
    private fun niveles(w: Mat): Pair<Array<DoubleArray>, Array<DoubleArray>> {
        val r = S / 2
        val negro = Array(4) { DoubleArray(G) }
        val blanco = Array(4) { DoubleArray(G) }
        for (k in 0 until G) {
            val a = (k + 1) * S + 2
            val e = (k + 2) * S - 2
            negro[0][k] = media(w, 3, r - 3, a, e);                 blanco[0][k] = media(w, r + 2, S - 2, a, e)
            negro[1][k] = media(w, N - r + 3, N - 3, a, e);         blanco[1][k] = media(w, N - S + 2, N - r - 2, a, e)
            negro[2][k] = media(w, a, e, 3, r - 3);                 blanco[2][k] = media(w, a, e, r + 2, S - 2)
            negro[3][k] = media(w, a, e, N - r + 3, N - 3);         blanco[3][k] = media(w, a, e, N - S + 2, N - r - 2)
        }
        return Pair(negro, blanco)
    }

    /** Corrige la perspectiva del cuadrilátero y lee la rejilla (modo clásico y, si no encaja, modo oscuro). */
    private fun leer(gray: Mat, pts: Array<Point>): Int? {
        val cx0 = pts.sumOf { it.x } / 4.0
        val cy0 = pts.sumOf { it.y } / 4.0
        val ord = pts.sortedBy { atan2(it.y - cy0, it.x - cx0) }   // orden cíclico consistente (sin espejo)

        val src = MatOfPoint2f(*ord.toTypedArray())
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point(N.toDouble(), 0.0), Point(N.toDouble(), N.toDouble()), Point(0.0, N.toDouble()))
        val h = Imgproc.getPerspectiveTransform(src, dst)
        val w = Mat()
        try {
            Imgproc.warpPerspective(gray, w, h, Size(N.toDouble(), N.toDouble()), Imgproc.INTER_AREA)
            val (negro, blanco) = niveles(w)

            // Modo clásico (estilo D): marco oscuro + hueco claro con contraste suficiente en los 4 lados
            var clasico = true
            for (l in 0 until 4) {
                var buenos = 0
                var suma = 0.0
                for (k in 0 until G) {
                    val d = blanco[l][k] - negro[l][k]
                    if (d > 15) buenos++
                    suma += d
                }
                if (buenos.toDouble() / G < 0.85 || suma / G < 30) clasico = false
            }

            val q = S / 4
            val fondo = Array(G) { DoubleArray(G) }
            val umbralC = Array(G) { DoubleArray(G) }
            val medias = Array(G) { DoubleArray(G) }
            for (r in 0 until G) for (c in 0 until G) {
                val cy = (r + 1) * S + S / 2.0
                val cx = (c + 1) * S + S / 2.0
                val pesos = doubleArrayOf(1 / (cy * cy), 1 / ((N - cy) * (N - cy)), 1 / (cx * cx), 1 / ((N - cx) * (N - cx)))
                val idx = intArrayOf(c, c, r, r)
                var tot = 0.0; var n = 0.0; var b = 0.0
                for (l in 0 until 4) { tot += pesos[l]; n += pesos[l] * negro[l][idx[l]]; b += pesos[l] * blanco[l][idx[l]] }
                fondo[r][c] = n / tot
                umbralC[r][c] = (n / tot + b / tot) / 2
                val y0 = (r + 1) * S + q
                val x0 = (c + 1) * S + q
                medias[r][c] = media(w, y0, y0 + 2 * q, x0, x0 + 2 * q)
            }
            if (clasico) {
                val cod = decodificarRejilla(Array(G) { r -> IntArray(G) { c -> if (medias[r][c] < umbralC[r][c]) 1 else 0 } })
                if (cod != null) return cod
            }
            // Modo oscuro (estilos A, B, C y F): tinta clara sobre fondo oscuro; el fondo de cada zona es el marco
            val x = Array(G) { r -> DoubleArray(G) { c -> medias[r][c] - fondo[r][c] } }
            val esq = doubleArrayOf(x[0][0], x[0][G - 1], x[G - 1][0], x[G - 1][G - 1]).sorted()
            val amp = (esq[1] + esq[2] + esq[3]) / 3        // 3 de las 4 esquinas son tinta
            if (amp < 30) return null
            return decodificarRejilla(Array(G) { r -> IntArray(G) { c -> if (x[r][c] > amp / 2) 1 else 0 } })
        } finally {
            src.release(); dst.release(); h.release(); w.release()
        }
    }

    // ---------- Estilo E (sello radial) ----------
    private const val RC = 2                  // píxeles por unidad en la imagen normalizada
    private const val NC = 360                // lado de la imagen normalizada
    private val ANILLOS = arrayOf(intArrayOf(62, 13, 24), intArrayOf(46, 13, 15), intArrayOf(31, 11, 6))   // radio, grosor, segmentos
    private const val HUECO = 3               // grados de hueco a cada lado de un segmento
    private const val NR = 90                 // radios de la tabla polar (1 unidad)
    private const val NA = 720                // ángulos de la tabla polar (0,5°)

    private fun banda(rc: Double, ancho: Double): List<Int> = (0 until NR).filter { abs(it + 0.5 - rc) <= ancho }

    private fun leerSello(gray: Mat, cx: Double, cy: Double, eje1: Double, eje2: Double, ang: Double): Int? {
        val ca = cos(Math.toRadians(ang)); val sa = sin(Math.toRadians(ang))
        val k1 = 87.5 * RC / (eje1 / 2); val k2 = 87.5 * RC / (eje2 / 2)
        val m = Mat(2, 3, CvType.CV_64F)
        val a00 = k1 * ca; val a01 = k1 * sa; val a10 = -k2 * sa; val a11 = k2 * ca
        m.put(0, 0, a00, a01, NC / 2.0 - (a00 * cx + a01 * cy), a10, a11, NC / 2.0 - (a10 * cx + a11 * cy))
        val w = Mat()
        val px = ByteArray(NC * NC)
        try {
            Imgproc.warpAffine(gray, w, m, Size(NC.toDouble(), NC.toDouble()), Imgproc.INTER_AREA)
            w.get(0, 0, px)
        } finally { m.release(); w.release() }

        // tabla polar [ángulo horario desde arriba][radio]
        val pol = Array(NA) { DoubleArray(NR) }
        for (ai in 0 until NA) {
            val a = ai * 0.5 * PI / 180
            for (ri in 0 until NR) {
                val rad = (ri + 0.5) * RC
                val yy = Math.rint(NC / 2.0 - cos(a) * rad).toInt().coerceIn(0, NC - 1)
                val xx = Math.rint(NC / 2.0 + sin(a) * rad).toInt().coerceIn(0, NC - 1)
                pol[ai][ri] = (px[yy * NC + xx].toInt() and 0xFF).toDouble()
            }
        }
        // perfil angular de cada anillo (suma acumulada doble para ventanas circulares) y nivel de fondo
        val cum = Array(ANILLOS.size) { DoubleArray(2 * NA + 1) }
        for ((k, an) in ANILLOS.withIndex()) {
            val bnd = banda(an[0].toDouble(), 0.3 * an[1])
            for (ai in 0 until 2 * NA) {
                cum[k][ai + 1] = cum[k][ai] + bnd.sumOf { pol[ai % NA][it] } / bnd.size
            }
        }
        val oscuro = listOf(Pair(54.0, 0.8), Pair(37.9, 0.7), Pair(21.5, 2.5)).map { (rc, ar) ->
            val bnd = banda(rc, ar)
            var t = 0.0
            for (ai in 0 until NA) for (ri in bnd) t += pol[ai][ri]
            t / (NA * bnd.size)
        }.average()

        val v = DoubleArray(45)
        for (th in 0 until 360) {
            var i = 0
            for ((k, an) in ANILLOS.withIndex()) {
                val n = an[2]
                val ancho = 360.0 / n
                val mitad = 0.3 * (ancho - 2 * HUECO)
                for (j in 0 until n) {
                    val c0 = (th + (j + 0.5) * ancho) % 360
                    val f0 = floor((c0 - mitad) * 2).toInt()
                    val f1 = ceil((c0 + mitad) * 2).toInt()
                    val a0 = Math.floorMod(f0, NA)
                    val a1 = a0 + (f1 - f0)
                    v[i++] = (cum[k][a1] - cum[k][a0]) / (a1 - a0)
                }
            }
            var lo = v.min(); var hi = v.max()
            if (hi - lo < 40) continue
            repeat(6) {                                    // 2-medias
                val t = (lo + hi) / 2
                lo = v.filter { it <= t }.average(); hi = v.filter { it > t }.average()
            }
            val t = (lo + hi) / 2
            if (hi - lo < 40 || v.count { abs(it - t) < 0.15 * (hi - lo) } > 5 || lo - oscuro > 0.5 * (hi - lo)) continue
            val bits = StringBuilder()
            for (x in v) bits.append(if (x > t) '1' else '0')
            val valor = bits.substring(0, 29).toLong(2)
            val crc = bits.substring(29).toInt(2)
            if ((valor shr 25).toInt() == VERSION) {
                val bytes = ByteArray(4) { i -> ((valor shr (24 - 8 * i)) and 0xFF).toByte() }
                if (crc16(bytes) == crc) return (valor and ((1L shl 25) - 1)).toInt()
            }
        }
        return null
    }

    /** Esquinas del cuadrado oscuro aunque tenga esquinas cortadas: aproximación + 4 rectas ajustadas al tramo central de cada lado. */
    private fun cuadrilatero(c: MatOfPoint): Array<Point>? {
        val c2f = MatOfPoint2f(*c.toArray())
        val aprox = MatOfPoint2f()
        try {
            Imgproc.approxPolyDP(c2f, aprox, 0.03 * Imgproc.arcLength(c2f, true), true)
            if (aprox.total() != 4L) return null
            val ai = MatOfPoint(*aprox.toArray())
            val convexo = Imgproc.isContourConvex(ai)
            ai.release()
            if (!convexo) return null
            val q = aprox.toArray()
            val pts = c.toArray()
            val lado = (0 until 4).map { hypot(q[(it + 1) % 4].x - q[it].x, q[(it + 1) % 4].y - q[it].y) }.average()
            val rectas = ArrayList<DoubleArray>()
            for (i in 0 until 4) {
                val a = q[i]; val b = q[(i + 1) % 4]
                val dx = b.x - a.x; val dy = b.y - a.y
                val l = hypot(dx, dy)
                val ux = dx / l; val uy = dy / l
                var sel = pts.filter { p ->
                    val rx = p.x - a.x; val ry = p.y - a.y
                    val t = (rx * ux + ry * uy) / l
                    val dist = abs(rx * uy - ry * ux)
                    t > 0.2 && t < 0.8 && dist < 0.045 * lado
                }
                if (sel.size < 8) return q
                var recta = DoubleArray(4)
                repeat(2) {
                    val m = MatOfPoint2f(*sel.map { Point(it.x, it.y) }.toTypedArray())
                    val ln = Mat()
                    Imgproc.fitLine(m, ln, Imgproc.DIST_L2, 0.0, 0.01, 0.01)
                    val f = FloatArray(4); ln.get(0, 0, f)
                    m.release(); ln.release()
                    recta = doubleArrayOf(f[0].toDouble(), f[1].toDouble(), f[2].toDouble(), f[3].toDouble())
                    val r = sel.map { abs((it.x - recta[2]) * recta[1] - (it.y - recta[3]) * recta[0]) }
                    val lim = max(1.5, 2 * r.average())
                    val keep = sel.filterIndexed { k, _ -> r[k] <= lim }
                    if (keep.size >= 8) sel = keep
                }
                rectas.add(recta)
            }
            val out = Array(4) { Point() }
            for (i in 0 until 4) {
                val (ax, ay, px, py) = rectas[(i + 3) % 4]
                val (bx, by, qx, qy) = rectas[i]
                val det = ax * (-by) - ay * (-bx)
                if (abs(det) < 1e-6) return q
                val k = ((qx - px) * (-by) - (qy - py) * (-bx)) / det
                out[i] = Point(px + k * ax, py + k * ay)
            }
            if ((0 until 4).any { abs(out[it].x - q[it].x) > 0.2 * lado || abs(out[it].y - q[it].y) > 0.2 * lado }) return q
            return out
        } finally {
            c2f.release(); aprox.release()
        }
    }

    private class Elipse(val cx: Double, val cy: Double, val a: Double, val b: Double, val ang: Double)

    /** Si el contorno es (casi) un círculo/elipse devuelve sus parámetros; si no, null. */
    private fun esCirculo(c: MatOfPoint): Elipse? {
        if (c.total() < 20) return null
        val c2f = MatOfPoint2f(*c.toArray())
        try {
            val e = Imgproc.fitEllipse(c2f)
            val a = e.size.width; val b = e.size.height
            if (min(a, b) < 10 || max(a, b) / min(a, b) > 1.8) return null
            val ca = cos(Math.toRadians(e.angle)); val sa = sin(Math.toRadians(e.angle))
            var suma = 0.0; var mx = 0.0
            val pts = c.toArray()
            for (p in pts) {
                val x = p.x - e.center.x; val y = p.y - e.center.y
                val u = (x * ca + y * sa) / (a / 2)
                val v = (-x * sa + y * ca) / (b / 2)
                val d = abs(hypot(u, v) - 1)
                suma += d; mx = max(mx, d)
            }
            if (suma / pts.size > 0.04 || mx > 0.15) return null
            return Elipse(e.center.x, e.center.y, a, b, e.angle)
        } finally { c2f.release() }
    }

    /** Para otros detectores de círculos (marcador musical): [cx, cy, eje1, eje2, ángulo] o null. */
    internal fun esCirculoInterno(c: MatOfPoint): DoubleArray? = esCirculo(c)?.let { doubleArrayOf(it.cx, it.cy, it.a, it.b, it.ang) }

    /** Busca marcadores en una imagen en gris (CV_8UC1). Devuelve los códigos hallados. */
    fun detectarTodos(gray: Mat, soloElPrimero: Boolean = false): List<Int> {
        val hallados = ArrayList<Int>()
        val alto = gray.rows()
        val ancho = gray.cols()
        val g = Mat()
        Imgproc.GaussianBlur(gray, g, Size(3.0, 3.0), 0.0)
        val bs = max(15, (min(alto, ancho) / 16) or 1)
        val umbrales = ArrayList<Mat>()
        try {
            val a = Mat()
            Imgproc.adaptiveThreshold(g, a, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY_INV, bs, 7.0)
            umbrales.add(a)
            val o = Mat()
            Imgproc.threshold(g, o, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
            umbrales.add(o)

            for (th in umbrales) {
                val contornos = ArrayList<MatOfPoint>()
                val jerarquia = Mat()
                // RETR_LIST: el marcador puede estar dentro de otra forma (p. ej. una caja blanca sobre fondo oscuro)
                Imgproc.findContours(th, contornos, jerarquia, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_NONE)
                jerarquia.release()
                try {
                    for (c in contornos) {
                        if (Imgproc.contourArea(c) < 0.0015 * alto * ancho) continue
                        val quad = cuadrilatero(c)
                        val codigo: Int?
                        if (quad != null) {
                            val m = MatOfPoint2f(*quad)
                            val rect = Imgproc.minAreaRect(m)
                            m.release()
                            val lado = min(rect.size.width, rect.size.height)
                            if (lado == 0.0 || max(rect.size.width, rect.size.height) / lado > 1.6) continue
                            codigo = leer(g, quad)
                        } else {
                            val e = esCirculo(c) ?: continue
                            codigo = leerSello(g, e.cx, e.cy, e.a, e.b, e.ang)
                        }
                        if (codigo != null && codigo !in hallados) {
                            hallados.add(codigo)
                            if (soloElPrimero) return hallados
                        }
                    }
                } finally {
                    contornos.forEach { it.release() }
                }
            }
        } finally {
            umbrales.forEach { it.release() }
            g.release()
        }
        return hallados
    }

    fun detectar(gray: Mat): Int? = detectarTodos(gray, soloElPrimero = true).firstOrNull()
}
