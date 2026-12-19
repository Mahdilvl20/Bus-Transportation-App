package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.repository.CachedStopDetail
import com.example.model.ArrivalItem
import com.example.model.Stop
import com.example.ui.viewmodel.SheetPosition
import com.example.util.PersianUtils
import kotlinx.coroutines.launch

/** The handle strip opens the panel: HIDDEN -> COLLAPSED -> EXPANDED. */
private fun nextSheetAnchor(position: SheetPosition): SheetPosition = when (position) {
    SheetPosition.HIDDEN -> SheetPosition.COLLAPSED
    SheetPosition.COLLAPSED -> SheetPosition.EXPANDED
    SheetPosition.EXPANDED -> SheetPosition.EXPANDED
}

@Composable
fun BusBottomSheet(
    sheetPosition: SheetPosition,
    onPositionChange: (SheetPosition) -> Unit,
    selectedStop: Stop?,
    stopDetail: CachedStopDetail?,
    arrivals: List<ArrivalItem>,
    isArrivalsLoading: Boolean,
    arrivalsError: Boolean,
    secondsSinceUpdate: Int,
    nearbyStops: List<Pair<Stop, Double>>,
    centerStop: Stop?,
    centerStopDistance: Double?,
    selectedStopIsFavorite: Boolean,
    onSelectStop: (Stop) -> Unit,
    onToggleFavorite: (Stop) -> Unit,
    onShowRoute: (Int) -> Unit,
    isOffline: Boolean = false,
    isAlertArmed: ((ArrivalItem) -> Boolean)? = null,
    onToggleAlert: ((ArrivalItem) -> Unit)? = null,
    arrivalsErrorMessage: String? = null,
    onRetryArrivals: (() -> Unit)? = null,
    onClearSelectedStop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val totalHeightPx = with(density) { maxHeight.toPx() }

        val navBarPx = with(density) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx()
        }
        val handlePx = with(density) { 36.5f.dp.toPx() }
        val clearancePx = with(density) { 16f.dp.toPx() }
        val hiddenOffsetPx = totalHeightPx - (handlePx + navBarPx + clearancePx)
        val collapsedOffsetPx = totalHeightPx * (1f - 0.24f)
        val expandedOffsetPx = totalHeightPx * (1f - 0.90f)

        val targetOffsetPx = when (sheetPosition) {
            SheetPosition.HIDDEN -> hiddenOffsetPx
            SheetPosition.COLLAPSED -> collapsedOffsetPx
            SheetPosition.EXPANDED -> expandedOffsetPx
        }

        val animOffsetY = remember { Animatable(collapsedOffsetPx) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(targetOffsetPx) {
            animOffsetY.animateTo(
                targetValue = targetOffsetPx,
                animationSpec = tween(
                    durationMillis = 320,
                    easing = FastOutSlowInEasing
                )
            )
        }

        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .height(((totalHeightPx - animOffsetY.value) / density.density).dp)
                .pointerInput(totalHeightPx) {
                    var velocity = 0f
                    var lastNanos = 0L

                    detectVerticalDragGestures(
                        onDragEnd = {
                            val currentY = animOffsetY.value
                            val anchors = listOf(
                                SheetPosition.HIDDEN to hiddenOffsetPx,
                                SheetPosition.COLLAPSED to collapsedOffsetPx,
                                SheetPosition.EXPANDED to expandedOffsetPx,
                            )
                            val settled = System.nanoTime() - lastNanos > 150_000_000L
                            val speed = if (settled) 0f else velocity
                            val next = if (kotlin.math.abs(speed) > 800f) {
                                if (speed > 0f) {
                                    anchors.filter { it.second > currentY + 1f }
                                        .minByOrNull { it.second }
                                } else {
                                    anchors.filter { it.second < currentY - 1f }
                                        .maxByOrNull { it.second }
                                }
                            } else null

                            val closest = next ?: anchors
                                .minByOrNull { kotlin.math.abs(currentY - it.second) }!!
                            onPositionChange(closest.first)
                            velocity = 0f
                            lastNanos = 0L
                        },
                        onDragCancel = {
                            velocity = 0f
                            lastNanos = 0L
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val now = System.nanoTime()
                            if (lastNanos != 0L) {
                                val dt = (now - lastNanos) / 1_000_000_000f
                                if (dt > 0f) {
                                    velocity = velocity * 0.6f + (dragAmount / dt) * 0.4f
                                }
                            }
                            lastNanos = now
                            val newY = (animOffsetY.value + dragAmount)
                                .coerceIn(expandedOffsetPx - 40f, hiddenOffsetPx)
                            scope.launch { animOffsetY.snapTo(newY) }
                        }
                    )
                }
                .testTag("bus_bottom_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPositionChange(nextSheetAnchor(sheetPosition)) }
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            .testTag("sheet_drag_handle")
                    )
                }

                if (sheetPosition != SheetPosition.HIDDEN) {
                    if (centerStop != null && selectedStop == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectStop(centerStop) }
                                .padding(top = 4.dp, bottom = 6.dp)
                                .testTag("centre_stop_hint"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = centerStop.name,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                centerStopDistance?.let { meters ->
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = PersianUtils.formatDistance(meters),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (selectedStop == null) {
                        Text(
                            text = stringResource(id = R.string.nearby_stops),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .testTag("nearby_stops_title")
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            items(nearbyStops, key = { it.first.id }) { (stop, dist) ->
                                NearbyStopRow(
                                    stop = stop,
                                    distanceMeters = dist,
                                    onClick = { onSelectStop(stop) }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                                    thickness = 0.5.dp
                                )
                            }
                        }
                    } else if (sheetPosition == SheetPosition.COLLAPSED) {
                        CollapsedStopPeek(
                            stop = selectedStop,
                            detail = stopDetail,
                            arrivals = arrivals,
                            isLoading = isArrivalsLoading,
                            hasError = arrivalsError,
                            errorMessage = arrivalsErrorMessage,
                            onExpand = { onPositionChange(SheetPosition.EXPANDED) },
                            onClearStop = onClearSelectedStop
                        )
                    } else {
                        StopDetailHeader(
                            stop = selectedStop,
                            detail = stopDetail,
                            isExpanded = sheetPosition == SheetPosition.EXPANDED,
                            isFavorite = selectedStopIsFavorite,
                            onToggleFavorite = onToggleFavorite,
                            onClearStop = onClearSelectedStop
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            item {
                                ArrivalsList(
                                    arrivals = arrivals,
                                    isLoading = isArrivalsLoading,
                                    hasError = arrivalsError,
                                    secondsSinceUpdate = secondsSinceUpdate,
                                    onShowRoute = onShowRoute,
                                    isOffline = isOffline,
                                    isAlertArmed = isAlertArmed,
                                    onToggleAlert = onToggleAlert,
                                    errorMessage = arrivalsErrorMessage,
                                    onRetry = onRetryArrivals
                                )
                            }

                            if (sheetPosition == SheetPosition.EXPANDED) {
                                item {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    ExpandedStopDetails(
                                        stop = selectedStop,
                                        detail = stopDetail
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedStopPeek(
    stop: Stop,
    detail: CachedStopDetail?,
    arrivals: List<ArrivalItem>,
    isLoading: Boolean,
    hasError: Boolean,
    errorMessage: String?,
    onExpand: () -> Unit,
    onClearStop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stop.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            detail?.stationCode?.let { code ->
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Text(
                        text = "کد ${PersianUtils.toPersianDigits(code)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onClearStop)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "لغو انتخاب ایستگاه",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val firstArrival = arrivals.firstOrNull()
        val summaryText = when {
            isLoading && arrivals.isEmpty() -> "در حال دریافت زمان اتوبوس‌ها..."
            hasError && arrivals.isEmpty() -> errorMessage ?: "خطا در دریافت زمان اتوبوس‌ها"
            firstArrival != null -> {
                val lineLabel = firstArrival.tripCode?.let { "خط ${PersianUtils.toPersianDigits(it)}" } ?: ""
                val etaText = firstArrival.eta?.trim().orEmpty()
                val dest = firstArrival.destination?.let { " به $it" }.orEmpty()
                "$lineLabel$dest • $etaText".trim('•', ' ')
            }
            else -> "برای مشاهده زمان رسیدن‌ها بالا بکشید"
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (hasError) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.clickable(onClick = onExpand)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "لیست کامل",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun StopDetailHeader(
    stop: Stop,
    detail: CachedStopDetail?,
    isExpanded: Boolean,
    isFavorite: Boolean = false,
    onToggleFavorite: (Stop) -> Unit = {},
    onClearStop: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stop.name,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selected_stop_name")
            )

            detail?.stationCode?.let { code ->
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.testTag("station_code_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.station_code_prefix),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = PersianUtils.toPersianDigits(code),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (onClearStop != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(onClick = onClearStop)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "لغو انتخاب ایستگاه",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = detail?.fullAddress ?: stringResource(id = R.string.address_loading),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isExpanded) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("stop_address")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(1.6.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleFavorite(stop) }
                .testTag("toggle_favorite_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 13.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        id = if (isFavorite) R.string.in_favorites else R.string.add_to_favorites
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun ExpandedStopDetails(
    stop: Stop,
    detail: CachedStopDetail?
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (detail?.hasPanorama == true) {
            Button(
                onClick = { /* Panorama view action */ },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("panorama_button")
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_panorama),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.panorama),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
fun NearbyStopRow(
    stop: Stop,
    distanceMeters: Double,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .testTag("nearby_stop_row_${stop.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsBus,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = stop.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.bus_station),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = PersianUtils.formatDistance(distanceMeters),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("nearby_stop_distance_${stop.id}")
        )
    }
}
