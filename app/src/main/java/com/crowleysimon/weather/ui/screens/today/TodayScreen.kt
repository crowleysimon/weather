package com.crowleysimon.weather.ui.screens.today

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
import com.crowleysimon.weather.data.HourlyEntity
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
fun TodayScreen(
    onClose: () -> Unit,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val location = state.location
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // The rendered list can shrink once hours pass, so a remembered selection can
    // fall past the end. Clamp it here: DpadList only clamps the row it scrolls
    // to, not the index it is handed.
    LaunchedEffect(state.hours.size) {
        selected = selected.coerceIn(0, state.hours.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_today),
            subtitle = location?.name,
        )
        if (state.hours.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.today_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            val zone = ZoneId.of(location!!.timezone)
            DpadList(
                items = state.hours,
                keyOf = { it.startEpochMs },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { },
                modifier = Modifier.weight(1f),
                numberedItems = 0,
            ) { hour, focused ->
                FocusableRow(focused = focused, onClick = null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeatherIcon(code = hour.weatherCode, isDay = hour.isDay, size = 24.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = hourRow(hour, zone),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        HintBar(emptyList())
    }
}

@Composable
private fun hourRow(hour: HourlyEntity, zone: ZoneId): String = stringResource(
    R.string.today_row,
    Formatters.hourLabel(hour.startEpochMs, zone),
    Formatters.temperature(hour.temperatureC),
    stringResource(WmoCodes.labelRes(hour.weatherCode)),
    Formatters.percent(hour.precipProbabilityPct),
)
