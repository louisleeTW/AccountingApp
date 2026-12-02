package com.accountingapp.presentation

/**
 * The two looks of the snackbar. Each screen follows its own approved frame: the recurring rule list and form draw radius 8
 * with white text ([RECURRING], frames 40:40 to 49:1976), every other screen draws radius 12 with the inverse text
 * ([STANDARD], frames 24:386 to 52:274).
 */
enum class SnackbarStyle { STANDARD, RECURRING }

/**
 * How the snackbar of a page is drawn: its [style], and [bottomOffsetDp] (dp). The offset is counted from the top of the
 * bottom navigation bar on a tab page, and from the bottom edge of the screen (plus the system inset) on any other page.
 */
data class SnackbarPlacement(val style: SnackbarStyle, val bottomOffsetDp: Int)

/** Side margin of the snackbar (all 45 frames: x = 16 in a 390 wide frame). */
const val SNACKBAR_SIDE_MARGIN_DP = 16

/**
 * The placement of the snackbar of [page]:
 * - a tab page: 16 above the bottom navigation bar (frames 24:386 and the others; the 預算 frames give 15, the app takes 16);
 * - the record form: 96 above the screen bottom, above the button row (52:274);
 * - the points account page: 96 above the screen bottom, above the button row 增加 and 減少 (frames 214:591, 215:641, 215:1712);
 * - the card page: 16 above the screen bottom (frames 199:125, 199:186 and the others: the card page has no bottom bar and no button row at the bottom);
 * - the recurring rule form: 72 above the screen bottom, above the button row (40:1722; frames 49:1908 and 49:1976 give 16,
 *   which would cover the buttons);
 * - the recurring rule list: 16 above the screen bottom (40:40 and the others);
 * - the card form: 72 above the screen bottom, above the button row (frames 200:679 and 200:732: the bottom edge is 772 of 844);
 * - the payment add form: 72 above the screen bottom, above the button row (frames 202:1200 and 202:1245: the bottom edge is 772 of 844);
 * - the payment edit form: 128 above the screen bottom, above the button 刪除 and the button row (no frame shows a snackbar on it: the add form's
 *   16 gap above the buttons, applied to the 40 + 16 + 40 high button block of frame 202:1005);
 * - the account form has no frame with a snackbar: it takes the 16 of the other pages without a bottom bar.
 */
fun snackbarPlacement(page: PageKind): SnackbarPlacement = when (page) {
    PageKind.Home, PageKind.AccountList, PageKind.CategoryList, PageKind.MonthList, PageKind.Budget ->
        SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 16)
    PageKind.AccountForm, PageKind.CardPage -> SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 16)
    PageKind.RecordForm, PageKind.PointsAccount -> SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 96)
    PageKind.RecurringList -> SnackbarPlacement(SnackbarStyle.RECURRING, bottomOffsetDp = 16)
    PageKind.RecurringForm -> SnackbarPlacement(SnackbarStyle.RECURRING, bottomOffsetDp = 72)
    PageKind.CardForm, PageKind.PaymentForm -> SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 72)
    PageKind.PaymentEditForm -> SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 128)
}
