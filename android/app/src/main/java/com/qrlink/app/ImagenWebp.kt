package com.qrlink.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Convierte cualquier imagen (JPG, PNG, HEIC…) a WebP y la reduce hasta que quepa en [maxBytes]. */
object ImagenWebp {
    private val LADOS = intArrayOf(3072, 2560, 2048, 1600, 1280, 1024, 800, 600)   // lado mayor, en píxeles
    private val CALIDADES = intArrayOf(85, 75, 60, 45)

    private fun giro(ctx: Context, uri: Uri): Int = try {
        ctx.contentResolver.openInputStream(uri)?.use { s ->
            when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    } catch (e: Exception) { 0 }

    /** Devuelve los bytes WebP (sin metadatos EXIF: tampoco viaja la ubicación de la foto) o null si no se pudo. */
    fun convertir(ctx: Context, uri: Uri, maxBytes: Int): ByteArray? {
        try {
            val cr = ctx.contentResolver
            val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, medidas) }
            if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null

            // Submuestreo al decodificar: una foto de 50 MB no cabe entera en memoria
            var muestra = 1
            while (max(medidas.outWidth, medidas.outHeight) / (muestra * 2) >= LADOS[0]) muestra *= 2
            val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
            var base = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) } ?: return null
            val g = giro(ctx, uri)
            if (g != 0) {
                val rot = Bitmap.createBitmap(base, 0, 0, base.width, base.height, Matrix().apply { postRotate(g.toFloat()) }, true)
                if (rot !== base) { base.recycle(); base = rot }
            }

            val formato = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
                          else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            for (lado in LADOS) {
                val esc = min(1.0, lado.toDouble() / max(base.width, base.height))
                val bmp = if (esc < 1.0) Bitmap.createScaledBitmap(base, (base.width * esc).roundToInt(), (base.height * esc).roundToInt(), true) else base
                for (q in CALIDADES) {
                    val salida = ByteArrayOutputStream()
                    bmp.compress(formato, q, salida)
                    if (salida.size() <= maxBytes) { if (bmp !== base) bmp.recycle(); base.recycle(); return salida.toByteArray() }
                }
                if (bmp !== base) bmp.recycle()
            }
            base.recycle()
            return null
        } catch (e: OutOfMemoryError) {
            return null
        } catch (e: Exception) {
            return null
        }
    }
}
