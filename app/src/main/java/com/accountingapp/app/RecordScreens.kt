package com.accountingapp.app

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.material3.Typography
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.layout
import kotlin.math.ceil
import com.accountingapp.app.theme.tealFinanceNameMinWidthPx
import com.accountingapp.app.theme.TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_AMOUNT_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_AMOUNT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_LIST_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SWITCHER_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SWITCHER_ICON
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SWITCHER_MIN_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SWITCHER_TEXT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TAG_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TRANSFER_IN_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_OUTLINE_TAG_BORDER
import com.accountingapp.app.theme.tealFinanceMonthSwitcherPadding
import com.accountingapp.app.theme.tealFinanceMonthTableLabelShare
import com.accountingapp.domain.monthly.MonthlyService
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyPageState
import com.accountingapp.presentation.MonthlyScreenTexts
import com.accountingapp.presentation.RecordItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.accountingapp.app.theme.TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT
import com.accountingapp.app.theme.exactLineBox
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_HINT_BLOCK
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_ICON
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_RADIUS
import com.accountingapp.app.theme.TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.tealFinanceFormButtonGap
import com.accountingapp.app.theme.tealFinanceRecurringMarkFill
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.FieldLook
import com.accountingapp.presentation.LoadState
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.FormCancelResult
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.RecordOption
import com.accountingapp.presentation.RecordOptionsRead
import com.accountingapp.presentation.RecordRead
import com.accountingapp.presentation.RecordSaveRequest
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.FormLink
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import com.accountingapp.app.theme.TEAL_FINANCE_TOGGLE_BORDER
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_TOGGLE_OPTION_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_TOGGLE_OPTION_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_VIEW_TOGGLE_OPTION_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_VIEW_TOGGLE_OPTION_WIDTH
import com.accountingapp.app.theme.tealFinanceTypeToggleTextStyle
import com.accountingapp.app.theme.tealFinanceViewToggleTextStyle
import com.accountingapp.presentation.BarChartState
import com.accountingapp.presentation.ChartType
import com.accountingapp.presentation.ChartsBody
import com.accountingapp.presentation.LineChartState
import com.accountingapp.presentation.MonthRowKind
import com.accountingapp.presentation.MonthTap
import com.accountingapp.presentation.MonthlyChartTexts
import com.accountingapp.presentation.MonthlyChartsPageModel
import com.accountingapp.presentation.MonthlyChartsPageState
import com.accountingapp.presentation.MonthlyChartsViewModel
import com.accountingapp.presentation.MonthlyView
import com.accountingapp.presentation.MonthlyViewSwitch
import com.accountingapp.presentation.MonthlyViewSwitchState
import com.accountingapp.presentation.RingChartState
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.chartsBody
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import com.accountingapp.presentation.HomeAccount
import com.accountingapp.presentation.HomeBody
import com.accountingapp.presentation.HomePageModel
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_LABEL_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_SUMMARY_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TABLE_DIVIDER
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TABLE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TABLE_HEADER_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TABLE_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TABLE_ROW_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_TITLE_LINE
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.domain.CalendarDate
import com.accountingapp.presentation.StoreOptionsRead
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.DeleteOutcome
import com.accountingapp.presentation.HomeModel
import com.accountingapp.presentation.HomeView
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.SaveOutcome
import com.accountingapp.presentation.TotalRow
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_LOADING_CIRCLE
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_LOADING_SPINNER
import androidx.compose.foundation.shape.CircleShape
import com.accountingapp.app.theme.PickForm
import com.accountingapp.app.theme.LoadingSite
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.heightIn

/**
 * The add and edit form of a record. Every decision (options, hints, messages, the save and delete scenarios, the
 * dialogs) comes from [RecordFormModel]; this code draws its state and sends the taps to it.
 *
 * The model is a plain object that Compose cannot observe. After every change of it the screen calls
 * [RecordFormScreenState.publish], which takes a new immutable [RecordFormView] and the states of the two sheets and the add
 * store dialog into `mutableStateOf` values; the composables get those values, so Compose compares them and redraws what
 * changed: the fields, the banner, the recurring mark, the bottom sheets' options, and the dialogs.
 *
 * [onDone] leaves the form with an optional message; [onLink] leaves it for the page of a link.
 */
@Composable
fun TransactionFormScreen(
    app: AppContainer,
    editId: String?,
    onDone: (String?, Boolean) -> Unit,
    onLink: (FormLink) -> Unit,
    /** The page snackbar: the messages of the add store dialog (a failed save) show there. */
    onMessage: (String, Boolean) -> Unit = { _, _ -> },
) {
    var model by remember { mutableStateOf<RecordFormModel?>(null) }
    val source = rememberDeviceLocationSource()
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val screen = remember { RecordFormScreenState { text, isError -> latestOnMessage(text, isError) } }
    val runner = remember {
        object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T = app.db { block() }
        }
    }

    val sheets = remember { RecordFormSheetActions(screen, scope, runner) }

    fun changed() = screen.publish(model)

    /** Reads what the model still needs (the record of an edit, then the options) and applies each result. */
    suspend fun load(m: RecordFormModel) {
        if (m.needsRecordRead) {
            val read = try {
                app.db { m.readRecord() }
            } catch (e: Exception) {
                rethrowCancellation(e)
                RecordRead.Failed
            }
            val leave = m.finishRecordRead(read)
            if (leave != null) {
                onDone(leave, true)
                return
            }
            changed()
        }
        if (m.needsOptionsRead && m.state.recordLoad == LoadState.READY) {
            val read = try {
                app.db { m.readOptions() }
            } catch (e: Exception) {
                rethrowCancellation(e)
                RecordOptionsRead.Failed
            }
            m.finishOptionsRead(read)
            changed()
        }
        if (m.needsStoreOptionsRead && m.state.recordLoad == LoadState.READY) {
            val read = try {
                app.db { m.readStoreOptions() }
            } catch (e: Exception) {
                rethrowCancellation(e)
                StoreOptionsRead.Failed
            }
            m.finishStoreOptionsRead(read)
            changed()
        }
    }

    /** The click on 重試: what failed is read again. */
    fun retry(m: RecordFormModel) {
        if (m.tapRetry()) {
            changed()
            scope.launch { load(m) }
        }
    }

    /** The click on 重試 under the store field: the stores are read again. */
    fun retryStores(m: RecordFormModel) {
        if (m.tapRetryStores()) {
            changed()
            scope.launch { load(m) }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db {
                RecordFormModel(
                    it.transactions, it.accounts, it.categories, it.balances, ::systemToday, editId,
                    fetchRate = app.rateFetcher::fetch, stores = it.stores, location = source, cards = it.cards, reconciliation = it.reconciliation,
                )
            }
            m.open()
            model = m
            changed()
            load(m)
        } catch (e: Exception) {
            rethrowCancellation(e)
            // The database cannot open, so no form can show: go back with the query failure.
            onDone(QUERY_FAILED_MESSAGE, true)
        }
    }

    val m = model
    val v = screen.view
    fun cancel() {
        val current = model ?: return onDone(null, false)
        when (current.tapCancel()) {
            FormCancelResult.Leave -> onDone(null, false)
            FormCancelResult.ShowDiscardDialog -> changed()
            FormCancelResult.Ignored -> Unit
        }
    }
    BackHandler { cancel() }

    /** Runs one save of [request] off the main thread and applies its outcome. */
    fun runSave(current: RecordFormModel, request: RecordSaveRequest) {
        changed()
        scope.launch {
            val outcome = try {
                app.db { current.performSave(request) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                current.saveFailedOutcome()
            }
            when (val result = current.finishSave(outcome)) {
                is SaveOutcome.Saved -> onDone(result.message, false)
                is SaveOutcome.GoBack -> onDone(result.message, true)
                is SaveOutcome.Stay, is SaveOutcome.ConfirmMinimum, is SaveOutcome.ConfirmReconciled -> changed()
            }
        }
    }

    fun save() {
        val current = model ?: return
        current.beginSave()?.let { runSave(current, it) }
    }

    /**
     * The tap on 取得匯率: the button shows loading and the date, the account fields and 儲存 are off (the view says so) until the
     * source answers. The request itself waits off the main thread and ends in 15 seconds ([RecordFormModel.performFetchRate]).
     */
    fun fetchRate() {
        val current = model ?: return
        val request = current.beginFetchRate() ?: return
        changed()
        scope.launch {
            val result = current.performFetchRate(request)
            current.finishFetchRate(request, result)
            changed()
        }
    }

    /** Runs one delete of [id] off the main thread and applies its outcome; [reconciledConfirmed] is true after 仍要刪除 of the reminder. */
    fun runDelete(current: RecordFormModel, id: String, reconciledConfirmed: Boolean) {
        changed()
        scope.launch {
            val outcome = try {
                app.db { current.performDelete(id, reconciledConfirmed) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                current.deleteFailedOutcome()
            }
            when (val result = current.finishDelete(outcome)) {
                is DeleteOutcome.Deleted -> onDone(result.message, false)
                is DeleteOutcome.GoBack -> onDone(result.message, true)
                is DeleteOutcome.Failed, is DeleteOutcome.ConfirmReconciled -> changed()
            }
        }
    }

    fun deleteConfirmed() {
        val current = model ?: return
        val id = current.beginDelete() ?: return
        runDelete(current, id, reconciledConfirmed = false)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PageTopBar(
                RecordFormModel.titleFor(editId),
                onBack = ::cancel,
                trailing = if (v?.recurringMark == true) ({ RecurringMark() }) else null,
            )
            if (m == null || v == null || !v.formReady) {
                // The record of an edit loads (the white circle with the spinner, drawn over the page below), or its read failed (the error box with 重試).
                Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                    val banner = v?.banner
                    if (banner != null && m != null) MessageBanner(banner.text, banner.retryLabel) { retry(m) }
                }
                if (RecordFormModel.showsFormButtons(editId, v)) FormButtonRow(onCancel = ::cancel, saveLook = SaveButtonLook.DISABLED, onSave = {})
            } else {
                RecordFormFields(
                    m,
                    v,
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    onChange = ::changed,
                    onFetchRate = ::fetchRate,
                    onRetry = { retry(m) },
                    onLink = { link -> link?.let(onLink) },
                    onOpenStorePicker = {
                        screen.openStorePicker(m)
                    },
                    onRetryStores = { retryStores(m) },
                    onOpenPastItems = { sheets.openPastItems(m) },
                    card = sheets.cardHandlers(m),
                )
                FormButtonRow(
                    onCancel = ::cancel,
                    saveLook = v.saveButton,
                    onSave = ::save,
                    onDelete = if (v.showsDelete) ({ if (m.tapDelete()) changed() }) else null,
                    buttonGap = tealFinanceFormButtonGap(hasDelete = v.showsDelete),
                )
            }
        }
        if (RecordFormModel.showsRecordLoading(editId, v)) {
            // Frame `stage-3 編輯紀錄 載入中` (124:492): only the white circle with the spinner, centred on the screen, no dimming; the back arrow still works.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(TEAL_FINANCE_RECORD_LOADING_CIRCLE).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) { TealFinanceSpinner(TEAL_FINANCE_RECORD_LOADING_SPINNER) }
            }
        }
        if (v?.saving == true) BusyScrim(spinner = TEAL_FINANCE_RECORD_BUSY_SPINNER) // frame 儲存中: the whole screen, the top bar too, spinner 24dp (36:565)
    }
    if (m != null && v != null) {
        if (v.discardDialogOpen) {
            FormDiscardDialog(
                title = RecordFormModel.DISCARD_TITLE,
                body = RecordFormModel.DISCARD_BODY,
                cancelLabel = RecordFormModel.DISCARD_CANCEL_LABEL,
                confirmLabel = RecordFormModel.DISCARD_CONFIRM_LABEL,
                onCancel = { m.cancelDiscard(); changed() },
                onConfirm = { if (m.confirmDiscard()) onDone(null, false) },
                buttons = TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS,
            )
        }
        v.minimumDialog?.let { dialog ->
            MinimumBalanceDialog(
                dialog,
                onBack = { m.tapKeepEditing(); changed() },
                onConfirm = { m.tapSaveAnyway()?.let { runSave(m, it) } },
            )
        }
        v.deleteDialog?.let { dialog ->
            DeleteConfirmDialog(dialog, onCancel = { if (m.cancelDelete()) changed() }, onConfirm = ::deleteConfirmed)
        }
        // Frames 230:872 and 230:973: the reminder is the window on top; after a delete the delete dialog stays open under it.
        v.reconciledDialog?.let { dialog ->
            ReconciledReminderDialog(
                dialog,
                ReconciledReminderStyle.RECORD_FORM,
                onBack = { m.tapReconciledBack(); changed() },
                onConfirm = {
                    // The model knows whether the reminder asks about a delete (it returns the id) or about a save (it returns the request).
                    val deleteId = m.tapReconciledDeleteAnyway()
                    if (deleteId != null) runDelete(m, deleteId, reconciledConfirmed = true) else m.tapReconciledSaveAnyway()?.let { runSave(m, it) }
                },
            )
        }
        v.transferDialog?.let { dialog ->
            FormDiscardDialog(
                title = dialog.title,
                body = dialog.body,
                cancelLabel = dialog.cancelLabel,
                confirmLabel = dialog.confirmLabel,
                onCancel = { screen.edit(m) { cancelSwitchToTransfer() } },
                onConfirm = { screen.edit(m) { confirmSwitchToTransfer() } },
                buttons = TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS,
            )
        }
        screen.picker?.let { picker ->
            StorePickerSheet(picker, shownSort = pickerShownSort(picker, screen.choosing), handlers = sheets.pickerHandlers(m))
            screen.addStore?.let { addState -> StoreFormDialog(state = addState, handlers = sheets.addStoreHandlers(m)) }
        }
        screen.pastItems?.let { items -> PastItemsSheet(items, sheets.pastItemsHandlers(m)) }
    }
}

/**
 * The recurring mark after the title of the top bar (frame 36:784): a chip 62 x 24 with the accent colour at 0.16 and radius 12,
 * holding the `repeat` icon (16) and 週期; a label that cannot be pressed.
 */
@Composable
private fun RecurringMark() {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .heightIn(min = TEAL_FINANCE_RECURRING_MARK_HEIGHT)
            .clip(RoundedCornerShape(TEAL_FINANCE_RECURRING_MARK_RADIUS))
            .background(tealFinanceRecurringMarkFill(MaterialTheme.colorScheme))
            .padding(start = TEAL_FINANCE_RECURRING_MARK_PADDING_START, end = TEAL_FINANCE_RECURRING_MARK_PADDING_END),
        Arrangement.spacedBy(TEAL_FINANCE_RECURRING_MARK_GAP),
        Alignment.CenterVertically,
    ) {
        Icon(TealFinanceIcons.Repeat, contentDescription = null, Modifier.size(TEAL_FINANCE_RECURRING_MARK_ICON), tint = accent)
        Text(
            RecordFormModel.RECURRING_MARK_LABEL,
            Modifier.lineBox(TEAL_FINANCE_RECURRING_MARK_LINE),
            style = MaterialTheme.typography.labelMedium,
            color = accent,
        )
    }
}

/** The fields of the form in the order of the frames. They draw [view]; every edit goes to [m], then [onChange] runs. */
@Composable
internal fun RecordFormFields(
    m: RecordFormModel,
    view: RecordFormView,
    modifier: Modifier,
    onChange: () -> Unit,
    onFetchRate: () -> Unit,
    onRetry: () -> Unit,
    onLink: (FormLink?) -> Unit,
    onOpenStorePicker: () -> Unit,
    onRetryStores: () -> Unit,
    onOpenPastItems: () -> Unit,
    card: RecordCardHandlers,
) {
    val form = view.form
    val cardRows = recordCardRows(view)
    fun edit(block: () -> Unit) {
        block()
        onChange()
    }
    fun pairs(options: List<RecordOption>) = options.map { it.id to it.label }
    val busy = view.saving

    Column(modifier, Arrangement.spacedBy(TEAL_FINANCE_FORM_FIELD_GAP)) {
        view.banner?.let { banner -> MessageBanner(banner.text, banner.retryLabel, onRetry) }
        RadioOptions(
            label = view.typeLabel,
            options = TRANSACTION_TYPE_OPTIONS,
            selected = form.type,
            enabled = view.typeEnabled && !busy,
            onSelect = { type -> edit { m.setType(type) } },
            disabledTitle = view.typeDisabledTitle,
            disabledAlpha = TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA,
        )
        DateField(
            label = view.dateLabel,
            date = form.date,
            onChange = { date -> date?.let { edit { m.setDate(it) } } },
            clearable = false,
            showIcon = true,
            asSheet = true,
            enabled = view.dateEnabled,
            kind = FieldKind.LockedByRequest, // while 取得匯率 runs the date is dimmed to 0.6 (frame 76:276)
        )
        FormTextField(
            value = view.amountFieldText, // with line items the calculation (`-` until every item is valid), else the typed text
            onValueChange = { text -> edit { m.setAmount(text) } },
            label = view.amountLabel,
            placeholder = view.amountPlaceholder,
            error = view.amountError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            valueTransformation = ThousandsSeparatorTransformation,
            suffix = view.amountCurrencyCode,
            enabled = view.amountEnabled,
            disabledTitle = view.amountDisabledTitle, // 金額由明細項目計算, the state description of the field that is off
        )
        if (view.showsTwdValue) ReadOnlyValueField(view.twdValueLabel, view.twdValueText)
        FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }, emphasizedLink = true, block = TEAL_FINANCE_RECORD_HINT_BLOCK) {
            RecordOptionPicker(
                label = view.accountLabel,
                placeholder = view.accountPlaceholder,
                selectedId = form.accountId,
                options = pairs(view.accountOptions),
                look = view.accountLook,
                fieldsEnabled = view.accountFieldsEnabled,
                error = null,
                sheetTitle = view.accountSheetTitle,
                onPick = { id -> edit { m.selectAccount(id) } },
            )
        }
        if (RecordCardRow.PaymentMethod in cardRows) {
            // Frame `stage-4 新增紀錄 付款方式 底部 Sheet`: 帳戶扣款 first, then the cards of the account by name. Off while 取得匯率 runs.
            RecordOptionPicker(
                label = view.paymentMethodLabel,
                placeholder = "",
                selectedId = view.paymentMethodId,
                options = pairs(view.paymentMethodOptions),
                look = FieldLook.Normal,
                fieldsEnabled = view.paymentMethodEnabled,
                error = null,
                sheetTitle = view.paymentMethodSheetTitle,
                onPick = card.onPaymentMethod,
            )
        }
        if (RecordCardRow.ConsumptionCurrency in cardRows) {
            // Frame `stage-4 新增紀錄 消費幣別 底部 Sheet`: 新台幣 and the ten currencies in one list.
            RecordOptionPicker(
                label = view.consumptionCurrencyLabel,
                placeholder = "",
                selectedId = view.consumptionCurrency.name,
                options = pairs(view.consumptionCurrencyOptions),
                look = FieldLook.Normal,
                fieldsEnabled = view.consumptionCurrencyEnabled,
                error = null,
                sheetTitle = view.consumptionCurrencySheetTitle,
                onPick = card.onConsumptionCurrency,
            )
        }
        if (view.showsRate && !view.showsToAccount) RateFields(view, form.rateText, m, onFetchRate, edit = ::edit)
        if (RecordCardRow.Credited in cardRows) {
            FormTextField(
                value = form.creditedText,
                onValueChange = card.onCredited,
                label = view.creditedLabel,
                placeholder = view.creditedPlaceholder,
                error = view.creditedError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                valueTransformation = ThousandsSeparatorTransformation,
                suffix = view.creditedCurrencyCode,
            )
        }
        if (view.showsToAccount) {
            FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }, emphasizedLink = true, block = TEAL_FINANCE_RECORD_HINT_BLOCK) {
                RecordOptionPicker(
                    label = view.toAccountLabel,
                    placeholder = view.toAccountPlaceholder,
                    selectedId = form.toAccountId,
                    options = pairs(view.toAccountOptions),
                    look = view.accountLook,
                    fieldsEnabled = view.accountFieldsEnabled,
                    error = view.toAccountError,
                    sheetTitle = view.toAccountSheetTitle,
                    onPick = { id -> edit { m.selectToAccount(id) } },
                )
            }
        }
        // The rows that follow 轉入帳戶 come from `recordTransferRows`, so the decision and the order that the unit tests assert are the ones drawn.
        recordTransferRows(view).forEach { row ->
            // Each row keeps its identity when the set of rows changes, so the field that the user types in keeps its focus.
            key(row) {
                when (row) {
                    RecordTransferRow.Rate -> RateFields(view, form.rateText, m, onFetchRate, edit = ::edit)
                    RecordTransferRow.AmountIn -> FormTextField(
                        value = form.amountInText,
                        onValueChange = { text -> edit { m.setAmountIn(text) } },
                        label = view.amountInLabel,
                        placeholder = view.amountInPlaceholder,
                        error = view.amountInError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        valueTransformation = ThousandsSeparatorTransformation,
                        suffix = view.amountInCurrencyCode,
                    )
                    RecordTransferRow.Fee -> recordFeeField(view)?.let { fee ->
                        // Frames `stage-4 新增紀錄 轉帳 手續費 ...`: after 匯率 and 轉入金額, before 備註; the unit is the currency code of the source account.
                        FormTextField(
                            value = fee.text,
                            onValueChange = { text -> edit { m.setFee(text) } },
                            label = fee.label,
                            placeholder = fee.placeholder,
                            error = fee.error,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            valueTransformation = ThousandsSeparatorTransformation,
                            suffix = fee.unit,
                        )
                    }
                }
            }
        }
        if (view.showsCategory) {
            FieldWithHint(view.noCategoriesHint, view.addCategoryLinkLabel, onLink = { onLink(m.tapAddCategoryLink()) }, emphasizedLink = true, block = TEAL_FINANCE_RECORD_HINT_BLOCK) {
                RecordOptionPicker(
                    label = view.categoryLabel,
                    placeholder = view.categoryPlaceholder,
                    selectedId = form.categoryId,
                    options = pairs(view.categoryOptions),
                    look = view.categoryLook,
                    fieldsEnabled = true,
                    error = null,
                    sheetTitle = view.categorySheetTitle,
                    onPick = { id -> edit { m.selectCategory(id) } },
                )
            }
        }
        if (RecordCardRow.Reward in cardRows) {
            FormTextField(
                value = view.rewardText,
                onValueChange = card.onReward,
                label = view.rewardLabel,
                placeholder = view.rewardPlaceholder,
                error = view.rewardError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                valueTransformation = ThousandsSeparatorTransformation,
                suffix = view.rewardUnit.orEmpty(),
            )
        }
        if (RecordCardRow.Recalculate in cardRows) {
            val look = recalculateLook(view)
            PillButton(look.label, enabled = look.enabled, onClick = card.onRecalculate, disabledTitle = look.disabledTitle)
        }
        if (view.showsStore) {
            StoreFieldBlock(view, onOpen = onOpenStorePicker, onClear = { edit { m.tapClearStore() } }, onRetry = onRetryStores)
            PillButton(
                view.pastItemsLabel,
                enabled = view.pastItemsEnabled,
                onClick = onOpenPastItems,
                modifier = Modifier.fillMaxWidth(),
                disabledTitle = view.pastItemsDisabledTitle, // 請先選擇帳戶與商店 / 最多 100 筆明細項目
            )
        }
        if (view.showsLineItems) {
            LineItemsBlock(
                view,
                LineItemHandlers(
                    onName = { key, text -> edit { m.setItemName(key, text) } },
                    onUnitPrice = { key, text -> edit { m.setItemUnitPrice(key, text) } },
                    onQuantity = { key, text -> edit { m.setItemQuantity(key, text) } },
                    onDiscount = { key, text -> edit { m.setItemDiscount(key, text) } },
                    onDelete = { key -> edit { m.removeLineItem(key) } },
                    onAdd = { edit { m.addLineItem() } },
                ),
            )
        }
        if (view.showsReceiptDiscount) ReceiptDiscountField(view) { text -> edit { m.setReceiptDiscount(text) } }
        FormTextField(
            value = form.note,
            onValueChange = { text -> edit { m.setNote(text) } },
            label = view.noteLabel,
            placeholder = view.notePlaceholder,
            error = view.noteError,
            singleLine = false,
            counter = view.noteCounter,
        )
    }
}

/**
 * The rate field with the unit hint `1 USD = ? 新台幣` under it (a validation message replaces the hint), and 取得匯率 below it
 * (frames 75:184, 80:190). The rate keeps its text while the rate loads.
 */
@Composable
private fun RateFields(
    view: RecordFormView,
    rateText: String,
    m: RecordFormModel,
    onFetchRate: () -> Unit,
    edit: (() -> Unit) -> Unit,
) {
    FormTextField(
        value = rateText,
        onValueChange = { text -> edit { m.setRate(text) } },
        label = view.rateLabel,
        placeholder = view.ratePlaceholder,
        error = view.rateError,
        helper = view.rateUnitText,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    FetchRateButton(view.fetchRateLabel, loading = view.fetchingRate, enabled = view.fetchRateEnabled, onClick = onFetchRate)
}

/**
 * The account and category fields of the record form: [look] sets whether the field is usable or shows the loading spinner;
 * [fieldsEnabled] is false while 取得匯率 runs.
 */
@Composable
private fun RecordOptionPicker(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    look: FieldLook,
    fieldsEnabled: Boolean,
    error: String?,
    sheetTitle: String,
    onPick: (String) -> Unit,
) {
    OptionPickerField(
        label = label,
        placeholder = placeholder,
        selectedId = selectedId,
        options = options,
        enabled = look == FieldLook.Normal && fieldsEnabled,
        error = error,
        loading = look == FieldLook.Loading,
        form = PickForm.Record,
        sheetTitle = sheetTitle,
        onPick = onPick,
    )
}

/**
 * The home page, drawn like the `stage-4 ` frames of 首頁總覽: top bar with the buttons 週期紀錄, 商店 and 對帳, the hint 上個月尚未對帳 when
 * it applies, the total card (總資產, then 信用卡未繳 and 淨資產), the button 新增紀錄, and the account area with the group 點數. Everything
 * that decides what the page shows comes from [homeView] (`:shared`); this function holds the Compose state of the page and reads:
 * - [page] (an immutable [HomePageState] that [HomePageModel] returns: last loaded content, loading, load failure);
 * - [holdLoading] (a parameter, from `CatchUpState.holdsHome` in `AppRoot`): the catch-up of the app start runs;
 * - [reloadKey] (from `AppRoot`): a navigation to home, or a catch-up that generated records, reads again.
 * All of them are read in the body, and [HomeContent] gets the view of them as one value, so a change of any one redraws the page.
 */
@Composable
fun HomeScreen(
    app: AppContainer,
    reloadKey: Int,
    holdLoading: Boolean,
    onMessage: (String, Boolean) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenStores: () -> Unit,
    onOpenReconciliation: () -> Unit,
) {
    val pageModel = remember { HomePageModel() }
    var page by remember { mutableStateOf(pageModel.state) }
    var pulled by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    // While the catch-up of the app start runs the page does not read: the balances would be those before the catch-up.
    // When it ends, holdLoading changes, and this effect reads once (together with a reload key change, if any).
    // What a load keeps and which message it gives is decided by [HomePageModel]; this block only stores the result.
    LaunchedEffect(reloadKey, holdLoading, refreshKey) {
        if (holdLoading) return@LaunchedEffect
        page = pageModel.beginLoad()
        val end = app.db { services ->
            pageModel.load {
                HomeModel(AccountListModel(services.accounts, services.balances), services.cardUnpaid, services.reconciliation).load()
            }
        }
        page = end.page
        end.message?.let { onMessage(it.message, true) }
        pulled = false
    }

    HomeContent(
        view = page.view(holdLoading),
        refreshing = pulled && page.loading,
        onRefresh = {
            if (page.acceptsRefresh(holdLoading)) {
                pulled = true
                refreshKey++
            }
        },
        onAddRecord = onAddRecord,
        onOpenRecurring = onOpenRecurring,
        onOpenStores = onOpenStores,
        onOpenReconciliation = onOpenReconciliation,
    )
}

/** The home page of one [view]: the page without its state holders, so that each state of the frames can be drawn from the view that `:shared` gives for it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    view: HomeView,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenStores: () -> Unit,
    onOpenReconciliation: () -> Unit,
) {
    val sections = homeSections(view.body)
    val hint = homeHint(view)
    Column(Modifier.fillMaxSize()) {
        PageTopBar("首頁", endItems = homeActionButtons(onOpenRecurring, onOpenStores, onOpenReconciliation))
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            // The whole content scrolls (frame 窄版 390): the total card stays above the account list.
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The hint stands above the total card (frame 244:108), 12 above it as the other parts of the page are.
                hint?.let { item { UnreconciledHint(it, onOpenReconciliation, Modifier.padding(bottom = 4.dp)) } }
                if (sections.showsTotalCard) {
                    item { TotalAssetsCard(view.totalText, view.creditCardUnpaidText, view.netAssetsText, Modifier.padding(bottom = 4.dp)) }
                }
                item {
                    Button(
                        onClick = onAddRecord,
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                    ) {
                        Icon(TealFinanceIcons.Add, contentDescription = null, Modifier.size(18.dp))
                        Text("新增紀錄", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (sections.showsAccountsLabel) item { HomeSectionLabel("帳戶", Modifier.padding(top = 4.dp)) }
                // The first load failed: no total card, no label, no list (frame 244:620); only the message shows.
                if (sections.showsAccountArea) when (val body = view.body) {
                    HomeBody.Loading -> item { LoadingCard(LoadingSite.Home, margin = 0.dp) }
                    HomeBody.Unavailable -> Unit
                    is HomeBody.Empty -> item { EmptyCard(body.message) }
                    is HomeBody.Accounts -> {
                        items(body.otherRows, key = { it.id }) { HomeAccountCard(it) }
                        // The group 點數 comes after the other accounts (frame 244:2); alone it takes the place of the label 帳戶 (frame 244:314).
                        if (body.pointsRows.isNotEmpty()) {
                            item(key = "points-group-title") {
                                HomeSectionLabel(
                                    body.pointsGroupTitle ?: HomeModel.POINTS_GROUP_TITLE,
                                    Modifier.padding(top = if (body.otherRows.isEmpty()) 4.dp else 8.dp),
                                )
                            }
                            items(body.pointsRows, key = { it.id }) { HomeAccountCard(it) }
                        }
                    }
                }
            }
        }
    }
}

/** A label above a group of cards (帳戶, 點數): 17 high (frames 244:2, 244:314), muted. */
@Composable
private fun HomeSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.exactLineBox(TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT),
        style = MaterialTheme.typography.labelLarge,
        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
    )
}

/** The colours of the hint 上個月尚未對帳 (frame 244:108): the warning colour for the border and the mark, the surface for the fill. */
internal class HomeHintColors(val border: Color, val fill: Color, val text: Color, val chevron: Color)

internal fun homeHintColors(scheme: ColorScheme, extra: TealFinanceExtraColors): HomeHintColors =
    HomeHintColors(border = extra.warning, fill = scheme.surface, text = scheme.onSurface, chevron = tealFinanceSecondaryTextColor(scheme))

/**
 * The hint 上個月尚未對帳 (frame 244:108): one button of the page, a card with the warning border, the warning mark, the text, and a
 * chevron at the end. A tap opens the reconciliation page, which opens on the last month.
 */
@Composable
private fun UnreconciledHint(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colours = homeHintColors(MaterialTheme.colorScheme, MaterialTheme.extraColors)
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colours.fill)
            .border(1.dp, colours.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(TealFinanceIcons.Warning, contentDescription = null, Modifier.size(20.dp), tint = colours.border)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colours.text)
        Icon(TealFinanceIcons.ChevronRight, contentDescription = null, Modifier.size(18.dp), tint = colours.chevron)
    }
}

/**
 * The buttons at the end of the top bar (frames 244:5, 244:111): 週期紀錄 and 商店 together, and 對帳 after them, 8 apart. They are two parts of the
 * bar, so with less room (a narrow phone, a larger system font) 對帳 goes to the next line while 週期紀錄 and 商店 stay together.
 */
private fun homeActionButtons(onOpenRecurring: () -> Unit, onOpenStores: () -> Unit, onOpenReconciliation: () -> Unit): List<@Composable () -> Unit> = listOf(
    {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalPillButton(TealFinanceIcons.Repeat, "週期紀錄", onOpenRecurring)
            TonalPillButton(TealFinanceIcons.Store, "商店", onOpenStores)
        }
    },
    { TonalPillButton(TealFinanceIcons.FactCheck, "對帳", onOpenReconciliation) },
)

/** A button of the top bar: the tonal pill of the frames (accent at 16%, radius 18, icon and label). */
@Composable
private fun TonalPillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(accent.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = accent)
        Text(label, style = MaterialTheme.typography.labelLarge, color = accent)
    }
}

/**
 * The total card (frames 244:2, 244:452): 總資產 with its amount, a line, and under it 信用卡未繳 and 淨資產 side by side. Before a load ends all
 * three amounts read `—`.
 */
@Composable
private fun TotalAssetsCard(totalText: String, cardUnpaidText: String, netAssetsText: String, modifier: Modifier = Modifier) {
    Column(modifier.cardModifier().padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Text(HomeModel.TOTAL_LABEL, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Text(totalText, style = MaterialTheme.typography.headlineMedium)
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            HorizontalDivider(color = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                HomeFigure(HomeModel.CARD_UNPAID_LABEL, cardUnpaidText, Modifier.weight(1f))
                HomeFigure(HomeModel.NET_ASSETS_LABEL, netAssetsText, Modifier.weight(1f))
            }
        }
    }
}

/** One of the two figures under the line of the total card: the label (muted) and the amount (bold). */
@Composable
private fun HomeFigure(label: String, amountText: String, modifier: Modifier = Modifier) {
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Text(amountText, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
    }
}

/**
 * One account: name (with the warning mark when below its minimum balance) and type on the left, the balance on the right. A foreign account
 * has the approximate TWD value as a second, muted line under the balance (frames 244:2, 244:212). A points account has its points balance only.
 * The line 信用卡未繳 of an account with an active card stands in the left column under the type, and the balance is centred on the block of
 * name, type and line (node 244:32). The balance column keeps its width first; when the line does not fit in the rest of the width (narrow
 * phone with a larger font, a long amount), it takes its own row under the name row, from the left edge, over the whole width of the card.
 * When the balance leaves less than [TEAL_FINANCE_NAME_MIN_CHARACTERS] characters for the name (a large font with a long balance), the balance takes its
 * own row under the name and the type, at the right edge; a balance that is wider than the card (a points balance of nine digits with a
 * unit of five characters) then takes a second line and is not cut.
 */
@Composable
private fun HomeAccountCard(account: HomeAccount) {
    val infoLines = homeInfoLines(account)
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    val balanceLines = homeBalanceLines(account)
    val nameStyle = MaterialTheme.typography.titleSmall
    Layout(
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AccountNameRow(account.name, account.warningHint)
                Text(infoLines.first(), style = MaterialTheme.typography.bodyMedium, color = secondary)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(balanceLines.first(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                balanceLines.getOrNull(1)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1) }
            }
            infoLines.getOrNull(1)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary) }
        },
        modifier = Modifier.cardModifier().padding(horizontal = 16.dp, vertical = 12.dp),
    ) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val lineGap = 2.dp.roundToPx()
        val width = constraints.maxWidth
        val balance = measurables[1].measure(Constraints(maxWidth = width))
        val leftMax = (width - balance.width - gap).coerceAtLeast(0)
        val cardLine = measurables.getOrNull(2)
        val leftNeeds = measurables[0].maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(tealFinanceNameMinWidthPx(nameStyle))
        if (leftMax < leftNeeds) {
            // No room for the name beside the balance: the name and the type take the whole width, the balance its own row under them.
            val left = measurables[0].measure(Constraints(maxWidth = width))
            val line = cardLine?.measure(Constraints(maxWidth = width))
            val balanceTop = left.height + lineGap
            val lineTop = balanceTop + balance.height + lineGap
            return@Layout layout(width, if (line == null) balanceTop + balance.height else lineTop + line.height) {
                left.placeRelative(0, 0)
                balance.placeRelative(width - balance.width, balanceTop)
                line?.placeRelative(0, lineTop)
            }
        }
        val left = measurables[0].measure(Constraints(maxWidth = leftMax))
        when {
            cardLine == null -> {
                val rowHeight = maxOf(left.height, balance.height)
                layout(width, rowHeight) {
                    left.placeRelative(0, (rowHeight - left.height) / 2)
                    balance.placeRelative(width - balance.width, (rowHeight - balance.height) / 2)
                }
            }
            // Frame layout: the line in the left column under the type, the balance centred on the whole block.
            cardLine.maxIntrinsicWidth(Constraints.Infinity) <= leftMax -> {
                val line = cardLine.measure(Constraints(maxWidth = leftMax))
                val block = left.height + lineGap + line.height
                val rowHeight = maxOf(block, balance.height)
                val top = (rowHeight - block) / 2
                layout(width, rowHeight) {
                    left.placeRelative(0, top)
                    line.placeRelative(0, top + left.height + lineGap)
                    balance.placeRelative(width - balance.width, (rowHeight - balance.height) / 2)
                }
            }
            // The line does not fit beside the balance: the balance is centred on name and type, the line takes the whole width under them.
            else -> {
                val line = cardLine.measure(Constraints(maxWidth = width))
                val row = maxOf(left.height, balance.height)
                layout(width, row + lineGap + line.height) {
                    left.placeRelative(0, (row - left.height) / 2)
                    balance.placeRelative(width - balance.width, (row - balance.height) / 2)
                    line.placeRelative(0, row + lineGap)
                }
            }
        }
    }
}

/** The parts of the home page that the account area allows. */
internal data class HomeSections(val showsTotalCard: Boolean, val showsAccountsLabel: Boolean, val showsAccountArea: Boolean)

/**
 * The first load failure shows no total card, no 帳戶 label, and no list: [HomeSections.showsAccountArea] is false, so the screen
 * draws no row, no card, and no skeleton there (首頁總覽-首頁 情境, frame 244:620). A page with only points accounts shows the group 點數 in
 * place of the label 帳戶 (frame 244:314). Every other area keeps all three: Loading (the figures read —), the accounts, the empty card, and
 * the earlier content after a later failure.
 */
internal fun homeSections(body: HomeBody): HomeSections = when {
    body == HomeBody.Unavailable -> HomeSections(showsTotalCard = false, showsAccountsLabel = false, showsAccountArea = false)
    body is HomeBody.Accounts && body.otherRows.isEmpty() && body.pointsRows.isNotEmpty() ->
        HomeSections(showsTotalCard = true, showsAccountsLabel = false, showsAccountArea = true)
    else -> HomeSections(showsTotalCard = true, showsAccountsLabel = true, showsAccountArea = true)
}

/** The text of the hint 上個月尚未對帳, or null when the hint does not show (the view says so; it is false without content). */
internal fun homeHint(view: HomeView): String? = HomeModel.UNRECONCILED_HINT.takeIf { view.showsUnreconciledHint }

/** The lines of a home card under the name: the type, and for an account with an active card the line 信用卡未繳 (in the left column, or under the row when it does not fit there). */
internal fun homeInfoLines(account: HomeAccount): List<String> = listOfNotNull(account.typeLabel, account.cardUnpaidLine)

/** The lines of the balance column of a home card: the balance, and for a foreign account the approximate TWD value. */
internal fun homeBalanceLines(account: HomeAccount): List<String> = listOfNotNull(account.balanceText, account.twdValueText)


/** What fills the page under the month switcher. */
internal sealed class MonthBody {
    /** The Loading card (進入頁面或切換月份). */
    data object Loading : MonthBody()

    /** The first query after entering the page failed: no rows, only the message. */
    data object QueryFailed : MonthBody()

    /** The month has no record: the text 本月無資料 in place of the tables and the list. */
    data class Empty(val text: String) : MonthBody()

    data class Content(val state: MonthlyState) : MonthBody()
}

internal fun monthBody(page: MonthlyPageState): MonthBody {
    val content = page.content
    return when {
        page.loading -> MonthBody.Loading
        content == null -> MonthBody.QueryFailed
        content.isEmpty -> MonthBody.Empty(MonthlyViewModel.NO_DATA_TEXT)
        else -> MonthBody.Content(content)
    }
}

/** What the colour of a text of the month list is: the colour of the type of the record, the muted colour, or the normal text colour. */
internal enum class AmountRole { ByType, Muted, Normal }

/**
 * The text style of a text of the month list, from the Figma text layers of frames 102:2 and 102:186. [lineBox] is the height of the
 * layer box: it is the line height of the style too, so a line is as high as in the frame and a wrapped line keeps the pitch of the
 * frame. Only the texts that [wraps] can take more than one line (a long title, a long note).
 */
internal enum class MonthTextRole(val lineBox: Dp, val wraps: Boolean) {
    /** The title of a record card: the category, or the two accounts of a transfer. 16 medium. */
    CardTitle(TEAL_FINANCE_MONTH_TITLE_LINE, wraps = true),

    /** A summary line of a record card: the date, the account, `商店 … · 備註 …`. 14 regular. */
    Summary(TEAL_FINANCE_MONTH_SUMMARY_LINE, wraps = true),

    /** The first amount line. 18 bold. */
    AmountFirst(TEAL_FINANCE_MONTH_AMOUNT_LINE, wraps = false),

    /** The TWD value of a foreign expense or income. 14 regular. */
    AmountSecond(TEAL_FINANCE_MONTH_SUMMARY_LINE, wraps = false),

    /** The amount in of a transfer between a TWD and a foreign account. 16 medium. */
    TransferIn(TEAL_FINANCE_MONTH_TRANSFER_IN_LINE, wraps = false),

    /** The title of a category table. 16 bold. */
    TableTitle(TEAL_FINANCE_MONTH_TITLE_LINE, wraps = false),

    /** The header row of a table (分類, 金額). 14 regular. */
    TableHeader(TEAL_FINANCE_MONTH_TABLE_HEADER_LINE, wraps = false),

    /** The no-data text of a table: the style of the header row. */
    TableEmpty(TEAL_FINANCE_MONTH_TABLE_HEADER_LINE, wraps = true),

    /** A category row of a table. 16 regular. */
    TableRow(TEAL_FINANCE_MONTH_TABLE_ROW_LINE, wraps = false),

    /** The sum row of a table. 16 bold. */
    TableSum(TEAL_FINANCE_MONTH_TABLE_ROW_LINE, wraps = false),

    /** The label 紀錄清單. 14 medium. */
    Label(TEAL_FINANCE_MONTH_LABEL_HEIGHT, wraps = false),

    /** The month of the switcher. 16 medium. */
    Switcher(TEAL_FINANCE_MONTH_SWITCHER_TEXT_LINE, wraps = false),
    ;

    /** A wrapping text has no line limit; any other text has one line. */
    val maxLines: Int get() = if (wraps) Int.MAX_VALUE else 1

    /** The line height of the text style and of the box of the text: the line box of the frame as sp, so it grows with the font scale. */
    val lineHeight: TextUnit get() = lineBox.value.sp
}

/** The style of [role]: the size and weight of its frame layer, and a line height equal to its line box. */
internal fun monthTextStyle(role: MonthTextRole, typography: Typography): TextStyle {
    val base = when (role) {
        MonthTextRole.CardTitle, MonthTextRole.TransferIn, MonthTextRole.Switcher -> typography.titleSmall
        MonthTextRole.Summary, MonthTextRole.AmountSecond, MonthTextRole.TableHeader, MonthTextRole.TableEmpty -> typography.bodyMedium
        MonthTextRole.AmountFirst -> typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        MonthTextRole.TableTitle, MonthTextRole.TableSum -> typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
        MonthTextRole.TableRow -> typography.bodyLarge
        MonthTextRole.Label -> typography.labelLarge
    }
    return base.copy(lineHeight = role.lineHeight, lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)
}

/**
 * The number of lines that a month text reported in its last measure. A plain holder, not a state: the box of the text is decided
 * in the same measure pass in which the text reports its lines.
 */
internal class MonthLineCount {
    var value: Int = 1

    /** The distance in pixels from the baseline of the first line to the baseline of the last line (0 for one line). */
    var baselineSpanPx: Float = 0f
}

/**
 * The pixels that the lines of a text take above their line height. A line with CJK glyphs is not lower than its font, so with a
 * large system font the lines of a wrapped text are farther apart than the line height of the style, and the text is higher than
 * [monthTextBoxHeightPx]. [baselineSpanPx] is the real distance between the first and the last baseline of [lineCount] lines.
 */
internal fun monthTextLineGrowthPx(lineCount: Int, baselineSpanPx: Float, lineHeightPx: Int): Int =
    if (lineCount < 2) 0 else maxOf(0, ceil(baselineSpanPx - (lineCount - 1) * lineHeightPx).toInt())

/**
 * The height in pixels of a wrapping text: one line height for each line, and not lower than the line box of the frame. A text with
 * CJK glyphs is as high as its font (the first and the last line of a paragraph never get shorter than the font line), so the
 * height of the text is not the height of the box. All sizes are in pixels. [lineBoxPx] is the line box of the frame (from dp),
 * [lineHeightPx] the line height of the text style (from sp, so it grows with the font scale). The box is never outside
 * [minHeightPx] and [maxHeightPx] of the parent; a minimum above the maximum wins.
 */
internal fun monthTextBoxHeightPx(
    lineCount: Int,
    lineBoxPx: Int,
    lineHeightPx: Int,
    minHeightPx: Int = 0,
    maxHeightPx: Int = Int.MAX_VALUE,
): Int = maxOf(lineBoxPx, maxOf(1, lineCount) * lineHeightPx).coerceIn(minHeightPx, maxOf(minHeightPx, maxHeightPx))

/** The line height of [role] in pixels, rounded up so that a line is never lower than its glyphs need. */
internal fun Density.monthTextLineHeightPx(role: MonthTextRole): Int = ceil(role.lineHeight.toPx()).toInt()

/** The box of a wrapping text of [role] that reported [lineCount] lines, in a parent that allows [minHeightPx] to [maxHeightPx]. */
internal fun Density.monthTextRoleBoxHeightPx(role: MonthTextRole, lineCount: Int, minHeightPx: Int, maxHeightPx: Int): Int =
    monthTextBoxHeightPx(lineCount, role.lineBox.roundToPx(), monthTextLineHeightPx(role), minHeightPx, maxHeightPx)

/** The constraints of the text itself: the box takes the minimum height of the parent, not the text. */
internal fun monthTextChildConstraints(parent: Constraints): Constraints = parent.copy(minHeight = 0)

/** The top of a text of [textHeightPx] in a box of [boxHeightPx]: the text is centred, a taller text moves up (a negative top). */
internal fun monthTextTopPx(boxHeightPx: Int, textHeightPx: Int): Int = (boxHeightPx - textHeightPx) / 2

/**
 * The height in pixels of the box of a text that takes one line: its line box, and with a larger system font the line height of its
 * style (the line box as sp), so the next line starts under the glyphs. At font scale 1.0 it is the line box of the frame.
 */
internal fun Density.monthTextOneLineBoxHeightPx(role: MonthTextRole): Int = maxOf(role.lineBox.roundToPx(), role.lineHeight.roundToPx())

/**
 * The box of a text of [role]: a wrapping text has [monthTextBoxHeightPx] of the lines that it reports in [lines] (it grows by
 * whole lines, and by [monthTextLineGrowthPx] when its lines are farther apart than the line height); any other text has
 * [monthTextOneLineBoxHeightPx]. The text is centred in its box.
 */
internal fun Modifier.monthTextBox(role: MonthTextRole, lines: MonthLineCount): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(monthTextChildConstraints(constraints))
        val height = if (role.wraps) {
            val growth = monthTextLineGrowthPx(lines.value, lines.baselineSpanPx, monthTextLineHeightPx(role))
            monthTextRoleBoxHeightPx(role, lines.value, constraints.minHeight, constraints.maxHeight - growth) + growth
        } else {
            monthTextOneLineBoxHeightPx(role).coerceIn(constraints.minHeight, maxOf(constraints.minHeight, constraints.maxHeight))
        }
        layout(placeable.width, height) { placeable.place(0, monthTextTopPx(height, placeable.height)) }
    }

/** One text of the month list: what it says, its text style, and the role of its colour. */
internal data class MonthText(val text: String, val style: MonthTextRole, val color: AmountRole)

/** The colour of [text] on a card or table of [type]. */
internal fun monthTextColor(text: MonthText, type: TransactionType?, scheme: ColorScheme, extra: TealFinanceExtraColors): Color =
    amountRoleColor(text.color, type, scheme, extra)

internal fun amountRoleColor(role: AmountRole, type: TransactionType?, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (role) {
    AmountRole.ByType -> tealFinanceAmountColor(type, scheme, extra)
    AmountRole.Muted -> tealFinanceSecondaryTextColor(scheme)
    AmountRole.Normal -> scheme.onSurface
}

/** One part of a category table, top to bottom. */
internal sealed class TotalsPart {
    /** The title, or the no-data text of a table without rows. */
    data class Text(val text: MonthText) : TotalsPart()

    /** A row: the category on the left, the amount at the end. */
    data class Line(val label: MonthText, val amount: MonthText) : TotalsPart()

    /** The divider above the sum row. */
    data object Divider : TotalsPart()
}

/**
 * A category table: the title, the category rows, the sum row (always last), and the text of a table without rows. [sumType] is the
 * type of the table, so the colour of the sum amount (danger for 支出, success for 收入) cannot disagree with the title.
 */
internal data class TotalsTableView(
    val title: String,
    val categoryRows: List<TotalRow>,
    val sumRow: TotalRow?,
    val emptyText: String?,
    val sumType: TransactionType,
) {
    /** The header row, the category rows, the divider, and the sum row show only for a table with rows; else the empty text shows. */
    val showsRows: Boolean get() = emptyText == null && sumRow != null

    /** What the card draws, top to bottom (frame 102:90): each text with its style and its colour role. */
    val parts: List<TotalsPart>
        get() {
            val titlePart = TotalsPart.Text(MonthText(title, MonthTextRole.TableTitle, AmountRole.Normal))
            val sum = sumRow
            if (!showsRows || sum == null) {
                return listOf(titlePart, TotalsPart.Text(MonthText(emptyText.orEmpty(), MonthTextRole.TableEmpty, AmountRole.Muted)))
            }
            val header = TotalsPart.Line(
                MonthText(MonthlyScreenTexts.CATEGORY_HEADER, MonthTextRole.TableHeader, AmountRole.Muted),
                MonthText(MonthlyScreenTexts.AMOUNT_HEADER, MonthTextRole.TableHeader, AmountRole.Muted),
            )
            val rows = categoryRows.map {
                TotalsPart.Line(MonthText(it.label, MonthTextRole.TableRow, AmountRole.Normal), MonthText(it.amountText, MonthTextRole.TableRow, AmountRole.Normal))
            }
            val sumLine = TotalsPart.Line(
                MonthText(sum.label, MonthTextRole.TableSum, AmountRole.Normal),
                MonthText(sum.amountText, MonthTextRole.TableSum, AmountRole.ByType),
            )
            return listOf(titlePart, header) + rows + listOf(TotalsPart.Divider, sumLine)
        }
}

/** The table of [type]: its rows and its no-data text come from the one list of [content] that the type names. */
internal fun totalsTable(type: TransactionType, content: MonthlyState): TotalsTableView {
    val income = type == TransactionType.INCOME
    val rows = if (income) content.income else content.expense
    return TotalsTableView(
        title = if (income) MonthlyScreenTexts.INCOME else MonthlyScreenTexts.EXPENSE,
        categoryRows = rows.dropLast(1),
        sumRow = rows.lastOrNull(),
        emptyText = if (income) content.incomeEmptyText else content.expenseEmptyText,
        sumType = type,
    )
}

/** The colour role of a tag. */
internal enum class TagRole { Danger, Success, Accent, Muted, Warning }

internal enum class MonthTagKind(val role: TagRole) {
    Expense(TagRole.Danger),
    Income(TagRole.Success),
    Transfer(TagRole.Accent),

    /** The tag 繳款 of a card payment: the warning colour (frame `stage-4 月份清單 清單檢視 ...`, node 248:2). */
    Payment(TagRole.Warning),
    ItemCount(TagRole.Muted),
}

internal data class MonthTag(val text: String, val kind: MonthTagKind)

/** The text of one record card: [summary] holds the date, the account (not for a transfer), and `商店 … · 備註 …`. */
internal data class MonthRecordCard(
    val title: String,
    val tags: List<MonthTag>,
    val summary: List<String>,
    val amountLines: List<MonthText>,
    val type: TransactionType,
) {
    /** The title as the card draws it: 16 medium, the normal text colour. */
    val titleText: MonthText get() = MonthText(title, MonthTextRole.CardTitle, AmountRole.Normal)

    /** The summary lines as the card draws them: 14 regular, muted. */
    val summaryTexts: List<MonthText> get() = summary.map { MonthText(it, MonthTextRole.Summary, AmountRole.Muted) }
}

internal fun monthRecordCard(item: RecordItem): MonthRecordCard {
    val transfer = item.type == TransactionType.TRANSFER
    val typeTag = MonthTag(
        item.typeLabel,
        when {
            item.rowKind == MonthRowKind.PAYMENT -> MonthTagKind.Payment
            item.type == TransactionType.EXPENSE -> MonthTagKind.Expense
            item.type == TransactionType.INCOME -> MonthTagKind.Income
            else -> MonthTagKind.Transfer
        },
    )
    return MonthRecordCard(
        title = if (transfer) item.accountText else item.categoryText,
        tags = listOfNotNull(typeTag, MonthTag(MonthlyScreenTexts.itemCountTag(item.itemCountText), MonthTagKind.ItemCount).takeIf { item.hasItems }),
        summary = listOfNotNull(item.dateText, item.accountText.takeIf { !transfer }, MonthlyScreenTexts.storeNoteSummary(item.storeText, item.noteText)),
        // Frame 102:186: the first line is 18 bold in the colour of the type (a transfer: the normal text colour); the second line of a
        // foreign expense or income is the TWD value, 14 regular and muted; the second line of a transfer is the amount in, 16 medium
        // in the normal text colour. The fee line of a transfer is the last line: 14 regular and muted (frame node 248:2).
        amountLines = listOfNotNull(
            MonthText(item.amountText, MonthTextRole.AmountFirst, AmountRole.ByType),
            item.secondAmountText?.let {
                if (transfer) MonthText(it, MonthTextRole.TransferIn, AmountRole.Normal) else MonthText(it, MonthTextRole.AmountSecond, AmountRole.Muted)
            },
            item.feeText?.let { MonthText(it, MonthTextRole.AmountSecond, AmountRole.Muted) },
        ),
        type = item.type,
    )
}

/** One item of the month list, top to bottom; [key] is its key in the lazy list. */
internal sealed class MonthListItem(val key: String) {
    data class Switcher(val monthText: String) : MonthListItem("switcher") {
        /** The month as the switcher draws it: 16 medium, the normal text colour (frame 102:84). */
        val text: MonthText get() = MonthText(monthText, MonthTextRole.Switcher, AmountRole.Normal)
    }

    /** The Loading card of the page: the budget style, no margin of its own (the list keeps the space). */
    data class Loading(val site: LoadingSite, val margin: Dp) : MonthListItem("loading")

    data class Empty(val text: String) : MonthListItem("empty")

    data class Table(val table: TotalsTableView) : MonthListItem("table-${table.sumType}")

    data class Label(val text: MonthText) : MonthListItem("label")

    data class Record(val id: String, val card: MonthRecordCard) : MonthListItem("record-$id")
}

/**
 * The items of the page (frames 102:2, 130:2): the switcher, then the area that [monthBody] names: the Loading card, nothing (the
 * first query failed), the no-data card, or the expense table, the income table, the label 紀錄清單, and one card per record.
 */
internal fun monthListItems(page: MonthlyPageState): List<MonthListItem> {
    val switcher = MonthListItem.Switcher(page.monthText)
    val area = when (val body = monthBody(page)) {
        MonthBody.Loading -> listOf(MonthListItem.Loading(LoadingSite.Budget, 0.dp))
        MonthBody.QueryFailed -> emptyList()
        is MonthBody.Empty -> listOf(MonthListItem.Empty(body.text))
        is MonthBody.Content -> listOf(
            MonthListItem.Table(totalsTable(TransactionType.EXPENSE, body.state)),
            MonthListItem.Table(totalsTable(TransactionType.INCOME, body.state)),
            MonthListItem.Label(MonthText(MonthlyScreenTexts.RECORDS, MonthTextRole.Label, AmountRole.Muted)),
        ) + body.state.records.map { MonthListItem.Record(it.id, monthRecordCard(it)) }
    }
    return listOf(switcher) + area
}

/** How the page is entered: from another page (the current month), or back from the edit of a record (the month that was selected). */
internal enum class MonthEntry { Open, Reload }

/**
 * Keeps the model of the month list while the edit of a record is open: the page leaves the screen then, and coming back reads the
 * month that was selected (月度檢視-月份清單 情境: 點擊紀錄列). The signal "this entry is the return from the edit" is not held here:
 * `AppRoot` owns it ([MonthReturnSignal]), so it ends with the page state. One keeper per process, held by [AppContainer].
 */
internal class MonthlyPageKeeper {
    var model: MonthlyPageModel? = null

    /** The switch 清單 / 圖表 of the page: it keeps the month and the view while the edit of a row is open. */
    var switch: MonthlyViewSwitch? = null

    /** The model of the chart view, made together with [model] (one database open). */
    var charts: MonthlyChartsPageModel? = null

    /** The return from the edit of a record reads the month that was selected; every other entry opens the current month. */
    fun enter(returning: Boolean): MonthEntry = if (returning && model != null) MonthEntry.Reload else MonthEntry.Open

    /** The kept model, or the one that [create] makes (and keeps) on the first entry of the process. */
    suspend fun modelOr(create: suspend () -> MonthlyPageModel): MonthlyPageModel = model ?: create().also { model = it }
}

/** The model of the month list over [monthly]; [today] gives the month that an entry opens. */
internal fun monthlyPageModel(monthly: MonthlyService, today: () -> CalendarDate) = MonthlyPageModel(MonthlyViewModel(monthly), today)

/** The page after the first entry failed outside the model (the database cannot open): no rows, no Loading, the message, the current month. */
internal fun entryFailedPage(month: YearMonth) =
    MonthlyPageState(month, loading = false, content = null, message = ActionOutcome.Failure(QUERY_FAILED_MESSAGE))

/**
 * The Compose state of the month list. [page] is an immutable [MonthlyPageState] in a `mutableStateOf`: every step that the
 * screen takes replaces it with the state that [MonthlyPageModel] returns, so Compose compares the values and redraws what changed.
 * The screen and the tests run the same steps.
 */
internal class MonthlyScreenState(private val model: MonthlyPageModel) {
    var page: MonthlyPageState by mutableStateOf(model.state)
        private set

    private var reported: MonthlyPageState? = null

    fun begin(entry: MonthEntry) {
        page = when (entry) {
            MonthEntry.Open -> model.open()
            MonthEntry.Reload -> model.reload()
        }
    }

    fun previous() {
        page = model.previousMonth()
    }

    fun next() {
        page = model.nextMonth()
    }

    fun reload() {
        page = model.reload()
    }

    /** Shows [month], the month that the switch 清單 / 圖表 holds, and waits for its read. */
    fun show(month: YearMonth) {
        page = model.show(month)
    }

    /** What a tap on [row] does ([MonthlyPageModel.tap]). */
    fun tap(row: RecordItem): MonthTap = model.tap(row)

    /** The read of the waiting query; call it off the main thread. */
    fun read(): MonthlyPageState = model.load()

    fun publish(state: MonthlyPageState) {
        page = state
    }

    /**
     * The message that the end of a read shows, once per result: two reads that end with the same state (a switch while a read ran)
     * show one message.
     */
    fun takeMessage(end: MonthlyPageState): ActionOutcome.Failure? {
        val message = end.message
        if (message == null || end === reported) return null
        reported = end
        return message
    }

    /** An error that the model did not catch (the database cannot open): the loading card goes off and the query failure shows. */
    fun stopWithQueryFailure() {
        page = page.copy(loading = false, message = ActionOutcome.Failure(QUERY_FAILED_MESSAGE))
    }

    /**
     * The end of a step: reads the waiting query with [read] and shows its result; the message of the result shows once. A failure
     * outside the model stops the loading and shows the query failure message. A cancelled read shows nothing. Gives the page that the
     * step ended on (the page after a failure outside the model).
     */
    suspend fun finish(read: suspend () -> MonthlyPageState, onMessage: (String, Boolean) -> Unit): MonthlyPageState =
        try {
            val end = read()
            publish(end)
            takeMessage(end)?.let { onMessage(it.message, true) }
            end
        } catch (e: Exception) {
            rethrowCancellation(e)
            stopWithQueryFailure()
            onMessage(QUERY_FAILED_MESSAGE, true)
            page
        }
}

/**
 * Everything that the month list does from the entry on: the entry (the kept model, the failed entry), the steps of the switcher
 * (a step before the entry worked tries the entry again), and the reload key. The composable only forwards to it. [reloadKey] is
 * the key of the first composition; a later key reads the month in view again. One entry runs at a time: a tap that comes while the
 * entry opens the database waits for it and takes the state that it made (one model, one `begin`).
 */
internal class MonthlyPageSession(
    private val keeper: MonthlyPageKeeper,
    private val today: () -> CalendarDate,
    private val createModel: suspend () -> MonthlyPageModel,
    private val read: suspend (MonthlyScreenState) -> MonthlyPageState,
    private val onMessage: (String, Boolean) -> Unit,
    reloadKey: Int,
) {
    /** The state of the page; null until the entry worked. */
    var screen: MonthlyScreenState? by mutableStateOf(null)
        private set

    private var entryFailed: MonthlyPageState? by mutableStateOf(null)
    private val placeholder = MonthlyPageState(today().yearMonth, loading = true, content = null, message = null)
    private var seenReloadKey = reloadKey
    private val entering = Mutex()

    /** What the page draws: the state of the entry, the stopped page of a failed entry, or Loading for the current month. */
    val page: MonthlyPageState get() = screen?.page ?: entryFailed ?: placeholder

    /** Opens the page ([returning]: coming back from the record edit) and reads it. */
    suspend fun enter(returning: Boolean) {
        screenOrEntry(returning)?.let { finish(it) }
    }

    /** One step of the switcher; before the entry worked, the entry is tried again first. */
    suspend fun act(step: MonthlyScreenState.() -> Unit, returning: Boolean) {
        val s = screenOrEntry(returning) ?: return
        s.step()
        finish(s)
    }

    /**
     * Shows [month] (the month that the switch holds) and reads it. Gives the page that the read ended on, or null when the entry failed (a
     * second call tries the entry again).
     */
    suspend fun showMonth(month: YearMonth, returning: Boolean): MonthlyPageState? {
        val s = screenOrEntry(returning) ?: return null
        s.show(month)
        return finish(s)
    }

    /** True when the models exist; a failed entry is tried again. */
    suspend fun ready(returning: Boolean): Boolean = screenOrEntry(returning) != null

    /** What a tap on [row] does; nothing before the entry worked. */
    fun tap(row: RecordItem): MonthTap = screen?.tap(row) ?: MonthTap.Ignored

    /** A tap on `chevron_left`: one month back. */
    suspend fun previous(returning: Boolean) = act({ previous() }, returning)

    /** A tap on `chevron_right`: one month on. */
    suspend fun next(returning: Boolean) = act({ next() }, returning)

    /** The first key enters the page (also again after a failed entry); a new key reads the month in view again. */
    suspend fun onReloadKey(key: Int, returning: Boolean) {
        val s = screen
        if (s == null) {
            seenReloadKey = key
            enter(returning)
            return
        }
        if (key == seenReloadKey) return
        seenReloadKey = key
        s.reload()
        finish(s)
    }

    /** The state of the page, or a new entry when there is none; a second caller waits for the entry that runs and takes its state. */
    private suspend fun screenOrEntry(returning: Boolean): MonthlyScreenState? = entering.withLock { screen ?: create(returning) }

    private suspend fun create(returning: Boolean): MonthlyScreenState? = try {
        val entry = keeper.enter(returning)
        val created = MonthlyScreenState(keeper.modelOr(createModel))
        created.begin(entry)
        // The page draws `screen` first from now on, so the stopped page of an earlier failed entry no longer shows.
        screen = created
        created
    } catch (e: Exception) {
        rethrowCancellation(e)
        entryFailed = entryFailedPage(today().yearMonth)
        onMessage(QUERY_FAILED_MESSAGE, true)
        null
    }

    private suspend fun finish(s: MonthlyScreenState) = s.finish({ read(s) }, onMessage)
}

/** The two models that the page needs, made together in one open of the database. */
internal class MonthlyModels(val list: MonthlyPageModel, val charts: MonthlyChartsPageModel)

/** One Loading card of the month page: its [title] and, for the card of the ring, the type switch with the type that is [typeToggle]. */
internal data class SkeletonCard(val title: String, val typeToggle: ChartType? = null)

/** One part of the month page under the top bar, top to bottom; [key] is its key in the lazy list. */
internal sealed class MonthPageItem(val key: String) {
    /** The month switcher and the view switch (frame node 251:336). */
    data class Filter(val monthText: String, val view: MonthlyView) : MonthPageItem("filter")

    /** The Loading cards of a view: two for the list (frame 252:178), three for the charts (frame 252:4). */
    data class Skeleton(val id: String, val cards: List<SkeletonCard>) : MonthPageItem(id)

    /** A part of the list view that [monthListItems] gives: a table, the label, a record card, or the no-data card. */
    data class OfList(val item: MonthListItem) : MonthPageItem(item.key)

    data class RingCard(val type: ChartType, val ring: RingChartState) : MonthPageItem("ring")

    data class BarsCard(val bars: BarChartState) : MonthPageItem("bars")

    data class LineCard(val line: LineChartState) : MonthPageItem("line")
}

/**
 * The parts of the month page for the state of the switch (月度檢視-月份清單.md 篩選, 情境, 圖表; frames `stage-4 月份清單 ...` and
 * `stage-4 月份圖表 ...`): the filter, then the area of the shown view. While the switch loads the shown view the area is its Loading cards,
 * also when the list model still holds the rows of an earlier visit. A first failure shows nothing under the filter.
 */
internal fun monthPageItems(switch: MonthlyViewSwitchState, list: MonthlyPageState, charts: MonthlyChartsPageState): List<MonthPageItem> {
    val area = when (switch.view) {
        MonthlyView.LIST -> {
            val loading = MonthPageItem.Skeleton(
                "skeleton-list", listOf(SkeletonCard(MonthlyScreenTexts.TOTALS_LOADING_TITLE), SkeletonCard(MonthlyScreenTexts.RECORDS)),
            )
            if (MonthlyView.LIST in switch.loads) listOf(loading)
            else monthListItems(list).drop(1).map { if (it is MonthListItem.Loading) loading else MonthPageItem.OfList(it) }
        }
        MonthlyView.CHARTS -> when (val body = chartsBody(charts, loading = MonthlyView.CHARTS in switch.loads)) {
            ChartsBody.Loading -> listOf(
                MonthPageItem.Skeleton(
                    "skeleton-charts",
                    listOf(SkeletonCard(MonthlyChartTexts.RING_TITLE, charts.type), SkeletonCard(MonthlyChartTexts.BARS_TITLE), SkeletonCard(MonthlyChartTexts.LINE_TITLE)),
                ),
            )
            is ChartsBody.Charts -> listOf(MonthPageItem.RingCard(body.type, body.ring), MonthPageItem.BarsCard(body.state.bars), MonthPageItem.LineCard(body.state.line))
            ChartsBody.Unavailable -> emptyList()
        }
    }
    return listOf(MonthPageItem.Filter(switch.monthText, switch.view)) + area
}

/** The parts of a ring as `:shared` gives them; the arc of a block follows its amount. */
internal fun monthRingParts(ring: RingChartState): List<ChartPart> =
    ring.blocks.map { ChartPart(it.name, it.amountText, it.percentText, it.amount, it.isOthers, it.tapText) }

/** The twelve months of the bars as `:shared` gives them. */
internal fun monthChartBars(bars: BarChartState): List<ChartMonthBar> =
    bars.items.map { ChartMonthBar(it.label, it.income, it.expense, it.incomeTapText, it.expenseTapText) }

/** The twelve points of the line as `:shared` gives them. */
internal fun monthLinePoints(line: LineChartState): List<ChartLinePoint> = line.points.map { ChartLinePoint(it.label, it.netAssets, it.tapText) }

/**
 * Everything that the month page does from the entry on: the switch 清單 / 圖表 ([MonthlyViewSwitch]) with its tickets, the list ([MonthlyPageSession]) and
 * the charts ([MonthlyChartsPageModel]) that it loads, the messages, and the reload key. The composable only forwards to it. After each call of
 * the switch, the loads that the call started run (the contract of [MonthlyViewSwitch]); the end of a load goes through `settle`, so a load that
 * a newer one replaced changes nothing. The switch, the list page, and the chart page are immutable values in Compose state, so the page
 * draws again when one of them changes.
 */
internal class MonthlyViewSession(
    private val keeper: MonthlyPageKeeper,
    private val today: () -> CalendarDate,
    createModels: suspend () -> MonthlyModels,
    readList: suspend (MonthlyScreenState) -> MonthlyPageState,
    private val readCharts: suspend (MonthlyChartsPageModel, YearMonth, Int) -> MonthlyChartsPageState,
    private val onMessage: (String, Boolean) -> Unit,
    reloadKey: Int,
) {
    private val list = MonthlyPageSession(
        keeper = keeper,
        today = today,
        createModel = { createModels().also { keeper.charts = it.charts }.list },
        read = readList,
        onMessage = onMessage,
        reloadKey = reloadKey,
    )

    /** The switch as the page draws it; before the entry it is the list of the current month, loading. */
    var switch: MonthlyViewSwitchState by mutableStateOf(MonthlyViewSwitchState(MonthlyView.LIST, today().yearMonth, mapOf(MonthlyView.LIST to 0)))
        private set

    /** The chart page as the page draws it. */
    var charts: MonthlyChartsPageState by mutableStateOf(MonthlyChartsPageState(today().yearMonth, content = null, type = ChartType.EXPENSE, message = null))
        private set

    val listPage: MonthlyPageState get() = list.page

    /** What the page draws. */
    val items: List<MonthPageItem> get() = monthPageItems(switch, listPage, charts)

    private var seenReloadKey = reloadKey
    private var reportedChartsMessage: UserMessage? = null

    private fun switchModel(): MonthlyViewSwitch = keeper.switch ?: MonthlyViewSwitch(today).also { keeper.switch = it }

    /**
     * Opens the page ([returning]: coming back from the edit of a row, which reads the month in view of the same view again; any other entry opens
     * the list on the current month and forgets the charts of an earlier visit) and runs the load that this starts.
     */
    suspend fun enter(returning: Boolean) {
        val entry = keeper.enter(returning)
        val model = switchModel()
        val before = model.state.loads
        switch = if (entry == MonthEntry.Reload) model.reload() else model.open()
        keeper.charts?.let { charts = if (entry == MonthEntry.Open) it.open(model.state.month) else it.state }
        runStarted(before, returning)
    }

    /** A tap on `chevron_left`: one month back, for the shown view only. */
    suspend fun previous(returning: Boolean) = step(returning) { it.previousMonth() }

    /** A tap on `chevron_right`: one month on, for the shown view only. */
    suspend fun next(returning: Boolean) = step(returning) { it.nextMonth() }

    /** A tap on an option of the view switch. */
    suspend fun selectView(view: MonthlyView, returning: Boolean) = step(returning) { it.select(view) }

    /** A tap on an option of the type switch of the ring: no read. */
    fun selectType(type: ChartType) {
        keeper.charts?.let { charts = it.selectType(type) }
    }

    /** The first key enters the page (also again after a failed entry); a later key reads the shown view again. */
    suspend fun onReloadKey(key: Int, returning: Boolean) {
        if (list.screen == null) {
            seenReloadKey = key
            enter(returning)
            return
        }
        if (key == seenReloadKey) return
        seenReloadKey = key
        step(returning) { it.reload() }
    }

    /** What a tap on the row [id] of the list does: nothing outside the list view or for a row that is not shown. */
    fun tap(id: String): MonthTap {
        if (switch.view != MonthlyView.LIST) return MonthTap.Ignored
        val row = listPage.content?.records?.firstOrNull { it.id == id } ?: return MonthTap.Ignored
        return list.tap(row)
    }

    private suspend fun step(returning: Boolean, change: (MonthlyViewSwitch) -> MonthlyViewSwitchState) {
        val model = switchModel()
        val before = model.state.loads
        switch = change(model)
        runStarted(before, returning)
    }

    /** Runs the loads that the last call of the switch started: each entry of the loads whose ticket is new, for the month of the state. */
    private suspend fun runStarted(before: Map<MonthlyView, Int>, returning: Boolean) {
        val after = switchModel().state
        after.loads.filter { (view, ticket) -> before[view] != ticket }.forEach { (view, ticket) ->
            when (view) {
                MonthlyView.LIST -> loadList(after.month, ticket, returning)
                MonthlyView.CHARTS -> loadCharts(after.month, ticket, returning)
            }
        }
    }

    private suspend fun loadList(month: YearMonth, ticket: Int, returning: Boolean) {
        val end = list.showMonth(month, returning)
        switch = switchModel().settle(MonthlyView.LIST, end?.month ?: month, ticket)
    }

    private suspend fun loadCharts(month: YearMonth, ticket: Int, returning: Boolean) {
        val model = if (list.ready(returning)) keeper.charts else null
        if (model == null) {
            switch = switchModel().settle(MonthlyView.CHARTS, month, ticket)
            return
        }
        val end = try {
            readCharts(model, month, ticket)
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }
        if (end == null) {
            onMessage(QUERY_FAILED_MESSAGE, true)
            switch = switchModel().settle(MonthlyView.CHARTS, month, ticket)
            return
        }
        charts = end
        end.message?.takeIf { it != reportedChartsMessage }?.let {
            reportedChartsMessage = it
            onMessage(it.text, it.isError)
        }
        switch = switchModel().settle(MonthlyView.CHARTS, end.month, ticket)
    }
}

/** The chart whose detail shows, and the part of it: the block of the ring, the month and the side of a bar, or the point of the line. */
internal enum class MonthChart { Ring, Bars, Line }

internal data class ChartSelection(val chart: MonthChart, val index: Int, val side: ChartBarSide = ChartBarSide.Income)

/**
 * The month page below the top bar, drawn from [items] (frames `stage-4 月份清單 ...`, `stage-4 月份圖表 ...`): the filter, then the area of the
 * view. A tap on a bar, a block, or a point shows its detail; a tap anywhere else closes it, and so does a change of the figures. The page has no
 * state of its own for the data: [MonthlyViewSession] decides, and the handlers send the taps out.
 */
@Composable
internal fun MonthPageContent(
    items: List<MonthPageItem>,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectView: (MonthlyView) -> Unit,
    onSelectType: (ChartType) -> Unit,
    onTapRow: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val figures = items.filter { it is MonthPageItem.RingCard || it is MonthPageItem.BarsCard || it is MonthPageItem.LineCard }
    val selection = remember(figures) { mutableStateOf<ChartSelection?>(null) }
    val close = remember(selection) { { selection.value = null } }
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    LazyColumn(
        modifier.fillMaxSize().onAnyTap(close),
        contentPadding = PaddingValues(TEAL_FINANCE_MONTH_LIST_PADDING),
        verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_LIST_GAP),
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is MonthPageItem.Filter -> MonthFilterRow(item, onPrevious, onNext, onSelectView)
                is MonthPageItem.Skeleton -> Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_LIST_GAP)) {
                    item.cards.forEach { card ->
                        ChartSkeletonCard(
                            card.title, MonthlyScreenTexts.LOADING_TEXT,
                            action = card.typeToggle?.let { type -> { TypeToggle(type, onSelectType) } },
                        )
                    }
                }
                is MonthPageItem.OfList -> when (val part = item.item) {
                    is MonthListItem.Empty -> EmptyCard(part.text)
                    is MonthListItem.Table -> TotalsCard(part.table)
                    is MonthListItem.Label -> MonthLineText(part.text, type = null)
                    is MonthListItem.Record -> MonthRecordCardView(part.card) { onTapRow(part.id) }
                    is MonthListItem.Switcher, is MonthListItem.Loading -> Unit
                }
                is MonthPageItem.RingCard -> MonthRingCard(
                    title = MonthlyChartTexts.RING_TITLE,
                    typeToggle = { TypeToggle(item.type, onSelectType) },
                    parts = monthRingParts(item.ring),
                    emptyText = item.ring.emptyText,
                    selected = selection.value?.takeIf { it.chart == MonthChart.Ring }?.index,
                    onSelect = { index -> selection.value = index?.let { ChartSelection(MonthChart.Ring, it) } },
                    colorOf = { index, isOther -> monthRingColor(item.type, index, isOther, scheme, extra) },
                    ringDescription = MonthlyChartTexts.RING_TITLE,
                )
                is MonthPageItem.BarsCard -> MonthBarsCard(
                    title = MonthlyChartTexts.BARS_TITLE,
                    legend = listOf(ChartType.INCOME.label to ChartBarKind.Income, ChartType.EXPENSE.label to ChartBarKind.Expense),
                    bars = monthChartBars(item.bars),
                    emptyText = item.bars.emptyText,
                    selected = selection.value?.takeIf { it.chart == MonthChart.Bars }?.let { it.index to it.side },
                    onSelect = { index, side -> selection.value = ChartSelection(MonthChart.Bars, index, side) },
                )
                is MonthPageItem.LineCard -> MonthLineCard(
                    title = MonthlyChartTexts.LINE_TITLE,
                    points = monthLinePoints(item.line),
                    emptyText = item.line.emptyText,
                    selected = selection.value?.takeIf { it.chart == MonthChart.Line }?.index,
                    onSelect = { index -> selection.value = ChartSelection(MonthChart.Line, index) },
                )
            }
        }
    }
}

/**
 * The month page, drawn like the `stage-4 月份清單` and `stage-4 月份圖表` frames: top bar, month switcher with the view switch, and the area of the
 * shown view. Every decision (which parts show, which month the switcher shows, which load runs, how the page is entered) comes from
 * [MonthlyViewSession], [monthPageItems], and the models of `:shared`. [returning] is true when this entry is the return from the edit of a record
 * or of a payment ([MonthReturnSignal]). A tap on a payment row opens the payment edit with [onOpenPayment] (its month is the month that the
 * page shows again).
 */
@Composable
fun MonthlyScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    returning: Boolean,
    onOpenRecord: (String) -> Unit,
    onOpenPayment: (String, YearMonth) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestMessage by rememberUpdatedState(onMessage)
    val session = remember {
        MonthlyViewSession(
            keeper = app.monthlyPageKeeper,
            today = ::systemToday,
            createModels = {
                app.db { services ->
                    MonthlyModels(
                        monthlyPageModel(services.monthly, ::systemToday),
                        MonthlyChartsPageModel(MonthlyChartsViewModel(services.monthlyCharts), systemToday().yearMonth),
                    )
                }
            },
            readList = { s -> app.db { s.read() } },
            readCharts = { model, month, ticket -> app.db { model.load(month, ticket) } },
            onMessage = { text, error -> latestMessage(text, error) },
            reloadKey = reloadKey,
        )
    }

    // The first run enters the page; a later change of the reload key (a catch-up that generated records, or a tap on the tab) reads the shown
    // view again.
    LaunchedEffect(reloadKey) { session.onReloadKey(reloadKey, returning) }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(MonthlyScreenTexts.TITLE)
        MonthPageContent(
            session.items,
            onPrevious = { scope.launch { session.previous(returning) } },
            onNext = { scope.launch { session.next(returning) } },
            onSelectView = { view -> scope.launch { session.selectView(view, returning) } },
            onSelectType = session::selectType,
            onTapRow = { id ->
                when (val tap = session.tap(id)) {
                    is MonthTap.OpenRecord -> onOpenRecord(tap.id)
                    is MonthTap.OpenPayment -> onOpenPayment(tap.id, tap.month)
                    is MonthTap.Message -> latestMessage(tap.message.text, tap.message.isError)
                    MonthTap.Ignored -> Unit
                }
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** The month switcher at the start and the view switch at the end (frame node 251:336); they wrap onto two lines when the row has no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthFilterRow(filter: MonthPageItem.Filter, onPrevious: () -> Unit, onNext: () -> Unit, onSelectView: (MonthlyView) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_LIST_GAP),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        MonthPillSwitcher(MonthText(filter.monthText, MonthTextRole.Switcher, AmountRole.Normal), onPrevious, onNext)
        PillToggle(
            MonthlyView.entries.map { it to it.label }, filter.view,
            TEAL_FINANCE_VIEW_TOGGLE_OPTION_WIDTH, TEAL_FINANCE_VIEW_TOGGLE_OPTION_HEIGHT,
            ::tealFinanceViewToggleTextStyle, onSelectView,
        )
    }
}

/** The type switch of the ring (frame node 251:345): 支出 and 收入. */
@Composable
private fun TypeToggle(type: ChartType, onSelect: (ChartType) -> Unit) {
    PillToggle(
        ChartType.entries.map { it to it.label }, type,
        TEAL_FINANCE_TYPE_TOGGLE_OPTION_WIDTH, TEAL_FINANCE_TYPE_TOGGLE_OPTION_HEIGHT,
        ::tealFinanceTypeToggleTextStyle, onSelect,
    )
}

/**
 * A pill with one option beside the other (frame nodes 251:337, 251:345): the surface fill, the 1 dp border, and the selected option filled with
 * the primary colour and its text in the colour on it. An option is at least [optionWidth] x [optionHeight].
 */
@Composable
private fun <T> PillToggle(
    options: List<Pair<T, String>>,
    selected: T,
    optionWidth: Dp,
    optionHeight: Dp,
    textStyle: (Typography, Boolean) -> TextStyle,
    onSelect: (T) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(TealFinancePillShape)
            .background(scheme.surface)
            .border(TEAL_FINANCE_TOGGLE_BORDER, tealFinanceFieldOutlineColor(scheme), TealFinancePillShape)
            .padding(TEAL_FINANCE_TOGGLE_BORDER),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                Modifier
                    .widthIn(min = optionWidth)
                    .heightIn(min = optionHeight)
                    .then(if (isSelected) Modifier.background(scheme.primary) else Modifier)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = textStyle(MaterialTheme.typography, isSelected), color = if (isSelected) scheme.onPrimary else scheme.onSurface, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** A text of the month list in its style, its colour (for a card or table of [type]), and its line box. */
@Composable
private fun MonthLineText(
    text: MonthText,
    type: TransactionType?,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val lines = remember { MonthLineCount() }
    Text(
        text.text,
        modifier.monthTextBox(text.style, lines),
        onTextLayout = {
            lines.value = it.lineCount
            lines.baselineSpanPx = if (it.lineCount > 1) it.multiParagraph.getLineBaseline(it.lineCount - 1) - it.multiParagraph.getLineBaseline(0) else 0f
        },
        color = monthTextColor(text, type, MaterialTheme.colorScheme, MaterialTheme.extraColors),
        textAlign = textAlign,
        overflow = overflow,
        maxLines = text.style.maxLines,
        softWrap = text.style.wraps,
        style = monthTextStyle(text.style, MaterialTheme.typography),
    )
}

/** The month switcher of the frames: a pill of 118 x 40 with `chevron_left`, the month, and `chevron_right` (frame 102:84). */
@Composable
private fun MonthPillSwitcher(monthText: MonthText, onPrevious: () -> Unit, onNext: () -> Unit) {
    val border = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)
    Row(
        Modifier
            .height(TEAL_FINANCE_MONTH_SWITCHER_HEIGHT)
            .widthIn(min = TEAL_FINANCE_MONTH_SWITCHER_MIN_WIDTH)
            .clip(TealFinancePillShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(TEAL_FINANCE_OUTLINE_TAG_BORDER, border, TealFinancePillShape)
            .padding(horizontal = tealFinanceMonthSwitcherPadding()),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        SwitcherArrow(TealFinanceIcons.ChevronLeft, MonthlyScreenTexts.PREVIOUS, onPrevious)
        MonthLineText(monthText, type = null)
        SwitcherArrow(TealFinanceIcons.ChevronRight, MonthlyScreenTexts.NEXT, onNext)
    }
}

/** An arrow of the switcher: a tap switches, a press-and-hold shows its hint (the specification: icon 提示「上個月」). */
@Composable
private fun SwitcherArrow(icon: ImageVector, hint: String, onClick: () -> Unit) {
    TooltipOnLongPress(hint, onClick = onClick) { trigger ->
        Box(Modifier.size(width = TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH, height = TEAL_FINANCE_MONTH_SWITCHER_HEIGHT).then(trigger), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = hint, Modifier.size(TEAL_FINANCE_MONTH_SWITCHER_ICON))
        }
    }
}

/**
 * One category table as a card (frame 102:90): the parts of [TotalsTableView.parts], each text in the box of its frame layer, so the
 * card is 178 / 149 high as in the frame.
 */
@Composable
private fun TotalsCard(table: TotalsTableView) {
    Column(Modifier.cardModifier().padding(TEAL_FINANCE_MONTH_TABLE_PADDING), Arrangement.spacedBy(TEAL_FINANCE_MONTH_TABLE_GAP)) {
        table.parts.forEach { part ->
            when (part) {
                is TotalsPart.Text -> MonthLineText(part.text, table.sumType)
                is TotalsPart.Line -> TotalsLine(part, table.sumType)
                TotalsPart.Divider -> HorizontalDivider(color = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), thickness = TEAL_FINANCE_MONTH_TABLE_DIVIDER)
            }
        }
    }
}

/**
 * A row of a table: the category at the start, the amount at the end. The amount takes the width that it needs, so it always shows
 * whole; the category takes the rest (196 of 324 or more) and ends with an ellipsis when it is longer.
 */
@Composable
private fun TotalsLine(line: TotalsPart.Line, type: TransactionType) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP), Alignment.CenterVertically) {
        MonthLineText(line.label, type, Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
        MonthLineText(line.amount, type, textAlign = TextAlign.End)
    }
}

/**
 * One record as a card (frames 102:2, 102:186): the summary on the left, the amount lines on the right; a tap edits the record.
 * Each text has the line box of its frame layer as its line height (a long title or note wraps by whole lines of the frame).
 */
@Composable
private fun MonthRecordCardView(card: MonthRecordCard, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    Layout(
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_RECORD_GAP)) {
                MonthLineText(card.titleText, card.type)
                Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_TAG_GAP)) {
                    card.tags.forEach { OutlineTag(it.text, monthTagColors(it.kind, scheme, extra)) }
                }
                card.summaryTexts.forEach { MonthLineText(it, card.type) }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_MONTH_AMOUNT_GAP)) {
                card.amountLines.forEach { MonthLineText(it, card.type) }
            }
        },
        modifier = Modifier.cardModifier().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = TEAL_FINANCE_MONTH_RECORD_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL),
    ) { measurables, constraints ->
        // The amounts are at the end of the card, beside the texts (frames 102:2, 102:186). When the amounts need more than
        // MONTH_RECORD_AMOUNT_MAX_SHARE of the card (a large amount with a large system font), they go under the texts, so the texts
        // keep the width of the card.
        val gap = TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val amounts = measurables[1].measure(loose)
        val beside = amounts.width <= constraints.maxWidth * MONTH_RECORD_AMOUNT_MAX_SHARE
        val textWidth = if (beside) maxOf(0, constraints.maxWidth - amounts.width - gap) else constraints.maxWidth
        val texts = measurables[0].measure(loose.copy(minWidth = textWidth, maxWidth = textWidth))
        val under = TEAL_FINANCE_MONTH_RECORD_GAP.roundToPx()
        val height = if (beside) maxOf(texts.height, amounts.height) else texts.height + under + amounts.height
        layout(constraints.maxWidth, height.coerceIn(constraints.minHeight, maxOf(constraints.minHeight, constraints.maxHeight))) {
            texts.place(0, 0)
            amounts.place(constraints.maxWidth - amounts.width, if (beside) 0 else texts.height + under)
        }
    }
}

/** The largest share of the width of a record card that the amounts take beside the texts; wider amounts go under the texts. */
private const val MONTH_RECORD_AMOUNT_MAX_SHARE = 0.6f
