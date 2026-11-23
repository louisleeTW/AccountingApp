package com.accountingapp.presentation

/**
 * The dialogs that are open, by a key of each dialog, in the order in which they opened: the last key is the top dialog.
 *
 * A dialog is its own window. The page (status bar area, top bar, content, bottom bar) is in the window of the activity,
 * below every dialog window, so only a dialog window can dim the whole screen. The top dialog window dims (window dim
 * behind it), and the snackbar is drawn by the top dialog in a window above that dim while a dialog is open.
 */
data class OpenDialogs(val keys: List<Int>) {
    /** The open dialogs after the dialog [key] opens; it is then the top dialog. */
    fun afterOpen(key: Int): OpenDialogs = OpenDialogs(keys - key + key)

    /** The open dialogs after the dialog [key] closes; a key that is not open changes nothing. */
    fun afterClose(key: Int): OpenDialogs = if (key in keys) OpenDialogs(keys - key) else this

    companion object {
        /** No dialog is open. */
        val NONE = OpenDialogs(emptyList())
    }
}

/** True while at least one dialog is open: the page behind the dialogs is then dimmed. */
fun pageIsDimmed(open: OpenDialogs): Boolean = open.keys.isNotEmpty()

/** Dim amount of the page behind every dialog: black at 0.40 (frame nodes 24:1098, 49:2046, 19:469). */
const val DIALOG_DIM_AMOUNT = 0.4f

/**
 * The window dim of the dialog [key]: [DIALOG_DIM_AMOUNT] for the top dialog, and for a dialog that is not registered yet
 * (it opens now and becomes the top dialog, so the dim has no gap at the open); 0 for a dialog under another dialog, so
 * the page is dimmed once. [open] is null outside the app root, where each dialog dims by itself.
 */
fun dialogWindowDimAmount(open: OpenDialogs?, key: Int): Float = when {
    open == null -> DIALOG_DIM_AMOUNT
    key !in open.keys || open.keys.last() == key -> DIALOG_DIM_AMOUNT
    else -> 0f
}

/** True while no dialog is open: the snackbar host of the page shows the snackbar. */
fun pageShowsSnackbar(open: OpenDialogs): Boolean = open.keys.isEmpty()

/**
 * True when the dialog [key] is the top dialog: it shows the snackbar, in a window above its dim. Exactly one host shows
 * the snackbar at a time (the page or the top dialog), so a message shows once.
 */
fun dialogShowsSnackbar(open: OpenDialogs, key: Int): Boolean = open.keys.lastOrNull() == key

/** A position in the coordinates of a window, in pixels. */
data class WindowPosition(val x: Int, val y: Int)

/**
 * The top left corner, in the window of a dialog, of a snackbar [snackbarHeight] high that is at the place of the page
 * snackbar: its left edge at [slotLeftOnScreen] and its bottom edge at [slotBottomOnScreen] (the slot of the page snackbar
 * on the screen). The window of the dialog starts at [windowLeftOnScreen], [windowTopOnScreen] on the screen.
 */
fun dialogSnackbarPosition(
    slotLeftOnScreen: Int,
    slotBottomOnScreen: Int,
    windowLeftOnScreen: Int,
    windowTopOnScreen: Int,
    snackbarHeight: Int,
): WindowPosition = WindowPosition(
    x = slotLeftOnScreen - windowLeftOnScreen,
    y = slotBottomOnScreen - windowTopOnScreen - snackbarHeight,
)
