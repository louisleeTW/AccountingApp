package com.accountingapp.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Values of the payment add and edit form (frames 202:584 to 204:874 of the credit card design). Every value comes from the frame node named in its comment.

/** The page content: 16 around it and 16 between two fields (nodes 202:589, 202:1010): the values of the card form and of the other forms. */
val TEAL_FINANCE_PAYMENT_FORM_PADDING: Dp = TEAL_FINANCE_CARD_FORM_PADDING
val TEAL_FINANCE_PAYMENT_FORM_GAP: Dp = TEAL_FINANCE_FORM_FIELD_GAP

/** The read-only field of the card (nodes 202:591, 202:1012): the border of 1 and the corner of the other fields, filled with the border colour. */
val TEAL_FINANCE_PAYMENT_CARD_FIELD_BORDER: Dp = 1.dp
val TEAL_FINANCE_PAYMENT_CARD_FIELD_PADDING: Dp = 16.dp

/** The fill of the read-only field of the card: the `border` colour of the theme (node 202:591 `bg-[var(--border)]`). */
fun tealFinancePaymentCardFieldFill(scheme: ColorScheme): Color = tealFinanceFieldOutlineColor(scheme)
