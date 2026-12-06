package com.crowleysimon.weather.ui.screens.licences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.crowleysimon.weather.R
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun normaliseLicenceText(text: String): List<String> =
    text.split(Regex("\n\\s*\n"))
        .map { paragraph ->
            paragraph.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .replace(Regex(" {2,}"), " ")
        }
        .map(String::trim)
        .filter(String::isNotEmpty)

/** Long licence text as focusable paragraph blocks so Up/Down scrolls (§1 recipe). */
@Composable
fun LicenceTextScreen(
    licenceId: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val kind = remember(licenceId) { LicenceKind.fromId(licenceId) }
    val paragraphs by produceState(initialValue = emptyList<String>(), kind) {
        value = kind?.let { licence ->
            withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open(licence.assetPath)
                        .bufferedReader()
                        .use { it.readText() }
                }.getOrDefault("")
            }.let(::normaliseLicenceText)
        } ?: emptyList()
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(paragraphs.size) {
        selected = selected.coerceIn(0, paragraphs.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = kind?.label ?: stringResource(R.string.title_licences))
        if (kind == null) {
            EmptyState(
                title = stringResource(R.string.licence_unavailable),
                modifier = Modifier.weight(1f),
            )
        } else {
            val indexed = paragraphs.mapIndexed { index, paragraph -> index to paragraph }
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        HintBar(emptyList())
    }
}
