package com.example.data.route

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import org.maplibre.android.maps.Style

/**
 * The two images the route is drawn with.
 *
 * The chevron is the arrow that shows which way the bus runs: it is placed on the
 * line itself, so the map walks it along the path and turns it to face the
 * direction of travel. Its shape is the one from the Lottie file in the assets.
 *
 * The wave is the sea that travels along the route. It is a pattern image — a
 * strip that MapLibre repeats along the line — and the crests are drawn in it as
 * a gradient from bright green to grey. Moving the pattern along the line is
 * what makes the wave run forward the way the bus does.
 */
object RouteOverlaySource {

    const val ICON_ARROW = "route-arrow"
    const val PATTERN_WAVE = "route-wave-pattern"

    /** The bright head of the wave, and the grey it fades to. */
    const val WAVE_BRIGHT = 0xFF22C55E.toInt()
    const val WAVE_FADED = 0xFF6B7280.toInt()

    /** The icon is drawn at its natural size, so this is its size on screen. */
    private const val ICON_PIXELS = 24

    /** The chevron, as the Lottie file drew it. */
    fun arrowBitmap(context: Context, color: Int): Bitmap {
        LottieArrow.load(context)
        return LottieArrow.arrowBitmap(ICON_PIXELS, color)
    }

    /**
     * The wave strip: one crest, bright at its head and grey behind it.
     *
     * The strip is as wide as the line it is painted on and as tall as one
     * crest, so MapLibre lays the crests side by side along the route.
     *
     * @param phase where the crest starts within the strip, 0..1 — this is what
     *   makes the wave travel
     */
    fun wavePatternBitmap(phase: Float): Bitmap {
        val width = 128
        val height = 32
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // The crest is a bright band that fades into the grey on both sides, so
        // the repeated strips read as one long wave instead of separate dashes.
        // Its start slides with the phase, so the band appears to travel.
        val start = (phase * width).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                start.toFloat(), 0f, (start + width * 0.45f).toFloat(), 0f,
                intArrayOf(WAVE_FADED, WAVE_BRIGHT, WAVE_FADED),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return bitmap
    }

    /**
     * Puts the images into the style, replacing any earlier ones.
     *
     * MapLibre keeps a reference to the bitmap, so the old one has to go before
     * the new one is added under the same name.
     */
    fun install(style: Style, context: Context, arrowColor: Int, phase: Float) {
        if (style.getImage(ICON_ARROW) != null) style.removeImage(ICON_ARROW)
        if (style.getImage(PATTERN_WAVE) != null) style.removeImage(PATTERN_WAVE)
        style.addImage(ICON_ARROW, arrowBitmap(context, arrowColor))
        style.addImage(PATTERN_WAVE, wavePatternBitmap(phase))
    }
}
