package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.RecurringAction
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.RecurringCancelResult
import com.accountingapp.presentation.RecurringDeleteDialog
import com.accountingapp.presentation.RecurringEditResult
import com.accountingapp.presentation.RecurringField
import com.accountingapp.presentation.RecurringFormModel
import com.accountingapp.presentation.RecurringLink
import com.accountingapp.presentation.RecurringListModel
import com.accountingapp.presentation.RecurringListState
import com.accountingapp.presentation.RecurringOption
import com.accountingapp.presentation.RecurringOptionsRead
import com.accountingapp.presentation.RecurringRowItem
import com.accountingapp.presentation.RecurringSaveOutcome
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The 週期紀錄 page: the rules as cards, with pause, resume, edit, and delete. Every decision (rows, messages, the
 * mask, the dialog) comes from [RecurringListModel]; this code draws its state and sends the taps to it.
 */
@Composable
fun RecurringListScreen(
    app: AppContainer,
    onMessage: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    var model by remember { mutableStateOf<RecurringListModel?>(null) }
    var state by remember { mutableStateOf(RecurringListState.Initial) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun show(message: ActionOutcome?) {
        when (message) {
            is ActionOutcome.Success -> onMessage(message.message, false)
            is ActionOutcome.Failure -> onMessage(message.message, true)
            null -> Unit
        }
    }

    /** Reads the rules; the model keeps the earlier content when the read fails. */
    suspend fun load(m: RecurringListModel) {
        val s = app.db { m.load() }
        state = s
        show(s.message)
    }

    /** Shows the state that an action left. When it needs a new read, the read follows and shows the message. */
    suspend fun settle(m: RecurringListModel, s: RecurringListState) {
        state = s
        if (m.needsLoad) load(m) else show(s.message)
    }

    /** An error that the model did not catch (the database cannot open): the masks go off and the query failure shows. */
    fun failed() {
        state = state.stopLoading()
        working = false
        onMessage(RecurringListModel.QUERY_FAILURE, true)
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db {
                RecurringListModel(it.recurring, it.accounts, it.categories, ::systemToday, app.recurringListMemory)
            }
            model = m
            state = m.open()
            load(m)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed()
        }
    }

    /** Runs one action of a row that the model guards itself (pause, resume). */
    fun change(verb: String, run: (RecurringListModel) -> RecurringListState) {
        val m = model ?: return
        if (!m.beginAction()) return
        state = m.state
        scope.launch {
            try {
                settle(m, app.db { run(m) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = m.abortAction(verb)
                show(state.message)
            }
        }
    }

    /** Runs one tap that reads first (edit, delete); a second tap while it runs does nothing. */
    fun tap(run: suspend (RecurringListModel) -> Unit) {
        val m = model ?: return
        if (working || !m.acceptsTaps) return
        working = true
        scope.launch {
            try {
                run(m)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed()
            } finally {
                working = false
            }
        }
    }

    fun confirmDelete() {
        val m = model ?: return
        if (!m.beginDelete()) return
        state = m.state
        scope.launch {
            try {
                settle(m, app.db { m.confirmDelete() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = m.abortDelete()
                show(state.message)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageTopBar("週期紀錄", onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                Button(
                    onClick = onAdd,
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(TealFinanceIcons.Add, contentDescription = null, Modifier.size(24.dp))
                    Text("新增週期紀錄", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
                RuleList(
                    state = state,
                    onEdit = { id ->
                        tap { m ->
                            when (val result = app.db { m.tapEdit(id) }) {
                                is RecurringEditResult.Open -> onEdit(result.ruleId)
                                is RecurringEditResult.Rejected -> {
                                    state = app.db { m.state }
                                    load(m)
                                }
                                RecurringEditResult.Ignored -> Unit
                            }
                        }
                    },
                    onPause = { id -> change(RecurringAction.PAUSE.label) { it.pause(id) } },
                    onResume = { id -> change(RecurringAction.RESUME.label) { it.resume(id) } },
                    onDelete = { id -> tap { m -> settle(m, app.db { m.tapDelete(id) }) } },
                )
            }
            if (state.busy) BusyScrim()
        }
    }

    state.deleteDialog?.let { dialog ->
        DeleteRuleDialog(
            dialog = dialog,
            onCancel = { model?.let { state = it.cancelDelete() } },
            onConfirm = ::confirmDelete,
        )
    }
}

@Composable
private fun RuleList(
    state: RecurringListState,
    onEdit: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val emptyText = state.emptyText
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when {
            state.loading -> item {
                TableMessageCard {
                    CircularProgressIndicator()
                    SecondaryText("載入中")
                }
            }
            emptyText != null -> item { TableMessageCard { Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)) } }
            else -> items(state.rows, key = { it.id }) { row ->
                RuleCard(
                    row = row,
                    onAction = { action ->
                        when (action) {
                            RecurringAction.EDIT -> onEdit(row.id)
                            RecurringAction.PAUSE -> onPause(row.id)
                            RecurringAction.RESUME -> onResume(row.id)
                            RecurringAction.DELETE -> onDelete(row.id)
                        }
                    },
                )
            }
        }
    }
}

/** One rule: type, amount and state as the title, the details as rows, the action icons on the right. */
@Composable
private fun RuleCard(row: RecurringRowItem, onAction: (RecurringAction) -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(row.typeText, style = MaterialTheme.typography.titleSmall)
                    Text(
                        row.amountText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tealFinanceAmountColor(row.type, MaterialTheme.colorScheme, MaterialTheme.extraColors),
                    )
                    StateTag(row.stateText, if (row.actions.contains(RecurringAction.PAUSE)) MaterialTheme.colorScheme.primary else muted)
                }
                DetailRow("帳戶") { DetailText(row.accountText, singleLine = true) }
                DetailRow("分類") { DetailText(row.categoryText, singleLine = true) }
                DetailRow("週期") { DetailText(row.periodText) }
                DetailRow("起始日") { DetailText(row.startDateText) }
                DetailRow("說明") {
                    Column(Modifier.fillMaxWidth()) {
                        row.reasonLines.forEach {
                            DetailText(it, color = if (row.hasReasons) MaterialTheme.extraColors.warning else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            Column {
                row.actions.forEach { action ->
                    IconButton(onClick = { onAction(action) }, Modifier.size(40.dp)) {
                        Icon(
                            action.icon(),
                            contentDescription = action.label,
                            Modifier.size(24.dp),
                            tint = if (action == RecurringAction.DELETE) MaterialTheme.colorScheme.error else muted,
                        )
                    }
                }
            }
        }
    }
}

private fun RecurringAction.icon(): ImageVector = when (this) {
    RecurringAction.EDIT -> TealFinanceIcons.Edit
    RecurringAction.PAUSE -> TealFinanceIcons.Pause
    RecurringAction.RESUME -> TealFinanceIcons.PlayArrow
    RecurringAction.DELETE -> TealFinanceIcons.Delete
}

/** The state label with an outline in [color]: accent for an active rule, muted for a paused one. */
@Composable
private fun StateTag(text: String, color: Color) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        border = BorderStroke(1.dp, color),
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun DetailRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text(
            label,
            Modifier.width(48.dp),
            style = MaterialTheme.typography.bodySmall,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
        Box(Modifier.weight(1f)) { value() }
    }
}

@Composable
private fun DetailText(text: String, singleLine: Boolean = false, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

/** The delete dialog (size S). While deleting, the mask of [DialogFrame] covers it and both buttons are off. */
@Composable
private fun DeleteRuleDialog(dialog: RecurringDeleteDialog, onCancel: () -> Unit, onConfirm: () -> Unit) {
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        onDismiss = onCancel,
        actions = {
            TextButton(enabled = !dialog.saving, onClick = onCancel) { Text(dialog.cancelLabel) }
            Button(enabled = !dialog.saving, onClick = onConfirm) { Text(dialog.confirmLabel) }
        },
    ) {
        Text(dialog.body, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}


/**
 * The add and edit form of a recurring rule. Every decision (field options, hints, messages, save scenarios, the
 * discard dialog) comes from [RecurringFormModel]; this code draws its state and sends the taps to it.
 *
 * [onDone] leaves the form for the list with an optional message; [onLink] leaves it for the page of a link.
 */
@Composable
fun RecurringFormScreen(
    app: AppContainer,
    editId: String?,
    onMessage: (String, Boolean) -> Unit,
    onDone: (String?, Boolean) -> Unit,
    onLink: (RecurringLink) -> Unit,
) {
    var model by remember { mutableStateOf<RecurringFormModel?>(null) }
    // The model is a plain object: every change of it is followed by a new revision, which redraws the form.
    var revision by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun changed() { revision++ }

    suspend fun loadOptions(m: RecurringFormModel) {
        val read = try {
            app.db { m.readOptions() }
        } catch (e: Exception) {
            rethrowCancellation(e)
            RecurringOptionsRead.Failed
        }
        m.finishOptionsRead(read)
        changed()
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db { RecurringFormModel(it.recurring, it.accounts, it.categories, ::systemToday, editId) }
            m.open()
            model = m
            changed()
            if (editId != null) {
                val leave = m.finishRuleRead(app.db { m.readRule() })
                if (leave != null) {
                    onDone(leave, true)
                    return@LaunchedEffect
                }
                changed()
            }
            loadOptions(m)
        } catch (e: Exception) {
            rethrowCancellation(e)
            // The database cannot open, so no form can show: return to the list with the query failure.
            onDone(QUERY_FAILED_MESSAGE, true)
        }
    }

    val m = model
    @Suppress("UNUSED_EXPRESSION") revision
    fun cancel() {
        val current = model ?: return onDone(null, false)
        when (current.tapCancel()) {
            RecurringCancelResult.Leave -> onDone(null, false)
            RecurringCancelResult.ShowDiscardDialog -> changed()
            RecurringCancelResult.Ignored -> Unit
        }
    }
    BackHandler { cancel() }

    fun save() {
        val current = model ?: return
        val request = current.beginSave() ?: return
        changed()
        scope.launch {
            val outcome = try {
                app.db { current.performSave(request) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                current.saveFailedOutcome()
            }
            when (val result = current.finishSave(outcome)) {
                is RecurringSaveOutcome.Saved -> onDone(result.message, false)
                is RecurringSaveOutcome.GoBack -> onDone(result.message, true)
                is RecurringSaveOutcome.Stay -> {
                    changed()
                    onMessage(result.message, true)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(RecurringFormModel.titleFor(editId), onBack = ::cancel)
        if (m == null || m.state.ruleLoading) {
            // Frame 編輯 Loading: the loading card in the form area, and the button row with 儲存 off.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) { FormLoadingCard() }
                FormButtonRow(onCancel = ::cancel, saveEnabled = false, onSave = {})
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    RecurringFormFields(
                        m,
                        revision,
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        onChange = ::changed,
                        onRetry = {
                            if (m.tapRetry()) {
                                changed()
                                scope.launch { loadOptions(m) }
                            }
                        },
                        onLink = { link -> link?.let(onLink) },
                    )
                    FormButtonRow(onCancel = ::cancel, saveEnabled = m.canSave, onSave = ::save)
                }
                if (m.state.saving) SavingMask()
            }
            if (m.state.discardDialogOpen) {
                DiscardChangesDialog(
                    onCancel = { m.cancelDiscard(); changed() },
                    onConfirm = { if (m.confirmDiscard()) onDone(null, false) },
                )
            }
        }
    }
}

/** The bottom row of the form: 取消 (outlined) and 儲存 (filled; off while [saveEnabled] is false). */
@Composable
private fun FormButtonRow(onCancel: () -> Unit, saveEnabled: Boolean, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.weight(1f),
            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
        ) { Text("取消") }
        Button(enabled = saveEnabled, onClick = onSave, modifier = Modifier.weight(1f)) { Text("儲存") }
    }
}

/** The card of the edit form while the rule is read: a spinner and 載入中 (frame 編輯 Loading). */
@Composable
private fun FormLoadingCard() {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            SecondaryText("載入中")
        }
    }
}

/** The fields of the form, in the order of the frames. The state is read from [m]; every edit goes through it. */
@Composable
private fun RecurringFormFields(
    m: RecurringFormModel,
    // Differs after every edit, so Compose never skips this call: [m] is one mutable object that it cannot compare.
    @Suppress("UNUSED_PARAMETER") revision: Int,
    modifier: Modifier,
    onChange: () -> Unit,
    onRetry: () -> Unit,
    onLink: (RecurringLink?) -> Unit,
) {
    val form = m.state.form
    val transfer = form.type == TransactionType.TRANSFER
    fun edit(block: () -> Unit) {
        block()
        onChange()
    }
    fun pairs(options: List<RecurringOption>) = options.map { it.id to it.label }

    val fieldShape = MaterialTheme.shapes.small

    Column(modifier, Arrangement.spacedBy(16.dp)) {
        m.optionsError?.let { error -> OptionsErrorBanner(error, m.retryLabel, onRetry) }
        RadioOptions(
            label = "類型 *",
            options = listOf(TransactionType.EXPENSE to "支出", TransactionType.INCOME to "收入", TransactionType.TRANSFER to "轉帳"),
            selected = form.type,
            enabled = m.typeEnabled && !m.state.saving,
            onSelect = { type -> edit { m.setType(type) } },
            disabledTitle = m.typeDisabledTitle,
        )
        FormTextField(
            value = form.amountText,
            onValueChange = { text -> edit { m.setAmount(text) } },
            label = "金額 *",
            placeholder = "請輸入金額",
            error = m.shownError(RecurringField.Amount),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = fieldShape,
        )
        FieldWithHint(m.noAccountsHint, m.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
            RecurringOptionPicker(
                label = if (transfer) "轉出帳戶 *" else "帳戶 *",
                placeholder = if (transfer) "請選擇轉出帳戶" else "請選擇帳戶",
                selectedId = form.accountId,
                options = pairs(m.accountOptions),
                enabled = m.accountFieldEnabled,
                error = m.shownError(RecurringField.Account),
                loading = m.optionsLoading,
                helper = m.accountHint,
                onPick = { id -> edit { m.selectAccount(id) } },
            )
        }
        if (transfer) {
            FieldWithHint(m.noAccountsHint, m.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
                RecurringOptionPicker(
                    label = "轉入帳戶 *",
                    placeholder = "請選擇轉入帳戶",
                    selectedId = form.toAccountId,
                    options = pairs(m.toAccountOptions),
                    enabled = m.accountFieldEnabled,
                    error = m.shownError(RecurringField.ToAccount),
                    loading = m.optionsLoading,
                    helper = m.toAccountHint,
                    onPick = { id -> edit { m.selectToAccount(id) } },
                )
            }
        }
        if (!transfer) {
            FieldWithHint(m.noCategoriesHint, m.addCategoryLinkLabel, onLink = { onLink(m.tapAddCategoryLink()) }) {
                RecurringOptionPicker(
                    label = "分類 *",
                    placeholder = "請選擇分類",
                    selectedId = form.categoryId,
                    options = pairs(m.categoryOptions),
                    enabled = m.categoryFieldEnabled,
                    error = m.shownError(RecurringField.Category),
                    loading = m.optionsLoading,
                    helper = m.categoryHint,
                    onPick = { id -> edit { m.selectCategory(id) } },
                )
            }
        }
        PickerField(
            label = "週期 *",
            placeholder = "請選擇週期",
            selectedId = form.period?.name,
            options = pairs(m.periodOptions),
            enabled = !m.state.saving,
            error = m.shownError(RecurringField.Period),
            showArrow = true,
            shape = fieldShape,
            onPick = { id -> edit { m.selectPeriod(RecurringPeriod.valueOf(id)) } },
        )
        DateField(
            label = "起始日 *",
            date = form.startDate,
            onChange = { date -> date?.let { edit { m.selectStartDate(it) } } },
            clearable = false,
            placeholder = "請選擇起始日",
            error = m.shownError(RecurringField.StartDate),
            enabled = m.startDateEnabled && !m.state.saving,
            showIcon = true,
            disabledTitle = m.startDateDisabledTitle,
            disabledAlpha = DISABLED_START_DATE_ALPHA,
            shape = fieldShape,
        )
        FormTextField(
            value = form.note,
            onValueChange = { text -> edit { m.setNote(text) } },
            label = "備註",
            placeholder = "選填備註",
            error = m.shownError(RecurringField.Note),
            singleLine = false,
            shape = fieldShape,
        )
    }
}

/**
 * The account and category fields: they show the arrow or the loading spinner, a warning helper for an archived or
 * disabled item, and the frames' dimmed look when they cannot be used.
 */
@Composable
private fun RecurringOptionPicker(
    label: String,
    placeholder: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    error: String?,
    loading: Boolean,
    helper: String?,
    onPick: (String) -> Unit,
) {
    PickerField(
        label = label,
        placeholder = placeholder,
        selectedId = selectedId,
        options = options,
        enabled = enabled,
        error = error,
        showArrow = true,
        loading = loading,
        helper = helper,
        helperWarning = true,
        disabledAlpha = DISABLED_FIELD_ALPHA,
        shape = MaterialTheme.shapes.small,
        onPick = onPick,
    )
}

/** Opacity of an account or category field that cannot be used (options loading, or nothing to choose), by the frames. */
private const val DISABLED_FIELD_ALPHA = 0.6f

/** Opacity of the start date field after the rule generated a record (frame 編輯 帳戶已封存). */
private const val DISABLED_START_DATE_ALPHA = 0.5f

/** The error above the form after a failed read of the options: the text and the 重試 button (frame 選項讀取失敗). */
@Composable
private fun OptionsErrorBanner(text: String, retryLabel: String, onRetry: () -> Unit) {
    val danger = MaterialTheme.colorScheme.error
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(danger.copy(alpha = 0.08f))
            .border(1.dp, danger, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = danger,
        )
        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.height(36.dp).widthIn(min = 64.dp),
            shape = TealFinancePillShape,
            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { Text(retryLabel, style = MaterialTheme.typography.labelLarge) }
    }
}

/** A field with the hint "no account / category to choose" and its link under it (4dp apart), when [hint] is set. */
@Composable
private fun FieldWithHint(hint: String?, linkLabel: String, onLink: () -> Unit, field: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        field()
        if (hint != null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    linkLabel,
                    Modifier.clickable(role = Role.Button, onClick = onLink),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

/** The mask over the form while the save runs: the surface at 70% with a small spinner (frame 儲存中). Blocks all taps below. */
@Composable
private fun SavingMask() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
}

/** The discard changes dialog (size S): 取消 as a text button, 確認 as the primary button (frame 捨棄變更 Dialog). */
@Composable
private fun DiscardChangesDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    DialogFrame(
        title = RecurringFormModel.DISCARD_TITLE,
        saving = false,
        onDismiss = onCancel,
        actions = {
            TextButton(onClick = onCancel) { Text(RecurringFormModel.DISCARD_CANCEL_LABEL) }
            Button(onClick = onConfirm) { Text(RecurringFormModel.DISCARD_CONFIRM_LABEL) }
        },
    ) {
        Text(RecurringFormModel.DISCARD_BODY, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}
