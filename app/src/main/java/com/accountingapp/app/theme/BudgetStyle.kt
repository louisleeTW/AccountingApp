package com.accountingapp.app.theme

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The budget card of the stage 2 frames (QA round 4, part C).

/** Border of a budget card (frame node 19:16: 1, inside). */
val TEAL_FINANCE_BUDGET_CARD_BORDER: Dp = 1.dp

/** Padding of a budget card inside its border (frame node 19:16). */
val TEAL_FINANCE_BUDGET_CARD_PADDING: Dp = 16.dp

/**
 * Space between the edge of a budget card and its content: the border and the padding. The frames put the content at
 * x = 17 and make the bar track 324 wide in a card of 358 (nodes 19:17, 19:28).
 */
val TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET: Dp = TEAL_FINANCE_BUDGET_CARD_BORDER + TEAL_FINANCE_BUDGET_CARD_PADDING

// Line boxes of a budget card (QA round 4, part E2; frames 19:43, 19:57, 19:16, 19:30). A text of a card is as high as its frame
// line box for any script: the name 24, the label 18, the budget and used amounts 24, the remaining amount 27.

val TEAL_FINANCE_BUDGET_TITLE_LINE: Dp = 24.dp
val TEAL_FINANCE_BUDGET_LABEL_LINE: Dp = 18.dp
val TEAL_FINANCE_BUDGET_VALUE_LINE: Dp = 24.dp
val TEAL_FINANCE_BUDGET_REMAINING_LINE: Dp = 27.dp

/** Gap between the label and its value in a summary column (value at y 20 of the column, frame 19:48). */
val TEAL_FINANCE_BUDGET_SUMMARY_GAP: Dp = 2.dp

/** Gap between the name, the summary block and the progress bar (nodes 19:44 y 17, 19:45 y 53, 19:55 y 112). */
val TEAL_FINANCE_BUDGET_CARD_GAP: Dp = 12.dp

val TEAL_FINANCE_BUDGET_BAR_HEIGHT: Dp = 8.dp

/** Height of the summary block: the column of the remaining amount decides it, 18 + 2 + 27 = 47 (node 19:45). */
fun tealFinanceBudgetSummaryHeight(): Dp =
    TEAL_FINANCE_BUDGET_LABEL_LINE + TEAL_FINANCE_BUDGET_SUMMARY_GAP + TEAL_FINANCE_BUDGET_REMAINING_LINE

/** Height of a budget card: 137 with the progress bar and 117 without it (frames 19:43, 19:57). */
fun tealFinanceBudgetCardHeight(hasBar: Boolean): Dp =
    TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET * 2 + TEAL_FINANCE_BUDGET_TITLE_LINE + TEAL_FINANCE_BUDGET_CARD_GAP +
        tealFinanceBudgetSummaryHeight() + if (hasBar) TEAL_FINANCE_BUDGET_CARD_GAP + TEAL_FINANCE_BUDGET_BAR_HEIGHT else 0.dp


/** The smallest size of a label or an amount of a budget card that does not fit its column, and the step between two sizes. */
private val TEAL_FINANCE_BUDGET_SUMMARY_MIN_TEXT_SIZE = 8.sp
private val TEAL_FINANCE_BUDGET_SUMMARY_TEXT_STEP = 0.5.sp

/** A text of the summary of a budget card draws in the size of [style], and in a smaller one when it does not fit its column. */
fun tealFinanceBudgetSummaryAutoSize(style: TextStyle): TextAutoSize =
    TextAutoSize.StepBased(
        minFontSize = TEAL_FINANCE_BUDGET_SUMMARY_MIN_TEXT_SIZE,
        maxFontSize = style.fontSize,
        stepSize = TEAL_FINANCE_BUDGET_SUMMARY_TEXT_STEP,
    )
