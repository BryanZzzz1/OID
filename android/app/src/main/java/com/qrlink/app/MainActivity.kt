package com.qrlink.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.PopupMenu
import java.security.MessageDigest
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
    private lateinit var chipArchivo: Chip

    // Qué se va a enviar. AUTO decide solo entre link y texto; el menú "+" permite elegirlo a mano.
    private enum class Modo { AUTO, LINK, TEXTO, ARCHIVO }
    private var modo = Modo.AUTO
    private class Elegido(val uri: Uri, val nombre: String, val tam: Long, val tipo: String, val modificado: Long)
    private var archivo: Elegido? = null
    private var tipoPedido: Array<String> = arrayOf("*/*")
    private val elegirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) fijarArchivo(uri) }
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
        chipArchivo = findViewById(R.id.chipArchivo)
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
        linkLayout.setStartIconOnClickListener { menuMas() }
        chipArchivo.setOnCloseIconClickListener { quitarArchivo() }
        linkInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { linkLayout.error = null }
            override fun afterTextChanged(s: Editable?) {}
        })

        navEscanear.setOnClickListener { irA(Pestana.ESCANEAR) }
        navCodigo.setOnClickListener { irA(Pestana.CODIGO) }
        navAjustes.setOnClickListener { irA(Pestana.AJUSTES) }
        findViewById<View>(R.id.navRecibir).setOnClickListener { dialogoRecibir() }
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
        @Suppress("DEPRECATION")
        val compartido: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
        if (compartido != null) {
            fijarArchivo(compartido)
            irA(Pestana.ESCANEAR, avisar = false)
            return
        }
        val texto = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val url = Regex("https?://\\S+").find(texto)?.value ?: texto.trim()
        if (url.isEmpty()) return
        quitarArchivo(); modo = Modo.AUTO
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
        else { quitarArchivo(); linkInput.setText(t); chipCompartido.visibility = View.GONE; estado("Pegado.", Tipo.OK) }
    }

    /** Devuelve lo que se va a enviar (o el nombre del archivo) si es válido; si no, marca el campo con un error. */
    private fun linkValido(): String? {
        archivo?.let { return it.nombre }
        val l = linkInput.text.toString().trim()
        if (l.isEmpty()) {
            linkLayout.error = "Falta el link, texto o archivo que quieres enviar"
            estado("Primero pega, escribe o elige qué enviar.", Tipo.ERROR)
            return null
        }
        if (modo == Modo.LINK && !esLink(l)) {
            linkLayout.error = "No parece un link"
            estado("Eso no parece un link. Usa Texto en el menú + si quieres enviarlo como texto.", Tipo.ERROR)
            return null
        }
        if (tipoDeEnvio(l) == "text" && l.codePointCount(0, l.length) > MAX_TEXTO) {
            linkLayout.error = "Máximo $MAX_TEXTO caracteres"
            estado("El texto es muy largo: máximo $MAX_TEXTO caracteres.", Tipo.ERROR)
            return null
        }
        return l
    }

    private fun tipoDeEnvio(l: String): String = when (modo) {
        Modo.LINK -> "url"
        Modo.TEXTO -> "text"
        else -> if (esLink(l)) "url" else "text"
    }

    // ---------- Menú "+": qué enviar ----------

    private fun menuMas() {
        val m = PopupMenu(this, linkLayout, Gravity.START)
        m.menu.add(0, 1, 0, "Link")
        m.menu.add(0, 2, 1, "Texto")
        m.menu.add(0, 3, 2, "Imagen (se convierte a WebP si pesa mucho)")
        m.menu.add(0, 4, 3, "PDF")
        m.menu.add(0, 5, 4, "Otro archivo (ZIP, RAR, APK, EXE…)")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> usarCampo(Modo.LINK, "https://…", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
                2 -> dialogoTexto()
                3 -> pedirArchivo(arrayOf("image/*"))
                4 -> pedirArchivo(arrayOf("application/pdf"))
                else -> pedirArchivo(arrayOf("*/*"))
            }
            true
        }
        m.show()
    }

    private fun usarCampo(nuevo: Modo, pista: String, tipoCampo: Int) {
        quitarArchivo()
        modo = nuevo
        linkLayout.hint = pista
        linkInput.inputType = tipoCampo
        linkInput.maxLines = 3
        linkInput.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(linkInput, InputMethodManager.SHOW_IMPLICIT)
    }

    /** Ventana flotante para escribir el texto con comodidad (contador de 2.000 caracteres). */
    private fun dialogoTexto() {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_texto)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.8f)
        }
        val campo = d.findViewById<TextInputEditText>(R.id.dialogoTexto)
        val capa = d.findViewById<TextInputLayout>(R.id.dialogoLayout)
        if (modo == Modo.TEXTO) campo.setText(linkInput.text)
        campo.setSelection(campo.text?.length ?: 0)
        d.findViewById<View>(R.id.dialogoCancelar).setOnClickListener { d.dismiss() }
        d.findViewById<View>(R.id.dialogoListo).setOnClickListener {
            val t = campo.text.toString().trim()
            if (t.isEmpty()) { capa.error = "Escribe algo para enviar"; return@setOnClickListener }
            if (t.codePointCount(0, t.length) > MAX_TEXTO) { capa.error = "Máximo $MAX_TEXTO caracteres"; return@setOnClickListener }
            quitarArchivo()
            modo = Modo.TEXTO
            linkInput.setText(t)
            linkLayout.hint = "Texto (toca para editar)"
            linkInput.isFocusable = false
            linkInput.isFocusableInTouchMode = false
            linkInput.setOnClickListener { if (modo == Modo.TEXTO) dialogoTexto() }
            estado("Texto listo. Pulsa Empezar a escanear y apunta al marcador.", Tipo.INFO)
            d.dismiss()
        }
        d.show()
    }

    /** Web -> móvil: se escribe el código largo que enseña la web; la app descarga el sobre, lo descifra y lo muestra o lo guarda en Descargas. */
    private fun dialogoRecibir() {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_recibir)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.8f)
        }
        val capa = d.findViewById<TextInputLayout>(R.id.recibirLayout)
        val campo = d.findViewById<TextInputEditText>(R.id.recibirCodigo)
        val carga = d.findViewById<View>(R.id.recibirCarga)
        val resultado = d.findViewById<TextView>(R.id.recibirResultado)
        val msg = d.findViewById<TextView>(R.id.recibirMsg)
        val ir = d.findViewById<MaterialButton>(R.id.recibirIr)
        d.findViewById<View>(R.id.recibirCerrar).setOnClickListener { d.dismiss() }
        ir.setOnClickListener {
            val codigo = Cifrado.normalizarCodigo(campo.text.toString())
            if (codigo == null) { capa.error = "Son 10 letras y números (sin O, I, 0 ni 1)"; return@setOnClickListener }
            capa.error = null; resultado.visibility = View.GONE; msg.visibility = View.GONE
            ir.isEnabled = false; carga.visibility = View.VISIBLE
            fun fin(t: String, error: Boolean) = runOnUiThread {
                carga.visibility = View.INVISIBLE; ir.isEnabled = true
                msg.text = t; msg.setTextColor(ContextCompat.getColor(this, if (error) R.color.error else R.color.suave)); msg.visibility = View.VISIBLE
            }
            hilo.execute {
                try {
                    runOnUiThread { msg.text = "Derivando la clave…"; msg.visibility = View.VISIBLE }
                    val of = Cifrado.derivarOferta(codigo)
                    runOnUiThread { msg.text = "Descargando…" }
                    val r = http("GET", "/api/oferta?id=${of.id}", espera = 60000)
                    if (r.codigo == 404) return@execute fin("No hay nada con ese código. Revisa que esté bien escrito y que no hayan pasado 2 minutos.", true)
                    if (r.codigo != 200) return@execute fin(mensajeDe(r), true)
                    val o = JSONObject(r.cuerpo)
                    runOnUiThread { msg.text = "Descifrando…" }
                    val rec = try { Cifrado.descifrarOferta(of, o.getString("iv"), o.getString("ct")) }
                    catch (e: Exception) { return@execute fin("No se pudo descifrar: el código no corresponde o el envío fue alterado.", true) }
                    val meta = JSONObject(String(rec.meta))
                    if (meta.optString("k") == "text") {
                        val t = meta.getString("v")
                        runOnUiThread { resultado.text = t; resultado.visibility = View.VISIBLE }
                        http("POST", "/api/oferta", """{"id":"${of.id}","ack":true}""".toByteArray())
                        return@execute fin("Texto recibido (${t.codePointCount(0, t.length)} caracteres). Mantén pulsado para copiar.", false)
                    }
                    val nombre = nombreSeguro(meta.optString("n", "archivo"))
                    val esperado = meta.optString("h")
                    if (esperado.isNotEmpty() && esperado != sha256(rec.datos)) return@execute fin("El archivo llegó dañado (la huella no coincide). No se guardó.", true)
                    val donde = guardarEnDescargas(nombre, meta.optString("t", "application/octet-stream"), rec.datos)
                    http("POST", "/api/oferta", """{"id":"${of.id}","ack":true}""".toByteArray())     // ya está en el móvil: se borra del servidor
                    fin("Guardado en $donde: $nombre (${formatoTam(rec.datos.size.toLong())}). Huella SHA-256 verificada.", false)
                } catch (e: Exception) { fin("Error: ${e.message}", true) }
            }
        }
        d.show()
    }

    /** Solo el nombre (sin rutas ni caracteres raros), para que el archivo no pueda escribirse fuera de Descargas. */
    private fun nombreSeguro(n: String): String {
        val limpio = n.substringAfterLast('/').substringAfterLast('\\').filter { it.code >= 32 && it !in "<>:\"|?*" }.trim().trimStart('.')
        return limpio.take(120).ifEmpty { "archivo" }
    }

    /** Descargas/OID con MediaStore (Android 10+). En versiones anteriores, la carpeta propia de la app. Devuelve dónde quedó. */
    private fun guardarEnDescargas(nombre: String, tipo: String, datos: ByteArray): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, tipo)
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/OID")
            }
            val u = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("No se pudo crear el archivo")
            contentResolver.openOutputStream(u)?.use { it.write(datos) } ?: throw java.io.IOException("No se pudo escribir")
            return "Descargas/OID"
        }
        val dir = File(getExternalFilesDir(null), "recibidos").apply { mkdirs() }
        File(dir, nombre).writeBytes(datos)
        return "Android/data/$packageName/files/recibidos"
    }

    private fun pedirArchivo(tipos: Array<String>) { tipoPedido = tipos; elegirArchivo.launch(tipos) }

    private fun formatoTam(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", b / 1024.0)
        else -> String.format(java.util.Locale.US, "%.2f MB", b / 1048576.0)
    }

    private fun fijarArchivo(uri: Uri) {
        var nombre = "archivo"; var tam = -1L; var modificado = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { nombre = c.getString(it) ?: nombre }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { tam = c.getLong(it) }
                }
            }
        }
        runCatching {
            contentResolver.query(uri, arrayOf("last_modified"), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) modificado = c.getLong(0) }
        }
        val tipo = contentResolver.getType(uri) ?: "application/octet-stream"
        archivo = Elegido(uri, nombre, tam, tipo, modificado)
        modo = Modo.ARCHIVO
        linkInput.setText("")
        linkInput.isEnabled = false
        linkLayout.hint = "Archivo elegido"
        chipCompartido.visibility = View.GONE
        chipArchivo.text = if (tam >= 0) "$nombre · ${formatoTam(tam)}" else nombre
        chipArchivo.visibility = View.VISIBLE
        estado("Archivo listo. Pulsa Empezar a escanear y apunta al marcador.", Tipo.INFO)
    }

    /** Vuelve al campo normal (link o texto escrito a mano) y suelta el archivo si lo había. */
    private fun quitarArchivo() {
        archivo = null
        modo = Modo.AUTO
        chipArchivo.visibility = View.GONE
        linkInput.isEnabled = true
        linkInput.isFocusable = true
        linkInput.isFocusableInTouchMode = true
        linkInput.setOnClickListener(null)
        linkLayout.hint = "Link o texto"
        linkInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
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

    private class Respuesta(val codigo: Int, val cuerpo: String)

    private fun http(metodo: String, ruta: String, cuerpo: ByteArray? = null, espera: Int = 10000): Respuesta {
        val c = URL("$SERVIDOR$ruta").openConnection() as HttpURLConnection
        c.requestMethod = metodo; c.connectTimeout = espera; c.readTimeout = espera
        if (cuerpo != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setFixedLengthStreamingMode(cuerpo.size)
            c.outputStream.use { it.write(cuerpo) }
        }
        val codigo = c.responseCode
        val texto = (if (codigo < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        return Respuesta(codigo, texto)
    }

    private fun mensajeDe(r: Respuesta): String = runCatching { JSONObject(r.cuerpo).getString("error") }.getOrDefault("Error ${r.codigo}")

    /** Lee como mucho [max] bytes (para no cargar en memoria un archivo enorme de tamaño desconocido). */
    private fun leerHasta(entrada: java.io.InputStream, max: Int): ByteArray {
        val sal = java.io.ByteArrayOutputStream()
        val buf = ByteArray(65536)
        var total = 0
        while (total < max) {
            val n = entrada.read(buf, 0, minOf(buf.size, max - total))
            if (n < 0) break
            sal.write(buf, 0, n); total += n
        }
        return sal.toByteArray()
    }

    private fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** Lee el archivo elegido; si es una imagen que no cabe, la convierte a WebP. Devuelve (metadatos, bytes). */
    private fun prepararArchivo(a: Elegido, tope: Int): Pair<JSONObject, ByteArray> {
        var nombre = a.nombre; var tipo = a.tipo
        var bytes: ByteArray? = null
        if (a.tam in 0..tope.toLong()) bytes = contentResolver.openInputStream(a.uri)?.use { it.readBytes() }
        else if (a.tam < 0) {
            val leido = contentResolver.openInputStream(a.uri)?.use { leerHasta(it, tope + 1) }
            if (leido != null && leido.size <= tope) bytes = leido
        }
        if (bytes == null) {
            if (!tipo.startsWith("image/")) {
                val peso = if (a.tam >= 0) formatoTam(a.tam) else "demasiado"
                throw IllegalStateException("El archivo pesa $peso y el máximo es ${formatoTam(tope.toLong())}. Para archivos grandes usa otro servicio.")
            }
            estado("Convirtiendo la imagen a WebP…", Tipo.INFO, cargando = true)
            bytes = ImagenWebp.convertir(this, a.uri, tope) ?: throw IllegalStateException("No pude reducir la imagen lo suficiente.")
            nombre = nombre.substringBeforeLast('.', nombre) + ".webp"; tipo = "image/webp"
        }
        if (bytes.isEmpty()) throw IllegalStateException("El archivo está vacío.")
        val meta = JSONObject().put("k", "file").put("n", nombre).put("t", tipo).put("m", a.modificado).put("h", sha256(bytes))
        return Pair(meta, bytes)
    }

    private fun enviar(codigo: Int, origen: String) {
        val elegido = archivo
        val contenido = linkInput.text.toString().trim()
        if (elegido == null && contenido.isEmpty()) return estado("Primero pega, escribe o elige qué enviar.", Tipo.ERROR)
        val tipoEnvio = if (elegido != null) "file" else tipoDeEnvio(contenido)
        estado("$origen ($codigo). Enviando…", Tipo.INFO, cargando = true)
        btnEnviarCodigo.isEnabled = false

        Thread {
            try {
                // 1) Límites del servidor y clave pública de la pantalla (la que ya enseña el marcador)
                val limite = runCatching { JSONObject(http("GET", "/api/limites").cuerpo).getInt("archivo") }.getOrDefault(1_000_000)
                val rc = http("GET", "/api/clave?code=$codigo")
                if (rc.codigo != 200) return@Thread estado(mensajeDe(rc), Tipo.ERROR)
                val pub = JSONObject(rc.cuerpo).optString("pub").takeIf { it.isNotEmpty() && it != "null" }

                // 2) Qué se envía
                var datos = ByteArray(0)
                val meta: JSONObject = when (tipoEnvio) {
                    "file" -> prepararArchivo(elegido!!, limite).also { datos = it.second }.first
                    "url" -> JSONObject().put("k", "url").put("v", if (Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(contenido)) contenido else "https://$contenido")
                    else -> JSONObject().put("k", "text").put("v", contenido)
                }

                // 3) Cifrado de extremo a extremo; sin clave (web antigua) solo se admite texto o link, sin cifrar
                val cuerpo: ByteArray; var sas: String? = null
                if (pub != null) {
                    estado("Cifrando…", Tipo.INFO, cargando = true)
                    val s = Cifrado.cifrar(pub, codigo, Cifrado.empaquetar(meta.toString().toByteArray(), datos))
                    sas = s.sas
                    cuerpo = """{"code":$codigo,"enc":{"pub":"${s.pub}","iv":"${s.iv}","ct":"${s.ct}"}}""".toByteArray()
                } else {
                    if (tipoEnvio == "file") return@Thread estado("Esa pantalla es de una versión antigua que no cifra. Recarga la web e inténtalo de nuevo.", Tipo.ERROR)
                    cuerpo = JSONObject().put("code", codigo).put(if (tipoEnvio == "url") "url" else "text", meta.getString("v")).toString().toByteArray()
                }
                estado("Subiendo ${formatoTam(cuerpo.size.toLong())}…", Tipo.INFO, cargando = true)
                val r = http("POST", "/api/send", cuerpo, espera = 60000)
                if (r.codigo == 200) {
                    estado(if (sas != null) "Enviado y cifrado. Verificación: $sas (debe verse igual en la pantalla)." else "Enviado (sin cifrar: la pantalla es antigua).", Tipo.OK)
                    runOnUiThread { if (modo == Modo.ARCHIVO) quitarArchivo() }
                    runOnUiThread { confirmarConVibracion() }
                } else estado(mensajeDe(r), Tipo.ERROR)
            } catch (e: IllegalStateException) {
                estado(e.message ?: "No se pudo preparar el envío.", Tipo.ERROR)
            } catch (e: Exception) {
                estado("No pude conectar con el servidor: ${e.message}", Tipo.ERROR)
            } finally {
                runOnUiThread { btnEnviarCodigo.isEnabled = true }
            }
        }.start()
    }
}
