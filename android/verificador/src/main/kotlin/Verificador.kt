import com.qrlink.app.Grande
import com.qrlink.app.Cifrado
import com.qrlink.app.OidDetector
import com.qrlink.app.OidSurcoDetector
import org.opencv.core.Core
import org.opencv.imgcodecs.Imgcodecs
import java.io.File

// Lee todas las imágenes de una carpeta y escribe "archivo<TAB>códigos" con lo que detecta OidDetector.kt
fun main(args: Array<String>) {
    // Modo "cifrar <pubWeb base64> <código> <entrada.bin> <salida.json>": cifra como la app, para probarlo contra la web
    if (args.firstOrNull() == "cifrar") {
        val s = Cifrado.cifrar(args[1], args[2].toInt(), File(args[3]).readBytes())
        File(args[4]).writeText("""{"pub":"${s.pub}","iv":"${s.iv}","ct":"${s.ct}","sas":"${s.sas}"}""")
        println("cifrado OK, verificación ${s.sas}")
        return
    }
    // Modo "grande-cifrar <entrada> <carpeta> <comprimir 0|1> <id> <claveB64>": trocea y cifra como la app (escribe trozo_i.json y manifiesto.json)
    if (args.firstOrNull() == "grande-cifrar") {
        val dir = File(args[2]).apply { mkdirs() }
        val clave = java.util.Base64.getDecoder().decode(args[5])
        val r = File(args[1]).inputStream().use { Grande.enviarFlujo(it, args[3] == "1", clave, args[4], 60_000_000L, { i, iv, ct -> File(dir, "trozo_$i.json").writeText("""{"iv":"$iv","ct":"$ct"}""") }) }
        File(dir, "manifiesto.json").writeText("""{"g":"${args[4]}","c":${r.trozos},"y":"${args[5]}","z":${if (r.comprimido) 1 else 0},"h":"${r.sha256}","s":${r.original}}""")
        println("trozos=${r.trozos} sha=${r.sha256} original=${r.original}")
        return
    }
    // Modo "grande-descifrar <carpeta con manifiesto y trozos> <salida>"
    if (args.firstOrNull() == "grande-descifrar") {
        val dir = File(args[1]); val mj = File(dir, "manifiesto.json").readText()
        fun txt(j: String, k: String) = Regex("\"$k\":\"([^\"]+)\"").find(j)!!.groupValues[1]
        fun num(j: String, k: String) = Regex("\"$k\":(\\d+)").find(j)!!.groupValues[1].toInt()
        val (sha, total) = File(args[2]).outputStream().use { o ->
            Grande.recibirFlujo(num(mj, "c"), txt(mj, "g"), java.util.Base64.getDecoder().decode(txt(mj, "y")), num(mj, "z") == 1, { i -> val j = File(dir, "trozo_$i.json").readText(); Pair(txt(j, "iv"), txt(j, "ct")) }, 52_000_000L, o)
        }
        println("sha=$sha bytes=$total")
        return
    }
    // Modo "sesion": la app como receptora. Un móvil cifra con Cifrado.cifrar (ya probado contra la web) y el receptor descifra
    if (args.firstOrNull() == "sesion") {
        val r = Cifrado.nuevoReceptor()
        val plano = Cifrado.empaquetar("""{"k":"text","v":"hola ñ"}""".toByteArray(), byteArrayOf(1, 2, 3))
        val s = Cifrado.cifrar(r.pub, 12345678, plano)
        val d = Cifrado.descifrarSesion(r, 12345678, s.pub, s.iv, s.ct)
        println("meta=" + String(d.meta) + " datos=" + d.datos.joinToString(",") + " sasEmisor=${s.sas} sasReceptor=${d.sas} coincide=${s.sas == d.sas}")
        val malo = runCatching { Cifrado.descifrarSesion(r, 12345679, s.pub, s.iv, s.ct) }.isFailure
        println("código distinto rechazado=$malo")
        return
    }
    // Modo "pull": el que envía muestra sesión, el que recibe escanea; comprueba claves, verificación e identificador iguales
    if (args.firstOrNull() == "pull") {
        val emisor = Cifrado.nuevoReceptor()
        val quiero = Cifrado.cifrar(emisor.pub, 777, Cifrado.empaquetar("""{"k":"want"}""".toByteArray()))
        val q = Cifrado.descifrarSesion(emisor, 777, quiero.pub, quiero.iv, quiero.ct)
        println("want=" + String(q.meta) + " sas ${quiero.sas}/${q.sas} claveIgual=${quiero.clave.contentEquals(q.clave)} idIgual=${Cifrado.idPull(quiero.clave) == Cifrado.idPull(q.clave)}")
        val (iv, ct) = Cifrado.cifrarConClave(q.clave, Cifrado.empaquetar("""{"k":"text","v":"entrega"}""".toByteArray(), byteArrayOf(9)))
        val r = Cifrado.descifrarOferta(Cifrado.Oferta(Cifrado.idPull(quiero.clave), quiero.clave), iv, ct)
        println("entrega=" + String(r.meta) + " datos=" + r.datos.joinToString(","))
        return
    }
    // Modo "oferta-cifrar <código> <entrada.bin> <salida.json>": cifra como la app una oferta, para que la web la descifre
    if (args.firstOrNull() == "oferta-cifrar") {
        val e = Cifrado.cifrarOferta(args[1], File(args[2]).readBytes())
        File(args[3]).writeText("""{"id":"${e.id}","iv":"${e.iv}","ct":"${e.ct}"}""")
        println("oferta cifrada id=${e.id}")
        return
    }
    // Modo "oferta <código> <sobre.json {id,iv,ct}> <salida.bin>": descifra como la app lo que dejó la web
    if (args.firstOrNull() == "oferta") {
        val j = File(args[2]).readText()
        fun campo(k: String) = Regex("\"$k\":\"([^\"]+)\"").find(j)!!.groupValues[1]
        val o = Cifrado.derivarOferta(Cifrado.normalizarCodigo(args[1])!!)
        println("id ${o.id} (web: ${campo("id")}) coincide=${o.id == campo("id")}")
        val r = Cifrado.descifrarOferta(o, campo("iv"), campo("ct"))
        File(args[3]).writeBytes(r.datos)
        println("meta=" + String(r.meta) + " datos=${r.datos.size}")
        return
    }
    nu.pattern.OpenCV.loadLocally()
    val salida = StringBuilder()
    File(args[0]).listFiles { f -> f.extension == "png" }!!.sortedBy { it.name }.forEach { f ->
        val gris = Imgcodecs.imread(f.absolutePath, Imgcodecs.IMREAD_GRAYSCALE)
        val cods = if (args.size > 2 && args[2] == "surco") OidSurcoDetector.detectarTodos(gris).map { "${it.tipo}:${it.id}" } else OidDetector.detectarTodos(gris)
        gris.release()
        salida.append(f.name).append('\t').append(cods.joinToString(",")).append('\n')
    }
    File(args[1]).writeText(salida.toString())
    println("procesadas ${salida.lines().size - 1} imágenes (OpenCV ${Core.VERSION})")
}
