package com.accountingapp.app.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Layout values of the card page and of the card rows of the account list (frames 198:29, 198:171, 198:234, 198:293, 218:281).
// Every value is in dp and comes from the frame node named in its comment.

/** The space between the parts of the card page content and its side margin (frame node 198:41: padding 16, gap 12). */
val TEAL_FINANCE_CARD_PAGE_PADDING: Dp = 16.dp
val TEAL_FINANCE_CARD_PAGE_GAP: Dp = 12.dp

/** The space between the edge of the header card or of a record card and its text: 16 and the 1 dp border (frame nodes 198:42, 198:64). */
val TEAL_FINANCE_CARD_PAGE_HEADER_PADDING: Dp = 17.dp
val TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_HORIZONTAL: Dp = 17.dp
val TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_VERTICAL: Dp = 13.dp

/** The line boxes of the header card: the name 30 (node 198:44), the labels 21 (198:46), the values 24 (198:47). */
val TEAL_FINANCE_CARD_PAGE_NAME_LINE: Dp = 30.dp
val TEAL_FINANCE_CARD_PAGE_LABEL_LINE: Dp = 21.dp
val TEAL_FINANCE_CARD_PAGE_VALUE_LINE: Dp = 24.dp

/** The space between the label of the unpaid amount and the amount (node 198:49), and between the name and the tag (node 198:245). */
val TEAL_FINANCE_CARD_PAGE_UNPAID_GAP: Dp = 2.dp
val TEAL_FINANCE_CARD_PAGE_NAME_GAP: Dp = 8.dp

/** The space between the label and the value of a detail line of the header card, when the value gives way (ellipsis) beside the label. */
val TEAL_FINANCE_CARD_PAGE_LABEL_VALUE_GAP: Dp = 8.dp

/** The space between the date and the type tag on the first line of a record card (node 198:64). */
val TEAL_FINANCE_CARD_PAGE_RECORD_DATE_TAG_GAP: Dp = 8.dp

/** The space between two items of the bar of the card page: back arrow and title, and the two icons at the end (node 198:30). */
val TEAL_FINANCE_CARD_PAGE_BAR_END_PADDING: Dp = 8.dp
val TEAL_FINANCE_CARD_PAGE_BAR_ICON_GAP: Dp = 16.dp

/** The tag 已封存 next to the name: 54 x 22 for three characters, the text line 18 with 9 and 2 around it (node 198:247). */
val TEAL_FINANCE_CARD_PAGE_TAG_PADDING_VERTICAL: Dp = 2.dp

/** The type tag of a record card is 22 high (node 198:68). */
val TEAL_FINANCE_CARD_PAGE_TYPE_TAG_HEIGHT: Dp = 22.dp

/** The space between the title line of a record card and its summary (node 198:65), and between the summary column and the amount (198:64). */
val TEAL_FINANCE_CARD_PAGE_RECORD_LINE_GAP: Dp = 4.dp
val TEAL_FINANCE_CARD_PAGE_RECORD_COLUMN_GAP: Dp = 12.dp

/** The line boxes of a record card: the date 24, the summary 21, the foreign amount 21, the amount 27 (nodes 198:67, 198:70, 198:223, 198:72). */
val TEAL_FINANCE_CARD_PAGE_RECORD_TITLE_LINE: Dp = 24.dp
val TEAL_FINANCE_CARD_PAGE_RECORD_SUMMARY_LINE: Dp = 21.dp
val TEAL_FINANCE_CARD_PAGE_RECORD_AMOUNT_LINE: Dp = 27.dp

/** The empty card: the text line 24 with 32 above and below, and the border (node 198:319, 90 high). */
val TEAL_FINANCE_CARD_PAGE_EMPTY_PADDING_VERTICAL: Dp = 33.dp

/** The card rows under an account (node 218:313): 16 in from the account card, radius 12, 12 and 1 above and below the text. */
val TEAL_FINANCE_CARD_ROW_INDENT: Dp = 16.dp
val TEAL_FINANCE_CARD_ROW_PADDING_HORIZONTAL: Dp = 17.dp
val TEAL_FINANCE_CARD_ROW_PADDING_VERTICAL: Dp = 13.dp

/** The space between the account card and its card rows (node 218:299). */
val TEAL_FINANCE_CARD_ROW_GROUP_GAP: Dp = 8.dp

/** The line boxes of a card row: the name and the amount 24, the label of the amount 21, the second line 18 (nodes 218:316, 218:318, 269:34). */
val TEAL_FINANCE_CARD_ROW_NAME_LINE: Dp = 24.dp
val TEAL_FINANCE_CARD_ROW_LABEL_LINE: Dp = 21.dp
val TEAL_FINANCE_CARD_ROW_BILLING_LINE: Dp = 18.dp
val TEAL_FINANCE_CARD_ROW_LINE_GAP: Dp = 2.dp
val TEAL_FINANCE_CARD_ROW_ITEM_GAP: Dp = 8.dp
val TEAL_FINANCE_CARD_ROW_BILLING_GAP: Dp = 4.dp

/** The unpaid amount of the header card: 32 Bold on a 48 high line (frame node 198:51); `headlineLarge` of the theme has this size, weight, and line height. */
fun tealFinanceCardUnpaidTextStyle(typography: Typography): TextStyle = typography.headlineLarge

/** The unpaid amount of a card row: 16 Bold (frame node 218:319), the weight of an amount line of the other cards. */
fun tealFinanceCardRowAmountTextStyle(typography: Typography): TextStyle = typography.titleSmall.copy(fontWeight = FontWeight.Bold)

/** 本期應繳 and 未出帳 of a card row: the amounts 12 Bold, the labels 12 Regular (frame nodes 269:37, 269:40). */
fun tealFinanceCardRowBillingAmountTextStyle(typography: Typography): TextStyle = typography.bodySmall.copy(fontWeight = FontWeight.Bold)
