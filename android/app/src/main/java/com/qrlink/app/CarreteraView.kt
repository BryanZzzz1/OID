package com.qrlink.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Cargador de rayas de advertencia: franja negra de borde blanco con rayas diagonales que avanzan.
 * Es la misma barra que se ve en la web mientras se abre el link.
 */
class CarreteraView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val d = resources.displayMetrics.density
    private val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
    private val raya = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F4F1.toInt() }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * d; color = 0xFFF4F4F1.toInt() }
    /** Tono de las franjas según el tema de color elegido. */
    fun colorear(c: Int) { raya.color = c; borde.color = c; invalidate() }

    private val rect = RectF()
    private val raya_ = Path()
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
            duration = 1100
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
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        c.drawRect(rect, fondo)

        c.save()
        c.clipRect(rect)
        // Rayas inclinadas 45°: cada periodo (16 dp) tiene una raya blanca de 8 dp; al avanzar un periodo encajan sin saltos
        val periodo = 16f * d
        val ancho = periodo / 2f
        var x = -h - periodo + t * periodo
        while (x < w + h) {
            raya_.reset()
            raya_.moveTo(x, h)
            raya_.lineTo(x + h, 0f)
            raya_.lineTo(x + h + ancho, 0f)
            raya_.lineTo(x + ancho, h)
            raya_.close()
            c.drawPath(raya_, raya)
            x += periodo
        }
        c.restore()

        c.drawRect(rect, borde)
    }

    override fun onDetachedFromWindow() {
        animador?.cancel()
        super.onDetachedFromWindow()
    }
}
