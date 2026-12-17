package tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/* Dialogs utility, includes:
SeekBarDialog
EditTextDialog
DualTextDialog
ListDialog

These dialogs can be used by any activities. These dialogs are used by PreferenceWidgets.kt
 */

@Composable
fun SeekBarDialog(
    title: String,
    initialValue: Int,
    min: Int,
    max: Int,
    summaryProvider: (Int) -> String,
    onValueConfirmed: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedValue = initialValue.coerceIn(min, max)
    val steps = (max - min - 1).coerceAtLeast(0)

    val sliderState = rememberSliderState(
        value = clampedValue.toFloat(),
        steps = steps,
        trackRange = min.toFloat()..max.toFloat()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(text = summaryProvider(sliderState.value.toInt()))
                Slider(
                    state = sliderState,
                    onValueChange = { sliderState.value = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onValueConfirmed(sliderState.value.toInt()) }
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
fun EditTextDialog(
    title: String,
    value: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    validator: ((String) -> String?)? = null,
    singleLine: Boolean = true
) {
    var textValue by remember(value) { mutableStateOf(value) }
    val errorMessage = remember(textValue, validator) { validator?.invoke(textValue) }
    val isValid = errorMessage == null

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = title) },
        text = {
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                label = label?.let { { Text(text = it) } },
                isError = !isValid,
                supportingText = errorMessage?.let { { Text(text = it) } },
                singleLine = singleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isValid) {
                        onConfirm(textValue)
                    }
                },
                enabled = isValid
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
fun DualTextDialog(
    title: String,
    value1: String,
    value2: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    label1: String? = null,
    label2: String? = null,
    validator1: ((String) -> String?)? = null,
    validator2: ((String) -> String?)? = null,
    singleLine: Boolean = true
) {
    var textValue1 by remember(value1) { mutableStateOf(value1) }
    var textValue2 by remember(value2) { mutableStateOf(value2) }

    val errorMessage1 = remember(textValue1, validator1) { validator1?.invoke(textValue1) }
    val errorMessage2 = remember(textValue2, validator2) { validator2?.invoke(textValue2) }
    val isValid = errorMessage1 == null && errorMessage2 == null

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = textValue1,
                    onValueChange = { textValue1 = it },
                    label = label1?.let { { Text(text = it) } },
                    isError = errorMessage1 != null,
                    supportingText = errorMessage1?.let { { Text(text = it) } },
                    singleLine = singleLine,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = textValue2,
                    onValueChange = { textValue2 = it },
                    label = label2?.let { { Text(text = it) } },
                    isError = errorMessage2 != null,
                    supportingText = errorMessage2?.let { { Text(text = it) } },
                    singleLine = singleLine,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isValid) {
                        onConfirm(textValue1, textValue2)
                    }
                },
                enabled = isValid
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
fun ListSelectionDialog(
    title: String,
    currentValue: String,
    entries: List<String>,
    entryValues: List<String>,
    onValueSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = remember(currentValue, entryValues) {
        entryValues.indexOf(currentValue)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = title) },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                itemsIndexed(entries) { index, label ->
                    val entryValue = entryValues.getOrNull(index) ?: return@itemsIndexed
                    val isSelected = index == selectedIndex

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .selectable(
                                selected = isSelected,
                                onClick = { onValueSelected(entryValue) },
                                role = Role.RadioButton
                            )
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 16.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        }
    )
}