package tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/* Preference widgets utility, includes:
PreferenceCategory
PreferenceItem
SwitchPreference
SeekBarPreference
EditTextPreference
DualTextPreference
ListPreference
 */

@Composable
fun PreferenceCategory(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp)
    )
}

@Composable
fun PreferenceItem(
    title: String,
    summary: String? = null,
    onClick: () -> Unit
) {
    ListItem(
        content = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
fun SwitchPreference(
    title: String,
    checked: Boolean,
    summary: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        content = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null
            )
        },
        modifier = Modifier.toggleable(
            value = checked,
            onValueChange = onCheckedChange,
            role = Role.Switch
        )
    )
}

@Composable
fun SeekBarPreference(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
    summaryProvider: (Int) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }

    ListItem(
        content = { Text(text = title) },
        supportingContent = { Text(text = summaryProvider(value)) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier.clickable(enabled = enabled) { showDialog = true }
    )

    if (showDialog && enabled) {
        SeekBarDialog(
            title = title,
            initialValue = value,
            min = min,
            max = max,
            summaryProvider = summaryProvider,
            onValueConfirmed = { newValue ->
                onValueChange(newValue)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
fun EditTextPreference(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    summaryProvider: (String) -> String = { it },
    validator: ((String) -> String?)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }

    ListItem(
        content = { Text(text = title) },
        supportingContent = { Text(text = summaryProvider(value)) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier.clickable(enabled = enabled) { showDialog = true }
    )

    if (showDialog && enabled) {
        EditTextDialog(
            title = title,
            value = value,
            label = label,
            validator = validator,
            singleLine = singleLine,
            onConfirm = { newValue ->
                onValueChange(newValue)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
fun DualTextPreference(
    title: String,
    value1: String,
    value2: String,
    onValueChange: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    label1: String? = null,
    label2: String? = null,
    validator1: ((String) -> String?)? = null,
    validator2: ((String) -> String?)? = null,
    summaryProvider: ((String, String) -> String)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }

    val summaryText = remember(value1, value2, summaryProvider) {
        summaryProvider?.invoke(value1, value2)
            ?: listOf(value1, value2).filter { it.isNotBlank() }.joinToString(" / ")
    }

    ListItem(
        content = { Text(text = title) },
        supportingContent = if (summaryText.isNotEmpty()) {
            { Text(text = summaryText) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier.clickable(enabled = enabled) { showDialog = true }
    )

    if (showDialog && enabled) {
        DualTextDialog(
            title = title,
            value1 = value1,
            value2 = value2,
            label1 = label1,
            label2 = label2,
            validator1 = validator1,
            validator2 = validator2,
            singleLine = singleLine,
            onConfirm = { newValue1, newValue2 ->
                onValueChange(newValue1, newValue2)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
fun ListPreference(
    title: String,
    value: String,
    entries: List<String>,
    entryValues: List<String>,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    summaryProvider: ((entry: String?, value: String) -> String)? = null,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }

    val selectedIndex = remember(value, entryValues) {
        entryValues.indexOf(value)
    }
    val selectedEntry = if (selectedIndex >= 0) entries.getOrNull(selectedIndex) else null
    val summaryText = summaryProvider?.invoke(selectedEntry, value) ?: selectedEntry.orEmpty()

    ListItem(
        content = { Text(text = title) },
        supportingContent = if (summaryText.isNotEmpty()) {
            { Text(text = summaryText) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier.clickable(enabled = enabled) { showDialog = true }
    )

    if (showDialog && enabled) {
        ListSelectionDialog(
            title = title,
            currentValue = value,
            entries = entries,
            entryValues = entryValues,
            onValueSelected = { selectedValue ->
                onValueChange(selectedValue)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}
// ==================== PREVIEWS ====================

@Preview(showBackground = true)
@Composable
fun SeekBarPreferencePreview() {
    MaterialTheme {
        SeekBarPreference(
            title = "Font Size",
            value = 16,
            min = 12,
            max = 26,
            onValueChange = {},
            summaryProvider = { "$it sp" },
            enabled = true
        )
    }
}

@Preview(showBackground = true)
@Composable
fun EditTextPreferencePreview() {
    MaterialTheme {
        EditTextPreference(
            title = "Signature",
            value = "Best regards",
            label = "Enter signature",
            validator = { if (it.length < 3) "Signature too short" else null },
            onValueChange = {},
            singleLine = true,
            enabled = true
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DualTextPreferencePreview() {
    MaterialTheme {
        DualTextPreference(
            title = "User Credentials",
            value1 = "johndoe",
            value2 = "john@example.com",
            label1 = "Username",
            label2 = "Email address",
            validator1 = { if (it.isBlank()) "Username required" else null },
            validator2 = { if (!it.contains("@")) "Invalid email" else null },
            onValueChange = { _, _ -> },
            singleLine = true,
            enabled = true
        )
    }
}

@Preview(showBackground = true)
@Composable
fun ListPreferencePreview() {
    MaterialTheme {
        ListPreference(
            title = "Reply Option",
            value = "reply",
            entries = listOf("Reply", "Reply All", "Forward"),
            entryValues = listOf("reply", "reply_all", "forward"),
            onValueChange = {},
            enabled = true
        )
    }
}
