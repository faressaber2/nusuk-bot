package com.example.nusukbot

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/** Circular progress ring with rounded caps; animates smoothly between values. */
class RingView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var strokeDp = 11f
    var trackColor = 0xFFE0E8E4.toInt()
        set(v) { field = v; invalidate() }
    var progressColor = 0xFF0C6B49.toInt()
        set(v) { field = v; invalidate() }
    /** Optional two-color sweep gradient for the progress arc; overrides progressColor. */
    var gradientColors: IntArray? = null
        set(v) { field = v; invalidate() }

    private var shown = 0f
    private var target = 0f
    private var anim: ValueAnimator? = null

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val prog = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    fun setProgress(p: Float, animate: Boolean) {
        target = p.coerceIn(0f, 1f)
        anim?.cancel()
        if (!animate) {
            shown = target
            invalidate()
            return
        }
        val from = shown
        anim = ValueAnimator.ofFloat(from, target).apply {
            duration = 380
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val sw = strokeDp * resources.displayMetrics.density
        val inset = sw / 2f + resources.displayMetrics.density * 2
        rect.set(inset, inset, width - inset, height - inset)
        track.strokeWidth = sw
        track.color = trackColor
        prog.strokeWidth = sw
        prog.color = progressColor
        val grad = gradientColors
        if (grad != null) {
            val sg = android.graphics.SweepGradient(width / 2f, height / 2f, grad, null)
            val m = android.graphics.Matrix()
            m.setRotate(-90f, width / 2f, height / 2f)
            sg.setLocalMatrix(m)
            prog.shader = sg
        } else {
            prog.shader = null
        }
        canvas.drawArc(rect, 0f, 360f, false, track)
        if (shown > 0f) canvas.drawArc(rect, -90f, 360f * shown, false, prog)
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }
}
