package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.example.R
import com.example.data.route.RouteOverlaySource
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.BusViewModel
import com.example.util.PersianUtils

@Composable
fun MapScreen(
    viewModel: BusViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.onLocationPermissionGranted()
        } else {
            viewModel.dismissLocationRationale()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Alert still vibrates & shows in-app banner even if denied */ }

    BackHandler(enabled = true) {
        val handled = viewModel.handleBackPressed()
        if (!handled) {
            viewModel.setAppScreen(AppScreen.FAVORITES)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("map_screen_root")
    ) {
        // 1. MapLibre Map View Layer
        MapLibreContainer(
            isDarkTheme = uiState.isDarkTheme,
            geoJsonData = uiState.stopsGeoJson,
            selectedStop = uiState.selectedStop,
            focusTarget = uiState.focusTarget,
            focusToken = uiState.focusToken,
            sheetPosition = uiState.sheetPosition,
            route = uiState.route,
            onStopClicked = { stopId ->
                val stop = viewModel.getStopById(stopId)
                if (stop != null) {
                    viewModel.selectStop(stop, fromUserAction = true)
                }
            },
            onCameraCenterChanged = { lat, lng ->
                viewModel.updateCameraCenter(lat, lng)
            },
            onCenterStopChanged = { id -> viewModel.onCenterStopChanged(id) },
            onRoutePolylinesLoaded = { polylines -> viewModel.updateRouteStopsFromPolylines(polylines) }
        )

        // 2. Top Floating Controls: Offline Banner, Notice, Search Bar, Route Chip, Location Rationale
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
        ) {
            OfflineModeBanner(
                isOffline = uiState.isOffline,
                isChecking = uiState.isCheckingInternet,
                onRetry = { viewModel.retryConnection() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            if (uiState.notice?.isActive == true && !uiState.notice?.notice.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("notice_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = uiState.notice?.notice.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                }
            }

            FloatingSearchBar(
                query = uiState.searchQuery,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                isActive = uiState.isSearchActive,
                searchResults = uiState.searchResults,
                onStopSelected = { stop ->
                    viewModel.selectStop(stop, fromUserAction = true)
                },
                onClearSearch = { viewModel.closeSearch() },
                lineResults = uiState.lineSearchResults,
                onLineSelected = { line ->
                    viewModel.showRouteForLine(line)
                },
                stationCodeProvider = { stop -> viewModel.getDisplayStationCode(stop) }
            )

            // Prominent Back-to-Home pill below the search bar
            Surface(
                onClick = { viewModel.setAppScreen(AppScreen.FAVORITES) },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .testTag("map_back_home_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "بازگشت به صفحه اصلی",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "صفحه اصلی",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            uiState.route?.let { route ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("route_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Route,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                id = R.string.route_of_line,
                                route.lineNumber?.let { PersianUtils.toPersianDigits(it) }
                                    ?: PersianUtils.toPersianDigits(route.lineId.toString())
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                        if (route.returnGid != null) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(Color(RouteOverlaySource.COLOR_OUTBOUND_LINE), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = stringResource(id = R.string.route_outbound),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(Color(RouteOverlaySource.COLOR_RETURN_LINE), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = stringResource(id = R.string.route_return),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        IconButton(onClick = { viewModel.closeRoute() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(id = R.string.close_route),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.showLocationRationale,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                LocationRationaleCard(
                    onRequestPermission = {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    onDismiss = { viewModel.dismissLocationRationale() }
                )
            }
        }

        // 3. Floating Quick Action Buttons (My Location & Theme Toggle)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = { viewModel.toggleTheme() },
                    modifier = Modifier.testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = if (uiState.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = stringResource(id = R.string.toggle_theme),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = {
                        if (uiState.hasLocationPermission) {
                            viewModel.refreshLocationAndNearby()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    modifier = Modifier.testTag("my_location_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = stringResource(id = R.string.my_location),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 4. Three-Anchor Bottom Sheet
        val currentSelected = uiState.selectedStop
        BusBottomSheet(
            sheetPosition = uiState.sheetPosition,
            onPositionChange = { newPos -> viewModel.setSheetPosition(newPos) },
            selectedStop = currentSelected,
            stopDetail = uiState.selectedStopDetail,
            arrivals = uiState.arrivals,
            isArrivalsLoading = uiState.isArrivalsLoading,
            arrivalsError = uiState.arrivalsError,
            secondsSinceUpdate = uiState.secondsSinceUpdate,
            nearbyStops = uiState.nearbyStops,
            centerStop = uiState.centerStop,
            centerStopDistance = uiState.centerStopDistance,
            selectedStopIsFavorite = currentSelected?.let { viewModel.isFavorite(it) } ?: false,
            onSelectStop = { stop -> viewModel.selectStop(stop, fromUserAction = true) },
            onToggleFavorite = { stop -> viewModel.toggleFavorite(stop) },
            onShowRoute = { lineId -> viewModel.showRoute(lineId) },
            isOffline = uiState.isOffline,
            arrivalsErrorMessage = uiState.arrivalsErrorMessage,
            onRetryArrivals = viewModel::retryArrivals,
            onClearSelectedStop = viewModel::clearSelectedStop,
            isAlertArmed = currentSelected?.let { stop ->
                { arrival -> viewModel.isAlertArmed(stop.id, arrival) }
            },
            onToggleAlert = currentSelected?.let { stop ->
                { arrival ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.toggleArrivalAlert(stop, arrival)
                }
            }
        )
    }
}
