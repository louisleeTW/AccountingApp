package com.accountingapp.app.theme

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Layout values of the account list, the account form, its dialogs and the home page (QA round 4, part E1). Every value is
// taken from the frame node named in its comment, in dp, and the screens use these constants.
//
// Text boxes. A Compose `Text` is as high as the glyphs of its line (about 1.17 x the size for Latin text, 1.45 x for CJK text),
// not as high as its line height, so a part that the frame places by line boxes (name 24, balance 27, label 18 ...) moves with
// the text. [lineBox] and [exactLineBox] give such a text the height of its frame line box and centre it in it.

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

/** The controls inside [content] take [TEAL_FINANCE_CONTROL_HEIGHT] of layout (see there); their touch target stays 48. */
@Composable
fun DrawnControlSizes(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides TEAL_FINANCE_CONTROL_HEIGHT, content = content)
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
 * Space above and below the text group inside a field box: 9 (frame 24:875), and 10 with an error, where the 2 dp border lies one
 * more dp outside the 60 high box (frame 24:921, nodes 24:930, 24:950). Focus keeps 9: the frames draw no focus state.
 */
fun tealFinanceFieldTextInset(hasError: Boolean): Dp = if (hasError) 10.dp else 9.dp

/** Height of a one line field box: 60, and 62 with an error (frames 24:874, 24:921). */
fun tealFinanceFieldBoxHeight(hasError: Boolean): Dp =
    TEAL_FINANCE_FIELD_LABEL_LINE + TEAL_FINANCE_FIELD_VALUE_LINE + tealFinanceFieldTextInset(hasError) * 2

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

/** Height of a dialog whose body has [bodyLines] lines: 222 for three (frame 24:714) and 174 for one (frame 24:1103). */
fun tealFinanceDialogHeight(bodyLines: Int): Dp =
    TEAL_FINANCE_DIALOG_PADDING * 2 + TEAL_FINANCE_DIALOG_TITLE_LINE + TEAL_FINANCE_DIALOG_GAP +
        TEAL_FINANCE_DIALOG_BODY_LINE * bodyLines + TEAL_FINANCE_DIALOG_GAP + TEAL_FINANCE_DIALOG_BUTTON_HEIGHT

/** Body of a dialog: 16 Regular with every line at its whole line height of 24 (frame node 24:716). */
fun tealFinanceDialogBodyTextStyle(typography: Typography): TextStyle =
    typography.bodyLarge.copy(lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)

// Home page (frames 44:19, 44:92, 44:140).

/** Section label 帳戶 of the home page: 17 high (the frame line box of automatic height). */
val TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT: Dp = 17.dp
