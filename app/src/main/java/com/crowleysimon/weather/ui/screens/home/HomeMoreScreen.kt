package com.crowleysimon.weather.ui.screens.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.family.ui.theme.FamilyTheme
import com.crowleysimon.weather.R
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen

/**
 * Home's `* More` menu: bounded numbered destinations that moved off the root
 * forecast screen (`1 Locations`, `2 Settings`).
 */
@Composable
fun HomeMoreScreen(navigator: Navigator) {
    val entries = listOf(
        Screen.Locations to R.string.action_locations,
        Screen.Settings to R.string.action_settings,
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val colors = FamilyTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_more))
        DpadList(
            items = entries,
            keyOf = { it.first.toString() },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { (screen, _) -> navigator.push(screen) },
            numberedItems = entries.size,
            modifier = Modifier.weight(1f),
        ) { entry, focused ->
            val index = entries.indexOf(entry)
            val label = stringResource(entry.second)
            FocusableRow(
                focused = focused,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
                showChevron = true,
                onClick = { navigator.push(entry.first) },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.numberedSemantics(index, label),
                )
            }
        }
        SoftkeyBar()
    }
}
