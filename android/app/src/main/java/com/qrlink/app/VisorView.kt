package com.qrlink.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/** Marco del visor: oscurece lo que queda fuera, dibuja las esquinas y una línea que recorre el cuadro mientras escanea. */
class VisorView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val d = resources.displayMetrics.density
    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val esquinas = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3f * d; strokeCap = Paint.Cap.ROUND }

    private val cuadro = RectF()
    private val fuera = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private var progreso = 0f
    private var animador: ValueAnimator? = null

    /** Color del marco y de la línea (azul al escanear, verde al acertar). */
    var colorMarco: Int = 0xFF60A5FA.toInt()
        set(v) { field = v; esquinas.color = v; recalcularLinea(); invalidate() }

    init { esquinas.color = colorMarco }

    /** Enciende o apaga la animación de la línea. */
    var escaneando: Boolean = false
        set(v) {
            field = v
            if (v) animar() else { animador?.cancel(); animador = null }
            invalidate()
        }

    private fun animar() {
        animador?.cancel()
        animador = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1700
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { progreso = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val lado = minOf(w, h) * 0.74f
        cuadro.set((w - lado) / 2f, (h - lado) / 2f, (w + lado) / 2f, (h + lado) / 2f)
        fuera.reset()
        fuera.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        fuera.addRoundRect(cuadro, 18f * d, 18f * d, Path.Direction.CW)
        recalcularLinea()
    }

    private fun recalcularLinea() {
        if (cuadro.isEmpty) return
        val transparente = colorMarco and 0x00FFFFFF
        linea.shader = LinearGradient(
            cuadro.left, 0f, cuadro.right, 0f,
            intArrayOf(transparente, colorMarco, transparente), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(c: Canvas) {
        if (cuadro.isEmpty) return
        c.drawPath(fuera, scrim)

        val largo = cuadro.width() * 0.16f
        val m = esquinas.strokeWidth / 2f
        val l = cuadro.left + m; val t = cuadro.top + m; val r = cuadro.right - m; val b = cuadro.bottom - m
        val rad = 18f * d
        // Cada esquina: un tramo vertical, una curva y un tramo horizontal
        for ((sx, sy, x, y) in listOf(
            arrayOf(1f, 1f, l, t), arrayOf(-1f, 1f, r, t), arrayOf(1f, -1f, l, b), arrayOf(-1f, -1f, r, b)
        )) {
            val p = Path()
            p.moveTo(x, y + sy * largo)
            p.lineTo(x, y + sy * rad)
            p.quadTo(x, y, x + sx * rad, y)
            p.lineTo(x + sx * largo, y)
            c.drawPath(p, esquinas)
        }

        if (escaneando) {
            val y = cuadro.top + 12f * d + progreso * (cuadro.height() - 24f * d)
            c.drawLine(cuadro.left + 14f * d, y, cuadro.right - 14f * d, y, linea)
        }
    }

    override fun onDetachedFromWindow() {
        animador?.cancel()
        super.onDetachedFromWindow()
    }
}
