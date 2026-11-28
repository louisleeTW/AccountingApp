package com.accountingapp.app

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The phone of one layout case: the size of its screen in dp and the font scale of the system. The density is 1 (mdpi), so a pixel
 * of a test is a dp.
 */
data class Phone(val widthDp: Int, val heightDp: Int, val fontScale: Float) {
    override fun toString(): String = "${widthDp}x$heightDp font $fontScale"
}

/** The phones of the layout tests: a narrow phone (328 content width in a 16 margin) and a wide phone, the Pixel 10 Pro XL of the user. */
object Phones {
    const val NARROW_WIDTH = 360
    const val NARROW_HEIGHT = 740
    const val WIDE_WIDTH = 448
    const val WIDE_HEIGHT = 997

    fun narrow(fontScale: Float) = Phone(NARROW_WIDTH, NARROW_HEIGHT, fontScale)
    fun wide(fontScale: Float) = Phone(WIDE_WIDTH, WIDE_HEIGHT, fontScale)

    /** The largest font scale of the system. A text may wrap there: see [LayoutAudit.findingsOf]. */
    const val LARGEST_FONT = 2f

    /** Font scales 1.0, 1.15 and 1.3 on both phones, and the largest font scale of the system, 2.0, on the narrow phone. */
    val ALL: List<Phone> = listOf(
        narrow(1f), narrow(1.15f), narrow(1.3f), narrow(LARGEST_FONT),
        wide(1f), wide(1.15f), wide(1.3f),
    )
}

/**
 * Gives the device of the test the screen and the font scale of [phone] before the Compose rule starts its activity, and adds
 * that activity (it is not in the manifest of the app). Put it before the Compose rule (`order = 0`).
 */
class PhoneRule(private val phone: Phone) : ExternalResource() {
    override fun before() {
        RuntimeEnvironment.setQualifiers("w${phone.widthDp}dp-h${phone.heightDp}dp-mdpi")
        RuntimeEnvironment.setFontScale(phone.fontScale)
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }
}

/** One text of a screen, as the real text layout drew it. All rectangles are in the window of the text, in dp. */
data class TextPart(
    val window: Int,
    val text: String,
    val lines: Int,
    /** Some characters are not shown: the text was cut, with or without an ellipsis. */
    val cut: Boolean,
    /** The cut shows an ellipsis. */
    val ellipsis: Boolean,
    /** The text as it was laid out, also the part outside its box or behind a clip. */
    val laidOut: Rect,
    /** The box that the layout gave to the text (with the modifiers of the `Text`). */
    val box: Rect,
    /** The part of [laidOut] that is not clipped away. */
    val shown: Rect,
    /** The glyphs: for each line the box that the glyphs of the font fill around the baseline (see `inkAbove` and `inkBelow`). */
    val ink: Rect,
    /** The part of [ink] that the user sees: not behind the clip of a parent, and not outside the text box when the text clips itself. */
    val seen: Rect,
    val fontPx: Float,
    /** The value of a text field (it scrolls in its field, so a cut is not a defect). */
    val editable: Boolean,
    /** An ancestor scrolls vertically, so a cut at the top or bottom of the scroll area is not a defect. */
    val scrolls: Boolean,
    val ancestors: Set<Int>,
    val id: Int,
)

/** One part that takes taps (a button, a tab, a row). */
data class ControlPart(
    val window: Int,
    val label: String,
    val rect: Rect,
    val shown: Rect,
    /** The area that takes the tap: Compose widens a part that is smaller than 48 x 48. */
    val touch: Rect,
    val scrolls: Boolean,
    val ancestors: Set<Int>,
    val id: Int,
)

/** One defect that a user sees. [kind] is the rule that failed; [subject] the text or the label of the part; [window] its window. */
data class Finding(val kind: Kind, val subject: String, val detail: String, val window: Int) {
    enum class Kind {
        /** A text takes more than one line. */
        WRAPPED,

        /** A text is cut and shows an ellipsis. */
        ELLIPSIS,

        /** A text is cut and shows no ellipsis. */
        CUT,

        /** A parent clips a part of the glyphs of a text away. */
        CLIPPED,

        /** A text or a control is outside the window. */
        OUTSIDE,

        /** The glyphs of two texts, two controls, or a text and a control that is not around it, are on each other. */
        OVERLAP,

        /** A control takes taps in an area smaller than 48 x 48. */
        SMALL_TOUCH,
    }

    override fun toString(): String = "$kind [$subject] $detail"
}

/**
 * What a test allows a screen to do on purpose. Each entry is the whole text of a part, the start of it when the entry ends with
 * `*`, or the end of it when the entry starts with `*`.
 */
class Allowed(
    /** Texts that may take more than one line (a message, a body text, a long name that wraps by design). */
    val wraps: Set<String> = emptySet(),
    /** Texts that may be cut with an ellipsis by design. */
    val ellipsis: Set<String> = emptySet(),
    /** Controls whose touch area may be smaller than 48 x 48 (none by default). */
    val smallTouch: Set<String> = emptySet(),
) {
    fun allows(set: Set<String>, subject: String): Boolean =
        set.any {
            when {
                it.endsWith("*") -> subject.startsWith(it.dropLast(1))
                it.startsWith("*") -> subject.endsWith(it.drop(1))
                else -> subject == it
            }
        }
}

/** Everything that a screen shows in one phone, with the checks of the layout. */
class LayoutAudit(val phone: Phone, val windows: List<Rect>, val texts: List<TextPart>, val controls: List<ControlPart>) {
    /** The first text [text] of the screen. */
    fun text(text: String): TextPart = texts.firstOrNull { it.text == text } ?: error("No text [$text] on the screen. Texts: ${texts.map { it.text }}")

    /** The first text that starts with [start]. */
    fun textStarting(start: String): TextPart = texts.firstOrNull { it.text.startsWith(start) } ?: error("No text that starts with [$start]. Texts: ${texts.map { it.text }}")
    fun textsOf(text: String): List<TextPart> = texts.filter { it.text == text }

    /** The first control [label] of the screen; the label of a control is its texts and descriptions, with a space between them. */
    fun control(label: String): ControlPart = controls.firstOrNull { it.label == label } ?: error("No control [$label] on the screen. Controls: ${controls.map { it.label }}")
    fun controlsOf(label: String): List<ControlPart> = controls.filter { it.label == label }

    /** The control [label] of the top window: the dialog or the sheet above the page, which has its own 取消. */
    fun topControl(label: String): ControlPart = controls.lastOrNull { it.label == label } ?: error("No control [$label] on the screen. Controls: ${controls.map { it.label }}")

    /** The top window: the last window that shows a part (the dialog, the sheet or the menu above the page). */
    val topWindow: Int get() = (texts.map { it.window } + controls.map { it.window }).maxOrNull() ?: 0

    /**
     * The defects that count with the largest font scale. A text may take more lines there, and a name may end with an ellipsis, so
     * a wrap or an ellipsis counts only in the tight blocks of the screen: the parts whose text or label is in [labels] (the rows
     * that hold a button or a label with a fixed text). Every other defect counts on every part: no text is cut without an ellipsis
     * or clipped, no part is outside the window, no parts are on each other, and no touch area is too small.
     */
    fun findingsOf(labels: Set<String>, allowed: Allowed = Allowed()): List<Finding> =
        findings(allowed).filter { finding ->
            (finding.kind != Finding.Kind.WRAPPED && finding.kind != Finding.Kind.ELLIPSIS) || finding.subject in labels
        }

    /** Every defect of the screen that [allowed] does not allow. */
    fun findings(allowed: Allowed = Allowed()): List<Finding> {
        val found = mutableListOf<Finding>()
        for (t in texts) {
            val window = windows[t.window]
            if (!t.editable) {
                if (t.lines > 1 && !allowed.allows(allowed.wraps, t.text)) found += Finding(Finding.Kind.WRAPPED, t.text, "${t.lines} lines", t.window)
                if (t.cut && t.ellipsis && !allowed.allows(allowed.ellipsis, t.text)) found += Finding(Finding.Kind.ELLIPSIS, t.text, "width ${t.laidOut.width}", t.window)
                if (t.cut && !t.ellipsis) found += Finding(Finding.Kind.CUT, t.text, "width ${t.laidOut.width}", t.window)
            }
            // A part that a scroll area hides completely is not on the screen.
            if (t.seen.isEmpty) continue
            val clip = clipOf(t.ink, t.seen, t.scrolls)
            if (clip != null) found += Finding(Finding.Kind.CLIPPED, t.text, clip, t.window)
            outside(t.seen, window, t.scrolls)?.let { found += Finding(Finding.Kind.OUTSIDE, t.text, it, t.window) }
        }
        for (c in controls) {
            val window = windows[c.window]
            if (c.shown.isEmpty) continue
            outside(c.shown, window, c.scrolls)?.let { found += Finding(Finding.Kind.OUTSIDE, c.label, it, c.window) }
            val touchWidth = c.touch.width
            val touchHeight = c.touch.height
            // A control that a scroll area cuts at its edge has a smaller area for the moment: it is not a defect.
            val whole = c.shown.width >= c.rect.width - TOLERANCE && c.shown.height >= c.rect.height - TOLERANCE
            if (whole && (touchWidth < MIN_TOUCH - TOLERANCE || touchHeight < MIN_TOUCH - TOLERANCE) && !allowed.allows(allowed.smallTouch, c.label)) {
                found += Finding(Finding.Kind.SMALL_TOUCH, c.label, "touch area $touchWidth x $touchHeight", c.window)
            }
        }
        for (i in texts.indices) for (j in i + 1 until texts.size) {
            val a = texts[i]
            val b = texts[j]
            if (a.window != b.window || a.text.isEmpty() || b.text.isEmpty()) continue
            val both = overlap(a.seen, b.seen)
            if (both != null) found += Finding(Finding.Kind.OVERLAP, a.text, "on text [${b.text}] by ${both.width} x ${both.height}", a.window)
        }
        // The scrim of a sheet takes a tap anywhere in the window to close the sheet: the parts of the sheet are on it by design.
        val layers = controls.filter { it.rect.width >= windows[it.window].width && it.rect.height >= windows[it.window].height }.map { it.id }.toSet()
        for (i in controls.indices) for (j in i + 1 until controls.size) {
            val a = controls[i]
            val b = controls[j]
            if (a.window != b.window || a.id in b.ancestors || b.id in a.ancestors || a.id in layers || b.id in layers) continue
            val both = overlap(a.shown, b.shown)
            if (both != null) found += Finding(Finding.Kind.OVERLAP, a.label, "on control [${b.label}] by ${both.width} x ${both.height}", a.window)
        }
        for (t in texts) for (c in controls) {
            if (t.window != c.window || c.id == t.id || c.id in t.ancestors || c.id in layers || t.text.isEmpty()) continue
            val both = overlap(t.seen, c.shown)
            if (both != null) found += Finding(Finding.Kind.OVERLAP, t.text, "on control [${c.label}] by ${both.width} x ${both.height}", t.window)
        }
        return found
    }

    /** A readable list of everything on the screen, for the report of a test. */
    fun dump(): String = buildString {
        appendLine("phone $phone, windows ${windows.map { "${it.width} x ${it.height}" }}")
        for (t in texts) appendLine(
            "text w${t.window} [${t.text}] lines=${t.lines} cut=${t.cut} ellipsis=${t.ellipsis} font=${t.fontPx} laidOut=${t.laidOut.s()} box=${t.box.s()} " +
                "shown=${t.shown.s()} ink=${t.ink.s()} seen=${t.seen.s()} editable=${t.editable} scrolls=${t.scrolls}",
        )
        for (c in controls) appendLine("control w${c.window} [${c.label}] rect=${c.rect.s()} touch=${c.touch.width} x ${c.touch.height} scrolls=${c.scrolls}")
    }

    companion object {
        const val MIN_TOUCH = 48f

        /** Less than half a pixel is the rounding of the layout, not a defect. */
        const val TOLERANCE = 0.5f

        /** Two parts are on each other when they share more than 1 dp in both directions: the glyph boxes are an estimate. */
        const val OVERLAP_TOLERANCE = 1f

        private fun Rect.s(): String = "(${left}, ${top})-(${right}, ${bottom})"

        /** The part that two rectangles share, when it is more than the rounding of the layout in both directions. */
        private fun overlap(a: Rect, b: Rect): Rect? {
            val left = max(a.left, b.left)
            val top = max(a.top, b.top)
            val right = min(a.right, b.right)
            val bottom = min(a.bottom, b.bottom)
            return if (right - left > OVERLAP_TOLERANCE && bottom - top > OVERLAP_TOLERANCE) Rect(left, top, right, bottom) else null
        }

        /** How much of [ink] is not in [seen]. A cut at the top or bottom of a scroll area is not a defect. */
        private fun clipOf(ink: Rect, seen: Rect, scrolls: Boolean): String? {
            if (ink.width <= 0f || ink.height <= 0f) return null
            val sides = mutableListOf<String>()
            if (seen.left - ink.left > TOLERANCE) sides += "left ${seen.left - ink.left}"
            if (ink.right - seen.right > TOLERANCE) sides += "right ${ink.right - seen.right}"
            if (!scrolls) {
                if (seen.top - ink.top > TOLERANCE) sides += "top ${seen.top - ink.top}"
                if (ink.bottom - seen.bottom > TOLERANCE) sides += "bottom ${ink.bottom - seen.bottom}"
            }
            return if (sides.isEmpty()) null else "clipped: " + sides.joinToString()
        }

        /** How far [rect] is outside [window]. A part of a scroll area may be below or above the window. */
        private fun outside(rect: Rect, window: Rect, scrolls: Boolean): String? {
            if (rect.width <= 0f || rect.height <= 0f) return null
            val sides = mutableListOf<String>()
            if (-rect.left > TOLERANCE) sides += "left ${-rect.left}"
            if (rect.right - window.width > TOLERANCE) sides += "right ${rect.right - window.width}"
            if (!scrolls) {
                if (-rect.top > TOLERANCE) sides += "top ${-rect.top}"
                if (rect.bottom - window.height > TOLERANCE) sides += "bottom ${rect.bottom - window.height}"
            }
            return if (sides.isEmpty()) null else "outside the window: " + sides.joinToString()
        }
    }
}

/** Reads every window that the Compose rule shows (the page, each dialog, each sheet) into a [LayoutAudit]. */
fun ComposeContentTestRule.audit(phone: Phone): LayoutAudit {
    waitForIdle()
    val roots = onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
    val windows = mutableListOf<Rect>()
    val texts = mutableListOf<TextPart>()
    val controls = mutableListOf<ControlPart>()
    roots.forEachIndexed { index, root ->
        windows += Rect(0f, 0f, root.size.width.toFloat(), root.size.height.toFloat())
        collect(root, index, emptySet(), false, texts, controls)
    }
    return LayoutAudit(phone, windows, texts, controls)
}

private fun collect(node: SemanticsNode, window: Int, ancestors: Set<Int>, scrollsAbove: Boolean, texts: MutableList<TextPart>, controls: MutableList<ControlPart>) {
    val config = node.config
    val scrolls = scrollsAbove || config.contains(SemanticsProperties.VerticalScrollAxisRange)
    val editable = config.contains(SemanticsProperties.EditableText)
    val content = config.getOrNull(SemanticsProperties.EditableText)?.text ?: config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
    val layouts = mutableListOf<TextLayoutResult>()
    if (content != null) config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    val layout = layouts.firstOrNull()
    if (content != null && layout != null && node.layoutInfo.isPlaced) {
        val inner = node.layoutInfo.coordinates
        val origin = inner.positionInRoot()
        val laidOut = Rect(origin, inner.size.toSize())
        val outer = node.layoutInfo.getModifierInfo().firstOrNull()?.coordinates ?: inner
        val box = Rect(outer.positionInRoot(), outer.size.toSize())
        val fontPx = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
        val last = layout.lineCount - 1
        val ellipsis = (0..last).any { layout.isLineEllipsized(it) }
        val cut = ellipsis ||
            layout.getLineEnd(last, visibleEnd = false) < content.length ||
            (layout.lineCount == 1 && layout.size.width < ceil(layout.multiParagraph.maxIntrinsicWidth).toInt())
        var ink: Rect? = null
        for (line in 0..last) {
            val baseline = layout.multiParagraph.getLineBaseline(line)
            val lineInk = Rect(
                origin.x + layout.getLineLeft(line),
                origin.y + baseline - inkAbove(content) * fontPx,
                origin.x + min(layout.getLineRight(line), layout.size.width.toFloat()),
                origin.y + baseline + inkBelow(content) * fontPx,
            )
            ink = ink?.let { Rect(min(it.left, lineInk.left), min(it.top, lineInk.top), max(it.right, lineInk.right), max(it.bottom, lineInk.bottom)) } ?: lineInk
        }
        val shown = inner.boundsInRoot()
        val whole = if (content.isEmpty()) Rect(origin.x, origin.y, origin.x, origin.y) else ink!!
        // The clip of the parents: a side of the text that `boundsInRoot` moved in is clipped there, any other side is open.
        var seen = Rect(
            if (shown.left > laidOut.left) max(whole.left, shown.left) else whole.left,
            if (shown.top > laidOut.top) max(whole.top, shown.top) else whole.top,
            if (shown.right < laidOut.right) min(whole.right, shown.right) else whole.right,
            if (shown.bottom < laidOut.bottom) min(whole.bottom, shown.bottom) else whole.bottom,
        )
        // A text that does not fit in its box and does not draw outside it (clip or ellipsis) clips itself to the box.
        val clipsItself = layout.layoutInput.overflow != TextOverflow.Visible &&
            (layout.size.height < ceil(layout.multiParagraph.height).toInt() || layout.size.width < ceil(layout.multiParagraph.width).toInt())
        if (clipsItself) seen = Rect(max(seen.left, laidOut.left), max(seen.top, laidOut.top), min(seen.right, laidOut.right), min(seen.bottom, laidOut.bottom))
        // The value of a text field is drawn by a part inside the field that the test cannot read: its glyphs are not checked.
        if (editable || shown.isEmpty || seen.width <= 0f || seen.height <= 0f) seen = Rect.Zero
        texts += TextPart(
            window = window,
            text = content,
            lines = layout.lineCount,
            cut = cut,
            ellipsis = ellipsis,
            laidOut = laidOut,
            box = box,
            shown = shown,
            ink = whole,
            seen = seen,
            fontPx = fontPx,
            editable = editable,
            scrolls = scrolls,
            ancestors = ancestors,
            id = node.id,
        )
    }
    if (config.contains(SemanticsActions.OnClick) && node.layoutInfo.isPlaced) {
        controls += ControlPart(
            window = window,
            label = labelOf(node),
            rect = Rect(node.positionInRoot, node.size.toSize()),
            shown = node.boundsInRoot,
            touch = node.touchBoundsInRoot,
            scrolls = scrolls,
            ancestors = ancestors,
            id = node.id,
        )
    }
    val below = ancestors + node.id
    node.children.forEach { collect(it, window, below, scrolls, texts, controls) }
}

/**
 * How far the glyphs of [text] go above the baseline, in em: a CJK glyph fills its em box (0.88 above the baseline, 0.12 below
 * it); a text of Latin letters, digits and signs goes up to its capitals and brackets (0.78).
 */
private fun inkAbove(text: String): Float = if (text.any { it.code >= CJK_START }) 0.88f else 0.78f

/** How far the glyphs of [text] go below the baseline, in em: a CJK glyph 0.12, a Latin descender or bracket 0.22, a comma 0.14, else nothing. */
private fun inkBelow(text: String): Float = when {
    text.any { it.code >= CJK_START } -> 0.12f
    text.any { it in "gjpqy()[]{}|_@" } -> 0.22f
    text.any { it in ",;$/" } -> 0.14f
    else -> 0.02f
}

/** The first code point of the CJK blocks (radicals, kana, ideographs, full-width forms). */
private const val CJK_START = 0x2E80

/** The texts and descriptions inside [node], which name the control in a report. */
private fun labelOf(node: SemanticsNode): String {
    val parts = mutableListOf<String>()
    fun visit(n: SemanticsNode) {
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { parts += it }
        n.config.getOrNull(SemanticsProperties.Text)?.let { list -> parts += list.map { it.text } }
        n.config.getOrNull(SemanticsProperties.EditableText)?.let { parts += it.text }
        n.children.forEach { visit(it) }
    }
    visit(node)
    return parts.filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "control ${node.id}" }
}

/** Fails unless [parts] are on one row: each part shares a height range with the next one and ends before the next one starts. */
fun assertOneRow(what: String, vararg parts: Rect) {
    for (i in 0 until parts.size - 1) {
        val a = parts[i]
        val b = parts[i + 1]
        if (!(a.top < b.bottom && b.top < a.bottom)) throw AssertionError("$what: part $i ($a) and part ${i + 1} ($b) are not on the same row")
        if (a.right > b.left + LayoutAudit.TOLERANCE) throw AssertionError("$what: part $i ($a) does not end before part ${i + 1} ($b) starts")
    }
}

/** Fails unless [inner] is inside [outer]. */
fun assertInside(what: String, inner: Rect, outer: Rect) {
    val t = LayoutAudit.TOLERANCE
    if (inner.left < outer.left - t || inner.top < outer.top - t || inner.right > outer.right + t || inner.bottom > outer.bottom + t) {
        throw AssertionError("$what: $inner is not inside $outer")
    }
}
