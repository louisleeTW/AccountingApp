package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_VALUE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_PAYMENT_CARD_FIELD_BORDER
import com.accountingapp.app.theme.TEAL_FINANCE_PAYMENT_CARD_FIELD_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_PAYMENT_FORM_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_PAYMENT_FORM_PADDING
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceFieldLabelColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinancePaymentCardFieldFill
import com.accountingapp.app.theme.tealFinanceTextFieldMinHeight
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.FormCancelResult
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.PaymentDeleteOutcome
import com.accountingapp.presentation.PaymentField
import com.accountingapp.presentation.PaymentFormEntry
import com.accountingapp.presentation.PaymentFormModel
import com.accountingapp.presentation.PaymentFormOrigin
import com.accountingapp.presentation.PaymentFormTexts
import com.accountingapp.presentation.PaymentFormView
import com.accountingapp.presentation.PaymentOptionsRead
import com.accountingapp.presentation.PaymentSaveOutcome
import com.accountingapp.presentation.PaymentSaveRequest
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.paymentFormReturnPage
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope

/**
 * The rows of the form, from the top (the order of the frames 202:584 and 202:1105). The error box of a failed options read is above the card.
 */
internal enum class PaymentFormRow { OptionsError, Card, Amount, Date, Account, Note }

internal fun paymentFormRows(view: PaymentFormView): List<PaymentFormRow> = buildList {
    if (view.optionsError != null) add(PaymentFormRow.OptionsError)
    add(PaymentFormRow.Card)
    add(PaymentFormRow.Amount)
    add(PaymentFormRow.Date)
    add(PaymentFormRow.Account)
    add(PaymentFormRow.Note)
}

/** The area under the bar: the spinner while the payment of an edit is read, the form, or nothing (a form before its model exists). */
internal enum class PaymentFormArea { Loading, Form, Blank }

/**
 * What the form draws for a state (frames 202:584, 202:1005, 202:1050, 202:1152, 204:28, 204:139, 204:874): the title of the bar, the area
 * under it, whether the button row shows (the loading frame of an edit has none) and 刪除 above it (an edit only), whether the mask of a
 * save covers the whole screen, and which of the three dialogs shows.
 */
internal data class PaymentFormParts(
    val title: String,
    val area: PaymentFormArea,
    val showsButtons: Boolean,
    val showsDelete: Boolean,
    val showsSavingMask: Boolean,
    val showsDiscardDialog: Boolean,
    val showsMinimumDialog: Boolean,
    val showsDeleteDialog: Boolean,
    /** The reminder for a reconciled month (frames 204:84, 204:252). */
    val showsReconciledDialog: Boolean = false,
)

internal fun paymentFormParts(view: PaymentFormView?, entry: PaymentFormEntry): PaymentFormParts {
    val title = PaymentFormModel.titleFor(entry)
    if (view == null) {
        return PaymentFormParts(title, if (entry is PaymentFormEntry.Edit) PaymentFormArea.Loading else PaymentFormArea.Blank, false, false, false, false, false, false)
    }
    val area = if (view.entryLoading) PaymentFormArea.Loading else PaymentFormArea.Form
    return PaymentFormParts(
        title = title,
        area = area,
        showsButtons = area == PaymentFormArea.Form,
        showsDelete = area == PaymentFormArea.Form && view.showsDelete,
        showsSavingMask = view.saving,
        showsDiscardDialog = view.discardDialogOpen,
        showsMinimumDialog = view.minimumDialog != null,
        // Frame 204:252 draws the form and the reminder only: the delete dialog stays open in the model and shows again after 返回.
        showsDeleteDialog = view.deleteDialog != null && view.reconciledDialog == null,
        showsReconciledDialog = view.reconciledDialog != null,
    )
}

/** What the account field draws at its end: the loading ring while the options are read, else the arrow (frames 202:1060, 202:584). */
internal fun paymentPickTrailing(view: PaymentFormView): PickTrailing = if (view.optionsLoading) PickTrailing.Spinner else PickTrailing.Arrow

/** A row of the account sheet (frame 202:808) with the mark of the chosen one. */
internal data class PaymentAccountOption(val id: String, val label: String, val selected: Boolean)

internal fun paymentAccountOptions(view: PaymentFormView): List<PaymentAccountOption> =
    view.accountOptions.map { PaymentAccountOption(it.id, it.label, it.id == view.form.accountId) }

/** The text of the account field: the name of the chosen account, or empty (the placeholder shows). */
internal fun paymentAccountValue(view: PaymentFormView): String = view.accountLabel.orEmpty()

/**
 * How the form ends. [message] shows as a snackbar on the page that shows next ([isError] picks the look); [returnTo] is the page that shows
 * after the form (the card page, or the month list of an edit that the month list opened); [reload] is true when that page reads again.
 */
internal data class PaymentFormLeave(val message: String?, val isError: Boolean, val returnTo: PaymentFormOrigin, val reload: Boolean)

/** The page that shows after the form (信用卡-繳款.md 情境: 返回進入此頁前的頁面並重新載入). */
internal sealed class PaymentFormDestination {
    data class CardPage(val cardId: String) : PaymentFormDestination()
    data class MonthList(val month: YearMonth) : PaymentFormDestination()
}

internal fun paymentFormDestination(returnTo: PaymentFormOrigin, cardId: String): PaymentFormDestination = when (returnTo) {
    PaymentFormOrigin.CardPage -> PaymentFormDestination.CardPage(cardId)
    is PaymentFormOrigin.MonthList -> PaymentFormDestination.MonthList(returnTo.month)
}

/** The kind of the page for the decision of `:shared` about the snackbar and the catch-up: the edit form has 刪除 above the button row. */
internal fun paymentFormPageKind(entry: PaymentFormEntry): PageKind =
    if (entry is PaymentFormEntry.Edit) PageKind.PaymentEditForm else PageKind.PaymentForm

/**
 * What the form draws: the [PaymentFormView] that the model hands out. The model is a plain object that Compose cannot observe, so [publish]
 * takes a new immutable view after every call of the model into a `mutableStateOf` value; the composables get that value, so Compose
 * compares it and redraws what changed (a view that is equal draws nothing).
 */
internal class PaymentFormScreenState {
    var view by mutableStateOf<PaymentFormView?>(null)
        private set

    fun publish(model: PaymentFormModel?) {
        view = model?.view()
    }
}

/**
 * Every handler of the form: what an edit of a field, a tap on a button, or a dialog action does. The composable only passes these handlers
 * on, and a test runs the same handlers. A handler calls the model, puts the new view on the [screen], and runs the reads and the write in
 * [runner] (off the main thread). The form ends once, through [onLeave].
 */
internal class PaymentFormScreenActions(
    private val screen: PaymentFormScreenState,
    scope: CoroutineScope,
    private val runner: BlockingRunner,
    entry: PaymentFormEntry,
    origin: PaymentFormOrigin,
    private val onMessage: (String, Boolean) -> Unit,
    private val onLeave: (PaymentFormLeave) -> Unit,
) {
    private var model: PaymentFormModel? = null
    private var left = false

    /** The page that a form that leaves without a result returns to. */
    private val returnPage = paymentFormReturnPage(entry, origin)

    private val guard = GuardedLaunch(scope) { onMessage(QUERY_FAILED_MESSAGE, true) }

    private fun leave(leave: PaymentFormLeave) {
        if (left) return
        left = true
        onLeave(leave)
    }

    private fun leaveWithoutResult() = leave(PaymentFormLeave(null, false, returnPage, reload = false))

    /**
     * Enters the form: [create] makes the model (it opens the database); an add shows its blank form at once and an edit shows the loading area;
     * then the entry is read (a payment that is gone, or a failed read, ends the form with its message) and the options load. An error that no
     * model caught ends the form with the query failure.
     */
    suspend fun enter(create: suspend () -> PaymentFormModel) {
        try {
            val m = model ?: create().also { model = it }
            m.open()
            screen.publish(m)
            val exit = m.finishEntryRead(runner.run { m.readEntry() })
            if (exit != null) {
                leave(PaymentFormLeave(exit.message, true, exit.returnTo, exit.reload))
                return
            }
            screen.publish(m)
            loadOptions(m)
        } catch (e: Exception) {
            rethrowCancellation(e)
            if (model == null) leave(PaymentFormLeave(QUERY_FAILED_MESSAGE, true, returnPage, reload = false)) else onMessage(QUERY_FAILED_MESSAGE, true)
        }
    }

    private suspend fun loadOptions(m: PaymentFormModel) {
        val read = try {
            runner.run { m.readOptions() }
        } catch (e: Exception) {
            rethrowCancellation(e)
            PaymentOptionsRead.Failed
        }
        m.finishOptionsRead(read)
        screen.publish(m)
    }

    private fun edit(block: PaymentFormModel.() -> Unit) {
        val m = model ?: return
        m.block()
        screen.publish(m)
    }

    fun setAmount(text: String) = edit { setAmount(text) }

    /** The focus left the amount field: its required message can show when it is empty. */
    fun touchAmount() = edit { touch(PaymentField.Amount) }

    fun setDate(date: CalendarDate) = edit { setDate(date) }

    fun selectAccount(id: String) = edit { selectAccount(id) }

    /** The user opened the account sheet and left it without a choice (the sheet was dismissed). */
    fun touchAccount() = edit { touch(PaymentField.Account) }

    fun setNote(text: String) = edit { setNote(text) }

    /** The tap on 重試 of the error box: the options load again. */
    fun retry() {
        val m = model ?: return
        if (!m.tapRetry()) return
        screen.publish(m)
        guard.launch { loadOptions(m) }
    }

    /** The tap on 取消, on `arrow_back`, or the system back key. */
    fun cancel() {
        val m = model ?: return leaveWithoutResult()
        when (m.tapCancel()) {
            FormCancelResult.Leave -> leaveWithoutResult()
            FormCancelResult.ShowDiscardDialog -> screen.publish(m)
            FormCancelResult.Ignored -> Unit
        }
    }

    fun cancelDiscard() {
        val m = model ?: return
        m.cancelDiscard()
        screen.publish(m)
    }

    fun confirmDiscard() {
        val m = model ?: return
        if (m.confirmDiscard()) leaveWithoutResult()
    }

    /** The tap on 儲存: the mask shows first, then the write runs; a failure that stays shows its message once more for each tap. */
    fun save() {
        val m = model ?: return
        m.beginSave()?.let { runSave(m, it) }
    }

    private fun runSave(m: PaymentFormModel, request: PaymentSaveRequest) {
        screen.publish(m)
        guard.launch {
            val outcome = try {
                runner.run { m.performSave(request) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                m.saveFailedOutcome()
            }
            when (val result = m.finishSave(outcome)) {
                is PaymentSaveOutcome.Saved -> leave(PaymentFormLeave(result.message, false, result.returnTo, reload = true))
                is PaymentSaveOutcome.GoBack -> leave(PaymentFormLeave(result.message, true, result.returnTo, reload = true))
                is PaymentSaveOutcome.Stay -> {
                    screen.publish(m)
                    onMessage(result.message, true)
                }
                // The model holds the dialog that asks next; the screen draws its view.
                is PaymentSaveOutcome.ConfirmMinimum, is PaymentSaveOutcome.ConfirmReconciled -> screen.publish(m)
            }
        }
    }

    /** 返回修改 of the minimum balance dialog. */
    fun minimumBack() {
        val m = model ?: return
        m.tapMinimumBack()
        screen.publish(m)
    }

    /** 仍要儲存 of the minimum balance dialog: the dialog closes and the save runs without asking again. */
    fun minimumConfirm() {
        val m = model ?: return
        m.tapMinimumConfirm()?.let { runSave(m, it) }
    }

    /** The tap on 刪除 (an edit): the delete dialog opens. */
    fun delete() {
        val m = model ?: return
        if (m.tapDelete()) screen.publish(m)
    }

    fun cancelDelete() {
        val m = model ?: return
        if (m.cancelDelete()) screen.publish(m)
    }

    /** 確認 of the delete dialog: the mask shows first, then the delete runs. */
    fun confirmDelete() {
        val m = model ?: return
        val id = m.beginDelete() ?: return
        runDelete(m, id, reconciledConfirmed = false)
    }

    private fun runDelete(m: PaymentFormModel, id: String, reconciledConfirmed: Boolean) {
        screen.publish(m)
        guard.launch {
            val outcome = try {
                runner.run { m.performDelete(id, reconciledConfirmed) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                m.deleteFailedOutcome()
            }
            when (val result = m.finishDelete(outcome)) {
                is PaymentDeleteOutcome.Deleted -> leave(PaymentFormLeave(result.message, false, result.returnTo, reload = true))
                is PaymentDeleteOutcome.GoBack -> leave(PaymentFormLeave(result.message, true, result.returnTo, reload = true))
                // Frame 204:309: the dialog stays open and the failure shows as the snackbar above it, so the page shows the message.
                is PaymentDeleteOutcome.Failed -> {
                    screen.publish(m)
                    onMessage(result.message, true)
                }
                // The delete dialog stays open and the reminder for a reconciled month asks next; the screen draws the view of the model.
                is PaymentDeleteOutcome.ConfirmReconciled -> screen.publish(m)
            }
        }
    }

    /** 返回 of the reminder for a reconciled month: the reminder closes; after a save the form stays, after a delete the delete dialog shows again. */
    fun reconciledBack() {
        val m = model ?: return
        m.tapReconciledBack()
        screen.publish(m)
    }

    /**
     * 仍要儲存 or 仍要刪除 of the reminder: the model knows which one it asks about. A save runs with the confirmation (the mask shows first); a delete
     * runs with the confirmation on the delete dialog, which shows its mask.
     */
    fun reconciledConfirm() {
        val m = model ?: return
        val deleteId = m.tapReconciledDeleteAnyway()
        if (deleteId != null) runDelete(m, deleteId, reconciledConfirmed = true) else m.tapReconciledSaveAnyway()?.let { runSave(m, it) }
    }
}

/**
 * The add and edit form of a payment of a credit card (frames 202:584 to 204:874). Every decision (the fields, the options, the messages, the
 * save and delete scenarios, the dialogs) comes from [PaymentFormModel] of `:shared`; this code draws its view and sends the edits and taps to
 * it. [onLeave] ends the form with an optional message and the page that shows next.
 */
@Composable
internal fun PaymentFormScreen(
    app: AppContainer,
    entry: PaymentFormEntry,
    origin: PaymentFormOrigin,
    onMessage: (String, Boolean) -> Unit,
    onLeave: (PaymentFormLeave) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val latestOnLeave by rememberUpdatedState(onLeave)
    // After every change of the model the screen takes a new immutable view (see [PaymentFormScreenState]); the composables get that value.
    val screen = remember(entry, origin) { PaymentFormScreenState() }
    val actions = remember(entry, origin) {
        PaymentFormScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
            entry,
            origin,
            onMessage = { text, isError -> latestOnMessage(text, isError) },
            onLeave = { latestOnLeave(it) },
        )
    }

    LaunchedEffect(entry, origin) {
        actions.enter { app.db { PaymentFormModel(it.cardPayments, it.cards, it.accounts, it.cardUnpaid, it.balances, ::systemToday, entry, origin, it.reconciliation) } }
    }
    PaymentFormContent(entry, screen, actions)
}

/**
 * What the form draws for the view on [screen]: the bar, the area under it, the buttons, the mask of a save over the whole screen, and the three
 * dialogs; and the system back key, which does what 取消 does. A test draws it over its own [screen] and [actions].
 */
@Composable
internal fun PaymentFormContent(entry: PaymentFormEntry, screen: PaymentFormScreenState, actions: PaymentFormScreenActions) {
    BackHandler { actions.cancel() }

    val view = screen.view
    val parts = paymentFormParts(view, entry)
    Box(Modifier.fillMaxSize()) {
        PaymentFormBody(entry, screen, actions)
        // Frame 202:1152: the mask covers the whole screen, the top bar too, with the spinner in a white circle.
        if (parts.showsSavingMask) BusyScrim()
    }
    if (view != null) {
        if (parts.showsDiscardDialog) {
            FormDiscardDialog(
                title = PaymentFormTexts.DISCARD_TITLE,
                body = PaymentFormTexts.DISCARD_BODY,
                cancelLabel = PaymentFormTexts.DISCARD_CANCEL,
                confirmLabel = PaymentFormTexts.DISCARD_CONFIRM,
                onCancel = actions::cancelDiscard,
                onConfirm = actions::confirmDiscard,
            )
        }
        if (parts.showsMinimumDialog) view.minimumDialog?.let { MinimumBalanceDialog(it, onBack = actions::minimumBack, onConfirm = actions::minimumConfirm) }
        // The model holds the failure of a delete in the dialog state; the frame (204:309) draws it as the snackbar, not as a box in the dialog.
        if (parts.showsDeleteDialog) view.deleteDialog?.let { DeleteConfirmDialog(it, onCancel = actions::cancelDelete, onConfirm = actions::confirmDelete, showsError = false) }
        if (parts.showsReconciledDialog) view.reconciledDialog?.let {
            ReconciledReminderDialog(it, ReconciledReminderStyle.PAYMENT_FORM, onBack = actions::reconciledBack, onConfirm = actions::reconciledConfirm)
        }
    }
}

/** The bar, the area under it, and the buttons of the form: everything the form draws except the saving mask and the dialogs. */
@Composable
internal fun PaymentFormBody(entry: PaymentFormEntry, screen: PaymentFormScreenState, actions: PaymentFormScreenActions) {
    val view = screen.view
    val parts = paymentFormParts(view, entry)
    Column(Modifier.fillMaxSize()) {
        PageTopBar(parts.title, onBack = actions::cancel)
        when (parts.area) {
            // Frame 202:1050: the white circle with the spinner, centred under the bar, and no button row.
            PaymentFormArea.Loading -> FormLoadingArea()
            PaymentFormArea.Blank -> Unit
            PaymentFormArea.Form -> if (view != null) {
                PaymentFormFields(
                    view,
                    actions,
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(TEAL_FINANCE_PAYMENT_FORM_PADDING),
                )
                // Frame 202:1005: 刪除 is as wide as the page content, 16 above the button row (an edit only).
                if (parts.showsDelete) {
                    DrawnControlSizes {
                        FormOutlinedButton(
                            onClick = actions::delete,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = TEAL_FINANCE_PAYMENT_FORM_PADDING).heightIn(min = TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT),
                            enabled = view.deleteEnabled,
                            danger = true,
                        ) { Text(PaymentFormTexts.DELETE) }
                    }
                }
                FormButtonRow(onCancel = actions::cancel, saveLook = view.saveLook, onSave = actions::save)
            }
        }
    }
}

/**
 * Draws [content] for each of [rows]. The state of what [content] draws (the focus and the keyboard of a field) follows the row, not its
 * position: when the error box of a failed options read goes away at 重試, the rows after it keep their own state. The key is fixed
 * here, so a test of this function tests the key that the form gets. It is inline so that [content] keeps the scope of the column that
 * it is drawn in.
 */
@Composable
internal inline fun PaymentFormRowsKeyed(rows: List<PaymentFormRow>, content: @Composable (PaymentFormRow) -> Unit) {
    rows.forEach { row -> key(row) { content(row) } }
}

/** The fields, in the order of [paymentFormRows]. They draw [view], an immutable value that Compose compares; every edit goes to [actions]. */
@Composable
private fun PaymentFormFields(view: PaymentFormView, actions: PaymentFormScreenActions, modifier: Modifier) {
    val form = view.form
    Column(modifier, Arrangement.spacedBy(TEAL_FINANCE_PAYMENT_FORM_GAP)) {
        PaymentFormRowsKeyed(paymentFormRows(view)) { row ->
            when (row) {
                PaymentFormRow.OptionsError -> view.optionsError?.let { OptionsReadErrorBox(it, view.retryLabel, actions::retry) }
                PaymentFormRow.Card -> PaymentCardField(PaymentFormTexts.CARD_LABEL, view.cardName)
                PaymentFormRow.Amount -> FormTextField(
                    value = form.amountText,
                    onValueChange = actions::setAmount,
                    label = PaymentFormTexts.AMOUNT_LABEL,
                    placeholder = PaymentFormTexts.AMOUNT_PLACEHOLDER,
                    error = view.errors[PaymentField.Amount],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    valueTransformation = ThousandsSeparatorTransformation,
                    onFocusLeft = actions::touchAmount,
                )
                PaymentFormRow.Date -> DateField(
                    label = PaymentFormTexts.DATE_LABEL,
                    date = form.date,
                    onChange = { date -> date?.let(actions::setDate) },
                    clearable = false,
                    placeholder = PaymentFormTexts.DATE_PLACEHOLDER,
                    showIcon = true,
                    asSheet = true,
                )
                PaymentFormRow.Account -> PickSheetField(
                    label = PaymentFormTexts.ACCOUNT_LABEL,
                    placeholder = PaymentFormTexts.ACCOUNT_PLACEHOLDER,
                    value = paymentAccountValue(view),
                    enabled = view.accountFieldEnabled,
                    error = view.errors[PaymentField.Account],
                    trailing = paymentPickTrailing(view),
                ) { close ->
                    OptionSheet(
                        title = PaymentFormTexts.ACCOUNT_SHEET_TITLE,
                        options = paymentAccountOptions(view).map { it.id to it.label },
                        selectedId = form.accountId,
                        onDismiss = { close(); actions.touchAccount() },
                    ) { id -> close(); actions.selectAccount(id) }
                }
                PaymentFormRow.Note -> FormTextField(
                    value = form.note,
                    onValueChange = actions::setNote,
                    label = PaymentFormTexts.NOTE_LABEL,
                    placeholder = PaymentFormTexts.NOTE_PLACEHOLDER,
                    error = view.errors[PaymentField.Note],
                    singleLine = false,
                    counter = form.noteCounter,
                )
            }
        }
    }
}

/**
 * The card of the payment as a field that takes no input (nodes 202:591, 202:1012): the box of the other fields filled with the border colour,
 * the label above the name of the card.
 */
@Composable
private fun PaymentCardField(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = tealFinanceTextFieldMinHeight(singleLine = true))
            .background(tealFinancePaymentCardFieldFill(scheme), shape)
            .border(TEAL_FINANCE_PAYMENT_CARD_FIELD_BORDER, tealFinanceFieldOutlineColor(scheme), shape)
            .padding(horizontal = TEAL_FINANCE_PAYMENT_CARD_FIELD_PADDING, vertical = TEAL_FINANCE_FORM_FIELD_LAYOUT.textInset(hasError = false)),
    ) {
        Text(
            label,
            Modifier.lineBox(TEAL_FINANCE_FIELD_LABEL_LINE),
            style = MaterialTheme.typography.bodySmall,
            color = tealFinanceFieldLabelColor(scheme, hasError = false, focused = false, accentWhenFocused = false),
        )
        Text(value, Modifier.lineBox(TEAL_FINANCE_FIELD_VALUE_LINE), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
    }
}
