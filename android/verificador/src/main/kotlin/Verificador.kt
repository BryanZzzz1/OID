import com.qrlink.app.OidDetector
import org.opencv.core.Core
import org.opencv.imgcodecs.Imgcodecs
import java.io.File

// Lee todas las imágenes de una carpeta y escribe "archivo<TAB>códigos" con lo que detecta OidDetector.kt
fun main(args: Array<String>) {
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
