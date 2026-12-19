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
import com.example.util.NetworkErrorMapper
import com.example.util.NetworkMonitor
import com.example.util.PersianUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    val arrivalsErrorMessage: String? = null,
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
    val triggeredAlertMessage: String? = null,
    // Pre-built GeoJSON string computed off-thread only when map markers/route selection change.
    val stopsGeoJson: String = "{\"type\":\"FeatureCollection\",\"features\":[]}",
    // Explicit startup milestones so the starter overlay waits cleanly behind initial checks.
    val isLocalStartupReady: Boolean = false,
    val isOnlineStartupReady: Boolean = false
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
    private var nearbyJob: Job? = null
    private var geoJsonJob: Job? = null
    private var lastGeoJsonKey: String? = null
    private var consecutiveNetworkFailures = 0
    private var hasMadeFirstSuccessfulCall = false
    private var hasCheckedOnlineExtras = false
    private var isAppResumed = true

    init {
        val initiallyOnline = networkMonitor.checkInitialConnectivity()
        _uiState.value = _uiState.value.copy(
            isOffline = !initiallyOnline,
            isOnlineStartupReady = !initiallyOnline
        )

        // Always load bundled stops, lines, favorites, and Room cache immediately — even offline!
        initLocalAndOnlineData(isOnline = initiallyOnline)

        // Monitor live network state transitions
        viewModelScope.launch {
            networkMonitor.isOnline.collect { isOnline ->
                if (!isOnline) {
                    _uiState.value = _uiState.value.copy(isOffline = true, isArrivalsLoading = false)
                    stopArrivalsPolling()
                } else if (_uiState.value.isOffline) {
                    _uiState.value = _uiState.value.copy(
                        isOffline = false,
                        arrivalsError = false,
                        arrivalsErrorMessage = null
                    )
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
                    arrivalsError = false,
                    arrivalsErrorMessage = null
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
            scheduleStopsGeoJsonUpdate()
            // The grid can be built immediately once the bundled stop list is in memory.
            refreshFavorites()
            refreshLocationAndNearby()

            if (isOnline) {
                scheduleOnlineExtras()
            } else if (!_uiState.value.isOnlineStartupReady) {
                _uiState.value = _uiState.value.copy(isOnlineStartupReady = true)
            }
            if (stops.isEmpty() && !_uiState.value.isLocalStartupReady) {
                _uiState.value = _uiState.value.copy(isLocalStartupReady = true)
            }
        }
    }

    /**
     * Checks GitHub updates and municipal transit Notice right behind the animated starter so
     * banners/badges are already ready before entering the dashboard (never blocking >3.5s).
     */
    private fun scheduleOnlineExtras() {
        hasCheckedOnlineExtras = true
        val updateJob = checkForUpdates()
        val noticeJob = viewModelScope.launch {
            if (!_uiState.value.isOffline) {
                val notice = repository.getNotice()
                if (notice != null) {
                    onNetworkSuccess()
                    _uiState.value = _uiState.value.copy(notice = notice)
                }
            }
        }
        viewModelScope.launch {
            try {
                withTimeoutOrNull(3_500L) {
                    updateJob.join()
                    noticeJob.join()
                }
            } finally {
                _uiState.value = _uiState.value.copy(isOnlineStartupReady = true)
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

    private fun checkForUpdates(): Job = viewModelScope.launch {
        val update = updateChecker.check() ?: return@launch
        if (_uiState.value.updateAvailable?.versionCode != update.versionCode) {
            _uiState.value = _uiState.value.copy(updateAvailable = update)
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
            AppScreen.MAP -> if (state.selectedStop != null && (state.sheetPosition != SheetPosition.HIDDEN || state.route != null)) {
                state.selectedStop
            } else {
                null
            }
        }
    }

    /** Points the single poller at [activeArrivalStop()], or stops it when there is none. */
    private fun syncArrivalsPolling() {
        val target = activeArrivalStop()
        val state = _uiState.value
        when {
            target == null -> stopArrivalsPolling()
            state.isOffline -> {
                stopArrivalsPolling()
                _uiState.value = state.copy(isArrivalsLoading = false)
            }
            state.arrivalsError -> {
                // Keep auto-polling stopped after a failure until the user taps Retry or picks another stop.
                stopArrivalsPolling()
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
            isArrivalsLoading = false,
            arrivalsError = false,
            arrivalsErrorMessage = null,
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
        val current = _uiState.value
        val promotedStop = current.popupStop
        if (promotedStop != null) {
            _uiState.value = current.copy(
                selectedStop = promotedStop,
                selectedStopDetail = current.popupStopDetail ?: repository.buildFallbackStopDetail(promotedStop),
                popupStop = null,
                popupStopDetail = null
            )
        }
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
        viewModelScope.launch {
            val matched = withContext(Dispatchers.Default) {
                repository.filterStopsNearPolylines(polylines)
            }
            if (matched.isNotEmpty() && _uiState.value.route != null) {
                _uiState.value = _uiState.value.copy(routeStopIds = matched)
                scheduleStopsGeoJsonUpdate()
            }
        }
    }

    fun closeRoute() {
        if (_uiState.value.route == null) return
        _uiState.value = _uiState.value.copy(route = null, routeStopIds = null)
        scheduleStopsGeoJsonUpdate()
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
        nearbyJob?.cancel()
        nearbyJob = viewModelScope.launch {
            val nearby = withContext(Dispatchers.Default) {
                repository.getNearbyStops(lat, lng, limit = 10)
            }
            val nearest = nearby.firstOrNull()?.first
            if (nearest?.id != _uiState.value.nearestStop?.id || _uiState.value.nearbyStops != nearby) {
                _uiState.value = _uiState.value.copy(
                    nearbyStops = nearby,
                    nearestStop = nearest
                )
                scheduleStopsGeoJsonUpdate()
            }
        }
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
            isArrivalsLoading = false,
            arrivalsError = false,
            arrivalsErrorMessage = null,
            secondsSinceUpdate = 0
        )
        scheduleStopsGeoJsonUpdate()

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
            searchJob = viewModelScope.launch {
                val (lineMatches, stopMatches) = withContext(Dispatchers.Default) {
                    repository.searchLines(query, limit = 6) to repository.searchStops(query, limit = 20)
                }
                if (_uiState.value.searchQuery == query) {
                    _uiState.value = _uiState.value.copy(
                        lineSearchResults = lineMatches,
                        searchResults = stopMatches,
                        isSearchActive = true
                    )
                }
            }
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
        if (position == SheetPosition.HIDDEN && _uiState.value.route == null) {
            clearSelectedStopState()
        } else {
            syncArrivalsPolling()
        }
    }

    fun clearSelectedStop() {
        clearSelectedStopState()
        if (_uiState.value.sheetPosition == SheetPosition.HIDDEN) {
            _uiState.value = _uiState.value.copy(sheetPosition = SheetPosition.COLLAPSED)
        }
    }

    private fun clearSelectedStopState() {
        stopArrivalsPolling()
        _uiState.value = _uiState.value.copy(
            selectedStop = null,
            selectedStopDetail = null,
            arrivals = emptyList(),
            arrivalsError = false,
            arrivalsErrorMessage = null,
            isArrivalsLoading = false
        )
        scheduleStopsGeoJsonUpdate()
    }

    /**
     * Back navigation handling inside sheet:
     * EXPANDED -> COLLAPSED (keeping stop & live map buses intact)
     * COLLAPSED -> HIDDEN (if route open) or deselects stop -> HIDDEN
     */
    fun handleBackPressed(): Boolean {
        return when (_uiState.value.sheetPosition) {
            SheetPosition.EXPANDED -> {
                setSheetPosition(SheetPosition.COLLAPSED)
                true
            }
            SheetPosition.COLLAPSED -> {
                when {
                    _uiState.value.isSearchActive -> {
                        closeSearch()
                        true
                    }
                    _uiState.value.route != null -> {
                        setSheetPosition(SheetPosition.HIDDEN)
                        true
                    }
                    _uiState.value.selectedStop != null -> {
                        clearSelectedStop()
                        true
                    }
                    else -> {
                        setSheetPosition(SheetPosition.HIDDEN)
                        true
                    }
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
    fun retryArrivals() {
        val stop = activeArrivalStop() ?: return
        if (_uiState.value.isArrivalsLoading) return
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isOffline = true,
                isArrivalsLoading = false,
                arrivalsError = true,
                arrivalsErrorMessage = NetworkErrorMapper.offlineError().message
            )
            stopArrivalsPolling()
            return
        }
        consecutiveNetworkFailures = 0
        _uiState.value = _uiState.value.copy(
            isOffline = false,
            isArrivalsLoading = true,
            arrivalsError = false,
            arrivalsErrorMessage = null
        )
        startArrivalsPollingSession(stop, bypassCacheOnFirstPass = true)
    }

    /**
     * Single unified arrivals coroutine for [stop]:
     * - Eliminates race conditions between an initial fetch and the periodic loop
     * - Verifies [activeArrivalStop] still matches [stop] before mutating UI state
     * - Respects the per-stop 20-second cooldown smoothly
     * - Stops auto-polling completely whenever a request fails so errors never loop every 20s
     */
    private fun startArrivalsPollingSession(
        stop: Stop,
        bypassCacheOnFirstPass: Boolean = false
    ) {
        pollingJob?.cancel()
        pollingStopId = stop.id

        if (!isAppResumed || _uiState.value.isOffline) {
            _uiState.value = _uiState.value.copy(isArrivalsLoading = false)
            pollingStopId = null
            return
        }

        pollingJob = viewModelScope.launch {
            var isFirstPass = true
            while (isActive && isAppResumed && !_uiState.value.isOffline && activeArrivalStop()?.id == stop.id) {
                val freshCacheAge = if (isFirstPass && !bypassCacheOnFirstPass) {
                    repository.freshCachedArrivalsAgeSeconds(stop.id)
                } else {
                    null
                }

                if (freshCacheAge != null) {
                    // Instant cache hit (< 20s old) — zero network call!
                    val cachedResult = repository.getArrivals(stop, forceRefresh = false)
                    if (!isActive || activeArrivalStop()?.id != stop.id) return@launch
                    cachedResult.onSuccess { arrivals ->
                        _uiState.value = _uiState.value.copy(
                            arrivals = arrivals,
                            isArrivalsLoading = false,
                            arrivalsError = false,
                            arrivalsErrorMessage = null,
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

                // If retrying/returning to the SAME stop inside its 20s cooldown window,
                // wait out the remaining cooldown once before sending the request.
                val cooldown = repository.remainingCooldownSecondsForStop(stop.id)
                if (cooldown > 0) {
                    _uiState.value = _uiState.value.copy(
                        isArrivalsLoading = true,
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
                val result = repository.getArrivals(stop, forceRefresh = !isFirstPass || bypassCacheOnFirstPass)
                isFirstPass = false

                // Guard against stale stop selection before writing UI state
                if (!isActive || activeArrivalStop()?.id != stop.id) return@launch

                var failed = false
                result.onSuccess { arrivals ->
                    onNetworkSuccess()
                    _uiState.value = _uiState.value.copy(
                        arrivals = arrivals,
                        isArrivalsLoading = false,
                        arrivalsError = false,
                        arrivalsErrorMessage = null,
                        secondsSinceUpdate = 0
                    )
                    evaluateArrivalAlerts(stop, arrivals)
                }.onFailure { err ->
                    failed = true
                    val mapped = NetworkErrorMapper.map(err, isOnline = networkMonitor.checkInitialConnectivity())
                    onNetworkFailure()
                    if (activeArrivalStop()?.id == stop.id) {
                        _uiState.value = _uiState.value.copy(
                            isArrivalsLoading = false,
                            arrivalsError = true,
                            arrivalsErrorMessage = mapped.message
                        )
                    }
                }

                if (failed) {
                    // Stop auto-polling immediately on error instead of retrying every 20s in a loop.
                    pollingStopId = null
                    return@launch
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

    private fun scheduleStopsGeoJsonUpdate() {
        val state = _uiState.value
        val selectedId = state.selectedStop?.id
        val nearestId = state.nearestStop?.id
        val routeIds = if (state.route != null) state.routeStopIds else null
        val key = "${state.stops.size}|$selectedId|$nearestId|${routeIds?.size ?: -1}|${routeIds?.hashCode() ?: 0}"
        if (key == lastGeoJsonKey && state.stopsGeoJson.length > 50) return
        lastGeoJsonKey = key

        geoJsonJob?.cancel()
        geoJsonJob = viewModelScope.launch {
            val json = withContext(Dispatchers.Default) {
                repository.buildGeoJson(
                    selectedStopId = selectedId,
                    nearestStopId = nearestId,
                    allowedStopIds = routeIds
                )
            }
            _uiState.value = _uiState.value.copy(
                stopsGeoJson = json,
                isLocalStartupReady = _uiState.value.isLocalStartupReady || _uiState.value.stops.isNotEmpty()
            )
        }
    }

    fun getGeoJsonData(): String = _uiState.value.stopsGeoJson

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        searchJob?.cancel()
        nearbyJob?.cancel()
        geoJsonJob?.cancel()
    }
}
