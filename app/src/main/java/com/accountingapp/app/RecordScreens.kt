package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.DeleteDialogView
import com.accountingapp.presentation.FieldLook
import com.accountingapp.presentation.MinimumDialogView
import com.accountingapp.presentation.OptionsLoad
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.RecordCancelResult
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.RecordOption
import com.accountingapp.presentation.RecordOptionsRead
import com.accountingapp.presentation.RecordRead
import com.accountingapp.presentation.RecordSaveRequest
import com.accountingapp.presentation.RecurringLink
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.DeleteOutcome
import com.accountingapp.presentation.HomeModel
import com.accountingapp.presentation.HomeState
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.SaveOutcome
import com.accountingapp.presentation.TotalRow
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.launch
import java.time.LocalDate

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
    onLink: (RecurringLink) -> Unit,
) {
    var model by remember { mutableStateOf<RecordFormModel?>(null) }
    var view by remember { mutableStateOf<RecordFormView?>(null) }
    val scope = rememberCoroutineScope()

    fun changed() { view = model?.view() }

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
        if (m.needsOptionsRead && !m.needsRecordRead && m.state.recordLoad == OptionsLoad.READY) {
            val read = try {
                app.db { m.readOptions() }
            } catch (e: Exception) {
                rethrowCancellation(e)
                RecordOptionsRead.Failed
            }
            m.finishOptionsRead(read)
            changed()
        }
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db { RecordFormModel(it.transactions, it.accounts, it.categories, it.balances, ::systemToday, editId) }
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
    val v = view
    fun cancel() {
        val current = model ?: return onDone(null, false)
        when (current.tapCancel()) {
            RecordCancelResult.Leave -> onDone(null, false)
            RecordCancelResult.ShowDiscardDialog -> changed()
            RecordCancelResult.Ignored -> Unit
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
                // The record of an edit loads (a loading card), or its read failed (the error box with 重試).
                Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                    val banner = v?.banner
                    if (banner != null && m != null) {
                        MessageBanner(banner.text, banner.retryLabel) {
                            if (m.tapRetry()) {
                                changed()
                                scope.launch { load(m) }
                            }
                        }
                    } else {
                        TableMessageCard {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            SecondaryText("載入中")
                        }
                    }
                }
                RecordButtonRow(showsDelete = false, canSave = false, onDelete = {}, onCancel = ::cancel, onSave = {})
            } else {
                RecordFormFields(
                    m,
                    v,
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    onChange = ::changed,
                    onRetry = {
                        if (m.tapRetry()) {
                            changed()
                            scope.launch { load(m) }
                        }
                    },
                    onLink = { link -> link?.let(onLink) },
                )
                RecordButtonRow(
                    showsDelete = v.showsDelete,
                    canSave = v.canSave,
                    onDelete = { if (m.tapDelete()) changed() },
                    onCancel = ::cancel,
                    onSave = ::save,
                )
            }
        }
        if (v?.saving == true) BusyScrim() // frame 儲存中: the whole screen, the top bar too
    }
    if (m != null && v != null) {
        if (v.discardDialogOpen) {
            DiscardChangesDialog(
                title = RecordFormModel.DISCARD_TITLE,
                body = RecordFormModel.DISCARD_BODY,
                cancelLabel = RecordFormModel.DISCARD_CANCEL_LABEL,
                confirmLabel = RecordFormModel.DISCARD_CONFIRM_LABEL,
                onCancel = { m.cancelDiscard(); changed() },
                onConfirm = { if (m.confirmDiscard()) onDone(null, false) },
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
    }
}

/** The recurring mark after the title of the top bar: the `repeat` icon and 週期, a label that cannot be pressed. */
@Composable
private fun RecurringMark() {
    val accent = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(TealFinanceIcons.Repeat, contentDescription = null, Modifier.size(14.dp), tint = accent)
        Text(RecordFormModel.RECURRING_MARK_LABEL, style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

/** The bottom row: 刪除 (an edit only, outlined in danger), 取消 (outlined) and 儲存 (filled; off while [canSave] is false). */
@Composable
private fun RecordButtonRow(showsDelete: Boolean, canSave: Boolean, onDelete: () -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        if (showsDelete) FormOutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f), danger = true) { Text("刪除") }
        FormOutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
        Button(enabled = canSave, onClick = onSave, modifier = Modifier.weight(1f)) { Text("儲存") }
    }
}

/** The fields of the form in the order of the frames. They draw [view]; every edit goes to [m], then [onChange] runs. */
@Composable
private fun RecordFormFields(
    m: RecordFormModel,
    view: RecordFormView,
    modifier: Modifier,
    onChange: () -> Unit,
    onRetry: () -> Unit,
    onLink: (RecurringLink?) -> Unit,
) {
    val form = view.form
    fun edit(block: () -> Unit) {
        block()
        onChange()
    }
    fun pairs(options: List<RecordOption>) = options.map { it.id to it.label }
    val busy = view.saving

    Column(modifier, Arrangement.spacedBy(16.dp)) {
        view.banner?.let { banner -> MessageBanner(banner.text, banner.retryLabel, onRetry) }
        RadioOptions(
            label = view.typeLabel,
            options = listOf(TransactionType.EXPENSE to "支出", TransactionType.INCOME to "收入", TransactionType.TRANSFER to "轉帳"),
            selected = form.type,
            enabled = view.typeEnabled && !busy,
            onSelect = { type -> edit { m.setType(type) } },
            disabledTitle = view.typeDisabledTitle,
        )
        DateField(
            label = view.dateLabel,
            date = form.date,
            onChange = { date -> date?.let { edit { m.setDate(it) } } },
            clearable = false,
            showIcon = true,
        )
        FormTextField(
            value = form.amountText,
            onValueChange = { text -> edit { m.setAmount(text) } },
            label = view.amountLabel,
            placeholder = view.amountPlaceholder,
            error = view.amountError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            valueTransformation = ThousandsSeparatorTransformation,
        )
        FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
            RecordOptionPicker(
                label = view.accountLabel,
                placeholder = view.accountPlaceholder,
                selectedId = form.accountId,
                options = pairs(view.accountOptions),
                look = view.accountLook,
                error = null,
                sheetTitle = view.accountSheetTitle,
                onPick = { id -> edit { m.selectAccount(id) } },
            )
        }
        if (view.showsToAccount) {
            FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
                RecordOptionPicker(
                    label = view.toAccountLabel,
                    placeholder = view.toAccountPlaceholder,
                    selectedId = form.toAccountId,
                    options = pairs(view.toAccountOptions),
                    look = view.accountLook,
                    error = view.toAccountError,
                    sheetTitle = view.toAccountSheetTitle,
                    onPick = { id -> edit { m.selectToAccount(id) } },
                )
            }
        }
        if (view.showsCategory) {
            FieldWithHint(view.noCategoriesHint, view.addCategoryLinkLabel, onLink = { onLink(m.tapAddCategoryLink()) }) {
                RecordOptionPicker(
                    label = view.categoryLabel,
                    placeholder = view.categoryPlaceholder,
                    selectedId = form.categoryId,
                    options = pairs(view.categoryOptions),
                    look = view.categoryLook,
                    error = null,
                    sheetTitle = view.categorySheetTitle,
                    onPick = { id -> edit { m.selectCategory(id) } },
                )
            }
        }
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

/** The account and category fields: they show the arrow or the loading spinner and the frames' dimmed look. */
@Composable
private fun RecordOptionPicker(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    look: FieldLook,
    error: String?,
    sheetTitle: String,
    onPick: (String) -> Unit,
) {
    PickerField(
        label = label,
        placeholder = placeholder,
        selectedId = selectedId,
        options = options,
        enabled = look == FieldLook.Normal,
        error = error,
        showArrow = true,
        loading = look == FieldLook.Loading,
        disabledAlpha = DISABLED_FIELD_ALPHA,
        sheetTitle = sheetTitle,
        onPick = onPick,
    )
}

/** Opacity of an account or category field that cannot be used (options loading, or nothing to choose), by the frames. */
private const val DISABLED_FIELD_ALPHA = 0.6f

/** The minimum balance dialog (size S): one boxed line per account, with the balance after the save in the warning colour. */
@Composable
private fun MinimumBalanceDialog(dialog: MinimumDialogView, onBack: () -> Unit, onConfirm: () -> Unit) {
    val warning = MaterialTheme.extraColors.warning
    DialogFrame(
        title = dialog.title,
        saving = false,
        onDismiss = onBack,
        actions = {
            TextButton(onClick = onBack) { Text(dialog.backLabel) }
            Button(onClick = onConfirm) { Text(dialog.confirmLabel) }
        },
    ) {
        Text(dialog.body, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            dialog.lines.forEach { line ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .border(1.dp, warning, MaterialTheme.shapes.small)
                        .padding(12.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.Top,
                ) {
                    Icon(TealFinanceIcons.Warning, contentDescription = null, Modifier.size(24.dp), tint = warning)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(line.accountName + "：") }
                            withStyle(SpanStyle(color = warning)) { append(line.balanceText) }
                            append("，" + line.minimumText)
                        },
                        style = MaterialTheme.typography.bodyMedium,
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
    DialogFrame(
        title = dialog.title,
        saving = dialog.deleting,
        circleSpinner = true,
        onDismiss = onCancel,
        actions = {
            TextButton(enabled = !dialog.deleting, onClick = onCancel) { Text(dialog.cancelLabel) }
            Button(enabled = !dialog.deleting, onClick = onConfirm) { Text(dialog.confirmLabel) }
        },
    ) {
        Text(dialog.body, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        dialog.error?.let { MessageBanner(it) }
    }
}

@Composable
fun HomeScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecurring: () -> Unit,
) {
    var state by remember { mutableStateOf<HomeState?>(null) }
    LaunchedEffect(reloadKey) {
        try {
            state = app.db { HomeModel(AccountListModel(it.accounts, it.balances)).load() }
        } catch (e: Exception) {
            rethrowCancellation(e)
            onMessage("查詢失敗，請重新操作。", true)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("首頁", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOpenRecurring,
                    border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
                ) { Text("週期紀錄") }
                Button(onClick = onAddRecord) { Text("新增紀錄") }
            }
        }
        val s = state
        if (s == null) {
            Text("載入中", Modifier.padding(top = 24.dp))
        } else {
            Text("總資產", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
            Text(s.totalText, style = MaterialTheme.typography.headlineMedium)
            if (s.isEmpty) {
                Text("尚無帳戶，請先新增帳戶", Modifier.padding(top = 16.dp))
            } else {
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(s.accounts) { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                SecondaryText(a.typeLabel)
                            }
                            Text(a.balanceText)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun MonthlyScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit, onOpenRecord: (String) -> Unit) {
    var month by remember { mutableStateOf(LocalDate.now().let { YearMonth(it.year, it.monthValue) }) }
    var state by remember { mutableStateOf<MonthlyState?>(null) }
    LaunchedEffect(month, reloadKey) {
        try {
            state = app.db { MonthlyViewModel(it.monthly, it.accounts, it.categories).load(month) }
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
