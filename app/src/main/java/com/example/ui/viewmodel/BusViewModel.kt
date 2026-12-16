package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.location.Location
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppUpdate
import com.example.data.FavoritesStore
import com.example.data.UpdateChecker
import com.example.data.repository.BusRepository
import com.example.data.repository.CachedStopDetail
import com.example.data.repository.LineSearchResult
import com.example.model.ArrivalItem
import com.example.model.NoticeResponse
import com.example.model.Stop
import com.example.util.ArrivalAlertHelper
import com.example.util.LocationHelper
import com.example.util.NetworkMonitor
import com.example.util.PersianUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val PREFS_NAME = "app_settings"
private const val KEY_DARK_THEME = "dark_theme"

/**
 * The stored theme, falling back to the system setting on first launch (when the
 * key has never been written). Without this the app always opened light.
 */
private fun savedTheme(app: Application): Boolean {
    val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (prefs.contains(KEY_DARK_THEME)) return prefs.getBoolean(KEY_DARK_THEME, true)
    return true
}

/** Seconds between arrivals refreshes — also drives the countdown shown to the user. */
const val POLL_INTERVAL_SECONDS = 20

enum class SheetPosition {
    HIDDEN,    // only the drag handle peeks above the bottom edge
    COLLAPSED, // 22% — the nearby list preview
    EXPANDED;  // 90% — full screen, where long lists actually scroll

    /** True while the sheet actually shows content — this is what gates polling. */
    val isOpen: Boolean get() = this != HIDDEN && this != COLLAPSED
}

/** The two top-level screens. No navigation library: this is one field. */
enum class AppScreen { FAVORITES, MAP }

/** A row of the home grid: the bundled stop plus the label the user chose for it. */
data class FavoriteTile(val stop: Stop, val label: String)

/**
 * A line to draw on the map, opened by tapping a row's route button.
 *
 * The two directions are separate features in the bus_line tile layer:
 * - outboundGid: رفت (drawn in Royal Blue with emerald wave and forward arrows)
 * - returnGid: برگشت (drawn in Warm Amber with golden wave and return arrows)
 */
data class RouteOverlay(
    val outboundGid: Long,
    val returnGid: Long?,
    val lineNumber: String?,
    val lineId: Int,
    val token: Int
)

data class BusUiState(
    val isOffline: Boolean = false,
    val isCheckingInternet: Boolean = false,
    val stops: List<Stop> = emptyList(),
    val selectedStop: Stop? = null,
    val selectedStopDetail: CachedStopDetail? = null,
    val arrivals: List<ArrivalItem> = emptyList(),
    val isArrivalsLoading: Boolean = false,
    val arrivalsError: Boolean = false,
    val secondsSinceUpdate: Int = 0,
    val nearbyStops: List<Pair<Stop, Double>> = emptyList(),
    val nearestStop: Stop? = null,
    val sheetPosition: SheetPosition = SheetPosition.COLLAPSED,
    val searchQuery: String = "",
    val searchResults: List<Stop> = emptyList(),
    val lineSearchResults: List<LineSearchResult> = emptyList(),
    val isSearchActive: Boolean = false,
    val showLocationRationale: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val userLocation: Location? = null,
    /** Stop sitting under the fixed map pin, if any — drives the hint card. */
    val centerStop: Stop? = null,
    val centerStopDistance: Double? = null,
    val cameraCenter: Pair<Double, Double> = 32.6480 to 51.6673, // Isfahan center: lat, lng
    val isDarkTheme: Boolean = false,
    val notice: NoticeResponse? = null,
    // One-shot camera request (lat, lng). focusToken increments so an identical
    // target still triggers a new move — the map only ever reacts to the token.
    val focusTarget: Pair<Double, Double>? = null,
    val focusToken: Int = 0,
    // Landing screen is Favorites; the map is entered from it.
    val appScreen: AppScreen = AppScreen.FAVORITES,
    val favoriteTiles: List<FavoriteTile> = emptyList(),
    // Stop behind the home-screen popup, plus its cached detail for the header.
    val popupStop: Stop? = null,
    val popupStopDetail: CachedStopDetail? = null,
    // A newer release exists on GitHub; null when there is nothing to offer.
    val updateAvailable: AppUpdate? = null,
    // Line drawn on the map, or null when nothing is being drawn.
    val route: RouteOverlay? = null,
    // When a route is active, only these stop IDs are rendered on the map.
    val routeStopIds: Set<Long>? = null,
    // Armed 2-minute arrival alerts ("<stopId>:<lineKey>") and latest fired banner message.
    val armedAlertKeys: Set<String> = emptySet(),
    val triggeredAlertMessage: String? = null
)

class BusViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BusRepository(application)
    private val networkMonitor = NetworkMonitor(application)
    private val locationHelper = LocationHelper(application)
    private val favoritesStore = FavoritesStore(application)
    private val updateChecker = UpdateChecker(application)
    private val alertHelper = ArrivalAlertHelper(application)
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(BusUiState(isDarkTheme = savedTheme(application)))
    val uiState: StateFlow<BusUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private var pollingStopId: Long? = null
    private var searchJob: Job? = null
    private var consecutiveNetworkFailures = 0
    private var hasMadeFirstSuccessfulCall = false
    private var hasCheckedOnlineExtras = false
    private var isAppResumed = true

    init {
        val initiallyOnline = networkMonitor.checkInitialConnectivity()
        _uiState.value = _uiState.value.copy(isOffline = !initiallyOnline)

        // Always load bundled stops, lines, favorites, and Room cache immediately — even offline!
        initLocalAndOnlineData(isOnline = initiallyOnline)

        // Monitor live network state transitions
        viewModelScope.launch {
            networkMonitor.isOnline.collect { isOnline ->
                if (!isOnline) {
                    _uiState.value = _uiState.value.copy(isOffline = true, isArrivalsLoading = false)
                    stopArrivalsPolling()
                } else if (_uiState.value.isOffline) {
                    _uiState.value = _uiState.value.copy(isOffline = false, arrivalsError = false)
                    consecutiveNetworkFailures = 0
                    if (!hasCheckedOnlineExtras) {
                        scheduleOnlineExtras()
                    }
                    syncArrivalsPolling()
                }
            }
        }
    }

    fun retryConnection() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCheckingInternet = true)
            delay(500)
            val isOnline = networkMonitor.checkInitialConnectivity()
            if (isOnline) {
                consecutiveNetworkFailures = 0
                _uiState.value = _uiState.value.copy(
                    isOffline = false,
                    isCheckingInternet = false,
                    arrivalsError = false
                )
                if (_uiState.value.stops.isEmpty()) {
                    initLocalAndOnlineData(isOnline = true)
                } else {
                    if (!hasCheckedOnlineExtras) scheduleOnlineExtras()
                    syncArrivalsPolling()
                }
            } else {
                _uiState.value = _uiState.value.copy(isOffline = true, isCheckingInternet = false)
            }
        }
    }

    private fun initLocalAndOnlineData(isOnline: Boolean) {
        viewModelScope.launch {
            val stops = repository.loadStops()
            _uiState.value = _uiState.value.copy(
                stops = stops,
                hasLocationPermission = locationHelper.hasLocationPermission()
            )
            // The grid can be built immediately once the bundled stop list is in memory.
            refreshFavorites()
            refreshLocationAndNearby()

            if (isOnline) {
                scheduleOnlineExtras()
            }
        }
    }

    /**
     * Checks GitHub updates immediately (separate host) and defers the optional city
     * Notice call until the user is idle so the very first stop tap is never delayed
     * behind the 20-second municipal API cooldown.
     */
    private fun scheduleOnlineExtras() {
        hasCheckedOnlineExtras = true
        checkForUpdates()
        viewModelScope.launch {
            delay(22_000L)
            if (!_uiState.value.isOffline && activeArrivalStop() == null) {
                val notice = repository.getNotice()
                if (notice != null) {
                    onNetworkSuccess()
                    _uiState.value = _uiState.value.copy(notice = notice)
                }
            }
        }
    }

    fun getStopById(id: Long): Stop? = repository.getStopById(id)

    fun getDisplayStationCode(stop: Stop): String = repository.getDisplayStationCode(stop)

    // ------------------------------------------------------------- favourites

    /**
     * Rebuilds the home grid from the store. A saved id whose stop is no longer in
     * the bundled list is dropped rather than rendered as an orphan tile.
     */
    private fun refreshFavorites() {
        val tiles = favoritesStore.list().mapNotNull { favorite ->
            val stop = getStopById(favorite.id) ?: return@mapNotNull null
            FavoriteTile(stop, favoritesStore.labelFor(favorite.id, stop.name))
        }
        _uiState.value = _uiState.value.copy(favoriteTiles = tiles)
    }

    fun isFavorite(stop: Stop): Boolean = favoritesStore.isFavorite(stop.id)

    fun toggleFavorite(stop: Stop) {
        if (favoritesStore.isFavorite(stop.id)) favoritesStore.remove(stop.id)
        else favoritesStore.add(stop.id)
        refreshFavorites()
    }

    fun removeFavorite(stop: Stop) {
        favoritesStore.remove(stop.id)
        refreshFavorites()
    }

    // ------------------------------------------------------------- update check

    private fun checkForUpdates() {
        viewModelScope.launch {
            val update = updateChecker.check() ?: return@launch
            if (_uiState.value.updateAvailable?.versionCode != update.versionCode) {
                _uiState.value = _uiState.value.copy(updateAvailable = update)
            }
        }
    }

    /** Remembered per version: the banner will not come back until the next release. */
    fun dismissUpdate() {
        val update = _uiState.value.updateAvailable ?: return
        updateChecker.markDismissed(update.versionCode)
        _uiState.value = _uiState.value.copy(updateAvailable = null)
    }

    fun openUpdate() {
        val url = _uiState.value.updateAvailable?.apkUrl ?: return
        runCatching { getApplication<Application>().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    /** @return false when the label was refused (blank or too long); state is untouched. */
    fun renameFavorite(stop: Stop, label: String): Boolean {
        if (!favoritesStore.rename(stop.id, label)) return false
        refreshFavorites()
        return true
    }

    // --------------------------------------------------------- smart arrival alerts

    fun alertKeyFor(stopId: Long, arrival: ArrivalItem): String {
        val lineToken = arrival.lineId?.toString()
            ?: arrival.tripCode?.toString()
            ?: arrival.destination.orEmpty()
        return "$stopId:$lineToken"
    }

    fun isAlertArmed(stopId: Long, arrival: ArrivalItem): Boolean {
        return _uiState.value.armedAlertKeys.contains(alertKeyFor(stopId, arrival))
    }

    fun toggleArrivalAlert(stop: Stop, arrival: ArrivalItem) {
        val key = alertKeyFor(stop.id, arrival)
        val current = _uiState.value.armedAlertKeys
        val updated = if (current.contains(key)) current - key else current + key
        _uiState.value = _uiState.value.copy(armedAlertKeys = updated)
    }

    fun dismissTriggeredAlert() {
        _uiState.value = _uiState.value.copy(triggeredAlertMessage = null)
    }

    private fun evaluateArrivalAlerts(stop: Stop, arrivals: List<ArrivalItem>) {
        val armed = _uiState.value.armedAlertKeys
        if (armed.isEmpty()) return

        var remainingArmed = armed
        var latestBannerMessage: String? = null
        val app = getApplication<Application>()

        for (arrival in arrivals) {
            val key = alertKeyFor(stop.id, arrival)
            if (!remainingArmed.contains(key)) continue
            val minutes = PersianUtils.parseEtaMinutes(arrival.eta) ?: continue
            if (minutes <= ArrivalAlertHelper.ALERT_THRESHOLD_MINUTES) {
                remainingArmed = remainingArmed - key
                val lineTitle = arrival.destination ?: arrival.tripName ?: stop.name
                val title = app.getString(R.string.alert_triggered_title)
                val body = app.getString(R.string.alert_triggered_body, lineTitle, stop.name)
                alertHelper.triggerAlert(title = title, message = body, lineKey = key)
                latestBannerMessage = body
            }
        }

        if (remainingArmed != armed || latestBannerMessage != null) {
            _uiState.value = _uiState.value.copy(
                armedAlertKeys = remainingArmed,
                triggeredAlertMessage = latestBannerMessage ?: _uiState.value.triggeredAlertMessage
            )
        }
    }

    // ------------------------------------------------------- screen and popup

    fun setAppScreen(screen: AppScreen) {
        if (screen == _uiState.value.appScreen) return
        // Switching screens must never leave a poller running behind us.
        _uiState.value = _uiState.value.copy(
            appScreen = screen,
            popupStop = null,
            popupStopDetail = null,
            route = if (screen == AppScreen.FAVORITES) null else _uiState.value.route,
            routeStopIds = if (screen == AppScreen.FAVORITES) null else _uiState.value.routeStopIds
        )
        syncArrivalsPolling()
    }

    /**
     * The one stop allowed to poll right now: the popup on the home screen, or the
     * open panel on the map — never both.
     */
    private fun activeArrivalStop(): Stop? {
        val state = _uiState.value
        return when (state.appScreen) {
            AppScreen.FAVORITES -> state.popupStop
            AppScreen.MAP -> if (state.sheetPosition.isOpen) state.selectedStop else null
        }
    }

    /** Points the single poller at [activeArrivalStop()], or stops it when there is none. */
    private fun syncArrivalsPolling() {
        val target = activeArrivalStop()
        when {
            target == null -> stopArrivalsPolling()
            _uiState.value.isOffline -> {
                stopArrivalsPolling()
                _uiState.value = _uiState.value.copy(isArrivalsLoading = false)
            }
            target.id != pollingStopId || pollingJob?.isActive != true -> {
                startArrivalsPollingSession(target)
            }
        }
    }

    fun openArrivalPopup(stop: Stop) {
        _uiState.value = _uiState.value.copy(
            popupStop = stop,
            popupStopDetail = repository.buildFallbackStopDetail(stop),
            arrivals = emptyList(),
            arrivalsError = false,
            secondsSinceUpdate = 0
        )
        viewModelScope.launch {
            val details = repository.getCachedOrFallbackStopDetail(stop)
            if (_uiState.value.popupStop?.id == stop.id) {
                _uiState.value = _uiState.value.copy(popupStopDetail = details)
            }
        }
        syncArrivalsPolling()
    }

    fun closeArrivalPopup() {
        if (_uiState.value.popupStop == null) return
        _uiState.value = _uiState.value.copy(popupStop = null, popupStopDetail = null)
        syncArrivalsPolling()
    }

    // -------------------------------------------------------------- route overlay

    /**
     * Draws the path of [lineId] on the map. Both directions come from the bundled
     * line table, so this costs no request; an unknown line still draws its own gid
     * rather than doing nothing.
     */
    fun showRoute(lineId: Int) {
        if (_uiState.value.appScreen != AppScreen.MAP) setAppScreen(AppScreen.MAP)
        if (_uiState.value.sheetPosition == SheetPosition.EXPANDED) {
            setSheetPosition(SheetPosition.COLLAPSED)
        }
        viewModelScope.launch {
            val number = repository.getLineNumberForGid(lineId.toLong())
            val directions = if (number != null) repository.getLineDirections(number) else null
            val rGid = directions?.first
            val bGid = directions?.second
            val outbound = rGid ?: (bGid ?: lineId.toLong())
            val returnVal = if (rGid != null && bGid != null && rGid != bGid) bGid else null
            _uiState.value = _uiState.value.copy(
                route = RouteOverlay(
                    outboundGid = outbound,
                    returnGid = returnVal,
                    lineNumber = number?.trimStart('0')?.ifEmpty { "0" },
                    lineId = lineId,
                    token = (_uiState.value.route?.token ?: 0) + 1
                ),
                routeStopIds = null
            )
        }
    }

    fun showRouteForLine(line: LineSearchResult) {
        closeSearch()
        if (_uiState.value.appScreen != AppScreen.MAP) setAppScreen(AppScreen.MAP)
        if (_uiState.value.sheetPosition == SheetPosition.EXPANDED) {
            setSheetPosition(SheetPosition.COLLAPSED)
        }
        _uiState.value = _uiState.value.copy(
            route = RouteOverlay(
                outboundGid = line.outboundGid,
                returnGid = line.returnGid,
                lineNumber = line.displayNumber,
                lineId = line.primaryLineId,
                token = (_uiState.value.route?.token ?: 0) + 1
            ),
            routeStopIds = null
        )
    }

    fun updateRouteStopsFromPolylines(polylines: List<List<Pair<Double, Double>>>) {
        if (_uiState.value.route == null) return
        val matched = repository.filterStopsNearPolylines(polylines)
        if (matched.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(routeStopIds = matched)
        }
    }

    fun closeRoute() {
        if (_uiState.value.route == null) return
        _uiState.value = _uiState.value.copy(route = null, routeStopIds = null)
    }

    private fun onNetworkSuccess() {
        consecutiveNetworkFailures = 0
        if (_uiState.value.isOffline) {
            _uiState.value = _uiState.value.copy(isOffline = false)
        }
        if (!hasMadeFirstSuccessfulCall) {
            hasMadeFirstSuccessfulCall = true
            if (!locationHelper.hasLocationPermission()) {
                _uiState.value = _uiState.value.copy(showLocationRationale = true)
            }
        }
    }

    private fun onNetworkFailure() {
        consecutiveNetworkFailures++
        if (consecutiveNetworkFailures >= 2 && !networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(isOffline = true, isArrivalsLoading = false)
            stopArrivalsPolling()
        }
    }

    fun dismissLocationRationale() {
        _uiState.value = _uiState.value.copy(showLocationRationale = false)
    }

    fun onLocationPermissionGranted() {
        _uiState.value = _uiState.value.copy(
            hasLocationPermission = true,
            showLocationRationale = false
        )
        refreshLocationAndNearby()
    }

    fun updateCameraCenter(lat: Double, lng: Double) {
        _uiState.value = _uiState.value.copy(cameraCenter = lat to lng)
        if (!_uiState.value.hasLocationPermission || _uiState.value.userLocation == null) {
            updateNearbyStops(lat, lng)
        }
    }

    fun onCenterStopChanged(id: Long?) {
        val stop = id?.let { getStopById(it) }
        _uiState.value = _uiState.value.copy(
            centerStop = stop,
            centerStopDistance = stop?.let { s ->
                _uiState.value.userLocation?.let { s.distanceTo(it.latitude, it.longitude) }
            }
        )
    }

    fun refreshLocationAndNearby() {
        viewModelScope.launch {
            if (locationHelper.hasLocationPermission()) {
                val loc = locationHelper.getCurrentLocation()
                if (loc != null) {
                    _uiState.value = _uiState.value.copy(userLocation = loc)
                    updateNearbyStops(loc.latitude, loc.longitude)
                    emitFocus(loc.latitude, loc.longitude)
                    return@launch
                }
            }
            val (lat, lng) = _uiState.value.cameraCenter
            updateNearbyStops(lat, lng)
        }
    }

    private fun emitFocus(lat: Double, lng: Double) {
        _uiState.value = _uiState.value.copy(
            focusTarget = lat to lng,
            focusToken = _uiState.value.focusToken + 1
        )
    }

    private fun updateNearbyStops(lat: Double, lng: Double) {
        val nearby = repository.getNearbyStops(lat, lng, limit = 10)
        val nearest = nearby.firstOrNull()?.first
        _uiState.value = _uiState.value.copy(
            nearbyStops = nearby,
            nearestStop = nearest
        )
    }

    fun selectStop(stop: Stop, fromUserAction: Boolean = true) {
        _uiState.value = _uiState.value.copy(
            selectedStop = stop,
            selectedStopDetail = repository.buildFallbackStopDetail(stop),
            arrivals = emptyList(),
            sheetPosition = if (fromUserAction) SheetPosition.EXPANDED else _uiState.value.sheetPosition,
            isSearchActive = false,
            searchQuery = "",
            searchResults = emptyList(),
            lineSearchResults = emptyList(),
            arrivalsError = false,
            secondsSinceUpdate = 0
        )

        // Load cached/Room stop details immediately (zero network calls)
        viewModelScope.launch {
            val details = repository.getCachedOrFallbackStopDetail(stop)
            if (_uiState.value.selectedStop?.id == stop.id) {
                _uiState.value = _uiState.value.copy(selectedStopDetail = details)
            }
        }

        syncArrivalsPolling()
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                lineSearchResults = emptyList(),
                isSearchActive = false
            )
        } else {
            // Compute both line and stop matches atomically so line results stay at the top
            val lineMatches = repository.searchLines(query, limit = 6)
            val stopMatches = repository.searchStops(query, limit = 20)
            _uiState.value = _uiState.value.copy(
                lineSearchResults = lineMatches,
                searchResults = stopMatches,
                isSearchActive = true
            )
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isSearchActive = false,
            searchQuery = "",
            searchResults = emptyList(),
            lineSearchResults = emptyList()
        )
    }

    fun setSheetPosition(position: SheetPosition) {
        _uiState.value = _uiState.value.copy(sheetPosition = position)
        if (!position.isOpen) {
            stopArrivalsPolling()
            _uiState.value = _uiState.value.copy(
                selectedStop = null,
                selectedStopDetail = null,
                arrivals = emptyList(),
                arrivalsError = false,
                isArrivalsLoading = false
            )
        } else {
            syncArrivalsPolling()
        }
    }

    /**
     * Back navigation handling inside sheet:
     * EXPANDED -> COLLAPSED -> HIDDEN -> returns false (can exit app)
     */
    fun handleBackPressed(): Boolean {
        return when (_uiState.value.sheetPosition) {
            SheetPosition.EXPANDED -> {
                setSheetPosition(SheetPosition.COLLAPSED)
                true
            }
            SheetPosition.COLLAPSED -> {
                if (_uiState.value.isSearchActive) {
                    closeSearch()
                    true
                } else {
                    setSheetPosition(SheetPosition.HIDDEN)
                    true
                }
            }
            SheetPosition.HIDDEN -> false
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        _uiState.value = _uiState.value.copy(isDarkTheme = next)
        prefs.edit().putBoolean(KEY_DARK_THEME, next).apply()
    }

    fun setAppResumed(resumed: Boolean) {
        isAppResumed = resumed
        if (resumed) syncArrivalsPolling() else stopArrivalsPolling()
    }

    /**
     * Single unified arrivals coroutine for [stop]:
     * - Eliminates race conditions between an initial fetch and the periodic loop
     * - Verifies [activeArrivalStop] still matches [stop] before mutating UI state
     * - Respects the global 20-second cooldown smoothly when switching between stops
     */
    private fun startArrivalsPollingSession(stop: Stop) {
        pollingJob?.cancel()
        pollingStopId = stop.id

        if (!isAppResumed || _uiState.value.isOffline) {
            _uiState.value = _uiState.value.copy(isArrivalsLoading = false)
            return
        }

        pollingJob = viewModelScope.launch {
            var isFirstPass = true
            while (isActive && isAppResumed && !_uiState.value.isOffline && activeArrivalStop()?.id == stop.id) {
                val freshCacheAge = if (isFirstPass) repository.freshCachedArrivalsAgeSeconds(stop.id) else null

                if (freshCacheAge != null) {
                    // Instant cache hit (< 20s old) — zero network call!
                    val cachedResult = repository.getArrivals(stop, forceRefresh = false)
                    if (!isActive || activeArrivalStop()?.id != stop.id) return@launch
                    cachedResult.onSuccess { arrivals ->
                        _uiState.value = _uiState.value.copy(
                            arrivals = arrivals,
                            isArrivalsLoading = false,
                            arrivalsError = false,
                            secondsSinceUpdate = freshCacheAge
                        )
                        evaluateArrivalAlerts(stop, arrivals)
                    }
                    isFirstPass = false
                    val startSec = (freshCacheAge + 1).coerceAtMost(POLL_INTERVAL_SECONDS)
                    for (sec in startSec..POLL_INTERVAL_SECONDS) {
                        delay(1000)
                        if (!isActive || !isAppResumed || _uiState.value.isOffline || activeArrivalStop()?.id != stop.id) {
                            return@launch
                        }
                        _uiState.value = _uiState.value.copy(secondsSinceUpdate = sec)
                    }
                    continue
                }

                // If returning to the SAME stop inside its 20s cooldown window, tick countdown smoothly;
                // a different stop has cooldown == 0 and fetches immediately.
                val cooldown = repository.remainingCooldownSecondsForStop(stop.id)
                if (cooldown > 0) {
                    _uiState.value = _uiState.value.copy(
                        isArrivalsLoading = _uiState.value.arrivals.isEmpty(),
                        secondsSinceUpdate = (POLL_INTERVAL_SECONDS - cooldown).coerceIn(0, POLL_INTERVAL_SECONDS)
                    )
                    for (rem in cooldown downTo 1) {
                        if (!isActive || !isAppResumed || _uiState.value.isOffline || activeArrivalStop()?.id != stop.id) {
                            return@launch
                        }
                        _uiState.value = _uiState.value.copy(
                            secondsSinceUpdate = (POLL_INTERVAL_SECONDS - rem).coerceIn(0, POLL_INTERVAL_SECONDS)
                        )
                        delay(1000)
                    }
                }

                if (!isActive || !isAppResumed || _uiState.value.isOffline || activeArrivalStop()?.id != stop.id) {
                    return@launch
                }

                _uiState.value = _uiState.value.copy(isArrivalsLoading = true)
                val result = repository.getArrivals(stop, forceRefresh = !isFirstPass)
                isFirstPass = false

                // Guard against stale stop selection before writing UI state
                if (!isActive || activeArrivalStop()?.id != stop.id) return@launch

                result.onSuccess { arrivals ->
                    onNetworkSuccess()
                    _uiState.value = _uiState.value.copy(
                        arrivals = arrivals,
                        isArrivalsLoading = false,
                        arrivalsError = false,
                        secondsSinceUpdate = 0
                    )
                    evaluateArrivalAlerts(stop, arrivals)
                }.onFailure {
                    onNetworkFailure()
                    if (activeArrivalStop()?.id == stop.id) {
                        _uiState.value = _uiState.value.copy(
                            isArrivalsLoading = false,
                            arrivalsError = true
                        )
                    }
                }

                for (second in 1..POLL_INTERVAL_SECONDS) {
                    delay(1000)
                    if (!isActive || !isAppResumed || _uiState.value.isOffline || activeArrivalStop()?.id != stop.id) {
                        return@launch
                    }
                    _uiState.value = _uiState.value.copy(secondsSinceUpdate = second)
                }
            }
        }
    }

    private fun stopArrivalsPolling() {
        pollingJob?.cancel()
        pollingJob = null
        pollingStopId = null
    }

    fun getGeoJsonData(): String {
        val state = _uiState.value
        return repository.buildGeoJson(
            selectedStopId = state.selectedStop?.id,
            nearestStopId = state.nearestStop?.id,
            allowedStopIds = if (state.route != null) state.routeStopIds else null
        )
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        searchJob?.cancel()
    }
}
