package com.accountingapp.app

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import com.accountingapp.app.theme.TealFinanceIcons
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.presentation.calendarDateFromPickerMillis
import com.accountingapp.presentation.formatDate
import com.accountingapp.presentation.toPickerMillis

@Composable
fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    error: String?,
    singleLine: Boolean = true,
    /** Hint under the field. A validation message replaces it. */
    helper: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    /** Shown in place of an empty value, with or without focus. It is a display only: it is never the field text. */
    emptyDisplay: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        visualTransformation = emptyDisplay?.let { EmptyValueDisplay(it) } ?: VisualTransformation.None,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = error != null,
        supportingText = (error ?: helper)?.let { { Text(it) } },
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Draws [display] for an empty value. The cursor stays at the start, and typing replaces the display. */
internal class EmptyValueDisplay(private val display: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isNotEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val shown = AnnotatedString(display)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = 0
            override fun transformedToOriginal(offset: Int) = 0
        }
        return TransformedText(shown, mapping)
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme),
)

/** Read-only field that opens a picker when pressed. */
@Composable
private fun PressField(
    value: String,
    label: String,
    placeholder: String,
    error: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { if (it is PressInteraction.Release) onClick() }
    }
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        trailingIcon = trailing,
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors(),
        interactionSource = interactions,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: CalendarDate?, onChange: (CalendarDate?) -> Unit, clearable: Boolean) {
    var picking by remember { mutableStateOf(false) }
    PressField(
        value = date?.let(::formatDate) ?: "",
        label = label,
        placeholder = "yyyy/MM/dd",
        error = null,
        enabled = true,
        onClick = { picking = true },
        trailing = if (clearable && date != null) {
            { TextButton(onClick = { onChange(null) }) { Text("清除") } }
        } else {
            null
        },
    )
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date?.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(calendarDateFromPickerMillis(it)) }
                    picking = false
                }) { Text("確認") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("取消") } },
        ) { DatePicker(state = state) }
    }
}

/** Dropdown of (id, text) options. */
@Composable
fun PickerField(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    error: String?,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        PressField(
            value = options.firstOrNull { it.first == selectedId }?.second ?: "",
            label = label,
            placeholder = placeholder,
            error = error,
            enabled = enabled,
            onClick = { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    open = false
                    onPick(id)
                })
            }
        }
    }
}

/** Covers its parent with a dimmed layer and a spinner, with [label] under it when given; blocks all taps below. */
@Composable
fun LoadingOverlay(label: String? = null) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            label?.let { SecondaryText(it) }
        }
    }
}

/** Size S dialog. While saving, a layer covers the whole dialog and shows only a spinner. */
@Composable
fun DialogFrame(
    title: String,
    saving: Boolean,
    /** Text under the spinner of the saving layer. */
    savingLabel: String? = null,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 24.dp).widthIn(max = 312.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    content()
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically, content = actions)
                }
                if (saving) Box(Modifier.matchParentSize()) { LoadingOverlay(savingLabel) }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    busy: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    danger: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(title) },
        textContentColor = tealFinanceDialogBodyColor(MaterialTheme.colorScheme),
        text = {
            Box {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = onConfirm,
                colors = if (danger) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) { Text("確認") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onCancel) { Text("取消") } },
    )
}

@Composable
fun DiscardDialog(onCancel: () -> Unit, onConfirm: () -> Unit, danger: Boolean = true) =
    ConfirmDialog("捨棄變更", "尚有未儲存的變更，是否確認離開？", false, onCancel, onConfirm, danger)

@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
}

/** A card that holds a loading indicator or a message in place of a list. */
@Composable
fun TableMessageCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** Top app bar of a page: the title on the surface color, with `arrow_back` in front when [onBack] is given. */
@Composable
fun PageTopBar(title: String, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).height(56.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Icon(
                TealFinanceIcons.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier.size(24.dp).clickable(onClick = onBack),
            )
        }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

/** Dimmed layer over a page while a write runs, with a spinner in a white circle. Blocks all taps below. */
@Composable
fun BusyScrim() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(Modifier.size(32.dp)) }
    }
}
