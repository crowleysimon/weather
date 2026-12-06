package com.crowleysimon.weather.ui.screens.home

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.WmoCodes
import com.crowleysimon.weather.data.placeLabel
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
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

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = location?.placeLabel ?: stringResource(R.string.app_name),
            subtitle = statusText(state),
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
                add(Screen.Locations to R.string.action_locations)
                add(Screen.Settings to R.string.action_settings)
            }
        }
        val labels = screens.map { stringResource(it.second) }
        var selected by rememberSaveable { mutableIntStateOf(0) }
        // The menu grows and shrinks with the saved place, so a remembered row can
        // fall past the end. Clamp it here: DpadList only clamps the row it scrolls
        // to, not the index it is handed, and an out-of-range index highlights and
        // confirms nothing until a direction key moves it.
        LaunchedEffect(screens.size) {
            selected = selected.coerceIn(0, screens.lastIndex.coerceAtLeast(0))
        }
        val listState = rememberLazyListState()
        var headerHeight by remember { mutableIntStateOf(0) }
        // DpadList scrolls the selected row to the top of the list whenever it
        // enters composition, so a restored Radar row used to drag the whole
        // conditions block off the top even when every row already fit. Wait
        // for that scroll, then trim it back to the smallest offset that still
        // shows the row in full: Home rests at offset 0 while the block fits.
        //
        // The block is list content, so when its height changes it pushes an
        // already-settled row down without changing the menu size or selection.
        // Re-run on headerHeight and scroll forward as well as back, otherwise
        // the last row stays partly under the pinned hint bar until a key moves
        // focus. Row 0's target is the header itself, which must not be scrolled
        // past, so forward correction applies only to a selected row.
        LaunchedEffect(screens.size, headerHeight) {
            if (screens.isEmpty()) return@LaunchedEffect
            // Let DpadList's own scroll, composed below, start first.
            withFrameNanos { }
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            val target = if (selected > 0) selected + 1 else 0
            var row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            if (row == null) {
                // A large header growth can push the row out of the composed
                // window; bring it back before measuring its overscroll.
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
            // The conditions block is list content, not fixed content above the
            // list: at the 270 × 360 target it was tall enough to squeeze the
            // weighted list and the hint bar to zero. Scrolling with the rows
            // keeps the bar pinned and its Refresh hint on screen and tappable.
            header = {
                Column(modifier = Modifier.onSizeChanged { headerHeight = it.height }) {
                    when {
                        !state.loaded -> {
                            Text(
                                text = stringResource(R.string.home_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }

                        location == null -> {
                            Text(
                                text = stringResource(R.string.home_no_location),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }

                        current != null -> CurrentBlock(
                            current = current,
                            nextRainHour = state.nextRainHour,
                            rainTodayPct = state.rainTodayPct,
                            rainNext3DaysPct = state.rainNext3DaysPct,
                            zoneId = ZoneId.of(location.timezone),
                        )

                        else -> {
                            Text(
                                text = stringResource(R.string.home_no_data),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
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
            ) {
                Text(
                    text = label,
                    modifier = Modifier.numberedSemantics(index, label),
                )
                // "Press OK to add one" is only true while Add location is the
                // highlighted row: OK opens whatever row is selected.
                if (item.first == Screen.AddLocation && selected == index) {
                    Text(
                        text = stringResource(R.string.home_add_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HintBar(
            hints = buildList {
                // `#` only cycles when there is somewhere to cycle to, and Call
                // refreshes only a saved place; with no places both are inert.
                if (state.locationCount >= 2) {
                    add(
                        Hint(
                            stringResource(R.string.key_pound),
                            stringResource(R.string.hint_location),
                            onClick = { controller.cycleLocation() },
                        ),
                    )
                }
                if (state.locationCount > 0) {
                    add(
                        Hint(
                            stringResource(R.string.key_call),
                            stringResource(R.string.hint_refresh),
                            onClick = viewModel::refresh,
                        ),
                    )
                }
                // Every displayed hint stays tappable (family §1): the tap is the
                // touch path to the very action the key performs.
                add(
                    Hint(
                        stringResource(R.string.key_star),
                        stringResource(R.string.hint_locations),
                        onClick = { navigator.push(Screen.Locations) },
                    ),
                )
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
    rainNext3DaysPct: Int?,
    zoneId: ZoneId,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Formatters.temperature(current.temperatureC),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                WeatherIcon(code = current.weatherCode, isDay = current.isDay, size = 52.dp)
            }
            Text(
                text = stringResource(WmoCodes.labelRes(current.weatherCode)),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.home_feels_like, Formatters.temperature(current.apparentC)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.home_humidity, current.humidityPct),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val compass = stringResource(Formatters.compassRes(current.windDirectionDeg))
            Text(
                text = stringResource(
                    R.string.home_wind,
                    Formatters.windSpeed(current.windKph),
                    compass,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            nextRainHour?.let { hour ->
                Text(
                    text = stringResource(
                        R.string.home_next_rain,
                        Formatters.hourLabel(hour.startEpochMs, zoneId),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            rainTodayPct?.let { chance ->
                Text(
                    text = stringResource(R.string.home_rain_today, chance),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            rainNext3DaysPct?.let { chance ->
                Text(
                    text = stringResource(R.string.home_rain_next_3_days, chance),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
