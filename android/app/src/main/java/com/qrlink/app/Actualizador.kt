package com.qrlink.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Actualizaciones sin desinstalar.
 *
 * La app lee `<servidor>/app/version.json`, y si hay una versión más nueva descarga el APK
 * (solo por https), comprueba su SHA-256 y se lo entrega al instalador de Android.
 * Android solo acepta la actualización si el APK está firmado con la misma clave que el instalado.
 */
object Actualizador {

    class Version(val codigo: Long, val nombre: String, val url: String, val sha256: String, val notas: String)

    fun instalada(ctx: Context): Pair<Long, String> {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return info.longVersionCode to (info.versionName ?: "?")
    }

    /** Devuelve la versión publicada si es más nueva que la instalada; null si ya está al día. Bloqueante. */
    fun buscar(ctx: Context, servidor: String): Version? {
        val con = URL("${servidor.trimEnd('/')}/app/version.json?t=${System.currentTimeMillis()}")
            .openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 8000
            con.readTimeout = 8000
            con.useCaches = false
            if (con.responseCode != 200) throw IllegalStateException("El servidor respondió ${con.responseCode}")
            val j = JSONObject(con.inputStream.use { it.readNBytes(64 * 1024) }.toString(Charsets.UTF_8))   // version.json es diminuto: tope de 64 KB
            val v = Version(
                j.getLong("versionCode"),
                j.optString("versionName", "?"),
                j.getString("apkUrl"),
                j.optString("sha256", "").lowercase(),
                j.optString("notas", "")
            )
            if (!v.url.startsWith(ORIGEN_APK)) throw IllegalStateException("La descarga no viene de los lanzamientos oficiales")
            if (!Regex("^[0-9a-f]{64}$").matches(v.sha256)) throw IllegalStateException("La versión publicada no trae huella SHA-256")
            return if (v.codigo > instalada(ctx).first) v else null
        } finally {
            con.disconnect()
        }
    }

    private const val ORIGEN_APK = "https://github.com/BryanZzzz1/OID/releases/download/"   // solo los lanzamientos oficiales
    private const val TOPE_APK = 150L * 1024 * 1024

    private fun carpeta(ctx: Context) = File(ctx.cacheDir, "updates").apply { mkdirs() }

    fun limpiar(ctx: Context) {
        carpeta(ctx).listFiles()?.forEach { it.delete() }
    }

    /** Descarga el APK y comprueba su SHA-256. Bloqueante; `progreso` recibe 0..100 (o -1 si no se conoce el tamaño). */
    fun descargar(ctx: Context, v: Version, progreso: (Int) -> Unit): File {
        limpiar(ctx)
        val destino = File(carpeta(ctx), "OID-${v.nombre}.apk")
        val con = URL(v.url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 15000
            con.readTimeout = 30000
            if (con.responseCode != 200) throw IllegalStateException("La descarga respondió ${con.responseCode}")
            val total = con.contentLengthLong
            val hash = MessageDigest.getInstance("SHA-256")
            var leido = 0L
            var ultimo = -2
            con.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = entrada.read(buf)
                        if (n < 0) break
                        salida.write(buf, 0, n)
                        hash.update(buf, 0, n)
                        leido += n
                        if (leido > TOPE_APK) { destino.delete(); throw IllegalStateException("La descarga es más grande de lo esperado") }
                        val p = if (total > 0) (leido * 100 / total).toInt() else -1
                        if (p != ultimo) { ultimo = p; progreso(p) }
                    }
                }
            }
            if (total > 0 && leido != total) { destino.delete(); throw IllegalStateException("La descarga quedó incompleta") }
            val real = hash.digest().joinToString("") { "%02x".format(it) }
            if (real != v.sha256) { destino.delete(); throw IllegalStateException("El archivo descargado no coincide con el publicado") }
            return destino
        } finally {
            con.disconnect()
        }
    }

    fun puedeInstalar(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Abre el ajuste de Android donde se permite a esta app instalar APK. */
    fun pedirPermiso(act: Activity) {
        act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${act.packageName}")))
    }

    /** Entrega el APK al instalador de Android, que lo pone encima de la versión actual. */
    fun instalar(act: Activity, apk: File) {
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", apk)
        act.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }
}
