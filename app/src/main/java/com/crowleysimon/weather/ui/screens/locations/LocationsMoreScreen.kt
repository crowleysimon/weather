package com.crowleysimon.weather.ui.screens.locations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.placeLabel
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.weather.ui.components.MoreAction
import com.crowleysimon.weather.ui.components.MoreActionList
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.HardwareKey

@Composable
fun LocationsMoreScreen(
    locationId: String,
    onClose: () -> Unit,
    viewModel: LocationsMoreViewModel = hiltViewModel(),
    // Optional only for screen hosts that do not route global keys; the app always
    // supplies it from WeatherRoot.
    controller: AppController? = null,
) {
    val location by viewModel.location.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val overrideOwner = remember { Any() }

    // The confirmation owns #/*: while it is open they must not cycle the active
    // location (or open anything) on the screen behind it. Clearing the override on
    // dismiss restores the normal global routing.
    DisposableEffect(confirming, controller) {
        if (confirming && controller != null) {
            controller.setKeyOverride(overrideOwner) { key ->
                key == HardwareKey.Star || key == HardwareKey.Pound
            }
        }
        onDispose { controller?.clearKeyOverride(overrideOwner) }
    }

    LaunchedEffect(locationId) { viewModel.setTarget(locationId) }

    val setActiveLabel = stringResource(R.string.action_set_active)
    val deleteLabel = stringResource(R.string.common_delete)
    val actions = listOf(
        MoreAction(
            key = "set-active",
            label = setActiveLabel,
            action = {
                viewModel.setActive(locationId)
                onClose()
            },
        ),
        MoreAction(
            key = "delete",
            label = deleteLabel,
            action = { confirming = true },
            error = true,
        ),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_location_more),
            subtitle = location?.placeLabel,
        )
        MoreActionList(
            actions = actions,
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            modifier = Modifier.weight(1f),
            showSelection = !confirming,
        )
        HintBar(emptyList())
    }

    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.locations_delete_title),
            message = stringResource(R.string.locations_delete_message, location?.placeLabel ?: ""),
            confirmLabel = deleteLabel,
            cancelLabel = stringResource(R.string.common_cancel),
            legend = { DialogLegend(deleteLabel) },
            onConfirm = {
                viewModel.delete(locationId)
                confirming = false
                onClose()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun DialogLegend(confirmLabel: String) {
    val cancel = stringResource(R.string.common_cancel)
    val hints = listOf(
        stringResource(R.string.key_left_right) to stringResource(R.string.hint_select),
        stringResource(R.string.key_ok) to
            stringResource(R.string.hint_confirm_or_cancel, confirmLabel, cancel),
        stringResource(R.string.key_back) to cancel,
    )
    val keyStyle = SpanStyle(color = MaterialTheme.colorScheme.primary)
    val labelStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        hints.forEach { (key, label) ->
            Text(
                text = buildAnnotatedString {
                    withStyle(keyStyle) { append(key) }
                    append(' ')
                    withStyle(labelStyle) { append(label) }
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
