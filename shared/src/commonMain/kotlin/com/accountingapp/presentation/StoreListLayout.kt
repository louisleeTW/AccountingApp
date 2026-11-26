package com.accountingapp.presentation

/** The widths of the two parts of the page action row of the store list, in dp. */
data class StoreActionRowWidths(val sortFieldDp: Int, val addButtonDp: Int)

/**
 * The widths of the page action row (frames 90:2 and 90:34, drawn at 390 dp). The add button keeps its width, so its label
 * stays on one line; the sort field takes what is left, up to its width in the frame. On a narrower phone (360 dp) the sort
 * field is the part that gets narrower.
 */
object StoreListLayout {
    const val SORT_FIELD_WIDTH_DP = 220
    const val ADD_BUTTON_WIDTH_DP = 130
    const val ACTION_GAP_DP = 8

    /** [availableDp] is the width of the row: the screen width less the page padding on both sides. */
    fun actionRow(availableDp: Int): StoreActionRowWidths {
        val left = availableDp - ADD_BUTTON_WIDTH_DP - ACTION_GAP_DP
        return StoreActionRowWidths(sortFieldDp = left.coerceIn(0, SORT_FIELD_WIDTH_DP), addButtonDp = ADD_BUTTON_WIDTH_DP)
    }
}
