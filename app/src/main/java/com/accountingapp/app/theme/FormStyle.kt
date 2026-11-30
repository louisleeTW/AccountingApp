package com.accountingapp.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.presentation.DIALOG_DIM_AMOUNT
import com.accountingapp.presentation.SNACKBAR_SIDE_MARGIN_DP
import com.accountingapp.presentation.SnackbarStyle

// Drawing values of the form and dialog frames of stage 2. Where two frames give two values for the same widget, each
// value is a constant here and the screen of that frame passes its own.

/** Calendar icon of a date field and arrow of a pick field: the `muted` color of the theme (frames 24:902, 36:42). */
fun tealFinanceFieldIconColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

/** Dim amount of the page behind every dialog (frame nodes 24:1098, 49:2046, 19:469): the value of `:shared`. */
const val TEAL_FINANCE_DIALOG_DIM_AMOUNT = DIALOG_DIM_AMOUNT

/**
 * Alpha of the black layers that the frames draw at 0.40: the dim behind a dialog ([DIALOG_DIM_AMOUNT], `:shared`), the
 * account form saving mask (24:1051), the bottom sheet scrim (36:627), the account list loading layer (24:497), the record
 * delete dialog layer (59:73). This is the one declaration of the value in the theme.
 */
const val TEAL_FINANCE_OVERLAY_SCRIM_ALPHA = TEAL_FINANCE_DIALOG_DIM_AMOUNT

/** Alpha of the black saving mask of the account form (frame `stage-2 編輯帳戶 儲存中`, layer 遮罩 24:1051): the one 0.40 of [DIALOG_DIM_AMOUNT]. */
const val TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA = TEAL_FINANCE_OVERLAY_SCRIM_ALPHA

/** Saving mask of the account form: the theme scrim color (black) at [TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA]. */
fun tealFinanceAccountFormScrimColor(scheme: ColorScheme): Color = tealFinanceScrimColor(scheme, TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA)

/** Opacity of the disabled type row of the account edit form and the recurring rule form (frame nodes 24:980, 40:1496). */
const val TEAL_FINANCE_DISABLED_ROW_ALPHA = 0.5f

/** Opacity of the disabled type row of the record edit form (frame nodes 36:725, 36:792). */
const val TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA = 0.6f

/**
 * Label of an outlined button (取消 of a form, 不設限, 重試, and 刪除 with [danger]): the accent colour, as every frame draws
 * it (for example 19:377 不設限 and 49:1555 重試, text #00796b). The default of Material 3 1.4.0 is `onSurfaceVariant`
 * (`OutlinedButtonTokens.LabelTextColor`), the muted colour, so every outlined button passes this colour.
 */
fun tealFinanceOutlinedButtonLabelColor(scheme: ColorScheme, danger: Boolean = false): Color = if (danger) scheme.error else scheme.primary

/** Circle, dot and label of a disabled type radio of the account edit form: the `muted` color (frame nodes 24:982 to 24:984). */
fun tealFinanceDisabledRadioColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

/**
 * How a group of radio options looks: the opacity of the whole group and of the option row, the colour of the label and of the option
 * text ([Color.Unspecified] keeps the colour of the surrounding content), and the colours of the circle while it is disabled.
 */
class RadioGroupLook(
    val groupAlpha: Float,
    val rowAlpha: Float,
    val labelColor: Color,
    val optionColor: Color,
    val disabledSelected: Color,
    val disabledUnselected: Color,
)

/**
 * The look of a radio group of [style] ([RadioOptionsStyle.disabledLook]): while it is disabled the whole group is dimmed to
 * [disabledAlpha] with its normal colours, or only the option row is dimmed and the label, circle, dot and texts are muted.
 */
fun tealFinanceRadioGroupLook(scheme: ColorScheme, style: RadioOptionsStyle, enabled: Boolean, disabledAlpha: Float): RadioGroupLook =
    when (style.disabledLook) {
        RadioDisabledLook.GROUP_DIMMED -> RadioGroupLook(
            groupAlpha = if (enabled) 1f else disabledAlpha,
            rowAlpha = 1f,
            labelColor = Color.Unspecified,
            optionColor = Color.Unspecified,
            disabledSelected = scheme.primary,
            disabledUnselected = scheme.onSurfaceVariant,
        )
        RadioDisabledLook.MUTED_ROW -> RadioGroupLook(
            groupAlpha = 1f,
            rowAlpha = if (enabled) 1f else disabledAlpha,
            labelColor = if (enabled) scheme.onSurface else tealFinanceSecondaryTextColor(scheme),
            optionColor = if (enabled) scheme.onSurface else tealFinanceDisabledRadioColor(scheme),
            disabledSelected = tealFinanceDisabledRadioColor(scheme),
            disabledUnselected = tealFinanceDisabledRadioColor(scheme),
        )
    }

/** The two looks of a disabled 儲存 button: [STANDARD] (frame nodes 24:865, 36:61, 19:592, 54:457) and [MUTED] (frame nodes 40:1672, 49:1483). */
enum class DisabledSaveStyle { STANDARD, MUTED }

class DisabledSaveColors(val container: Color, val content: Color)

/**
 * Colors of a disabled 儲存 button. [DisabledSaveStyle.STANDARD]: the text color at 0.12 with the text at 0.38.
 * [DisabledSaveStyle.MUTED] (the recurring rule forms): the border color as fill with solid `muted` text.
 */
fun tealFinanceDisabledSaveColors(scheme: ColorScheme, style: DisabledSaveStyle): DisabledSaveColors = when (style) {
    DisabledSaveStyle.STANDARD -> DisabledSaveColors(scheme.onSurface.copy(alpha = 0.12f), scheme.onSurface.copy(alpha = 0.38f))
    DisabledSaveStyle.MUTED -> DisabledSaveColors(scheme.outlineVariant, scheme.onSurfaceVariant)
}

/**
 * A layer of the surface color at [alpha] with a [spinner] that covers a dialog while its write runs, or a list area while
 * it loads. With [black] the layer is the theme scrim (black) in place of the surface colour, and with [circle] the spinner
 * sits in a white circle (the layers that the frames draw at black 0.40).
 */
class SavingLayerStyle(val alpha: Float, val spinner: SpinnerKind, val black: Boolean = false, val circle: Boolean = false) {
    val spinnerSize: Dp get() = spinner.box
}

/** Saving layer of the set budget dialog (frame node 19:702). */
val TealFinanceBudgetDialogSavingLayer = SavingLayerStyle(alpha = 0.94f, spinner = SpinnerKind.K2)

/** Saving layer of the add and rename category dialogs (frame nodes 31:577, 31:1504). */
val TealFinanceCategoryDialogSavingLayer = SavingLayerStyle(alpha = 0.96f, spinner = SpinnerKind.K1)

/** Saving layer of the cancel reconciliation dialog: the surface colour with no see-through, spinner and the text 處理中 (frame node 264:71). */
val TealFinanceReconciliationDialogSavingLayer = SavingLayerStyle(alpha = 1f, spinner = SpinnerKind.K1)

/** Saving layer of the archive dialog of the account list (frame node 24:822). */
val TealFinanceArchiveDialogSavingLayer = SavingLayerStyle(alpha = 0.92f, spinner = SpinnerKind.K1)

/** Saving layer of the disable dialog of the category list (frame node 32:710). */
val TealFinanceDisableDialogSavingLayer = SavingLayerStyle(alpha = 0.96f, spinner = SpinnerKind.K1)

/** Saving layer of the delete dialog of the recurring rule list (frame node 49:883). */
val TealFinanceRecurringDeleteDialogSavingLayer = SavingLayerStyle(alpha = 0.70f, spinner = SpinnerKind.K4)

/** Loading layer over the list area of the category list (frame node 64:150). */
val TealFinanceCategoryListLoadingLayer = SavingLayerStyle(alpha = 0.96f, spinner = SpinnerKind.K1)

/** Loading layer over the list of the recurring rule list (frame node 49:765). */
val TealFinanceRecurringListLoadingLayer = SavingLayerStyle(alpha = 0.70f, spinner = SpinnerKind.K4)

/** Loading layer over the account list (frame node 24:497): black at 0.40 with a spinner in a white circle. */
val TealFinanceAccountListLoadingLayer = SavingLayerStyle(
    alpha = TEAL_FINANCE_OVERLAY_SCRIM_ALPHA, spinner = TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER, black = true, circle = true,
)

/** Saving layer of the recurring rule form (frame node 49:1841). */
val TealFinanceRecurringFormSavingLayer = SavingLayerStyle(alpha = 0.70f, spinner = SpinnerKind.K4)

/** Saving layer of the delete record dialog (frame nodes 59:73 to 59:75): black at 0.40 with a spinner in a white circle. `DeleteConfirmDialog` uses it for the record form and the payment form. */
val TealFinanceDeleteRecordDialogSavingLayer = SavingLayerStyle(
    alpha = TEAL_FINANCE_OVERLAY_SCRIM_ALPHA, spinner = TEAL_FINANCE_RECORD_DELETE_DIALOG_SPINNER, black = true, circle = true,
)

/** The screens and dialogs that draw a loading or saving layer over their content. */
enum class LayerKind {
    AccountList,
    CategoryList,
    RecurringList,
    RecurringFormSaving,
    ArchiveDialog,
    DisableDialog,
    RecurringDeleteDialog,
    DeleteRecordDialog,
    BudgetDialog,
    CategoryDialog,
    ReconciliationDialog,
}

/** The layer of [kind]: the alpha, the spinner kind and the circle of its frame. */
fun savingLayerOf(kind: LayerKind): SavingLayerStyle = when (kind) {
    LayerKind.AccountList -> TealFinanceAccountListLoadingLayer
    LayerKind.CategoryList -> TealFinanceCategoryListLoadingLayer
    LayerKind.RecurringList -> TealFinanceRecurringListLoadingLayer
    LayerKind.RecurringFormSaving -> TealFinanceRecurringFormSavingLayer
    LayerKind.ArchiveDialog -> TealFinanceArchiveDialogSavingLayer
    LayerKind.DisableDialog -> TealFinanceDisableDialogSavingLayer
    LayerKind.RecurringDeleteDialog -> TealFinanceRecurringDeleteDialogSavingLayer
    LayerKind.DeleteRecordDialog -> TealFinanceDeleteRecordDialogSavingLayer
    LayerKind.BudgetDialog -> TealFinanceBudgetDialogSavingLayer
    LayerKind.CategoryDialog -> TealFinanceCategoryDialogSavingLayer
    LayerKind.ReconciliationDialog -> TealFinanceReconciliationDialogSavingLayer
}

/** The colour of a layer: the theme scrim (black) at its alpha with [SavingLayerStyle.black], else the surface colour at its alpha. */
fun tealFinanceDialogSavingScrim(scheme: ColorScheme, style: SavingLayerStyle): Color =
    if (style.black) tealFinanceScrimColor(scheme, style.alpha) else scheme.surface.copy(alpha = style.alpha)


/** The theme scrim color (black) at [TEAL_FINANCE_OVERLAY_SCRIM_ALPHA]; the same in both themes. */
fun tealFinanceOverlayScrimColor(scheme: ColorScheme): Color = tealFinanceScrimColor(scheme, TEAL_FINANCE_OVERLAY_SCRIM_ALPHA)

/** Text 儲存中 of the saving layer of the budget dialog: 14sp (frame node 19:706). */
fun tealFinanceDialogSavingLabelStyle(typography: Typography): TextStyle = typography.bodyMedium

/**
 * Link under the hint of an empty pick field (前往新增帳戶, 前往新增分類). The record form draws it 14sp Medium
 * ([emphasized], frame nodes 36:355, 36:426); the recurring rule form draws it 12sp Regular (frame node 49:1625).
 */
fun tealFinanceHintLinkStyle(typography: Typography, emphasized: Boolean): TextStyle =
    if (emphasized) typography.labelLarge else typography.bodySmall

/**
 * Label of a field: danger with an error, else the accent color while the field has focus when [accentWhenFocused]
 * (the dialog frames 31:184, 19:475), else `muted`.
 */
fun tealFinanceFieldLabelColor(scheme: ColorScheme, hasError: Boolean, focused: Boolean, accentWhenFocused: Boolean): Color = when {
    hasError -> scheme.error
    focused && accentWhenFocused -> scheme.primary
    else -> tealFinanceSecondaryTextColor(scheme)
}

// Bottom sheets (frame `stage-2 新增紀錄 選擇帳戶 底部 Sheet` 36:566, QA round 4).

/** Scrim of every bottom sheet (layer 36:627): black at [TEAL_FINANCE_OVERLAY_SCRIM_ALPHA]. */
fun tealFinanceSheetScrimColor(scheme: ColorScheme): Color = tealFinanceOverlayScrimColor(scheme)

/** Drag handle of a bottom sheet: the `border` color of the theme (node 36:630). */
fun tealFinanceSheetHandleColor(scheme: ColorScheme): Color = scheme.outlineVariant

/** Top corners of a bottom sheet: radius 28, bottom corners 0 (node 36:628). */
val TealFinanceSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 0.dp, bottomStart = 0.dp)

/** Drag handle bar: 32 x 4, radius 2, top 16 below the sheet top (node 36:630). */
val TEAL_FINANCE_SHEET_HANDLE_WIDTH: Dp = 32.dp
val TEAL_FINANCE_SHEET_HANDLE_HEIGHT: Dp = 4.dp
val TEAL_FINANCE_SHEET_HANDLE_TOP: Dp = 16.dp
val TEAL_FINANCE_SHEET_HANDLE_RADIUS: Dp = 2.dp

/** Top of the sheet title below the sheet top (node 36:631); the gap under the handle bar is what is left of it. */
val TEAL_FINANCE_SHEET_TITLE_TOP: Dp = 32.dp
val TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE: Dp =
    TEAL_FINANCE_SHEET_TITLE_TOP - TEAL_FINANCE_SHEET_HANDLE_TOP - TEAL_FINANCE_SHEET_HANDLE_HEIGHT

/** Height of an option row of a bottom sheet (nodes 36:632, 36:634, 36:638). */
val TEAL_FINANCE_SHEET_OPTION_HEIGHT: Dp = 56.dp

/** Gap between two option rows of a bottom sheet: 8, so the pitch is 64 (nodes 36:632, 36:634, 36:638). */
val TEAL_FINANCE_SHEET_OPTION_GAP: Dp = 8.dp

fun tealFinanceSheetOptionPitch(): Dp = TEAL_FINANCE_SHEET_OPTION_HEIGHT + TEAL_FINANCE_SHEET_OPTION_GAP

/** Text of an option row: 16 Regular, and 16 Medium for the selected option (node 36:635). */
fun tealFinanceSheetOptionTextStyle(typography: Typography, selected: Boolean): TextStyle =
    if (selected) typography.bodyLarge.copy(fontWeight = FontWeight.Medium) else typography.bodyLarge

/** Title of every dialog (24:715, 36:710, 32:531, 19:471, 31:191 ...) and of the bottom sheet (36:631): 20 Medium. */
fun tealFinanceOverlayTitleStyle(typography: Typography): TextStyle =
    typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium, lineHeight = 30.sp)

// Buttons of a dialog while its write runs (QA round 4).

/** The look of 取消 and 確認 of a dialog while its write runs: each dialog frame draws its own. */
enum class BusyDialogButtonStyle {
    /** Archive dialog (24:814, 24:816): fill text color at 0.12, label at 0.38, on both buttons. */
    DISABLED_FILL,

    /** Delete record dialog (59:69, 59:71): the normal colours at opacity 0.4. */
    DIMMED,

    /** Delete recurring rule dialog (49:879, 49:881): `muted` labels, 確認 filled with the border color. */
    MUTED,

    /** Disable dialog (32:703, 32:705): the normal colours. */
    NORMAL,
}

/** The dialogs with the buttons 取消 and 確認 of [DialogCancelButton] and [DialogConfirmButton]. [DeleteRecord] is the look of `DeleteConfirmDialog`, which the record form and the payment form share. */
enum class DialogKind { ArchiveAccount, DeleteRecord, DeleteRecurringRule, DisableCategory, DiscardChanges, InputDialog }

/** The look of the buttons of [kind] while its write runs; the discard dialog runs no write, so it keeps the normal colours. */
fun busyButtonStyle(kind: DialogKind): BusyDialogButtonStyle = when (kind) {
    DialogKind.ArchiveAccount -> BusyDialogButtonStyle.DISABLED_FILL
    DialogKind.DeleteRecord -> BusyDialogButtonStyle.DIMMED
    DialogKind.DeleteRecurringRule -> BusyDialogButtonStyle.MUTED
    DialogKind.DisableCategory -> BusyDialogButtonStyle.NORMAL
    DialogKind.DiscardChanges -> BusyDialogButtonStyle.NORMAL
    // The dialogs with an input (add and rename category, set budget): the dialog switches 取消 off while it saves, and 儲存 keeps its normal colours.
    DialogKind.InputDialog -> BusyDialogButtonStyle.NORMAL
}

class DialogButtonColors(
    val cancelContainer: Color,
    val cancelContent: Color,
    val confirmContainer: Color,
    val confirmContent: Color,
    /** Opacity of each button. */
    val alpha: Float,
)

/** Colours of the two dialog buttons: the normal ones when [busy] is false, else those of [style]. */
fun tealFinanceDialogButtonColors(scheme: ColorScheme, busy: Boolean, style: BusyDialogButtonStyle): DialogButtonColors {
    val normal = DialogButtonColors(Color.Transparent, scheme.primary, scheme.primary, scheme.onPrimary, 1f)
    if (!busy) return normal
    return when (style) {
        BusyDialogButtonStyle.DISABLED_FILL -> DialogButtonColors(
            scheme.onSurface.copy(alpha = 0.12f), scheme.onSurface.copy(alpha = 0.38f),
            scheme.onSurface.copy(alpha = 0.12f), scheme.onSurface.copy(alpha = 0.38f), 1f,
        )
        BusyDialogButtonStyle.DIMMED -> DialogButtonColors(normal.cancelContainer, normal.cancelContent, normal.confirmContainer, normal.confirmContent, 0.4f)
        BusyDialogButtonStyle.MUTED -> DialogButtonColors(
            Color.Transparent, scheme.onSurfaceVariant, scheme.outlineVariant, scheme.onSurfaceVariant, 1f,
        )
        BusyDialogButtonStyle.NORMAL -> normal
    }
}

// Minimum balance dialog lines (frames 36:700, 58:68, QA round 4).

/** Fill of a line box of the minimum balance dialog: the `warning` color at 0.12, over the whole box (node 36:701). */
fun tealFinanceMinimumBalanceEntryFill(warning: Color): Color = warning.copy(alpha = 0.12f)

/**
 * Text of a line of the minimum balance dialog: 14 Medium, in the name, balance and limit parts alike (node 36:705), every line at
 * its whole line height of 21 (two lines are 42).
 */
fun tealFinanceMinimumBalanceEntryTextStyle(typography: Typography): TextStyle =
    typography.labelLarge.copy(lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)

/** Fill of the chip 週期 after the title of the record edit form: the accent colour at 0.16 (node 36:785). */
fun tealFinanceRecurringMarkFill(scheme: ColorScheme): Color = scheme.primary.copy(alpha = 0.16f)

/** Gap between the warning icon and the text of a line (node 36:700). */
val TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP: Dp = 12.dp

// Snackbars, the dim behind a dialog and message bars (QA round 4, part B).

/** Shadow of the snackbar: none (all 45 snackbar frames have no effect). */
val TEAL_FINANCE_SNACKBAR_SHADOW: Dp = 0.dp

/** Space left and right of the snackbar (frames: x = 16 in a 390 wide frame; the value is held in `:shared` with the placements). */
val TEAL_FINANCE_SNACKBAR_SIDE_MARGIN: Dp = SNACKBAR_SIDE_MARGIN_DP.dp

/** Padding of the text inside the snackbar: 16 left and right, 14 above and below (frames 24:386, 40:40). */
val TEAL_FINANCE_SNACKBAR_PADDING_HORIZONTAL: Dp = 16.dp
val TEAL_FINANCE_SNACKBAR_PADDING_VERTICAL: Dp = 14.dp

/** Height of a one line snackbar; the frame heights 49 and 70 come from the line metrics and are not set (QA decision). */
val TEAL_FINANCE_SNACKBAR_MIN_HEIGHT: Dp = 48.dp

/** Fill of the snackbar: the `inverseSurface` token of the theme (#17201e light; the dark theme takes the same token). */
fun tealFinanceSnackbarContainerColor(scheme: ColorScheme): Color = scheme.inverseSurface

/**
 * Radius of the snackbar: 12 on every screen ([SnackbarStyle.STANDARD], frames 24:386 to 52:274), 8 on the recurring rule
 * list and form ([SnackbarStyle.RECURRING], frames 40:40 to 49:1976).
 */
fun tealFinanceSnackbarShape(style: SnackbarStyle): RoundedCornerShape = when (style) {
    SnackbarStyle.STANDARD -> RoundedCornerShape(12.dp)
    SnackbarStyle.RECURRING -> RoundedCornerShape(8.dp)
}

/**
 * Text colour of the snackbar: the `inverseOnSurface` token (#f4faf8 light) on every screen
 * ([SnackbarStyle.STANDARD]); #ffffff on the recurring rule list and form ([SnackbarStyle.RECURRING]). The frame value
 * #ffffff is the `surface` token of the light theme, so the dark theme draws its own `surface` on the light fill.
 */
fun tealFinanceSnackbarContentColor(scheme: ColorScheme, style: SnackbarStyle): Color = when (style) {
    SnackbarStyle.STANDARD -> scheme.inverseOnSurface
    SnackbarStyle.RECURRING -> scheme.surface
}

/** Right padding of a message bar with or without an action: 8 (nodes 36:253, 36:446, 59:155, 59:272, 59:147). */
val TEAL_FINANCE_MESSAGE_BAR_END_PADDING: Dp = 8.dp

/** The action 重試 of a message bar: padding 16 left and right (60 wide) and 40 high (node 36:255). */
val TEAL_FINANCE_MESSAGE_BAR_ACTION_HORIZONTAL_PADDING: Dp = 16.dp
val TEAL_FINANCE_MESSAGE_BAR_ACTION_HEIGHT: Dp = 40.dp


// Foreign currency parts of the record form (frames 75:184, 76:276, 80:190, 124:492).

/** Opacity of the 取得匯率 button while it loads (frame node 76:331). */
const val TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA = 0.38f
