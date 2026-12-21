package com.qrlink.app

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Detector del marcador musical OID "Surco" (ID de una canción de YouTube). Port de tools/oid_surco.py.
 * Especificación del formato: public/oid-musica.js. Devuelve el ID de 11 caracteres.
 * No usa clases de Android: solo OpenCV, para poder probarlo también en el PC.
 */
object OidSurcoDetector {
    const val TIPO = 10            // ID de una canción de YouTube
    const val TIPO_ENLACE = 11     // código de enlace (api/compartir: canción, búsqueda o playlist)

    /** Lo que lleva un marcador Surco: el tipo y los 11 caracteres. */
    data class Lectura(val tipo: Int, val id: String)
    private const val N = 92
    private const val A0 = 29.0
    private const val PASO = 11.5
    private const val L = 14.0
    private const val GROSOR = 8.0
    private const val VENT = 9               // vecinas a cada lado para el umbral local
    private const val RC = 2                 // píxeles por unidad
    private const val NC = 360               // lado de la imagen normalizada
    private const val NP = 15                // puntos de muestreo por rayita (5 a lo largo x 3 de lado)
    private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** Índices (y * NC + x) de los puntos de muestreo: [giro][rayita * NP + punto]. */
    private val tabla: Array<IntArray> by lazy {
        val b = PASO / (2 * PI)
        var phi = 0.0
        val ang = DoubleArray(N); val rad = DoubleArray(N)
        for (i in 0 until N) {
            val r = A0 + b * phi
            val d = L / sqrt(r * r + b * b)
            val c = phi + d / 2
            ang[i] = c; rad[i] = A0 + b * c
            phi += d
        }
        val ds = DoubleArray(5) { -2.8 + 5.6 * it / 4 }
        val dr = doubleArrayOf(-0.22 * GROSOR, 0.0, 0.22 * GROSOR)
        Array(360) { th ->
            val t = Math.toRadians(th.toDouble())
            val out = IntArray(N * NP)
            var k = 0
            for (i in 0 until N) for (s in ds) for (q in dr) {
                val a = ang[i] + t + s / rad[i]
                val r = rad[i] + q
                val x = Math.rint(NC / 2.0 + RC * r * sin(a)).toInt().coerceIn(0, NC - 1)
                val y = Math.rint(NC / 2.0 - RC * r * cos(a)).toInt().coerceIn(0, NC - 1)
                out[k++] = y * NC + x
            }
            out
        }
    }

    private fun bytesAId(b: ByteArray): String {
        val bits = StringBuilder()
        for (x in b) bits.append((x.toInt() and 0xFF).toString(2).padStart(8, '0'))
        bits.append("00")
        val s = StringBuilder()
        for (i in 0 until 11) s.append(ABC[bits.substring(i * 6, i * 6 + 6).toInt(2)])
        return s.toString()
    }

    private fun idABytes(id: String): ByteArray {
        val bits = StringBuilder()
        for (c in id) bits.append(ABC.indexOf(c).toString(2).padStart(6, '0'))
        return ByteArray(8) { bits.substring(it * 8, it * 8 + 8).toInt(2).toByte() }
    }

    private fun crc24(tipo: Int, b: ByteArray): Int {
        val c = CRC32(); c.update(tipo); c.update(b)
        return (c.value and 0xFFFFFF).toInt()
    }

    /** Los 92 bits de un ID (para pruebas). */
    fun codificar(id: String, tipo: Int = TIPO): String {
        val b = idABytes(id)
        val s = StringBuilder(tipo.toString(2).padStart(4, '0'))
        for (x in b) s.append((x.toInt() and 0xFF).toString(2).padStart(8, '0'))
        s.append(crc24(tipo, b).toString(2).padStart(24, '0'))
        return s.toString()
    }

    private fun decodificar(bits: CharArray): Lectura? {
        if (bits.size != N) return null
        val s = String(bits)
        val tipo = s.substring(0, 4).toInt(2)
        if (tipo != TIPO && tipo != TIPO_ENLACE) return null
        val b = ByteArray(8) { s.substring(4 + it * 8, 12 + it * 8).toInt(2).toByte() }
        return if (crc24(tipo, b) == s.substring(68).toInt(2)) Lectura(tipo, bytesAId(b)) else null
    }

    /** Percentil con interpolación lineal (igual que numpy). */
    private fun percentil(orden: DoubleArray, p: Double): Double {
        val pos = p / 100 * (orden.size - 1)
        val i = pos.toInt()
        return if (i + 1 < orden.size) orden[i] + (pos - i) * (orden[i + 1] - orden[i]) else orden[i]
    }

    private fun leer(gray: Mat, cx: Double, cy: Double, eje1: Double, eje2: Double, ang: Double): Lectura? {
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

        val v = DoubleArray(N)
        val ventana = DoubleArray(2 * VENT + 1)
        val bits = CharArray(N)
        for (th in 0 until 360) {
            val idx = tabla[th]
            for (i in 0 until N) {
                var s = 0
                for (p in 0 until NP) s += px[idx[i * NP + p]].toInt() and 0xFF
                v[i] = s.toDouble() / NP
            }
            // Variante 1: un umbral para todo el marcador (2-medias)
            var lo = v.min(); var hi = v.max()
            repeat(6) {
                val t = (lo + hi) / 2
                var sl = 0.0; var nl = 0; var sh = 0.0; var nh = 0
                for (x in v) if (x > t) { sh += x; nh++ } else { sl += x; nl++ }
                if (nl > 0) lo = sl / nl
                if (nh > 0) hi = sh / nh
            }
            if (hi - lo >= 35) {
                val t = (lo + hi) / 2
                for (i in 0 until N) bits[i] = if (v[i] > t) '1' else '0'
                decodificar(bits)?.let { return it }
            }
            // Variante 2: umbral local por tramos de la espiral (reflejos y degradados de luz)
            var ok = true
            for (i in 0 until N) {
                for (k in -VENT..VENT) ventana[k + VENT] = v[(i + k).coerceIn(0, N - 1)]
                ventana.sort()
                val pl = percentil(ventana, 10.0); val ph = percentil(ventana, 90.0)
                if (ph - pl < 30) { ok = false; break }
                bits[i] = if (v[i] > (pl + ph) / 2) '1' else '0'
            }
            if (ok) decodificar(bits)?.let { return it }
        }
        return null
    }

    /** Busca marcadores Surco en una imagen en gris (CV_8UC1). Devuelve los IDs hallados. */
    fun detectarTodos(gray: Mat, soloElPrimero: Boolean = false): List<Lectura> {
        val hallados = ArrayList<Lectura>()
        val alto = gray.rows(); val ancho = gray.cols()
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
                Imgproc.findContours(th, contornos, jerarquia, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_NONE)
                jerarquia.release()
                try {
                    for (c in contornos) {
                        if (Imgproc.contourArea(c) < 0.0015 * alto * ancho) continue
                        val e = OidDetector.esCirculoInterno(c) ?: continue
                        val l = leer(g, e[0], e[1], e[2], e[3], e[4]) ?: continue
                        if (l !in hallados) { hallados.add(l); if (soloElPrimero) return hallados }
                    }
                } finally { contornos.forEach { it.release() } }
            }
        } finally {
            umbrales.forEach { it.release() }
            g.release()
        }
        return hallados
    }

    fun detectar(gray: Mat): Lectura? = detectarTodos(gray, soloElPrimero = true).firstOrNull()
}
