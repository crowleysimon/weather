package com.crowleysimon.weather.ui.screens.addlocation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.weather.ui.nav.AppController

/**
 * T9 place search. The field owns focus on entry so the keypad can type
 * immediately; OK from the field saves the first result, Down moves to the
 * results list and Up from its first row comes back to the field. Hardware
 * shortcuts are disabled while the field has focus and restored on dispose
 * (family §1, copied from podcasts' Search screen).
 */
@Composable
fun AddLocationScreen(
    onClose: () -> Unit,
    controller: AppController,
    viewModel: AddLocationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // The field takes focus on entry (below), so entry shows the field's hint; the
    // callback keeps this in step with the same signal that gates the shortcuts.
    var fieldFocused by remember { mutableStateOf(true) }
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var backHideDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        viewModel.resetSearch()
        fieldFocus.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(state.results.size) {
        selected = selected.coerceIn(0, state.results.lastIndex.coerceAtLeast(0))
    }
    LaunchedEffect(state.saved) {
        if (state.saved) {
            viewModel.consumeSaveSuccess()
            onClose()
        }
    }
    DisposableEffect(Unit) {
        onDispose { controller.hardwareShortcutsEnabled = true }
    }

    val selectable = !state.capReached && !state.saving
    val canSave = selectable && state.results.isNotEmpty()
    // OK is Back only where nothing can ever be saved: an empty query or the
    // location cap. While a corrected query's results are still in flight the
    // rows are transiently empty, and OK must neither save the stale row nor
    // close the screen out from under the search.
    val backOnOk = state.query.isBlank() || state.capReached
    // A failed search has no rows and no Save: the field still names the query,
    // so OK can rerun it instead of leaving the keypad with nothing to do.
    val retryable = state.error && state.query.isNotBlank()
    val save: (GeoResult) -> Unit = { result ->
        if (selectable) viewModel.save(result)
    }
    // The one OK action behind both the hardware key and the IME's editor action.
    // A soft keyboard can consume the D-pad's OK and turn it into its own action
    // (T9 0010/0019/0020), so keyboardActions must reach the same retry/save/back
    // instead of letting the IME edit the query.
    val onOk: () -> Unit = {
        when {
            retryable -> viewModel.retry()
            canSave -> state.results.firstOrNull()?.let(save)
            backOnOk -> onClose()
        }
    }

    fun hideIme() {
        keyboard?.hide()
        backHideDone = true
        controller.hardwareShortcutsEnabled = true
        resultsFocus.requestFocus()
    }

    BackHandler(enabled = fieldFocused && state.query.isBlank()) {
        if (!backHideDone) {
            hideIme()
        } else {
            onClose()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_add_location))
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text(stringResource(R.string.add_location_hint)) },
            singleLine = true,
            // Search is what a T9 keypad's OK sends while the field owns focus;
            // Done/Go are wired too because IMEs disagree on which they send.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = { onOk() },
                onDone = { onOk() },
                onGo = { onOk() },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .focusRequester(fieldFocus)
                .onFocusChanged { focusState ->
                    fieldFocused = focusState.isFocused
                    controller.hardwareShortcutsEnabled = !focusState.isFocused
                    if (focusState.isFocused) backHideDone = false                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) {
                        false
                    } else if (event.key == Key.DirectionCenter || event.key == Key.Enter) {
                        // Saving a place is an action, so a held OK must not save
                        // repeatedly. DirectionDown below moves focus and is left open.
                        if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                            return@onPreviewKeyEvent true
                        }
                        onOk()
                        true
                    } else if (event.key == Key.DirectionDown) {
                        // DpadList's box stays focusable with zero rows, so Down
                        // still lifts the IME gate on a no-match search and Back
                        // can close the screen (0018/0019b).
                        resultsFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
        )
        if (state.saving) {
            StatusLine(stringResource(R.string.add_location_updating))
        } else if (state.searching) {
            StatusLine(stringResource(R.string.add_location_searching))
        }
        if (state.saveFailed) {
            StatusLine(stringResource(R.string.add_location_save_failed), error = true)
        }
        if (state.capReached) {
            // Under the field, before the results: below the list it was squeezed
            // out of view just when the user needed to know why Save was gone.
            StatusLine(
                stringResource(R.string.add_location_cap, AddLocationUiState.MAX_LOCATIONS),
                error = true,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .onPreviewKeyEvent { event ->
                    val ok = event.type == KeyEventType.KeyDown &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    when {
                        // Retry from the list's box too: Down is how the keypad
                        // reaches the results area, and after a failure OK there
                        // should rerun the query, not do nothing.
                        ok && retryable -> {
                            if (isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                viewModel.retry()
                            }
                            true
                        }

                        // With no result to save (empty query or the cap), OK is
                        // the Back action the bar names, even while the list owns
                        // focus.
                        ok && !canSave && backOnOk -> {
                            if (isInitialPress(event.nativeKeyEvent.repeatCount)) onClose()
                            true
                        }

                        else -> false
                    }
                },
        ) {
            DpadList(
                items = state.results,
                keyOf = { "${it.latitude},${it.longitude}" },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { result -> save(result) },
                focusRequester = resultsFocus,
                autoFocus = false,
                isSelectable = { selectable },
                modifier = Modifier.fillMaxSize(),
                // Numbers are shortcuts only while the list owns focus; during typing
                // the IME owns the digits, so hide the prefixes until Down arrives.
                // At the cap nothing is selectable, so no prefix may promise a save.
                numberedItems = if (fieldFocused || !selectable) {
                    0
                } else {
                    state.results.size.coerceAtMost(9)
                },
                // Up from the first row is the field's hand-back, not a wrap to the
                // last result (the family rule for a control above a list): without
                // this, one Down is enough to make the query uneditable here.
                onVerticalMove = { index, down ->
                    if (!down && index == 0) {
                        fieldFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
            ) { result, focused ->
                val index = state.results.indexOf(result)
                val label = labelFor(result)
                // Open-Meteo answers an already-saved town with the coordinates we
                // stored, so the row can say up front that OK will activate it rather
                // than spend a slot on a duplicate.
                val shown = if (state.isSaved(result)) {
                    "$label · ${stringResource(R.string.add_location_saved)}"
                } else {
                    label
                }
                val showNumbers = !fieldFocused && selectable
                FocusableRow(
                    focused = focused && selectable,
                    onClick = if (selectable) {
                        { save(result) }
                    } else {
                        null
                    },
                    shortcutNumber = if (showNumbers) shortcutNumberFor(index) else null,
                    hideShortcutSemantics = true,
                ) {
                    Text(
                        text = shown,
                        modifier = if (showNumbers) {
                            Modifier.numberedSemantics(index, shown)
                        } else {
                            Modifier
                        },
                    )
                }
            }
            when {
                state.error && state.results.isEmpty() -> EmptyState(
                    title = stringResource(R.string.add_location_error),
                    modifier = Modifier.fillMaxSize(),
                )

                !state.searching && state.query.isNotBlank() && state.results.isEmpty() -> EmptyState(
                    title = stringResource(R.string.add_location_none),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        HintBar(
            hints = if (fieldFocused) {
                listOfNotNull(
                    when {
                        // Retry comes before Save/Close: a failed search has no
                        // rows to save, and the field still names what to rerun.
                        retryable -> Hint(
                            stringResource(R.string.key_ok),
                            stringResource(R.string.hint_retry),
                            viewModel::retry,
                        )
                        canSave -> Hint(
                            stringResource(R.string.key_ok),
                            stringResource(R.string.hint_save),
                            onOk,
                        )
                        backOnOk -> Hint(
                            stringResource(R.string.key_ok),
                            stringResource(R.string.key_back),
                            onClose,
                        )
                        else -> null
                    },
                    if (state.query.isNotEmpty()) {
                        // Back is the IME's backspace while the field has text, so
                        // the bar names that action rather than promising Close.
                        Hint(
                            key = stringResource(R.string.key_back),
                            label = stringResource(R.string.hint_erase),
                        )
                    } else {
                        null
                    },
                    // Back belongs to the IME while the field owns focus (it
                    // backspaces the query and the screen stays up, K18), so the
                    // bar offers the D-pad route to the results instead; the tap
                    // does what Down does, even when the search found no rows.
                    Hint(
                        key = stringResource(R.string.key_down),
                        label = stringResource(R.string.hint_results),
                        onClick = { resultsFocus.requestFocus() },
                    ),
                )
            } else {
                emptyList()
            },
        )
    }
}

internal fun labelFor(result: GeoResult): String = result.displayLabel

@Composable
private fun StatusLine(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
    )
}
