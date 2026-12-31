package com.crowleysimon.weather.ui.screens.week

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.WmoCodes
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.weather.ui.components.WeatherIcon
import com.crowleysimon.weather.ui.format.Formatters
import java.time.ZoneId

/** Read-only recipe (§1): focus rows exist so Up/Down scrolls; OK does nothing. */
@Composable
fun WeekScreen(
    onClose: () -> Unit,
    viewModel: WeekViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val location = state.location
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // The rendered list can shrink once days before today drop out at a local
    // midnight, so a remembered selection can fall past the end. Clamp it here:
    // DpadList only clamps the row it scrolls to, not the index it is handed.
    LaunchedEffect(state.days.size) {
        selected = selected.coerceIn(0, state.days.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_week),
            subtitle = location?.name,
        )
        if (state.days.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.week_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            val zone = ZoneId.of(location!!.timezone)
            DpadList(
                items = state.days,
                keyOf = { it.dateEpochMs },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { },
                modifier = Modifier.weight(1f),
                numberedItems = 0,
            ) { day, focused ->
                FocusableRow(focused = focused, onClick = null) {
                    DayRow(
                        day = day,
                        zone = zone,
                        isToday = day.dateEpochMs == state.todayStartMs,
                    )
                }
            }
        }
        HintBar(emptyList())
    }
}

@Composable
private fun DayRow(day: DailyEntity, zone: ZoneId, isToday: Boolean) {
    val condition = stringResource(WmoCodes.labelRes(day.weatherCode))
    val rain = WmoCodes.isRain(day.weatherCode)
    // Rain days tint the text AND show the mm amount — never colour alone (§1).
    val tint = if (rain) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically) {
        // A daily row summarises the whole day, so it always uses the day variant.
        WeatherIcon(code = day.weatherCode, isDay = true, size = 28.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    R.string.week_row_top,
                    if (isToday) stringResource(R.string.week_today) else Formatters.dayLabel(day.dateEpochMs, zone),
                    Formatters.tempRange(day.tempMinC, day.tempMaxC),
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
            )
            Text(
                text = stringResource(
                    R.string.week_row_bottom,
                    Formatters.percent(day.precipProbabilityMaxPct),
                    Formatters.millimetres(day.precipMm),
                    condition,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
