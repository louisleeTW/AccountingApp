package com.accountingapp.presentation

/**
 * How the two buttons of a dialog (取消 and 確認) are drawn and whether they take a tap. While the write of the dialog
 * runs ([BUSY]) both take no tap; each dialog draws its own look for that state (the frames differ).
 * [showsPressLayer]: a pressed button draws its press layer (ripple) on its fill. While the write runs it draws none, also not
 * the layer of the tap that started the write, so the fill is only the fill of the busy look (frames 24:814, 24:816).
 */
enum class DialogButtonLook(val takesTap: Boolean, val drawnBusy: Boolean, val showsPressLayer: Boolean) {
    READY(takesTap = true, drawnBusy = false, showsPressLayer = true),
    BUSY(takesTap = false, drawnBusy = true, showsPressLayer = false),
}

/** The look of the buttons of a dialog: [BUSY] while its write runs, else [READY]. */
fun dialogButtonLook(writeRuns: Boolean): DialogButtonLook = if (writeRuns) DialogButtonLook.BUSY else DialogButtonLook.READY
