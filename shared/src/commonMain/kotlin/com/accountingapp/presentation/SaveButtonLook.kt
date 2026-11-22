package com.accountingapp.presentation

/**
 * How the 儲存 button of a form or a dialog is drawn, and whether it takes a tap.
 * [SAVING] keeps the normal colours (the frames draw 儲存 green under the saving mask) but takes no tap.
 */
enum class SaveButtonLook(val takesTap: Boolean, val drawnDisabled: Boolean) {
    ENABLED(takesTap = true, drawnDisabled = false),
    DISABLED(takesTap = false, drawnDisabled = true),
    SAVING(takesTap = false, drawnDisabled = false),
}

/** The look of 儲存: [saving] wins, then [canSave] (the form is valid and filled). */
fun saveButtonLook(canSave: Boolean, saving: Boolean): SaveButtonLook = when {
    saving -> SaveButtonLook.SAVING
    canSave -> SaveButtonLook.ENABLED
    else -> SaveButtonLook.DISABLED
}
