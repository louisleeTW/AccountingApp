package com.accountingapp.app

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.semantics.Role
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
import androidx.compose.material3.TextFieldColors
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountingapp.app.theme.extraColors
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
    /** Corner shape of the field; the recurring rule frames use the small (12dp) corner. */
    shape: Shape = MaterialTheme.shapes.medium,
    /**
     * Opt-in look of the recurring rule frames: the label stays small at the top and an empty field shows [placeholder],
     * with and without focus. Off by default, so the fields of the other pages look as before.
     */
    alwaysShowPlaceholder: Boolean = false,
) {
    val placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        visualTransformation = when {
            alwaysShowPlaceholder -> EmptyValueDisplay(placeholder, placeholderColor)
            emptyDisplay != null -> EmptyValueDisplay(emptyDisplay)
            else -> VisualTransformation.None
        },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = error != null,
        supportingText = (error ?: helper)?.let { { Text(it) } },
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        shape = shape,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Draws [display] for an empty value, in [color] when it is given (a placeholder). The cursor stays at the start, and
 * typing replaces the display. As the drawn text is not empty, the label of the field stays small at the top.
 */
internal class EmptyValueDisplay(
    private val display: String,
    private val color: Color = Color.Unspecified,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isNotEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val shown = if (color == Color.Unspecified) {
            AnnotatedString(display)
        } else {
            AnnotatedString(display, listOf(AnnotatedString.Range(SpanStyle(color = color), 0, display.length)))
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = 0
            override fun transformedToOriginal(offset: Int) = 0
        }
        return TransformedText(shown, mapping)
    }
}

@Composable
private fun fieldColors(dimWhenDisabled: Boolean = false): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    val outline = tealFinanceFieldOutlineColor(scheme)
    if (!dimWhenDisabled) return OutlinedTextFieldDefaults.colors(unfocusedBorderColor = outline)
    // The recurring rule frames dim a disabled field as a whole (opacity), so its parts keep their normal colours.
    return OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = outline,
        disabledTextColor = scheme.onSurface,
        disabledBorderColor = outline,
        disabledLabelColor = scheme.onSurfaceVariant,
        disabledPlaceholderColor = scheme.onSurfaceVariant,
        disabledTrailingIconColor = scheme.onSurfaceVariant,
        disabledSupportingTextColor = scheme.onSurfaceVariant,
    )
}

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
    /** Hint under the field. A validation message replaces it. [helperWarning] draws it in the warning colour. */
    helper: String? = null,
    helperWarning: Boolean = false,
    /** Spoken description of a disabled field, for the Title of the specification. */
    disabledTitle: String? = null,
    /** When set, a disabled field is drawn at this opacity with its normal colours (the recurring rule frames). */
    disabledAlpha: Float? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    /** See [FormTextField]: the small label at the top and the placeholder of an empty field, with and without focus. */
    alwaysShowPlaceholder: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant
    LaunchedEffect(interactions) {
        interactions.interactions.collect { if (it is PressInteraction.Release) onClick() }
    }
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        visualTransformation = if (alwaysShowPlaceholder) EmptyValueDisplay(placeholder, placeholderColor) else VisualTransformation.None,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = error != null,
        supportingText = (error ?: helper)?.let { text ->
            { Text(text, color = if (error == null && helperWarning) MaterialTheme.extraColors.warning else Color.Unspecified) }
        },
        trailingIcon = trailing,
        singleLine = true,
        shape = shape,
        colors = fieldColors(dimWhenDisabled = disabledAlpha != null),
        interactionSource = interactions,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (!enabled && disabledAlpha != null) disabledAlpha else 1f)
            .semantics { if (!enabled && disabledTitle != null) stateDescription = disabledTitle },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    date: CalendarDate?,
    onChange: (CalendarDate?) -> Unit,
    clearable: Boolean,
    placeholder: String = "yyyy/MM/dd",
    error: String? = null,
    enabled: Boolean = true,
    /** Draws the `calendar_today` icon at the end, as the recurring rule frames do. */
    showIcon: Boolean = false,
    disabledTitle: String? = null,
    disabledAlpha: Float? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    alwaysShowPlaceholder: Boolean = false,
) {
    var picking by remember { mutableStateOf(false) }
    PressField(
        value = date?.let(::formatDate) ?: "",
        label = label,
        placeholder = placeholder,
        error = error,
        enabled = enabled,
        onClick = { picking = true },
        trailing = when {
            clearable && date != null -> {
                { TextButton(onClick = { onChange(null) }, enabled = enabled) { Text("清除") } }
            }
            showIcon -> {
                { Icon(TealFinanceIcons.Calendar, contentDescription = null, Modifier.size(24.dp)) }
            }
            else -> null
        },
        disabledTitle = disabledTitle,
        disabledAlpha = disabledAlpha,
        shape = shape,
        alwaysShowPlaceholder = alwaysShowPlaceholder,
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
    /** Draws the `arrow_drop_down` icon at the end, as the recurring rule frames do. */
    showArrow: Boolean = false,
    /** Draws a spinner at the end in place of the arrow while the options load. */
    loading: Boolean = false,
    helper: String? = null,
    helperWarning: Boolean = false,
    disabledAlpha: Float? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    alwaysShowPlaceholder: Boolean = false,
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
            trailing = when {
                loading -> {
                    { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                }
                showArrow -> {
                    { Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp)) }
                }
                else -> null
            },
            helper = helper,
            helperWarning = helperWarning,
            disabledAlpha = disabledAlpha,
            shape = shape,
            alwaysShowPlaceholder = alwaysShowPlaceholder,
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

/**
 * A labelled row of radio buttons ("類型 *" in the recurring rule frames). When [enabled] is false the whole group is
 * drawn at half strength, [disabledTitle] is its spoken description, and a tap does nothing.
 */
@Composable
fun <T> RadioOptions(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    disabledTitle: String? = null,
) {
    // The group is dimmed once by the alpha below: the buttons keep their normal colours when disabled.
    val scheme = MaterialTheme.colorScheme
    val radioColors = RadioButtonDefaults.colors(
        disabledSelectedColor = scheme.primary,
        disabledUnselectedColor = scheme.onSurfaceVariant,
    )
    Column(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f),
        Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.fillMaxWidth().semantics { if (!enabled && disabledTitle != null) stateDescription = disabledTitle },
            Arrangement.spacedBy(24.dp),
            Alignment.CenterVertically,
        ) {
            options.forEach { (value, text) ->
                Row(
                    Modifier.selectable(selected = selected == value, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) }),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected == value, enabled = enabled, onClick = null, colors = radioColors)
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/**
 * Covers its parent with a dimmed layer ([scrim]) and a spinner, with [label] under it when given; blocks all taps below.
 * [compact] draws the small spinner (24dp, 2dp stroke) of the saving frames instead of the default one.
 */
@Composable
fun LoadingOverlay(
    label: String? = null,
    scrim: Color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
    compact: Boolean = false,
) {
    Box(
        Modifier.fillMaxSize().background(scrim).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (compact) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else CircularProgressIndicator()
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
