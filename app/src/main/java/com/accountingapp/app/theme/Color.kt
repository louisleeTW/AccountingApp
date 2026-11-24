package com.accountingapp.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.accountingapp.domain.transaction.TransactionType

/** One variant of the teal-finance theme. The values are those of `design/style.json`. */
private class Palette(
    val bg: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val border: Color,
    val accent: Color,
    val accentText: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
)

private val LightPalette = Palette(
    bg = Color(0xFFF4FAF8),
    surface = Color(0xFFFFFFFF),
    text = Color(0xFF17201E),
    muted = Color(0xFF5B6B67),
    border = Color(0xFFD5E3DF),
    accent = Color(0xFF00796B),
    accentText = Color(0xFFFFFFFF),
    danger = Color(0xFFC62828),
    success = Color(0xFF2E7D32),
    warning = Color(0xFFB26A00),
)

private val DarkPalette = Palette(
    bg = Color(0xFF0F1514),
    surface = Color(0xFF18211F),
    text = Color(0xFFE3ECEA),
    muted = Color(0xFF9DB0AB),
    border = Color(0xFF2C3A37),
    accent = Color(0xFF4FD8C4),
    accentText = Color(0xFF00382F),
    danger = Color(0xFFFF8A80),
    success = Color(0xFF81C784),
    warning = Color(0xFFFFB74D),
)

/** Colors that Material 3 has no slot for: income and savings (success), warnings (warning). Danger is `colorScheme.error`. */
@Immutable
class TealFinanceExtraColors(val success: Color, val warning: Color)

fun tealFinanceExtraColors(dark: Boolean): TealFinanceExtraColors {
    val p = if (dark) DarkPalette else LightPalette
    return TealFinanceExtraColors(success = p.success, warning = p.warning)
}

/**
 * Material 3 picks the content color of a container with `contentColorFor`, which returns the `on` role of the
 * first role that has the same value. So no container role may share its value with an earlier role that has a
 * different `on` role. The error container is the danger color with the `onError` color on it (never danger text
 * on a surface); the danger color is only used for error text and destructive actions.
 */
fun tealFinanceColorScheme(dark: Boolean): ColorScheme {
    val p = if (dark) DarkPalette else LightPalette
    return if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = p.accentText,
            primaryContainer = p.accent, onPrimaryContainer = p.accentText,
            secondary = p.accent, onSecondary = p.accentText,
            secondaryContainer = p.border, onSecondaryContainer = p.text,
            tertiary = p.warning, onTertiary = p.bg,
            error = p.danger, onError = p.bg,
            errorContainer = p.danger, onErrorContainer = p.bg,
            background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text,
            surfaceVariant = p.border, onSurfaceVariant = p.muted,
            outline = p.muted, outlineVariant = p.border,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.surface,
            surfaceContainerHigh = p.surface,
            surfaceContainerHighest = p.border,
            inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.accent,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = p.accentText,
            primaryContainer = p.border, onPrimaryContainer = p.text,
            secondary = p.accent, onSecondary = p.accentText,
            secondaryContainer = p.border, onSecondaryContainer = p.text,
            tertiary = p.warning, onTertiary = p.surface,
            error = p.danger, onError = p.surface,
            errorContainer = p.danger, onErrorContainer = p.surface,
            background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text,
            surfaceVariant = p.border, onSurfaceVariant = p.muted,
            outline = p.muted, outlineVariant = p.border,
            surfaceContainerLowest = p.surface,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.surface,
            surfaceContainerHigh = p.surface,
            surfaceContainerHighest = p.border,
            inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.accent,
        )
    }
}

/** Secondary text (type labels, status labels, detail lines): the `muted` color of the theme. */
fun tealFinanceSecondaryTextColor(scheme: ColorScheme): Color = scheme.onSurfaceVariant

/** Hint under a field (for example 尚無可用帳戶，請先新增帳戶。): the `muted` color of the theme, as the frames draw it. */
fun tealFinanceHintTextColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

/** Alpha of the black scrim of a loading overlay (frame `stage-2 新增紀錄 儲存中`, layer 遮罩 36:563: rgba(0,0,0,0.32)). */
const val TEAL_FINANCE_SCRIM_ALPHA = 0.32f

/** Scrim of a loading overlay: the theme scrim color (black) at [alpha], by default [TEAL_FINANCE_SCRIM_ALPHA]. */
fun tealFinanceScrimColor(scheme: ColorScheme, alpha: Float = TEAL_FINANCE_SCRIM_ALPHA): Color = scheme.scrim.copy(alpha = alpha)

/** Outline of a text field that has no focus and no error: the `border` color of the theme. */
fun tealFinanceFieldOutlineColor(scheme: ColorScheme): Color = scheme.outlineVariant

/** Body text of a dialog: the `muted` color of the theme (every dialog frame draws 16 Regular #5b6b67). */
fun tealFinanceDialogBodyColor(scheme: ColorScheme): Color = tealFinanceSecondaryTextColor(scheme)

/** Expense amounts use danger, income amounts use success; other amounts use the primary text color. */
fun tealFinanceAmountColor(type: TransactionType?, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (type) {
    TransactionType.EXPENSE -> scheme.error
    TransactionType.INCOME -> extra.success
    else -> scheme.onSurface
}
