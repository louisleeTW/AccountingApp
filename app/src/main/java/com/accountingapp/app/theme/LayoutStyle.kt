package com.accountingapp.app.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlin.math.ceil

// Layout values of the account list, the account form, its dialogs and the home page (QA round 4, part E1). Every value is
// taken from the frame node named in its comment, in dp, and the screens use these constants.
//
// Text boxes. A Compose `Text` is as high as the glyphs of its line (about 1.17 x the size for Latin text, 1.45 x for CJK text),
// not as high as its line height, so a part that the frame places by line boxes (name 24, balance 27, label 18 ...) moves with
// the text. [lineBox] and [exactLineBox] give such a text the height of its frame line box and centre it in it.

/**
 * The least width, in pixels, that a name of the text [style] keeps beside an amount: [TEAL_FINANCE_NAME_MIN_CHARACTERS] characters of the
 * font. With less room, the row puts the amount under the name (the card row of the account list, the account card of the home page).
 */
fun Density.tealFinanceNameMinWidthPx(style: TextStyle): Int = ceil(style.fontSize.toPx() * TEAL_FINANCE_NAME_MIN_CHARACTERS).toInt()

const val TEAL_FINANCE_NAME_MIN_CHARACTERS: Int = 3

/** At least [minHeight] high (the line box of the frame); a taller text, for example at a larger font size, makes it taller. */
fun Modifier.lineBox(minHeight: Dp): Modifier = this.heightIn(min = minHeight).wrapContentHeight(Alignment.CenterVertically)

/** Exactly [height] high, even when the text is taller (a frame whose line box is smaller than the font line); the text is centred. */
fun Modifier.exactLineBox(height: Dp): Modifier = this.height(height).wrapContentHeight(Alignment.CenterVertically, unbounded = true)

/**
 * Line height style that gives every line of a text its whole line height (the lines of the frames are line boxes): the text is
 * centred in its line and nothing is cut from the first line top or the last line bottom.
 */
val TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

// Controls.

/**
 * Layout height of the drawn part of a button, a text button, an icon button and a toggle: 40 (frames 24:11, 24:22, 24:710,
 * 24:917). Material 3 adds 48 to the layout of each of them (`minimumInteractiveComponentSize`), which moves the parts around
 * them. Inside [DrawnControlSizes] the layout is 40; the touch target is still 48 x 48, because Compose widens the hit area of
 * a pointer input part smaller than `ViewConfiguration.minimumTouchTargetSize` (48 dp) without any layout space.
 */
val TEAL_FINANCE_CONTROL_HEIGHT: Dp = 40.dp

/** The value that [DrawnControlSizes] provides: the minimum interactive size of a control is [TEAL_FINANCE_CONTROL_HEIGHT]. */
fun drawnControlSizeProvider(): ProvidedValue<Dp> = LocalMinimumInteractiveComponentSize provides TEAL_FINANCE_CONTROL_HEIGHT

/** The controls inside [content] take [TEAL_FINANCE_CONTROL_HEIGHT] of layout (see there); their touch target stays 48. */
@Composable
fun DrawnControlSizes(content: @Composable () -> Unit) {
    CompositionLocalProvider(drawnControlSizeProvider(), content = content)
}

/** Row of the toggle 顯示已封存 and the button 新增帳戶 of the account list (frames 24:6, 24:7, 24:11): 40 high. */
val TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT: Dp = 40.dp

/** Gap between the page action row and the first card, and between two cards, of the account list (frames 24:6 to 24:28). */
val TEAL_FINANCE_LIST_GAP: Dp = 12.dp

/** Button row of a form page (frames 24:862, 24:916, 24:962, 24:1004, 52:269): 40 high with 16 around it, so it ends 16 above the page bottom. */
val TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT: Dp = 40.dp
val TEAL_FINANCE_FORM_BUTTON_ROW_PADDING: Dp = 16.dp

// Form fields (frames 24:873 to 24:913, 52:263).

/** Line boxes inside a field box: the label 18 and the value 24 (frames 24:876 and 24:877: y 0 and y 18 of the 42 high text group). */
val TEAL_FINANCE_FIELD_LABEL_LINE: Dp = 18.dp
val TEAL_FINANCE_FIELD_VALUE_LINE: Dp = 24.dp

/** Message line under a field box (frame 24:913 helper 18 high) and the gap between the box and the message (4). */
val TEAL_FINANCE_FIELD_MESSAGE_LINE: Dp = 18.dp
val TEAL_FINANCE_FIELD_MESSAGE_GAP: Dp = 4.dp

/**
 * The two values of a field that two frames draw differently: the space above the label and the left of the message line.
 * [textInsetWithoutError] is 9 in the form frames; the budget dialog frame (19:474) draws its field with the 2 dp border,
 * 10 above the label, with and without an error.
 */
class FieldLayout(val textInsetWithoutError: Dp, val messageInset: Dp) {
    /**
     * Space above and below the text group inside a field box: 9 (frame 24:875), and 10 with an error, where the 2 dp border lies one
     * more dp outside the 60 high box (frame 24:921, nodes 24:930, 24:950). Focus keeps 9: the frames draw no focus state.
     */
    fun textInset(hasError: Boolean): Dp = if (hasError) TEAL_FINANCE_FIELD_TEXT_INSET_WITH_ERROR else textInsetWithoutError

    /** Height of a one line field box: label line 18 + value line 24 + the inset above and below (60, and 62 with an error: frames 24:874, 24:921). */
    fun boxHeight(hasError: Boolean): Dp =
        TEAL_FINANCE_FIELD_LABEL_LINE + TEAL_FINANCE_FIELD_VALUE_LINE + textInset(hasError) * 2
}

val TEAL_FINANCE_FIELD_TEXT_INSET_WITH_ERROR: Dp = 10.dp

/** Field of the form frames: inset 9 and the message line 16 right of the box left (frames 24:875, 24:913, 36:154). */
val TEAL_FINANCE_FORM_FIELD_LAYOUT = FieldLayout(textInsetWithoutError = 9.dp, messageInset = 16.dp)

/** Field of the set budget dialog: box 62 (frame 19:474), the message line at the box left and 264 wide (frame 19:585). */
val TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT = FieldLayout(textInsetWithoutError = 10.dp, messageInset = 0.dp)

/** Space between the fields of the record form (frames 36:2 to 36:57). */
val TEAL_FINANCE_FORM_FIELD_GAP: Dp = 16.dp

// Account card (frames 24:15, 24:166).

/** Space between the card edge and the text column: 17 left (the 1 dp border and 16), 13 above and below (the border and 12). */
val TEAL_FINANCE_ACCOUNT_CARD_PADDING_START: Dp = 17.dp
val TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL: Dp = 13.dp

/** Right space: 9 (the border and 8), so that the last action button ends 9 from the card edge (frames 24:21, 24:176). */
val TEAL_FINANCE_ACCOUNT_CARD_PADDING_END: Dp = 9.dp

/** Line boxes of the card: name row 24, balance 27, summary 21, 2 apart (frame nodes 24:17, 24:19, 24:20 at y 0, 26, 55 of the 76 high group). */
val TEAL_FINANCE_ACCOUNT_NAME_LINE: Dp = 24.dp
val TEAL_FINANCE_ACCOUNT_BALANCE_LINE: Dp = 27.dp
val TEAL_FINANCE_ACCOUNT_SUMMARY_LINE: Dp = 21.dp
val TEAL_FINANCE_ACCOUNT_LINE_GAP: Dp = 2.dp

/** Edit, archive and unarchive buttons: 40 x 40 with the 24 icon in the middle (frames 24:22, 24:25, 24:177). */
val TEAL_FINANCE_ACCOUNT_ACTION_SIZE: Dp = 40.dp

/** Size of the two month-switch buttons of the budget screen: the same 40 as the action buttons of an account card. */
val TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE: Dp = TEAL_FINANCE_ACCOUNT_ACTION_SIZE

/** Height of an account card: 102 in every state (frames 24:15, 24:28, 24:41, 24:56, 24:166). */
fun tealFinanceAccountCardHeight(): Dp =
    TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_ACCOUNT_NAME_LINE + TEAL_FINANCE_ACCOUNT_LINE_GAP +
        TEAL_FINANCE_ACCOUNT_BALANCE_LINE + TEAL_FINANCE_ACCOUNT_LINE_GAP + TEAL_FINANCE_ACCOUNT_SUMMARY_LINE

/** Tag 已封存 (frame 24:172): text line 18 at x 9, y 3 of a 54 x 24 box. */
val TEAL_FINANCE_TAG_LINE: Dp = 18.dp
val TEAL_FINANCE_TAG_PADDING_HORIZONTAL: Dp = 9.dp
val TEAL_FINANCE_TAG_PADDING_VERTICAL: Dp = 3.dp

// Radio options of the account form (frames 24:841 to 24:848).

/** The circle of an account form option is 20 with no padding around it (the record form frame 52:224 draws 24). */
val TEAL_FINANCE_ACCOUNT_RADIO_SIZE: Dp = 20.dp

/** Gap between the circle and the text of an option (28 - 20), and between two options (84 - 60). */
val TEAL_FINANCE_RADIO_TEXT_GAP: Dp = 8.dp
val TEAL_FINANCE_RADIO_OPTION_GAP: Dp = 24.dp

/** Option text line (frame 24:883: 24 high) and the label 類型 * line (frame 24:879: 21 high). */
val TEAL_FINANCE_RADIO_OPTION_LINE: Dp = 24.dp
val TEAL_FINANCE_TYPE_LABEL_LINE: Dp = 21.dp

/** Gap between the label 類型 * and the option row (frames 24:879, 24:883, 31:172, 31:173: 8). */
val TEAL_FINANCE_TYPE_LABEL_GAP: Dp = 8.dp

/** How a disabled group of radio options is drawn. */
enum class RadioDisabledLook {
    /** The whole group, label included, at the dimmed opacity, with the normal colours of its parts (the record and recurring rule forms). */
    GROUP_DIMMED,

    /** The label and the options in the muted colour, and only the option row at the dimmed opacity (frames 24:980, 24:1022). */
    MUTED_ROW,
}

/**
 * The layout values of a labelled group of radio options that two frames draw differently ([circle] 24 with the Material padding or
 * 20 without, line boxes of the label and the option text), and how it looks while it is disabled. [circle], [labelLine] and
 * [textLine] are null where the group keeps the Material or text height.
 */
class RadioOptionsStyle(
    val circle: Dp?,
    val optionGap: Dp,
    val textGap: Dp,
    val labelGap: Dp,
    val labelLine: Dp?,
    val textLine: Dp?,
    val disabledLook: RadioDisabledLook,
)

/** The radio options of the record and recurring rule forms (frame 52:214): the Material circle (24 with its padding), pitch 88. */
val TEAL_FINANCE_RECORD_RADIO_STYLE = RadioOptionsStyle(
    circle = null,
    optionGap = TEAL_FINANCE_RADIO_OPTION_GAP,
    textGap = TEAL_FINANCE_RADIO_TEXT_GAP,
    labelGap = TEAL_FINANCE_TYPE_LABEL_GAP,
    labelLine = null,
    textLine = null,
    disabledLook = RadioDisabledLook.GROUP_DIMMED,
)

/** The radio options of the account form and the add category dialog (frames 24:841 to 24:848, 31:174 to 31:180): circle 20, pitch 84. */
val TEAL_FINANCE_COMPACT_RADIO_STYLE = RadioOptionsStyle(
    circle = TEAL_FINANCE_ACCOUNT_RADIO_SIZE,
    optionGap = TEAL_FINANCE_RADIO_OPTION_GAP,
    textGap = TEAL_FINANCE_RADIO_TEXT_GAP,
    labelGap = TEAL_FINANCE_TYPE_LABEL_GAP,
    labelLine = TEAL_FINANCE_TYPE_LABEL_LINE,
    textLine = TEAL_FINANCE_RADIO_OPTION_LINE,
    disabledLook = RadioDisabledLook.MUTED_ROW,
)

// Dialog (frames 24:714, 24:818, 24:1103).

/** Padding of the dialog container and the gap between title, body and button row (frames 24:714 to 24:717). */
val TEAL_FINANCE_DIALOG_PADDING: Dp = 24.dp
val TEAL_FINANCE_DIALOG_GAP: Dp = 16.dp

/** Title line 30 (frame 24:715), body line 24 (frame 24:716), buttons 40 high. */
val TEAL_FINANCE_DIALOG_TITLE_LINE: Dp = 30.dp
val TEAL_FINANCE_DIALOG_BODY_LINE: Dp = 24.dp
val TEAL_FINANCE_DIALOG_BUTTON_HEIGHT: Dp = 40.dp

/** 取消 of a dialog is 52 wide (frames 24:710, 24:1099); the default minimum width of a Material button is 58. 確認 is 76 and the gap is 8. */
val TEAL_FINANCE_DIALOG_CANCEL_MIN_WIDTH: Dp = 52.dp
val TEAL_FINANCE_DIALOG_BUTTON_GAP: Dp = 8.dp

/** Widest a dialog container is: 312 (frames 24:714, 24:1103), with 24 on each side of the screen. */
val TEAL_FINANCE_DIALOG_MAX_WIDTH: Dp = 312.dp

/** Body of a dialog: 16 Regular with every line at its whole line height of 24 (frame node 24:716). */
fun tealFinanceDialogBodyTextStyle(typography: Typography): TextStyle =
    typography.bodyLarge.copy(lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)

// Home page (frames 44:19, 44:92, 44:140).

/** Section label 帳戶 of the home page: 17 high (the frame line box of automatic height). */
val TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT: Dp = 17.dp

// Recurring rule list, recurring rule form and their dialogs (QA round 4, part E3).

/**
 * The note field of the recurring rule form is a multi line box of 96 like the record form (stage-3 frames 108:58, 110:2; the spec
 * calls the field 多行文字). The stage-2 frames (40:1272, 49:1613) drew one line of 60.
 */
const val TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE: Boolean = false

/** The multi line text box of the record form note (frame 52:263). */
val TEAL_FINANCE_NOTE_FIELD_MULTILINE_HEIGHT: Dp = 96.dp

/** Minimum height of a text field box: 60 for a one line field, 96 for the multi line note box of the record form. */
fun tealFinanceTextFieldMinHeight(singleLine: Boolean, layout: FieldLayout = TEAL_FINANCE_FORM_FIELD_LAYOUT): Dp =
    if (singleLine) layout.boxHeight(hasError = false) else TEAL_FINANCE_NOTE_FIELD_MULTILINE_HEIGHT

// Rule card (frames 39:14, 40:53): content at x 17, y 13 (the 1 dp border and 12), rows 4 apart.

val TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL: Dp = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL
val TEAL_FINANCE_RULE_ROW_GAP: Dp = 4.dp

/** Title row 27 (frame 40:55): type text line 24 (40:56), amount line 27 (40:57), chip 24 (40:58), the type and the chip centred in it. */
val TEAL_FINANCE_RULE_TITLE_ROW: Dp = 27.dp
val TEAL_FINANCE_RULE_TYPE_LINE: Dp = 24.dp
val TEAL_FINANCE_RULE_AMOUNT_LINE: Dp = 27.dp

/** Status chip 54 x 24 (frame 40:58): the text line 18 (36 wide) at x 9, y 3, the 1 dp border drawn inside. */
val TEAL_FINANCE_RULE_CHIP_LINE: Dp = TEAL_FINANCE_TAG_LINE
val TEAL_FINANCE_RULE_CHIP_PADDING_HORIZONTAL: Dp = TEAL_FINANCE_TAG_PADDING_HORIZONTAL
val TEAL_FINANCE_RULE_CHIP_PADDING_VERTICAL: Dp = TEAL_FINANCE_TAG_PADDING_VERTICAL

/** Value row 21 high for any text (frames 40:60, 40:63, 40:66, 40:69); the label line is 18 high, at the top of the row (40:61). */
val TEAL_FINANCE_RULE_VALUE_ROW: Dp = 21.dp
val TEAL_FINANCE_RULE_LABEL_LINE: Dp = 18.dp

/** Reason lines of the 說明 row are 12 with lines of 18 (frame 40:74: 36 for two lines); the placeholder - is 14 with a line of 21. */
val TEAL_FINANCE_RULE_REASON_LINE: Dp = 18.dp

fun tealFinanceRuleNoteLine(hasReasons: Boolean): Dp = if (hasReasons) TEAL_FINANCE_RULE_REASON_LINE else TEAL_FINANCE_RULE_VALUE_ROW

fun tealFinanceRuleNoteTextStyle(typography: Typography, hasReasons: Boolean): TextStyle =
    if (hasReasons) typography.bodySmall else typography.bodyMedium

/** Height of the 說明 row: the lines, and at least the value row of 21. */
fun tealFinanceRuleNoteRowHeight(noteLines: Int, hasReasons: Boolean): Dp =
    maxOf(TEAL_FINANCE_RULE_VALUE_ROW, tealFinanceRuleNoteLine(hasReasons) * noteLines)

/** Height of a rule card: 178 with one note line (the placeholder), 193 with two reason lines (frames 39:14, 40:53). */
fun tealFinanceRuleCardHeight(noteLines: Int, hasReasons: Boolean): Dp =
    TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_RULE_TITLE_ROW + TEAL_FINANCE_RULE_ROW_GAP +
        (TEAL_FINANCE_RULE_VALUE_ROW + TEAL_FINANCE_RULE_ROW_GAP) * 4 + tealFinanceRuleNoteRowHeight(noteLines, hasReasons)

// Dialog buttons. The frames of the account dialogs draw 取消 52 and 確認 76; the frames of the recurring rule dialogs (40:697, 40:699,
// 49:2051, 49:2053) draw both 60 x 40 with horizontal padding 16.

/** Minimum width and horizontal padding of the two buttons of a dialog. */
class DialogButtonSize(val cancelMinWidth: Dp, val cancelPadding: Dp, val confirmMinWidth: Dp, val confirmPadding: Dp) {
    /** Padding inside 取消 (a text button): [cancelPadding] on each side and the vertical padding of the Material text button. */
    val cancelContentPadding: PaddingValues
        get() = PaddingValues(horizontal = cancelPadding, vertical = ButtonDefaults.TextButtonContentPadding.calculateTopPadding())

    /** Padding inside 確認 and 儲存 (a button): [confirmPadding] on each side and the vertical padding of the Material button. */
    val confirmContentPadding: PaddingValues
        get() = PaddingValues(horizontal = confirmPadding, vertical = ButtonDefaults.ContentPadding.calculateTopPadding())
}

/** Material paddings of a text button (12) and a button (24) and the 取消 width of the account dialogs: the dialogs without a frame value of their own. */
val TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS = DialogButtonSize(
    cancelMinWidth = TEAL_FINANCE_DIALOG_CANCEL_MIN_WIDTH,
    cancelPadding = 12.dp,
    confirmMinWidth = 0.dp,
    confirmPadding = 24.dp,
)

/** Empty message card of the recurring list: 71 high, the text line 21 at 25 below the card top (frame 40:27); 24 and the 1 dp border. */
val TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL: Dp = 25.dp

/** Vertical padding of the message card of the other lists (32, no frame value read). */
val TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL: Dp = 32.dp

// Record form, its sheet and dialogs, budget dialog (QA round 4, part E2).

/** Gap of the three buttons of the record edit form (frames 36:772, 36:839); the two buttons of a new record keep 12. */
val TEAL_FINANCE_FORM_BUTTON_GAP: Dp = 12.dp
val TEAL_FINANCE_FORM_BUTTON_GAP_WITH_DELETE: Dp = 8.dp

fun tealFinanceFormButtonGap(hasDelete: Boolean): Dp =
    if (hasDelete) TEAL_FINANCE_FORM_BUTTON_GAP_WITH_DELETE else TEAL_FINANCE_FORM_BUTTON_GAP

/**
 * Chip 週期 after the title of the record edit form (frame 36:784): 62 x 24, radius 12, the icon 16 at x 8 and y 4, the text line 18
 * at x 28 and y 3, 10 on the right of a two character text of 24.
 */
val TEAL_FINANCE_RECURRING_MARK_HEIGHT: Dp = 24.dp
val TEAL_FINANCE_RECURRING_MARK_RADIUS: Dp = 12.dp
val TEAL_FINANCE_RECURRING_MARK_ICON: Dp = 16.dp
val TEAL_FINANCE_RECURRING_MARK_GAP: Dp = 4.dp
val TEAL_FINANCE_RECURRING_MARK_PADDING_START: Dp = 8.dp
val TEAL_FINANCE_RECURRING_MARK_PADDING_END: Dp = 10.dp
val TEAL_FINANCE_RECURRING_MARK_LINE: Dp = 18.dp

/**
 * Hint block under an empty pick field of the record form (frames 36:353, 36:424): the hint line 18, 2 apart from the link line 21
 * (the link node is at y 20 of the 41 high block). The recurring rule form draws its own block (frame 49:1623) and gets none.
 */
class HintBlockStyle(val hintLine: Dp, val gap: Dp, val linkLine: Dp) {
    /** Height of the block: 41. A field with a hint takes it as the floor of the block. */
    val height: Dp get() = hintLine + gap + linkLine
}

val TEAL_FINANCE_RECORD_HINT_BLOCK = HintBlockStyle(hintLine = 18.dp, gap = 2.dp, linkLine = 21.dp)

/** Gap between a field box and its hint block (frames 36:346, 49:1557). */
val TEAL_FINANCE_HINT_GAP: Dp = 4.dp

// Dialog buttons of the record form and the budget dialog. A label of 14sp is 14 wide per character.

/** Buttons with two characters, 60 x 40: the label 28 and 16 on each side (frames 36:913, 36:915, 36:982, 36:984, 19:481, 19:483). */
val TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS = DialogButtonSize(
    cancelMinWidth = 60.dp,
    cancelPadding = 16.dp,
    confirmMinWidth = 60.dp,
    confirmPadding = 16.dp,
)

/** Both buttons of the recurring rule dialogs: 60 wide, padding 16, the same as two characters (frames 40:697, 40:699, 49:2051, 49:2053). */
val TEAL_FINANCE_RECURRING_DIALOG_BUTTONS = TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS

/** Buttons with four characters, 88 x 40: the label 56 and 16 on each side (frames 36:713, 36:715, 58:75, 58:77). */
val TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS = DialogButtonSize(
    cancelMinWidth = 88.dp,
    cancelPadding = 16.dp,
    confirmMinWidth = 88.dp,
    confirmPadding = 16.dp,
)

/**
 * Buttons of the reminder for a reconciled month on the record form: 返回 is 60 wide (16, the label of two characters 28, 16) and 仍要儲存 or
 * 仍要刪除 is 88 wide (16, the label of four characters 56, 16), as in the frames 230:957, 230:959, 230:1098 and 230:1100.
 */
val TEAL_FINANCE_RECORD_REMINDER_DIALOG_BUTTONS = DialogButtonSize(
    cancelMinWidth = 60.dp,
    cancelPadding = 16.dp,
    confirmMinWidth = 88.dp,
    confirmPadding = 16.dp,
)

/** Gap of the plain lines of the reminder on the payment form: 4 (node 204:131); each line is 21 high like the lines of the boxes. */
val TEAL_FINANCE_RECONCILED_LIST_GAP: Dp = 4.dp

/** The text of a plain line of the reminder on the payment form: 14 Regular at its whole line height of 21 (node 204:132). */
fun tealFinanceReconciledListTextStyle(typography: Typography): TextStyle =
    typography.bodyMedium.copy(lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)

/** 不設限 of the budget dialog, 76 x 40 (frames 19:478, 19:587): the label 42 and 17 on each side (the 1 dp border and 16). */
val TEAL_FINANCE_UNLIMITED_BUTTON_MIN_WIDTH: Dp = 76.dp
val TEAL_FINANCE_UNLIMITED_BUTTON_PADDING: Dp = 17.dp

// Boxes of the affected accounts in the minimum balance dialog (frames 36:700, 58:68, 58:79, 58:85).

/** Space between the box edge and its content: 13 (the 1 dp border and 12); the border is drawn inside the box. */
val TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING: Dp = 13.dp

/** Icon 24 at the top left of the box; the text lines are 21 high (node 36:705: 42 for two lines); 8 between boxes. */
val TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON: Dp = 24.dp
val TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_TEXT_LINE_HEIGHT: Dp = 21.dp
val TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP: Dp = 8.dp

/** Height of a box whose text has [textLines] lines: 68 for two. The dialog draws each box at least as high as one line (50). */
fun tealFinanceMinimumBalanceEntryHeight(textLines: Int): Dp =
    maxOf(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON, TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_TEXT_LINE_HEIGHT * textLines) +
        TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING * 2

// Set budget dialog (frames 19:470, 19:578).

/** Subtitle line 24 under the title and the scope note 套用範圍說明 line 18 under the field. */
val TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE: Dp = 24.dp
val TEAL_FINANCE_BUDGET_DIALOG_NOTE_LINE: Dp = 18.dp

/** Height of the dialog: 286, and 308 with the message line under the field. */
fun tealFinanceBudgetDialogHeight(hasError: Boolean): Dp {
    val field = TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT.boxHeight(hasError) +
        if (hasError) TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE else 0.dp
    return TEAL_FINANCE_DIALOG_PADDING * 2 + TEAL_FINANCE_DIALOG_TITLE_LINE + TEAL_FINANCE_DIALOG_GAP +
        TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE + TEAL_FINANCE_DIALOG_GAP + field + TEAL_FINANCE_DIALOG_GAP +
        TEAL_FINANCE_BUDGET_DIALOG_NOTE_LINE + TEAL_FINANCE_DIALOG_GAP + TEAL_FINANCE_DIALOG_BUTTON_HEIGHT
}

// Category list, category dialogs and the position of every dialog (QA round 4, part E4).

/** Title row of a list page and the space around its content (frames 29:2, 24:2): the page action row starts at 56 + 16 = 72. */
val TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT: Dp = 56.dp
val TEAL_FINANCE_LIST_PAGE_PADDING: Dp = 16.dp

/**
 * Category card (frames 29:19, 29:20, 29:25): 358 x 72. The text group (name line 24, 2 apart from the tag row 20) is at x 17, y 13
 * (the 1 dp border and 16 / 12); the two action buttons end 9 from the card edge (x 269 of 358) and are 16 below the card top.
 */
val TEAL_FINANCE_CATEGORY_CARD_PADDING_START: Dp = TEAL_FINANCE_ACCOUNT_CARD_PADDING_START
val TEAL_FINANCE_CATEGORY_CARD_PADDING_END: Dp = TEAL_FINANCE_ACCOUNT_CARD_PADDING_END
val TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL: Dp = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL
val TEAL_FINANCE_CATEGORY_NAME_LINE: Dp = 24.dp
val TEAL_FINANCE_CATEGORY_LINE_GAP: Dp = 2.dp

/** Tag 啟用中 / 已停用 (frame 29:23): 54 x 20, the text line 18 (36 wide) at x 9, y 1. */
val TEAL_FINANCE_CATEGORY_TAG_LINE: Dp = 18.dp
val TEAL_FINANCE_CATEGORY_TAG_PADDING_HORIZONTAL: Dp = 9.dp
val TEAL_FINANCE_CATEGORY_TAG_PADDING_VERTICAL: Dp = 1.dp

/** Edit and visibility buttons, 40 x 40 with the 24 icon in the middle (frames 29:26, 29:30). */
val TEAL_FINANCE_CATEGORY_ACTION_SIZE: Dp = TEAL_FINANCE_ACCOUNT_ACTION_SIZE

/** Space between two cards: the pitch is 72 + 8 = 80 (frames 29:19, 29:34). */
val TEAL_FINANCE_CATEGORY_CARD_GAP: Dp = 8.dp

fun tealFinanceCategoryTagHeight(): Dp = TEAL_FINANCE_CATEGORY_TAG_LINE + TEAL_FINANCE_CATEGORY_TAG_PADDING_VERTICAL * 2

/** Height of a category card: 72 for any name (frame 29:19). */
fun tealFinanceCategoryCardHeight(): Dp =
    TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_CATEGORY_NAME_LINE + TEAL_FINANCE_CATEGORY_LINE_GAP +
        tealFinanceCategoryTagHeight()

/** Empty card 尚無分類 (frame 29:378): 96 high with the text line 21 at y 37.5, so the text is centred. */
val TEAL_FINANCE_CATEGORY_EMPTY_CARD_HEIGHT: Dp = 96.dp
val TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE: Dp = 21.dp
val TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL: Dp =
    (TEAL_FINANCE_CATEGORY_EMPTY_CARD_HEIGHT - TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE) / 2

/** The field of the category dialogs: box 62 in the normal state (frames 31:182, 31:1129), the message line 16 right of the box left. */
val TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT = FieldLayout(textInsetWithoutError = 10.dp, messageInset = 16.dp)

/** Buttons of the add and rename dialogs: 取消 52 x 40, 儲存 76 x 40 (frames 31:186, 31:188): the values of the account dialogs. */
val TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS

/** Height of the type field of the add dialog: label line 21, the gap of 8 and the option line 24 (frames 31:172, 31:173: y 0 and y 29). */
fun tealFinanceCategoryTypeFieldHeight(): Dp = TEAL_FINANCE_TYPE_LABEL_LINE + TEAL_FINANCE_TYPE_LABEL_GAP + TEAL_FINANCE_RADIO_OPTION_LINE

/** Height of the add dialog (281, 303 with a message) and the rename dialog (212, 234) (frames 31:190, 31:383, 31:1137, 31:1320). */
fun tealFinanceCategoryDialogHeight(chooseType: Boolean, hasError: Boolean): Dp {
    val type = if (chooseType) tealFinanceCategoryTypeFieldHeight() + TEAL_FINANCE_DIALOG_GAP else 0.dp
    val field = TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT.boxHeight(hasError) +
        if (hasError) TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE else 0.dp
    return TEAL_FINANCE_DIALOG_PADDING * 2 + TEAL_FINANCE_DIALOG_TITLE_LINE + TEAL_FINANCE_DIALOG_GAP + type + field +
        TEAL_FINANCE_DIALOG_GAP + TEAL_FINANCE_DIALOG_BUTTON_HEIGHT
}

/**
 * Window of every dialog of [DialogFrame]. The dialog window is laid out in the whole screen (`decorFitsSystemWindows` false), so the
 * container is centred in the whole screen as the dialog frames centre it in the 844 high frame; with the platform default the window
 * lies between the status bar and the navigation bar and the container sits half the difference of the two bars too low.
 * The width is the width of the container (312 at most with 24 on each side), not the platform default.
 */
fun tealFinanceDialogProperties(): DialogProperties =
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

/**
 * Window of the centred date picker dialog (到期日 of the account form, 起始日 of the recurring rule form): the window of
 * [tealFinanceDialogProperties], so the dialog is centred in the whole screen like the other dialogs. The Material default
 * (`decorFitsSystemWindows` true) lies between the status bar and the navigation bar and puts the dialog 12.4 too low.
 */
fun tealFinanceDatePickerDialogProperties(): DialogProperties = tealFinanceDialogProperties()

// Month list (frames `stage-3 月份清單 ...`, 102:2 and 102:186). The line boxes and gaps are the heights of the layers in the
// Figma metadata of frame 102:2: record card 358 x 132 (title 19, tag row 20, three summary lines 17, 4 between the boxes, 1 dp
// border + 12 padding), category table 358 x 178 (title 19, header row 17, category rows 19, divider 1, sum row 19, 10 between the
// boxes, 1 dp border + 16 padding), label 紀錄清單 17 between two gaps of 12.

/** The label 紀錄清單 (frame layer 紀錄清單 標題). */
val TEAL_FINANCE_MONTH_LABEL_HEIGHT: Dp = 17.dp

/** The card border and padding, on each side: record card 1 + 12 vertical (and 1 + 16 horizontal), table card 1 + 16. */
val TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL: Dp = 13.dp
val TEAL_FINANCE_MONTH_TABLE_PADDING: Dp = 17.dp

/** Record card: title line, summary line (date, account, 商店 … · 備註 …), and the gap between the boxes of the text group. */
val TEAL_FINANCE_MONTH_TITLE_LINE: Dp = 19.dp
val TEAL_FINANCE_MONTH_SUMMARY_LINE: Dp = 17.dp
val TEAL_FINANCE_MONTH_RECORD_GAP: Dp = 4.dp

/** Category table: header row (分類, 金額), category row and sum row, the divider, and the gap between the boxes. */
val TEAL_FINANCE_MONTH_TABLE_HEADER_LINE: Dp = 17.dp
val TEAL_FINANCE_MONTH_TABLE_ROW_LINE: Dp = 19.dp
val TEAL_FINANCE_MONTH_TABLE_DIVIDER: Dp = 1.dp
val TEAL_FINANCE_MONTH_TABLE_GAP: Dp = 10.dp

/** Height of a record card with [summaryLines] summary lines (3 for a record, 2 for a transfer, which has no account line): 132 / 111. */
fun tealFinanceMonthRecordCardHeight(summaryLines: Int): Dp =
    TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL * 2 + TEAL_FINANCE_MONTH_TITLE_LINE + TEAL_FINANCE_MONTH_RECORD_GAP +
        tealFinanceCategoryTagHeight() + (TEAL_FINANCE_MONTH_RECORD_GAP + TEAL_FINANCE_MONTH_SUMMARY_LINE) * summaryLines

/** Height of a category table with [categoryRows] category rows: 178 for two rows, 149 for one. */
fun tealFinanceMonthTableCardHeight(categoryRows: Int): Dp =
    TEAL_FINANCE_MONTH_TABLE_PADDING * 2 + TEAL_FINANCE_MONTH_TITLE_LINE +
        (TEAL_FINANCE_MONTH_TABLE_GAP + TEAL_FINANCE_MONTH_TABLE_HEADER_LINE) +
        (TEAL_FINANCE_MONTH_TABLE_GAP + TEAL_FINANCE_MONTH_TABLE_ROW_LINE) * categoryRows +
        (TEAL_FINANCE_MONTH_TABLE_GAP + TEAL_FINANCE_MONTH_TABLE_DIVIDER) +
        (TEAL_FINANCE_MONTH_TABLE_GAP + TEAL_FINANCE_MONTH_TABLE_ROW_LINE)

/**
 * The outline tag of a record card and the state tag of a category or store card (frames 102:186, 29:23, 90:49): 20 high, and 9 from
 * the outer edge to the text on each side. The 1 dp border of Compose takes no space of its own, so the padding is the whole 9.
 * The height is a minimum: at a larger font scale the tag grows with its text and the outline stays around it.
 */
val TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL: Dp = 9.dp
val TEAL_FINANCE_OUTLINE_TAG_MIN_HEIGHT: Dp = 20.dp

/** Outer width of an outline tag whose text is [textWidth] wide: 支出 (24) is 42, 明細 3 (34) is 52, a three-character state (36) is 54. */
fun tealFinanceOutlineTagWidth(textWidth: Dp): Dp = textWidth + TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL * 2

/** The outline of a tag: 1 wide (frames 102:2, 102:186, 29:23). */
val TEAL_FINANCE_OUTLINE_TAG_BORDER: Dp = 1.dp

// Month list, more values of the Figma metadata of frame 102:186.

/** Space around the items of the month list (content x 16, switcher y 16) and between them (the label 紀錄清單 too). */
val TEAL_FINANCE_MONTH_LIST_PADDING: Dp = 16.dp
val TEAL_FINANCE_MONTH_LIST_GAP: Dp = 12.dp

/** Record card: 1 dp border + 16 to the text on each side, 12 between the summary column and the amount column. */
val TEAL_FINANCE_MONTH_RECORD_PADDING_HORIZONTAL: Dp = 17.dp
val TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP: Dp = 12.dp

/** Record card: 6 between two tags, 2 between two amount lines. */
val TEAL_FINANCE_MONTH_TAG_GAP: Dp = 6.dp
val TEAL_FINANCE_MONTH_AMOUNT_GAP: Dp = 2.dp

/** Record card: the line box of the first amount (18 bold) and of the amount in of a transfer (16 medium). */
val TEAL_FINANCE_MONTH_AMOUNT_LINE: Dp = 22.dp
val TEAL_FINANCE_MONTH_TRANSFER_IN_LINE: Dp = 19.dp

/** Category table: the category column is 196 of the row of 324; the amount takes the rest, at the end. */
val TEAL_FINANCE_MONTH_TABLE_LABEL_WIDTH: Dp = 196.dp
val TEAL_FINANCE_MONTH_TABLE_ROW_WIDTH: Dp = 324.dp

/** The weight of the category column of a table row: 196 / 324. */
fun tealFinanceMonthTableLabelShare(): Float = TEAL_FINANCE_MONTH_TABLE_LABEL_WIDTH / TEAL_FINANCE_MONTH_TABLE_ROW_WIDTH

/** Month switcher (frame layer 月份切換器): a pill of 118 x 40, icons of 20 at 5 from each edge, the month in a line of 19. */
val TEAL_FINANCE_MONTH_SWITCHER_HEIGHT: Dp = 40.dp
val TEAL_FINANCE_MONTH_SWITCHER_MIN_WIDTH: Dp = 118.dp
val TEAL_FINANCE_MONTH_SWITCHER_ICON: Dp = 20.dp
val TEAL_FINANCE_MONTH_SWITCHER_ICON_INSET: Dp = 5.dp
val TEAL_FINANCE_MONTH_SWITCHER_TEXT_LINE: Dp = 19.dp

/** The touch box of an arrow of the switcher is 24 wide; the icon is centred in it. */
val TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH: Dp = 24.dp

/** The horizontal padding of the switcher that puts each icon [TEAL_FINANCE_MONTH_SWITCHER_ICON_INSET] from the outer edge: 3. */
fun tealFinanceMonthSwitcherPadding(): Dp =
    TEAL_FINANCE_MONTH_SWITCHER_ICON_INSET - (TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH - TEAL_FINANCE_MONTH_SWITCHER_ICON) / 2
