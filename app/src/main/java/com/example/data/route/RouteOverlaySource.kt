package com.example.data.route

import android.content.Context
import android.graphics.Bitmap
import org.maplibre.android.maps.Style

/**
 * Visual styling and animated wave patterns for transit route overlays.
 *
 * Chevrons:
 *   Arrows placed along the line, oriented to the direction of travel.
 *   Drawn from the bundled Lottie asset.
 *
 * Waves:
 *   Two distinct travelling wave patterns:
 *   - Outbound (رفت): glowing emerald-green pulse on the solid blue route.
 *   - Return (برگشت): glowing golden-amber pulse on the solid orange route.
 *
 * The background of the wave pattern is 100% transparent, and the wave intensity
 * follows a continuous cyclic cosine bell, ensuring the underlying road stays
 * completely solid, continuous ("یدست"), without any chopped segment seams.
 */
object RouteOverlaySource {

    const val ICON_ARROW = "route-arrow"
    const val PATTERN_WAVE_OUTBOUND = "route-wave-outbound"
    const val PATTERN_WAVE_RETURN = "route-wave-return"

    /** Road line colors: High-contrast complementary pair (Blue for رفت, Orange for برگشت). */
    const val COLOR_OUTBOUND_LINE = 0xFF2563EB.toInt()
    const val COLOR_RETURN_LINE = 0xFFEA580C.toInt()

    /** Wave pulse colors: Green for رفت, Golden-Amber for برگشت. */
    const val COLOR_OUTBOUND_WAVE = 0xFF22C55E.toInt()
    const val COLOR_RETURN_WAVE = 0xFFFBBF24.toInt()

    /** Arrow icon size on screen in pixels. */
    private const val ICON_PIXELS = 24

    private const val PATTERN_WIDTH = 128
    private const val PATTERN_HEIGHT = 24

    // Reusable buffers to avoid memory allocations during 60fps animation
    private val pixelBuffer = IntArray(PATTERN_WIDTH * PATTERN_HEIGHT)
    private var outboundBitmap: Bitmap? = null
    private var returnBitmap: Bitmap? = null

    /** The chevron, as drawn from the Lottie asset. */
    fun arrowBitmap(context: Context, color: Int = 0xFFFFFFFF.toInt()): Bitmap {
        LottieArrow.load(context)
        return LottieArrow.arrowBitmap(ICON_PIXELS, color)
    }

    /**
     * Generates a seamless cyclic light-pulse bitmap.
     *
     * The background is fully transparent (alpha 0) so the solid road beneath
     * remains unbroken. The pulse uses a periodic bell: (0.5 * (1 + cos(2π * (x/W - phase))))^4
     * which wraps with zero discontinuity at x=0 and x=W.
     */
    private fun renderWave(targetBitmap: Bitmap, phase: Float, colorRgb: Int): Bitmap {
        val r = (colorRgb shr 16) and 0xFF
        val g = (colorRgb shr 8) and 0xFF
        val b = colorRgb and 0xFF

        val twoPi = (2.0 * Math.PI).toFloat()
        val w = PATTERN_WIDTH
        val h = PATTERN_HEIGHT

        for (x in 0 until w) {
            val angle = twoPi * (x.toFloat() / w - phase)
            val bell = Math.pow(0.5 * (1.0 + Math.cos(angle.toDouble())), 4.0).toFloat()
            for (y in 0 until h) {
                val vy = Math.sin(Math.PI * y / (h - 1).toDouble()).toFloat()
                val alpha = (255 * bell * vy).toInt().coerceIn(0, 255)
                pixelBuffer[y * w + x] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        targetBitmap.setPixels(pixelBuffer, 0, w, 0, 0, w, h)
        return targetBitmap
    }

    /**
     * Installs static icon assets into the style (only needed when route is opened).
     */
    fun installIcons(style: Style, context: Context) {
        if (style.getImage(ICON_ARROW) == null) {
            style.addImage(ICON_ARROW, arrowBitmap(context))
        }
    }

    /**
     * Updates the dynamic wave patterns for both directions.
     */
    fun updateWaves(style: Style, phase: Float) {
        val outBmp = outboundBitmap ?: Bitmap.createBitmap(
            PATTERN_WIDTH, PATTERN_HEIGHT, Bitmap.Config.ARGB_8888
        ).also { outboundBitmap = it }

        val retBmp = returnBitmap ?: Bitmap.createBitmap(
            PATTERN_WIDTH, PATTERN_HEIGHT, Bitmap.Config.ARGB_8888
        ).also { returnBitmap = it }

        renderWave(outBmp, phase, COLOR_OUTBOUND_WAVE)
        renderWave(retBmp, (phase + 0.35f) % 1f, COLOR_RETURN_WAVE)

        if (style.getImage(PATTERN_WAVE_OUTBOUND) != null) {
            style.removeImage(PATTERN_WAVE_OUTBOUND)
        }
        style.addImage(PATTERN_WAVE_OUTBOUND, outBmp)

        if (style.getImage(PATTERN_WAVE_RETURN) != null) {
            style.removeImage(PATTERN_WAVE_RETURN)
        }
        style.addImage(PATTERN_WAVE_RETURN, retBmp)
    }
}
