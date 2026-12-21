import com.qrlink.app.Cifrado
import com.qrlink.app.OidDetector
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
        val cods = OidDetector.detectarTodos(gris)
        gris.release()
        salida.append(f.name).append('\t').append(cods.joinToString(",")).append('\n')
    }
    File(args[1]).writeText(salida.toString())
    println("procesadas ${salida.lines().size - 1} imágenes (OpenCV ${Core.VERSION})")
}
