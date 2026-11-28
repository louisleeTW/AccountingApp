package com.accountingapp.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * The name and the launcher icon that Android shows for the app: the name `記帳本` and the adaptive icon of the Figma
 * candidate A (section `App Icon`, frames `115:7` foreground, `115:18` background, `115:52` monochrome).
 */
class AppNameAndIconTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"

    private val main: File = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    private fun parse(path: String): Element {
        val file = File(main, path)
        assertTrue(file.isFile, "missing resource file $path")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.android(name: String): String = getAttributeNS(androidNs, name)

    private fun Element.elements(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    /** Every fill and stroke color of a vector drawable, as upper-case `#AARRGGBB`. */
    private fun colorsOf(drawable: String): Set<String> {
        val paths = parse("res/drawable/$drawable.xml").elements("path")
        return paths.flatMap { listOf(it.android("fillColor"), it.android("strokeColor")) }
            .filter { it.isNotEmpty() }
            .map { it.uppercase() }
            .toSet()
    }

    @Test
    fun appNameStringIsTheNewName() {
        val names = parse("res/values/strings.xml").elements("string").filter { it.getAttribute("name") == "app_name" }

        assertEquals(listOf("記帳本"), names.map { it.textContent })
    }

    @Test
    fun manifestUsesTheNameStringAndTheLauncherIcons() {
        val application = parse("AndroidManifest.xml").elements("application").single()

        assertEquals("@string/app_name", application.android("label"))
        assertEquals("@mipmap/ic_launcher", application.android("icon"))
        assertEquals("@mipmap/ic_launcher_round", application.android("roundIcon"))
    }

    @Test
    fun bothLauncherIconsAreAdaptiveWithBackgroundForegroundAndMonochromeLayers() {
        for (icon in listOf("ic_launcher", "ic_launcher_round")) {
            val root = parse("res/mipmap-anydpi-v26/$icon.xml")

            assertEquals("adaptive-icon", root.tagName, icon)
            assertEquals("@drawable/ic_launcher_background", root.elements("background").single().android("drawable"), icon)
            assertEquals("@drawable/ic_launcher_foreground", root.elements("foreground").single().android("drawable"), icon)
            assertEquals("@drawable/ic_launcher_monochrome", root.elements("monochrome").single().android("drawable"), icon)
        }
    }

    @Test
    fun layersAreVectorsOnTheAdaptiveIconViewport() {
        for (layer in listOf("ic_launcher_background", "ic_launcher_foreground", "ic_launcher_monochrome")) {
            val vector = parse("res/drawable/$layer.xml")

            assertEquals("vector", vector.tagName, layer)
            assertEquals("108dp", vector.android("width"), layer)
            assertEquals("108dp", vector.android("height"), layer)
            assertEquals("108", vector.android("viewportWidth"), layer)
            assertEquals("108", vector.android("viewportHeight"), layer)
        }
    }

    @Test
    fun backgroundLayerHasTheColorOfTheBackgroundFrame() {
        assertEquals(setOf("#FF00796B"), colorsOf("ic_launcher_background"))
    }

    @Test
    fun foregroundLayerHasTheColorsOfTheForegroundFrame() {
        // White coin and ledger lines, teal coin ring and dollar sign, amber spark.
        assertEquals(setOf("#FFFFFFFF", "#FF00796B", "#FFFFB74D"), colorsOf("ic_launcher_foreground"))
    }

    @Test
    fun monochromeLayerHasTheMarkOnlyInOneColor() {
        val colors = colorsOf("ic_launcher_monochrome")
        val paths = parse("res/drawable/ic_launcher_monochrome.xml").elements("path")

        assertEquals(setOf("#FF17201E"), colors)
        // The light fill behind the mark in the Figma frame is not drawn: no path fills the whole 432 x 432 frame.
        assertTrue(paths.none { it.android("pathData").replace(" ", "").startsWith("M0,0") }, "monochrome has a background fill")
        // Mark parts of the frame: three ledger lines, coin ring, spark dot, dollar sign curve and its vertical line.
        assertEquals(7, paths.size)
    }

    @Test
    fun noBitmapLauncherFileExists() {
        val bitmaps = File(main, "res").walkTopDown()
            .filter { it.isFile && it.name.startsWith("ic_launcher") && (it.name.endsWith(".png") || it.name.endsWith(".webp")) }
            .toList()

        assertEquals(emptyList(), bitmaps)
    }
}
