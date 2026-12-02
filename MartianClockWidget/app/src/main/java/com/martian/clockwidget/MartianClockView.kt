package com.martian.clockwidget

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View

/**
 * Live 60fps companion preview View using the exact same MartianClockRenderer
 * and Mars Prime Meridian (MTC / Airy-0) sync used by the widget. Zero sound effects.
 */
class MartianClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var previewLeapChrone: Boolean = false
        set(value) {
            field = value
            leapPreviewStartMs = System.currentTimeMillis()
            invalidate()
        }

    var onStateTick: ((MartianTime.MartianState) -> Unit)? = null

    private var leapPreviewStartMs: Long = System.currentTimeMillis()
    private var running = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val state = if (previewLeapChrone) {
            val elapsedLeap = ((System.currentTimeMillis() - leapPreviewStartMs) / 1000.0) % MartianTime.CHRONE
            MartianTime.fromSolAndSeconds(
                solNumber = 14L,
                totalSecsInSol = MartianTime.SOL_BASE + elapsedLeap,
                gearAngleDeg = (elapsedLeap * 18.0) % 360.0
            )
        } else {
            MartianTime.now()
        }

        MartianClockRenderer.draw(canvas, width.toFloat(), height.toFloat(), state)
        onStateTick?.invoke(state)
    }
}
