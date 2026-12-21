package com.qrlink.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Dibujos animados del tutorial (todo se pinta aquí, sin imágenes): teléfonos, computadora, marcador, el barrido de la cámara,
 * los datos que viajan y las confirmaciones. [escena] elige cuál se ve; la animación se repite sola.
 */
class TutorialDemoView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    var escena = 0
        set(v) { field = v; invalidate() }

    private var t = 0f
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4600; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }

    private fun color(attr: Int): Int { val tv = TypedValue(); context.theme.resolveAttribute(attr, tv, true); return tv.data }
    private val acento get() = color(R.attr.oidAcento)
    private val suave get() = color(R.attr.oidSuave)
    private val linea get() = color(R.attr.oidLinea)
    private val resalte get() = color(R.attr.oidRelleno)
    private val panel get() = color(R.attr.oidPanel)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    // ---------- Utilidades de dibujo ----------
    private fun fase(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun trazo(col: Int, grosor: Float = 2f) { p.style = Paint.Style.STROKE; p.strokeWidth = grosor * d; p.color = col; p.pathEffect = null }
    private fun lleno(col: Int) { p.style = Paint.Style.FILL; p.color = col; p.pathEffect = null }
    private fun texto(c: Canvas, s: String, x: Float, y: Float, tam: Float, col: Int, centrado: Boolean = true) {
        p.style = Paint.Style.FILL; p.color = col; p.pathEffect = null; p.textSize = tam * d
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); p.textAlign = if (centrado) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(s, x, y, p)
    }

    /** Dibuja un teléfono y devuelve el área de su pantalla. */
    private fun telefono(c: Canvas, cx: Float, cy: Float, w: Float, h: Float): RectF {
        val r = RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        lleno(panel); c.drawRoundRect(r, 7 * d, 7 * d, p)
        trazo(acento); c.drawRoundRect(r, 7 * d, 7 * d, p)
        lleno(linea); c.drawRoundRect(RectF(cx - 8 * d, r.top + 3 * d, cx + 8 * d, r.top + 5 * d), d, d, p)
        return RectF(r.left + 5 * d, r.top + 9 * d, r.right - 5 * d, r.bottom - 6 * d)
    }

    /** Dibuja una computadora (pantalla y base) y devuelve el área de su pantalla. */
    private fun computadora(c: Canvas, cx: Float, cy: Float, w: Float, h: Float): RectF {
        val r = RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2 - 8 * d)
        lleno(panel); c.drawRect(r, p)
        trazo(acento); c.drawRect(r, p)
        c.drawLine(cx, r.bottom, cx, r.bottom + 6 * d, p)
        c.drawLine(cx - w * 0.18f, r.bottom + 7 * d, cx + w * 0.18f, r.bottom + 7 * d, p)
        return RectF(r.left + 4 * d, r.top + 4 * d, r.right - 4 * d, r.bottom - 4 * d)
    }

    /** Un marcador de adorno (cuadrícula de celdas claras sobre bloque oscuro). [sem] cambia el dibujo. */
    private fun marcador(c: Canvas, r: RectF, sem: Int, nota: Boolean = false) {
        val lado = min(r.width(), r.height())
        val b = RectF(r.centerX() - lado / 2, r.centerY() - lado / 2, r.centerX() + lado / 2, r.centerY() + lado / 2)
        lleno(acento); c.drawRoundRect(b, 3 * d, 3 * d, p)
        val n = 5; val cel = lado / (n + 1.6f); val ox = b.centerX() - n * cel / 2; val oy = b.centerY() - n * cel / 2
        for (i in 0 until n) for (j in 0 until n) {
            val on = ((sem * 31 + i * 7 + j * 13 + i * j) % 5) > 1 && !(i == n - 1 && j == n - 1)
            if (on) { lleno(panel); c.drawRect(ox + i * cel + cel * 0.12f, oy + j * cel + cel * 0.12f, ox + (i + 1) * cel - cel * 0.12f, oy + (j + 1) * cel - cel * 0.12f, p) }
        }
        if (nota) { lleno(acento); c.drawCircle(b.centerX(), b.centerY(), lado * 0.2f, p); texto(c, "♪", b.centerX(), b.centerY() + lado * 0.1f, lado / d * 0.26f, panel) }
    }

    private fun barrido(c: Canvas, r: RectF, f: Float) {
        val y = r.top + r.height() * f
        lleno(resalte); p.alpha = 190; c.drawRect(r.left - 3 * d, y - 2 * d, r.right + 3 * d, y + 2 * d, p); p.alpha = 255
        trazo(acento, 1f); c.drawRect(r.left - 3 * d, y - 2 * d, r.right + 3 * d, y + 2 * d, p)
    }

    private fun esquinas(c: Canvas, r: RectF) {
        trazo(acento, 2.5f); val l = 8 * d
        val q = RectF(r.left - 4 * d, r.top - 4 * d, r.right + 4 * d, r.bottom + 4 * d)
        c.drawLine(q.left, q.top, q.left + l, q.top, p); c.drawLine(q.left, q.top, q.left, q.top + l, p)
        c.drawLine(q.right, q.top, q.right - l, q.top, p); c.drawLine(q.right, q.top, q.right, q.top + l, p)
        c.drawLine(q.left, q.bottom, q.left + l, q.bottom, p); c.drawLine(q.left, q.bottom, q.left, q.bottom - l, p)
        c.drawLine(q.right, q.bottom, q.right - l, q.bottom, p); c.drawLine(q.right, q.bottom, q.right, q.bottom - l, p)
    }

    /** Línea de puntos entre dos puntos y un paquete que la recorre según [f] (0 a 1). */
    private fun viaje(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, f: Float, mostrar: Boolean = true) {
        trazo(linea, 2f); p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 5 * d), 0f); c.drawLine(x0, y0, x1, y1, p); p.pathEffect = null
        if (mostrar && f > 0f && f < 1f) {
            val x = x0 + (x1 - x0) * f; val y = y0 + (y1 - y0) * f
            lleno(resalte); c.drawRoundRect(RectF(x - 7 * d, y - 5 * d, x + 7 * d, y + 5 * d), 2 * d, 2 * d, p)
            trazo(acento, 1.5f); c.drawRoundRect(RectF(x - 7 * d, y - 5 * d, x + 7 * d, y + 5 * d), 2 * d, 2 * d, p)
        }
    }

    private fun visto(c: Canvas, cx: Float, cy: Float, r: Float, f: Float) {
        val rr = r * (0.7f + 0.3f * f)
        lleno(resalte); c.drawCircle(cx, cy, rr, p)
        trazo(acento, 2f); c.drawCircle(cx, cy, rr, p)
        val ph = Path().apply { moveTo(cx - rr * 0.45f, cy + rr * 0.02f); lineTo(cx - rr * 0.1f, cy + rr * 0.38f); lineTo(cx + rr * 0.5f, cy - rr * 0.32f) }
        trazo(acento, 2.8f); p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; c.drawPath(ph, p); p.strokeCap = Paint.Cap.BUTT
    }

    private fun tarjeta(c: Canvas, r: RectF, etiqueta: String) {
        lleno(resalte); c.drawRoundRect(r, 3 * d, 3 * d, p)
        trazo(acento, 1.5f); c.drawRoundRect(r, 3 * d, 3 * d, p)
        texto(c, etiqueta, r.centerX(), r.centerY() + 3 * d, 8f, acento)
    }

    // ---------- Escenas ----------
    override fun onDraw(c: Canvas) {
        val k = (height / (150f * d)).coerceAtMost(1f)       // en recuadros bajos todo se dibuja más chico para que quepa
        c.save(); c.scale(k, k)
        val w = width / k; val h = height / k
        val cy = h * 0.46f
        when (escena) {
            0 -> escenaIntro(c, w, h, cy)
            1 -> escenaEnviarWeb(c, w, h, cy)
            2 -> escenaOfrecer(c, w, h, cy)
            3 -> escenaRecibir(c, w, h, cy)
            4 -> escenaOnx(c, w, h, cy)
            5 -> escenaSeguridad(c, w, h, cy)
            7 -> escenaCodigo(c, w, h, cy)
            else -> escenaAjustes(c, w, h, cy)
        }
        c.restore()
    }

    private fun escenaCodigo(c: Canvas, w: Float, h: Float, cy: Float) {
        val pc = computadora(c, w * 0.78f, cy, 100 * d, 74 * d)
        val numero = "1 392 038"
        texto(c, numero, pc.centerX(), pc.centerY() + 5 * d, 12f, acento)
        texto(c, "CÓDIGO", pc.centerX(), pc.top + 11 * d, 7f, suave)
        val tel = telefono(c, w * 0.2f, cy, 54 * d, 84 * d)
        val digitos = numero.filter { it.isDigit() }
        val n = (fase(0.05f, 0.5f) * digitos.length).toInt()
        val cw = tel.width() / 4f
        for (i in 0 until 7) {
            val col = i % 4; val fila = i / 4
            val r = RectF(tel.left + col * cw + 1.5f * d, tel.top + 4 * d + fila * 17 * d, tel.left + (col + 1) * cw - 1.5f * d, tel.top + 18 * d + fila * 17 * d)
            if (i < n) { lleno(acento); c.drawRect(r, p); texto(c, digitos[i].toString(), r.centerX(), r.centerY() + 4 * d, 9f, panel) }
            else { trazo(linea, 1.5f); c.drawRect(r, p) }
        }
        lleno(acento); c.drawRoundRect(RectF(tel.left + 2 * d, tel.bottom - 20 * d, tel.right - 2 * d, tel.bottom - 4 * d), 3 * d, 3 * d, p)
        texto(c, "ENVIAR", tel.centerX(), tel.bottom - 9 * d, 7f, panel)
        viaje(c, w * 0.2f + 30 * d, cy, w * 0.78f - 54 * d, cy, fase(0.52f, 0.8f), mostrar = t in 0.52f..0.8f)
        if (t > 0.8f) visto(c, pc.centerX(), pc.centerY() - 14 * d, 11 * d, fase(0.8f, 0.92f))
        texto(c, if (t < 0.5f) "ESCRIBES EL NÚMERO DE LA WEB" else "ENVIADO", w / 2, h - 6 * d, 9f, suave)
    }

    private fun escenaIntro(c: Canvas, w: Float, h: Float, cy: Float) {
        val tel = telefono(c, w * 0.17f, cy, 46 * d, 76 * d)
        tarjeta(c, RectF(tel.left + 2 * d, tel.centerY() - 9 * d, tel.right - 2 * d, tel.centerY() + 9 * d), listOf("LINK", "TEXTO", "ARCHIVO")[(t * 3).toInt().coerceAtMost(2)])
        val pulso = 1f + 0.06f * sin(t * 2 * PI).toFloat()
        val m = 52 * d * pulso
        marcador(c, RectF(w / 2 - m / 2, cy - m / 2, w / 2 + m / 2, cy + m / 2), 3)
        val pc = computadora(c, w * 0.83f, cy, 62 * d, 54 * d)
        viaje(c, w * 0.17f + 26 * d, cy, w / 2 - 30 * d, cy, fase(0f, 0.45f))
        viaje(c, w / 2 + 30 * d, cy, w * 0.83f - 33 * d, cy, fase(0.5f, 0.95f))
        if (t > 0.95f) visto(c, pc.centerX(), pc.centerY(), 9 * d, 1f)
        texto(c, "LINK · TEXTO · ARCHIVO", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaEnviarWeb(c: Canvas, w: Float, h: Float, cy: Float) {
        val tel = telefono(c, w * 0.2f, cy, 50 * d, 82 * d)
        tarjeta(c, RectF(tel.left + 2 * d, tel.top + 8 * d, tel.right - 2 * d, tel.top + 28 * d), "LINK")
        lleno(acento); c.drawRoundRect(RectF(tel.left + 4 * d, tel.bottom - 22 * d, tel.right - 4 * d, tel.bottom - 4 * d), 3 * d, 3 * d, p)
        texto(c, "ENVIAR", tel.centerX(), tel.bottom - 10 * d, 7f, panel)
        val pc = computadora(c, w * 0.76f, cy, 98 * d, 74 * d)
        val enviado = t > 0.78f
        if (!enviado) {
            marcador(c, RectF(pc.centerX() - 20 * d, pc.centerY() - 20 * d, pc.centerX() + 20 * d, pc.centerY() + 20 * d), 5)
            if (t in 0.08f..0.42f) { val r = RectF(pc.centerX() - 20 * d, pc.centerY() - 20 * d, pc.centerX() + 20 * d, pc.centerY() + 20 * d); esquinas(c, r); barrido(c, r, abs(fase(0.08f, 0.42f) * 2f - 1f)) }
        } else {
            visto(c, pc.centerX(), pc.centerY() - 5 * d, 13 * d, fase(0.78f, 0.9f))
            texto(c, "4 8 2 9", pc.centerX(), pc.bottom - 5 * d, 9f, acento)
        }
        viaje(c, w * 0.2f + 28 * d, cy, w * 0.76f - 54 * d, cy, fase(0.45f, 0.78f), mostrar = t in 0.45f..0.78f)
        texto(c, if (!enviado) (if (t < 0.45f) "ESCANEA EL MARCADOR" else "ENVIANDO…") else "ENTREGADO · COMPARA EL CÓDIGO", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaOfrecer(c: Canvas, w: Float, h: Float, cy: Float) {
        val a = telefono(c, w * 0.2f, cy, 52 * d, 86 * d)
        marcador(c, RectF(a.centerX() - 17 * d, a.top + 4 * d, a.centerX() + 17 * d, a.top + 38 * d), 2)
        texto(c, "OFRECER", a.centerX(), a.bottom - 8 * d, 7f, acento)
        val b = telefono(c, w * 0.8f, cy, 52 * d, 86 * d)
        val objetivo = RectF(a.centerX() - 17 * d, a.top + 4 * d, a.centerX() + 17 * d, a.top + 38 * d)
        if (t in 0.08f..0.42f) { esquinas(c, objetivo); barrido(c, objetivo, abs(fase(0.08f, 0.42f) * 2f - 1f)) }
        lleno(acento); c.drawRoundRect(RectF(b.left + 2 * d, b.top + 4 * d, b.right - 2 * d, b.top + 20 * d), 3 * d, 3 * d, p)
        texto(c, "RECIBIR", b.centerX(), b.top + 15 * d, 7f, panel)
        viaje(c, w * 0.2f + 30 * d, cy, w * 0.8f - 30 * d, cy, fase(0.45f, 0.8f), mostrar = t in 0.45f..0.8f)
        if (t > 0.8f) visto(c, b.centerX(), b.centerY() + 8 * d, 12 * d, fase(0.8f, 0.92f))
        texto(c, "O CON UN CÓDIGO DE 10 CARACTERES", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaRecibir(c: Canvas, w: Float, h: Float, cy: Float) {
        val tel = telefono(c, w * 0.5f, cy, 70 * d, 96 * d)
        val letras = "K7M2PXA9QD"
        val n = (fase(0.05f, 0.6f) * 10).toInt()
        val cw = (tel.width() - 4 * d) / 5f
        for (i in 0 until 10) {
            val col = i % 5; val fila = i / 5
            val x = tel.left + 2 * d + col * cw; val y = tel.top + 6 * d + fila * 20 * d
            val r = RectF(x + 1.5f * d, y, x + cw - 1.5f * d, y + 17 * d)
            if (i < n) { lleno(acento); c.drawRect(r, p); texto(c, letras[i].toString(), r.centerX(), r.centerY() + 4 * d, 9f, panel) }
            else { trazo(linea, 1.5f); c.drawRect(r, p) }
        }
        val f = fase(0.66f, 0.85f)
        if (f > 0f) {
            val ry = tel.top - 20 * d + (tel.top + 48 * d - (tel.top - 20 * d)) * f
            tarjeta(c, RectF(tel.left + 2 * d, ry, tel.right - 2 * d, ry + 22 * d), "ARCHIVO")
        }
        if (t > 0.86f) visto(c, w * 0.5f + 54 * d, cy + 14 * d, 12 * d, fase(0.86f, 0.95f))
        texto(c, if (t < 0.62f) "ESCRIBE EL CÓDIGO…" else "RECIBIDO · COMPARA LAS 4 CIFRAS", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaOnx(c: Canvas, w: Float, h: Float, cy: Float) {
        val pc = computadora(c, w * 0.18f, cy, 70 * d, 56 * d)
        val m = RectF(pc.centerX() - 17 * d, pc.centerY() - 17 * d, pc.centerX() + 17 * d, pc.centerY() + 17 * d)
        marcador(c, m, 4, nota = true)
        if (t in 0.1f..0.45f) { esquinas(c, m); barrido(c, m, abs(fase(0.1f, 0.45f) * 2f - 1f)) }
        val tel = telefono(c, w * 0.5f, cy, 46 * d, 76 * d)
        if (t in 0.45f..0.7f) { lleno(acento); c.drawRoundRect(RectF(tel.left, tel.centerY() - 14 * d, tel.right, tel.centerY() + 14 * d), 3 * d, 3 * d, p); texto(c, "¿ABRIR?", tel.centerX(), tel.centerY() + 3 * d, 7f, panel) }
        else if (t > 0.7f) { lleno(acento); c.drawRoundRect(RectF(tel.left, tel.centerY() - 14 * d, tel.right, tel.centerY() + 14 * d), 3 * d, 3 * d, p); texto(c, "ONX", tel.centerX(), tel.centerY() + 3 * d, 9f, panel) }
        viaje(c, w * 0.5f + 26 * d, cy, w * 0.82f - 18 * d, cy, fase(0.7f, 0.92f), mostrar = t in 0.7f..0.92f)
        // ONX reproduciendo: barras de ecualizador
        val bx = w * 0.82f
        lleno(panel); c.drawRoundRect(RectF(bx - 22 * d, cy - 28 * d, bx + 22 * d, cy + 28 * d), 5 * d, 5 * d, p)
        trazo(acento); c.drawRoundRect(RectF(bx - 22 * d, cy - 28 * d, bx + 22 * d, cy + 28 * d), 5 * d, 5 * d, p)
        val activo = t > 0.8f
        for (i in 0 until 4) {
            val alto = if (activo) (8 + 16 * (0.5f + 0.5f * sin(t * 24f + i * 1.7f))) * d else 6 * d
            lleno(acento); c.drawRect(bx - 16 * d + i * 8.5f * d, cy + 12 * d - alto, bx - 16 * d + i * 8.5f * d + 6 * d, cy + 12 * d, p)
        }
        texto(c, "ONX", bx, cy - 17 * d, 8f, acento)
        texto(c, "SIEMPRE PREGUNTA ANTES DE ABRIR", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaSeguridad(c: Canvas, w: Float, h: Float, cy: Float) {
        val r = RectF(w * 0.06f, cy - 34 * d, w * 0.6f, cy + 34 * d)
        lleno(panel); c.drawRoundRect(r, 5 * d, 5 * d, p); trazo(acento); c.drawRoundRect(r, 5 * d, 5 * d, p)
        texto(c, "LINK RECIBIDO", r.left + 8 * d, r.top + 14 * d, 8f, suave, false)
        lleno(linea); c.drawRect(r.left + 8 * d, r.top + 20 * d, r.right - 12 * d, r.top + 23 * d, p)
        val abrir = RectF(r.left + 8 * d, r.bottom - 26 * d, r.centerX() - 3 * d, r.bottom - 8 * d)
        val descartar = RectF(r.centerX() + 3 * d, r.bottom - 26 * d, r.right - 8 * d, r.bottom - 8 * d)
        val tocaAbrir = t in 0.55f..0.8f
        lleno(if (tocaAbrir) resalte else acento); c.drawRect(abrir, p)
        if (tocaAbrir) { trazo(acento, 2f); c.drawRect(abrir, p) }
        texto(c, "ABRIR", abrir.centerX(), abrir.centerY() + 3 * d, 8f, if (tocaAbrir) acento else panel)
        trazo(acento, 1.5f); c.drawRect(descartar, p)
        texto(c, "DESCARTAR", descartar.centerX(), descartar.centerY() + 3 * d, 7f, acento)
        // dedo que decide
        val f = fase(0.2f, 0.55f)
        val dx = r.right - 6 * d + (abrir.centerX() - (r.right - 6 * d)) * f; val dy = r.bottom + 12 * d + (abrir.centerY() + 4 * d - (r.bottom + 12 * d)) * f
        if (t in 0.2f..0.85f) { lleno(resalte); c.drawCircle(dx, dy, (if (tocaAbrir) 8 else 6) * d, p); trazo(acento, 1.5f); c.drawCircle(dx, dy, (if (tocaAbrir) 8 else 6) * d, p) }
        // candado
        val cx = w * 0.82f
        trazo(acento, 3f); c.drawArc(RectF(cx - 12 * d, cy - 30 * d, cx + 12 * d, cy), 180f, 180f, false, p); c.drawLine(cx - 12 * d, cy - 15 * d, cx - 12 * d, cy - 6 * d, p); c.drawLine(cx + 12 * d, cy - 15 * d, cx + 12 * d, cy - 6 * d, p)
        lleno(acento); c.drawRoundRect(RectF(cx - 20 * d, cy - 8 * d, cx + 20 * d, cy + 26 * d), 4 * d, 4 * d, p)
        lleno(panel); c.drawCircle(cx, cy + 6 * d, 4 * d, p); c.drawRect(cx - 1.5f * d, cy + 6 * d, cx + 1.5f * d, cy + 17 * d, p)
        texto(c, "CIFRADO", cx, cy + 40 * d, 8f, suave)
        texto(c, "NADA SE ABRE SOLO · TÚ DECIDES", w / 2, h - 8 * d, 9f, suave)
    }

    private fun escenaAjustes(c: Canvas, w: Float, h: Float, cy: Float) {
        val tonos = intArrayOf(0xFFD4FF3F.toInt(), 0xFFFF6FB5.toInt(), 0xFF6FD3FF.toInt(), 0xFFFFB347.toInt(), 0xFFB48CFF.toInt())
        val sel = (t * tonos.size).toInt().coerceAtMost(tonos.size - 1)
        val sep = w * 0.13f
        for (i in tonos.indices) {
            val x = w * 0.5f + (i - 2) * sep
            lleno(tonos[i]); c.drawCircle(x, cy - 12 * d, 14 * d, p)
            if (i == sel) { trazo(acento, 3f); c.drawCircle(x, cy - 12 * d, 19 * d, p) }
        }
        texto(c, "COLOR", w * 0.5f, cy + 22 * d, 9f, suave)
        val ax = w * 0.5f; val ay = cy + 42 * d
        trazo(acento, 2.5f); val giro = t * 360f * 2f
        c.drawArc(RectF(ax - 52 * d, ay - 9 * d, ax - 34 * d, ay + 9 * d), giro, 270f, false, p)
        texto(c, "BUSCAR ACTUALIZACIÓN", ax + 14 * d, ay + 4 * d, 8f, acento)
        texto(c, "PREGUNTAS: ESCRIBE UNA PALABRA", w / 2, h - 8 * d, 9f, suave)
    }
}
