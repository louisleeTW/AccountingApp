package com.accountingapp.app.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Values of the card add and edit form (frames 200:28 to 202:363 of the credit card design). Every value comes from the frame node named in its comment.

/** The page content: 16 around it and 16 between two fields (node 200:33). */
val TEAL_FINANCE_CARD_FORM_PADDING: Dp = 16.dp
val TEAL_FINANCE_CARD_FORM_GAP: Dp = 16.dp

/** The spinner at the end of a pick field while the options load: a 13.7 ring in a 24 container (nodes 202:238, 202:262). Shared by the card form and the payment form (`PickSheetField`). */
val TEAL_FINANCE_CARD_FORM_PICK_SPINNER = SpinnerKind.K6

/** The spinner in the white circle of the loading area of an edit form (frame 202:148) and of the saving mask (frame 200:623). */
val TEAL_FINANCE_CARD_FORM_BUSY_SPINNER = SpinnerKind.K1

/** The space between the end of the error box and its text, and the box itself (node 202:283: 16 at the start, 8 at the end, 8 above and below). Shared by the card form and the payment form (`OptionsReadErrorBox`). */
val TEAL_FINANCE_CARD_FORM_ERROR_PADDING_START: Dp = 16.dp
val TEAL_FINANCE_CARD_FORM_ERROR_PADDING_END: Dp = 8.dp
val TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL: Dp = 8.dp

/** The text 重試 in the error box has 12 at each side (node 202:285). Shared by the card form and the payment form (`OptionsReadErrorBox`). */
val TEAL_FINANCE_CARD_FORM_RETRY_PADDING: Dp = 12.dp

/** The title of a group in the reward account sheet: 14 Medium (node 200:319). */
fun tealFinanceSheetGroupTitleStyle(typography: Typography): TextStyle = typography.labelLarge

/** The hint under the bound account field and its link: the hint line 18, then 4, then the link line 21 (nodes 202:338, 202:340; the column has a gap of 4). */
val TEAL_FINANCE_CARD_FORM_HINT_BLOCK = HintBlockStyle(hintLine = 18.dp, gap = 4.dp, linkLine = 21.dp)
