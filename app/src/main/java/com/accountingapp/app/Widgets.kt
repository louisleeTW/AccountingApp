package com.accountingapp.app

import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_ACTION_SIZE
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import com.accountingapp.app.theme.TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA
import com.accountingapp.app.theme.TEAL_FINANCE_FETCH_RATE_SPINNER
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.semantics.Role
import com.accountingapp.app.theme.TealFinanceIcons
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.RadioOptionsStyle
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_BUTTON_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_MAX_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_RADIO_STYLE
import com.accountingapp.app.theme.tealFinanceRadioGroupLook
import com.accountingapp.app.theme.SavingLayerStyle
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_BUTTON_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_TITLE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_MESSAGE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_MESSAGE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_VALUE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_BUTTON_ROW_PADDING
import com.accountingapp.app.theme.DialogButtonSize
import com.accountingapp.app.theme.TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.TEAL_FINANCE_OUTLINE_TAG_MIN_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_OUTLINE_TAG_BORDER
import com.accountingapp.app.theme.TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TealFinanceExtraColors
import androidx.compose.material3.ColorScheme
import com.accountingapp.app.theme.FieldLayout
import com.accountingapp.app.theme.HintBlockStyle
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_BUTTON_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_HINT_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_GAP
import com.accountingapp.app.theme.tealFinanceTextFieldMinHeight
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.DialogKind
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_PICK_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_RETRY_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECONCILED_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_REMINDER_DIALOG_BUTTONS
import com.accountingapp.app.theme.tealFinanceReconciledListTextStyle
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryFill
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryHeight
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryTextStyle
import com.accountingapp.presentation.DeleteDialogView
import com.accountingapp.presentation.MinimumDialogView
import com.accountingapp.presentation.ReconciledDialogView
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.PickForm
import com.accountingapp.app.theme.busyButtonStyle
import com.accountingapp.app.theme.pickFieldSpinner
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.tealFinanceSpinnerSpec
import com.accountingapp.presentation.dialogWindowDimAmount
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_HANDLE_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_HANDLE_RADIUS
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_HANDLE_TOP
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_HANDLE_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE
import com.accountingapp.app.theme.TealFinanceSheetShape
import com.accountingapp.app.theme.tealFinanceDialogButtonColors
import com.accountingapp.app.theme.tealFinanceDialogProperties
import com.accountingapp.app.theme.tealFinanceOutlinedButtonLabelColor
import com.accountingapp.app.theme.tealFinanceOverlayTitleStyle
import com.accountingapp.app.theme.tealFinanceSheetHandleColor
import com.accountingapp.app.theme.tealFinanceSheetOptionTextStyle
import com.accountingapp.app.theme.tealFinanceSheetScrimColor
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.app.theme.DisabledSaveStyle
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_DISABLED_ROW_ALPHA
import com.accountingapp.app.theme.TEAL_FINANCE_MESSAGE_BAR_ACTION_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_MESSAGE_BAR_ACTION_HORIZONTAL_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_MESSAGE_BAR_END_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_MIN_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_SHADOW
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_VERTICAL
import com.accountingapp.app.theme.tealFinanceSnackbarContainerColor
import com.accountingapp.app.theme.tealFinanceSnackbarContentColor
import com.accountingapp.app.theme.tealFinanceSnackbarShape
import com.accountingapp.presentation.SnackbarStyle
import com.accountingapp.presentation.OpenDialogs
import com.accountingapp.presentation.dialogShowsSnackbar
import com.accountingapp.presentation.dialogSnackbarPosition
import com.accountingapp.app.theme.tealFinanceDatePickerDialogProperties
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import android.view.WindowManager
import kotlin.math.roundToInt
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceDialogSavingLabelStyle
import com.accountingapp.app.theme.tealFinanceDialogSavingScrim
import com.accountingapp.app.theme.tealFinanceDisabledSaveColors
import com.accountingapp.app.theme.tealFinanceFieldIconColor
import com.accountingapp.app.theme.tealFinanceFieldLabelColor
import com.accountingapp.app.theme.tealFinanceHintLinkStyle
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceHintTextColor
import com.accountingapp.app.theme.tealFinanceScrimColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.calendarDateFromPickerMillis
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.formatDate
import com.accountingapp.presentation.toPickerMillis

/**
 * The box of every form field, as the frames draw it: a 12dp corner, the small label inside the box above the value or
 * the placeholder, and the message or hint under the box. The border is 1dp; it is 2dp with focus and with an error.
 * [modifier] sits on the box, so a press field puts its click there; [alpha] dims a field that cannot be used.
 */
@Composable
private fun FieldFrame(
    label: String,
    error: String?,
    helper: String?,
    helperWarning: Boolean,
    focused: Boolean,
    minHeight: Dp,
    shape: Shape,
    alpha: Float,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    /** Right-aligned under the box, level with the message (the note field's `0 / 100`). */
    counter: String? = null,
    /** The label takes the accent colour while the field has focus (the dialog frames draw it so). */
    accentLabelWhenFocused: Boolean = false,
    /** The space above the label and the left of the message line; the budget dialog frame gives its own. */
    layout: FieldLayout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
    /** False draws the error border and label but no message line: the page draws the message elsewhere (quantity and discount of an item). */
    showMessage: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = when {
        error != null -> scheme.error
        focused -> scheme.primary
        else -> tealFinanceFieldOutlineColor(scheme)
    }
    val message = if (showMessage) error ?: helper else null
    Column(Modifier.fillMaxWidth().alpha(alpha), Arrangement.spacedBy(TEAL_FINANCE_FIELD_MESSAGE_GAP)) {
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .border(if (error != null || focused) 2.dp else 1.dp, borderColor, shape)
                // The label starts 9 below the box top (10 with an error) and the value line follows it (frames 24:875, 52:263).
                .padding(horizontal = 16.dp, vertical = layout.textInset(hasError = error != null)),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            // Top aligned: a field taller than its text (the note field, 96) keeps the label at the top.
            Column(Modifier.weight(1f).align(Alignment.Top)) {
                Text(
                    label,
                    Modifier.lineBox(TEAL_FINANCE_FIELD_LABEL_LINE),
                    style = MaterialTheme.typography.bodySmall,
                    color = tealFinanceFieldLabelColor(scheme, hasError = error != null, focused = focused, accentWhenFocused = accentLabelWhenFocused),
                )
                content()
            }
            if (trailing != null) DrawnControlSizes { trailing() }
        }
        if (message != null || counter != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = layout.messageInset), Arrangement.spacedBy(8.dp)) {
                Text(
                    message.orEmpty(),
                    Modifier.weight(1f).lineBox(TEAL_FINANCE_FIELD_MESSAGE_LINE),
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        error != null -> scheme.error
                        helperWarning -> MaterialTheme.extraColors.warning
                        else -> tealFinanceSecondaryTextColor(scheme)
                    },
                )
                counter?.let { SecondaryText(it, Modifier.lineBox(TEAL_FINANCE_FIELD_MESSAGE_LINE)) }
            }
        }
    }
}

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
    /** How the typed value is drawn (the amount fields draw thousands separators). The field text stays as typed. */
    valueTransformation: VisualTransformation? = null,
    /**
     * The currency code of a foreign amount: it stands inside the field before the amount, also while the field is empty (it then
     * stands before the placeholder, [CurrencyPrefixTransformation]). It is a drawing only: the field text never holds it.
     */
    currencyCode: String? = null,
    /** Corner shape of the field box. */
    shape: Shape = MaterialTheme.shapes.small,
    /** Right-aligned text under the box, such as the note's `0 / 100`. */
    counter: String? = null,
    /** The label takes the accent colour while the field has focus (the field of a dialog). */
    accentLabelWhenFocused: Boolean = false,
    /** Box inset and message position of the frame of the form or dialog that draws the field. */
    layout: FieldLayout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
    /** The unit at the end of the box, such as the currency code `USD` (frame 75:184): 14 Medium, `muted`. */
    suffix: String? = null,
    /** False draws the field dimmed to 0.6 and takes no input (the amount that the line items calculate, frame 76:634). */
    enabled: Boolean = true,
    /** Spoken description of a field that is off, for the Title of the specification. */
    disabledTitle: String? = null,
    /** False draws the error border and label but not the message line (see [FieldFrame]). */
    showMessage: Boolean = true,
    /** Called once each time the field loses the focus it had (the form then lets the required message of the field show). */
    onFocusLeft: (() -> Unit)? = null,
    /** Gives the focus to the field when its owner asks for it (the input dialog of the reconciliation page opens with the focus, as its frames draw it). */
    focusRequester: FocusRequester? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val currentOnFocusLeft by rememberUpdatedState(onFocusLeft)
    var wasFocused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (wasFocused && !focused) currentOnFocusLeft?.invoke()
        wasFocused = focused
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        visualTransformation = fieldVisualTransformation(
            emptyDisplay, currencyCode, valueTransformation, placeholder, tealFinanceSecondaryTextColor(scheme),
        ),
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        interactionSource = interactions,
        modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        decorationBox = { inner ->
            FieldFrame(
                label = label,
                error = error,
                helper = helper,
                helperWarning = false,
                focused = focused,
                minHeight = tealFinanceTextFieldMinHeight(singleLine, layout),
                shape = shape,
                alpha = fieldAlpha(FieldKind.Calculated, enabled),
                modifier = Modifier.disabledStateTitle(enabled, disabledTitle),
                counter = counter,
                accentLabelWhenFocused = accentLabelWhenFocused,
                layout = layout,
                showMessage = showMessage,
                trailing = suffix?.let { unit ->
                    { Text(unit, style = MaterialTheme.typography.labelLarge, color = tealFinanceSecondaryTextColor(scheme)) }
                },
            ) {
                // The value line is 24 high and its text is centred in it (frame 24:877), with or without a value.
                Box(Modifier.heightIn(min = TEAL_FINANCE_FIELD_VALUE_LINE), contentAlignment = Alignment.CenterStart) {
                    if (drawsPlaceholderText(value.isEmpty(), emptyDisplay, currencyCode)) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(scheme))
                    }
                    inner()
                }
            }
        },
    )
}

/**
 * A field that shows a value and takes no input, as the frame draws 新台幣價值 (node 75:220): no border, the surface colour, a 12
 * corner, the label above the value, and the value in Medium weight. With [tinted] it is filled with the border colour of the theme and the
 * value is Regular, as the rule form draws 入帳金額 (frame node 236:285).
 */
@Composable
fun ReadOnlyValueField(label: String, value: String, modifier: Modifier = Modifier, tinted: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = tealFinanceTextFieldMinHeight(singleLine = true))
            .clip(MaterialTheme.shapes.small)
            .background(if (tinted) scheme.surfaceVariant else scheme.surface)
            .padding(horizontal = 16.dp, vertical = TEAL_FINANCE_FORM_FIELD_LAYOUT.textInset(hasError = false)),
    ) {
        Text(label, Modifier.lineBox(TEAL_FINANCE_FIELD_LABEL_LINE), style = MaterialTheme.typography.bodySmall, color = tealFinanceFieldLabelColor(scheme, hasError = false, focused = false, accentWhenFocused = false))
        Text(
            value,
            Modifier.lineBox(TEAL_FINANCE_FIELD_VALUE_LINE),
            style = if (tinted) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurface,
        )
    }
}

/** The opacity of a pill button, a row of the past items, and the sort of the sheet while they cannot be used (frames 76:276, 78:424, 78:1010, 124:115). */
internal fun pillButtonAlpha(enabled: Boolean): Float = if (enabled) 1f else TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA

/**
 * Gives [title] to accessibility as the state description while the element is off ([enabled] false). An element without a title
 * (or while it is on) gets nothing from it.
 */
internal fun Modifier.disabledStateTitle(enabled: Boolean, title: String?): Modifier =
    semantics { if (!enabled && title != null) stateDescription = title }

/**
 * The outlined pill that the form buttons share (取得匯率, 從過去品項帶入, the buttons of the sheets): the label in the accent colour, a 1dp
 * border in the border colour, and [dimmed] to [TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA]. It takes no tap while [enabled] is false.
 */
@Composable
internal fun OutlinedPill(
    onClick: () -> Unit,
    enabled: Boolean,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val labelColor = tealFinanceOutlinedButtonLabelColor(scheme)
    DrawnControlSizes {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.alpha(pillButtonAlpha(!dimmed)),
            enabled = enabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = labelColor, disabledContentColor = labelColor),
            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(scheme)),
            content = content,
        )
    }
}

/**
 * 取得匯率: an outlined button that is as wide as its content. While the rate loads ([loading]) it draws the spinner before the
 * label and is dimmed to [TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA] (frame 76:276); [enabled] false dims it the same way and takes no tap.
 */
@Composable
fun FetchRateButton(label: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FetchRateButtonBody(
        loading = loading,
        enabled = enabled,
        pill = { tappable, dimmed, content -> OutlinedPill(onClick, enabled = tappable, dimmed = dimmed, modifier = modifier) { content() } },
        spinner = { TealFinanceSpinner(TEAL_FINANCE_FETCH_RATE_SPINNER) },
        gap = { Spacer(Modifier.width(8.dp)) },
        label = { Text(label) },
    )
}

/** What 取得匯率 draws and does: the spinner before the label while the rate loads, dimmed, and a tap only when it is on and idle. */
internal data class FetchRateButtonLook(val showsSpinner: Boolean, val tappable: Boolean, val dimmed: Boolean)

internal fun fetchRateButtonLook(loading: Boolean, enabled: Boolean) =
    FetchRateButtonLook(showsSpinner = loading, tappable = enabled && !loading, dimmed = loading || !enabled)

/** The body of [FetchRateButton]; the slots let a test see what the button draws (the project has no Compose UI test library). */
@Composable
internal fun FetchRateButtonBody(
    loading: Boolean,
    enabled: Boolean,
    pill: @Composable (tappable: Boolean, dimmed: Boolean, content: @Composable () -> Unit) -> Unit,
    spinner: @Composable () -> Unit,
    gap: @Composable () -> Unit,
    label: @Composable () -> Unit,
) {
    val look = fetchRateButtonLook(loading, enabled)
    pill(look.tappable, look.dimmed) {
        if (look.showsSpinner) {
            spinner()
            gap()
        }
        label()
    }
}

/**
 * Draws [display] for an empty value, in [color] when it is given (a placeholder). The cursor stays at the start, and
 * typing replaces the display.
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

/**
 * Draws a number with a comma every three digits of its whole part (`1250` as `1,250`, `1234567.89` as `1,234,567.89`). A text
 * that is not digits with at most one decimal point (a sign, a letter, a second point, a comma) is drawn as it is, so the message of
 * the field still matches what the user sees. The field text stays as typed; only the drawing and the cursor positions change.
 */
internal object ThousandsSeparatorTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val typed = text.text
        val point = typed.indexOf('.').let { if (it < 0) typed.length else it }
        val whole = typed.substring(0, point)
        val decimals = typed.substring(point).drop(1)
        val plain = whole.all { it in '0'..'9' } && decimals.all { it in '0'..'9' }
        // The first character after the whole part is the point; only one point is allowed.
        if (typed.isEmpty() || !plain || whole.length <= 3) return TransformedText(text, OffsetMapping.Identity)
        val n = whole.length
        // A comma goes before the digit at index i (1 until n) when the digits after it, counting it, are a multiple of three.
        fun commaBefore(i: Int) = i in 1 until n && (n - i) % 3 == 0
        val shown = buildString {
            typed.forEachIndexed { i, c ->
                if (commaBefore(i)) append(',')
                append(c)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + (1..offset).count { commaBefore(it) }

            override fun transformedToOriginal(offset: Int): Int {
                var original = 0
                var position = 0
                while (original < typed.length && position < offset) {
                    if (commaBefore(original)) position++
                    if (position < offset) {
                        position++
                        original++
                    }
                }
                return original
            }
        }
        return TransformedText(AnnotatedString(shown), mapping)
    }
}

/**
 * Draws [code] and a space before an amount, after the thousands separators (`USD 1,000,000,000.00`, frame 110:486). An empty
 * text draws the code before the [placeholder] (`USD 請輸入金額`; 週期紀錄-新增編輯.md 欄位說明: 外幣帳戶時欄位內金額前顯示幣別代碼), the
 * placeholder in [placeholderColor] and the code in the value colour. The cursor positions skip the code: the cursor of an empty
 * field stands after the code, and a position inside the code (or in the placeholder) maps to the start of the typed text. The
 * field text, the selection, and the saved amount do not change; only the drawing does.
 */
internal class CurrencyPrefixTransformation(
    private val code: String,
    private val placeholder: String,
    private val placeholderColor: Color,
) : VisualTransformation {
    private val prefix = "$code "

    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isEmpty()) {
            val spans = if (placeholderColor == Color.Unspecified) {
                emptyList()
            } else {
                listOf(AnnotatedString.Range(SpanStyle(color = placeholderColor), prefix.length, prefix.length + placeholder.length))
            }
            val mapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = prefix.length

                override fun transformedToOriginal(offset: Int): Int = 0
            }
            return TransformedText(AnnotatedString(prefix + placeholder, spans), mapping)
        }
        val inner = ThousandsSeparatorTransformation.filter(text)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = inner.offsetMapping.originalToTransformed(offset) + prefix.length

            override fun transformedToOriginal(offset: Int): Int =
                inner.offsetMapping.transformedToOriginal((offset - prefix.length).coerceAtLeast(0))
        }
        return TransformedText(AnnotatedString(prefix + inner.text.text), mapping)
    }
}

/**
 * The transformation that a [FormTextField] draws its value with. The order decides: an [emptyDisplay] wins over a [currencyCode],
 * a [currencyCode] wins over a [valueTransformation], and a field with none of them draws the text as typed.
 */
internal fun fieldVisualTransformation(
    emptyDisplay: String?,
    currencyCode: String?,
    valueTransformation: VisualTransformation?,
    placeholder: String,
    placeholderColor: Color,
): VisualTransformation = when {
    emptyDisplay != null -> EmptyValueDisplay(emptyDisplay)
    currencyCode != null -> CurrencyPrefixTransformation(currencyCode, placeholder, placeholderColor)
    valueTransformation != null -> valueTransformation
    else -> VisualTransformation.None
}

/**
 * True when the field draws its placeholder as a separate text. With a value, an [emptyDisplay], or a currency code it does not:
 * the transformation of the field draws the placeholder after the code itself ([CurrencyPrefixTransformation]).
 */
internal fun drawsPlaceholderText(valueIsEmpty: Boolean, emptyDisplay: String?, currencyCode: String?): Boolean =
    valueIsEmpty && emptyDisplay == null && currencyCode == null

/** Read-only field that opens a picker when pressed. */
@Composable
internal fun PressField(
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
    /** The kind of the field; it decides the opacity while the field cannot be used. */
    kind: FieldKind = FieldKind.Plain,
    shape: Shape = MaterialTheme.shapes.small,
    /** Draws the 2dp accent border and the accent label while the menu of the field is open (frame 71:57). */
    focused: Boolean = false,
    /** The opacity that the frame draws for a state that [kind] does not know (the store field: dimmed while it loads, full when it failed); null takes it from [kind]. */
    alpha: Float? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    FieldFrame(
        label = label,
        error = error,
        helper = helper,
        helperWarning = helperWarning,
        focused = focused,
        accentLabelWhenFocused = focused,
        minHeight = tealFinanceTextFieldMinHeight(singleLine = true),
        shape = shape,
        alpha = alpha ?: fieldAlpha(kind, enabled),
        modifier = Modifier
            // A text field that had the focus releases it here. Else it gets the focus back when the picker closes, and the
            // keyboard opens again on a field that the user did not press.
            .clickable(enabled = enabled, role = Role.Button, onClick = { focusManager.clearFocus(); onClick() })
            .disabledStateTitle(enabled, disabledTitle),
        trailing = trailing,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, Modifier.lineBox(TEAL_FINANCE_FIELD_VALUE_LINE), style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(scheme))
        } else {
            Text(value, Modifier.lineBox(TEAL_FINANCE_FIELD_VALUE_LINE), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
        }
    }
}

private const val DEFAULT_DISABLED_ALPHA = 0.5f

/** The kind of a read-only field; the caller names it and [fieldAlpha] maps it to the opacity that the field draws. */
enum class FieldKind {
    /** Date and other fields: dimmed to 0.5 while they cannot be used. */
    Plain,

    /** The account and category pick fields of the record and recurring rule forms (frames 36:223, 49:1447): 0.6. */
    OptionPick,

    /** The date field of the record form while 取得匯率 runs (frame 76:276): 0.6, like the account field beside it. */
    LockedByRequest,

    /** A text field that shows a calculated value and takes no input, the amount of a record with line items (frame 76:634): 0.6. */
    Calculated,
}

/** The opacity of a field of [kind]: full while it can be used, else the dimmed value of its kind. */
internal fun fieldAlpha(kind: FieldKind, enabled: Boolean): Float =
    if (enabled) 1f else when (kind) {
        FieldKind.Plain -> DEFAULT_DISABLED_ALPHA
        FieldKind.OptionPick, FieldKind.LockedByRequest, FieldKind.Calculated -> DISABLED_FIELD_ALPHA
    }

/** What a date field draws at its end: the 清除 action ([clear]) and the calendar icon ([icon]). */
internal data class DateFieldTrailing(val clear: Boolean, val icon: Boolean)

/** The icon follows [showIcon] (the frames draw it with and without a date); 清除 shows for a chosen date of a clearable field. */
internal fun dateFieldTrailing(showIcon: Boolean, clearable: Boolean, hasDate: Boolean) =
    DateFieldTrailing(clear = clearable && hasDate, icon = showIcon)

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
    /** Draws the `calendar_today` icon at the end, as the frames do. */
    showIcon: Boolean = false,
    disabledTitle: String? = null,
    shape: Shape = MaterialTheme.shapes.small,
    /** The picker opens in a bottom sheet (the narrow layout of the record form) instead of a centred dialog. */
    asSheet: Boolean = false,
    /** The kind of the field; it decides the opacity while the field cannot be used. */
    kind: FieldKind = FieldKind.Plain,
) {
    var picking by remember { mutableStateOf(false) }
    PressField(
        value = date?.let(::formatDate) ?: "",
        label = label,
        placeholder = placeholder,
        error = error,
        enabled = enabled,
        onClick = { picking = true },
        trailing = dateFieldTrailing(showIcon, clearable, hasDate = date != null).takeIf { it.clear || it.icon }?.let { parts ->
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (parts.clear) TextButton(onClick = { onChange(null) }, enabled = enabled) { Text("清除") }
                    if (parts.icon) Icon(TealFinanceIcons.Calendar, contentDescription = null, Modifier.size(24.dp), tint = tealFinanceFieldIconColor(MaterialTheme.colorScheme))
                }
            }
        },
        disabledTitle = disabledTitle,
        kind = kind,
        shape = shape,
    )
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date?.toPickerMillis())
        val confirm = {
            state.selectedDateMillis?.let { onChange(calendarDateFromPickerMillis(it)) }
            picking = false
        }
        if (asSheet) {
            TealFinanceBottomSheet(onDismiss = { picking = false }) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    DatePicker(state = state)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                        Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(onClick = { picking = false }) { Text("取消") }
                        TextButton(onClick = confirm) { Text("確認") }
                    }
                }
            }
        } else {
            // The window lies in the whole screen, so the dialog is centred in it like the other dialogs; while the keyboard of the
            // text mode is open the dialog moves up with it (`imePadding`), as the platform window did before.
            DatePickerDialog(
                onDismissRequest = { picking = false },
                confirmButton = { TextButton(onClick = confirm) { Text("確認") } },
                modifier = Modifier.imePadding(),
                dismissButton = { TextButton(onClick = { picking = false }) { Text("取消") } },
                properties = tealFinanceDatePickerDialogProperties(),
            ) {
                DialogDim()
                DatePicker(state = state)
            }
        }
    }
}

/**
 * A pick field over (id, text) options. It opens a drop-down menu, or a bottom sheet titled [sheetTitle] when that is
 * set (the narrow layout of the specification). It opens nothing while there is no option.
 */
@Composable
fun PickerField(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    error: String?,
    /** Draws the `arrow_drop_down` icon at the end. */
    showArrow: Boolean = false,
    /** Draws this spinner at the end in place of the arrow while the options load (each form draws its own kind); null when nothing loads. */
    loadingSpinner: SpinnerKind? = null,
    helper: String? = null,
    helperWarning: Boolean = false,
    kind: FieldKind = FieldKind.Plain,
    shape: Shape = MaterialTheme.shapes.small,
    sheetTitle: String? = null,
    /**
     * Draws the menu as the stage-4 frames of the rule form do (the menu of [FormDropdownField]): as wide as the field, rows 40 high, the chosen
     * row tinted, and the accent border and label while the menu is open. False keeps the stage-3 drop-down menu.
     */
    framedMenu: Boolean = false,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        PressField(
            value = options.firstOrNull { it.first == selectedId }?.second ?: "",
            label = label,
            placeholder = placeholder,
            error = error,
            enabled = enabled,
            focused = framedMenu && open && enabled,
            onClick = { if (options.isNotEmpty()) open = true },
            trailing = when {
                loadingSpinner != null -> {
                    { TealFinanceSpinner(loadingSpinner) }
                }
                showArrow -> {
                    { Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp), tint = tealFinanceFieldIconColor(MaterialTheme.colorScheme)) }
                }
                else -> null
            },
            helper = helper,
            helperWarning = helperWarning,
            kind = kind,
            shape = shape,
        )
        if (framedMenu) {
            FramedDropdownMenu(open && enabled, { open = false }, widthPx, options, selectedId) { id ->
                open = false
                onPick(id)
            }
        } else if (sheetTitle == null) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (id, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = {
                        open = false
                        onPick(id)
                    })
                }
            }
        } else if (open) {
            OptionSheet(sheetTitle, options, selectedId, onDismiss = { open = false }) { id ->
                open = false
                onPick(id)
            }
        }
    }
}

/**
 * A drop-down field over [options] (id, text), as the currency field of the account form draws it (frames 71:2, 71:57,
 * 71:323): the arrow at the end, a menu as wide as the field with 40 high rows and the chosen row tinted, and the accent
 * border and label while the menu is open. When [enabled] is false the field is dimmed, takes no tap, and [disabledTitle]
 * is its spoken description.
 */
@Composable
fun <T> FormDropdownField(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    onPick: (T) -> Unit,
    disabledTitle: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        PressField(
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            label = label,
            placeholder = "",
            error = null,
            enabled = enabled,
            onClick = { open = true },
            trailing = {
                Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp), tint = tealFinanceFieldIconColor(scheme))
            },
            disabledTitle = disabledTitle,
            focused = open,
        )
        FramedDropdownMenu(open && enabled, { open = false }, widthPx, options, selected) { id ->
            open = false
            onPick(id)
        }
    }
}

/**
 * The menu of a drop-down field as the frames draw it (frames 71:57, 235:426): as wide as the field ([fieldWidthPx]); wider when an option needs
 * more room with a large system font; rows 40 high with the chosen row tinted.
 */
@Composable
private fun <T> FramedDropdownMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    fieldWidthPx: Int,
    options: List<Pair<T, String>>,
    selected: T?,
    onPick: (T) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = with(LocalDensity.current) { fieldWidthPx.toDp() }),
        shape = MaterialTheme.shapes.small,
        containerColor = scheme.surface,
    ) {
        options.forEach { (id, text) -> FramedMenuRow(text, id == selected) { onPick(id) } }
    }
}

/** One row of the framed menu: 40 high, the text at 16, and the accent colour at 14% behind the chosen row (frames 71:106, 235:426). */
@Composable
internal fun FramedMenuRow(text: String, chosen: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = FORM_DROPDOWN_ROW_HEIGHT)
            .background(if (chosen) scheme.primary.copy(alpha = FORM_DROPDOWN_SELECTED_ALPHA) else Color.Transparent)
            // `selectable` gives the chosen row the semantics flag `selected`, so a test reads which row of the real popup is chosen.
            .selectable(selected = chosen, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
    }
}

/** A row of the drop-down menu of [FormDropdownField] is 40 high (frame 71:57). */
private val FORM_DROPDOWN_ROW_HEIGHT = 40.dp

/** The chosen row of the menu is the accent colour at 14% (frame 71:106). */
private const val FORM_DROPDOWN_SELECTED_ALPHA = 0.14f

/** Opacity of an account or category field that cannot be used (options loading, or nothing to choose), by the frames. */
internal const val DISABLED_FIELD_ALPHA = 0.6f

/**
 * The account and category fields of the record and recurring rule forms: a [PickerField] with the arrow (or the
 * loading spinner) and the frames' dimmed look when the field cannot be used.
 */
@Composable
fun OptionPickerField(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    error: String?,
    loading: Boolean,
    /** The form that draws the field; it decides the spinner of the loading state. */
    form: PickForm,
    helper: String? = null,
    helperWarning: Boolean = false,
    sheetTitle: String? = null,
    /** The menu of the stage-4 frames of the rule form (see [PickerField]). */
    framedMenu: Boolean = false,
    onPick: (String) -> Unit,
) {
    PickerField(
        label = label,
        placeholder = placeholder,
        selectedId = selectedId,
        options = options,
        enabled = enabled,
        error = error,
        showArrow = true,
        loadingSpinner = if (loading) pickFieldSpinner(form) else null,
        helper = helper,
        helperWarning = helperWarning,
        kind = FieldKind.OptionPick,
        sheetTitle = sheetTitle,
        framedMenu = framedMenu,
        onPick = onPick,
    )
}

/** The type options of the record and recurring rule forms. */
internal val TRANSACTION_TYPE_OPTIONS = listOf(
    TransactionType.EXPENSE to "支出",
    TransactionType.INCOME to "收入",
    TransactionType.TRANSFER to "轉帳",
)

/**
 * The bottom row of the form pages: 刪除 (outlined in danger; drawn only when [onDelete] is set), 取消 (outlined) and
 * 儲存 (filled; drawn by [saveLook], with the disabled colours of [disabledSave]).
 */
@Composable
fun FormButtonRow(
    onCancel: () -> Unit,
    saveLook: SaveButtonLook,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    disabledSave: DisabledSaveStyle = DisabledSaveStyle.STANDARD,
    /** Space between the buttons; the record edit form draws 8 with its three buttons (frames 36:772, 36:839). */
    buttonGap: Dp = TEAL_FINANCE_FORM_BUTTON_GAP,
) {
    // The drawn buttons are 40 high and end 16 above the page bottom (frames 24:862, 52:269); the touch target is still 48.
    DrawnControlSizes {
        Row(
            Modifier.fillMaxWidth().padding(TEAL_FINANCE_FORM_BUTTON_ROW_PADDING).heightIn(min = TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT),
            Arrangement.spacedBy(buttonGap),
        ) {
            if (onDelete != null) FormOutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f), danger = true) { Text("刪除") }
            FormOutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
            SaveButton(saveLook, onSave, Modifier.weight(1f), disabledSave)
        }
    }
}

/**
 * 儲存 of a form or a dialog. [look] decides the drawing and the tap: while a save runs ([SaveButtonLook.SAVING]) it keeps
 * its normal colours and takes no tap. [disabledStyle] picks the colours of the disabled look.
 */
@Composable
fun SaveButton(
    look: SaveButtonLook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    disabledStyle: DisabledSaveStyle = DisabledSaveStyle.STANDARD,
    /** Padding inside the button; the budget dialog frame draws 16 on each side (60 wide). */
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    val disabled = tealFinanceDisabledSaveColors(MaterialTheme.colorScheme, disabledStyle)
    Button(
        enabled = !look.drawnDisabled,
        onClick = { if (look.takesTap) onClick() },
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(disabledContainerColor = disabled.container, disabledContentColor = disabled.content),
        contentPadding = contentPadding,
    ) { Text("儲存") }
}

/**
 * The bottom sheet of the app, as frame 36:566 draws it: the scrim black at 0.40, the corners 28 at the top, the drag handle
 * in the border colour (32 x 4, top 16 below the sheet top). Every bottom sheet of the app uses it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TealFinanceBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = TealFinanceSheetShape,
        containerColor = scheme.surface,
        scrimColor = tealFinanceSheetScrimColor(scheme),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = TEAL_FINANCE_SHEET_HANDLE_TOP)
                    .size(TEAL_FINANCE_SHEET_HANDLE_WIDTH, TEAL_FINANCE_SHEET_HANDLE_HEIGHT)
                    .clip(RoundedCornerShape(TEAL_FINANCE_SHEET_HANDLE_RADIUS))
                    .background(tealFinanceSheetHandleColor(scheme)),
            )
        },
        content = content,
    )
}

/** A bottom sheet with a title and one row per option; the chosen option is in the accent colour with a check mark. */
@Composable
fun OptionSheet(
    title: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    OptionSheetFrame(title, onDismiss) {
        items(options, key = { it.first }) { (id, text) -> OptionSheetRow(text, id == selectedId) { onPick(id) } }
    }
}

/**
 * The bottom sheet of [OptionSheet] with [rows] as its list: the title under the handle, then the rows 8 apart. A sheet whose list holds more
 * than option rows (the group titles of the reward account sheet of the card form) draws its rows here and calls [OptionSheetRow] for each option.
 */
@Composable
fun OptionSheetFrame(title: String, onDismiss: () -> Unit, rows: LazyListScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TealFinanceBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(
                title,
                Modifier.padding(top = TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE, bottom = TEAL_FINANCE_SHEET_OPTION_GAP),
                style = tealFinanceOverlayTitleStyle(MaterialTheme.typography),
                color = scheme.onSurface,
            )
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP), content = rows)
        }
    }
}

/** One option of a bottom sheet: 56 high (taller when the text wraps), the chosen one in the accent colour with a check mark. */
@Composable
fun OptionSheetRow(text: String, selected: Boolean, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_SHEET_OPTION_HEIGHT).selectable(selected = selected, role = Role.RadioButton, onClick = onPick),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f),
            style = tealFinanceSheetOptionTextStyle(MaterialTheme.typography, selected),
            color = if (selected) scheme.primary else scheme.onSurface,
        )
        if (selected) Icon(TealFinanceIcons.Check, contentDescription = null, Modifier.size(24.dp), tint = scheme.primary)
    }
}

/**
 * An outlined button of a form (取消, and 刪除 with [danger]): a 1dp outline in the border colour and the label in the
 * accent colour, as the frames draw it. The default outlined button of Material draws a grey label here.
 */
@Composable
fun FormOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    /** Padding inside the button; the location buttons of the store dialog draw 14 and 16 (frame 93:313). */
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tealFinanceOutlinedButtonLabelColor(scheme, danger)),
        border = BorderStroke(1.dp, if (danger) scheme.error else tealFinanceFieldOutlineColor(scheme)),
        content = content,
    )
}

/**
 * The error box above a form: a 12dp box with a 1dp danger outline on the surface colour, the message in danger text,
 * and a text button (the accent colour, 60 wide and 40 high) when [actionLabel] is set (重試). The right padding is 8 with
 * or without the button.
 */
@Composable
fun MessageBanner(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    MessageBannerBox(text, PaddingValues(start = 16.dp, end = TEAL_FINANCE_MESSAGE_BAR_END_PADDING, top = 8.dp, bottom = 8.dp), minHeight = 48.dp) {
        if (actionLabel != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.height(TEAL_FINANCE_MESSAGE_BAR_ACTION_HEIGHT),
                contentPadding = PaddingValues(horizontal = TEAL_FINANCE_MESSAGE_BAR_ACTION_HORIZONTAL_PADDING),
            ) { Text(actionLabel, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * The box of [MessageBanner]: the rounded surface with a 1dp danger outline and the message in danger text, [contentPadding] around its
 * content, and [action] after the message. A form whose frame draws its own paddings or its own retry control (the card form, frame 202:277)
 * calls this with those values.
 */
@Composable
fun MessageBannerBox(text: String, contentPadding: PaddingValues, minHeight: Dp = Dp.Unspecified, action: @Composable RowScope.() -> Unit) {
    val danger = MaterialTheme.colorScheme.error
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, danger, MaterialTheme.shapes.small)
            .padding(contentPadding),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = danger)
        action()
    }
}

/**
 * A field with the hint "no account / category to choose" and its link under it (4dp apart), when [hint] is set.
 * The link is 12sp Regular, or 14sp Medium when [emphasizedLink] is set (the record form frames).
 */
@Composable
fun FieldWithHint(
    hint: String?,
    linkLabel: String,
    onLink: () -> Unit,
    emphasizedLink: Boolean = false,
    /** Line boxes of the hint and the link; null keeps the text height of each line (the recurring rule form frames). */
    block: HintBlockStyle? = null,
    field: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_HINT_GAP)) {
        field()
        if (hint != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(if (block != null) Modifier.heightIn(min = block.height) else Modifier),
                Arrangement.spacedBy(block?.gap ?: 0.dp),
            ) {
                Text(
                    hint,
                    if (block != null) Modifier.lineBox(block.hintLine) else Modifier,
                    style = MaterialTheme.typography.bodySmall,
                    color = tealFinanceHintTextColor(MaterialTheme.colorScheme),
                )
                Text(
                    linkLabel,
                    (if (block != null) Modifier.lineBox(block.linkLine) else Modifier).clickable(role = Role.Button, onClick = onLink),
                    style = tealFinanceHintLinkStyle(MaterialTheme.typography, emphasizedLink),
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

/**
 * The discard changes dialog (size S): the cancel as a text button, the confirm as the primary button, and the texts as
 * parameters. The account form passes the texts of [DiscardDialog].
 */
@Composable
fun FormDiscardDialog(
    title: String,
    body: String,
    cancelLabel: String,
    confirmLabel: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    /** Widths of the two buttons; the frame of each form gives its own. */
    buttons: DialogButtonSize = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS,
) {
    DialogFrame(
        title = title,
        saving = false,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(cancelLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onCancel, buttons)
            DialogConfirmButton(confirmLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onConfirm, buttons)
        },
    ) {
        Text(body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme))
    }
}

/**
 * A labelled row of radio buttons ("類型 *" in the recurring rule frames). The [style] gives the layout of the frame that draws it and
 * how the group looks while it is disabled ([tealFinanceRadioGroupLook]). When [enabled] is false the group is drawn at
 * [disabledAlpha], [disabledTitle] is its spoken description, and a tap does nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> RadioOptions(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    disabledTitle: String? = null,
    disabledAlpha: Float = TEAL_FINANCE_DISABLED_ROW_ALPHA,
    style: RadioOptionsStyle = TEAL_FINANCE_RECORD_RADIO_STYLE,
) {
    // The group is dimmed once by the alpha of its look: the buttons keep their normal colours when disabled.
    val look = tealFinanceRadioGroupLook(MaterialTheme.colorScheme, style, enabled, disabledAlpha)
    val radioColors = RadioButtonDefaults.colors(
        disabledSelectedColor = look.disabledSelected,
        disabledUnselectedColor = look.disabledUnselected,
    )
    Column(
        Modifier.fillMaxWidth().alpha(look.groupAlpha),
        Arrangement.spacedBy(style.labelGap),
    ) {
        Text(
            label,
            style.labelLine?.let { Modifier.lineBox(it) } ?: Modifier,
            style = MaterialTheme.typography.labelLarge,
            color = look.labelColor,
        )
        // One row, as the frames draw it; with a large system font an option that has no room on the row goes to the next line.
        FlowRow(
            Modifier.fillMaxWidth().alpha(look.rowAlpha).disabledStateTitle(enabled, disabledTitle),
            horizontalArrangement = Arrangement.spacedBy(style.optionGap),
            verticalArrangement = Arrangement.spacedBy(RADIO_OPTION_LINE_GAP),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { (value, text) ->
                Row(
                    Modifier.selectable(selected = selected == value, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) }),
                    Arrangement.spacedBy(style.textGap),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected == value,
                        enabled = enabled,
                        onClick = null,
                        modifier = style.circle?.let { Modifier.size(it) } ?: Modifier,
                        colors = radioColors,
                    )
                    Text(
                        text,
                        style.textLine?.let { Modifier.lineBox(it) } ?: Modifier,
                        style = MaterialTheme.typography.bodyLarge,
                        color = look.optionColor,
                    )
                }
            }
        }
    }
}

/**
 * The one spinner of the app. It draws exactly the values of [tealFinanceSpinnerSpec] of [kind]: the box, the ring width, the
 * accent arc with flat ends, and the track (kinds with a track node) as a full ring in the border colour under the arc with
 * no gap to it. Every spinner of the app is drawn by this function; none keeps a Material default.
 */
/** The space between two lines of radio options when the options do not fit on one line. */
private val RADIO_OPTION_LINE_GAP = 8.dp

@Composable
fun TealFinanceSpinner(kind: SpinnerKind, modifier: Modifier = Modifier) {
    val spec = tealFinanceSpinnerSpec(MaterialTheme.colorScheme, kind)
    val ring = @Composable { ringModifier: Modifier ->
        CircularProgressIndicator(
            modifier = ringModifier.size(spec.box),
            color = spec.arc,
            strokeWidth = spec.ringWidth,
            trackColor = spec.track,
            strokeCap = spec.cap,
            gapSize = spec.gap,
        )
    }
    if (kind.container == kind.box) {
        ring(modifier)
    } else {
        // A ring smaller than its frame sits in the middle of the container of the frame (the pick fields of the card form).
        Box(modifier.size(kind.container), contentAlignment = Alignment.Center) { ring(Modifier) }
    }
}

/**
 * Covers its parent with a dimmed layer ([scrim]) and a spinner, with [label] under it when given; blocks all taps below.
 * [spinner] is the kind of spinner of the frame.
 */
@Composable
fun LoadingOverlay(
    label: String? = null,
    scrim: Color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
    spinner: SpinnerKind,
    labelStyle: TextStyle = MaterialTheme.typography.bodySmall,
) {
    Box(
        Modifier.fillMaxSize().background(scrim).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TealFinanceSpinner(spinner)
            label?.let { Text(it, style = labelStyle, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)) }
        }
    }
}

/**
 * The loading or saving layer of [style] ([savingLayerOf] gives it per screen or dialog): its colour at its alpha and its
 * spinner, in a white circle when the style has one (then without [label]). Blocks all taps below.
 */
@Composable
fun SavingLayer(style: SavingLayerStyle, label: String? = null, labelStyle: TextStyle = tealFinanceDialogSavingLabelStyle(MaterialTheme.typography)) {
    val scrim = tealFinanceDialogSavingScrim(MaterialTheme.colorScheme, style)
    if (style.circle) {
        BusyScrim(scrim, style.spinner)
    } else {
        LoadingOverlay(label, scrim = scrim, spinner = style.spinner, labelStyle = labelStyle)
    }
}

/**
 * The dialogs that are open and the snackbar of the app, held by [AppRoot]. While no dialog is open the page shows the
 * snackbar in [slot]; while a dialog is open the top dialog shows it at the same place on the screen ([DialogDim]).
 */
internal class DialogLayers(val snackbar: SnackbarHostState) {
    var open by mutableStateOf(OpenDialogs.NONE)
    /** The style of the snackbar of the page that is open. */
    var style by mutableStateOf(SnackbarStyle.STANDARD)
    /** The slot of the page snackbar on the screen, in pixels: its left and right edges and its bottom edge; null before the first layout. */
    var slot by mutableStateOf<Rect?>(null)
    private var lastKey = 0
    fun newKey(): Int = ++lastKey
}

/** The [DialogLayers] of the app; null outside [AppRoot], where a dialog dims the page with its own window and shows no snackbar. */
internal val LocalDialogLayers = staticCompositionLocalOf<DialogLayers?> { null }

/**
 * The dim behind the dialog that calls it, and the snackbar while it is the top dialog. Call it inside the content of a dialog.
 *
 * The page (status bar area, top bar `AccountingApp`, content, bottom bar) is in the window of the activity, and a dialog is
 * its own window above it, so only the dialog window can dim the whole screen: the top dialog window dims by 0.40 (window dim
 * behind it, [dialogWindowDimAmount]). That dim also covers the snackbar host of the page, so while a dialog is open the
 * top dialog shows the snackbar in a popup window, a sub-window of the dialog window and so above the dialog and its dim,
 * at the place of the page snackbar ([dialogSnackbarPosition]); the page host then shows nothing ([pageShowsSnackbar]).
 */
@Composable
internal fun DialogDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val layers = LocalDialogLayers.current
    val key = remember(layers) { layers?.newKey() ?: 0 }
    if (layers != null) {
        DisposableEffect(layers, key) {
            layers.open = layers.open.afterOpen(key)
            onDispose { layers.open = layers.open.afterClose(key) }
        }
    }
    val amount = dialogWindowDimAmount(layers?.open, key)
    if (window != null) {
        SideEffect {
            window.setDimAmount(amount)
            if (amount > 0f) window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }
    if (layers != null && dialogShowsSnackbar(layers.open, key)) DialogSnackbar(layers)
}

/** The snackbar host of the top dialog: a popup window at the place of the page snackbar ([DialogLayers.slot]). */
@Composable
private fun DialogSnackbar(layers: DialogLayers) {
    val slot = layers.slot ?: return
    // The origin of the dialog window on the screen: the screen position of this anchor less its position in the window.
    var windowOrigin by remember { mutableStateOf<IntOffset?>(null) }
    Box(
        Modifier.size(0.dp).onGloballyPositioned {
            val onScreen = it.positionOnScreen()
            val inWindow = it.positionInWindow()
            windowOrigin = IntOffset((onScreen.x - inWindow.x).roundToInt(), (onScreen.y - inWindow.y).roundToInt())
        },
    ) {
        val origin = windowOrigin ?: return@Box
        val position = remember(slot, origin) {
            object : PopupPositionProvider {
                override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                    val at = dialogSnackbarPosition(
                        slotLeftOnScreen = slot.left.roundToInt(),
                        slotBottomOnScreen = slot.bottom.roundToInt(),
                        windowLeftOnScreen = origin.x,
                        windowTopOnScreen = origin.y,
                        snackbarHeight = popupContentSize.height,
                    )
                    return IntOffset(at.x, at.y)
                }
            }
        }
        val width = with(LocalDensity.current) { slot.width.toDp() }
        Popup(popupPositionProvider = position) {
            Box(Modifier.width(width)) {
                SnackbarHost(layers.snackbar) { data -> TealFinanceSnackbar(data.visuals.message, layers.style) }
            }
        }
    }
}

/**
 * The snackbar of the app: the fill, text colour and radius of [style], no shadow, text 14 Regular with padding 16 / 14 and
 * a height of 48 for one line. [AppRoot] puts it 16 from the side edges.
 */
@Composable
fun TealFinanceSnackbar(message: String, style: SnackbarStyle) {
    val scheme = MaterialTheme.colorScheme
    val content = tealFinanceSnackbarContentColor(scheme, style)
    Surface(
        Modifier.fillMaxWidth(),
        shape = tealFinanceSnackbarShape(style),
        color = tealFinanceSnackbarContainerColor(scheme),
        contentColor = content,
        shadowElevation = TEAL_FINANCE_SNACKBAR_SHADOW,
    ) {
        Box(
            Modifier
                .heightIn(min = TEAL_FINANCE_SNACKBAR_MIN_HEIGHT)
                .padding(horizontal = TEAL_FINANCE_SNACKBAR_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_SNACKBAR_PADDING_VERTICAL),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = content)
        }
    }
}

/**
 * Size S dialog. While saving, a layer covers the whole dialog and shows only a spinner. [savingLayer] names the layer of
 * the frame ([savingLayerOf]: colour, alpha, spinner size, circle); without it the layer is the background colour at 0.6.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogFrame(
    title: String,
    saving: Boolean,
    /** Text under the spinner of the saving layer. */
    savingLabel: String? = null,
    savingLayer: LayerKind? = null,
    onDismiss: () -> Unit,
    /** The height of the dialog frame: the container is at least this high (0 keeps the height of its content). */
    minHeight: Dp = 0.dp,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The window lies in the whole screen, so the container is centred in it (frames 31:190, 24:714 ...); while the keyboard is open
    // the container moves up with it (`imePadding`), as the platform window did before.
    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = tealFinanceDialogProperties()) {
        DialogDim()
        Surface(
            Modifier.imePadding().padding(horizontal = 24.dp).widthIn(max = TEAL_FINANCE_DIALOG_MAX_WIDTH).fillMaxWidth().heightIn(min = minHeight),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box {
                Column(Modifier.padding(TEAL_FINANCE_DIALOG_PADDING), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_DIALOG_GAP)) {
                    Text(
                        title,
                        Modifier.lineBox(TEAL_FINANCE_DIALOG_TITLE_LINE),
                        style = tealFinanceOverlayTitleStyle(MaterialTheme.typography),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    content()
                    // The buttons are 40 high in the layout (frames 24:710, 24:712); the touch target is still 48. With a large
                    // system font a button that has no room on the row goes to the next line, so each label stays on one line.
                    DrawnControlSizes {
                        FlowRow(
                            Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_DIALOG_BUTTON_HEIGHT),
                            horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_DIALOG_BUTTON_GAP, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_DIALOG_BUTTON_GAP, Alignment.CenterVertically),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) { actions() }
                    }
                }
                if (saving) {
                    Box(Modifier.matchParentSize()) {
                        if (savingLayer != null) {
                            SavingLayer(savingLayerOf(savingLayer), savingLabel)
                        } else {
                            LoadingOverlay(savingLabel, spinner = SpinnerKind.K1)
                        }
                    }
                }
            }
        }
    }
}

/** The discard dialog of the account form (frame 24:1056): the container, title, body and buttons of every size S dialog. */
@Composable
fun DiscardDialog(onCancel: () -> Unit, onConfirm: () -> Unit) =
    FormDiscardDialog(
        title = "捨棄變更",
        body = "尚有未儲存的變更，是否確認離開？",
        cancelLabel = "取消",
        confirmLabel = "確認",
        onCancel = onCancel,
        onConfirm = onConfirm,
    )

/**
 * 取消 of a dialog. [look] decides the tap: it takes none while the write runs ([DialogButtonLook.BUSY]), and the [kind] of
 * the dialog gives the colours of that state ([busyButtonStyle]).
 */
@Composable
fun DialogCancelButton(
    label: String,
    look: DialogButtonLook,
    kind: DialogKind,
    onClick: () -> Unit,
    size: DialogButtonSize = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS,
    /** False draws the Material disabled look and takes no tap (the category and budget dialogs switch 取消 off while they save). */
    enabled: Boolean = true,
) {
    val colors = tealFinanceDialogButtonColors(MaterialTheme.colorScheme, look.drawnBusy, busyButtonStyle(kind))
    PressLayer(look) {
        TextButton(
            enabled = enabled,
            onClick = { if (look.takesTap) onClick() },
            // 52 wide in the account dialogs (frame 24:710), 60 in the recurring rule dialogs (frame 40:697); the Material default minimum width is 58.
            modifier = Modifier.alpha(colors.alpha).widthIn(min = size.cancelMinWidth),
            colors = ButtonDefaults.textButtonColors(containerColor = colors.cancelContainer, contentColor = colors.cancelContent),
            contentPadding = size.cancelContentPadding,
        ) { Text(label) }
    }
}

/** 確認 of a dialog; see [DialogCancelButton]. */
@Composable
fun DialogConfirmButton(
    label: String,
    look: DialogButtonLook,
    kind: DialogKind,
    onClick: () -> Unit,
    size: DialogButtonSize = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS,
) {
    val colors = tealFinanceDialogButtonColors(MaterialTheme.colorScheme, look.drawnBusy, busyButtonStyle(kind))
    PressLayer(look) {
        Button(
            onClick = { if (look.takesTap) onClick() },
            modifier = Modifier.alpha(colors.alpha).widthIn(min = size.confirmMinWidth),
            colors = ButtonDefaults.buttonColors(containerColor = colors.confirmContainer, contentColor = colors.confirmContent),
            contentPadding = size.confirmContentPadding,
        ) { Text(label) }
    }
}

/**
 * Draws [content] with the press layer (ripple) of its buttons only when [look] shows it ([DialogButtonLook.showsPressLayer]):
 * while the write runs the ripple of the tap that started it is removed, so the fill is the fill of the busy look only.
 */
@Composable
private fun PressLayer(look: DialogButtonLook, content: @Composable () -> Unit) {
    if (look.showsPressLayer) content() else CompositionLocalProvider(LocalRippleConfiguration provides null, content = content)
}

/** The text colour and the outline colour of an outline tag. */
internal data class OutlineTagColors(val text: Color, val outline: Color)

/** `啟用中` is drawn in the success colour with a success outline; any other state is muted with the quiet outline. */
internal fun statusTagColors(enabled: Boolean, scheme: ColorScheme, extra: TealFinanceExtraColors): OutlineTagColors =
    if (enabled) OutlineTagColors(extra.success, extra.success)
    else OutlineTagColors(tealFinanceSecondaryTextColor(scheme), scheme.outlineVariant)

/**
 * The state tag of a card: `啟用中` in the success colour, any other state in the muted colour, 1dp outline, 54 x 20 for a label of
 * three characters (frame 90:49). It is an [OutlineTag], so a tag of the month list and a state tag have one size.
 */
@Composable
fun StatusTag(text: String, enabled: Boolean, modifier: Modifier = Modifier) {
    OutlineTag(text, statusTagColors(enabled, MaterialTheme.colorScheme, MaterialTheme.extraColors), modifier)
}

/** The colour of a tag role: expense danger, income success, transfer accent, item count muted (frame 102:2). */
internal fun tagColor(role: TagRole, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (role) {
    TagRole.Danger -> scheme.error
    TagRole.Success -> extra.success
    TagRole.Accent -> scheme.primary
    TagRole.Muted -> tealFinanceSecondaryTextColor(scheme)
    TagRole.Warning -> extra.warning
}

/** A tag of the month list: the text and the outline have the colour of its kind (frames 102:2, 102:186). */
internal fun monthTagColors(kind: MonthTagKind, scheme: ColorScheme, extra: TealFinanceExtraColors): OutlineTagColors =
    tagColor(kind.role, scheme, extra).let { OutlineTagColors(text = it, outline = it) }

/** The text of an outline tag: 12 medium (frames 102:2, 102:186). */
internal fun tealFinanceOutlineTagTextStyle(typography: Typography): TextStyle = typography.labelMedium

/**
 * A tag with a 1dp outline and 12 medium text (frames 102:2, 102:186, 29:23): at least 20 high, 9 from the outer edge to the text on
 * each side ([TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL]). The month list shows the type (支出, 收入, 轉帳) and the item count
 * (明細 2) with it; the category and store cards show their state.
 */
@Composable
internal fun OutlineTag(text: String, colors: OutlineTagColors, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = TEAL_FINANCE_OUTLINE_TAG_MIN_HEIGHT)
            .border(TEAL_FINANCE_OUTLINE_TAG_BORDER, colors.outline, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = tealFinanceOutlineTagTextStyle(MaterialTheme.typography), color = colors.text, maxLines = 1, softWrap = false)
    }
}

/**
 * The tag 已封存 after the name of an archived account or card: a 1 dp outline, the muted text 12 Regular. [verticalPadding] is the space
 * above and below the text line: 54 x 24 on the account card (frame 24:172), 54 x 22 on the card page and the card row (frame node 198:247).
 */
@Composable
internal fun ArchivedTag(text: String, verticalPadding: Dp = TEAL_FINANCE_TAG_PADDING_VERTICAL) {
    Text(
        text,
        Modifier
            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = TEAL_FINANCE_TAG_PADDING_HORIZONTAL, vertical = verticalPadding)
            .lineBox(TEAL_FINANCE_TAG_LINE),
        style = MaterialTheme.typography.bodySmall,
        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
}

/**
 * A card that holds a loading indicator or a message in place of a list. [verticalPadding] is the space above and below the
 * content (the border included); each list frame gives its own.
 */
@Composable
fun TableMessageCard(
    verticalPadding: Dp = TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** The tooltip of the `arrow_back` button of a page title row (the specification: 提示（Tooltip）為「返回」). */
const val PAGE_BACK_TOOLTIP = "返回"

/** The content description of the `arrow_back` button; it is the same text as [PAGE_BACK_TOOLTIP]. */
const val PAGE_BACK_DESCRIPTION = PAGE_BACK_TOOLTIP

/**
 * Shows the plain tooltip [text] below [content] while the user presses and holds it. The release of that hold does nothing more.
 * The tooltip is shown by the long press itself, so the built-in tooltip gesture is off. [content] draws the anchor and puts the
 * `trigger` modifier on the element that takes the press. With an [onClick], a tap on that element runs it and a long press shows
 * the tooltip instead of the tap (`combinedClickable`); without one, the element only takes the long press.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun TooltipOnLongPress(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable (trigger: Modifier) -> Unit,
) {
    val tooltipState = rememberTooltipState()
    val scope = rememberCoroutineScope()
    val show: () -> Unit = { scope.launch { tooltipState.show() } }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(text) } },
        state = tooltipState,
        modifier = modifier,
        enableUserInput = false,
    ) {
        content(
            if (onClick != null) {
                Modifier.combinedClickable(onClick = onClick, onLongClick = show)
            } else {
                Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { show() }) }
            },
        )
    }
}

/**
 * The `arrow_back` button of a page title row. A tap goes back. A press-and-hold shows the plain tooltip
 * [PAGE_BACK_TOOLTIP] and the release of that hold does not go back ([TooltipOnLongPress]).
 */
@Composable
private fun PageBackButton(onBack: () -> Unit) {
    TooltipOnLongPress(PAGE_BACK_TOOLTIP, onClick = onBack) { trigger ->
        Icon(TealFinanceIcons.ArrowBack, contentDescription = PAGE_BACK_DESCRIPTION, modifier = Modifier.size(24.dp).then(trigger))
    }
}

/**
 * Top app bar of a page: the title on the surface color, with `arrow_back` in front when [onBack] is given and [trailing]
 * after the title. [endContent] sits at the end of the bar (the 週期紀錄 button of the home page).
 *
 * The bar is one row of [TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT], as the frames draw it. With a large system font the title stays
 * whole on its line, and [trailing] or [endContent] go to a second line when the row has no room for them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    endContent: (@Composable () -> Unit)? = null,
    /** True cuts a title that is too long for the bar with an ellipsis (the name of a points account, 帳戶管理-點數帳戶 標題). */
    ellipsizeTitle: Boolean = false,
    /** The space after the last part of the bar: 16 on every page, 8 on the card page whose icon buttons have their own 8 (frame 198:30). */
    endPadding: Dp = 16.dp,
    /**
     * Parts at the end of the bar, 8 apart, that wrap one by one: they stand at the end of the line of the title, and a part that has no
     * room there goes to the next line (the home page: 週期紀錄 with 商店, then 對帳, frame 244:5). Each is a part of the bar of its own,
     * unlike [endContent], which is one part that moves as a whole.
     */
    endItems: List<@Composable () -> Unit> = emptyList(),
) {
    val grouped = endItems.isNotEmpty()
    FlowRow(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).heightIn(min = TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT).padding(start = 16.dp, end = endPadding),
        horizontalArrangement = when {
            grouped -> Arrangement.spacedBy(PAGE_TOP_BAR_ITEM_GAP)
            endContent != null -> Arrangement.SpaceBetween
            else -> Arrangement.spacedBy(16.dp)
        },
        verticalArrangement = Arrangement.spacedBy(PAGE_TOP_BAR_LINE_GAP, Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // The back button and the title stay together on the first line, which is as high as the bar of the frames.
        Row(Modifier.heightIn(min = TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (onBack != null) PageBackButton(onBack)
            if (ellipsizeTitle) {
                Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
        }
        trailing?.invoke()
        endContent?.invoke()
        // A part with no width of its own that takes what the line has left, so the buttons stand at the end of the line of the title.
        if (grouped) Spacer(Modifier.weight(1f))
        endItems.forEach { it() }
    }
}

/** The space between the two lines of a page top bar whose parts do not fit on one line. */
private val PAGE_TOP_BAR_LINE_GAP = 4.dp

/** The space between two [endItems] of a page top bar (frame node 244:5). */
private val PAGE_TOP_BAR_ITEM_GAP = 8.dp

/** Dimmed layer over a page while a write runs, with a [spinner] in a white circle. Blocks all taps below. */
@Composable
fun BusyScrim(scrim: Color = tealFinanceScrimColor(MaterialTheme.colorScheme), spinner: SpinnerKind = TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER) {
    Box(
        Modifier.fillMaxSize().background(scrim).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) { TealFinanceSpinner(spinner) }
    }
}

/**
 * The loading area of an edit form (payment form, card form): under the top bar, no button row, a [BusyScrim] without a dim
 * layer. Takes the space left in the column.
 */
@Composable
internal fun ColumnScope.FormLoadingArea() {
    Box(Modifier.weight(1f).fillMaxWidth()) { BusyScrim(Color.Transparent, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER) }
}

/**
 * The name row of an account card: the name on one line (cut with an ellipsis), then the warning mark when [warningHint]
 * is set (its text is the description of the mark), then [trailing] (for example a tag). Used by the home page and the
 * account list, so the two cards draw the name the same way. Without [nameColor] the name takes the content color.
 */
@Composable
fun AccountNameRow(
    name: String,
    warningHint: String?,
    modifier: Modifier = Modifier,
    nameColor: Color = Color.Unspecified,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall,
            color = nameColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        warningHint?.let { hint ->
            Icon(
                TealFinanceIcons.Warning,
                contentDescription = hint,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.extraColors.warning,
            )
        }
        trailing()
    }
}

/**
 * Tells the app root whether a dialog of this page is open, so that a catch-up does not reload the page behind it
 * ([com.accountingapp.presentation.CatchUpReloadHold]). A page that leaves the screen reports its dialog as closed.
 */
@Composable
fun ReportDialogOpen(open: Boolean, onChange: (Boolean) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(open) { latest(open) }
    DisposableEffect(Unit) { onDispose { latest(false) } }
}

/** The icon button of a row action (edit, disable, enable), shared by the category and the store lists. */
@Composable
fun ActionIcon(drawable: Int, description: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, Modifier.size(TEAL_FINANCE_CATEGORY_ACTION_SIZE)) {
        Icon(painterResource(drawable), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/**
 * A pick field with a bottom sheet (shared by the card form and the payment form): a tap opens [sheet], which gets the function that closes it. The field is dimmed to 0.5 and takes no
 * tap while [enabled] is false (frames 202:222, 202:320); [trailing] draws the loading ring or the arrow.
 */
@Composable
internal fun PickSheetField(
    label: String,
    placeholder: String,
    value: String,
    enabled: Boolean,
    error: String?,
    trailing: PickTrailing,
    sheet: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PressField(
        value = value,
        label = label,
        placeholder = placeholder,
        error = error,
        enabled = enabled,
        onClick = { open = true },
        trailing = {
            when (trailing) {
                PickTrailing.Spinner -> TealFinanceSpinner(TEAL_FINANCE_CARD_FORM_PICK_SPINNER)
                PickTrailing.Arrow -> Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp), tint = tealFinanceFieldIconColor(MaterialTheme.colorScheme))
            }
        },
        kind = FieldKind.Plain,
    )
    if (open && enabled) sheet { open = false }
}

/**
 * The error box above a form after a failed read of the options (frame 202:277; the card form and the payment form draw it): the box of [MessageBanner] with the paddings of node
 * 202:283, and 重試 in the accent colour at the end as a text with 12 at each side (node 202:285, no button of 40).
 */
@Composable
internal fun OptionsReadErrorBox(text: String, retryLabel: String, onRetry: () -> Unit) {
    MessageBannerBox(
        text,
        PaddingValues(
            start = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_START,
            end = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_END,
            top = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL,
            bottom = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL,
        ),
    ) {
        Text(
            retryLabel,
            Modifier.clickable(role = Role.Button, onClick = onRetry).padding(horizontal = TEAL_FINANCE_CARD_FORM_RETRY_PADDING),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** The minimum balance dialog (size S): one boxed line per account, with the balance after the save in the warning colour. */
@Composable
internal fun MinimumBalanceDialog(dialog: MinimumDialogView, onBack: () -> Unit, onConfirm: () -> Unit) {
    val warning = MaterialTheme.extraColors.warning
    DialogFrame(
        title = dialog.title,
        saving = false,
        onDismiss = onBack,
        actions = {
            // Four characters: 88 x 40 (frames 36:713, 36:715, 58:75, 58:77), the label 56 and 16 on each side. No write runs, so the
            // buttons keep their normal colours.
            DialogCancelButton(dialog.backLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onBack, TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS)
            DialogConfirmButton(dialog.confirmLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onConfirm, TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS)
        },
    ) {
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP)) {
            dialog.lines.forEach { line ->
                WarningLineBox(
                    buildAnnotatedString {
                        append(line.accountName + "：")
                        withStyle(SpanStyle(color = warning)) { append(line.balanceText) }
                        append("，" + line.minimumText)
                    },
                )
            }
        }
    }
}

/**
 * One boxed line of a size S dialog (the minimum balance dialog and the reminder for a reconciled month on the record form): the warning icon at
 * the top left and the [text] after it, in a box with the warning border and the warning colour at 0.12 as its fill (frames 36:700, 230:962).
 */
@Composable
private fun WarningLineBox(text: AnnotatedString) {
    val warning = MaterialTheme.extraColors.warning
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(tealFinanceMinimumBalanceEntryFill(warning))
            .border(1.dp, warning, MaterialTheme.shapes.small)
            // A box is as high as its icon allows (50) and 68 with two text lines (frames 36:700, 58:68).
            .heightIn(min = tealFinanceMinimumBalanceEntryHeight(textLines = 1))
            .padding(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING), // 13: the border and 12 (frame 36:700)
        Arrangement.spacedBy(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP),
        Alignment.Top,
    ) {
        Icon(TealFinanceIcons.Warning, contentDescription = null, Modifier.size(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON), tint = warning)
        Text(text, style = tealFinanceMinimumBalanceEntryTextStyle(MaterialTheme.typography), color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The look of the reminder for a reconciled month. The record form draws one box with the warning icon for each object and the buttons 60 and 88
 * wide (frames 230:872, 230:973); the payment form draws the objects as plain lines and the default buttons 52 and 104 wide (frames 204:84, 204:252).
 */
internal enum class ReconciledReminderStyle(val boxed: Boolean, val buttons: DialogButtonSize) {
    RECORD_FORM(boxed = true, buttons = TEAL_FINANCE_RECORD_REMINDER_DIALOG_BUTTONS),
    PAYMENT_FORM(boxed = false, buttons = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS),
}

/**
 * The reminder for a reconciled month (size S): the title, the sentence of a save or of a delete, one line `名稱：yyyy/MM` for each object, and
 * 返回 with 仍要儲存 or 仍要刪除. No write runs while it shows, so the buttons keep their normal colours. The delete dialog under it keeps its own mask.
 */
@Composable
internal fun ReconciledReminderDialog(dialog: ReconciledDialogView, style: ReconciledReminderStyle, onBack: () -> Unit, onConfirm: () -> Unit) {
    DialogFrame(
        title = dialog.title,
        saving = false,
        onDismiss = onBack,
        actions = {
            DialogCancelButton(dialog.backLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onBack, style.buttons)
            DialogConfirmButton(dialog.confirmLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onConfirm, style.buttons)
        },
    ) {
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        if (style.boxed) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP)) {
                dialog.lines.forEach { line -> WarningLineBox(AnnotatedString(line.text)) }
            }
        } else {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_RECONCILED_LIST_GAP)) {
                dialog.lines.forEach { line ->
                    Text(line.text, style = tealFinanceReconciledListTextStyle(MaterialTheme.typography), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/**
 * The delete dialog (size S), shared by the record form and the payment form. While deleting, the mask covers it and both buttons are off;
 * a failure shows under the sentence when [showsError] is true (the payment form shows it as the page message instead, frame 204:309).
 */
@Composable
internal fun DeleteConfirmDialog(dialog: DeleteDialogView, onCancel: () -> Unit, onConfirm: () -> Unit, showsError: Boolean = true) {
    val look = dialogButtonLook(dialog.deleting)
    DialogFrame(
        title = dialog.title,
        saving = dialog.deleting,
        savingLayer = LayerKind.DeleteRecordDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(dialog.cancelLabel, look, DialogKind.DeleteRecord, onCancel, TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS)
            DialogConfirmButton(dialog.confirmLabel, look, DialogKind.DeleteRecord, onConfirm, TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS)
        },
    ) {
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        if (showsError) dialog.error?.let { MessageBanner(it) }
    }
}
