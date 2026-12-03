package com.crowleysimon.weather.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor

private data class SettingsRow(
    val key: String,
    val text: String,
    val action: (() -> Unit)?,
    val adjust: ((Int) -> Unit)? = null,
)

@Composable
fun SettingsScreen(
    onClose: () -> Unit,
    onAbout: () -> Unit,
    onLicences: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val intervalHours by viewModel.refreshIntervalHours.collectAsStateWithLifecycle()
    val hintBarStyle by viewModel.hintBarStyle.collectAsStateWithLifecycle()
    val themeChoice by viewModel.themeChoice.collectAsStateWithLifecycle()
    val localHintBarStyle by viewModel.localHintBarStyle.collectAsStateWithLifecycle()
    val localThemeChoice by viewModel.localThemeChoice.collectAsStateWithLifecycle()
    val hasFamilyPreferences by viewModel.hasFamilyPreferences.collectAsStateWithLifecycle()

    val intervalLabel = when (intervalHours) {
        3 -> stringResource(R.string.settings_interval_3h)
        6 -> stringResource(R.string.settings_interval_6h)
        12 -> stringResource(R.string.settings_interval_12h)
        else -> stringResource(R.string.settings_interval_1h)
    }
    val hintBarLabel = if (hasFamilyPreferences && localHintBarStyle == null) {
        stringResource(R.string.settings_follow_family)
    } else {
        when (hintBarStyle) {
            HintBarStyle.COMPACT -> stringResource(R.string.hint_style_compact)
            HintBarStyle.OFF -> stringResource(R.string.common_off)
            HintBarStyle.DEFAULT -> stringResource(R.string.hint_style_default)
        }
    }
    val themeLabel = if (hasFamilyPreferences && localThemeChoice == null) {
        stringResource(R.string.settings_follow_family)
    } else {
        when (themeChoice) {
            ThemeChoice.SYSTEM -> stringResource(R.string.theme_system)
            ThemeChoice.LIGHT -> stringResource(R.string.theme_light)
            ThemeChoice.DARK -> stringResource(R.string.theme_dark)
        }
    }

    val rows = listOf(
        SettingsRow(
            key = "interval",
            text = stringResource(R.string.settings_refresh_interval) + ": " + intervalLabel,
            action = null,
            adjust = viewModel::adjustInterval,
        ),
        SettingsRow(
            key = "hint-bar",
            text = stringResource(R.string.settings_hint_bar) + ": " + hintBarLabel,
            action = null,
            adjust = viewModel::adjustHintBar,
        ),
        SettingsRow(
            key = "theme",
            text = stringResource(R.string.settings_theme) + ": " + themeLabel,
            action = null,
            adjust = viewModel::adjustTheme,
        ),
        SettingsRow(
            key = "clear-cache",
            text = stringResource(R.string.settings_clear_cache),
            action = { viewModel.clearTileCache() },
        ),
        SettingsRow(
            key = "about",
            text = stringResource(R.string.settings_about),
            action = onAbout,
        ),
        SettingsRow(
            key = "licences",
            text = stringResource(R.string.settings_licences),
            action = onLicences,
        ),
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val selectedRow = rows[selected]
    val adjust = selectedRow.adjust
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_settings))
        DpadList(
            items = rows,
            keyOf = { it.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { it.action?.invoke() ?: it.adjust?.invoke(1) },
            modifier = Modifier.weight(1f),
            numberedItems = rows.size,
            onHorizontal = { direction ->
                val adjust = rows.getOrNull(selected)?.adjust
                adjust?.invoke(direction)
                adjust != null
            },
        ) { item, focused ->
            val index = rows.indexOf(item)
            FocusableRow(
                focused = focused,
                onClick = item.action,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
            ) {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.numberedSemantics(index, item.text),
                )
            }
        }
        HintBar(
            hints = if (adjust != null) {
                listOf(
                    Hint(
                        "◀▶",
                        stringResource(R.string.hint_change),
                        { adjust(1) },
                    ),
                )
            } else {
                emptyList()
            },
        )
    }
}
