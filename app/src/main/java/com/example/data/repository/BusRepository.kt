package com.example.data.repository

import android.content.Context
import android.os.SystemClock
import com.example.data.api.ApiClient
import com.example.data.api.TourismApi
import com.example.data.cache.AppDatabase
import com.example.data.cache.StopDetailDao
import com.example.data.cache.StopDetailEntity
import com.example.model.AddressRequest
import com.example.model.ArrivalItem
import com.example.model.ArrivalRequest
import com.example.model.NoticeResponse
import com.example.model.Stop
import com.example.util.EtaDisplay
import com.example.util.FriendlyApiException
import com.example.util.FriendlyError
import com.example.util.NetworkErrorMapper
import com.example.util.PersianUtils
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap

data class CachedStopDetail(
    val stopId: Long,
    val stationCode: String?,
    val addressName: String?,
    val fullAddress: String?,
    val hasPanorama: Boolean = false
)

data class LineSearchResult(
    val lineNumber: String,
    val displayNumber: String,
    val outboundGid: Long,
    val returnGid: Long?
) {
    val primaryLineId: Int get() = outboundGid.toInt()
}

data class CachedArrivals(
    val items: List<ArrivalItem>,
    val fetchedAtMs: Long
)

class BusRepository(
    private val context: Context,
    private val api: TourismApi = ApiClient.api,
    private val stopDetailDaoOverride: StopDetailDao? = null,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val minRequestIntervalMs: Long = MIN_REQUEST_INTERVAL_MS
) {
    companion object {
        /** Minimum gap between arrivals requests for the SAME stop. */
        const val MIN_REQUEST_INTERVAL_MS = 20_000L
        private val CODE_PREFIX_REGEX = Regex("^(کد\\s*ایستگاه|کد|ایستگاه)\\s*[:：]?\\s*")
    }

    private val stopDetailDao: StopDetailDao by lazy {
        stopDetailDaoOverride ?: AppDatabase.getDatabase(context).stopDetailDao()
    }

    private var stopsList: List<Stop> = emptyList()
    private var stopsById: Map<Long, Stop> = emptyMap()
    // Pre-indexed normalized names for instant search
    private var normalizedIndex: List<Pair<Stop, String>> = emptyList()

    // In-memory cache for stop details (populated from Room on startup and on fetch)
    private val memoryCache = ConcurrentHashMap<Long, CachedStopDetail>()

    // Per-stop arrivals cache & per-stop 20s cooldown timestamps
    private val arrivalsCache = ConcurrentHashMap<Long, CachedArrivals>()
    private val lastArrivalFetchedAtMsByStop = ConcurrentHashMap<Long, Long>()

    // Bundled line-direction table, parsed once.
    @Volatile
    private var lineDirectionsLoaded = false
    private val lineNumberCache = ConcurrentHashMap<Long, String>()
    private val lineDirectionsCache = ConcurrentHashMap<String, Pair<Long?, Long?>>()

    // Serializer to prevent concurrent burst requests while allowing immediate switches across stops
    private val networkMutex = Mutex()

    /** Seconds left in the 20-second cooldown for [stopId] (0 for a different/new stop). */
    fun remainingCooldownSecondsForStop(stopId: Long): Int {
        val lastAt = lastArrivalFetchedAtMsByStop[stopId] ?: return 0
        val elapsed = (clockMs() - lastAt).coerceAtLeast(0L)
        val rem = minRequestIntervalMs - elapsed
        return if (rem <= 0L) 0 else ((rem + 999L) / 1000L).toInt()
    }

    /** Age in seconds of cached arrivals for [stopId], if still within the fresh window. */
    fun freshCachedArrivalsAgeSeconds(stopId: Long): Int? {
        val cached = arrivalsCache[stopId] ?: return null
        val ageMs = (clockMs() - cached.fetchedAtMs).coerceAtLeast(0L)
        return if (ageMs < minRequestIntervalMs) (ageMs / 1000L).toInt() else null
    }

    suspend fun loadStops(): List<Stop> = withContext(Dispatchers.IO) {
        if (stopsList.isNotEmpty()) return@withContext stopsList

        try {
            val inputStream = context.assets.open("stops.json")
            val reader = InputStreamReader(inputStream, Charsets.UTF_8)
            val listType = Types.newParameterizedType(List::class.java, Stop::class.java)
            val adapter = ApiClient.moshi.adapter<List<Stop>>(listType)
            val loaded = adapter.fromJson(reader.readText()) ?: emptyList()
            reader.close()
            inputStream.close()

            stopsList = loaded
            stopsById = loaded.associateBy { it.id }
            normalizedIndex = loaded.map { stop ->
                stop to PersianUtils.normalizeForSearch(stop.name)
            }

            // Preload cached stop details (station codes & addresses) from Room for offline search
            runCatching {
                stopDetailDao.getAllStopDetails().forEach { entity ->
                    memoryCache[entity.stopId] = CachedStopDetail(
                        stopId = entity.stopId,
                        stationCode = entity.stationCode,
                        addressName = entity.addressName,
                        fullAddress = entity.fullAddress,
                        hasPanorama = entity.hasPanorama
                    )
                }
            }

            ensureLineDirectionsLoaded()
            stopsList
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun getAllStops(): List<Stop> = stopsList

    /**
     * Outbound (رفت - "r") and return (برگشت - "b") gids of a bus line.
     */
    suspend fun getLineDirections(lineNumber: String): Pair<Long?, Long?> = withContext(Dispatchers.IO) {
        ensureLineDirectionsLoaded()
        lineDirectionsCache[lineNumber]
            ?: lineDirectionsCache.entries.firstOrNull {
                it.key.trimStart('0').ifEmpty { "0" } == lineNumber.trimStart('0').ifEmpty { "0" }
            }?.value
            ?: Pair(null, null)
    }

    suspend fun getLineGids(lineNumber: String): List<Long> = withContext(Dispatchers.IO) {
        val (r, b) = getLineDirections(lineNumber)
        listOfNotNull(r, b)
    }

    private fun ensureLineDirectionsLoaded() {
        if (lineDirectionsLoaded) return
        synchronized(this) {
            if (lineDirectionsLoaded) return
            runCatching {
                val raw = context.assets.open("bus_lines.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val table = JSONObject(raw)
                val keys = table.keys()
                while (keys.hasNext()) {
                    val number = keys.next()
                    val pair = table.optJSONObject(number) ?: continue
                    val r = pair.optLong("r").takeIf { it > 0L }
                    val b = pair.optLong("b").takeIf { it > 0L }
                    lineDirectionsCache[number] = Pair(r, b)
                    if (r != null) lineNumberCache[r] = number
                    if (b != null) lineNumberCache[b] = number
                }
            }
            lineDirectionsLoaded = true
        }
    }

    /**
     * The line number for a gid, for labelling routes and arrival rows.
     */
    suspend fun getLineNumberForGid(gid: Long): String? = withContext(Dispatchers.IO) {
        ensureLineDirectionsLoaded()
        lineNumberCache[gid]
    }

    /**
     * Synchronous line search from the already-loaded map so stop & line results
     * update the UI atomically without list scroll jumps.
     */
    fun searchLines(query: String, limit: Int = 6): List<LineSearchResult> {
        ensureLineDirectionsLoaded()
        val ascii = PersianUtils.toAsciiDigits(query).trim()
        val cleaned = ascii
            .replace(Regex("^(خط|مسیر|اتوبوس)\\s*"), "")
            .trim()
        if (cleaned.isEmpty() || !cleaned.all { it.isDigit() }) return emptyList()

        val targetStripped = cleaned.trimStart('0').ifEmpty { "0" }

        return lineDirectionsCache.entries
            .mapNotNull { (key, dirs) ->
                val outbound = dirs.first ?: dirs.second ?: return@mapNotNull null
                val returnGid = if (dirs.first != null && dirs.second != null && dirs.first != dirs.second) {
                    dirs.second
                } else null
                val keyStripped = key.trimStart('0').ifEmpty { "0" }
                val rank = when {
                    keyStripped == targetStripped -> 0
                    key == cleaned -> 0
                    keyStripped.startsWith(targetStripped) -> 1
                    key.startsWith(cleaned) -> 2
                    else -> return@mapNotNull null
                }
                Triple(
                    rank,
                    keyStripped.toIntOrNull() ?: Int.MAX_VALUE,
                    LineSearchResult(
                        lineNumber = key,
                        displayNumber = keyStripped,
                        outboundGid = outbound,
                        returnGid = returnGid
                    )
                )
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .take(limit)
            .map { it.third }
    }

    fun getStopById(id: Long): Stop? = stopsById[id]

    /** Returns the cached station code if known, otherwise the deterministic 4-digit fallback. */
    fun getDisplayStationCode(stop: Stop): String {
        memoryCache[stop.id]?.stationCode?.takeIf { it.isNotBlank() }?.let { return it }
        val idStr = stop.id.toString()
        return if (idStr.length >= 4) idStr.takeLast(4) else idStr
    }

    fun searchStops(query: String, limit: Int = 20): List<Stop> {
        val asciiTrimmed = PersianUtils.toAsciiDigits(query).trim()
        val codeQuery = asciiTrimmed
            .replace(CODE_PREFIX_REGEX, "")
            .trim()
        val isNumericCode = codeQuery.length >= 2 && codeQuery.all { it.isDigit() }

        val normQuery = PersianUtils.normalizeForSearch(query)
        if (normQuery.isBlank() && !isNumericCode) return emptyList()

        val exactCodeMatches = mutableListOf<Stop>()
        val prefixCodeMatches = mutableListOf<Stop>()
        val nameMatches = mutableListOf<Stop>()

        for ((stop, normName) in normalizedIndex) {
            if (isNumericCode) {
                val stationCode = getDisplayStationCode(stop)
                val fullId = stop.id.toString()
                if (stationCode == codeQuery || fullId == codeQuery) {
                    exactCodeMatches.add(stop)
                    continue
                } else if (stationCode.startsWith(codeQuery) || fullId.endsWith(codeQuery)) {
                    prefixCodeMatches.add(stop)
                    continue
                }
            }
            if (normQuery.isNotBlank() && normName.contains(normQuery)) {
                nameMatches.add(stop)
            }
        }

        return (exactCodeMatches + prefixCodeMatches + nameMatches)
            .distinctBy { it.id }
            .take(limit)
    }

    fun getNearbyStops(lat: Double, lng: Double, limit: Int = 10): List<Pair<Stop, Double>> {
        if (stopsList.isEmpty()) return emptyList()
        return stopsList.map { stop ->
            stop to stop.distanceTo(lat, lng)
        }.sortedBy { it.second }.take(limit)
    }

    fun buildFallbackStopDetail(stop: Stop): CachedStopDetail {
        val idStr = stop.id.toString()
        val fallbackCode = if (idStr.length >= 4) idStr.takeLast(4) else idStr
        return CachedStopDetail(
            stopId = stop.id,
            stationCode = fallbackCode,
            addressName = stop.name,
            fullAddress = "اصفهان، ${stop.name}",
            hasPanorama = false
        )
    }

    suspend fun getCachedOrFallbackStopDetail(stop: Stop): CachedStopDetail = withContext(Dispatchers.IO) {
        memoryCache[stop.id]?.let { return@withContext it }

        val diskEntity = runCatching { stopDetailDao.getStopDetail(stop.id) }.getOrNull()
        if (diskEntity != null) {
            val cached = CachedStopDetail(
                stopId = diskEntity.stopId,
                stationCode = diskEntity.stationCode,
                addressName = diskEntity.addressName,
                fullAddress = diskEntity.fullAddress,
                hasPanorama = diskEntity.hasPanorama
            )
            memoryCache[stop.id] = cached
            return@withContext cached
        }

        buildFallbackStopDetail(stop)
    }

    suspend fun getStopDetails(stop: Stop, allowNetwork: Boolean = true): CachedStopDetail = withContext(Dispatchers.IO) {
        memoryCache[stop.id]?.let { return@withContext it }

        val diskEntity = runCatching { stopDetailDao.getStopDetail(stop.id) }.getOrNull()
        if (diskEntity != null) {
            val cached = CachedStopDetail(
                stopId = diskEntity.stopId,
                stationCode = diskEntity.stationCode,
                addressName = diskEntity.addressName,
                fullAddress = diskEntity.fullAddress,
                hasPanorama = diskEntity.hasPanorama
            )
            memoryCache[stop.id] = cached
            return@withContext cached
        }

        if (!allowNetwork) {
            return@withContext buildFallbackStopDetail(stop)
        }

        var stationCode: String? = null
        var addressName: String? = null
        var fullAddress: String? = null
        var hasPanorama = false

        networkMutex.withLock {
            try {
                val addressResp = api.getAddress(
                    AddressRequest(x = stop.lng.toString(), y = stop.lat.toString())
                )
                if (addressResp.isSuccess && addressResp.success != null) {
                    addressName = addressResp.success.name
                    fullAddress = addressResp.success.address
                }
            } catch (_: Exception) {
            }

            try {
                val centerPoint = "${stop.lng} ${stop.lat}"
                val jsonStr = api.searchLocation(
                    searchText = stop.name,
                    centerPoint = centerPoint,
                    gid = stop.id,
                    locationType = 1,
                    subtype = 39
                ).string()
                if (jsonStr.trim().startsWith("[")) {
                    val arr = JSONArray(jsonStr)
                    if (arr.length() > 0) {
                        val obj = arr.getJSONObject(0)
                        stationCode = PersianUtils.extractStationCode(obj.optString("pname"))
                    }
                } else if (jsonStr.trim().startsWith("{")) {
                    val obj = JSONObject(jsonStr)
                    stationCode = PersianUtils.extractStationCode(obj.optString("pname"))
                }
            } catch (_: Exception) {
            }

            try {
                val panoResp = api.getPanoramaImages(lng = stop.lng, lat = stop.lat)
                hasPanorama = panoResp.success
            } catch (_: Exception) {
                hasPanorama = false
            }
        }

        if (stationCode == null) {
            val idStr = stop.id.toString()
            stationCode = if (idStr.length >= 4) idStr.takeLast(4) else idStr
        }

        val result = CachedStopDetail(
            stopId = stop.id,
            stationCode = stationCode,
            addressName = addressName ?: stop.name,
            fullAddress = fullAddress ?: "اصفهان، ${stop.name}",
            hasPanorama = hasPanorama
        )

        memoryCache[stop.id] = result
        runCatching {
            stopDetailDao.insert(
                StopDetailEntity(
                    stopId = stop.id,
                    stationCode = result.stationCode,
                    addressName = result.addressName,
                    fullAddress = result.fullAddress,
                    hasPanorama = result.hasPanorama
                )
            )
        }

        result
    }

    /**
     * Cleans, deduplicates, and sorts arrival items so the soonest active buses always
     * appear at the top, followed by out-of-service lines.
     */
    fun normalizeAndSortArrivals(raw: List<ArrivalItem>): List<ArrivalItem> {
        if (raw.isEmpty()) return emptyList()

        fun sortScore(item: ArrivalItem): Int {
            return when (val parsed = PersianUtils.parseEta(item.eta)) {
                is EtaDisplay.Arriving -> 0
                is EtaDisplay.Active -> (PersianUtils.parseEtaMinutes(item.eta) ?: 999) + 1
                is EtaDisplay.OutOfService -> 10_000
                is EtaDisplay.None -> 20_000
            }
        }

        val sorted = raw.sortedWith(
            compareBy<ArrivalItem> { sortScore(it) }
                .thenBy { it.tripCode ?: Int.MAX_VALUE }
                .thenBy { it.destination.orEmpty() }
        )

        // Deduplicate same active bus (same line + busCode) keeping earliest ETA
        val seenKeys = HashSet<String>()
        val deduped = ArrayList<ArrivalItem>(sorted.size)
        for (item in sorted) {
            val key = if (item.busCode != null) {
                "bus:${item.lineId ?: item.tripCode}:${item.busCode}"
            } else {
                "line:${item.lineId}:${item.tripCode}:${item.destination}"
            }
            if (seenKeys.add(key)) {
                deduped.add(item)
            }
        }
        return deduped
    }

    suspend fun getArrivals(stop: Stop, forceRefresh: Boolean = false): Result<List<ArrivalItem>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            val cached = arrivalsCache[stop.id]
            if (cached != null && (clockMs() - cached.fetchedAtMs) in 0 until minRequestIntervalMs) {
                return@withContext Result.success(cached.items)
            }
        }

        networkMutex.withLock {
            // Enforce 20-second cooldown ONLY for the SAME stop
            val lastForStop = lastArrivalFetchedAtMsByStop[stop.id]
            if (lastForStop != null) {
                val elapsed = (clockMs() - lastForStop).coerceAtLeast(0L)
                val waitMs = minRequestIntervalMs - elapsed
                if (waitMs > 0L) {
                    sleeper(waitMs)
                }
            }

            try {
                val resp = api.getAllArrivalsTime(
                    ArrivalRequest(
                        X = stop.lng.toString(),
                        Y = stop.lat.toString()
                    )
                )
                lastArrivalFetchedAtMsByStop[stop.id] = clockMs()
                if (resp.isSuccess) {
                    val items = normalizeAndSortArrivals(resp.data ?: emptyList())
                    arrivalsCache[stop.id] = CachedArrivals(items = items, fetchedAtMs = clockMs())
                    Result.success(items)
                } else {
                    val serverMsg = resp.message?.takeIf { msg ->
                        msg.isNotBlank() && msg.any { it in '\u0600'..'\u06FF' }
                    } ?: "دریافت زمان‌بندی اتوبوس‌ها از سرور ناموفق بود؛ دوباره تلاش کنید."
                    Result.failure(FriendlyApiException(FriendlyError(serverMsg)))
                }
            } catch (e: Exception) {
                lastArrivalFetchedAtMsByStop[stop.id] = clockMs()
                val mapped = NetworkErrorMapper.map(e)
                Result.failure(FriendlyApiException(mapped, e))
            }
        }
    }

    suspend fun getNotice(): NoticeResponse? = withContext(Dispatchers.IO) {
        networkMutex.withLock {
            try {
                api.getNotice()
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Returns IDs of all stops within [thresholdMeters] of any segment of [polylines].
     */
    fun filterStopsNearPolylines(
        polylines: List<List<Pair<Double, Double>>>,
        thresholdMeters: Double = 75.0
    ): Set<Long> {
        if (polylines.isEmpty() || stopsList.isEmpty()) return emptySet()

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLng = Double.POSITIVE_INFINITY
        var maxLng = Double.NEGATIVE_INFINITY

        for (line in polylines) {
            for ((lat, lng) in line) {
                if (lat < minLat) minLat = lat
                if (lat > maxLat) maxLat = lat
                if (lng < minLng) minLng = lng
                if (lng > maxLng) maxLng = lng
            }
        }
        if (!minLat.isFinite()) return emptySet()

        val padDeg = (thresholdMeters / 111_320.0) + 0.001
        minLat -= padDeg
        maxLat += padDeg
        minLng -= padDeg * 1.3
        maxLng += padDeg * 1.3

        val matched = HashSet<Long>()
        for (stop in stopsList) {
            if (stop.lat < minLat || stop.lat > maxLat || stop.lng < minLng || stop.lng > maxLng) {
                continue
            }
            if (isNearAnyPolyline(stop.lat, stop.lng, polylines, thresholdMeters)) {
                matched.add(stop.id)
            }
        }
        return matched
    }

    private fun isNearAnyPolyline(
        lat: Double,
        lng: Double,
        polylines: List<List<Pair<Double, Double>>>,
        thresholdMeters: Double
    ): Boolean {
        val thresholdSq = thresholdMeters * thresholdMeters
        val cosLat = kotlin.math.cos(Math.toRadians(lat))
        val metersPerLng = 111_320.0 * cosLat
        val px = lng * metersPerLng
        val py = lat * 111_320.0

        for (line in polylines) {
            if (line.isEmpty()) continue
            if (line.size == 1) {
                val (aLat, aLng) = line[0]
                val dx = px - aLng * metersPerLng
                val dy = py - aLat * 111_320.0
                if (dx * dx + dy * dy <= thresholdSq) return true
                continue
            }
            for (i in 0 until line.size - 1) {
                val (aLat, aLng) = line[i]
                val (bLat, bLng) = line[i + 1]
                val ax = aLng * metersPerLng
                val ay = aLat * 111_320.0
                val bx = bLng * metersPerLng
                val by = bLat * 111_320.0

                val abx = bx - ax
                val aby = by - ay
                val abLenSq = abx * abx + aby * aby
                val t = if (abLenSq <= 1e-6) {
                    0.0
                } else {
                    (((px - ax) * abx + (py - ay) * aby) / abLenSq).coerceIn(0.0, 1.0)
                }
                val projX = ax + t * abx
                val projY = ay + t * aby
                val dx = px - projX
                val dy = py - projY
                if (dx * dx + dy * dy <= thresholdSq) return true
            }
        }
        return false
    }

    fun buildGeoJson(
        selectedStopId: Long?,
        nearestStopId: Long?,
        allowedStopIds: Set<Long>? = null
    ): String {
        val targetStops = if (allowedStopIds == null) {
            stopsList
        } else {
            stopsList.filter { it.id in allowedStopIds || it.id == selectedStopId }
        }

        val sb = StringBuilder(targetStops.size * 120 + 100)
        sb.append("{\"type\":\"FeatureCollection\",\"features\":[")
        var first = true
        for (stop in targetStops) {
            if (!first) sb.append(",")
            first = false

            val isSelected = stop.id == selectedStopId
            val isNearest = stop.id == nearestStopId

            sb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[")
            sb.append(stop.lng).append(",").append(stop.lat)
            sb.append("]},\"properties\":{\"id\":").append(stop.id)
            sb.append(",\"name\":\"").append(stop.name.replace("\"", "\\\"")).append("\"")
            sb.append(",\"selected\":").append(isSelected)
            sb.append(",\"isNearest\":").append(isNearest)
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }
}
