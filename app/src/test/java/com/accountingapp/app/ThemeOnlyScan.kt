package com.accountingapp.app

import java.io.File

/**
 * The scan that the "theme only" tests of the screens share (the stack rule "no screen holds a literal colour, font size, or font family"):
 * the search terms, and the lines of a file that are code. A fix of a term or of the filter is made here once.
 */
internal object ThemeOnlyScan {
    /** The folder of the app sources that the paths of a test are relative to. */
    val main: File = listOf(File("src/main/java/com/accountingapp/app"), File("app/src/main/java/com/accountingapp/app")).first { it.isDirectory }

    /** The search terms of the rule; `Color.Transparent` and `Color.Unspecified` are allowed. */
    val literals = mapOf(
        "a colour from hex" to Regex("""Color\(\s*0x"""),
        "a colour from a number or a named channel" to Regex("""Color\(\s*(\d|\.\d|red\s*=|green\s*=|blue\s*=|alpha\s*=)"""),
        "a named colour that is not Transparent or Unspecified" to Regex("""\bColor\.(?!Transparent\b|Unspecified\b)\w+"""),
        "a font size" to Regex("""fontSize"""),
        "a number in sp or em" to Regex("""[\d)]\w*\s*\.(sp|em)\b"""),
        "a text unit" to Regex("""TextUnit"""),
        "a font family" to Regex("""[fF]ontFamily"""),
    )

    /**
     * The two lines of the month text style in `RecordScreens.kt` (the import of `TextUnit` and the line height that the style derives from its line
     * box) that the scan finds in a file that also holds the month page of `main`; a test of a record screen part allows them.
     */
    val monthTextStyleLines = setOf(
        "import androidx.compose.ui.unit.TextUnit",
        "val lineHeight: TextUnit get() = lineBox.value.sp",
    )

    /** The lines of [path] that are code: a line of a comment or of a KDoc block is left out. */
    fun codeLines(path: String): List<Pair<Int, String>> {
        val file = File(main, path)
        check(file.isFile) { "missing file $path" }
        return file.readLines().withIndex()
            .map { (index, line) -> index + 1 to line.trim() }
            .filterNot { (_, line) -> line.startsWith("//") || line.startsWith("*") || line.startsWith("/*") }
    }

    /** One text for each code line of [paths] that a search term finds. */
    fun literalsFoundIn(paths: List<String>): List<String> = paths.flatMap { path ->
        codeLines(path).flatMap { (number, line) -> literals.filterValues { it.containsMatchIn(line) }.keys.map { "$path:$number ($it) $line" } }
    }
}
