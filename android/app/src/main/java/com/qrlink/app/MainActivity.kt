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
import android.widget.Toast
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
    private lateinit var chipContenido: Chip

    // Qué se va a enviar. AUTO decide solo entre link y texto; el menú "+" permite elegirlo a mano.
    private enum class Modo { AUTO, LINK, TEXTO, ARCHIVO }
    private var modo = Modo.AUTO
    private class Elegido(val uri: Uri, val nombre: String, val tam: Long, val tipo: String, val modificado: Long)
    private var archivo: Elegido? = null
    private var tipoPedido: Array<String> = arrayOf("*/*")
    private var destinoArchivo: ((Uri) -> Unit)? = null      // si una ventana pide el archivo, lo recibe ella en vez de la pantalla principal
    private val elegirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val destino = destinoArchivo; destinoArchivo = null
        if (uri != null) { if (destino != null) destino(uri) else fijarArchivo(uri) }
    }
    private val TIPOS_PELIGROSOS = Regex("(?i)application/(vnd\\.android\\.package-archive|x-msdownload|x-msdos-program|x-sh|x-shellscript|x-executable|x-dosexec|java-archive|x-apple-diskimage|x-msi|vnd\\.microsoft\\.portable-executable)")
    private val TOPE_GRANDE = 52_000_000L
    /** Tipos que la app acepta abrir con otra app (por extensión): documentos y texto; fotos solo para verlas. El resto se guarda y no se abre desde aquí. */
    private fun tipoPorExtension(nombre: String): String? = when (nombre.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "txt" -> "text/plain"; "csv" -> "text/csv"
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"
        else -> null
    }
    private val EJECUTABLES = Regex("\\.(apk|apks|xapk|aab|exe|msi|msix|dmg|pkg|deb|rpm|jar|bat|cmd|com|scr|ps1|vbs|sh|dll|lnk|reg|appimage)$", RegexOption.IGNORE_CASE)

    /** Nombre, tamaño, tipo y fecha de un archivo elegido con el selector de Android. */
    private fun describirUri(uri: Uri): Elegido {
        var nombre = "archivo"; var tam = -1L; var modificado = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { nombre = c.getString(it) ?: nombre }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { tam = c.getLong(it) }
                }
            }
        }
        runCatching { contentResolver.query(uri, arrayOf("last_modified"), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) modificado = c.getLong(0) } }
        return Elegido(uri, nombre, tam, contentResolver.getType(uri) ?: "application/octet-stream", modificado)
    }
    private enum class Pestana { ENVIAR, OFRECER, RECIBIR, AJUSTES }
    private lateinit var paginaEnviar: View
    private lateinit var paginaAjustes: View
    private lateinit var paginaOfrecer: View
    private lateinit var paginaRecibir: View
    private lateinit var navRecibir: View
    private lateinit var navOfrecer: View
    private var escaneoRecibir = false      // la cámara lee el marcador de quien envía para recibir (en vez de enviar)
    private lateinit var menu: View
    private lateinit var navEnviar: View
    private lateinit var navAjustes: View
    private var pestana = Pestana.ENVIAR
    private lateinit var vista: PreviewView
    private lateinit var visor: VisorView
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
    private var ultimoSurco = ""
    private var aciertosSurco = 0
    private var aciertos = 0
    private var openCvListo = false

    private val pedirCamara = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) mostrarEscaner() else estado("Sin permiso de cámara no se puede escanear. Puedes usar la opción Código.", Tipo.ERROR)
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
        irA(Pestana.ENVIAR, avisar = false)
        if (!openCvListo) estado("No se pudo cargar el lector del marcador en este dispositivo. Escribe el código.", Tipo.ERROR)
        leerIntent(intent)
        leerAtajo(intent)
    }

    // ---------- Widgets: accesos rápidos desde la pantalla de inicio ----------

    private var atajo: String? = null

    private fun leerAtajo(i: Intent?) {
        val a = i?.getStringExtra(Atajos.EXTRA) ?: return
        i.removeExtra(Atajos.EXTRA)           // para que no se repita al girar la pantalla o volver
        atajo = a
        if (hasWindowFocus()) ejecutarAtajo()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) ejecutarAtajo()         // el portapapeles solo se puede leer con la app en primer plano y con foco
    }

    private fun ejecutarAtajo() {
        val a = atajo ?: return
        atajo = null
        when (a) {
            "enviar" -> irA(Pestana.ENVIAR)
            "recibir" -> irA(Pestana.RECIBIR)
            "ofrecer" -> irA(Pestana.OFRECER)
            "escanear" -> { irA(Pestana.RECIBIR, avisar = false); escaneoRecibir = true; empezar() }      // lee marcadores de OID y de canciones de ONX
            "pegar" -> {
                irA(Pestana.ENVIAR, avisar = false)
                pegar()
                if (linkInput.text.toString().isNotBlank()) elegirComoEnviar()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        leerIntent(intent)
        leerAtajo(intent)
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
        chipContenido = findViewById(R.id.chipContenido)
        paginaEnviar = findViewById(R.id.paginaEnviar)
        paginaAjustes = findViewById(R.id.paginaAjustes)
        paginaOfrecer = findViewById(R.id.paginaOfrecer)
        paginaRecibir = findViewById(R.id.paginaRecibir)
        navRecibir = findViewById(R.id.navRecibir)
        navOfrecer = findViewById(R.id.navOfrecer)
        menu = findViewById(R.id.menu)
        navEnviar = findViewById(R.id.navEnviar)
        findViewById<View>(R.id.urlCopiar).setOnClickListener {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("OID", SERVIDOR))
            Toast.makeText(this, "Dirección copiada", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.urlNavegador).setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SERVIDOR)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { Toast.makeText(this, "No se encontró un navegador.", Toast.LENGTH_LONG).show() }
        }
        findViewById<TextView>(R.id.urlWeb).let { u ->      // la dirección de la web con el texto en degradado (del color del tema a un tono más suave)
            u.post {
                val w = u.paint.measureText(u.text.toString())
                u.paint.shader = android.graphics.LinearGradient(0f, 0f, w, 0f, intArrayOf(colorAttr(R.attr.oidAcento), (colorAttr(R.attr.oidSuave) and 0x00FFFFFF) or 0x40000000), null, android.graphics.Shader.TileMode.CLAMP)
                u.invalidate()
            }
        }
        navAjustes = findViewById(R.id.navAjustes)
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

        estado("Pega o comparte un link o texto y elige cómo conectar.", Tipo.INFO)
    }

    private fun configurarEventos() {
        findViewById<View>(R.id.btnAnadir).setOnClickListener { dialogoAnadir() }
        findViewById<View>(R.id.btnEnviarMarcador).setOnClickListener { escaneoRecibir = false; empezar() }      // si falta qué enviar, avisa en vez de abrir la cámara
        chipArchivo.setOnCloseIconClickListener { quitarArchivo() }
        chipContenido.setOnCloseIconClickListener { quitarArchivo(); linkInput.setText(""); chipCompartido.visibility = View.GONE; estado("Pega o elige qué enviar.", Tipo.INFO) }
        linkInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { linkLayout.error = null }
            override fun afterTextChanged(s: Editable?) { refrescarContenido() }
        })

        navOfrecer.setOnClickListener { irA(Pestana.OFRECER) }
        montarOfrecer()
        montarRecibir()
        navEnviar.setOnClickListener { irA(Pestana.ENVIAR) }
        navAjustes.setOnClickListener { irA(Pestana.AJUSTES) }
        navRecibir.setOnClickListener { irA(Pestana.RECIBIR) }
        findViewById<View>(R.id.btnTutorial).setOnClickListener { mostrarTutorial() }
        findViewById<View>(R.id.btnFaq).setOnClickListener { mostrarFaq() }
        findViewById<View>(R.id.btnWeb).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SERVIDOR)))
        }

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
        paginaEnviar.visibility = if (p == Pestana.ENVIAR) View.VISIBLE else View.GONE
        paginaRecibir.visibility = if (p == Pestana.RECIBIR) View.VISIBLE else View.GONE
        paginaOfrecer.visibility = if (p == Pestana.OFRECER) View.VISIBLE else View.GONE
        paginaAjustes.visibility = if (p == Pestana.AJUSTES) View.VISIBLE else View.GONE
        detenerCamara()
        val activo = colorAttr(R.attr.oidTinta)   // la pestaña activa es un bloque blanco: icono y texto en negro
        val apagado = colorAttr(R.attr.oidSuave)
        listOf(navEnviar to Pestana.ENVIAR, navOfrecer to Pestana.OFRECER, navRecibir to Pestana.RECIBIR, navAjustes to Pestana.AJUSTES).forEach { (v, t) ->
            val on = t == p
            val grupo = v as android.view.ViewGroup
            v.setBackgroundResource(if (on) R.drawable.bg_menu_activo else 0)
            (grupo.getChildAt(0) as ImageView).setColorFilter(if (on) activo else apagado)
            (grupo.getChildAt(1) as TextView).setTextColor(if (on) activo else apagado)
        }
        if (avisar) when (p) {
            Pestana.ENVIAR -> estado("Pega o elige qué enviar, y luego envía con el marcador o con el código.", Tipo.INFO)
            Pestana.OFRECER, Pestana.RECIBIR, Pestana.AJUSTES -> {}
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
            // Solo archivos que otra app comparte de verdad (content://). Nunca file:// ni los del propio proveedor de esta app.
            if (compartido.scheme != "content" || compartido.authority == "$packageName.fileprovider") return
            fijarArchivo(compartido)
            irA(Pestana.ENVIAR, avisar = false)
            if (archivo != null) elegirComoEnviar()
            return
        }
        val texto = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val url = Regex("https?://\\S+").find(texto)?.value ?: texto.trim()
        if (url.isEmpty()) return
        quitarArchivo(); modo = Modo.AUTO
        linkInput.setText(url)
        chipCompartido.visibility = View.VISIBLE
        irA(Pestana.ENVIAR, avisar = false)
        elegirComoEnviar()      // antes de abrir nada, se elige cómo enviarlo: marcador (cámara) o código
    }

    /** Vista que aparece al compartir algo desde otra app hacia OID: marcador (abre la cámara) o código (se escribe el número de la web). */
    private fun elegirComoEnviar() {
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_como_enviar)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.8f)
        }
        val a = archivo
        val t = linkInput.text.toString().trim().replace(Regex("\\s+"), " ")
        d.findViewById<TextView>(R.id.comResumen).text =
            if (a != null) "Archivo: ${a.nombre}" + (if (a.tam >= 0) " · ${formatoTam(a.tam)}" else "")
            else (if (esLink(t)) "Link: " else "Texto: ") + t.take(80) + if (t.length > 80) "…" else ""
        d.findViewById<TutorialDemoView>(R.id.comDemoMarcador).escena = 1
        d.findViewById<TutorialDemoView>(R.id.comDemoCodigo).escena = 7
        val opciones = d.findViewById<View>(R.id.comOpciones)
        val cajaCodigo = d.findViewById<View>(R.id.comCodigoBox)
        d.findViewById<View>(R.id.comMarcador).setOnClickListener { d.dismiss(); escaneoRecibir = false; empezar() }       // solo abre el escáner de marcador
        d.findViewById<View>(R.id.comCodigo).setOnClickListener { opciones.visibility = View.GONE; cajaCodigo.visibility = View.VISIBLE }
        d.findViewById<View>(R.id.comVolver).setOnClickListener { cajaCodigo.visibility = View.GONE; opciones.visibility = View.VISIBLE }
        d.findViewById<View>(R.id.comCerrar).setOnClickListener { d.dismiss() }
        d.findViewById<View>(R.id.comUrlCopiar).setOnClickListener {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("OID", SERVIDOR))
            Toast.makeText(this, "Dirección copiada", Toast.LENGTH_SHORT).show()
        }
        d.findViewById<View>(R.id.comUrlAbrir).setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SERVIDOR)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { Toast.makeText(this, "No se encontró un navegador.", Toast.LENGTH_LONG).show() }
        }
        val capa = d.findViewById<TextInputLayout>(R.id.comCodigoLayout)
        val campo = d.findViewById<TextInputEditText>(R.id.comCodigoInput)
        campo.addTextChangedListener(object : TextWatcher {
            private var editando = false
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editando || s == null) return
                editando = true; capa.error = null
                val f = s.toString().filter { it.isDigit() }.take(8).reversed().chunked(3).joinToString(" ").reversed()
                if (f != s.toString()) s.replace(0, s.length, f)
                editando = false
            }
        })
        fun enviarCodigo() {
            val dig = campo.text.toString().filter { it.isDigit() }
            val n = dig.toLongOrNull()
            if (dig.isEmpty() || n == null || n > 33_554_431L) { capa.error = if (dig.isEmpty()) "Escribe el número que muestra la web" else "Código no válido (máximo 33 554 431)"; return }
            d.dismiss()
            codigoInput.setText(dig)
            enviarPorCodigo()
        }
        d.findViewById<View>(R.id.comEnviarCodigo).setOnClickListener { enviarCodigo() }
        campo.setOnEditorActionListener { _, _, _ -> enviarCodigo(); true }
        d.show()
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

    /** Ventana «¿Qué quieres enviar?»: reemplaza la barra de escribir. Pegar, link, texto, imagen, PDF u otro archivo. */
    private fun dialogoAnadir() {
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_anadir)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.8f)
        }
        fun al(id: Int, f: () -> Unit) = d.findViewById<View>(id).setOnClickListener { d.dismiss(); f() }
        al(R.id.anPegar) { pegar() }
        al(R.id.anLink) { dialogoTexto(comoLink = true) }
        al(R.id.anTexto) { dialogoTexto() }
        al(R.id.anImagen) { pedirArchivo(arrayOf("image/*")) }
        al(R.id.anPdf) { pedirArchivo(arrayOf("application/pdf")) }
        al(R.id.anOtro) { pedirArchivo(arrayOf("*/*")) }
        d.findViewById<View>(R.id.anCerrar).setOnClickListener { d.dismiss() }
        d.show()
    }

    /** Muestra debajo del botón lo que se va a enviar (link o texto); los archivos tienen su propio indicador. */
    private fun refrescarContenido() {
        val t = linkInput.text.toString().trim()
        if (archivo != null || t.isEmpty()) { chipContenido.visibility = View.GONE; return }
        val una = t.replace(Regex("\\s+"), " ")
        chipContenido.text = (if (esLink(t)) "Link: " else "Texto: ") + una.take(44) + if (una.length > 44) "…" else ""
        chipContenido.visibility = View.VISIBLE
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

    private fun fijarTexto(t: String) {
        quitarArchivo()
        modo = Modo.TEXTO
        linkInput.setText(t)
        linkLayout.hint = "Texto (toca para editar)"
        linkInput.isFocusable = false
        linkInput.isFocusableInTouchMode = false
        linkInput.setOnClickListener { if (modo == Modo.TEXTO) dialogoTexto() }
        estado("Texto listo. Pulsa Enviar con marcador o con código.", Tipo.INFO)
    }

    /** Ventana flotante para escribir el texto con comodidad (contador de 2.000 caracteres). */
    private fun dialogoTexto(comoLink: Boolean = false) {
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
        if (comoLink) {
            d.findViewById<TextView>(R.id.dialogoTitulo).text = "Link a enviar"
            capa.hint = "https://…"; capa.isCounterEnabled = false
            campo.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            campo.minLines = 2; campo.maxLines = 4
            if (modo == Modo.LINK) campo.setText(linkInput.text)
        } else if (modo == Modo.TEXTO) campo.setText(linkInput.text)
        campo.setSelection(campo.text?.length ?: 0)
        d.findViewById<View>(R.id.dialogoCancelar).setOnClickListener { d.dismiss() }
        d.findViewById<View>(R.id.dialogoListo).setOnClickListener {
            val t = campo.text.toString().trim()
            if (t.isEmpty()) { capa.error = if (comoLink) "Escribe o pega el link" else "Escribe algo para enviar"; return@setOnClickListener }
            if (comoLink && !esLink(t)) { capa.error = "No parece un link"; return@setOnClickListener }
            if (t.codePointCount(0, t.length) > MAX_TEXTO) { capa.error = "Máximo $MAX_TEXTO caracteres"; return@setOnClickListener }
            if (comoLink) { quitarArchivo(); modo = Modo.LINK; linkInput.setText(t); chipCompartido.visibility = View.GONE; estado("Link listo. Pulsa Enviar con marcador o con código.", Tipo.INFO) }
            else fijarTexto(t)
            d.dismiss()
        }
        d.show()
    }

    /** Panel de una ventana que recibe: indicador de carga, resultado, mensaje y el botón principal (Recibir -> Descargar -> Abrir). */
    private inner class Panel(val cerrar: () -> Unit, val carga: View, val resultado: TextView, val msg: TextView, val ir: MaterialButton) {
        var accion: (() -> Unit)? = null
        fun ocupado(si: Boolean) = runOnUiThread { carga.visibility = if (si) View.VISIBLE else View.INVISIBLE; ir.isEnabled = !si }
        fun aviso(t: String, error: Boolean = false) = runOnUiThread {
            msg.text = t; msg.setTextColor(if (error) colorAttr(R.attr.oidError) else colorAttr(R.attr.oidSuave)); msg.visibility = View.VISIBLE
        }
        fun boton(t: String, a: (() -> Unit)?) = runOnUiThread { ir.text = t; accion = a }
    }

    /**
     * Muestra lo recibido (ya descifrado) en el panel: texto, link, o archivo con botón Descargar (guarda en Descargas/OID) y luego Abrir.
     * [alTerminar] borra el envío del servidor cuando ya está en el móvil (texto: al verlo; archivo: al guardarlo).
     */
    private fun mostrarRecibido(p: Panel, metaBytes: ByteArray, datos: ByteArray, alTerminar: () -> Unit) {
        val meta = JSONObject(String(metaBytes))
        val k = meta.optString("k")
        if (k == "text" || k == "url") {
            val t = meta.getString("v")
            runOnUiThread { p.resultado.text = t; p.resultado.visibility = View.VISIBLE }
            alTerminar()
            if (k == "url" && Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t)) {
                p.aviso("Link recibido. Pulsa Abrir para visitarlo.")
                p.boton("Abrir") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            } else p.aviso("Texto recibido (${t.codePointCount(0, t.length)} caracteres). Mantén pulsado para copiarlo.")
            return p.ocupado(false)
        }
        if (k != "file" && k != "big") { p.aviso("Llegó algo que esta versión no entiende. Actualiza la app.", true); return p.ocupado(false) }
        val nombre = nombreSeguro(meta.optString("n", "archivo"))
        val tipoDeclarado = meta.optString("t", "application/octet-stream")
        if (EJECUTABLES.containsMatchIn(nombre.trimEnd('.', ' ')) || TIPOS_PELIGROSOS.matches(tipoDeclarado)) {
            p.aviso("Llegó un programa o archivo ejecutable ($nombre). Por seguridad la app no lo guarda ni lo abre.", true)
            alTerminar()   // se borra del servidor igualmente
            return p.ocupado(false)
        }
        if (k == "big" && meta.optLong("s") !in 1..TOPE_GRANDE) { p.aviso("El archivo declara un tamaño no válido. No se descargó.", true); return p.ocupado(false) }
        val tipo = tipoPorExtension(nombre) ?: "application/octet-stream"   // el tipo lo decide esta app por la extensión, no el remitente
        val tam = if (k == "big") meta.optLong("s") else datos.size.toLong()
        runOnUiThread {
            p.resultado.text = "$nombre\n$tipo · ${formatoTam(tam)}" + (if (k == "big" && meta.optInt("z") == 1) "\nViaja comprimido y se descomprime al guardarlo" else "")
            p.resultado.visibility = View.VISIBLE
        }
        p.aviso("Listo para descargar. Pulsa Descargar para guardarlo en Descargas/OID.")
        p.boton("Descargar") {
            p.ocupado(true)
            hilo.execute {
                try {
                    val salida = salidaDescargas(nombre, tipo)
                    val (sha, escritos) = salida.flujo.use { out ->
                        if (k == "file") {
                            out.write(datos)
                            Pair(sha256(datos), datos.size.toLong())
                        } else {
                            val clave = java.util.Base64.getDecoder().decode(meta.getString("y"))
                            Grande.recibirFlujo(meta.getInt("c"), meta.getString("g"), clave, meta.optInt("z") == 1,
                                { i ->
                                    val rt = http("GET", "/api/trozo?id=${meta.getString("g")}&i=$i", espera = 60000)
                                    if (rt.codigo != 200) throw java.io.IOException(mensajeDe(rt))
                                    val j = JSONObject(rt.cuerpo); Pair(j.getString("iv"), j.getString("ct"))
                                }, meta.getLong("s"), out) { i, n -> p.aviso("Descargando ${i + 1} de $n…") }
                        }
                    }
                    val esperado = meta.optString("h")
                    if (k == "big" && escritos != meta.getLong("s")) { salida.borrar(); p.aviso("El archivo llegó incompleto. No se guardó.", true); return@execute p.ocupado(false) }
                    if (esperado.isNotEmpty() && esperado != sha) { salida.borrar(); p.aviso("El archivo llegó dañado (la huella no coincide). No se guardó.", true); return@execute p.ocupado(false) }
                    runCatching {
                        if (k == "big") http("POST", "/api/trozo", """{"id":"${meta.getString("g")}","n":${meta.getInt("c")},"ack":true}""".toByteArray())
                        alTerminar()   // ya está en el móvil: se borra del servidor
                    }
                    p.aviso("Guardado en ${salida.donde}: $nombre (${formatoTam(escritos)}). Huella SHA-256 verificada.")
                    val uri = salida.uri
                    p.boton(if (uri != null && tipo != "application/octet-stream") "Abrir" else "Listo") {
                        if (uri == null || tipo == "application/octet-stream") p.cerrar() else try {
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) { p.aviso("No hay una app para abrir este tipo de archivo. Búscalo en Descargas/OID.", true) }
                    }
                    p.ocupado(false)
                } catch (e: Exception) { p.aviso("No se pudo descargar: ${e.message}", true); p.ocupado(false) }
            }
        }
        p.ocupado(false)
    }

    // ---------- Recibir con marcador: este móvil enseña su marcador OID y otro móvil lo escanea (como hace la web) ----------

    /** Estilos del marcador que se excluyen con cada tema porque con poca luz bajaban del 95 % de detección (mismos que en public/tema.js). */
    private fun estilosExcluidos(i: Int) = when (i) { 1, 2, 14, 15 -> "BF"; 3, 6, 16, 19 -> "B"; else -> "" }

    /** Tono de la tinta del marcador con el tema elegido (los temas claros no invierten el marcador: sigue siendo tinta clara sobre silueta oscura). */
    private fun tintaMarcador(i: Int): String = when {
        i == 0 || esDuo(i) || i == 13 -> "#F4F4F1"
        else -> String.format("#%06X", temas[i].second and 0xFFFFFF)
    }

    private val oidJs: String by lazy { assets.open("oid.js").bufferedReader().use { it.readText() } }

    private fun paginaMarcador(codigo: Int, estilo: String, tinta: String, gris: String): String =
        "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>html,body{margin:0;height:100%;background:#fff;overflow:hidden}#q{width:88vw;height:88vw;margin:6vw}</style></head>" +
        "<body><div id=\"q\"></div><script>$oidJs</script><script>oidColor(\"$tinta\",\"$gris\");document.getElementById(\"q\").innerHTML=generarOidSvg($codigo,\"$estilo\");</script></body></html>"

    /** Marcador cuadrado lo más grande posible (ancho de pantalla menos [margenDp] y, como mucho, [maxAlto] de la altura), fijo: sin scroll ni desplazamiento. */
    @android.annotation.SuppressLint("ClickableViewAccessibility", "SetJavaScriptEnabled")
    private fun configurarWeb(web: android.webkit.WebView, margenDp: Int, maxAlto: Double = 0.45) {
        val dm = resources.displayMetrics
        val lado = minOf((dm.widthPixels - margenDp * dm.density).toInt(), (dm.heightPixels * maxAlto).toInt())
        web.layoutParams = web.layoutParams.apply { width = lado; height = lado }
        web.settings.javaScriptEnabled = true      // solo ejecuta el dibujo local (oid.js); no carga nada de la red
        web.settings.allowFileAccess = false; web.settings.allowContentAccess = false
        web.settings.blockNetworkLoads = true
        web.webViewClient = object : android.webkit.WebViewClient() { override fun shouldOverrideUrlLoading(v: android.webkit.WebView?, r: android.webkit.WebResourceRequest?) = true }   // no navega a ningún sitio
        web.setBackgroundColor(Color.WHITE)
        web.isVerticalScrollBarEnabled = false; web.isHorizontalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.setOnTouchListener { _, e -> e.actionMasked == android.view.MotionEvent.ACTION_MOVE }   // no se desliza ni se mueve con el dedo
        web.setOnLongClickListener { true }
    }

    /**
     * Mantiene una sesión con marcador (el papel de la pantalla web): pide la sesión al servidor con una clave pública nueva, dibuja el marcador en [web],
     * lo renueva antes de que caduque y, cuando otro móvil le manda algo cifrado, lo descifra, lo confirma al servidor y llama a [alLlegar]
     * (con null si no se pudo descifrar). Corre en su propio hilo mientras [activo] sea true y termina tras la primera llegada.
     */
    private fun sesionMarcador(web: android.webkit.WebView, numero: TextView, aviso: (String, Boolean) -> Unit, activo: () -> Boolean,
                               espera: String, alLlegar: (Cifrado.RecibidoSesion?) -> Unit) {
        val tema = temaGuardado()
        val tinta = tintaMarcador(tema)
        val gris = if (esDuo(tema)) String.format("#%06X", temas[tema].second and 0xFFFFFF) else "#8A8A8A"
        var estilo = "A"
        Thread {
            var receptor: Cifrado.Receptor? = null
            var codigo = -1; var token = ""; var nacio = 0L
            fun nueva(): Boolean {
                val r = Cifrado.nuevoReceptor()
                val rs = try { http("POST", "/api/session", """{"pub":"${r.pub}"}""".toByteArray()) } catch (e: Exception) { null }
                if (rs == null || rs.codigo != 200) { aviso("Sin conexión, reintentando…", true); return false }
                val j = JSONObject(rs.cuerpo)
                receptor = r; codigo = j.getInt("code"); token = j.getString("token"); nacio = System.currentTimeMillis()
                val permitidos = "ABCDEF".filter { estilosExcluidos(tema).indexOf(it) < 0 }.filter { it.toString() != estilo }
                estilo = permitidos.random().toString()
                val html = paginaMarcador(codigo, estilo, tinta, gris)
                runOnUiThread {
                    if (activo()) { web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null); numero.text = codigo.toString().reversed().chunked(3).joinToString(" ").reversed() }
                }
                aviso(espera, false)
                return true
            }
            fun ack() = runCatching { http("GET", "/api/poll?code=$codigo&token=$token&ack=1") }
            var fallos = 0
            while (activo()) {
                try {
                    if (receptor == null || System.currentTimeMillis() - nacio > 110_000) { if (!nueva()) { Thread.sleep(3000); continue } }
                    val rp = http("GET", "/api/poll?code=$codigo&token=$token")
                    if (rp.codigo == 410) { receptor = null; continue }
                    if (rp.codigo != 200) throw java.io.IOException("poll")
                    if (fallos > 0) { fallos = 0; aviso(espera, false) }
                    val j = JSONObject(rp.cuerpo)
                    if (j.optBoolean("subiendo")) { nacio = System.currentTimeMillis(); aviso("Recibiendo un archivo grande…", false) }
                    val enc = j.optJSONObject("enc")
                    if (enc != null) {
                        aviso("Descifrando…", false)
                        val rec = try { Cifrado.descifrarSesion(receptor!!, codigo, enc.getString("pub"), enc.getString("iv"), enc.getString("ct")) } catch (e: Exception) { null }
                        ack()      // descifrado o no, el servidor ya puede borrarlo
                        if (rec == null) aviso("No se pudo descifrar lo recibido.", true)
                        alLlegar(rec)
                        break
                    }
                    Thread.sleep(2600)
                } catch (e: Exception) {
                    if (!activo()) break
                    fallos++; aviso("Sin conexión, reintentando…", true)
                    Thread.sleep(2600)
                }
            }
        }.start()
    }

    // ---------- Página Recibir: con un código o sin código (escaneando el marcador de quien envía o mostrando el propio) ----------

    @Volatile private var rcVivo = false
    @Volatile private var rcSinScroll = false
    private var rcReiniciar: (() -> Unit)? = null
    private var iniciarPull: ((Int) -> Unit)? = null

    private fun montarRecibir() {
        val capa = findViewById<TextInputLayout>(R.id.rcLayout)
        val campo = findViewById<TextInputEditText>(R.id.rcCodigo)
        val entrada = findViewById<View>(R.id.rcEntrada)
        val opciones = findViewById<View>(R.id.rcOpciones)
        val web = findViewById<android.webkit.WebView>(R.id.rcWeb)
        val numero = findViewById<TextView>(R.id.rcNumero)
        val resultado = findViewById<TextView>(R.id.rcResultado)
        val terminar = findViewById<View>(R.id.rcTerminar)
        val p = Panel({ rcReiniciar?.invoke() }, findViewById(R.id.rcCarga), resultado, findViewById(R.id.rcMsg), findViewById(R.id.rcIr))
        configurarWeb(web, 36, 0.5)
        paginaRecibir.setOnTouchListener { _, _ -> rcSinScroll }      // con el marcador a la vista la página no se desliza

        fun pantallaBrillante(si: Boolean) {
            if (si) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply { screenBrightness = if (si) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
        fun reiniciar() {
            rcVivo = false; rcSinScroll = false
            runOnUiThread {
                entrada.visibility = View.VISIBLE; opciones.visibility = View.VISIBLE
                web.visibility = View.GONE; numero.visibility = View.GONE; resultado.visibility = View.GONE; p.msg.visibility = View.GONE; terminar.visibility = View.GONE
                p.ir.visibility = View.VISIBLE; p.ir.text = "Recibir con el código"; p.accion = null; p.ocupado(false)
                pantallaBrillante(false)
            }
        }
        rcReiniciar = ::reiniciar
        /** Pasa de la pantalla de inicio a una operación en marcha (con o sin marcador a la vista). */
        fun enMarcha(conWeb: Boolean) {
            entrada.visibility = View.GONE; opciones.visibility = View.GONE; terminar.visibility = View.VISIBLE
            resultado.visibility = View.GONE; p.msg.visibility = View.GONE
            web.visibility = if (conWeb) View.VISIBLE else View.GONE
            numero.visibility = if (conWeb) View.VISIBLE else View.GONE
            numero.textSize = 28f
        }
        terminar.setOnClickListener { reiniciar() }

        // Con código
        fun preparar(codigo: String) {
            enMarcha(false); p.ocupado(true)
            hilo.execute {
                try {
                    p.aviso("Derivando la clave…")
                    val of = Cifrado.derivarOferta(codigo)
                    p.aviso("Buscando el envío…")
                    val r = http("GET", "/api/oferta?id=${of.id}", espera = 60000)
                    if (r.codigo == 404) { p.aviso("No hay nada con ese código. Revisa que esté bien escrito y que no hayan pasado 2 minutos.", true); return@execute p.ocupado(false) }
                    if (r.codigo != 200) { p.aviso(mensajeDe(r), true); return@execute p.ocupado(false) }
                    val o = JSONObject(r.cuerpo)
                    val rec = try { Cifrado.descifrarOferta(of, o.getString("iv"), o.getString("ct")) }
                    catch (e: Exception) { p.aviso("No se pudo descifrar: el código no corresponde o el envío fue alterado.", true); return@execute p.ocupado(false) }
                    mostrarRecibido(p, rec.meta, rec.datos) { http("POST", "/api/oferta", """{"id":"${of.id}","ack":true}""".toByteArray()) }
                } catch (e: Exception) { p.aviso("Error: ${e.message}", true); p.ocupado(false) }
            }
        }
        p.ir.setOnClickListener {
            val a = p.accion
            if (a != null) return@setOnClickListener a()
            val codigo = Cifrado.normalizarCodigo(campo.text.toString())
            if (codigo == null) { capa.error = "Son 10 letras y números (sin O, I, 0 ni 1)"; return@setOnClickListener }
            capa.error = null
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(campo.windowToken, 0)
            preparar(codigo)
        }


        // Recibir con marcador: abre el escáner en modo Recibir (lee el marcador de quien ofrece)
        findViewById<View>(R.id.rcEscanear).setOnClickListener { escaneoRecibir = true; empezar() }

        // Sin código: mostrar el marcador propio para que lo escanee quien envía
        findViewById<View>(R.id.rcMostrar).setOnClickListener {
            rcVivo = true; rcSinScroll = true; enMarcha(true); p.ir.visibility = View.GONE; pantallaBrillante(true)
            sesionMarcador(web, numero, { t, e -> p.aviso(t, e) }, { rcVivo }, "Esperando que lo escaneen.") { rec ->
                rcVivo = false; rcSinScroll = false
                if (rec != null) {
                    runOnUiThread { p.ir.visibility = View.VISIBLE; web.visibility = View.GONE; numero.text = "Verificación ${rec.sas}"; numero.textSize = 18f }   // debe verse igual en el móvil que envió
                    mostrarRecibido(p, rec.meta, rec.datos) {}
                }
            }
        }

        // Tras escanear el marcador de quien envía: se pide recibir, se comparan los 4 dígitos y se espera la entrega
        iniciarPull = { codigo ->
            irA(Pestana.RECIBIR, avisar = false)
            rcVivo = true; enMarcha(true); web.visibility = View.GONE; p.ir.visibility = View.GONE
            numero.textSize = 18f; numero.text = "Conectando…"; p.ocupado(true)
            Thread {
                try {
                    val rc = http("GET", "/api/clave?code=$codigo")
                    if (rc.codigo != 200) { p.aviso(mensajeDe(rc), true); return@Thread p.ocupado(false) }
                    val pub = JSONObject(rc.cuerpo).optString("pub").takeIf { it.isNotEmpty() && it != "null" }
                    if (pub == null) { p.aviso("Ese móvil tiene una versión antigua que no cifra. Que actualice la app.", true); return@Thread p.ocupado(false) }
                    val s = Cifrado.cifrar(pub, codigo, Cifrado.empaquetar("""{"k":"want"}""".toByteArray()))
                    val r = http("POST", "/api/send", """{"code":$codigo,"enc":{"pub":"${s.pub}","iv":"${s.iv}","ct":"${s.ct}"}}""".toByteArray())
                    if (r.codigo != 200) { p.aviso(mensajeDe(r), true); return@Thread p.ocupado(false) }
                    runOnUiThread { numero.text = "Verificación ${s.sas}" }
                    p.aviso("Esperando confirmación.")
                    val id = Cifrado.idPull(s.clave)
                    val fin = System.currentTimeMillis() + 120_000
                    while (rcVivo && System.currentTimeMillis() < fin) {
                        val ro = runCatching { http("GET", "/api/oferta?id=$id") }.getOrNull()
                        if (ro != null && ro.codigo == 200) {
                            val o = JSONObject(ro.cuerpo)
                            val rec = try { Cifrado.descifrarOferta(Cifrado.Oferta(id, s.clave), o.getString("iv"), o.getString("ct")) }
                            catch (e: Exception) { p.aviso("No se pudo descifrar lo recibido.", true); return@Thread p.ocupado(false) }
                            runOnUiThread { p.ir.visibility = View.VISIBLE }
                            return@Thread mostrarRecibido(p, rec.meta, rec.datos) { http("POST", "/api/oferta", """{"id":"$id","ack":true}""".toByteArray()) }
                        }
                        Thread.sleep(1500)
                    }
                    if (rcVivo) p.aviso("No confirmaron a tiempo.", true)
                    p.ocupado(false)
                } catch (e: Exception) { p.aviso("Error: ${e.message}", true); p.ocupado(false) }
            }.start()
        }
    }

    // ---------- Página Ofrecer: texto, links y documentos (PDF, Word, Excel) a otro móvil o PC, con código o con marcador ----------

    private val DOCUMENTOS = Regex("\\.(pdf|docx?|xlsx?)$", RegexOption.IGNORE_CASE)
    private val TIPOS_DOCUMENTO = arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    private var ofElegido: Elegido? = null
    @Volatile private var ofVivo = false
    @Volatile private var ofSinScroll = false
    @Volatile private var ofId: String? = null      // oferta ya subida y todavía sin entregar

    /** Qué se envía: un link o un texto (JSON k = url o text) o un documento (pequeño en el sobre; grande en trozos cifrados). */
    private fun prepararContenido(e: Elegido?, texto: String, info: (String) -> Unit): Pair<JSONObject, ByteArray> {
        if (e == null) {
            val esUrl = esLink(texto)
            val v = if (esUrl && !Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(texto)) "https://$texto" else texto
            return Pair(JSONObject().put("k", if (esUrl) "url" else "text").put("v", v), ByteArray(0))
        }
        val lim = runCatching { JSONObject(http("GET", "/api/limites").cuerpo) }.getOrNull()
        val limite = lim?.optInt("archivo", 1_000_000) ?: 1_000_000
        val grande = lim?.optLong("grande", 0L) ?: 0L
        if (grande > 0 && (e.tam < 0 || e.tam > limite)) return Pair(subirGrande(e, null, grande, info), ByteArray(0))
        info("Preparando el documento…")
        return prepararArchivo(e, limite).let { Pair(it.first, it.second) }
    }

    private var terminarOfrecer: (() -> Unit)? = null

    private fun montarOfrecer() {
        val capa = findViewById<TextInputLayout>(R.id.ofLayout)
        val campo = findViewById<TextInputEditText>(R.id.ofTexto)
        val chip = findViewById<TextView>(R.id.ofArchivo)
        val elegir = findViewById<MaterialButton>(R.id.ofElegir)
        val entrada = findViewById<View>(R.id.ofEntrada)
        val resultado = findViewById<View>(R.id.ofResultado)
        val codigoVista = findViewById<TextView>(R.id.ofCodigo)
        val web = findViewById<android.webkit.WebView>(R.id.ofWeb)
        val numero = findViewById<TextView>(R.id.ofNumero)
        val accion = findViewById<MaterialButton>(R.id.ofAccion)
        val p = Panel({ terminarOfrecer?.invoke() }, findViewById(R.id.ofCarga), TextView(this), findViewById(R.id.ofMsg), accion)
        configurarWeb(web, 36, 0.5)
        paginaOfrecer.setOnTouchListener { _, _ -> ofSinScroll }      // con el marcador a la vista la página no se desliza

        fun mostrarArchivo() {
            val e = ofElegido
            chip.visibility = if (e == null) View.GONE else View.VISIBLE
            if (e != null) chip.text = e.nombre + (if (e.tam >= 0) " · ${formatoTam(e.tam)}" else "") + "   (toca para quitar)"
            campo.isEnabled = e == null
            elegir.text = if (e == null) "Elegir PDF, Word o Excel" else "Cambiar de documento"
        }
        mostrarArchivo()
        chip.setOnClickListener { ofElegido = null; mostrarArchivo() }
        elegir.setOnClickListener {
            destinoArchivo = { uri ->
                val e = describirUri(uri)
                if (!DOCUMENTOS.containsMatchIn(e.nombre)) capa.error = "Solo PDF, Word o Excel."
                else { capa.error = null; ofElegido = e; mostrarArchivo() }
            }
            elegirArchivo.launch(TIPOS_DOCUMENTO)
        }

        /** Lo que hay en pantalla, validado; null (con aviso en el campo) si falta algo. */
        fun contenido(): Pair<Elegido?, String>? {
            val e = ofElegido
            val t = campo.text.toString().trim()
            if (e == null && t.isEmpty()) { capa.error = "Escribe algo o elige un documento"; return null }
            if (e == null && t.codePointCount(0, t.length) > MAX_TEXTO) { capa.error = "Máximo $MAX_TEXTO caracteres"; return null }
            capa.error = null
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(campo.windowToken, 0)
            return Pair(e, t)
        }
        fun abrirResultado(conMarcador: Boolean) {
            entrada.visibility = View.GONE; resultado.visibility = View.VISIBLE
            codigoVista.visibility = View.GONE; accion.visibility = View.GONE; p.accion = null
            web.visibility = if (conMarcador) View.VISIBLE else View.GONE
            numero.visibility = if (conMarcador) View.VISIBLE else View.GONE
            numero.textSize = 26f
            p.msg.visibility = View.GONE
            findViewById<View>(R.id.ofIntro).visibility = View.GONE
            ofSinScroll = conMarcador
            ofVivo = true; ofId = null
        }
        /** Espera a que el otro lado descargue la oferta [id] (el servidor la borra al entregarla) o a que caduque. */
        fun esperarEntrega(id: String, consejo: String) {
            val fin = System.currentTimeMillis() + 118_000
            while (ofVivo && ofId != null) {
                val resta = ((fin - System.currentTimeMillis()) / 1000).toInt()
                if (resta <= 0) { ofVivo = false; ofId = null; p.aviso("Caducó. Vuelve a intentarlo.", true); break }
                val r = runCatching { http("GET", "/api/oferta?id=$id&existe=1") }.getOrNull()
                if (r != null && r.codigo == 404 && fin - System.currentTimeMillis() > 3000) { ofVivo = false; ofId = null; p.aviso("Entregado."); break }
                if (r != null && r.codigo == 200) p.aviso("$consejo Caduca en $resta s.")
                Thread.sleep(2000)
            }
        }
        terminarOfrecer = {
            val id = ofId
            if (ofVivo && id != null) Thread { runCatching { http("POST", "/api/oferta", """{"id":"$id","ack":true}""".toByteArray()) } }.start()   // terminar cancela: se borra del servidor
            ofVivo = false; ofId = null
            ofSinScroll = false
            runOnUiThread { findViewById<View>(R.id.ofIntro).visibility = View.VISIBLE; resultado.visibility = View.GONE; entrada.visibility = View.VISIBLE; accion.visibility = View.GONE; p.ocupado(false) }
        }
        findViewById<View>(R.id.ofTerminar).setOnClickListener { terminarOfrecer?.invoke() }
        accion.setOnClickListener { p.accion?.invoke() }

        // Con código: se cifra con 10 caracteres que se escriben en Recibir (otro móvil o web)
        findViewById<View>(R.id.ofBtnCodigo).setOnClickListener {
            val (e, t) = contenido() ?: return@setOnClickListener
            abrirResultado(false); p.ocupado(true)
            Thread {
                try {
                    val (meta, datos) = prepararContenido(e, t) { p.aviso(it) }
                    if (!ofVivo) return@Thread
                    p.aviso("Cifrando…")
                    var codigo = ""; var sobre: Cifrado.Sobre2? = null
                    for (intento in 0 until 3) {
                        codigo = Cifrado.codigoNuevo()
                        val sb = Cifrado.cifrarOferta(codigo, Cifrado.empaquetar(meta.toString().toByteArray(), datos))
                        val r = http("POST", "/api/oferta", """{"id":"${sb.id}","iv":"${sb.iv}","ct":"${sb.ct}"}""".toByteArray(), espera = 60000)
                        if (r.codigo == 409) continue
                        if (r.codigo != 200) throw IllegalStateException(mensajeDe(r))
                        sobre = sb; break
                    }
                    val sb = sobre ?: throw IllegalStateException("No se pudo reservar un código. Inténtalo otra vez.")
                    ofId = sb.id
                    runOnUiThread {
                        codigoVista.text = Cifrado.formatoCodigo(codigo); codigoVista.visibility = View.VISIBLE
                        accion.visibility = View.VISIBLE; accion.text = "Copiar código"
                        p.accion = {
                            val clip = android.content.ClipData.newPlainText("OID", codigo)
                            clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }   // Android 13+: no muestra el código en la vista previa
                            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
                            accion.text = "¡Copiado!"
                        }
                    }
                    p.ocupado(false)
                    esperarEntrega(sb.id, "Escríbelo en Recibir.")
                } catch (ex: Exception) { p.aviso(ex.message ?: "No se pudo preparar el envío.", true); p.ocupado(false) }
            }.start()
        }

        // Con marcador: este móvil enseña su marcador; el otro lo escanea en Recibir, y aquí se confirma con la verificación
        findViewById<View>(R.id.ofBtnMarcador).setOnClickListener {
            val (e, t) = contenido() ?: return@setOnClickListener
            abrirResultado(true); p.ocupado(false)
            sesionMarcador(web, numero, { m, err -> p.aviso(m, err) }, { ofVivo }, "Esperando que lo escaneen.") { rec ->
                if (rec == null) return@sesionMarcador
                val quiere = runCatching { JSONObject(String(rec.meta)).optString("k") == "want" }.getOrDefault(false)
                if (!quiere) { ofVivo = false; return@sesionMarcador p.aviso("Llegó algo inesperado.", true) }
                runOnUiThread { web.visibility = View.GONE; numero.text = "Verificación ${rec.sas}"; numero.textSize = 18f; accion.visibility = View.VISIBLE; accion.text = "Enviar" }
                p.aviso("¿Ve ${rec.sas} el otro móvil? Pulsa Enviar.")
                p.accion = {
                    p.accion = null; p.ocupado(true)
                    Thread {
                        try {
                            val (meta, datos) = prepararContenido(e, t) { p.aviso(it) }
                            if (!ofVivo) return@Thread
                            p.aviso("Cifrando…")
                            val id = Cifrado.idPull(rec.clave)
                            val (iv, ct) = Cifrado.cifrarConClave(rec.clave, Cifrado.empaquetar(meta.toString().toByteArray(), datos))
                            val r = http("POST", "/api/oferta", """{"id":"$id","iv":"$iv","ct":"$ct"}""".toByteArray(), espera = 60000)
                            if (r.codigo != 200) throw IllegalStateException(mensajeDe(r))
                            ofId = id
                            runOnUiThread { accion.visibility = View.GONE }
                            p.ocupado(false)
                            esperarEntrega(id, "Enviado.")
                        } catch (ex: Exception) { p.aviso(ex.message ?: "No se pudo enviar.", true); p.ocupado(false) }
                    }.start()
                }
            }
        }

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
        if (EJECUTABLES.containsMatchIn(nombre)) {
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
        refrescarContenido()
        estado("Archivo listo. Pulsa Enviar con marcador o con código.", Tipo.INFO)
    }

    /** Vuelve al campo normal (link o texto escrito a mano) y suelta el archivo si lo había. */
    private fun quitarArchivo() {
        archivo = null
        modo = Modo.AUTO
        chipArchivo.visibility = View.GONE
        refrescarContenido()
        linkInput.isEnabled = true
        linkInput.isFocusable = true
        linkInput.isFocusableInTouchMode = true
        linkInput.setOnClickListener(null)
        linkLayout.hint = "Link o texto"
        linkInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    // ---------- Cámara y lectura del marcador ----------

    private fun empezar() {
        if (!escaneoRecibir && linkValido() == null) return
        if (!openCvListo) return estado("El lector del marcador no está disponible. Escribe el código.", Tipo.ERROR)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) mostrarEscaner()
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
            ultimoCodigo = -1; aciertos = 0; ultimoSurco = ""; aciertosSurco = 0; escaneando = true
            visor.colorMarco = if (esClaro(temaGuardado())) 0xFFF4F4F1.toInt() else colorAttr(R.attr.oidAcento)
            visor.escaneando = true
            estado("Buscando el marcador… mantén el móvil firme a unos 20–40 cm.", Tipo.INFO)
        }, ContextCompat.getMainExecutor(this))
    }

    private var escaner: Dialog? = null

    /** Escáner a pantalla completa: vista de la cámara, marco de lectura y un botón para cerrar. */
    private fun mostrarEscaner() {
        escaner?.dismiss()
        val d = Dialog(this, temas[temaGuardado()].third)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_escaner)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        vista = d.findViewById(R.id.vista)
        visor = d.findViewById(R.id.visor)
        vista.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        val raiz = d.findViewById<View>(R.id.escanerRaiz)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, ins ->      // el botón y el texto no quedan bajo las barras del sistema
            val b = ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); ins
        }
        val aviso = d.findViewById<TextView>(R.id.escanerAviso)
        val bEnviar = d.findViewById<TextView>(R.id.escanerEnviar)
        val bRecibir = d.findViewById<TextView>(R.id.escanerRecibir)
        fun pintarModo() {
            val claro = 0xFFF4F4F1.toInt()
            val px = resources.displayMetrics.density
            listOf(Triple(bEnviar, !escaneoRecibir, "Enviar"), Triple(bRecibir, escaneoRecibir, "Recibir")).forEach { (b, on, nombre) ->
                b.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (on) claro else Color.TRANSPARENT)      // elegido: bloque lleno; el otro: solo contorno
                    setStroke((2 * px).toInt(), claro)
                }
                b.setTextColor(if (on) Color.BLACK else claro)
                b.text = if (on) "✓ $nombre" else nombre
            }
            aviso.text = if (escaneoRecibir) "Escanea el marcador del que envía" else "Apunta al marcador de la otra pantalla"
        }
        pintarModo()
        bRecibir.setOnClickListener { escaneoRecibir = true; ultimoCodigo = -1; aciertos = 0; pintarModo() }
        bEnviar.setOnClickListener {
            if (linkValido() == null) { aviso.text = "Primero pega o elige qué enviar en la pestaña Enviar"; return@setOnClickListener }
            escaneoRecibir = false; ultimoCodigo = -1; aciertos = 0; pintarModo()
        }
        d.findViewById<View>(R.id.escanerCerrar).setOnClickListener { detenerCamara() }
        d.setOnDismissListener { if (escaner === d) { escaner = null; escaneando = false; proveedor?.unbindAll() } }      // también con el botón Atrás
        escaner = d
        d.show()
        iniciarCamara()
    }

    private fun detenerCamara() {
        escaneando = false
        proveedor?.unbindAll()
        val d = escaner; escaner = null
        d?.dismiss()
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
                if (codigo == null) {
                    val m = OidSurcoDetector.detectar(mat)    // marcador musical «Surco» (canciones y enlaces de ONX)
                    if (m != null) {
                        val clave = "${m.tipo}:${m.id}"
                        if (clave == ultimoSurco) aciertosSurco++ else { ultimoSurco = clave; aciertosSurco = 1 }
                        if (aciertosSurco >= 2 && escaneando) {
                            escaneando = false
                            runOnUiThread {
                                confirmarConVibracion()
                                detenerCamara()
                                if (escaneoRecibir) escaneoRecibir = false
                                marcadorMusical(m)
                            }
                        }
                    }
                }
                if (codigo != null) {
                    if (codigo == ultimoCodigo) aciertos++ else { ultimoCodigo = codigo; aciertos = 1 }
                    if (aciertos >= 2 && escaneando) {          // dos lecturas seguidas iguales: descarta falsos positivos
                        escaneando = false
                        runOnUiThread {
                            visor.colorMarco = if (esClaro(temaGuardado())) 0xFFF4F4F1.toInt() else colorAttr(R.attr.oidAcento)
                            confirmarConVibracion()
                            visor.postDelayed({ detenerCamara() }, 350)   // deja ver el marco en verde un instante
                            if (escaneoRecibir) { escaneoRecibir = false; iniciarPull?.invoke(codigo) } else enviar(codigo, "Marcador leído")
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

    // ---------- Ayuda dentro de la app: tutorial y preguntas frecuentes ----------

    private fun irAPestana(nombre: String?) {
        when (nombre) {
            "ENVIAR" -> irA(Pestana.ENVIAR)
            "OFRECER" -> irA(Pestana.OFRECER)
            "RECIBIR" -> irA(Pestana.RECIBIR)
        }
    }

    /** Tutorial paso a paso. Cada paso con una pestaña tiene un botón «Probar» que cierra el tutorial y te lleva allí. */
    private fun mostrarTutorial() {
        val pasos = AyudaContenido.pasos
        var i = 0
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_tutorial)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), (resources.displayMetrics.heightPixels * 0.88).toInt())
            setDimAmount(0.8f)
        }
        val contador = d.findViewById<TextView>(R.id.tuContador)
        val titulo = d.findViewById<TextView>(R.id.tuTitulo)
        val texto = d.findViewById<TextView>(R.id.tuTexto)
        val demo = d.findViewById<TutorialDemoView>(R.id.tuDemo)
        val probar = d.findViewById<MaterialButton>(R.id.tuProbar)
        val ant = d.findViewById<MaterialButton>(R.id.tuAnterior)
        val sig = d.findViewById<MaterialButton>(R.id.tuSiguiente)
        fun pintar() {
            val p = pasos[i]
            contador.text = "Tutorial · ${i + 1} de ${pasos.size}  " + pasos.indices.joinToString("") { if (it == i) "●" else "○" }
            titulo.text = p.titulo
            demo.escena = i
            texto.text = p.texto
            probar.visibility = if (p.ir != null) View.VISIBLE else View.GONE
            probar.text = p.boton ?: ""
            ant.isEnabled = i > 0; ant.alpha = if (i > 0) 1f else 0.35f
            sig.text = if (i == pasos.size - 1) "Listo" else "Siguiente"
        }
        probar.setOnClickListener { val dest = pasos[i].ir; d.dismiss(); irAPestana(dest) }
        ant.setOnClickListener { if (i > 0) { i--; pintar() } }
        sig.setOnClickListener { if (i < pasos.size - 1) { i++; pintar() } else d.dismiss() }
        d.findViewById<View>(R.id.tuCerrar).setOnClickListener { d.dismiss() }
        pintar()
        d.show()
    }

    private fun sinAcentos(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Preguntas frecuentes dentro de la app: se tocan para abrir la respuesta, se pueden buscar y algunas llevan a la función. */
    private fun mostrarFaq() {
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_faq)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), (resources.displayMetrics.heightPixels * 0.85).toInt())
            setDimAmount(0.8f)
        }
        val lista = d.findViewById<android.widget.LinearLayout>(R.id.faqLista)
        val vacio = d.findViewById<View>(R.id.faqVacio)
        val dp = resources.displayMetrics.density
        val acento = colorAttr(R.attr.oidAcento); val suave = colorAttr(R.attr.oidSuave); val linea = colorAttr(R.attr.oidLinea)
        val filas = AyudaContenido.preguntas.map { p ->
            val fila = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(0, (10 * dp).toInt(), 0, (10 * dp).toInt()) }
            val q = TextView(this).apply { text = "+  ${p.q}"; setTextColor(acento); textSize = 15f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
            val a = TextView(this).apply { text = p.a; setTextColor(suave); textSize = 14f; setLineSpacing(0f, 1.15f); setPadding((18 * dp).toInt(), (8 * dp).toInt(), 0, 0); visibility = View.GONE }
            fila.addView(q); fila.addView(a)
            if (p.ir != null) {
                val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = p.boton; setTextColor(acento); strokeColor = android.content.res.ColorStateList.valueOf(linea); cornerRadius = 0
                    isAllCaps = true; textSize = 11f; visibility = View.GONE
                    layoutParams = android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (40 * dp).toInt()).apply { topMargin = (8 * dp).toInt(); marginStart = (18 * dp).toInt() }
                    setOnClickListener { d.dismiss(); irAPestana(p.ir) }
                }
                fila.addView(b)
            }
            fila.setOnClickListener {
                val abrir = a.visibility != View.VISIBLE
                a.visibility = if (abrir) View.VISIBLE else View.GONE
                (fila.getChildAt(2) as? View)?.visibility = if (abrir) View.VISIBLE else View.GONE
                q.text = (if (abrir) "−  " else "+  ") + p.q
            }
            lista.addView(fila)
            lista.addView(View(this).apply { setBackgroundColor(linea); layoutParams = android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1) })
            Triple(fila, sinAcentos(p.q + " " + p.a), lista.getChildAt(lista.childCount - 1))
        }
        d.findViewById<TextInputEditText>(R.id.faqBuscar).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val t = sinAcentos(s?.toString().orEmpty().trim())
                var visibles = 0
                filas.forEach { (fila, texto, raya) ->
                    val ok = t.isEmpty() || t.split(" ").all { it.isEmpty() || texto.contains(it) }
                    fila.visibility = if (ok) View.VISIBLE else View.GONE; raya.visibility = fila.visibility
                    if (ok) visibles++
                }
                vacio.visibility = if (visibles == 0) View.VISIBLE else View.GONE
            }
        })
        d.findViewById<View>(R.id.faqCerrar).setOnClickListener { d.dismiss() }
        d.show()
    }

    // ---------- Marcador musical (ONX) ----------

    private val reIdYoutube = Regex("^[A-Za-z0-9_-]{11}$")

    /** Nunca abre nada solo: muestra lo que trae el marcador y pregunta. Solo se envía el ID o el código, ya validados, a la app ONX. */
    private fun marcadorMusical(m: OidSurcoDetector.Lectura) {
        if (!reIdYoutube.matches(m.id)) return estado("Marcador musical no válido.", Tipo.ERROR)
        if (m.tipo == 10) {
            preguntarAbrirOnx("Canción compartida desde ONX", "Se abrirá en la app ONX para escucharla.", "onx://cancion/${m.id}")
            return
        }
        estado("Leyendo el enlace compartido…", Tipo.INFO, cargando = true)
        Thread {
            val resumen = runCatching {
                val r = http("GET", "/api/compartir?c=${m.id}")
                if (r.codigo != 200) throw IllegalStateException(mensajeDe(r))
                val j = JSONObject(r.cuerpo)
                when (j.optString("tipo")) {
                    "cancion" -> "Canción: " + j.optString("t").take(120) + (j.optString("a").takeIf { it.isNotBlank() }?.let { " — " + it.take(80) } ?: "")
                    "busqueda" -> "Búsqueda: " + j.optString("q").take(100)
                    "playlist" -> "Playlist" + (j.optString("n").takeIf { it.isNotBlank() }?.let { ": " + it.take(80) } ?: "") + " (${j.optJSONArray("ids")?.length() ?: 0} canciones)"
                    else -> throw IllegalStateException("Enlace no válido")
                }
            }
            runOnUiThread {
                estado("", Tipo.INFO)
                resumen.onSuccess { preguntarAbrirOnx("Compartido desde ONX", "$it\n\nLo eligió quien lo envió: revisa antes de abrirlo.", "onx://c/${m.id}") }
                    .onFailure { estado(it.message ?: "No se pudo leer el enlace.", Tipo.ERROR) }
            }
        }.start()
    }

    /** Ventana de confirmación con el estilo de OID (bloque con borde, botones rectos), en lugar del diálogo gris de Android. */
    private fun dialogoOid(titulo: String, texto: String, aceptar: String, alAceptar: () -> Unit) {
        val d = dialogoTema()
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(R.layout.dialog_confirmar)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.8f)
        }
        d.findViewById<TextView>(R.id.confTitulo).text = titulo
        d.findViewById<TextView>(R.id.confTexto).text = texto
        d.findViewById<TextView>(R.id.confAceptar).text = aceptar
        d.findViewById<View>(R.id.confCancelar).setOnClickListener { d.dismiss() }
        d.findViewById<View>(R.id.confAceptar).setOnClickListener { d.dismiss(); alAceptar() }
        d.show()
    }

    private fun preguntarAbrirOnx(titulo: String, texto: String, enlace: String) {
        dialogoOid(titulo, texto, "Abrir en ONX") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(enlace)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { estado("No tienes ONX instalado o esta versión no abre estos enlaces todavía. Descárgalo en github.com/BryanZzzz1/ONX.", Tipo.ERROR) }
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
    private fun subirGrande(a: Elegido, codigo: Int?, maximo: Long, info: (String) -> Unit = { estado(it, Tipo.INFO, cargando = true) }): JSONObject {
        val azar = java.security.SecureRandom()
        val id = ByteArray(16).also { azar.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val clave = ByteArray(32).also { azar.nextBytes(it) }
        val comprimir = Grande.conviene(a.nombre, a.tipo)
        var leido = 0L
        val r = (contentResolver.openInputStream(a.uri) ?: throw IllegalStateException("No pude abrir el archivo.")).use { ent ->
            Grande.enviarFlujo(ent, comprimir, clave, id, maximo, { i, iv, ct ->
                info("Subiendo ${formatoTam(leido)}${if (a.tam > 0) " de ${formatoTam(a.tam)}" else ""}${if (comprimir) " (comprimiendo)" else ""}…")
                var intento = 0
                while (true) {
                    val rr = try { http("POST", "/api/trozo", """{"id":"$id","i":$i,"iv":"$iv","ct":"$ct"${if (codigo != null) ""","code":$codigo""" else ""}}""".toByteArray(), espera = 120000) } catch (ex: java.io.IOException) { null }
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
                    return@Thread estado("Esa pantalla es de una versión antigua que no cifra. Recarga la web e inténtalo de nuevo.", Tipo.ERROR)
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
