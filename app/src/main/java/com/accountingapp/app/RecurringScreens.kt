package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.RecurringAction
import com.accountingapp.presentation.RecurringDeleteDialog
import com.accountingapp.presentation.RecurringEditResult
import com.accountingapp.presentation.RecurringListModel
import com.accountingapp.presentation.RecurringListState
import com.accountingapp.presentation.RecurringRowItem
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
 * The page that stands in for the rule form (add and edit) until subtask 09 builds it. The back arrow and the system
 * back key return to the list.
 */
@Composable
fun RecurringFormPlaceholder(editId: String?, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        PageTopBar(if (editId == null) "新增週期紀錄" else "編輯週期紀錄", onBack)
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            Text("此頁面尚未提供", style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        }
    }
}
