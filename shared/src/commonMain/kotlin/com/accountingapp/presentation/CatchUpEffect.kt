package com.accountingapp.presentation

/**
 * The pages of the app, for the decision of what the end of a catch-up does (首頁總覽-首頁, 補建週期紀錄).
 * [reloadsAfterCatchUp] is true for a list or overview page and false for a form.
 */
enum class PageKind(val reloadsAfterCatchUp: Boolean) {
    Home(true),
    AccountList(true),
    CategoryList(true),
    MonthList(true),
    Budget(true),
    RecurringList(true),
    PointsAccount(true),
    CardPage(true),
    AccountForm(false),
    RecordForm(false),
    RecurringForm(false),
    CardForm(false),
    /** The add form of a payment (one button row at the bottom). */
    PaymentForm(false),
    /** The edit form of a payment (the button 刪除 above the button row). */
    PaymentEditForm(false),
}

/**
 * What the screen does at the end of a run: show [message] (an error when [isError]) on the page that is open, and read
 * the page again when [reload]. [reloadWhenDialogCloses] is true when the page should read again but a dialog of it is
 * open: the dialog keeps its input, and the page reads when it closes (see [CatchUpReloadHold]).
 */
data class CatchUpEffect(
    val message: String?,
    val isError: Boolean,
    val reload: Boolean,
    val reloadWhenDialogCloses: Boolean = false,
)

/**
 * The message shows on every page. A page reads again only when the run generated records, the page is a list or an
 * overview page, and no dialog of it is open. A form never reads again.
 */
fun catchUpEffect(page: PageKind, dialogOpen: Boolean, outcome: CatchUpOutcome): CatchUpEffect {
    val wantsReload = outcome.reload && page.reloadsAfterCatchUp
    return CatchUpEffect(
        message = outcome.message,
        isError = outcome.isError,
        reload = wantsReload && !dialogOpen,
        reloadWhenDialogCloses = wantsReload && dialogOpen,
    )
}

/** Remembers a reload that a dialog held back, and says when the dialog closes that the page reads now. */
class CatchUpReloadHold {
    private var pending = false

    /** The end of a run on [page]; remembers the reload when a dialog holds it back. */
    fun onOutcome(page: PageKind, dialogOpen: Boolean, outcome: CatchUpOutcome): CatchUpEffect =
        catchUpEffect(page, dialogOpen, outcome).also { if (it.reloadWhenDialogCloses) pending = true }

    /** The dialog of the page opened or closed. True when it closed and a held reload waits: the page reads now, once. */
    fun onDialogChanged(open: Boolean): Boolean {
        if (open || !pending) return false
        pending = false
        return true
    }
}
