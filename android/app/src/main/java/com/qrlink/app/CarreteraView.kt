package com.qrlink.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Cargador con aspecto de carretera: asfalto oscuro, línea central discontinua en movimiento
 * y un tramo iluminado que avanza de lado a lado. Igual que la barra de la web.
 */
class CarreteraView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val d = resources.displayMetrics.density
    private val pista = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF07080B.toInt() }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * d; color = 0x33FFFFFF }
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * d; color = 0x80FFFFFF.toInt()
    }
    private val tramo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66BFDBFE }
    private val cabeza = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }

    private val recorte = Path()
    private val rect = RectF()
    private var t = 0f
    private var animador: ValueAnimator? = null

    /** Enciende o apaga la animación. */
    var activo: Boolean = false
        set(v) {
            if (field == v) return
            field = v
            if (v) arrancar() else { animador?.cancel(); animador = null }
        }

    private fun arrancar() {
        animador?.cancel()
        animador = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, widthSpec), (22f * d).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rect.set(0.5f * d, 0.5f * d, w - 0.5f * d, h - 0.5f * d)
        recorte.reset()
        recorte.addRoundRect(rect, h / 2f, h / 2f, Path.Direction.CW)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return

        c.save()
        c.clipPath(recorte)
        c.drawPath(recorte, pista)

        // Línea central discontinua: avanza hacia la derecha y encaja sin saltos (3 periodos por vuelta)
        val periodo = 30f * d
        linea.pathEffect = DashPathEffect(floatArrayOf(14f * d, 16f * d), -t * periodo * 3f)
        c.drawLine(0f, h / 2f, w, h / 2f, linea)

        // Tramo iluminado que cruza la pista
        val largo = w * 0.38f
        val x0 = -largo + (w + largo * 1.4f) * t
        tramo.shader = LinearGradient(
            x0, 0f, x0 + largo, 0f,
            intArrayOf(0x002563EB, 0xFF3B82F6.toInt(), 0xFF93C5FD.toInt()), floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRoundRect(x0, 3f * d, x0 + largo, h - 3f * d, h / 2f, h / 2f, tramo)
        c.drawCircle(x0 + largo, h / 2f, 8f * d, halo)
        c.drawCircle(x0 + largo, h / 2f, 4.5f * d, cabeza)
        c.restore()

        c.drawRoundRect(rect, h / 2f, h / 2f, borde)
    }

    override fun onDetachedFromWindow() {
        animador?.cancel()
        super.onDetachedFromWindow()
    }
}
