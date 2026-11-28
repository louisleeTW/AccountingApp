package com.accountingapp.app

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.TealFinanceTypography
import com.accountingapp.app.theme.tealFinanceCardUnpaidTextStyle
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The card page takes its colours, font sizes, and font family from the TealFinance theme only: the files of the card page hold no
 * literal colour, font size, line height in `sp`, `TextUnit`, or font family (the stack rule "no screen holds a literal colour, font
 * size, or font family"). A line height of a text style comes from the style of the theme, not from a number in these files.
 */
class CardPageThemeOnlyTest {
    private val main: File = listOf(File("src/main/java/com/accountingapp/app"), File("app/src/main/java/com/accountingapp/app")).first { it.isDirectory }

    private val cardPageFiles = listOf("CardScreens.kt", "theme/CardPageStyle.kt")

    /** The search terms of the rule; `Color.Transparent` and `Color.Unspecified` are allowed. */
    private val literals = mapOf(
        "a colour from hex" to Regex("""Color\(\s*0x"""),
        "a colour from a number or a named channel" to Regex("""Color\(\s*(\d|\.\d|red\s*=|green\s*=|blue\s*=|alpha\s*=)"""),
        "a named colour that is not Transparent or Unspecified" to Regex("""\bColor\.(?!Transparent\b|Unspecified\b)\w+"""),
        "a font size" to Regex("""fontSize"""),
        "a number in sp or em" to Regex("""[\d)]\w*\s*\.(sp|em)\b"""),
        "a text unit" to Regex("""TextUnit"""),
        "a font family" to Regex("""[fF]ontFamily"""),
    )

    /** The lines of [path] that are code: a line of a comment or of a KDoc block is left out. */
    private fun codeLines(path: String): List<Pair<Int, String>> {
        val file = File(main, path)
        check(file.isFile) { "missing file $path" }
        return file.readLines().withIndex()
            .map { (index, line) -> index + 1 to line.trim() }
            .filterNot { (_, line) -> line.startsWith("//") || line.startsWith("*") || line.startsWith("/*") }
    }

    @Test
    fun theFilesOfTheCardPageHoldNoLiteralColourFontSizeLineHeightOrFontFamily() {
        val found = cardPageFiles.flatMap { path ->
            codeLines(path).flatMap { (number, line) -> literals.filterValues { it.containsMatchIn(line) }.keys.map { "$path:$number ($it) $line" } }
        }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the card page:\n${found.joinToString("\n")}")
    }

    /** The terms have to find a literal in each of its forms, else the scan above lets a literal pass; theme references stay free. */
    @Test
    fun theSearchTermsFindALiteralInEachOfItsFormsAndLetThemeReferencesPass() {
        val literalLines = listOf(
            "val a = Color(0xFF123456)",
            "val a = Color(255)",
            "val a = Color(red = 1f, green = 0f, blue = 0f)",
            "val a = Color( red = 1f, green = 0f, blue = 0f)",
            "val a = Color.Red",
            "val a = TextStyle(fontSize = 12.sp)",
            "style.copy(lineHeight = 48.sp)",
            "style.copy(lineHeight = 48f.sp)",
            "style.copy(lineHeight = 1.5.em)",
            "style.copy(lineHeight = (48).sp)",
            "style.copy(lineHeight = TextUnit.Unspecified)",
            "val a = FontFamily.Serif",
        )
        val themeLines = listOf(
            "typography.headlineLarge",
            "MaterialTheme.colorScheme.onSurface",
            "color = Color.Transparent",
            "color = Color.Unspecified",
            "val shape = RoundedCornerShape(16.dp)",
        )

        val missed = literalLines.filter { line -> literals.values.none { it.containsMatchIn(line) } }
        val wrong = themeLines.filter { line -> literals.values.any { it.containsMatchIn(line) } }

        assertEquals(emptyList(), missed, "literal lines that no term finds")
        assertEquals(emptyList(), wrong, "theme lines that a term reports")
    }

    @Test
    fun theUnpaidAmountOfTheHeaderCardIsBold32OnALineOf48OfFrameNode198_51() {
        val style = tealFinanceCardUnpaidTextStyle(TealFinanceTypography)

        assertEquals(32.sp, style.fontSize)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(48.sp, style.lineHeight)
    }
}
