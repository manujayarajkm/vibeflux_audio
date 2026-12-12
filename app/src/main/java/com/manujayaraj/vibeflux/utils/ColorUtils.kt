package com.manujayaraj.vibeflux.utils

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.palette.graphics.Palette

object ColorUtils {

    data class StellioColors(
        val vibrant: Int,
        val darkVibrant: Int,
        val dominant: Int,
        val muted: Int,
        val lightVibrant: Int
    )

    private val DEFAULT_COLOR = Color.parseColor("#0D1117")

    /**
     * Extracts a full Stellio-style palette from album artwork bitmap.
     * Synchronous — must be called from a background thread.
     */
    fun extractStellioPalette(bitmap: Bitmap): StellioColors {
        val palette = Palette.from(bitmap).maximumColorCount(16).generate()
        return StellioColors(
            vibrant = palette.getVibrantColor(Color.parseColor("#00E5FF")),
            darkVibrant = palette.getDarkVibrantColor(Color.parseColor("#0D1117")),
            dominant = palette.getDominantColor(Color.parseColor("#161C22")),
            muted = palette.getMutedColor(Color.parseColor("#1A2233")),
            lightVibrant = palette.getLightVibrantColor(Color.parseColor("#80E5FF"))
        )
    }

    /**
     * Blends a vibrant color into a dark background for the Stellio ambient glow.
     * Returns the mixed color with applied alpha.
     */
    fun blendForBackground(vibrant: Int, darkBackground: Int = Color.parseColor("#0D1117"), blendAlpha: Float = 0.35f): Int {
        val r = (Color.red(vibrant) * blendAlpha + Color.red(darkBackground) * (1f - blendAlpha)).toInt()
        val g = (Color.green(vibrant) * blendAlpha + Color.green(darkBackground) * (1f - blendAlpha)).toInt()
        val b = (Color.blue(vibrant) * blendAlpha + Color.blue(darkBackground) * (1f - blendAlpha)).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    /**
     * Smoothly animates a View's background color.
     */
    fun animateBackgroundColor(targetView: View, targetColor: Int, durationMs: Long = 500L) {
        val currentColor = (targetView.background as? ColorDrawable)?.color ?: DEFAULT_COLOR
        if (currentColor == targetColor) return
        ValueAnimator.ofObject(ArgbEvaluator(), currentColor, targetColor).apply {
            duration = durationMs
            addUpdateListener { animator ->
                targetView.setBackgroundColor(animator.animatedValue as Int)
            }
            start()
        }
    }

    /**
     * Smoothly animates any integer color transition using a callback.
     */
    fun animateColor(fromColor: Int, toColor: Int, durationMs: Long = 500L, onUpdate: (Int) -> Unit) {
        if (fromColor == toColor) return
        ValueAnimator.ofObject(ArgbEvaluator(), fromColor, toColor).apply {
            duration = durationMs
            addUpdateListener { animator -> onUpdate(animator.animatedValue as Int) }
            start()
        }
    }

    /**
     * Legacy compatibility — extracts dominant/dark vibrant color and animates background.
     */
    fun applyDynamicColorFromBitmap(bitmap: Bitmap, targetView: View, durationMs: Long = 600L) {
        Palette.from(bitmap).generate { palette ->
            val defaultColor = DEFAULT_COLOR
            val extracted = palette?.getDarkVibrantColor(
                palette.getDominantColor(defaultColor)
            ) ?: defaultColor
            animateBackgroundColor(targetView, extracted, durationMs)
        }
    }
}