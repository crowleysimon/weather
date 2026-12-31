package com.crowleysimon.weather.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.Softkey
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.family.ui.theme.FamilyTheme
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.WmoCodes
import com.crowleysimon.weather.data.placeLabel
import com.crowleysimon.weather.ui.components.WeatherIcon
import com.crowleysimon.weather.ui.format.Formatters
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
import com.crowleysimon.weather.ui.nav.saveKey
import java.time.ZoneId
import kotlinx.coroutines.flow.first

@Composable
fun HomeScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val location = state.location
    val current = state.current
    val colors = FamilyTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = location?.placeLabel ?: stringResource(R.string.app_name),
            subtitle = statusText(state),
            loading = state.loading,
        )

        val screens = buildList {
            if (state.locationLoaded) {
                if (location == null) {
                    add(Screen.AddLocation to R.string.action_add_location)
                } else {
                    add(Screen.Today to R.string.action_today)
                    add(Screen.Week to R.string.action_week)
                }
                add(Screen.Radar to R.string.action_radar)
            }
        }
        val labels = screens.map { stringResource(it.second) }
        var selected by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(screens.size) {
            selected = selected.coerceIn(0, screens.lastIndex.coerceAtLeast(0))
        }
        val listState = rememberLazyListState()
        var headerHeight by remember { mutableIntStateOf(0) }
        LaunchedEffect(screens.size, headerHeight) {
            if (screens.isEmpty()) return@LaunchedEffect
            withFrameNanos { }
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            val target = if (selected > 0) selected + 1 else 0
            var row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            if (row == null) {
                listState.scrollToItem(target)
                withFrameNanos { }
                row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            }
            val rowInfo = row ?: return@LaunchedEffect
            val overscroll = rowInfo.offset + rowInfo.size - listState.layoutInfo.viewportSize.height
            if (overscroll < 0 || (overscroll > 0 && selected > 0)) {
                listState.scrollBy(overscroll.toFloat())
            }
        }
        DpadList(
            items = screens,
            keyOf = { it.first.saveKey() },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { navigator.push(it.first) },
            modifier = Modifier.weight(1f),
            listState = listState,
            numberedItems = screens.size,
            header = {
                Column(modifier = Modifier.onSizeChanged { headerHeight = it.height }) {
                    when {
                        !state.loaded -> {
                            Text(
                                text = stringResource(R.string.home_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                            )
                        }

                        location == null -> {
                            Text(
                                text = stringResource(R.string.home_no_location),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                            )
                        }

                        current != null -> CurrentBlock(
                            current = current,
                            nextRainHour = state.nextRainHour,
                            rainTodayPct = state.rainTodayPct,
                            hourlyStrip = state.hourlyStrip,
                            zoneId = ZoneId.of(location.timezone),
                        )

                        else -> {
                            Text(
                                text = stringResource(R.string.home_no_data),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            },
        ) { item, focused ->
            val index = screens.indexOf(item)
            val label = labels[index]
            FocusableRow(
                focused = focused,
                onClick = { navigator.push(item.first) },
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
                showChevron = true,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.numberedSemantics(index, label),
                )
                if (item.first == Screen.AddLocation && selected == index) {
                    Text(
                        text = stringResource(R.string.home_add_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
                    )
                }
            }
        }
        SoftkeyBar(
            left = if (state.locationCount > 0) {
                Softkey(
                    key = stringResource(R.string.key_call),
                    label = stringResource(R.string.hint_refresh),
                    onClick = viewModel::refresh,
                )
            } else {
                null
            },
            center = Softkey(
                key = stringResource(R.string.key_star),
                label = stringResource(R.string.hint_more),
                onClick = { navigator.push(Screen.HomeMore) },
            ),
            right = if (state.locationCount >= 2) {
                Softkey(
                    key = stringResource(R.string.key_pound),
                    label = stringResource(R.string.hint_location),
                    onClick = { controller.cycleLocation() },
                )
            } else {
                null
            },
        )
    }
}

@Composable
private fun statusText(state: HomeUiState): String? = when {
    state.location == null -> null
    state.loading -> stringResource(R.string.home_refreshing)
    state.refreshFailed -> stringResource(R.string.home_update_failed)
    state.updatedMinutes == null -> stringResource(R.string.home_never_updated)
    state.updatedMinutes == 0 -> stringResource(R.string.home_updated_just_now)
    else -> stringResource(R.string.home_updated_minutes, state.updatedMinutes)
}

@Composable
private fun CurrentBlock(
    current: CurrentEntity,
    nextRainHour: HourlyEntity?,
    rainTodayPct: Int?,
    hourlyStrip: List<HourlyEntity>,
    zoneId: ZoneId,
) {
    val colors = FamilyTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .background(colors.surfaceSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp)
            .testTag("weather-hero"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Formatters.temperature(current.temperatureC),
                style = MaterialTheme.typography.displayMedium,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(WmoCodes.labelRes(current.weatherCode)),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nextRainHour?.let { hour ->
                    Text(
                        text = stringResource(
                            R.string.home_next_rain,
                            Formatters.hourLabel(hour.startEpochMs, zoneId),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            WeatherIcon(code = current.weatherCode, isDay = current.isDay, size = 44.dp)
        }

        Spacer(modifier = Modifier.height(7.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
        Spacer(modifier = Modifier.height(6.dp))

        // Structured 4-column metric bar: Feels, Wind, Humid, Rain.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("weather-metrics-bar"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MetricCell(
                label = stringResource(R.string.metric_feels),
                value = Formatters.temperature(current.apparentC),
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.metric_wind),
                value = Formatters.windSpeed(current.windKph),
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.metric_humid),
                value = "${current.humidityPct}%",
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.metric_rain),
                value = rainTodayPct?.let { "$it%" } ?: stringResource(R.string.format_value_missing),
                modifier = Modifier.weight(1f),
            )
        }

        if (hourlyStrip.isNotEmpty()) {
            Spacer(modifier = Modifier.height(7.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weather-hourly-strip"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                hourlyStrip.take(4).forEach { hour ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = Formatters.hourLabel(hour.startEpochMs, zoneId),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                        WeatherIcon(code = hour.weatherCode, isDay = hour.isDay, size = 18.dp)
                        Text(
                            text = Formatters.temperature(hour.temperatureC),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        if ((hour.precipProbabilityPct ?: 0) > 0) {
                            Text(
                                text = "${hour.precipProbabilityPct}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = FamilyTheme.colors
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
