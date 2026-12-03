package com.crowleysimon.weather.ui.screens.locations

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.placeLabel
import com.crowleysimon.weather.ui.screens.addlocation.AddLocationUiState
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.HardwareKey
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen

private sealed interface LocationRow {
    val key: String

    data class Saved(val location: LocationEntity) : LocationRow {
        override val key: String get() = location.id
    }

    data object Add : LocationRow {
        override val key: String get() = "add-location"
    }
}

@Composable
fun LocationsScreen(
    navigator: Navigator,
    controller: AppController,
    onAdd: () -> Unit,
    onClose: () -> Unit,
    viewModel: LocationsViewModel = hiltViewModel(),
) {
    val locations by viewModel.rows.collectAsStateWithLifecycle()
    val activeId by viewModel.activeId.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val overrideOwner = remember { Any() }

    val atCap = locations.size >= AddLocationUiState.MAX_LOCATIONS
    val rows: List<LocationRow> = locations.map { LocationRow.Saved(it) } +
        if (atCap) emptyList() else listOf(LocationRow.Add)

    // The one action behind each of this screen's keys. The hint bar reaches the
    // same two lambdas the keys do, so a tap and a press cannot drift apart.
    fun confirm(row: LocationRow) {
        when (row) {
            is LocationRow.Saved -> viewModel.setActive(row.location.id)
            LocationRow.Add -> onAdd()
        }
    }

    fun openMore(): Boolean {
        val location = locations.getOrNull(selected) ?: return false
        navigator.push(Screen.LocationsMore(location.id))
        return true
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            if (key == HardwareKey.Star) openMore() else false
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_locations),
            subtitle = stringResource(
                R.string.locations_count,
                locations.size,
                AddLocationUiState.MAX_LOCATIONS,
            ),
        )
        if (atCap) {
            Text(
                text = stringResource(R.string.locations_cap_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        if (locations.isEmpty()) {
            EmptyState(title = stringResource(R.string.locations_empty))
        }
        val addLabel = stringResource(R.string.action_add_location)
        DpadList(
            items = rows,
            keyOf = { it.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { row -> confirm(row) },
            modifier = Modifier.weight(1f),
            numberedItems = locations.size.coerceAtMost(9),
        ) { row, focused ->
            when (row) {
                is LocationRow.Saved -> {
                    val index = rows.indexOf(row)
                    val base = row.location.placeLabel
                    val label = if (row.location.id == activeId) {
                        "$base · ${stringResource(R.string.locations_active)}"
                    } else {
                        base
                    }
                    FocusableRow(
                        focused = focused,
                        onClick = { viewModel.setActive(row.location.id) },
                        shortcutNumber = shortcutNumberFor(index),
                        hideShortcutSemantics = true,
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.numberedSemantics(index, label),
                        )
                    }
                }

                LocationRow.Add -> FocusableRow(focused = focused, onClick = onAdd) {
                    Text(text = addLabel)
                }
            }
        }
        val selectedRow = rows.getOrNull(selected)
        HintBar(
            hints = if (selectedRow is LocationRow.Saved) {
                listOf(
                    Hint(
                        stringResource(R.string.key_star),
                        stringResource(R.string.hint_more),
                        { openMore() },
                    ),
                )
            } else {
                emptyList()
            },
        )
    }
}
