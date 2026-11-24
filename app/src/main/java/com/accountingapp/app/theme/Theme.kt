package com.accountingapp.app.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalExtraColors = staticCompositionLocalOf { tealFinanceExtraColors(dark = false) }

/** Success and warning colors of the current theme. */
val MaterialTheme.extraColors: TealFinanceExtraColors
    @Composable @ReadOnlyComposable get() = LocalExtraColors.current

/** Shared theme `AccountingApp/TealFinance`. It follows the system light or dark theme. */
@Composable
fun AccountingAppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalExtraColors provides tealFinanceExtraColors(dark)) {
        MaterialTheme(
            colorScheme = tealFinanceColorScheme(dark),
            typography = TealFinanceTypography,
            shapes = TealFinanceShapes,
            content = content,
        )
    }
}
