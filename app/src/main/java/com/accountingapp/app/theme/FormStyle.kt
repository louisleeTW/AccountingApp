package com.accountingapp.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

/** The saving layer that covers a dialog: the surface color at [alpha] with a spinner of [spinnerSize]. */
class DialogSavingLayerStyle(val alpha: Float, val spinnerSize: Dp)

/** Saving layer of the set budget dialog (frame node 19:702). */
val TealFinanceBudgetDialogSavingLayer = DialogSavingLayerStyle(alpha = 0.94f, spinnerSize = 32.dp)

/** Saving layer of the add and rename category dialogs (frame nodes 31:577, 31:1504). */
val TealFinanceCategoryDialogSavingLayer = DialogSavingLayerStyle(alpha = 0.96f, spinnerSize = 32.dp)

fun tealFinanceDialogSavingScrim(scheme: ColorScheme, style: DialogSavingLayerStyle): Color = scheme.surface.copy(alpha = style.alpha)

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
