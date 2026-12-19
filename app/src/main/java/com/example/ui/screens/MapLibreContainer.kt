package com.example.ui.screens

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalConfiguration
import com.example.R
import com.example.data.MapTileClient
import com.example.data.route.RouteOverlaySource
import com.example.model.Stop
import com.example.ui.viewmodel.RouteOverlay
import com.example.ui.viewmodel.SheetPosition
import com.example.util.PersianUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.all
import org.maplibre.android.style.expressions.Expression.any
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.has
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.not
import org.maplibre.android.style.expressions.Expression.step
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.toString
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconColor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineGradient
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.linePattern
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.symbolPlacement
import org.maplibre.android.style.layers.PropertyFactory.symbolSpacing
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString

private const val SOURCE_ID = "bus-stops-source"
private const val LAYER_CLUSTER_CIRCLE = "cluster-circle"
private const val LAYER_CLUSTER_COUNT = "cluster-count"
private const val LAYER_STOP_CIRCLE = "stop-circle"
private const val LAYER_STOP_HALO = "stop-halo"
private const val LAYER_NEAREST_RING = "nearest-ring"
private const val ROUTE_SOURCE = "bus-line-source"
/** The one layer inside the bus_line tile that holds the paths. */
private const val BUS_LINE_LAYER = "bus_line"
private const val LAYER_ROUTE_CASING = "route-casing"
private const val LAYER_ROUTE_OUTBOUND = "route-outbound"
private const val LAYER_ROUTE_RETURN = "route-return"
private const val LAYER_ROUTE_WAVE_OUTBOUND = "route-wave-outbound"
private const val LAYER_ROUTE_WAVE_RETURN = "route-wave-return"
private const val LAYER_ROUTE_ARROWS_OUTBOUND = "route-arrows-outbound"
private const val LAYER_ROUTE_ARROWS_RETURN = "route-arrows-return"

/**
 * Bus-line geometry as vector tiles from the city's own cache. The gridset is web
 * mercator with 512px tiles, so {z}/{x}/{y} map straight onto what MapLibre asks for.
 */
private const val BUS_LINE_TILES =
    "https://tourismapp.isfahan.ir/saeeserver/gwc/service/wmts?REQUEST=GetTile" +
        "&SERVICE=WMTS&VERSION=1.0.0&LAYER=common_spatial:bus_line&STYLE=" +
        "&TILEMATRIX=EPSG:900913x2:{z}&TILEMATRIXSET=EPSG:900913x2" +
        "&FORMAT=application/vnd.mapbox-vector-tile&TILECOL={x}&TILEROW={y}"

/** Zoom the whole city fits at — a route's bounds cannot be measured while most of it is off screen. */
private const val ROUTE_OVERVIEW_ZOOM = 11.0

/** Isfahan centre, used only to pull back before measuring a drawn route. */
private const val CITY_LAT = 32.6480
private const val CITY_LNG = 51.6673

/** How long to wait for the overview tiles before giving up on fitting the camera. */
private const val ROUTE_FIT_ATTEMPTS = 16
private const val ROUTE_FIT_INTERVAL_MS = 500L

/**
 * A filter no feature can match: gids are always positive, so nothing carries -1.
 * Keeps the route layers invisible until a line is actually chosen.
 */
private fun noRouteFilter() = eq(get("gid"), literal(-1L))

/** A route shorter than this is looked at closely; a longer one is left zoomed out. */
private const val SHORT_ROUTE_KM = 4.0

/** The zoom a long route is left at, centred on the stop the user opened it from. */
private const val LONG_ROUTE_ZOOM = 13.5

/** Metres per degree, used to size a route on the map. */
private const val METRES_PER_DEGREE_LAT = 111_320.0

/**
 * The distance a line covers on the ground, in kilometres.
 *
 * The straight distance between the two ends is enough to tell a short hop from a
 * cross-city run, and it costs nothing to compute.
 */
private fun distanceKm(bounds: LatLngBounds): Double {
    val latSpan = (bounds.latitudeNorth - bounds.latitudeSouth) * METRES_PER_DEGREE_LAT
    val lonSpan = (bounds.longitudeEast - bounds.longitudeWest) *
        METRES_PER_DEGREE_LAT * kotlin.math.cos(Math.toRadians(bounds.center.latitude))
    return kotlin.math.sqrt(latSpan * latSpan + lonSpan * lonSpan) / 1000.0
}

// OpenFreeMap answers in under a second on this network; Carto's style.json times out,
// so it is only a backup. Both are keyless.
private const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/positron"
private const val STYLE_DARK = "https://tiles.openfreemap.org/styles/dark"
private const val STYLE_LIGHT_FALLBACK = "https://basemaps.cartocdn.com/gl/positron-gl-style/style.json"
private const val STYLE_DARK_FALLBACK = "https://basemaps.cartocdn.com/gl/dark-matter-gl-style/style.json"

/**
 * Road fill colours for the dark style, whose interiors sit at #181818..#000 on a
 * #0C0C0C background and are unreadable above z6. Casing stays lighter than the
 * inner fill so the layering the style relies on still reads.
 */
private val DARK_ROAD_COLORS = mapOf(
    "road_pier" to "#2b2b2b",
    "highway_path" to "#3f3f41",
    "highway_minor" to "#343436",
    "highway_major_subtle" to "#2f2f31",
    "highway_major_inner" to "#3c3c3f",
    "highway_major_casing" to "#5a5a5e",
    "highway_motorway_inner" to "#4a4a4e",
    "highway_motorway_casing" to "#5f5f64",
    "highway_motorway_subtle" to "#2f2f31",
)

/** How long to wait for one style before trying the next. */
private const val STYLE_TIMEOUT_MS = 8_000L

@Composable
fun MapLibreContainer(
    isDarkTheme: Boolean,
    geoJsonData: String,
    selectedStop: Stop?,
    focusTarget: Pair<Double, Double>?,
    focusToken: Int,
    sheetPosition: SheetPosition,
    route: RouteOverlay?,
    onStopClicked: (Long) -> Unit,
    onCameraCenterChanged: (Double, Double) -> Unit,
    onCenterStopChanged: (Long?) -> Unit,
    onRoutePolylinesLoaded: (List<List<Pair<Double, Double>>>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // Initialize MapLibre
    remember {
        MapLibre.getInstance(context)
        // The tile server wants the app's Referer; MapLibre sends none by default.
        MapTileClient.install()
    }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var currentStyleUri by remember { mutableStateOf(if (isDarkTheme) STYLE_DARK else STYLE_LIGHT) }
    var haloAnimator by remember { mutableStateOf<ValueAnimator?>(null) }
    // Drives the wave that travels along the drawn route.
    var waveAnimator by remember { mutableStateOf<ValueAnimator?>(null) }
    // True only when every style candidate failed — the map must never fail silently.
    var styleError by remember { mutableStateOf(false) }
    var styleRetry by remember { mutableStateOf(0) }
    // Set once the layers exist, so effects below can find the halo animator.
    var styleReady by remember { mutableStateOf(false) }

    // Setup MapView
    val mapView = remember {
        MapView(context).apply {
            getMapAsync { map ->
                mapInstance = map
                // Initial camera at Isfahan center
                map.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(32.6480, 51.6673))
                    .zoom(12.0)
                    .build()

                // Idle, not move: the move listener fired ~60x/second while panning,
                // and each call wrote to UiState (recomposing the whole screen) and
                // re-sorted all 3,002 stops when GPS permission was missing.
                // 24px tolerance box, shared by tapping and by the centre pin so a stop
                // can be aimed at as well as tapped.
                val tolerancePx = with(density) { 24.dp.toPx() }
                val queryBox = RectF()

                map.addOnCameraIdleListener {
                    val target = map.cameraPosition.target
                    if (target != null) {
                        onCameraCenterChanged(target.latitude, target.longitude)

                        // What sits under the fixed pin? A cluster is not a stop, so at low
                        // zoom nothing is reported and the hint card stays hidden.
                        val screenPoint = map.projection.toScreenLocation(target)
                        queryBox.set(
                            screenPoint.x - tolerancePx,
                            screenPoint.y - tolerancePx,
                            screenPoint.x + tolerancePx,
                            screenPoint.y + tolerancePx
                        )
                        val clustered = map.queryRenderedFeatures(queryBox, LAYER_CLUSTER_CIRCLE)
                        val hits: List<org.maplibre.geojson.Feature> = if (clustered.isEmpty()) {
                            map.queryRenderedFeatures(queryBox, LAYER_STOP_CIRCLE, LAYER_STOP_HALO)
                        } else {
                            emptyList()
                        }
                        onCenterStopChanged(hits.firstOrNull()?.getNumberProperty("id")?.toLong())
                    }
                }

                map.addOnMapClickListener { point ->
                    val screenPoint = map.projection.toScreenLocation(point)
                    queryBox.set(
                        screenPoint.x - tolerancePx,
                        screenPoint.y - tolerancePx,
                        screenPoint.x + tolerancePx,
                        screenPoint.y + tolerancePx
                    )

                    // 1. Query clusters
                    val clusterFeatures = map.queryRenderedFeatures(queryBox, LAYER_CLUSTER_CIRCLE)
                    if (clusterFeatures.isNotEmpty()) {
                        val zoom = map.cameraPosition.zoom + 1.5
                        map.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(point, zoom),
                            400
                        )
                        return@addOnMapClickListener true
                    }

                    // 2. Query individual stops
                    val stopFeatures = map.queryRenderedFeatures(queryBox, LAYER_STOP_CIRCLE, LAYER_STOP_HALO)
                    if (stopFeatures.isNotEmpty()) {
                        val feature = stopFeatures.first()
                        val id = feature.getNumberProperty("id")?.toLong()
                        if (id != null) {
                            onStopClicked(id)
                            return@addOnMapClickListener true
                        }
                    }

                    false
                }
            }
        }
    }

    // Function to configure layers on style
    fun setupLayersOnStyle(style: Style, geoJson: String) {
        // Remove existing layers & sources if already present
        try {
            style.removeLayer(LAYER_NEAREST_RING)
            style.removeLayer(LAYER_STOP_HALO)
            style.removeLayer(LAYER_STOP_CIRCLE)
            style.removeLayer(LAYER_CLUSTER_COUNT)
            style.removeLayer(LAYER_CLUSTER_CIRCLE)
            style.removeSource(SOURCE_ID)
            style.removeLayer(LAYER_ROUTE_ARROWS_RETURN)
            style.removeLayer(LAYER_ROUTE_ARROWS_OUTBOUND)
            style.removeLayer(LAYER_ROUTE_WAVE_RETURN)
            style.removeLayer(LAYER_ROUTE_WAVE_OUTBOUND)
            style.removeLayer(LAYER_ROUTE_RETURN)
            style.removeLayer(LAYER_ROUTE_OUTBOUND)
            style.removeLayer(LAYER_ROUTE_CASING)
            style.removeLayer("route-arrows")
            style.removeLayer("route-forward")
            style.removeLayer("route-wave")
            style.removeSource(ROUTE_SOURCE)
        } catch (_: Exception) {}

        // Route layers are laid down first so every stop dot lands on top of them.
        // All of them start filtered out; the effect below turns them on for one line.
        if (style.getSourceAs<VectorSource>(ROUTE_SOURCE) == null) {
            // TileSet rather than a bare url: the WMTS endpoint answers with an MVT,
            // not a TileJSON document, so the template has to be stated outright.
            val tileSet = TileSet("2.2.0", BUS_LINE_TILES).apply {
                minZoom = 0f
                // The gridset stops at z15; anything deeper is over-zoomed from there.
                maxZoom = 15f
            }
            style.addSource(VectorSource(ROUTE_SOURCE, tileSet))
        }

        val routeCasing = LineLayer(LAYER_ROUTE_CASING, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                lineColor(if (isDarkTheme) Color.argb(140, 0, 0, 0) else Color.argb(180, 255, 255, 255)),
                lineWidth(9f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
        style.addLayer(routeCasing)

        // Outbound base road line (رفت): solid Royal Blue
        val routeOutbound = LineLayer(LAYER_ROUTE_OUTBOUND, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                lineColor(RouteOverlaySource.COLOR_OUTBOUND_LINE),
                lineWidth(5.5f),
                lineOpacity(1f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
        style.addLayer(routeOutbound)

        // Return base road line (برگشت): solid Warm Amber
        val routeReturn = LineLayer(LAYER_ROUTE_RETURN, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                lineColor(RouteOverlaySource.COLOR_RETURN_LINE),
                lineWidth(5.5f),
                lineOpacity(1f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
        style.addLayer(routeReturn)

        // Outbound animated wave: glowing emerald pulse on transparent background
        val routeWaveOutbound = LineLayer(LAYER_ROUTE_WAVE_OUTBOUND, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                linePattern(RouteOverlaySource.PATTERN_WAVE_OUTBOUND),
                lineWidth(5.5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
        style.addLayer(routeWaveOutbound)

        // Return animated wave: glowing golden pulse on transparent background
        val routeWaveReturn = LineLayer(LAYER_ROUTE_WAVE_RETURN, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                linePattern(RouteOverlaySource.PATTERN_WAVE_RETURN),
                lineWidth(5.5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
        style.addLayer(routeWaveReturn)

        // Outbound direction chevrons
        val routeArrowsOutbound = SymbolLayer(LAYER_ROUTE_ARROWS_OUTBOUND, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                iconImage(RouteOverlaySource.ICON_ARROW),
                symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                symbolSpacing(150f),
                iconSize(1f),
                iconColor(Color.WHITE)
            )
        }
        style.addLayer(routeArrowsOutbound)

        // Return direction chevrons
        val routeArrowsReturn = SymbolLayer(LAYER_ROUTE_ARROWS_RETURN, ROUTE_SOURCE).apply {
            setSourceLayer(BUS_LINE_LAYER)
            setFilter(noRouteFilter())
            setProperties(
                iconImage(RouteOverlaySource.ICON_ARROW),
                symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                symbolSpacing(150f),
                iconSize(1f),
                iconColor(Color.WHITE)
            )
        }
        style.addLayer(routeArrowsReturn)

        // 1. GeoJSON Source with clustering
        val options = GeoJsonOptions()
            .withCluster(true)
            // Individual stop dots only appear one level above this, so 15 meant
            // zooming from the initial 12 all the way to 15+ before any stop showed.
            .withClusterMaxZoom(13)
            .withClusterRadius(50)

        val source = GeoJsonSource(SOURCE_ID, geoJson, options)
        style.addSource(source)

        // 2. Cluster Circle Layer
        // 16px (2–10), 22px (11–50), 28px (51+)
        // Colors: #2563EB, #1D4ED8, #1E3A8A
        val clusterCircleLayer = CircleLayer(LAYER_CLUSTER_CIRCLE, SOURCE_ID).apply {
            setFilter(has("point_count"))
            setProperties(
                circleRadius(
                    step(
                        get("point_count"),
                        literal(16.0f),
                        stop(11, literal(22.0f)),
                        stop(51, literal(28.0f))
                    )
                ),
                circleColor(
                    step(
                        get("point_count"),
                        color(Color.parseColor("#2563EB")),
                        stop(11, color(Color.parseColor("#1D4ED8"))),
                        stop(51, color(Color.parseColor("#1E3A8A")))
                    )
                ),
                circleOpacity(0.92f),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2.0f)
            )
        }
        style.addLayer(clusterCircleLayer)

        // 3. Cluster Count Symbol Layer
        val clusterCountLayer = SymbolLayer(LAYER_CLUSTER_COUNT, SOURCE_ID).apply {
            setFilter(has("point_count"))
            setProperties(
                textField(toString(get("point_count"))),
                textSize(12.0f),
                textColor(Color.WHITE),
                textAllowOverlap(true)
            )
        }
        style.addLayer(clusterCountLayer)

        // 4. Default Stop Circle Layer (unclustered)
        val stopCircleLayer = CircleLayer(LAYER_STOP_CIRCLE, SOURCE_ID).apply {
            setFilter(not(has("point_count")))
            setProperties(
                circleRadius(8.0f),
                circleColor(Color.parseColor("#2563EB")),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2.5f),
                circleOpacity(0.95f)
            )
        }
        style.addLayer(stopCircleLayer)

        // 5. Nearest Ring Layer (green indicator for single nearest stop)
        val nearestRingLayer = CircleLayer(LAYER_NEAREST_RING, SOURCE_ID).apply {
            setFilter(all(not(has("point_count")), eq(get("isNearest"), true)))
            setProperties(
                circleRadius(16.0f),
                circleColor(Color.TRANSPARENT),
                circleStrokeColor(Color.parseColor("#16A34A")),
                circleStrokeWidth(3.0f),
                circleOpacity(0.9f)
            )
        }
        style.addLayer(nearestRingLayer)

        // 6. Stop Halo Layer (Selected stop with pulse animation)
        val stopHaloLayer = CircleLayer(LAYER_STOP_HALO, SOURCE_ID).apply {
            setFilter(all(not(has("point_count")), eq(get("selected"), true)))
            setProperties(
                circleRadius(13.0f),
                circleColor(Color.parseColor("#1D4ED8")),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(3.0f),
                circleOpacity(0.9f)
            )
        }
        style.addLayer(stopHaloLayer)

        // Pulse ValueAnimator (13 -> 22 radius, 0.9 -> 0.25 opacity, 1600ms).
        // Created here but NOT started: an infinite animator calls getStyle +
        // setProperties on every frame, which invalidates the layer and forces a
        // full re-render ~60x/s. Running it with nothing selected burns CPU for
        // nothing, so it is started only while a stop is selected.
        haloAnimator?.cancel()
        var lastHaloMs = 0L
        haloAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            addUpdateListener { anim ->
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastHaloMs < 45L) return@addUpdateListener
                lastHaloMs = now
                val fraction = anim.animatedFraction
                val radius = 13.0f + (22.0f - 13.0f) * fraction
                val opacity = 0.9f - (0.9f - 0.25f) * fraction
                mapInstance?.getStyle { currentStyle ->
                    val halo = currentStyle.getLayerAs<CircleLayer>(LAYER_STOP_HALO)
                    halo?.setProperties(
                        circleRadius(radius),
                        circleOpacity(opacity)
                    )
                }
            }
        }
        // The dark style draws road interiors at #181818 / hsl(0,0%,7%) and motorways at
        // #000 above z6 — all on a #0C0C0C background, so at the zooms this app uses only
        // the casings were visible. Lift the fills while keeping the casing/inner pairing
        // that carries the hierarchy, so motorways still outrank major roads.
        if (isDarkTheme) {
            DARK_ROAD_COLORS.forEach { (layerId, color) ->
                style.getLayerAs<LineLayer>(layerId)?.setProperties(lineColor(Color.parseColor(color)))
            }
        }

        styleReady = true
    }

    // Load the base style. Keyed on mapInstance as well as the theme: getMapAsync()
    // completes *after* first composition, so without that key the first load was
    // silently skipped and the map stayed black for the whole session.
    val targetStyleUri = if (isDarkTheme) STYLE_DARK else STYLE_LIGHT
    LaunchedEffect(targetStyleUri, mapInstance, styleRetry) {
        val map = mapInstance ?: return@LaunchedEffect
        currentStyleUri = targetStyleUri
        styleError = false
        styleReady = false
        val candidates = listOf(
            targetStyleUri,
            if (isDarkTheme) STYLE_DARK_FALLBACK else STYLE_LIGHT_FALLBACK,
        )
        var loaded = false
        for (uri in candidates) {
            val outcome = CompletableDeferred<Boolean>()
            val onFail = object : MapView.OnDidFailLoadingMapListener {
                override fun onDidFailLoadingMap(reason: String) {
                    if (!outcome.isCompleted) outcome.complete(false)
                }
            }
            mapView.addOnDidFailLoadingMapListener(onFail)
            map.setStyle(Style.Builder().fromUri(uri)) { style ->
                if (!outcome.isCompleted) outcome.complete(true)
                setupLayersOnStyle(style, geoJsonData)
            }
            loaded = withTimeoutOrNull(STYLE_TIMEOUT_MS) { outcome.await() } ?: false
            mapView.removeOnDidFailLoadingMapListener(onFail)
            if (loaded) break
        }
        styleError = !loaded
    }

    // Run the halo pulse only while a stop is selected. Unconditional it would
    // re-render the map ~60 times a second for the whole session.
    LaunchedEffect(styleReady, selectedStop) {
        if (styleReady && selectedStop != null) haloAnimator?.start()
        else haloAnimator?.cancel()
    }

    // One-shot camera move requested by the ViewModel ("my location"). Keyed on
    // mapInstance as well so a press made before the map finished loading is not lost.
    LaunchedEffect(focusToken, mapInstance) {
        if (focusToken == 0) return@LaunchedEffect
        val target = focusTarget ?: return@LaunchedEffect
        val map = mapInstance ?: return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(target.first, target.second), 16.0),
            600
        )
    }

    // Route overlay. The filters go on first so the line appears while its tiles are
    // still arriving, and the camera is fitted only once the geometry is on screen —
    // bounds read from rendered features cannot include what has not rendered yet,
    // which is why the view is pulled back to the whole city before measuring.
    LaunchedEffect(route?.token, styleReady, mapInstance) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.getStyle() ?: return@LaunchedEffect
        val casing = style.getLayerAs<LineLayer>(LAYER_ROUTE_CASING) ?: return@LaunchedEffect
        val outboundLayer = style.getLayerAs<LineLayer>(LAYER_ROUTE_OUTBOUND) ?: return@LaunchedEffect
        val returnLayer = style.getLayerAs<LineLayer>(LAYER_ROUTE_RETURN) ?: return@LaunchedEffect
        val waveOutbound = style.getLayerAs<LineLayer>(LAYER_ROUTE_WAVE_OUTBOUND) ?: return@LaunchedEffect
        val waveReturn = style.getLayerAs<LineLayer>(LAYER_ROUTE_WAVE_RETURN) ?: return@LaunchedEffect
        val arrowsOutbound = style.getLayerAs<SymbolLayer>(LAYER_ROUTE_ARROWS_OUTBOUND) ?: return@LaunchedEffect
        val arrowsReturn = style.getLayerAs<SymbolLayer>(LAYER_ROUTE_ARROWS_RETURN) ?: return@LaunchedEffect

        val noMatch = noRouteFilter()
        if (route == null) {
            casing.setFilter(noMatch)
            outboundLayer.setFilter(noMatch)
            returnLayer.setFilter(noMatch)
            waveOutbound.setFilter(noMatch)
            waveReturn.setFilter(noMatch)
            arrowsOutbound.setFilter(noMatch)
            arrowsReturn.setFilter(noMatch)
            return@LaunchedEffect
        }

        fun gidFilter(gid: Long) = eq(get("gid"), literal(gid))
        val outboundGid = route.outboundGid
        val returnGid = route.returnGid

        val casingFilter = if (returnGid != null) {
            any(gidFilter(outboundGid), gidFilter(returnGid))
        } else {
            gidFilter(outboundGid)
        }
        casing.setFilter(casingFilter)
        outboundLayer.setFilter(gidFilter(outboundGid))
        waveOutbound.setFilter(gidFilter(outboundGid))
        arrowsOutbound.setFilter(gidFilter(outboundGid))

        if (returnGid != null) {
            returnLayer.setFilter(gidFilter(returnGid))
            waveReturn.setFilter(gidFilter(returnGid))
            arrowsReturn.setFilter(gidFilter(returnGid))
        } else {
            returnLayer.setFilter(noMatch)
            waveReturn.setFilter(noMatch)
            arrowsReturn.setFilter(noMatch)
        }

        RouteOverlaySource.installIcons(style, context)
        RouteOverlaySource.updateWaves(style, 0f)

        map.moveCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(CITY_LAT, CITY_LNG), ROUTE_OVERVIEW_ZOOM)
        )

        // The overview tiles take a moment to land; poll rather than guess a delay.
        var fitted: LatLngBounds? = null
        val collectedPolylines = mutableListOf<List<Pair<Double, Double>>>()
        var attempts = 0
        while (attempts < ROUTE_FIT_ATTEMPTS && fitted == null) {
            delay(ROUTE_FIT_INTERVAL_MS)
            attempts++
            val width = mapView.width
            val height = mapView.height
            if (width <= 0 || height <= 0) continue
            val builder = LatLngBounds.Builder()
            var points = 0
            collectedPolylines.clear()
            map.queryRenderedFeatures(
                RectF(0f, 0f, width.toFloat(), height.toFloat()),
                LAYER_ROUTE_OUTBOUND,
                LAYER_ROUTE_RETURN
            ).forEach { feature ->
                when (val geom = feature.geometry()) {
                    is LineString -> {
                        val pts = geom.coordinates().map { coord ->
                            builder.include(LatLng(coord.latitude(), coord.longitude()))
                            points++
                            coord.latitude() to coord.longitude()
                        }
                        if (pts.isNotEmpty()) collectedPolylines.add(pts)
                    }
                    is MultiLineString -> {
                        geom.coordinates().forEach { part ->
                            val pts = part.map { coord ->
                                builder.include(LatLng(coord.latitude(), coord.longitude()))
                                points++
                                coord.latitude() to coord.longitude()
                            }
                            if (pts.isNotEmpty()) collectedPolylines.add(pts)
                        }
                    }
                }
            }
            if (points > 1) fitted = builder.build()
        }

        if (collectedPolylines.isNotEmpty()) {
            onRoutePolylinesLoaded(collectedPolylines)
        }

        val bounds = fitted ?: return@LaunchedEffect
        // A single point has nothing to frame; stay at the overview rather than jump to max zoom.
        if (bounds.isEmptySpan) return@LaunchedEffect

        // How far the line runs decides the zoom: a short route is looked at closely,
        // a long one is left at the stop the user opened it from, because the whole
        // route would not fit on the screen anyway.
        val spanKm = distanceKm(bounds)
        if (spanKm <= SHORT_ROUTE_KM) {
            with(density) {
                map.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(
                        bounds,
                        48.dp.toPx().toInt(),
                        180.dp.toPx().toInt(),
                        48.dp.toPx().toInt(),
                        240.dp.toPx().toInt()
                    ),
                    900
                )
            }
        } else {
            val target = selectedStop
            val lat = target?.lat ?: bounds.center.latitude
            val lng = target?.lng ?: bounds.center.longitude
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), LONG_ROUTE_ZOOM),
                900
            )
        }
    }

    // Dynamic wave animation for outbound and return
    LaunchedEffect(route?.token, styleReady) {
        val map = mapInstance ?: return@LaunchedEffect
        if (route == null) {
            waveAnimator?.cancel()
            return@LaunchedEffect
        }
        val style = map.getStyle() ?: return@LaunchedEffect
        if (style.getLayerAs<LineLayer>(LAYER_ROUTE_WAVE_OUTBOUND) == null) return@LaunchedEffect

        waveAnimator?.cancel()
        var lastWaveMs = 0L
        waveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            addUpdateListener { anim ->
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastWaveMs < 48L) return@addUpdateListener
                lastWaveMs = now
                val phase = anim.animatedFraction
                mapInstance?.getStyle { currentStyle ->
                    if (currentStyle.getLayerAs<LineLayer>(LAYER_ROUTE_WAVE_OUTBOUND) == null) {
                        return@getStyle
                    }
                    RouteOverlaySource.updateWaves(currentStyle, phase)
                }
            }
        }
        waveAnimator?.start()
    }

    // Update GeoJSON source when selection, nearest, or route stop filter changes
    LaunchedEffect(geoJsonData, styleReady) {
        if (!styleReady) return@LaunchedEffect
        mapInstance?.getStyle { style ->
            val source = style.getSourceAs<GeoJsonSource>(SOURCE_ID)
            source?.setGeoJson(geoJsonData)
        }
    }

    // Fly camera to selected stop with bottom sheet padding
    LaunchedEffect(selectedStop) {
        if (selectedStop != null) {
            val map = mapInstance ?: return@LaunchedEffect
            val target = LatLng(selectedStop.lat, selectedStop.lng)
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(target, 15.5),
                700
            )
        }
    }

    // Camera padding when sheet is open (so selected stop is never hidden).
    // Read in composition because LocalConfiguration is composable-only, and EXPANDED
    // covers 90% of the screen on every device — a hardcoded 380dp only lined up on one
    // phone size and left the stop behind the sheet on the others.
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val expandedPaddingPx = with(density) { (screenHeightDp.dp * 0.9f).toPx() }
    LaunchedEffect(sheetPosition) {
        val map = mapInstance ?: return@LaunchedEffect
        val bottomPadding = when (sheetPosition) {
            SheetPosition.HIDDEN -> 0
            SheetPosition.COLLAPSED -> 0
            SheetPosition.EXPANDED -> expandedPaddingPx.toInt()
        }
        map.setPadding(0, 0, 0, bottomPadding)
    }

    DisposableEffect(Unit) {
        mapView.onStart()
        mapView.onResume()
        onDispose {
            haloAnimator?.cancel()
            waveAnimator?.cancel()
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("maplibre_view")
        )

        // Fixed aim point. MapLibre centres the camera inside the same bottom-padded
        // region it gets for the sheet, so the pin stays exactly where the camera looks.
        Icon(
            imageVector = Icons.Default.LocationOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = maxHeight * (1f - if (sheetPosition == SheetPosition.EXPANDED) 0.9f else 0f) / 2f - 22.dp)
                .size(44.dp)
                .testTag("map_centre_pin")
        )

        // A visible failure beats a black screen: the user can retry instead of guessing.
        if (styleError) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.map_load_failed),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.map_load_failed_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { styleRetry++ }) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}
