package com.crowleysimon.weather.ui.screens.about

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.crowleysimon.weather.R
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader

/** Read-only recipe (§1): paragraph blocks scroll with Up/Down; OK does nothing. */
@Composable
fun AboutScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }
    val paragraphs = listOf(
        stringResource(R.string.about_intro),
        stringResource(R.string.about_data),
        stringResource(R.string.about_attribution),
        stringResource(R.string.about_weather_sources),
        stringResource(R.string.about_version, versionName),
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val indexed = paragraphs.mapIndexed { index, paragraph -> index to paragraph }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_about))
        DpadList(
            items = indexed,
            keyOf = { it.first },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { },
            modifier = Modifier.weight(1f),
        ) { (_, paragraph), focused ->
            FocusableRow(focused = focused) {
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            text = stringResource(R.string.about_no_permissions),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
        )
        HintBar(emptyList())
    }
}
