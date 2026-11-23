package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DisabledSaveStyle
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_AMOUNT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_CHIP_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_CHIP_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_CHIP_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_ROW_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_TITLE_ROW
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_TYPE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RULE_VALUE_ROW
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.tealFinanceRuleNoteLine
import com.accountingapp.app.theme.tealFinanceRuleNoteTextStyle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.TextStyle
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceOutlinedButtonLabelColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.RecurringAction
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.RecurringCancelResult
import com.accountingapp.presentation.RecurringDeleteDialog
import com.accountingapp.presentation.RecurringEditResult
import com.accountingapp.presentation.RecurringField
import com.accountingapp.presentation.RecurringFormModel
import com.accountingapp.presentation.RecurringFormView
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.RecurringListModel
import com.accountingapp.presentation.RecurringListState
import com.accountingapp.presentation.RecurringOption
import com.accountingapp.presentation.RecurringOptionsRead
import com.accountingapp.presentation.RecurringRowItem
import com.accountingapp.presentation.RecurringSaveOutcome
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.launch
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.PickForm
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE
import com.accountingapp.app.theme.tealFinanceRuleCardHeight
import com.accountingapp.app.theme.tealFinanceRuleNoteRowHeight

/**
 * The 週期紀錄 page: the rules as cards, with pause, resume, edit, and delete. Every decision (rows, messages, the
 * mask, the dialog) comes from [RecurringListModel]; this code draws its state and sends the taps to it.
 */
@Composable
fun RecurringListScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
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
        } catch (e: Exception) {
            rethrowCancellation(e)
            failed()
        }
    }

    // A new reload key after the first composition is a catch-up that generated records: the rows are read again. The
    // model refuses while the delete dialog is open, an action runs, or a read waits ([RecurringListModel.reloadAfterCatchUp]).
    var seenReloadKey by remember { mutableIntStateOf(reloadKey) }
    LaunchedEffect(reloadKey) {
        if (reloadKey == seenReloadKey) return@LaunchedEffect
        seenReloadKey = reloadKey
        val m = model ?: return@LaunchedEffect
        try {
            val loading = app.db { m.reloadAfterCatchUp() }
            if (loading != null) {
                state = loading
                load(m)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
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
            } catch (e: Exception) {
                rethrowCancellation(e)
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
            } catch (e: Exception) {
                rethrowCancellation(e)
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
            } catch (e: Exception) {
                rethrowCancellation(e)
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
            if (state.busy) SavingLayer(savingLayerOf(LayerKind.RecurringList))
        }
    }

    ReportDialogOpen(state.deleteDialog != null, onDialogChange)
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
            state.loading -> item { LoadingCard(LoadingSite.RecurringList, margin = 0.dp) }
            emptyText != null -> item {
                // 71 high, the text line 21 at 25 below the card top (frame 40:27).
                TableMessageCard(TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL) {
                    Text(
                        emptyText,
                        Modifier.lineBox(TEAL_FINANCE_RULE_VALUE_ROW),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                    )
                }
            }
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

/**
 * One rule: type, amount and state as the title, the details as rows, the action icons on the right. The card is 178 high
 * (193 with two reason lines): padding 13, title row 27, rows of 21 and 4 apart (frame nodes 39:14, 40:53, 40:55 to 40:74).
 */
@Composable
private fun RuleCard(row: RecurringRowItem, onAction: (RecurringAction) -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        Modifier.fillMaxWidth().heightIn(min = tealFinanceRuleCardHeight(row.reasonLines.size, row.hasReasons)),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL, bottom = TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL),
            Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_RULE_ROW_GAP)) {
                Row(Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_RULE_TITLE_ROW), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(row.typeText, Modifier.lineBox(TEAL_FINANCE_RULE_TYPE_LINE), style = MaterialTheme.typography.titleSmall)
                    Text(
                        row.amountText,
                        Modifier.lineBox(TEAL_FINANCE_RULE_AMOUNT_LINE),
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
                DetailRow("說明", minHeight = tealFinanceRuleNoteRowHeight(row.reasonLines.size, row.hasReasons)) {
                    Column(Modifier.fillMaxWidth()) {
                        // Reason lines are 12 with lines of 18 (frame 40:74); the placeholder - is 14 with a line of 21.
                        row.reasonLines.forEach {
                            DetailText(
                                it,
                                color = if (row.hasReasons) MaterialTheme.extraColors.warning else MaterialTheme.colorScheme.onSurface,
                                style = tealFinanceRuleNoteTextStyle(MaterialTheme.typography, row.hasReasons),
                                line = tealFinanceRuleNoteLine(row.hasReasons),
                            )
                        }
                    }
                }
            }
            Column {
                row.actions.forEach { action ->
                    IconButton(onClick = { onAction(action) }, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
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
        // 54 x 24: the text line 18 with 9 and 3 around it (frame 40:58).
        Text(
            text,
            Modifier
                .padding(horizontal = TEAL_FINANCE_RULE_CHIP_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_RULE_CHIP_PADDING_VERTICAL)
                .lineBox(TEAL_FINANCE_RULE_CHIP_LINE),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun DetailRow(label: String, minHeight: Dp = TEAL_FINANCE_RULE_VALUE_ROW, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text(
            label,
            Modifier.width(48.dp).lineBox(TEAL_FINANCE_RULE_LABEL_LINE),
            style = MaterialTheme.typography.bodySmall,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
        // Every value row is 21 high for any text (frames 40:60 to 40:72); the 說明 row is as high as its lines (36 for two reason lines).
        Box(Modifier.weight(1f).heightIn(min = minHeight)) { value() }
    }
}

@Composable
private fun DetailText(
    text: String,
    singleLine: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    line: Dp = TEAL_FINANCE_RULE_VALUE_ROW,
) {
    Text(
        text,
        Modifier.lineBox(line),
        style = style,
        color = color,
        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

/**
 * The delete dialog (size S). While deleting, the mask of [DialogFrame] covers it and both buttons are off. A failed
 * write shows its text under the sentence, 12 Regular in the danger colour with no box (frame node 40:812), and no snackbar.
 */
@Composable
private fun DeleteRuleDialog(dialog: RecurringDeleteDialog, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(dialog.saving)
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        savingLayer = LayerKind.RecurringDeleteDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(dialog.cancelLabel, look, DialogKind.DeleteRecurringRule, onCancel, TEAL_FINANCE_RECURRING_DIALOG_BUTTONS)
            DialogConfirmButton(dialog.confirmLabel, look, DialogKind.DeleteRecurringRule, onConfirm, TEAL_FINANCE_RECURRING_DIALOG_BUTTONS)
        },
    ) {
        // Every body line is 24 high, so the dialog is 198 high with two lines (frames 40:693, 40:695).
        Text(dialog.body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        dialog.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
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
    onLink: (FormLink) -> Unit,
) {
    var model by remember { mutableStateOf<RecurringFormModel?>(null) }
    // The model is a plain object that Compose cannot observe. After every change of it the screen takes a new
    // immutable [RecurringFormView]; the composables get that value, so Compose compares it and redraws what changed.
    var view by remember { mutableStateOf<RecurringFormView?>(null) }
    val scope = rememberCoroutineScope()

    fun changed() { view = model?.view() }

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
    val v = view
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
        if (m == null || v == null || v.state.ruleLoading) {
            // Frame 編輯 Loading: the loading card in the form area, and the button row with 儲存 off.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { LoadingCard(LoadingSite.RecurringForm) }
                FormButtonRow(onCancel = ::cancel, saveLook = SaveButtonLook.DISABLED, onSave = {}, disabledSave = DisabledSaveStyle.MUTED)
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    RecurringFormFields(
                        m,
                        v,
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
                    FormButtonRow(onCancel = ::cancel, saveLook = v.saveButton, onSave = ::save, disabledSave = DisabledSaveStyle.MUTED)
                }
                if (v.saving) SavingLayer(savingLayerOf(LayerKind.RecurringFormSaving)) // frame 儲存中 (49:1841)
            }
            if (v.discardDialogOpen) {
                FormDiscardDialog(
                    title = RecurringFormModel.DISCARD_TITLE,
                    body = RecurringFormModel.DISCARD_BODY,
                    cancelLabel = RecurringFormModel.DISCARD_CANCEL_LABEL,
                    confirmLabel = RecurringFormModel.DISCARD_CONFIRM_LABEL,
                    onCancel = { m.cancelDiscard(); changed() },
                    onConfirm = { if (m.confirmDiscard()) onDone(null, false) },
                    buttons = TEAL_FINANCE_RECURRING_DIALOG_BUTTONS,
                )
            }
        }
    }
}

/**
 * The fields of the form, in the order of the frames. They draw [view] (an immutable value that Compose compares);
 * every edit goes to [m], and [onChange] then gives the screen a new view.
 */
@Composable
private fun RecurringFormFields(
    m: RecurringFormModel,
    view: RecurringFormView,
    modifier: Modifier,
    onChange: () -> Unit,
    onRetry: () -> Unit,
    onLink: (FormLink?) -> Unit,
) {
    val form = view.form
    fun edit(block: () -> Unit) {
        block()
        onChange()
    }
    fun pairs(options: List<RecurringOption>) = options.map { it.id to it.label }

    val fieldShape = MaterialTheme.shapes.small

    Column(modifier, Arrangement.spacedBy(16.dp)) {
        view.optionsError?.let { error -> OptionsErrorBanner(error, view.retryLabel, onRetry) }
        RadioOptions(
            label = "類型 *",
            options = TRANSACTION_TYPE_OPTIONS,
            selected = form.type,
            enabled = view.typeEnabled && !view.saving,
            onSelect = { type -> edit { m.setType(type) } },
            disabledTitle = view.typeDisabledTitle,
        )
        FormTextField(
            value = form.amountText,
            onValueChange = { text -> edit { m.setAmount(text) } },
            label = "金額 *",
            placeholder = "請輸入金額",
            error = view.errors[RecurringField.Amount],
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = fieldShape,
        )
        FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
            OptionPickerField(
                label = view.accountLabel,
                placeholder = view.accountPlaceholder,
                selectedId = form.accountId,
                options = pairs(view.accountOptions),
                enabled = view.accountFieldEnabled,
                error = view.errors[RecurringField.Account],
                loading = view.optionsLoading,
                form = PickForm.Recurring,
                helper = view.accountHint,
                helperWarning = true,
                onPick = { id -> edit { m.selectAccount(id) } },
            )
        }
        if (view.showsToAccount) {
            FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
                OptionPickerField(
                    label = "轉入帳戶 *",
                    placeholder = "請選擇轉入帳戶",
                    selectedId = form.toAccountId,
                    options = pairs(view.toAccountOptions),
                    enabled = view.accountFieldEnabled,
                    error = view.errors[RecurringField.ToAccount],
                    loading = view.optionsLoading,
                form = PickForm.Recurring,
                    helper = view.toAccountHint,
                    helperWarning = true,
                    onPick = { id -> edit { m.selectToAccount(id) } },
                )
            }
        }
        if (view.showsCategory) {
            FieldWithHint(view.noCategoriesHint, view.addCategoryLinkLabel, onLink = { onLink(m.tapAddCategoryLink()) }) {
                OptionPickerField(
                    label = "分類 *",
                    placeholder = "請選擇分類",
                    selectedId = form.categoryId,
                    options = pairs(view.categoryOptions),
                    enabled = view.categoryFieldEnabled,
                    error = view.errors[RecurringField.Category],
                    loading = view.optionsLoading,
                form = PickForm.Recurring,
                    helper = view.categoryHint,
                    helperWarning = true,
                    onPick = { id -> edit { m.selectCategory(id) } },
                )
            }
        }
        PickerField(
            label = "週期 *",
            placeholder = "請選擇週期",
            selectedId = form.period?.name,
            options = pairs(view.periodOptions),
            enabled = !view.saving,
            error = view.errors[RecurringField.Period],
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
            error = view.errors[RecurringField.StartDate],
            enabled = view.startDateEnabled && !view.saving,
            showIcon = true,
            disabledTitle = view.startDateDisabledTitle,
            shape = fieldShape,
        )
        FormTextField(
            value = form.note,
            onValueChange = { text -> edit { m.setNote(text) } },
            label = "備註",
            placeholder = "選填備註",
            error = view.errors[RecurringField.Note],
            // One line like the other fields, 60 high (frames 40:1272, 49:1613); a long note scrolls sideways.
            singleLine = TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE,
            shape = fieldShape,
        )
    }
}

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
            colors = ButtonDefaults.outlinedButtonColors(contentColor = tealFinanceOutlinedButtonLabelColor(MaterialTheme.colorScheme)),
            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { Text(retryLabel, style = MaterialTheme.typography.labelLarge) }
    }
}
