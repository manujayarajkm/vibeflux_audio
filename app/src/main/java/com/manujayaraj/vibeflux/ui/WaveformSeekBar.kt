package com.manujayaraj.vibeflux.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

class WaveformSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var max: Long = 100L
        set(value) {
            field = value.coerceAtLeast(1L)
            invalidate()
        }

    var progress: Long = 0L
        set(value) {
            field = value.coerceIn(0L, max)
            invalidate()
        }

    var onProgressChangeListener: ((progress: Long, fromUser: Boolean) -> Unit)? = null
    var onTrackingTouchListener: ((isTracking: Boolean) -> Unit)? = null

    // Dynamic Stellio colors
    private var playedColorStart: Int = Color.parseColor("#00E5FF")
    private var playedColorEnd: Int = Color.parseColor("#7C4DFF")
    private var unplayedColor: Int = Color.parseColor("#26FFFFFF")
    private var cursorColor: Int = Color.WHITE

    /** Call this when a new track's palette is available */
    fun applyStellioColors(vibrant: Int, accent: Int) {
        playedColorStart = vibrant
        playedColorEnd = accent
        cursorColor = vibrant
        invalidate()
    }

    /** Reset to default cyan/purple on fallback */
    fun resetToDefaultColors() {
        playedColorStart = Color.parseColor("#00E5FF")
        playedColorEnd = Color.parseColor("#7C4DFF")
        cursorColor = Color.WHITE
        invalidate()
    }

    // Waveform visual configuration
    private val barCount = 52
    private val barWidth = 4.5f
    private val barGap = 4.5f
    private val cornerRadius = 2.5f

    private val waveFractions = FloatArray(barCount) { i ->
        val base = (sin(i * 0.28) * 0.38 + 0.55).toFloat()
        val jitter = ((i * 7) % 5) * 0.05f
        (base + jitter).coerceIn(0.2f, 1.0f)
    }

    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#00E5FF")
    }

    private val unplayedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#26FFFFFF")
        style = Paint.Style.FILL
    }

    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val rect = RectF()

    fun setWaveformSeed(seed: Long) {
        val random = Random(seed)
        for (i in 0 until barCount) {
            val base = (sin(i * 0.25 + seed % 10) * 0.35 + 0.55).toFloat()
            val noise = random.nextFloat() * 0.3f
            waveFractions[i] = (base + noise).coerceIn(0.18f, 1.0f)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val totalBarSpace = barWidth + barGap
        val contentWidth = barCount * totalBarSpace - barGap
        val startX = (width - contentWidth) / 2f
        val centerY = height / 2f
        val maxBarHeight = height * 0.80f

        val progressFraction = progress.toFloat() / max.toFloat()
        val currentProgressX = startX + progressFraction * contentWidth

        // Build a gradient shader for played bars
        val playedGradient = LinearGradient(
            startX, 0f, startX + contentWidth, 0f,
            playedColorStart, playedColorEnd,
            Shader.TileMode.CLAMP
        )
        playedPaint.shader = playedGradient
        unplayedPaint.color = unplayedColor
        cursorPaint.color = cursorColor

        for (i in 0 until barCount) {
            val x = startX + i * totalBarSpace
            val barH = waveFractions[i] * maxBarHeight
            val top = centerY - barH / 2f
            val bottom = centerY + barH / 2f

            rect.set(x, top, x + barWidth, bottom)

            when {
                x + barWidth <= currentProgressX -> {
                    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, playedPaint)
                }
                x < currentProgressX -> {
                    // Unplayed part
                    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, unplayedPaint)
                    // Clip to played portion
                    canvas.save()
                    canvas.clipRect(x, top, currentProgressX, bottom)
                    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, playedPaint)
                    canvas.restore()
                }
                else -> {
                    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, unplayedPaint)
                }
            }
        }

        // Glowing Cursor
        if (progressFraction in 0.0f..1.0f) {
            val cursorRect = RectF(
                currentProgressX - 2.5f,
                centerY - maxBarHeight * 0.6f,
                currentProgressX + 2.5f,
                centerY + maxBarHeight * 0.6f
            )
            canvas.drawRoundRect(cursorRect, 2.5f, 2.5f, cursorPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val totalBarSpace = barWidth + barGap
        val contentWidth = barCount * totalBarSpace - barGap
        val startX = (width - contentWidth) / 2f

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                onTrackingTouchListener?.invoke(true)
                updateProgressFromTouch(event.x, startX, contentWidth)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateProgressFromTouch(event.x, startX, contentWidth)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent.requestDisallowInterceptTouchEvent(false)
                updateProgressFromTouch(event.x, startX, contentWidth)
                onTrackingTouchListener?.invoke(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateProgressFromTouch(touchX: Float, startX: Float, contentWidth: Float) {
        val clampedX = (touchX - startX).coerceIn(0f, contentWidth)
        val fraction = clampedX / contentWidth
        progress = (fraction * max).toLong()
        onProgressChangeListener?.invoke(progress, true)
    }
}