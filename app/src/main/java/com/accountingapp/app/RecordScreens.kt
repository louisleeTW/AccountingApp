package com.accountingapp.app

import androidx.activity.compose.BackHandler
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
import com.accountingapp.presentation.StoreOptionsRead
import kotlinx.coroutines.Dispatchers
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
 * The model is a plain object that Compose cannot observe. After every change of it the screen takes a new immutable
 * [RecordFormView] into [view] (a `mutableStateOf`); the composables get that value, so Compose compares it and
 * redraws what changed: the fields, the banner, the recurring mark, the bottom sheets' options, and both dialogs.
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
                    onOpenPastItems = {
                        if (screen.openPastItems(m)) scope.launch { screen.loadPastItems(m, runner) }
                    },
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
            StorePickerSheet(
                picker,
                shownSort = pickerShownSort(picker, screen.choosing),
                handlers = StorePickerHandlers(
                    onSort = { sort ->
                        // The position is requested here; the permission question needs the main thread of its own.
                        if (screen.beginSort(m, sort)) scope.launch { screen.completeSort(m, Dispatchers.IO) }
                    },
                    onPick = { id -> screen.tapStore(m, id) },
                    onAdd = { screen.openAddStore(m) },
                    onCancel = { screen.cancelStorePicker(m) },
                ),
            )
            screen.addStore?.let { addState ->
                StoreFormDialog(
                    state = addState,
                    handlers = StoreFormHandlers(
                        onName = { screen.editAddStore(m) { setName(it) } },
                        onNote = { screen.editAddStore(m) { setNote(it) } },
                        onLocate = { scope.launch { if (screen.beginLocate(m)) screen.locate(m, Dispatchers.IO) } },
                        onClearLocation = { screen.editAddStore(m) { clearLocation() } },
                        onCancel = { screen.cancelAddStore(m) },
                        onSave = { scope.launch { screen.saveNewStore(m, runner) } },
                    ),
                )
            }
        }
        screen.pastItems?.let { items ->
            PastItemsSheet(
                items,
                PastItemsHandlers(
                    onToggle = { key -> screen.togglePastItem(m, key) },
                    onRetry = { if (screen.retryPastItems(m)) scope.launch { screen.loadPastItems(m, runner) } },
                    onBringIn = { screen.bringInPastItems(m) },
                    onCancel = { screen.cancelPastItems(m) },
                ),
            )
        }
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
                item { TotalAssetsCard(view.totalText, Modifier.padding(bottom = 4.dp)) }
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
                item {
                    // 17 high (frames 44:19, 44:92, 44:140): the first card starts at 259.
                    Text(
                        "帳戶",
                        Modifier.padding(top = 4.dp).exactLineBox(TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT),
                        style = MaterialTheme.typography.labelLarge,
                        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                    )
                }
                when (val body = view.body) {
                    HomeBody.Loading -> item { LoadingCard(LoadingSite.Home, margin = 0.dp) }
                    HomeBody.Unavailable -> items(3) { SkeletonRow() }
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

/** One account: name (with the warning mark when below its minimum balance) and type on the left, balance on the right. */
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
        Text(account.balanceText, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

/** A grey bar in place of an account card, for the frame 載入失敗 (nothing was loaded before). */
@Composable
private fun SkeletonRow() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(80.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
    )
}

@Composable
fun MonthlyScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit, onOpenRecord: (String) -> Unit) {
    var month by remember { mutableStateOf(LocalDate.now().let { YearMonth(it.year, it.monthValue) }) }
    var state by remember { mutableStateOf<MonthlyState?>(null) }
    LaunchedEffect(month, reloadKey) {
        try {
            state = app.db { MonthlyViewModel(it.monthly).load(month) }
        } catch (e: Exception) {
            rethrowCancellation(e)
            onMessage("查詢失敗，請重新操作。", true)
        }
    }
    val s = state
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                TextButton(onClick = { month = month.previous() }) { Text("‹ 上個月") }
                Text(s?.monthText ?: "${month.year}/${month.month.toString().padStart(2, '0')}", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { month = month.next() }) { Text("下個月 ›") }
            }
        }
        when {
            s == null -> item { Text("載入中") }
            s.isEmpty -> item { Text("本月無資料", Modifier.padding(top = 16.dp)) }
            else -> {
                item { TotalsTable("支出", s.expense, TransactionType.EXPENSE) }
                item { TotalsTable("收入", s.income, TransactionType.INCOME) }
                item { Text("紀錄", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium) }
                items(s.records, key = { it.id }) { r ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenRecord(r.id) }.padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(if (r.categoryText == "-") r.accountText else r.categoryText)
                            SecondaryText("${r.dateText}　${r.typeLabel}　${r.accountText}　${r.noteText}")
                        }
                        Text(r.amountText, color = tealFinanceAmountColor(r.type, MaterialTheme.colorScheme, MaterialTheme.extraColors))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun TotalsTable(title: String, rows: List<TotalRow>, type: TransactionType) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (rows.isEmpty()) {
            SecondaryText("本月無資料")
        } else {
            rows.forEach {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween) {
                    Text(it.label)
                    Text(it.amountText, color = tealFinanceAmountColor(type, MaterialTheme.colorScheme, MaterialTheme.extraColors))
                }
            }
        }
    }
}
