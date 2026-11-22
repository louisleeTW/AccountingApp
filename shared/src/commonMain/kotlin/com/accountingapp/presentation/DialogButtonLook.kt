package com.accountingapp.presentation

/**
 * How the two buttons of a dialog (取消 and 確認) are drawn and whether they take a tap. While the write of the dialog
 * runs ([BUSY]) both take no tap; each dialog draws its own look for that state (the frames differ).
 */
enum class DialogButtonLook(val takesTap: Boolean, val drawnBusy: Boolean) {
    READY(takesTap = true, drawnBusy = false),
    BUSY(takesTap = false, drawnBusy = true),
}

/** The look of the buttons of a dialog: [BUSY] while its write runs, else [READY]. */
fun dialogButtonLook(writeRuns: Boolean): DialogButtonLook = if (writeRuns) DialogButtonLook.BUSY else DialogButtonLook.READY
