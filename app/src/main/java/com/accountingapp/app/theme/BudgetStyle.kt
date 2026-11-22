package com.accountingapp.app.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
