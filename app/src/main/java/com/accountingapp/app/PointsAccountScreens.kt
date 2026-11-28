package com.accountingapp.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_BALANCE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_SUMMARY_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_PAGE_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_POINTS_BALANCE_LINE
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.tealFinancePointsBalanceTextStyle
import com.accountingapp.app.theme.tealFinancePointsColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.PointsAccountPageModel
import com.accountingapp.presentation.PointsDeleteDialog
import com.accountingapp.presentation.PointsPageState
import com.accountingapp.presentation.PointsPageTexts
import com.accountingapp.presentation.PointsRecordAction
import com.accountingapp.presentation.PointsRecordDialogState
import com.accountingapp.presentation.PointsRecordRow
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The table area under the balance card: what it draws for a state of the page. */
internal enum class PointsTable { Loading, Empty, Rows, Nothing }

/**
 * What the points account page draws for a state of the page (frames 214:103, 214:339, 214:440, 214:514, 214:591): the
 * title of the bar, the balance card (none before a read succeeded), the table area, and whether 增加 and 減少 show.
 */
internal data class PointsPageParts(
    val title: String,
    val balanceLabel: String,
    /** The text of the balance card; null before a read of the account succeeded (the card is not drawn). */
    val balanceText: String?,
    val table: PointsTable,
    val emptyText: String?,
    val showsButtons: Boolean,
)

internal fun pointsPageParts(state: PointsPageState): PointsPageParts = PointsPageParts(
    title = state.title,
    balanceLabel = PointsPageTexts.BALANCE_LABEL,
    balanceText = state.balanceText.takeIf { state.hasContent },
    table = when {
        state.loading -> PointsTable.Loading
        state.emptyText != null -> PointsTable.Empty
        state.rows.isNotEmpty() -> PointsTable.Rows
        else -> PointsTable.Nothing
    },
    emptyText = state.emptyText,
    showsButtons = state.showsAddAndReduce,
)

/** What a record card draws, decided by its row alone (frame 214:103). */
internal data class PointsCardContent(
    val title: String,
    val points: String,
    /** The colour of the points: success for an increase, danger for a decrease. */
    val isIncrease: Boolean,
    val note: String,
    /** The full note, the tooltip of the note line (資料表格 備註). */
    val noteTooltip: String,
    val actions: List<PointsRecordAction>,
)

internal fun pointsCardContent(row: PointsRecordRow): PointsCardContent = PointsCardContent(
    title = row.titleText,
    points = row.pointsText,
    isIncrease = row.isIncrease,
    note = row.noteText,
    noteTooltip = row.noteTooltip,
    actions = row.actions,
)

/** The page before its model exists: the loading state of the entry, with nothing read yet. */
internal val POINTS_PAGE_ENTERING = PointsPageState(
    loading = true,
    hasContent = false,
    title = "",
    balanceText = "",
    archived = false,
    rows = emptyList(),
    emptyText = null,
    message = null,
    leave = null,
    recordDialog = null,
    deleteDialog = null,
)

/**
 * The newest message of a state: the page and each open dialog can hold one, and a message of the model has a serial that
 * grows, so the largest serial is the one that was posted last.
 */
internal fun newestPointsMessage(state: PointsPageState): UserMessage? =
    listOfNotNull(state.message, state.recordDialog?.message, state.deleteDialog?.message).maxByOrNull { it.serial }

/**
 * What the points account page draws: the state that the model hands out, an immutable value that [showPage] puts in a Compose
 * state after each call of the model, so each edit changes a state that the body reads and the screen draws again (a state that
 * is the same value draws nothing new). A message goes to [show] once; a page that leaves goes to [onLeave] once, with the
 * message for the account list.
 */
internal class PointsScreenState(
    initial: PointsPageState,
    private val show: (String, Boolean) -> Unit,
    private val onLeave: (String) -> Unit,
) {
    private val messages = MessageRelay(show)
    private var left = false

    var page by mutableStateOf(initial)
        private set

    fun showPage(state: PointsPageState) {
        page = state
        messages.offer(newestPointsMessage(state))
        val leave = state.leave
        if (leave != null && !left) {
            left = true
            onLeave(leave.message)
        }
    }

    /** An error that no model caught. Without a model (the database did not open) the loading ends and the page has no rows. */
    fun failed(hasModel: Boolean) {
        if (!hasModel) page = POINTS_PAGE_ENTERING.copy(loading = false)
        show(QUERY_FAILED_MESSAGE, true)
    }
}

/**
 * Every handler of the points account page: what a tap on a button, an icon, a field, or a dialog action does. The composable
 * only passes these handlers on, and a test runs the same handlers. A handler calls the model, puts the new state on the
 * [screen], and runs the reads and writes in [runner] (off the main thread). A tap that starts a write first calls the `begin`
 * function of the model, so the screen shows the mask before the write runs.
 */
internal class PointsScreenActions(
    private val screen: PointsScreenState,
    private val scope: CoroutineScope,
    private val runner: BlockingRunner,
) {
    private var model: PointsAccountPageModel? = null

    /** True while a tap that reads first (add, edit, delete) runs: a second tap does nothing. */
    private var working = false

    private fun failed() {
        working = false
        screen.failed(hasModel = model != null)
    }

    private fun launchGuarded(after: () -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                rethrowCancellation(e)
                failed()
            } finally {
                after()
            }
        }
    }

    /**
     * Enters the page: [create] makes the model on the first call (it opens the database), then the page shows the loading state
     * and the read. Later calls (a catch-up asks for a new read) read again with the model that exists.
     */
    suspend fun enter(create: suspend () -> PointsAccountPageModel) {
        try {
            val m = model ?: create().also { model = it }
            screen.showPage(m.open())
            screen.showPage(runner.run { m.load() })
        } catch (e: Exception) {
            rethrowCancellation(e)
            failed()
        }
    }

    private fun tap(run: suspend (PointsAccountPageModel) -> Unit) {
        val m = model ?: return
        if (working || !m.acceptsTaps) return
        working = true
        launchGuarded(after = { working = false }) { run(m) }
    }

    // --- the page ---

    fun openAdd(type: PointsRecordType) = tap { m ->
        runner.run { m.tapAdd(type) }
        screen.showPage(m.state)
    }

    fun openEdit(id: String) = tap { m ->
        runner.run { m.tapEdit(id) }
        screen.showPage(m.state)
    }

    fun openDelete(id: String) = tap { m ->
        runner.run { m.tapDelete(id) }
        screen.showPage(m.state)
    }

    /** The icon of a card: each action has its own handler. */
    fun onRowAction(action: PointsRecordAction, id: String) = when (action) {
        PointsRecordAction.EDIT -> openEdit(id)
        PointsRecordAction.DELETE -> openDelete(id)
    }

    // --- the record dialog ---

    private fun edit(change: PointsAccountPageModel.() -> Unit) {
        val m = model ?: return
        m.change()
        screen.showPage(m.state)
    }

    fun setPointsText(text: String) = edit { setPointsText(text) }

    fun setDate(date: CalendarDate) = edit { setDate(date) }

    fun setNote(text: String) = edit { setNote(text) }

    /** 取消, the close of the dialog, and the system back key while the dialog is open. */
    fun cancelRecordDialog() = edit { cancelRecordDialog() }

    fun cancelDiscard() = edit { cancelDiscard() }

    fun confirmDiscard() = edit { confirmDiscard() }

    fun saveRecord() {
        val m = model ?: return
        if (!m.beginSave()) return
        screen.showPage(m.state)
        launchGuarded { screen.showPage(runner.run { m.save() }) }
    }

    // --- the delete dialog ---

    fun cancelDelete() = edit { cancelDelete() }

    fun confirmDelete() {
        val m = model ?: return
        if (!m.beginDelete()) return
        screen.showPage(m.state)
        launchGuarded { screen.showPage(runner.run { m.confirmDelete() }) }
    }
}

/**
 * The points account page (frames 214:103 to 215:1786): the bar with the account name, the balance card, the record cards, and
 * the buttons 增加 and 減少 at the bottom, with the record, discard and delete dialogs above it. Every decision comes from
 * [PointsAccountPageModel] of `:shared`; this code draws its state and sends the taps to it. [onLeave] gets the message for the
 * account list when the account is gone or is not a points account.
 */
@Composable
fun PointsAccountScreen(
    app: AppContainer,
    accountId: String,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onLeave: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val latestOnLeave by rememberUpdatedState(onLeave)
    val screen = remember(accountId) { PointsScreenState(POINTS_PAGE_ENTERING, { text, isError -> latestOnMessage(text, isError) }) { latestOnLeave(it) } }
    val actions = remember(accountId) {
        PointsScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
        )
    }

    LaunchedEffect(accountId, reloadKey) {
        actions.enter { app.db { PointsAccountPageModel(accountId, it.points, it.accounts, ::systemToday, app.pointsPageMemory) } }
    }

    val state = screen.page
    val parts = pointsPageParts(state)
    Column(Modifier.fillMaxSize()) {
        PageTopBar(parts.title, onBack, ellipsizeTitle = true)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(TEAL_FINANCE_LIST_PAGE_PADDING),
            verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_PAGE_PADDING),
        ) {
            parts.balanceText?.let { BalanceCard(parts.balanceLabel, it) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (parts.table) {
                    PointsTable.Loading -> LoadingCard(LoadingSite.AccountList, margin = 0.dp)
                    PointsTable.Empty -> EmptyCard(parts.emptyText.orEmpty())
                    PointsTable.Rows -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP)) {
                        items(state.rows, key = { it.id }) { row -> PointsRecordCard(row, actions::onRowAction) }
                    }
                    PointsTable.Nothing -> Unit
                }
            }
            if (parts.showsButtons) {
                PointsButtonRow(
                    onAdd = { actions.openAdd(PointsRecordType.INCREASE) },
                    onReduce = { actions.openAdd(PointsRecordType.DECREASE) },
                )
            }
        }
    }

    ReportDialogOpen(state.recordDialog != null || state.deleteDialog != null, onDialogChange)
    state.recordDialog?.let { dialog ->
        PointsRecordDialog(dialog, actions)
        if (dialog.discardOpen) {
            FormDiscardDialog(
                title = PointsPageTexts.DISCARD_TITLE,
                body = PointsPageTexts.DISCARD_BODY,
                cancelLabel = PointsPageTexts.DISCARD_CANCEL,
                confirmLabel = PointsPageTexts.DISCARD_CONFIRM,
                onCancel = actions::cancelDiscard,
                onConfirm = actions::confirmDiscard,
            )
        }
    }
    state.deleteDialog?.let { PointsDeleteDialogView(it, actions) }
}

/** The balance card (frame node 214:158): the label 16 Medium on a 24 line, the balance 32 Bold on a 44 line, 2 apart. */
@Composable
private fun BalanceCard(label: String, balance: String) {
    Row(
        Modifier.cardModifier().padding(
            start = TEAL_FINANCE_ACCOUNT_CARD_PADDING_START,
            end = TEAL_FINANCE_ACCOUNT_CARD_PADDING_END,
            top = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
            bottom = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
        ),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_ACCOUNT_LINE_GAP)) {
            Text(
                label,
                Modifier.lineBox(TEAL_FINANCE_ACCOUNT_NAME_LINE),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                balance,
                Modifier.lineBox(TEAL_FINANCE_POINTS_BALANCE_LINE),
                style = tealFinancePointsBalanceTextStyle(MaterialTheme.typography),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * One record as a card (frame node 214:174): the date and the type 16 Medium, the points 18 in the success or the danger colour,
 * and the note 14 in the muted colour on one line that ends with an ellipsis (its tooltip is the full note), with the icons edit
 * and delete at the right, centred in the card. The icons are 40 x 40 side by side.
 */
@Composable
private fun PointsRecordCard(row: PointsRecordRow, onAction: (PointsRecordAction, String) -> Unit) {
    val content = pointsCardContent(row)
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Row(
        Modifier.cardModifier().padding(
            start = TEAL_FINANCE_ACCOUNT_CARD_PADDING_START,
            end = TEAL_FINANCE_ACCOUNT_CARD_PADDING_END,
            top = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
            bottom = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
        ),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_ACCOUNT_LINE_GAP)) {
            Text(
                content.title,
                Modifier.lineBox(TEAL_FINANCE_ACCOUNT_NAME_LINE),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                content.points,
                Modifier.lineBox(TEAL_FINANCE_ACCOUNT_BALANCE_LINE),
                style = MaterialTheme.typography.titleMedium,
                color = tealFinancePointsColor(content.isIncrease, MaterialTheme.colorScheme, MaterialTheme.extraColors),
            )
            TooltipOnLongPress(content.noteTooltip, Modifier.fillMaxWidth()) { trigger ->
                Text(
                    content.note,
                    trigger.lineBox(TEAL_FINANCE_ACCOUNT_SUMMARY_LINE),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (content.actions.isNotEmpty()) {
            DrawnControlSizes {
                Row {
                    content.actions.forEach { action ->
                        IconButton(onClick = { onAction(action, row.id) }, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                            Icon(
                                when (action) {
                                    PointsRecordAction.EDIT -> TealFinanceIcons.Edit
                                    PointsRecordAction.DELETE -> TealFinanceIcons.Delete
                                },
                                contentDescription = action.label,
                                tint = secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 增加 (filled) and 減少 (outlined) side by side at the page bottom, 40 high, 12 apart (frame node 214:153). */
@Composable
private fun PointsButtonRow(onAdd: () -> Unit, onReduce: () -> Unit) {
    DrawnControlSizes {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Button(onClick = onAdd, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp)) {
                Text(PointsPageTexts.ADD, style = MaterialTheme.typography.labelLarge)
            }
            FormOutlinedButton(onClick = onReduce, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp)) {
                Text(PointsPageTexts.REDUCE, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * The record dialog, size M (frames 215:2 to 215:732): the title of the four cases, the points, the date with its calendar icon,
 * and the note of up to 100 characters (a box 96 high), then 取消 and 儲存. Every value, message, and button state comes from
 * [dialog]; while the save runs a mask with a spinner covers the dialog and 取消 takes no tap.
 */
@Composable
private fun PointsRecordDialog(dialog: PointsRecordDialogState, actions: PointsScreenActions) {
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        savingLayer = LayerKind.ArchiveDialog,
        onDismiss = actions::cancelRecordDialog,
        actions = {
            DialogCancelButton(PointsPageTexts.CANCEL, DialogButtonLook.READY, DialogKind.InputDialog, actions::cancelRecordDialog, enabled = dialog.canCancel)
            SaveButton(look = dialog.saveLook, onClick = actions::saveRecord)
        },
    ) {
        FormTextField(
            value = dialog.input.pointsText,
            onValueChange = actions::setPointsText,
            label = PointsPageTexts.POINTS_LABEL,
            placeholder = PointsPageTexts.POINTS_PLACEHOLDER,
            error = dialog.pointsError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
        DateField(
            label = PointsPageTexts.DATE_LABEL,
            date = dialog.input.date,
            onChange = { date -> date?.let(actions::setDate) },
            clearable = false,
            placeholder = PointsPageTexts.DATE_PLACEHOLDER,
            showIcon = true,
        )
        FormTextField(
            value = dialog.input.note,
            onValueChange = actions::setNote,
            label = PointsPageTexts.NOTE_LABEL,
            placeholder = PointsPageTexts.NOTE_PLACEHOLDER,
            error = dialog.noteError,
            singleLine = false,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
    }
}

/** The delete dialog, size S (frames 215:1564, 215:1636): the texts and the look of the buttons come from [dialog]. */
@Composable
private fun PointsDeleteDialogView(dialog: PointsDeleteDialog, actions: PointsScreenActions) {
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        savingLayer = LayerKind.ArchiveDialog,
        onDismiss = actions::cancelDelete,
        actions = {
            DialogCancelButton(dialog.cancelLabel, dialog.buttonLook, DialogKind.ArchiveAccount, actions::cancelDelete)
            DialogConfirmButton(dialog.confirmLabel, dialog.buttonLook, DialogKind.ArchiveAccount, actions::confirmDelete)
        },
    ) {
        Text(
            dialog.body,
            style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography),
            color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme),
        )
    }
}
