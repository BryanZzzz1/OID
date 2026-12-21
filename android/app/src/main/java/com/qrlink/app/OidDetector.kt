package com.qrlink.app

import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Detector del marcador OID v2 de QR-LINK.
 * Port de tools/oid_detector.py. Especificación del formato: public/oid.js.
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

    /** Corrige la perspectiva del cuadrilátero y lee la rejilla. */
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

            // Cada lado debe mostrar marco oscuro + hueco claro con contraste suficiente
            for (l in 0 until 4) {
                var buenos = 0
                var suma = 0.0
                for (k in 0 until G) {
                    val d = blanco[l][k] - negro[l][k]
                    if (d > 15) buenos++
                    suma += d
                }
                if (buenos.toDouble() / G < 0.85 || suma / G < 30) return null
            }

            val q = S / 4
            val rejilla = Array(G) { IntArray(G) }
            for (r in 0 until G) for (c in 0 until G) {
                val cy = (r + 1) * S + S / 2.0
                val cx = (c + 1) * S + S / 2.0
                val pesos = doubleArrayOf(1 / (cy * cy), 1 / ((N - cy) * (N - cy)), 1 / (cx * cx), 1 / ((N - cx) * (N - cx)))
                val idx = intArrayOf(c, c, r, r)
                var tot = 0.0; var n = 0.0; var b = 0.0
                for (l in 0 until 4) { tot += pesos[l]; n += pesos[l] * negro[l][idx[l]]; b += pesos[l] * blanco[l][idx[l]] }
                val umbral = (n / tot + b / tot) / 2
                val y0 = (r + 1) * S + q
                val x0 = (c + 1) * S + q
                rejilla[r][c] = if (media(w, y0, y0 + 2 * q, x0, x0 + 2 * q) < umbral) 1 else 0
            }
            return decodificarRejilla(rejilla)
        } finally {
            src.release(); dst.release(); h.release(); w.release()
        }
    }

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
                Imgproc.findContours(th, contornos, jerarquia, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
                jerarquia.release()
                try {
                    for (c in contornos) {
                        if (Imgproc.contourArea(c) < 0.0015 * alto * ancho) continue
                        val c2f = MatOfPoint2f(*c.toArray())
                        val aprox = MatOfPoint2f()
                        try {
                            Imgproc.approxPolyDP(c2f, aprox, 0.03 * Imgproc.arcLength(c2f, true), true)
                            if (aprox.total() != 4L) continue
                            val aproxInt = MatOfPoint(*aprox.toArray())
                            val convexo = Imgproc.isContourConvex(aproxInt)
                            aproxInt.release()
                            if (!convexo) continue
                            val rect = Imgproc.minAreaRect(aprox)
                            val lado = min(rect.size.width, rect.size.height)
                            if (lado == 0.0 || max(rect.size.width, rect.size.height) / lado > 1.6) continue
                            val codigo = leer(g, aprox.toArray())
                            if (codigo != null && codigo !in hallados) {
                                hallados.add(codigo)
                                if (soloElPrimero) return hallados
                            }
                        } finally {
                            c2f.release(); aprox.release()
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
