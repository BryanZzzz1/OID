package com.qrlink.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        const val SERVIDOR = "https://oid-marker.vercel.app"
        private const val MAX_TEXTO = 2000
    }

    private enum class Tipo { INFO, OK, ERROR }

    // Actualizador
    private lateinit var versionTitulo: TextView
    private lateinit var actualizarTexto: TextView
    private lateinit var progresoActualizar: CarreteraView
    private lateinit var btnActualizar: MaterialButton
    private var nuevaVersion: Actualizador.Version? = null
    private var apkListo: File? = null
    private var ocupadoActualizando = false
    private var esperandoPermiso = false

    private lateinit var linkLayout: TextInputLayout
    private lateinit var linkInput: TextInputEditText
    private lateinit var chipCompartido: Chip
    private enum class Pestana { ESCANEAR, CODIGO, AJUSTES }
    private lateinit var paginaEnviar: View
    private lateinit var paginaAjustes: View
    private lateinit var menu: View
    private lateinit var navEscanear: View
    private lateinit var navCodigo: View
    private lateinit var navAjustes: View
    private var pestana = Pestana.ESCANEAR
    private lateinit var panelEscanear: MaterialCardView
    private lateinit var panelCodigo: MaterialCardView
    private lateinit var vista: PreviewView
    private lateinit var visor: VisorView
    private lateinit var reposo: View
    private lateinit var btnEscanear: MaterialButton
    private lateinit var codigoLayout: TextInputLayout
    private lateinit var codigoInput: TextInputEditText
    private lateinit var btnEnviarCodigo: MaterialButton
    private lateinit var tarjetaEstado: MaterialCardView
    private lateinit var iconoEstado: ImageView
    private lateinit var estadoTexto: TextView
    private lateinit var progreso: CarreteraView

    private val analisis: ExecutorService = Executors.newSingleThreadExecutor()
    private val hilo: ExecutorService = Executors.newSingleThreadExecutor()   // red y actualizaciones
    private var proveedor: ProcessCameraProvider? = null
    @Volatile private var escaneando = false
    private var ultimoCodigo = -1
    private var aciertos = 0
    private var openCvListo = false

    private val pedirCamara = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) iniciarCamara() else estado("Sin permiso de cámara no se puede escanear. Puedes usar la opción Código.", Tipo.ERROR)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Pantalla completa: las barras de Android son transparentes y dejan ver el fondo de la app
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContentView(R.layout.activity_main)
        openCvListo = OpenCVLoader.initLocal()
        enlazarVistas()
        configurarEventos()
        versionTitulo.text = "Versión ${Actualizador.instalada(this).second}"
        buscarActualizacion(manual = false)
        val raiz = findViewById<View>(R.id.raiz)
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val teclado = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val tecladoAbierto = teclado > barras.bottom
            v.setPadding(barras.left, barras.top, barras.right, if (tecladoAbierto) teclado else 0)
            // Con el teclado abierto el menú se esconde para no quitar espacio
            menu.visibility = if (tecladoAbierto) View.GONE else View.VISIBLE
            findViewById<View>(R.id.cabecera).visibility = if (tecladoAbierto) View.GONE else View.VISIBLE
            menu.setPadding(menu.paddingLeft, 0, menu.paddingRight, barras.bottom + (8 * resources.displayMetrics.density).toInt())
            insets
        }
        irA(Pestana.ESCANEAR, avisar = false)
        if (!openCvListo) estado("No se pudo cargar el lector del marcador en este dispositivo. Usa la opción Código.", Tipo.ERROR)
        leerIntent(intent)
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

    override fun onResume() {
        super.onResume()
        // Si volvió de darle permiso de instalar, sigue con la instalación
        if (esperandoPermiso && apkListo != null && Actualizador.puedeInstalar(this)) {
            esperandoPermiso = false
            instalarActualizacion()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        analisis.shutdown()
        hilo.shutdown()
    }

    // ---------- Pantalla ----------

    private fun enlazarVistas() {
        linkLayout = findViewById(R.id.linkLayout)
        linkInput = findViewById(R.id.linkInput)
        chipCompartido = findViewById(R.id.chipCompartido)
        paginaEnviar = findViewById(R.id.paginaEnviar)
        paginaAjustes = findViewById(R.id.paginaAjustes)
        menu = findViewById(R.id.menu)
        navEscanear = findViewById(R.id.navEscanear)
        navCodigo = findViewById(R.id.navCodigo)
        navAjustes = findViewById(R.id.navAjustes)
        panelEscanear = findViewById(R.id.panelEscanear)
        panelCodigo = findViewById(R.id.panelCodigo)
        vista = findViewById(R.id.vista)
        visor = findViewById(R.id.visor)
        reposo = findViewById(R.id.reposo)
        btnEscanear = findViewById(R.id.btnEscanear)
        codigoLayout = findViewById(R.id.codigoLayout)
        codigoInput = findViewById(R.id.codigoInput)
        btnEnviarCodigo = findViewById(R.id.btnEnviarCodigo)
        tarjetaEstado = findViewById(R.id.tarjetaEstado)
        iconoEstado = findViewById(R.id.iconoEstado)
        estadoTexto = findViewById(R.id.estado)
        progreso = findViewById(R.id.progreso)
        versionTitulo = findViewById(R.id.versionTitulo)
        actualizarTexto = findViewById(R.id.actualizarTexto)
        progresoActualizar = findViewById(R.id.progresoActualizar)
        btnActualizar = findViewById(R.id.btnActualizar)

        vista.implementationMode = PreviewView.ImplementationMode.COMPATIBLE   // permite bordes redondeados
        estado("Pega o comparte un link o texto y elige cómo conectar.", Tipo.INFO)
    }

    private fun configurarEventos() {
        linkLayout.setEndIconOnClickListener { pegar() }
        linkInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { linkLayout.error = null }
            override fun afterTextChanged(s: Editable?) {}
        })

        navEscanear.setOnClickListener { irA(Pestana.ESCANEAR) }
        navCodigo.setOnClickListener { irA(Pestana.CODIGO) }
        navAjustes.setOnClickListener { irA(Pestana.AJUSTES) }
        findViewById<View>(R.id.btnFaq).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$SERVIDOR/faq.html")))
        }
        findViewById<View>(R.id.btnWeb).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SERVIDOR)))
        }

        btnEscanear.setOnClickListener { if (escaneando) detenerCamara() else empezar() }
        btnEnviarCodigo.setOnClickListener { enviarPorCodigo() }

        codigoInput.addTextChangedListener(object : TextWatcher {
            private var editando = false
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editando || s == null) return
                editando = true
                codigoLayout.error = null
                val digitos = s.toString().filter { it.isDigit() }.take(8)
                val formateado = digitos.reversed().chunked(3).joinToString(" ").reversed()   // 30 879 606
                if (formateado != s.toString()) s.replace(0, s.length, formateado)
                editando = false
            }
        })
        codigoInput.setOnEditorActionListener { _, _, _ -> enviarPorCodigo(); true }

        btnActualizar.setOnClickListener {
            when {
                ocupadoActualizando -> {}
                apkListo != null -> instalarActualizacion()
                nuevaVersion != null -> descargarActualizacion()
                else -> buscarActualizacion(manual = true)
            }
        }
    }

    /** Cambia de pestaña del menú inferior. */
    private fun irA(p: Pestana, avisar: Boolean = true) {
        pestana = p
        paginaEnviar.visibility = if (p == Pestana.AJUSTES) View.GONE else View.VISIBLE
        paginaAjustes.visibility = if (p == Pestana.AJUSTES) View.VISIBLE else View.GONE
        panelEscanear.visibility = if (p == Pestana.ESCANEAR) View.VISIBLE else View.GONE
        panelCodigo.visibility = if (p == Pestana.CODIGO) View.VISIBLE else View.GONE
        if (p != Pestana.ESCANEAR) detenerCamara()
        val activo = ContextCompat.getColor(this, R.color.tinta)   // la pestaña activa es un bloque blanco: icono y texto en negro
        val apagado = ContextCompat.getColor(this, R.color.suave)
        listOf(navEscanear to Pestana.ESCANEAR, navCodigo to Pestana.CODIGO, navAjustes to Pestana.AJUSTES).forEach { (v, t) ->
            val on = t == p
            val grupo = v as android.view.ViewGroup
            v.setBackgroundResource(if (on) R.drawable.bg_menu_activo else 0)
            (grupo.getChildAt(0) as ImageView).setColorFilter(if (on) activo else apagado)
            (grupo.getChildAt(1) as TextView).setTextColor(if (on) activo else apagado)
        }
        if (avisar) when (p) {
            Pestana.ESCANEAR -> estado("Apunta la cámara al marcador de la otra pantalla.", Tipo.INFO)
            Pestana.CODIGO -> estado("Escribe el código que aparece debajo del marcador.", Tipo.INFO)
            Pestana.AJUSTES -> {}
        }
    }

    // ---------- Actualizaciones ----------

    // La app siempre habla con el servidor de OID, el mismo que muestra el marcador en la otra pantalla
    private fun servidorBase() = SERVIDOR

    private fun textoActualizar(texto: String, boton: String? = null, cargando: Boolean = false) = runOnUiThread {
        actualizarTexto.text = texto
        if (boton != null) btnActualizar.text = boton
        progresoActualizar.activo = cargando
        progresoActualizar.visibility = if (cargando) View.VISIBLE else View.GONE
        btnActualizar.isEnabled = !cargando
    }

    private fun buscarActualizacion(manual: Boolean) {
        if (ocupadoActualizando) return
        ocupadoActualizando = true
        textoActualizar("Buscando…", cargando = true)
        val base = servidorBase()
        hilo.execute {
            try {
                val v = Actualizador.buscar(this, base)
                nuevaVersion = v
                if (v == null) {
                    Actualizador.limpiar(this)
                    textoActualizar("Tienes la última versión.", "Buscar actualización")
                } else {
                    val notas = if (v.notas.isNotBlank()) "\n${v.notas}" else ""
                    textoActualizar("Hay una versión nueva: ${v.nombre}.$notas", "Actualizar a ${v.nombre}")
                }
            } catch (e: Exception) {
                nuevaVersion = null
                textoActualizar(
                    if (manual) "No se pudo comprobar: ${e.message ?: e.javaClass.simpleName}" else "Toca para buscar actualizaciones.",
                    "Buscar actualización"
                )
            } finally {
                ocupadoActualizando = false
            }
        }
    }

    private fun descargarActualizacion() {
        val v = nuevaVersion ?: return
        ocupadoActualizando = true
        textoActualizar("Descargando ${v.nombre}…", cargando = true)
        hilo.execute {
            try {
                val apk = Actualizador.descargar(this, v) { p ->
                    runOnUiThread { if (p >= 0) actualizarTexto.text = "Descargando ${v.nombre}… $p %" }
                }
                apkListo = apk
                ocupadoActualizando = false
                runOnUiThread { instalarActualizacion() }
            } catch (e: Exception) {
                ocupadoActualizando = false
                textoActualizar("No se pudo descargar: ${e.message ?: e.javaClass.simpleName}", "Reintentar")
            }
        }
    }

    private fun instalarActualizacion() {
        val apk = apkListo ?: return
        if (!Actualizador.puedeInstalar(this)) {
            textoActualizar(
                "Android necesita tu permiso: activa «Permitir desde esta fuente» y vuelve a la app.",
                "Continuar"
            )
            esperandoPermiso = true
            Actualizador.pedirPermiso(this)
            return
        }
        textoActualizar("Abriendo el instalador de Android…", "Instalar", cargando = false)
        Actualizador.instalar(this, apk)
    }

    private fun estado(texto: String, tipo: Tipo, cargando: Boolean = false) {
        runOnUiThread {
            val color = ContextCompat.getColor(this, when (tipo) { Tipo.OK -> R.color.ok; Tipo.ERROR -> R.color.error; Tipo.INFO -> R.color.acento })
            estadoTexto.text = texto
            iconoEstado.setImageResource(when (tipo) { Tipo.OK -> R.drawable.ic_check_circle; Tipo.ERROR -> R.drawable.ic_error; Tipo.INFO -> R.drawable.ic_info })
            iconoEstado.setColorFilter(color)
            tarjetaEstado.strokeColor = if (tipo == Tipo.INFO) ContextCompat.getColor(this, R.color.vidrio_borde) else color
            progreso.activo = cargando
            progreso.visibility = if (cargando) View.VISIBLE else View.GONE
        }
    }

    private fun confirmarConVibracion() {
        window.decorView.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        )
    }

    // ---------- Entrada del link ----------

    private fun leerIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val texto = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val url = Regex("https?://\\S+").find(texto)?.value ?: texto.trim()
        if (url.isEmpty()) return
        linkInput.setText(url)
        chipCompartido.visibility = View.VISIBLE
        irA(Pestana.ESCANEAR, avisar = false)
        // Si ya hay permiso de cámara, abre el visor directamente: un toque menos
        if (openCvListo && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) empezar()
        else estado("Recibido. Pulsa Empezar a escanear y apunta al marcador.", Tipo.INFO)
    }

    private fun pegar() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (t.isEmpty()) estado("El portapapeles está vacío.", Tipo.ERROR)
        else { linkInput.setText(t); chipCompartido.visibility = View.GONE; estado("Pegado.", Tipo.OK) }
    }

    /** Devuelve el contenido (link o texto) si hay; si no, marca el campo con un error. */
    private fun linkValido(): String? {
        val l = linkInput.text.toString().trim()
        if (!esLink(l) && l.codePointCount(0, l.length) > MAX_TEXTO) {
            linkLayout.error = "Máximo $MAX_TEXTO caracteres"
            estado("El texto es muy largo: máximo $MAX_TEXTO caracteres.", Tipo.ERROR)
            return null
        }
        if (l.isEmpty()) {
            linkLayout.error = "Falta el link o texto que quieres enviar"
            estado("Primero pega o comparte el link o texto.", Tipo.ERROR)
            return null
        }
        return l
    }

    // ---------- Cámara y lectura del marcador ----------

    private fun empezar() {
        if (linkValido() == null) return
        if (!openCvListo) return estado("El lector del marcador no está disponible. Usa la opción Código.", Tipo.ERROR)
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
            reposo.visibility = View.GONE
            vista.visibility = View.VISIBLE
            visor.colorMarco = ContextCompat.getColor(this, R.color.acento)
            visor.visibility = View.VISIBLE
            visor.escaneando = true
            btnEscanear.text = "Detener"
            estado("Buscando el marcador… mantén el móvil firme a unos 20–40 cm.", Tipo.INFO)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun detenerCamara() {
        escaneando = false
        proveedor?.unbindAll()
        if (!::vista.isInitialized) return
        visor.escaneando = false
        visor.visibility = View.GONE
        vista.visibility = View.GONE
        reposo.visibility = View.VISIBLE
        btnEscanear.text = "Empezar a escanear"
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
                        runOnUiThread {
                            visor.colorMarco = ContextCompat.getColor(this, R.color.ok)
                            confirmarConVibracion()
                            visor.postDelayed({ detenerCamara() }, 350)   // deja ver el marco en verde un instante
                            enviar(codigo, "Marcador leído")
                        }
                    }
                }
            } finally {
                mat.release()
            }
        } finally {
            imagen.close()
        }
    }

    // ---------- Código escrito a mano ----------

    private fun enviarPorCodigo() {
        val digitos = codigoInput.text.toString().filter { it.isDigit() }
        val codigo = digitos.toLongOrNull()
        if (digitos.isEmpty() || codigo == null || codigo > 33_554_431L) {
            codigoLayout.error = if (digitos.isEmpty()) "Escribe el código" else "Código no válido (máximo 33 554 431)"
            return
        }
        if (linkValido() == null) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(codigoInput.windowToken, 0)
        enviar(codigo.toInt(), "Código escrito")
    }

    // ---------- Envío ----------

    /** Es un link si no tiene espacios y empieza por http(s):// o parece un dominio (algo.com, www.algo.com/ruta). Si no, es texto. */
    private fun esLink(s: String): Boolean =
        Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(s) || Regex("^[\\w-]+(\\.[\\w-]+)*\\.[a-z]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE).matches(s)

    private fun enviar(codigo: Int, origen: String) {
        val base = SERVIDOR
        val contenido = linkInput.text.toString().trim()
        if (contenido.isEmpty()) return estado("Primero pega o comparte el link o texto.", Tipo.ERROR)
        val comoLink = esLink(contenido)
        estado("$origen ($codigo). Enviando…", Tipo.INFO, cargando = true)
        btnEnviarCodigo.isEnabled = false

        Thread {
            try {
                val c = URL("$base/api/send").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(JSONObject().put("code", codigo).put(if (comoLink) "url" else "text", contenido).toString().toByteArray()) }
                val http = c.responseCode
                val cuerpo = (if (http < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
                if (http == 200) {
                    estado("Enviado. Mira la otra pantalla.", Tipo.OK)
                    runOnUiThread { confirmarConVibracion() }
                } else {
                    estado(runCatching { JSONObject(cuerpo).getString("error") }.getOrDefault("Error $http"), Tipo.ERROR)
                }
            } catch (e: Exception) {
                estado("No pude conectar con el servidor: ${e.message}", Tipo.ERROR)
            } finally {
                runOnUiThread { btnEnviarCodigo.isEnabled = true }
            }
        }.start()
    }
}
