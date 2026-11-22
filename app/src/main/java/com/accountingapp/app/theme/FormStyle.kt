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
import com.accountingapp.presentation.SNACKBAR_SIDE_MARGIN_DP
import com.accountingapp.presentation.SnackbarStyle

// Drawing values of the form and dialog frames of stage 2. Where two frames give two values for the same widget, each
// value is a constant here and the screen of that frame passes its own.

/** Calendar icon of a date field and arrow of a pick field: the `muted` color of the theme (frames 24:902, 36:42). */
fun tealFinanceFieldIconColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

/** Alpha of the black saving mask of the account form (frame `stage-2 編輯帳戶 儲存中`, layer 遮罩 24:1051). */
const val TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA = 0.40f

/** Saving mask of the account form: the theme scrim color (black) at [TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA]. */
fun tealFinanceAccountFormScrimColor(scheme: ColorScheme): Color = tealFinanceScrimColor(scheme, TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA)

/** Spinner in the white circle of the saving mask of the account form (frame node 24:1054). */
val TEAL_FINANCE_BUSY_SPINNER_SIZE: Dp = 32.dp

/** Spinner in the white circle of the saving mask of the record form (frame node 36:565). */
val TEAL_FINANCE_RECORD_BUSY_SPINNER_SIZE: Dp = 24.dp

/** Opacity of the disabled type row of the account edit form and the recurring rule form (frame nodes 24:980, 40:1496). */
const val TEAL_FINANCE_DISABLED_ROW_ALPHA = 0.5f

/** Opacity of the disabled type row of the record edit form (frame nodes 36:725, 36:792). */
const val TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA = 0.6f

/** Circle, dot and label of a disabled type radio of the account edit form: the `muted` color (frame nodes 24:982 to 24:984). */
fun tealFinanceDisabledRadioColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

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
 * A layer of the surface color at [alpha] with a spinner of [spinnerSize] (no circle) that covers a dialog while its write
 * runs, or a list area while it loads. [compactSpinner] draws the 24dp spinner with the 2dp stroke of the recurring frames.
 */
class SavingLayerStyle(val alpha: Float, val spinnerSize: Dp, val compactSpinner: Boolean = false)

/** Saving layer of the set budget dialog (frame node 19:702). */
val TealFinanceBudgetDialogSavingLayer = SavingLayerStyle(alpha = 0.94f, spinnerSize = 32.dp)

/** Saving layer of the add and rename category dialogs (frame nodes 31:577, 31:1504). */
val TealFinanceCategoryDialogSavingLayer = SavingLayerStyle(alpha = 0.96f, spinnerSize = 32.dp)

/** Saving layer of the archive dialog of the account list (frame node 24:822). */
val TealFinanceArchiveDialogSavingLayer = SavingLayerStyle(alpha = 0.92f, spinnerSize = 32.dp)

/** Saving layer of the disable dialog of the category list (frame node 32:710). */
val TealFinanceDisableDialogSavingLayer = SavingLayerStyle(alpha = 0.96f, spinnerSize = 32.dp)

/** Saving layer of the delete dialog of the recurring rule list (frame node 49:883). */
val TealFinanceRecurringDeleteDialogSavingLayer = SavingLayerStyle(alpha = 0.70f, spinnerSize = 24.dp, compactSpinner = true)

/** Loading layer over the list area of the category list (frame node 64:150). */
val TealFinanceCategoryListLoadingLayer = SavingLayerStyle(alpha = 0.96f, spinnerSize = 32.dp)

/** Loading layer over the list of the recurring rule list (frame node 49:765). */
val TealFinanceRecurringListLoadingLayer = SavingLayerStyle(alpha = 0.70f, spinnerSize = 24.dp, compactSpinner = true)

fun tealFinanceDialogSavingScrim(scheme: ColorScheme, style: SavingLayerStyle): Color = scheme.surface.copy(alpha = style.alpha)

/** Alpha of the black layers that the frames draw at 0.40: the bottom sheet scrim (36:627), the account list loading layer (24:497), the record delete dialog layer (59:73). */
const val TEAL_FINANCE_OVERLAY_SCRIM_ALPHA = 0.40f

/** The theme scrim color (black) at [TEAL_FINANCE_OVERLAY_SCRIM_ALPHA]; the same in both themes. */
fun tealFinanceOverlayScrimColor(scheme: ColorScheme): Color = tealFinanceScrimColor(scheme, TEAL_FINANCE_OVERLAY_SCRIM_ALPHA)

/** Spinner of the account list loading layer (frame node 24:499): 32dp in a white circle. */
val TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER_SIZE: Dp = 32.dp

/** Saving layer of the delete record dialog: black at [TEAL_FINANCE_OVERLAY_SCRIM_ALPHA], a white circle of 56dp and a 24dp spinner (frame nodes 59:73 to 59:75). */
val TEAL_FINANCE_RECORD_DELETE_DIALOG_SPINNER_SIZE: Dp = 24.dp

/** Text 儲存中 of the saving layer of the budget dialog: 14sp (frame node 19:706). */
fun tealFinanceDialogSavingLabelStyle(typography: Typography): TextStyle = typography.bodyMedium

/** Dim amount of the page behind every dialog (frame nodes 24:1098, 49:2046, 19:469). */
const val TEAL_FINANCE_DIALOG_DIM_AMOUNT = 0.4f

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
fun tealFinanceMinimumLineFill(warning: Color): Color = warning.copy(alpha = 0.12f)

/** Text of a line of the minimum balance dialog: 14 Medium, in the name, balance and limit parts alike (node 36:705). */
fun tealFinanceMinimumLineTextStyle(typography: Typography): TextStyle = typography.labelLarge

/** Gap between the warning icon and the text of a line (node 36:700). */
val TEAL_FINANCE_MINIMUM_LINE_GAP: Dp = 12.dp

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

/** The dim over the page while a dialog is open: the theme scrim (black) at [TEAL_FINANCE_DIALOG_DIM_AMOUNT]. */
fun tealFinanceDialogDimColor(scheme: ColorScheme): Color = tealFinanceScrimColor(scheme, TEAL_FINANCE_DIALOG_DIM_AMOUNT)

/** Right padding of a message bar with or without an action: 8 (nodes 36:253, 36:446, 59:155, 59:272, 59:147). */
val TEAL_FINANCE_MESSAGE_BAR_END_PADDING: Dp = 8.dp

/** The action 重試 of a message bar: padding 16 left and right (60 wide) and 40 high (node 36:255). */
val TEAL_FINANCE_MESSAGE_BAR_ACTION_HORIZONTAL_PADDING: Dp = 16.dp
val TEAL_FINANCE_MESSAGE_BAR_ACTION_HEIGHT: Dp = 40.dp

