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

    private fun colorAttr(a: Int): Int { val tv = android.util.TypedValue(); theme.resolveAttribute(a, tv, true); return tv.data }

    /** Temas de color (solo cambian el tono, no el diseño): nombre, tono y estilo. */
    private val temas = listOf(
        Triple("Blanco", 0xFFF4F4F1.toInt(), R.style.Theme_QRLink), Triple("Rosa", 0xFFFF6FB5.toInt(), R.style.Theme_QRLink_Rosa),
        Triple("Rojo", 0xFFFF7A70.toInt(), R.style.Theme_QRLink_Rojo), Triple("Púrpura", 0xFFC9A0FF.toInt(), R.style.Theme_QRLink_Purpura),
        Triple("Limón", 0xFFD8FF3D.toInt(), R.style.Theme_QRLink_Limon), Triple("Cian", 0xFF5CEBFF.toInt(), R.style.Theme_QRLink_Cian),
        Triple("Naranja", 0xFFFFA94D.toInt(), R.style.Theme_QRLink_Naranja),
        // Blanco como principal; el color acentúa líneas, etiquetas y franjas
        Triple("Blanco y rosa", 0xFFFF6FB5.toInt(), R.style.Theme_QRLink_BRosa), Triple("Blanco y rojo", 0xFFFF7A70.toInt(), R.style.Theme_QRLink_BRojo),
        Triple("Blanco y púrpura", 0xFFC9A0FF.toInt(), R.style.Theme_QRLink_BPurpura), Triple("Blanco y limón", 0xFFD8FF3D.toInt(), R.style.Theme_QRLink_BLimon),
        Triple("Blanco y cian", 0xFF5CEBFF.toInt(), R.style.Theme_QRLink_BCian), Triple("Blanco y naranja", 0xFFFFA94D.toInt(), R.style.Theme_QRLink_BNaranja),
        Triple("Claro", 0xFF0B0B0E.toInt(), R.style.Theme_QRLink_Claro),             // colores invertidos: fondo blanco y letras negras
        Triple("Claro rosa", 0xFFFF6FB5.toInt(), R.style.Theme_QRLink_ClaroRosa), Triple("Claro rojo", 0xFFFF7A70.toInt(), R.style.Theme_QRLink_ClaroRojo),
        Triple("Claro púrpura", 0xFFC9A0FF.toInt(), R.style.Theme_QRLink_ClaroPurpura), Triple("Claro limón", 0xFFD8FF3D.toInt(), R.style.Theme_QRLink_ClaroLimon),
        Triple("Claro cian", 0xFF5CEBFF.toInt(), R.style.Theme_QRLink_ClaroCian), Triple("Claro naranja", 0xFFFFA94D.toInt(), R.style.Theme_QRLink_ClaroNaranja))
    private fun esDuo(i: Int) = i in 7..12
    private fun esClaro(i: Int) = i >= 13
    /** Muestra de un tema: un color, blanco+color (acento) o blanco+tono oscuro (temas claros). */
    private fun muestra(i: Int, lado: Int, grueso: Boolean): View {
        val t = temas[i]
        val d = resources.displayMetrics.density
        val v = View(this)
        v.layoutParams = android.widget.LinearLayout.LayoutParams(lado, lado).apply { marginEnd = (10 * d).toInt(); bottomMargin = (10 * d).toInt() }
        val colores = when {
            esDuo(i) -> intArrayOf(0xFFF4F4F1.toInt(), 0xFFF4F4F1.toInt(), t.second, t.second)
            esClaro(i) -> intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), t.second, t.second)
            else -> intArrayOf(t.second, t.second)
        }
        v.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colores).apply {
            setStroke(if (grueso) (3 * d).toInt() else (1 * d).toInt(), if (grueso) 0xFF888888.toInt() else 0x66888888)
        }
        v.contentDescription = "Color ${t.first}"
        return v
    }

    /** En Ajustes un botón muestra el tema actual y abre una ventana con todas las paletas (no se ven a la vez en pantalla). */
    private fun montarTemas() {
        val boton = findViewById<MaterialButton>(R.id.btnColor)
        boton.text = "Color: ${temas[temaGuardado()].first}"
        boton.setOnClickListener { dialogoColores() }
    }

    private fun dialogoColores() {
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val dp = resources.displayMetrics.density
        val raiz = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setBackgroundResource(R.drawable.bg_dialogo); setPadding((18 * dp).toInt(), (18 * dp).toInt(), (18 * dp).toInt(), (8 * dp).toInt()) }
        fun titulo(t: String) = TextView(this, null, 0, R.style.Etiqueta).apply { text = t; setPadding(0, (if (raiz.childCount == 0) 0 else 6), 0, (8 * dp).toInt()) }
        val grupos = listOf("Un color" to 0..6, "Blanco y color" to 7..12, "Claros" to 13..19)
        grupos.forEach { (nombre, rango) ->
            raiz.addView(titulo(nombre))
            val fila = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
            val filas = mutableListOf(fila)
            rango.forEachIndexed { k, i ->
                if (k > 0 && k % 5 == 0) filas.add(android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL })
                val v = muestra(i, (40 * dp).toInt(), i == temaGuardado())
                v.setOnClickListener {
                    if (i != temaGuardado()) { getSharedPreferences("oid", Context.MODE_PRIVATE).edit().putInt("tema", i).apply(); d.dismiss(); recreate() } else d.dismiss()
                }
                filas.last().addView(v)
            }
            filas.forEach { raiz.addView(it) }
        }
        d.setContentView(raiz)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.7f)
        }
        d.show()
    }

    /** Ventana flotante con el mismo tema de color que la pantalla (si no, usaría el tema de diálogo por defecto y los colores no coincidirían). */
    private fun dialogoTema(): Dialog = Dialog(this, temas[temaGuardado()].third).apply { window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }

    private fun temaGuardado() = getSharedPreferences("oid", Context.MODE_PRIVATE).getInt("tema", 0).coerceIn(0, temas.size - 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(temas[temaGuardado()].third)          // antes de crear las vistas: el tema define el tono de todo
        super.onCreate(savedInstanceState)
        // Pantalla completa: las barras de Android son transparentes y dejan ver el fondo de la app
        enableEdgeToEdge(
            statusBarStyle = if (esClaro(temaGuardado())) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = if (esClaro(temaGuardado())) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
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
        progreso.colorear(colorAttr(R.attr.oidFranja)); progresoActualizar.colorear(colorAttr(R.attr.oidFranja))
        montarTemas()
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
        val activo = colorAttr(R.attr.oidTinta)   // la pestaña activa es un bloque blanco: icono y texto en negro
        val apagado = colorAttr(R.attr.oidSuave)
        listOf(navEscanear to Pestana.ESCANEAR, navCodigo to Pestana.CODIGO, navAjustes to Pestana.AJUSTES).forEach { (v, t) ->
            val on = t == p
            val grupo = v as android.view.ViewGroup
            v.setBackgroundResource(if (on) R.drawable.bg_menu_activo else 0)
            (grupo.getChildAt(0) as ImageView).setColorFilter(if (on) activo else apagado)
            (grupo.getChildAt(1) as TextView).setTextColor(if (on) activo else apagado)
        }
        findViewById<View>(R.id.navRecibir).let { r -> val g = r as android.view.ViewGroup; (g.getChildAt(0) as ImageView).setColorFilter(apagado); (g.getChildAt(1) as TextView).setTextColor(apagado) }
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
            val color = when (tipo) { Tipo.OK, Tipo.INFO -> colorAttr(R.attr.oidAcento); Tipo.ERROR -> colorAttr(R.attr.oidError) }
            estadoTexto.text = texto
            iconoEstado.setImageResource(when (tipo) { Tipo.OK -> R.drawable.ic_check_circle; Tipo.ERROR -> R.drawable.ic_error; Tipo.INFO -> R.drawable.ic_info })
            iconoEstado.setColorFilter(color)
            tarjetaEstado.strokeColor = if (tipo == Tipo.INFO) colorAttr(R.attr.oidLinea) else color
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
        val d = dialogoTema()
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

    /** Web -> móvil: se escribe el código largo que enseña la web; la app descarga el envío, lo descifra y ofrece guardarlo en Descargas. */
    private fun dialogoRecibir() {
        val d = dialogoTema()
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

        // Estados del botón principal: Recibir (pide el código) -> Descargar (guarda en Descargas) -> Abrir
        var accion: (() -> Unit)? = null
        fun ocupado(si: Boolean) = runOnUiThread { carga.visibility = if (si) View.VISIBLE else View.INVISIBLE; ir.isEnabled = !si }
        fun aviso(t: String, error: Boolean = false) = runOnUiThread {
            msg.text = t; msg.setTextColor(if (error) colorAttr(R.attr.oidError) else colorAttr(R.attr.oidSuave)); msg.visibility = View.VISIBLE
        }
        fun boton(t: String, a: (() -> Unit)?) = runOnUiThread { ir.text = t; accion = a }

        fun preparar(codigo: String) {
            ocupado(true); resultado.visibility = View.GONE; msg.visibility = View.GONE
            hilo.execute {
                try {
                    aviso("Derivando la clave…")
                    val of = Cifrado.derivarOferta(codigo)
                    aviso("Buscando el envío…")
                    val r = http("GET", "/api/oferta?id=${of.id}", espera = 60000)
                    if (r.codigo == 404) { aviso("No hay nada con ese código. Revisa que esté bien escrito y que no hayan pasado 2 minutos.", true); return@execute ocupado(false) }
                    if (r.codigo != 200) { aviso(mensajeDe(r), true); return@execute ocupado(false) }
                    val o = JSONObject(r.cuerpo)
                    val rec = try { Cifrado.descifrarOferta(of, o.getString("iv"), o.getString("ct")) }
                    catch (e: Exception) { aviso("No se pudo descifrar: el código no corresponde o el envío fue alterado.", true); return@execute ocupado(false) }
                    val meta = JSONObject(String(rec.meta))
                    val k = meta.optString("k")
                    if (k == "text") {
                        val t = meta.getString("v")
                        runOnUiThread { resultado.text = t; resultado.visibility = View.VISIBLE }
                        http("POST", "/api/oferta", """{"id":"${of.id}","ack":true}""".toByteArray())
                        aviso("Texto recibido (${t.codePointCount(0, t.length)} caracteres). Mantén pulsado para copiarlo.")
                        return@execute ocupado(false)
                    }
                    if (k != "file" && k != "big") { aviso("Llegó algo que esta versión no entiende. Actualiza la app.", true); return@execute ocupado(false) }
                    val nombre = nombreSeguro(meta.optString("n", "archivo"))
                    val tipo = meta.optString("t", "application/octet-stream")
                    val tam = if (k == "big") meta.optLong("s") else rec.datos.size.toLong()
                    runOnUiThread {
                        resultado.text = "$nombre\n$tipo · ${formatoTam(tam)}" + (if (k == "big" && meta.optInt("z") == 1) "\nViaja comprimido y se descomprime al guardarlo" else "")
                        resultado.visibility = View.VISIBLE
                    }
                    aviso("Listo para descargar. Pulsa Descargar para guardarlo en Descargas/OID.")
                    boton("Descargar") {
                        ocupado(true)
                        hilo.execute {
                            try {
                                val salida = salidaDescargas(nombre, tipo)
                                val (sha, escritos) = salida.flujo.use { out ->
                                    if (k == "file") {
                                        out.write(rec.datos)
                                        Pair(sha256(rec.datos), rec.datos.size.toLong())
                                    } else {
                                        val clave = java.util.Base64.getDecoder().decode(meta.getString("y"))
                                        Grande.recibirFlujo(meta.getInt("c"), meta.getString("g"), clave, meta.optInt("z") == 1,
                                            { i ->
                                                val rt = http("GET", "/api/trozo?id=${meta.getString("g")}&i=$i", espera = 60000)
                                                if (rt.codigo != 200) throw java.io.IOException(mensajeDe(rt))
                                                val j = JSONObject(rt.cuerpo); Pair(j.getString("iv"), j.getString("ct"))
                                            }, out) { i, n -> aviso("Descargando ${i + 1} de $n…") }
                                    }
                                }
                                val esperado = meta.optString("h")
                                if (esperado.isNotEmpty() && esperado != sha) { salida.borrar(); aviso("El archivo llegó dañado (la huella no coincide). No se guardó.", true); return@execute ocupado(false) }
                                runCatching {
                                    if (k == "big") http("POST", "/api/trozo", """{"id":"${meta.getString("g")}","n":${meta.getInt("c")},"ack":true}""".toByteArray())
                                    http("POST", "/api/oferta", """{"id":"${of.id}","ack":true}""".toByteArray())   // ya está en el móvil: se borra del servidor
                                }
                                aviso("Guardado en ${salida.donde}: $nombre (${formatoTam(escritos)}). Huella SHA-256 verificada.")
                                val uri = salida.uri
                                boton(if (uri != null) "Abrir" else "Listo") {
                                    if (uri == null) d.dismiss() else try {
                                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (e: Exception) { aviso("No hay una app para abrir este tipo de archivo. Búscalo en Descargas/OID.", true) }
                                }
                                ocupado(false)
                            } catch (e: Exception) { aviso("No se pudo descargar: ${e.message}", true); ocupado(false) }
                        }
                    }
                    ocupado(false)
                } catch (e: Exception) { aviso("Error: ${e.message}", true); ocupado(false) }
            }
        }
        ir.setOnClickListener {
            val a = accion
            if (a != null) return@setOnClickListener a()
            val codigo = Cifrado.normalizarCodigo(campo.text.toString())
            if (codigo == null) { capa.error = "Son 10 letras y números (sin O, I, 0 ni 1)"; return@setOnClickListener }
            capa.error = null
            preparar(codigo)
        }
        campo.addTextChangedListener(object : TextWatcher {          // si cambia el código, se vuelve a empezar
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (accion != null) { accion = null; ir.text = "Recibir"; resultado.visibility = View.GONE; msg.visibility = View.GONE } }
        })
        d.show()
    }

    private class SalidaDescargas(val flujo: java.io.OutputStream, val donde: String, val uri: Uri?, val borrar: () -> Unit)

    /** Descargas/OID con MediaStore (Android 10+). En versiones anteriores, la carpeta propia de la app. */
    private fun salidaDescargas(nombre: String, tipo: String): SalidaDescargas {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, tipo)
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/OID")
            }
            val u = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("No se pudo crear el archivo")
            val o = contentResolver.openOutputStream(u) ?: throw java.io.IOException("No se pudo escribir")
            return SalidaDescargas(o.buffered(), "Descargas/OID", u) { runCatching { contentResolver.delete(u, null, null) } }
        }
        val dir = File(getExternalFilesDir(null), "recibidos").apply { mkdirs() }
        val f = File(dir, nombre)
        return SalidaDescargas(f.outputStream().buffered(), "Android/data/$packageName/files/recibidos", null) { f.delete() }
    }

    /** Solo el nombre (sin rutas ni caracteres raros), para que el archivo no pueda escribirse fuera de Descargas. */
    private fun nombreSeguro(n: String): String {
        val limpio = n.substringAfterLast('/').substringAfterLast('\\').filter { it.code >= 32 && it !in "<>:\"|?*" }.trim().trimStart('.')
        return limpio.take(120).ifEmpty { "archivo" }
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
        // No se envían programas: pesan mucho y gastan el servicio gratuito. Documentos, imágenes y texto sí.
        if (Regex("\\.(apk|apks|xapk|aab|exe|msi|msix|dmg|pkg|deb|rpm|jar|bat|cmd|com|scr|ps1|vbs|sh|dll|lnk|reg|appimage)$", RegexOption.IGNORE_CASE).containsMatchIn(nombre)) {
            quitarArchivo()
            return estado("No se envían programas (APK, EXE…). Elige un documento, una imagen o un texto.", Tipo.ERROR)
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
            visor.colorMarco = if (esClaro(temaGuardado())) 0xFFF4F4F1.toInt() else colorAttr(R.attr.oidAcento)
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
                            visor.colorMarco = if (esClaro(temaGuardado())) 0xFFF4F4F1.toInt() else colorAttr(R.attr.oidAcento)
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

    /** Sube un archivo grande en trozos cifrados (comprimidos si conviene) y devuelve el manifiesto que irá en el sobre de extremo a extremo. */
    private fun subirGrande(a: Elegido, codigo: Int, maximo: Long): JSONObject {
        val azar = java.security.SecureRandom()
        val id = ByteArray(16).also { azar.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val clave = ByteArray(32).also { azar.nextBytes(it) }
        val comprimir = Grande.conviene(a.nombre, a.tipo)
        var leido = 0L
        val r = (contentResolver.openInputStream(a.uri) ?: throw IllegalStateException("No pude abrir el archivo.")).use { ent ->
            Grande.enviarFlujo(ent, comprimir, clave, id, maximo, { i, iv, ct ->
                estado("Subiendo ${formatoTam(leido)}${if (a.tam > 0) " de ${formatoTam(a.tam)}" else ""}${if (comprimir) " (comprimiendo)" else ""}…", Tipo.INFO, cargando = true)
                var intento = 0
                while (true) {
                    val rr = try { http("POST", "/api/trozo", """{"id":"$id","i":$i,"iv":"$iv","ct":"$ct","code":$codigo}""".toByteArray(), espera = 120000) } catch (ex: java.io.IOException) { null }
                    if (rr != null && (rr.codigo == 200 || rr.codigo == 409)) break          // 409: el trozo ya había llegado
                    if (rr != null && rr.codigo in 400..499) throw IllegalStateException(mensajeDe(rr))
                    if (++intento >= 3) throw IllegalStateException(rr?.let { mensajeDe(it) } ?: "Se cortó la conexión al subir.")
                }
            }, { n -> leido = n })
        }
        if (r.original == 0L) throw IllegalStateException("El archivo está vacío.")
        return JSONObject().put("k", "big").put("g", id).put("c", r.trozos).put("y", java.util.Base64.getEncoder().encodeToString(clave))
            .put("z", if (r.comprimido) 1 else 0).put("s", r.original).put("n", a.nombre).put("t", a.tipo).put("m", a.modificado).put("h", r.sha256)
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
                val lim = runCatching { JSONObject(http("GET", "/api/limites").cuerpo) }.getOrNull()
                val limite = lim?.optInt("archivo", 1_000_000) ?: 1_000_000
                val grande = lim?.optLong("grande", 0L) ?: 0L          // máximo de archivos grandes (en trozos); 0 = el servidor no los admite
                val rc = http("GET", "/api/clave?code=$codigo")
                if (rc.codigo != 200) return@Thread estado(mensajeDe(rc), Tipo.ERROR)
                val pub = JSONObject(rc.cuerpo).optString("pub").takeIf { it.isNotEmpty() && it != "null" }

                // 2) Qué se envía
                var datos = ByteArray(0)
                val meta: JSONObject = when (tipoEnvio) {
                    "file" -> {
                        val e = elegido!!
                        // Las imágenes grandes se convierten a WebP; el resto, si no cabe en un solo sobre, se sube comprimido y en trozos
                        if (!e.tipo.startsWith("image/") && grande > 0 && (e.tam < 0 || e.tam > limite)) {
                            if (pub == null) return@Thread estado("Esa pantalla es de una versión antigua que no cifra. Recarga la web e inténtalo de nuevo.", Tipo.ERROR)
                            subirGrande(e, codigo, grande)
                        } else prepararArchivo(e, limite).also { datos = it.second }.first
                    }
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
