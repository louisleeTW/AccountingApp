package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyPageState
import com.accountingapp.presentation.RecordItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import com.accountingapp.app.theme.TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT
import com.accountingapp.app.theme.exactLineBox
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_HINT_BLOCK
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_ICON
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_MARK_RADIUS
import com.accountingapp.app.theme.TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.tealFinanceFormButtonGap
import com.accountingapp.app.theme.tealFinanceRecurringMarkFill
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryFill
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryTextStyle
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.DeleteDialogView
import com.accountingapp.presentation.FieldLook
import com.accountingapp.presentation.MinimumDialogView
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.unit.Dp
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
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.accountingapp.app.theme.TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON
import com.accountingapp.app.theme.tealFinanceMinimumBalanceEntryHeight
import com.accountingapp.presentation.DialogButtonLook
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
                    fetchRate = app.rateFetcher::fetch, stores = it.stores, location = source,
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
                is SaveOutcome.Stay, is SaveOutcome.ConfirmMinimum -> changed()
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

    fun deleteConfirmed() {
        val current = model ?: return
        val id = current.beginDelete() ?: return
        changed()
        scope.launch {
            val outcome = try {
                app.db { current.performDelete(id) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                current.deleteFailedOutcome()
            }
            when (val result = current.finishDelete(outcome)) {
                is DeleteOutcome.Deleted -> onDone(result.message, false)
                is DeleteOutcome.GoBack -> onDone(result.message, true)
                is DeleteOutcome.Failed -> changed()
            }
        }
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
            DeleteRecordDialog(dialog, onCancel = { if (m.cancelDelete()) changed() }, onConfirm = ::deleteConfirmed)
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
            .height(TEAL_FINANCE_RECURRING_MARK_HEIGHT)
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
private fun RecordFormFields(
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
) {
    val form = view.form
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
        if (view.showsRate && !view.showsToAccount) RateFields(view, form.rateText, m, onFetchRate, edit = ::edit)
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
        if (view.showsRate && view.showsToAccount) RateFields(view, form.rateText, m, onFetchRate, edit = ::edit)
        if (view.showsAmountIn) {
            FormTextField(
                value = form.amountInText,
                onValueChange = { text -> edit { m.setAmountIn(text) } },
                label = view.amountInLabel,
                placeholder = view.amountInPlaceholder,
                error = view.amountInError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                valueTransformation = ThousandsSeparatorTransformation,
                suffix = view.amountInCurrencyCode,
            )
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

/** The minimum balance dialog (size S): one boxed line per account, with the balance after the save in the warning colour. */
@Composable
private fun MinimumBalanceDialog(dialog: MinimumDialogView, onBack: () -> Unit, onConfirm: () -> Unit) {
    val warning = MaterialTheme.extraColors.warning
    DialogFrame(
        title = dialog.title,
        saving = false,
        onDismiss = onBack,
        actions = {
            // Four characters: 88 x 40 (frames 36:713, 36:715, 58:75, 58:77), the label 56 and 16 on each side. No write runs, so the
            // buttons keep their normal colours.
            DialogCancelButton(dialog.backLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onBack, TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS)
            DialogConfirmButton(dialog.confirmLabel, DialogButtonLook.READY, DialogKind.DiscardChanges, onConfirm, TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS)
        },
    ) {
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP)) {
            dialog.lines.forEach { line ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(tealFinanceMinimumBalanceEntryFill(warning))
                        .border(1.dp, warning, MaterialTheme.shapes.small)
                        // A box is as high as its icon allows (50) and 68 with two text lines (frames 36:700, 58:68).
                        .heightIn(min = tealFinanceMinimumBalanceEntryHeight(textLines = 1))
                        .padding(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING), // 13: the border and 12 (frame 36:700)
                    Arrangement.spacedBy(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP),
                    Alignment.Top,
                ) {
                    Icon(TealFinanceIcons.Warning, contentDescription = null, Modifier.size(TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_ICON), tint = warning)
                    Text(
                        buildAnnotatedString {
                            append(line.accountName + "：")
                            withStyle(SpanStyle(color = warning)) { append(line.balanceText) }
                            append("，" + line.minimumText)
                        },
                        style = tealFinanceMinimumBalanceEntryTextStyle(MaterialTheme.typography),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** The delete dialog (size S). While deleting, the mask covers it and both buttons are off; a failure shows under the sentence. */
@Composable
private fun DeleteRecordDialog(dialog: DeleteDialogView, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(dialog.deleting)
    DialogFrame(
        title = dialog.title,
        saving = dialog.deleting,
        savingLayer = LayerKind.DeleteRecordDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(dialog.cancelLabel, look, DialogKind.DeleteRecord, onCancel, TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS)
            DialogConfirmButton(dialog.confirmLabel, look, DialogKind.DeleteRecord, onConfirm, TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS)
        },
    ) {
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        dialog.error?.let { MessageBanner(it) }
    }
}

/**
 * The home page, drawn like the `stage-2 ` frames of 首頁總覽: top bar with the 週期紀錄 button, total assets card,
 * 新增紀錄 button, and the account area. Everything that decides what the account area shows comes from [homeView]
 * (`:shared`); the Compose state that holds each value is listed here:
 * - [page] (an immutable [HomePageState] that [HomePageModel] returns: last loaded content, loading, load failure);
 * - [holdLoading] (a parameter, from `CatchUpState.holdsHome` in `AppRoot`): the catch-up of the app start runs;
 * - [reloadKey] (from `AppRoot`): a navigation to home, or a catch-up that generated records, reads again.
 * All of them are read in the body, so a change of any one redraws the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    app: AppContainer,
    reloadKey: Int,
    holdLoading: Boolean,
    onMessage: (String, Boolean) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenStores: () -> Unit,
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
            pageModel.load { HomeModel(AccountListModel(services.accounts, services.balances)).load() }
        }
        page = end.page
        end.message?.let { onMessage(it.message, true) }
        pulled = false
    }

    val view = page.view(holdLoading)
    val sections = homeSections(view.body)
    Column(Modifier.fillMaxSize()) {
        PageTopBar("首頁", endContent = { HomeActionButtons(onOpenRecurring, onOpenStores) })
        PullToRefreshBox(
            isRefreshing = pulled && page.loading,
            onRefresh = {
                if (page.acceptsRefresh(holdLoading)) {
                    pulled = true
                    refreshKey++
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            // The whole content scrolls (frame 窄版 390): the total card stays above the account list.
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sections.showsTotalCard) item { TotalAssetsCard(view.totalText, Modifier.padding(bottom = 4.dp)) }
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
                if (sections.showsAccountsLabel) item {
                    // 17 high (frames 44:19, 44:92, 44:140): the first card starts at 259.
                    Text(
                        "帳戶",
                        Modifier.padding(top = 4.dp).exactLineBox(TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT),
                        style = MaterialTheme.typography.labelLarge,
                        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                    )
                }
                // The first load failed: no total card, no label, no list (frame 119:257); only the message shows.
                if (sections.showsAccountArea) when (val body = view.body) {
                    HomeBody.Loading -> item { LoadingCard(LoadingSite.Home, margin = 0.dp) }
                    HomeBody.Unavailable -> Unit
                    is HomeBody.Empty -> item { EmptyCard(body.message) }
                    is HomeBody.Accounts -> items(body.rows, key = { it.id }) { HomeAccountCard(it) }
                }
            }
        }
    }
}

/** The buttons at the end of the top bar (frame 97:80): 週期紀錄 and 商店, 8 apart. */
@Composable
private fun HomeActionButtons(onOpenRecurring: () -> Unit, onOpenStores: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TonalPillButton(TealFinanceIcons.Repeat, "週期紀錄", onOpenRecurring)
        TonalPillButton(TealFinanceIcons.Store, "商店", onOpenStores)
    }
}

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

@Composable
private fun TotalAssetsCard(totalText: String, modifier: Modifier = Modifier) {
    Column(modifier.cardModifier().padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Text("總資產", style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Text(totalText, style = MaterialTheme.typography.headlineMedium)
    }
}

/**
 * One account: name (with the warning mark when below its minimum balance) and type on the left, balance on the right. A
 * foreign account has the approximate TWD value as a second, muted line under the balance (frames 97:2, 97:97).
 */
@Composable
private fun HomeAccountCard(account: HomeAccount) {
    Row(
        Modifier.cardModifier().padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            AccountNameRow(account.name, account.warningHint)
            Text(account.typeLabel, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        }
        val lines = homeBalanceLines(account)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(lines.first(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
            lines.getOrNull(1)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme), maxLines = 1)
            }
        }
    }
}

/** The parts of the home page that the account area allows. */
internal data class HomeSections(val showsTotalCard: Boolean, val showsAccountsLabel: Boolean, val showsAccountArea: Boolean)

/**
 * The first load failure shows no total card, no 帳戶 label, and no list: [HomeSections.showsAccountArea] is false, so the screen
 * draws no row, no card, and no skeleton there (首頁總覽-首頁 情境, frame 119:257). Every other area keeps all three: Loading (the
 * total reads —), the accounts, the empty card, and the earlier content after a later failure.
 */
internal fun homeSections(body: HomeBody): HomeSections =
    if (body == HomeBody.Unavailable) HomeSections(showsTotalCard = false, showsAccountsLabel = false, showsAccountArea = false)
    else HomeSections(showsTotalCard = true, showsAccountsLabel = true, showsAccountArea = true)

/** The lines of the balance column of a home card: the balance, and for a foreign account the approximate TWD value. */
internal fun homeBalanceLines(account: HomeAccount): List<String> = listOfNotNull(account.balanceText, account.twdValueText)


/** The fixed texts of the month list (frames `stage-3 月份清單 ...`). */
internal object MonthlyScreenTexts {
    const val TITLE = "月份清單"
    const val PREVIOUS = "上個月"
    const val NEXT = "下個月"
    const val EXPENSE = "支出"
    const val INCOME = "收入"
    const val CATEGORY_HEADER = "分類"
    const val AMOUNT_HEADER = "金額"
    const val RECORDS = "紀錄清單"
}

/** What fills the page under the month switcher. */
internal sealed class MonthBody {
    /** The Loading card (進入頁面或切換月份). */
    data object Loading : MonthBody()

    /** The first query after entering the page failed: no rows, only the message. */
    data object Nothing : MonthBody()

    /** The month has no record: the text 本月無資料 in place of the tables and the list. */
    data class Empty(val text: String) : MonthBody()

    data class Content(val state: MonthlyState) : MonthBody()
}

internal fun monthBody(page: MonthlyPageState): MonthBody {
    val content = page.content
    return when {
        page.loading -> MonthBody.Loading
        content == null -> MonthBody.Nothing
        content.isEmpty -> MonthBody.Empty(MonthlyViewModel.NO_DATA_TEXT)
        else -> MonthBody.Content(content)
    }
}

/** What the colour of a text of the month list is: the colour of the type of the record, the muted colour, or the normal text colour. */
internal enum class AmountRole { ByType, Muted, Normal }

/** One amount line of a record card and the role of its colour (frames 102:2, 102:186). */
internal data class AmountLine(val text: String, val role: AmountRole)

internal fun amountRoleColor(role: AmountRole, type: TransactionType?, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (role) {
    AmountRole.ByType -> tealFinanceAmountColor(type, scheme, extra)
    AmountRole.Muted -> tealFinanceSecondaryTextColor(scheme)
    AmountRole.Normal -> scheme.onSurface
}

/** The colours of the table texts. */
internal class TotalsTableColors(val header: Color, val categoryRow: Color, val sumLabel: Color, val sumAmount: Color)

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

    fun colors(scheme: ColorScheme, extra: TealFinanceExtraColors) = TotalsTableColors(
        header = amountRoleColor(AmountRole.Muted, sumType, scheme, extra),
        categoryRow = amountRoleColor(AmountRole.Normal, sumType, scheme, extra),
        sumLabel = amountRoleColor(AmountRole.Normal, sumType, scheme, extra),
        sumAmount = amountRoleColor(AmountRole.ByType, sumType, scheme, extra),
    )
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
internal enum class TagRole { Danger, Success, Accent, Muted }

internal enum class MonthTagKind(val role: TagRole) {
    Expense(TagRole.Danger),
    Income(TagRole.Success),
    Transfer(TagRole.Accent),
    ItemCount(TagRole.Muted),
}

internal data class MonthTag(val text: String, val kind: MonthTagKind)

/** The text of one record card: [summary] holds the date, the account (not for a transfer), and `商店 … · 備註 …`. */
internal data class MonthRecordCard(
    val title: String,
    val tags: List<MonthTag>,
    val summary: List<String>,
    val amountLines: List<AmountLine>,
    val type: TransactionType,
)

internal fun monthRecordCard(item: RecordItem): MonthRecordCard {
    val transfer = item.type == TransactionType.TRANSFER
    val typeTag = MonthTag(
        item.typeLabel,
        when (item.type) {
            TransactionType.EXPENSE -> MonthTagKind.Expense
            TransactionType.INCOME -> MonthTagKind.Income
            TransactionType.TRANSFER -> MonthTagKind.Transfer
        },
    )
    return MonthRecordCard(
        title = if (transfer) item.accountText else item.categoryText,
        tags = listOfNotNull(typeTag, MonthTag("明細 ${item.itemCountText}", MonthTagKind.ItemCount).takeIf { item.hasItems }),
        summary = listOfNotNull(item.dateText, item.accountText.takeIf { !transfer }, "商店 ${item.storeText} · 備註 ${item.noteText}"),
        // Frame 102:186: the first line has the colour of the type (a transfer: the normal text colour); the second line of a foreign
        // expense or income is the muted TWD value, the second line of a transfer is the amount in, in the normal text colour.
        amountLines = listOfNotNull(
            AmountLine(item.amountText, AmountRole.ByType),
            item.secondAmountText?.let { AmountLine(it, if (transfer) AmountRole.Normal else AmountRole.Muted) },
        ),
        type = item.type,
    )
}

/** The colour of each amount line of [card], first line first. */
internal fun monthAmountLineColors(card: MonthRecordCard, scheme: ColorScheme, extra: TealFinanceExtraColors): List<Color> =
    card.amountLines.map { amountRoleColor(it.role, card.type, scheme, extra) }

/** How the page is entered: from another page (the current month), or back from the edit of a record (the month that was selected). */
internal enum class MonthEntry { Open, Reload }

/**
 * Keeps the model of the month list while the edit of a record is open: the page leaves the screen then, and coming back reads the
 * month that was selected (月度檢視-月份清單 情境: 點擊紀錄列). The signal "this entry is the return from the edit" is not held here:
 * `AppRoot` owns it, so it ends with the page state. One keeper per process, held by [AppContainer].
 */
internal class MonthlyPageKeeper {
    var model: MonthlyPageModel? = null

    /** The return from the edit of a record reads the month that was selected; every other entry opens the current month. */
    fun enter(returning: Boolean): MonthEntry = if (returning && model != null) MonthEntry.Reload else MonthEntry.Open

    /** The kept model, or the one that [create] makes (and keeps) on the first entry of the process. */
    suspend fun modelOr(create: suspend () -> MonthlyPageModel): MonthlyPageModel = model ?: create().also { model = it }
}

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
     * outside the model stops the loading and shows the query failure message. A cancelled read shows nothing.
     */
    suspend fun finish(read: suspend () -> MonthlyPageState, onMessage: (String, Boolean) -> Unit) {
        try {
            val end = read()
            publish(end)
            takeMessage(end)?.let { onMessage(it.message, true) }
        } catch (e: Exception) {
            rethrowCancellation(e)
            stopWithQueryFailure()
            onMessage(QUERY_FAILED_MESSAGE, true)
        }
    }
}

/**
 * Everything that the month list does from the entry on: the entry (the kept model, the failed entry), the steps of the switcher
 * (a step before the entry worked tries the entry again), and the reload key. The composable only forwards to it. [reloadKey] is
 * the key of the first composition; a later key reads the month in view again.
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

    /** What the page draws: the state of the entry, the stopped page of a failed entry, or Loading for the current month. */
    val page: MonthlyPageState get() = screen?.page ?: entryFailed ?: placeholder

    /** Opens the page ([returning]: coming back from the record edit) and reads it. */
    suspend fun enter(returning: Boolean) {
        create(returning)?.let { finish(it) }
    }

    /** One step of the switcher; before the entry worked, the entry is tried again first. */
    suspend fun act(step: MonthlyScreenState.() -> Unit, returning: Boolean) {
        val s = screen ?: create(returning) ?: return
        s.step()
        finish(s)
    }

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

    private suspend fun create(returning: Boolean): MonthlyScreenState? = try {
        val entry = keeper.enter(returning)
        val created = MonthlyScreenState(keeper.modelOr(createModel))
        created.begin(entry)
        screen = created
        entryFailed = null
        created
    } catch (e: Exception) {
        rethrowCancellation(e)
        entryFailed = entryFailedPage(today().yearMonth)
        onMessage(QUERY_FAILED_MESSAGE, true)
        null
    }

    private suspend fun finish(s: MonthlyScreenState) = s.finish({ read(s) }, onMessage)
}

/**
 * The month list, drawn like the `stage-3 月份清單` frames: top bar, month switcher, the expense and income tables, and the record
 * cards. Every decision (which area shows, which rows keep after a failed query, which month the switcher shows, how the page is
 * entered) comes from [MonthlyPageSession], [MonthlyPageModel], and [monthBody]; the Compose state is [MonthlyScreenState.page].
 * [returning] is true when this entry is the return from the edit of a record (the signal of `AppRoot`).
 */
@Composable
fun MonthlyScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit, returning: Boolean, onOpenRecord: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val latestMessage by rememberUpdatedState(onMessage)
    val session = remember {
        MonthlyPageSession(
            keeper = app.monthlyPageKeeper,
            today = ::systemToday,
            createModel = { app.db { MonthlyPageModel(MonthlyViewModel(it.monthly), ::systemToday) } },
            read = { s -> app.db { s.read() } },
            onMessage = { text, error -> latestMessage(text, error) },
            reloadKey = reloadKey,
        )
    }
    val shown = session.page

    // The first run enters the page; a later change of the reload key (a catch-up that generated records, or a tap on the tab)
    // reads the month in view again.
    LaunchedEffect(reloadKey) { session.onReloadKey(reloadKey, returning) }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(MonthlyScreenTexts.TITLE)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                MonthPillSwitcher(
                    shown.monthText,
                    onPrevious = { scope.launch { session.act({ previous() }, returning) } },
                    onNext = { scope.launch { session.act({ next() }, returning) } },
                )
            }
            when (val body = monthBody(shown)) {
                MonthBody.Loading -> item { LoadingCard(LoadingSite.Budget, margin = 0.dp) }
                MonthBody.Nothing -> Unit
                is MonthBody.Empty -> item { EmptyCard(body.text) }
                is MonthBody.Content -> {
                    val content = body.state
                    item { TotalsCard(totalsTable(TransactionType.EXPENSE, content)) }
                    item { TotalsCard(totalsTable(TransactionType.INCOME, content)) }
                    item {
                        Text(
                            MonthlyScreenTexts.RECORDS,
                            Modifier.exactLineBox(TEAL_FINANCE_MONTH_LABEL_HEIGHT),
                            style = MaterialTheme.typography.labelLarge,
                            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                        )
                    }
                    items(content.records, key = { it.id }) { record -> MonthRecordCardView(record) { onOpenRecord(record.id) } }
                }
            }
        }
    }
}

/** The month switcher of the frames: a pill of 118 x 40 with `chevron_left`, the month, and `chevron_right` (frame 102:84). */
@Composable
private fun MonthPillSwitcher(monthText: String, onPrevious: () -> Unit, onNext: () -> Unit) {
    val border = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)
    Row(
        Modifier
            .height(40.dp)
            .widthIn(min = 118.dp)
            .clip(TealFinancePillShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, border, TealFinancePillShape)
            .padding(horizontal = 4.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        SwitcherArrow(TealFinanceIcons.ChevronLeft, MonthlyScreenTexts.PREVIOUS, onPrevious)
        Text(monthText, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        SwitcherArrow(TealFinanceIcons.ChevronRight, MonthlyScreenTexts.NEXT, onNext)
    }
}

/** An arrow of the switcher: a tap switches, a press-and-hold shows its hint (the specification: icon 提示「上個月」). */
@Composable
private fun SwitcherArrow(icon: ImageVector, hint: String, onClick: () -> Unit) {
    TooltipOnLongPress(hint, onClick = onClick) { trigger ->
        Box(Modifier.size(width = 24.dp, height = 40.dp).then(trigger), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = hint, Modifier.size(20.dp))
        }
    }
}

/**
 * One category table as a card (frame 102:90): the title, the header row, the category rows, a divider, and the sum row in bold.
 * Each line has the box of its frame layer (`TEAL_FINANCE_MONTH_*`), so the card is 178 / 149 high as in the frame.
 */
@Composable
private fun TotalsCard(table: TotalsTableView) {
    val colors = table.colors(MaterialTheme.colorScheme, MaterialTheme.extraColors)
    val sum = table.sumRow
    Column(Modifier.cardModifier().padding(TEAL_FINANCE_MONTH_TABLE_PADDING), Arrangement.spacedBy(TEAL_FINANCE_MONTH_TABLE_GAP)) {
        Text(
            table.title,
            Modifier.exactLineBox(TEAL_FINANCE_MONTH_TITLE_LINE),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
        )
        if (!table.showsRows || sum == null) {
            Text(table.emptyText.orEmpty(), Modifier.lineBox(TEAL_FINANCE_MONTH_TABLE_HEADER_LINE), style = MaterialTheme.typography.bodyMedium, color = colors.header)
        } else {
            TotalsLine(
                MonthlyScreenTexts.CATEGORY_HEADER, MonthlyScreenTexts.AMOUNT_HEADER, MaterialTheme.typography.bodyMedium,
                TEAL_FINANCE_MONTH_TABLE_HEADER_LINE, colors.header, colors.header,
            )
            table.categoryRows.forEach {
                TotalsLine(it.label, it.amountText, MaterialTheme.typography.bodyLarge, TEAL_FINANCE_MONTH_TABLE_ROW_LINE, colors.categoryRow, colors.categoryRow)
            }
            HorizontalDivider(color = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), thickness = TEAL_FINANCE_MONTH_TABLE_DIVIDER)
            TotalsLine(
                sum.label, sum.amountText, MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                TEAL_FINANCE_MONTH_TABLE_ROW_LINE, colors.sumLabel, colors.sumAmount,
            )
        }
    }
}

/** A row of a table: the category in 60% and the amount at the end of the other 40%, each in the [line] box of its frame layer. */
@Composable
private fun TotalsLine(label: String, amount: String, style: TextStyle, line: Dp, labelColor: Color, amountColor: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.6f).exactLineBox(line), style = style, color = labelColor)
        Text(amount, Modifier.weight(0.4f).exactLineBox(line), style = style, color = amountColor, textAlign = TextAlign.End)
    }
}

/**
 * One record as a card (frames 102:2, 102:186): the summary on the left, the amount lines on the right; a tap edits the record.
 * The title and the summary lines are at least as high as their frame boxes (a long text wraps and makes the card higher).
 */
@Composable
private fun MonthRecordCardView(item: RecordItem, onClick: () -> Unit) {
    val card = monthRecordCard(item)
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val muted = tealFinanceSecondaryTextColor(scheme)
    Row(
        Modifier.cardModifier().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 17.dp, vertical = TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL),
        Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_MONTH_RECORD_GAP)) {
            Text(card.title, Modifier.lineBox(TEAL_FINANCE_MONTH_TITLE_LINE), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                card.tags.forEach { OutlineTag(it.text, tagColor(it.kind.role, scheme, extra)) }
            }
            card.summary.forEach { Text(it, Modifier.lineBox(TEAL_FINANCE_MONTH_SUMMARY_LINE), style = MaterialTheme.typography.bodyMedium, color = muted) }
        }
        val colors = monthAmountLineColors(card, scheme, extra)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            card.amountLines.forEachIndexed { index, line ->
                val style = if (index == 0) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyMedium
                Text(line.text, style = style, color = colors[index], maxLines = 1, softWrap = false)
            }
        }
    }
}
