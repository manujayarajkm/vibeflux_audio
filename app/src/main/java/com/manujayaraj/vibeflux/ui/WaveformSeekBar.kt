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

    private var playedColorStart: Int = Color.parseColor("#D6B57A")
    private var playedColorEnd: Int = Color.parseColor("#1ED7E8")
    private var unplayedColor: Int = Color.parseColor("#26FFFFFF")
    private var cursorColor: Int = Color.WHITE

    private var barCount = 72
    private val barWidth = 4.0f
    private val barGap = 3.5f
    private val cornerRadius = 2.0f

    private var waveFractions = FloatArray(barCount) { i ->
        val base = (sin(i * 0.28) * 0.38 + 0.55).toFloat()
        val jitter = ((i * 7) % 5) * 0.05f
        (base + jitter).coerceIn(0.2f, 1.0f)
    }

    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = playedColorStart
    }

    private val unplayedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = unplayedColor
        style = Paint.Style.FILL
    }

    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cursorColor
        style = Paint.Style.FILL
    }

    // Reused across frames to avoid allocations in onDraw()
    private val rect = RectF()
    private var playedGradient: LinearGradient? = null

    /** Call this when a new track's palette or Obsidian Glass colors are applied */
    fun applyStellioColors(vibrant: Int, accent: Int) {
        playedColorStart = vibrant
        playedColorEnd = accent
        cursorColor = vibrant
        rebuildGradient()
        invalidate()
    }

    /** Reset to default Obsidian Glass gold-to-cyan palette */
    fun resetToDefaultColors() {
        playedColorStart = Color.parseColor("#D6B57A")
        playedColorEnd = Color.parseColor("#1ED7E8")
        cursorColor = Color.WHITE
        rebuildGradient()
        invalidate()
    }

    /** Instant deterministic placeholder waveform while real peaks decode */
    fun setWaveformSeed(seed: Long) {
        val random = Random(seed)
        if (waveFractions.size != barCount) {
            waveFractions = FloatArray(barCount)
        }
        for (i in 0 until barCount) {
            val base = (sin(i * 0.25 + seed % 10) * 0.35 + 0.55).toFloat()
            val noise = random.nextFloat() * 0.3f
            waveFractions[i] = (base + noise).coerceIn(0.18f, 1.0f)
        }
        invalidate()
    }

    /** Apply real normalized audio amplitude peaks (0f..1f) */
    fun setWaveformAmplitudes(peaks: FloatArray) {
        if (peaks.isEmpty()) return
        barCount = peaks.size
        waveFractions = FloatArray(barCount) { i ->
            peaks[i].coerceIn(0f, 1f).coerceAtLeast(0.14f)
        }
        rebuildGradient()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGradient()
    }

    private fun rebuildGradient() {
        if (width <= 0) return
        val totalBarSpace = barWidth + barGap
        val contentWidth = (barCount * totalBarSpace - barGap).coerceAtLeast(1f)
        val startX = (width - contentWidth) / 2f
        playedGradient = LinearGradient(
            startX, 0f, startX + contentWidth, 0f,
            playedColorStart, playedColorEnd,
            Shader.TileMode.CLAMP
        )
        playedPaint.shader = playedGradient
        unplayedPaint.color = unplayedColor
        cursorPaint.color = cursorColor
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
                    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, unplayedPaint)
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

        if (progressFraction in 0.0f..1.0f) {
            rect.set(
                currentProgressX - 2.2f,
                centerY - maxBarHeight * 0.6f,
                currentProgressX + 2.2f,
                centerY + maxBarHeight * 0.6f
            )
            canvas.drawRoundRect(rect, 2.2f, 2.2f, cursorPaint)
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
