package com.accountingapp.presentation

/** The count of open dialogs when none is open. */
const val NO_DIALOG_OPEN = 0

/** The count after a dialog opens. */
fun dialogCountAfterOpen(count: Int): Int = count + 1

/** The count after a dialog closes; it never goes below [NO_DIALOG_OPEN]. */
fun dialogCountAfterClose(count: Int): Int = (count - 1).coerceAtLeast(NO_DIALOG_OPEN)

/**
 * True while at least one dialog is open. The page behind the dialogs is then dimmed by the page itself (not by a dialog
 * window), so that a snackbar of the page draws above the dim and is not dimmed.
 */
fun pageIsDimmed(openDialogs: Int): Boolean = openDialogs > NO_DIALOG_OPEN

/** Dim amount of the page behind every dialog: black at 0.40 (frame nodes 24:1098, 49:2046, 19:469). */
const val DIALOG_DIM_AMOUNT = 0.4f

/** The dim that the page draws itself: [DIALOG_DIM_AMOUNT] while a dialog is open, else none. */
fun pageDimAmount(openDialogs: Int): Float = if (pageIsDimmed(openDialogs)) DIALOG_DIM_AMOUNT else 0f

/**
 * The dim that the window of a dialog draws: none when the page draws the dim ([pageDrawsTheDim], under the app root), so
 * that the dim does not cover the snackbar; else [DIALOG_DIM_AMOUNT].
 */
fun dialogWindowDimAmount(pageDrawsTheDim: Boolean): Float = if (pageDrawsTheDim) 0f else DIALOG_DIM_AMOUNT
