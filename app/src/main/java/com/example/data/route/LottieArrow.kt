package com.example.data.route

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import org.json.JSONArray
import org.json.JSONObject

/**
 * The chevrons the route is marked with, drawn from the Lottie file that ships
 * in the assets.
 *
 * MapLibre cannot play a Lottie, and pulling in a player for three static
 * shapes is not worth the dependency. So the file is read once at start-up and
 * the strokes inside it are drawn onto a plain bitmap.
 *
 * The file's own animation only slides the three chevrons sideways; on the map
 * the icon is repeated along the line anyway, so the shapes are drawn as they
 * are. The direction they point in does matter, though: the map lays the icon
 * along the route and turns it so that it points the way the line runs. The
 * file's chevrons already point to the right, which is the way the map wants
 * them, so they are drawn as they are.
 */
object LottieArrow {

    private const val ASSET_NAME = "Right Arrow.json"

    /** One stroke from the file: a chevron with its place in the 1000x1000 space. */
    private class Shape(
        val points: FloatArray,
        val strokeWidth: Float,
        val offsetX: Float,
        val offsetY: Float
    )

    /** The chevrons, as they come out of the file. */
    private var shapes: List<Shape> = emptyList()

    @Volatile
    private var loaded = false

    /**
     * Reads the file once and keeps the strokes.
     *
     * A file that cannot be read leaves the arrow empty rather than taking the
     * app down: the route is still drawn, it just has no chevrons on it.
     */
    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            loaded = true
            shapes = runCatching {
                val json = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
                parse(JSONObject(json))
            }.getOrDefault(emptyList())
        }
    }

    /** Pulls the shape paths, their strokes and their places out of the file. */
    private fun parse(root: JSONObject): List<Shape> {
        val layers = root.optJSONArray("layers") ?: return emptyList()
        val found = mutableListOf<Shape>()
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            if (layer.optInt("ty") != 4) continue
            val position = positionOf(layer.optJSONObject("ks"))
            val groups = layer.optJSONArray("shapes") ?: continue
            for (j in 0 until groups.length()) {
                val group = groups.optJSONObject(j) ?: continue
                val items = group.optJSONArray("it") ?: continue
                var points: FloatArray? = null
                var strokeWidth = 0f
                for (k in 0 until items.length()) {
                    val item = items.optJSONObject(k) ?: continue
                    when (item.optString("ty")) {
                        "sh" -> points = pointsOf(item)
                        "st" -> strokeWidth = item.optJSONObject("w")?.optDouble("k", 0.0)?.toFloat() ?: 0f
                    }
                }
                if (points != null) {
                    found += Shape(points, strokeWidth, position.first, position.second)
                }
            }
        }
        return found
    }

    /**
     * Where the layer sits, in the file's 1000x1000 space.
     *
     * The file animates the position, so the value is a list of keyframes; the
     * first one is the shape's resting place and is good enough for a static
     * drawing.
     */
    private fun positionOf(ks: JSONObject?): Pair<Float, Float> {
        if (ks == null) return 0f to 0f
        val position = ks.optJSONObject("p") ?: return 0f to 0f
        return axisOf(position.optJSONObject("x")) to axisOf(position.optJSONObject("y"))
    }

    private fun axisOf(axis: JSONObject?): Float {
        if (axis == null) return 0f
        if (axis.optInt("a") == 0) return axis.optDouble("k", 0.0).toFloat()
        val keyframes = axis.optJSONArray("k") ?: return 0f
        val first = keyframes.optJSONObject(0) ?: return 0f
        val start = first.optJSONArray("s") ?: return 0f
        return start.optDouble(0, 0.0).toFloat()
    }

    /** Reads a Lottie shape's vertices into a flat [x, y, x, y, ...] array. */
    private fun pointsOf(shape: JSONObject): FloatArray? {
        val ks = shape.optJSONObject("ks") ?: return null
        val points = ks.optJSONObject("k")?.optJSONArray("v") ?: return null
        if (points.length() < 2) return null
        val out = FloatArray(points.length() * 2)
        for (i in 0 until points.length()) {
            val point = points.optJSONArray(i) ?: continue
            out[i * 2] = point.optDouble(0, 0.0).toFloat()
            out[i * 2 + 1] = point.optDouble(1, 0.0).toFloat()
        }
        return out
    }

    /**
     * Draws the chevrons onto a bitmap the map can use as an icon.
     *
     * The group is scaled down to [size] and cropped to what it actually
     * draws, so the bitmap holds the arrows and nothing else. The map draws an
     * icon at its natural pixel size, so the bitmap has to be small already — a
     * big one would cover half the screen.
     *
     * The direction is left as the file has it. The map turns the icon so that
     * its right-hand side points along the route, and the chevrons point right,
     * so they end up pointing the way the bus runs.
     */
    fun arrowBitmap(size: Int, color: Int): Bitmap {
        if (shapes.isEmpty()) {
            return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }

        val minX = shapes.minOf { it.offsetX + it.points.indices.step(2).minOf { i -> it.points[i] } } - 10f
        val maxX = shapes.maxOf { it.offsetX + it.points.indices.step(2).maxOf { i -> it.points[i] } } + 10f
        val minY = shapes.minOf { it.offsetY + it.points.indices.step(2).minOf { i -> it.points[i + 1] } } - 10f
        val maxY = shapes.maxOf { it.offsetY + it.points.indices.step(2).maxOf { i -> it.points[i + 1] } } + 10f
        val contentWidth = maxX - minX
        val contentHeight = maxY - minY
        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f

        // Put the group's middle in the middle of the bitmap; the shapes are
        // then drawn where the file has them.
        val matrix = Matrix().apply {
            postTranslate(-centerX, -centerY)
        }
        val pixelsWide = contentWidth
        val pixelsHigh = contentHeight
        val scale = size / maxOf(pixelsWide, pixelsHigh)

        val bitmap = Bitmap.createBitmap(
            (pixelsWide * scale).toInt().coerceAtLeast(1),
            (pixelsHigh * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.translate(bitmap.width / 2f, bitmap.height / 2f)
        canvas.scale(scale, scale)
        canvas.concat(matrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (shape in shapes) {
            val path = Path()
            for (i in shape.points.indices step 2) {
                val x = shape.offsetX + shape.points[i]
                val y = shape.offsetY + shape.points[i + 1]
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            paint.strokeWidth = shape.strokeWidth
            canvas.drawPath(path, paint)
        }
        return bitmap
    }
}
