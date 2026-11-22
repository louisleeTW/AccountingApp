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
