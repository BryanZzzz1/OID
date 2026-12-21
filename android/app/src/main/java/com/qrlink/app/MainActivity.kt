package com.qrlink.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private lateinit var linkInput: EditText
    private lateinit var servidorInput: EditText
    private lateinit var botonEscanear: Button
    private lateinit var vista: PreviewView
    private lateinit var estado: TextView

    private val analisis: ExecutorService = Executors.newSingleThreadExecutor()
    private var proveedor: ProcessCameraProvider? = null
    @Volatile private var escaneando = false
    private var ultimoCodigo = -1
    private var aciertos = 0
    private var openCvListo = false

    private val pedirCamara = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) iniciarCamara() else mostrar("Sin permiso de cámara no se puede escanear.", false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openCvListo = OpenCVLoader.initLocal()
        construirPantalla()
        leerIntent(intent)
        if (!openCvListo) mostrar("No se pudo cargar OpenCV en este dispositivo.", false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        leerIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        detenerCamara()
    }

    override fun onDestroy() {
        super.onDestroy()
        analisis.shutdown()
    }

    // ---------- Pantalla (sin XML, para no depender de recursos) ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun etiqueta(texto: String) = TextView(this).apply {
        text = texto; setTextColor(Color.parseColor("#9CA3AF")); textSize = 13f
        setPadding(0, dp(16), 0, dp(4))
    }

    private fun campo(pista: String) = EditText(this).apply {
        hint = pista; setHintTextColor(Color.parseColor("#6B7280")); setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#1F2937")); setPadding(dp(12), dp(12), dp(12), dp(12))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        isSingleLine = true
    }

    private fun boton(texto: String, color: String) = Button(this).apply {
        text = texto; isAllCaps = false; setTextColor(Color.WHITE); textSize = 16f
        setBackgroundColor(Color.parseColor(color)); setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun construirPantalla() {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(raiz) }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        raiz.addView(TextView(this).apply {
            text = "QR-LINK"; setTextColor(Color.parseColor("#60A5FA")); textSize = 26f; typeface = Typeface.DEFAULT_BOLD
        })
        raiz.addView(TextView(this).apply {
            text = "Envía un link a otra pantalla"; setTextColor(Color.WHITE); textSize = 16f
        })

        raiz.addView(etiqueta("Link a enviar"))
        linkInput = campo("https://...")
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fila.addView(linkInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fila.addView(boton("Pegar", "#374151").apply { setOnClickListener { pegar() } })
        raiz.addView(fila)

        botonEscanear = boton("Escanear marcador y enviar", "#3B82F6")
        raiz.addView(botonEscanear, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        botonEscanear.setOnClickListener { if (escaneando) detenerCamara() else empezar() }

        vista = PreviewView(this).apply { visibility = View.GONE }
        raiz.addView(vista, LinearLayout.LayoutParams(-1, dp(340)).apply { topMargin = dp(12) })

        estado = TextView(this).apply { textSize = 15f; setPadding(0, dp(14), 0, 0) }
        raiz.addView(estado)

        raiz.addView(etiqueta("Servidor (la web que muestra el marcador)"))
        servidorInput = campo("https://...")
        servidorInput.setText(getPreferences(MODE_PRIVATE).getString("servidor", "https://qqrlinkk.vercel.app"))
        raiz.addView(servidorInput)
        raiz.addView(TextView(this).apply {
            text = "Para probar en tu red: http://IP-DE-TU-PC:3000"
            setTextColor(Color.parseColor("#6B7280")); textSize = 12f; setPadding(0, dp(6), 0, 0)
        })
    }

    private fun mostrar(texto: String, ok: Boolean?) {
        runOnUiThread {
            estado.text = texto
            estado.setTextColor(Color.parseColor(when (ok) { true -> "#34D399"; false -> "#F87171"; null -> "#E5E7EB" }))
        }
    }

    // ---------- Entrada del link ----------

    private fun leerIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            val texto = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val url = Regex("https?://\\S+").find(texto)?.value ?: texto.trim()
            if (url.isNotEmpty()) {
                linkInput.setText(url)
                mostrar("Link recibido. Pulsa Escanear y apunta al marcador de la pantalla.", null)
            }
        }
    }

    private fun pegar() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (t.isEmpty()) mostrar("El portapapeles está vacío.", false) else linkInput.setText(t)
    }

    // ---------- Cámara y lectura del marcador ----------

    private fun empezar() {
        if (linkInput.text.isBlank()) return mostrar("Primero pega o comparte el link que quieres enviar.", false)
        if (!openCvListo) return mostrar("OpenCV no está disponible.", false)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) iniciarCamara()
        else pedirCamara.launch(Manifest.permission.CAMERA)
    }

    private fun iniciarCamara() {
        val futuro = ProcessCameraProvider.getInstance(this)
        futuro.addListener({
            val p = futuro.get()
            proveedor = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(vista.surfaceProvider) }
            @Suppress("DEPRECATION")
            val lectura = ImageAnalysis.Builder()
                .setTargetResolution(Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build().also { it.setAnalyzer(analisis, ::analizar) }
            p.unbindAll()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, lectura)
            ultimoCodigo = -1; aciertos = 0; escaneando = true
            vista.visibility = View.VISIBLE
            botonEscanear.text = "Cancelar"
            mostrar("Apunta la cámara al marcador de la pantalla…", null)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun detenerCamara() {
        escaneando = false
        proveedor?.unbindAll()
        if (::vista.isInitialized) vista.visibility = View.GONE
        if (::botonEscanear.isInitialized) botonEscanear.text = "Escanear marcador y enviar"
    }

    private fun analizar(imagen: ImageProxy) {
        try {
            if (!escaneando) return
            val plano = imagen.planes[0]                       // plano Y = imagen en gris
            val ancho = imagen.width
            val alto = imagen.height
            val paso = plano.rowStride
            val buf = plano.buffer.also { it.rewind() }
            val mat = Mat(alto, ancho, CvType.CV_8UC1)
            try {
                if (paso == ancho) {
                    val todo = ByteArray(ancho * alto); buf.get(todo); mat.put(0, 0, todo)
                } else {
                    val fila = ByteArray(ancho)
                    for (y in 0 until alto) { buf.position(y * paso); buf.get(fila, 0, ancho); mat.put(y, 0, fila) }
                }
                val codigo = OidDetector.detectar(mat)        // no depende de la rotación: se prueban las 4
                if (codigo != null) {
                    if (codigo == ultimoCodigo) aciertos++ else { ultimoCodigo = codigo; aciertos = 1 }
                    if (aciertos >= 2 && escaneando) {          // dos lecturas seguidas iguales: descarta falsos positivos
                        escaneando = false
                        runOnUiThread { detenerCamara(); enviar(codigo) }
                    }
                }
            } finally {
                mat.release()
            }
        } finally {
            imagen.close()
        }
    }

    // ---------- Envío ----------

    private fun enviar(codigo: Int) {
        var base = servidorInput.text.toString().trim().trimEnd('/')
        if (base.isEmpty()) return mostrar("Escribe la dirección del servidor.", false)
        if (!base.startsWith("http")) base = "https://$base"
        getPreferences(MODE_PRIVATE).edit().putString("servidor", base).apply()
        val link = linkInput.text.toString().trim()
        mostrar("Marcador leído (código $codigo). Enviando…", null)

        Thread {
            try {
                val c = URL("$base/api/send").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(JSONObject().put("code", codigo).put("url", link).toString().toByteArray()) }
                val estadoHttp = c.responseCode
                val cuerpo = (if (estadoHttp < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
                if (estadoHttp == 200) mostrar("Enviado. Mira la otra pantalla.", true)
                else mostrar(runCatching { JSONObject(cuerpo).getString("error") }.getOrDefault("Error $estadoHttp"), false)
            } catch (e: Exception) {
                mostrar("No pude conectar con el servidor: ${e.message}", false)
            }
        }.start()
    }
}
