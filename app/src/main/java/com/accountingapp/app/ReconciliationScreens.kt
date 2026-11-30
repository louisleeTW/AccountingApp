package com.accountingapp.app

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.ReconciliationAction
import com.accountingapp.presentation.ReconciliationAdjustmentDialog
import com.accountingapp.presentation.ReconciliationCancelDialog
import com.accountingapp.presentation.ReconciliationInputDialog
import com.accountingapp.presentation.ReconciliationPageModel
import com.accountingapp.presentation.ReconciliationPageState
import com.accountingapp.presentation.ReconciliationPageTexts
import com.accountingapp.presentation.ReconciliationRowItem
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope

/**
 * The texts of the reconciliation page that the frames draw and the page document names only as columns of the table: the title of the bar,
 * the labels of the five data rows of a card (資料表格, 窄版呈現: 摘要為比對日、帳面金額、實際金額、差額、對帳日期), the text of the mask of
 * the cancel dialog and of the adjustment dialog (frame nodes 264:75, 264:46), and the text of the mask of the input dialog (frame node
 * 262:160). The other texts come from [ReconciliationPageTexts] of `:shared`.
 */
internal object ReconciliationScreenTexts {
    const val TITLE = "對帳"
    const val COMPARE_DATE_LABEL = "比對日"
    const val BOOK_AMOUNT_LABEL = "帳面金額"
    const val ACTUAL_AMOUNT_LABEL = "實際金額"
    const val DIFFERENCE_LABEL = "差額"
    const val RECONCILE_DATE_LABEL = "對帳日期"
    const val PROCESSING = "處理中"
    const val SAVING = "儲存中"
}

/** The area under the month switcher: the loading card, the object cards, the empty card, or nothing (a first load that failed). */
internal enum class ReconciliationArea { Loading, Rows, Empty, Blank }

/** What the month switcher draws: [nextTitle] is null while `chevron_right` is disabled (the current month): it shows no title and takes no tap. */
internal data class ReconciliationSwitcherParts(val monthText: String, val previousTitle: String, val nextTitle: String?) {
    val nextEnabled: Boolean get() = nextTitle != null
}

/** What the page draws for a state of the model (frames 260:3, 261:347, 261:442, 261:461, 261:576). */
internal data class ReconciliationPageParts(
    val title: String,
    val switcher: ReconciliationSwitcherParts,
    val area: ReconciliationArea,
    val emptyText: String?,
)

/** Loading wins (the model holds no row then); then the rows; then the empty text of a load that found no object; else nothing. */
internal fun reconciliationPageParts(state: ReconciliationPageState): ReconciliationPageParts = ReconciliationPageParts(
    title = ReconciliationScreenTexts.TITLE,
    switcher = ReconciliationSwitcherParts(state.monthText, state.previousMonthTitle, state.nextMonthTitle),
    area = when {
        state.loading -> ReconciliationArea.Loading
        state.rows.isNotEmpty() -> ReconciliationArea.Rows
        state.emptyText != null -> ReconciliationArea.Empty
        else -> ReconciliationArea.Blank
    },
    emptyText = state.emptyText,
)

/** How the value of a data row is drawn: the plain value, the bold difference, or the bold difference in the warning colour. */
internal enum class ReconciliationValueRole { Normal, Strong, Warning }

/** A line of the data block of a card: a label with its value, or the hint under the difference (frame node 280:4) that has no label. */
internal sealed interface ReconciliationDataRow {
    data class Value(val label: String, val value: String, val role: ReconciliationValueRole) : ReconciliationDataRow

    data class Hint(val text: String) : ReconciliationDataRow
}

/**
 * What a card draws (frames 260:17, 261:208, 261:293, 261:320): the name with its tooltip and its second line, the status tag, the data
 * rows in order (the hint of a difference that is too large sits right after the difference), the button 建立調整紀錄 when the model gives
 * it, and the icon of the row action (`edit`, or `undo` of a reconciled object).
 */
internal data class ReconciliationCardContent(
    val name: String,
    val nameTooltip: String,
    val kindText: String,
    val statusText: String,
    val reconciled: Boolean,
    val rows: List<ReconciliationDataRow>,
    val adjustmentLabel: String?,
    val icon: ReconciliationAction?,
)

internal fun reconciliationCardContent(item: ReconciliationRowItem): ReconciliationCardContent = ReconciliationCardContent(
    name = item.name,
    nameTooltip = item.nameTooltip,
    kindText = item.kindText,
    statusText = item.statusText,
    reconciled = item.reconciled,
    rows = buildList {
        add(ReconciliationDataRow.Value(ReconciliationScreenTexts.COMPARE_DATE_LABEL, item.compareDateText, ReconciliationValueRole.Normal))
        add(ReconciliationDataRow.Value(ReconciliationScreenTexts.BOOK_AMOUNT_LABEL, item.bookAmountText, ReconciliationValueRole.Normal))
        add(ReconciliationDataRow.Value(ReconciliationScreenTexts.ACTUAL_AMOUNT_LABEL, item.actualAmountText, ReconciliationValueRole.Normal))
        add(
            ReconciliationDataRow.Value(
                ReconciliationScreenTexts.DIFFERENCE_LABEL,
                item.differenceText,
                if (item.differenceWarning) ReconciliationValueRole.Warning else ReconciliationValueRole.Strong,
            ),
        )
        item.differenceHint?.let { add(ReconciliationDataRow.Hint(it)) }
        add(ReconciliationDataRow.Value(ReconciliationScreenTexts.RECONCILE_DATE_LABEL, item.reconcileDateText, ReconciliationValueRole.Normal))
    },
    adjustmentLabel = ReconciliationAction.CREATE_ADJUSTMENT.label.takeIf { ReconciliationAction.CREATE_ADJUSTMENT in item.actions },
    icon = item.actions.firstOrNull { it.isIcon },
)

/** The status tag: 已對帳 in the accent colour, 未對帳 muted, the outline in the colour of the text (frame nodes 260:22, 261:298). */
internal fun reconciliationStatusColors(reconciled: Boolean, scheme: ColorScheme): OutlineTagColors =
    if (reconciled) OutlineTagColors(scheme.primary, scheme.primary)
    else tealFinanceSecondaryTextColor(scheme).let { OutlineTagColors(it, it) }

/** The colour of a value: the warning colour for a reconciled object whose difference is not 0 (frame node 261:312), else the text colour. */
internal fun reconciliationValueColor(role: ReconciliationValueRole, scheme: ColorScheme, extra: TealFinanceExtraColors): Color =
    if (role == ReconciliationValueRole.Warning) extra.warning else scheme.onSurface

/** The newest message of a state: the page and each dialog can hold one, and the message with the largest serial was posted last. */
internal fun newestReconciliationMessage(state: ReconciliationPageState): UserMessage? =
    listOfNotNull(state.message, state.inputDialog?.message, state.adjustmentDialog?.message, state.cancelDialog?.message).maxByOrNull { it.serial }

/**
 * The page before its model exists: the loading state of the entry on the month before the month of [today] (the same value that the model
 * starts with), so the first frame already shows the switcher and the loading card.
 */
internal fun reconciliationEntering(today: CalendarDate): ReconciliationPageState {
    val month = today.yearMonth.previous()
    return ReconciliationPageState(
        month = month,
        monthText = ReconciliationPageTexts.monthText(month),
        previousMonthTitle = ReconciliationPageTexts.PREVIOUS_MONTH_TITLE,
        nextMonthEnabled = true,
        nextMonthTitle = ReconciliationPageTexts.NEXT_MONTH_TITLE,
        loading = true,
        rows = emptyList(),
        emptyText = null,
        message = null,
        inputDialog = null,
        adjustmentDialog = null,
        cancelDialog = null,
    )
}

/** True while one of the three dialogs is open: the page behind it is not read again (the catch-up hold of the app root) and takes no tap. */
internal fun reconciliationDialogOpen(state: ReconciliationPageState): Boolean =
    state.inputDialog != null || state.adjustmentDialog != null || state.cancelDialog != null

/** The keyboard of the actual amount: whole numbers for an account in whole units and for a card, decimals for a decimal currency. */
internal enum class ReconciliationAmountKeyboard { Integer, Decimal }

/**
 * What the input dialog draws for its state (frames 262:2 to 262:161): the title, the object line `名稱（yyyy/MM）`, the book amount with its label,
 * the field (label by object kind, placeholder, the text as typed, the message under it, the keyboard), the buttons, and the text of the mask
 * while the save runs ([maskText] is null otherwise). The values come from [ReconciliationInputDialog] of `:shared`; none is decided here.
 */
internal data class ReconciliationInputParts(
    val title: String,
    val objectLine: String,
    val bookLabel: String,
    val bookLine: String,
    val fieldLabel: String,
    val placeholder: String,
    val value: String,
    val error: String?,
    val keyboard: ReconciliationAmountKeyboard,
    val cancelLabel: String,
    val saveLabel: String,
    val saveLook: SaveButtonLook,
    val buttonLook: DialogButtonLook,
    val maskText: String?,
)

internal fun reconciliationInputParts(dialog: ReconciliationInputDialog): ReconciliationInputParts = ReconciliationInputParts(
    title = dialog.title,
    objectLine = dialog.objectLine,
    bookLabel = ReconciliationScreenTexts.BOOK_AMOUNT_LABEL,
    bookLine = dialog.bookLine,
    fieldLabel = dialog.fieldLabel,
    placeholder = dialog.placeholder,
    value = dialog.amountText,
    error = dialog.error,
    keyboard = if (dialog.currency.isInteger) ReconciliationAmountKeyboard.Integer else ReconciliationAmountKeyboard.Decimal,
    cancelLabel = dialog.cancelLabel,
    saveLabel = dialog.saveLabel,
    saveLook = dialog.saveLook,
    buttonLook = dialog.buttonLook,
    maskText = ReconciliationScreenTexts.SAVING.takeIf { dialog.saving },
)

/** What the adjustment dialog draws (frames 264:2 to 264:47): the title, the body of the account or the card, the buttons, and the mask text while the create runs. */
internal data class ReconciliationAdjustmentParts(
    val title: String,
    val body: String,
    val cancelLabel: String,
    val confirmLabel: String,
    val buttonLook: DialogButtonLook,
    val maskText: String?,
)

internal fun reconciliationAdjustmentParts(dialog: ReconciliationAdjustmentDialog): ReconciliationAdjustmentParts = ReconciliationAdjustmentParts(
    title = dialog.title,
    body = dialog.body,
    cancelLabel = dialog.cancelLabel,
    confirmLabel = dialog.confirmLabel,
    buttonLook = dialog.buttonLook,
    maskText = ReconciliationScreenTexts.PROCESSING.takeIf { dialog.saving },
)

/**
 * Draws the actual amount with a comma every three digits of its whole part, and a minus sign before the first digit (`-1234567.5` as
 * `-1,234,567.5`; frames 262:664 to 262:956 draw `1,000,000,000`, `11,600.5`, `1,222.567`). The field accepts a negative amount (the range is
 * the rule `ReconciliationLimits.maxActual` of `:shared`, on both sides of 0), which [ThousandsSeparatorTransformation] alone draws without
 * separators. A text that is not an amount is
 * drawn as it is, so the message of the field still matches what the user sees. The field text stays as typed.
 */
internal object SignedThousandsSeparatorTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val typed = text.text
        if (!typed.startsWith("-")) return ThousandsSeparatorTransformation.filter(text)
        val inner = ThousandsSeparatorTransformation.filter(AnnotatedString(typed.drop(1)))
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = if (offset <= 0) 0 else 1 + inner.offsetMapping.originalToTransformed(offset - 1)

            override fun transformedToOriginal(offset: Int): Int = if (offset <= 0) 0 else 1 + inner.offsetMapping.transformedToOriginal(offset - 1)
        }
        return TransformedText(AnnotatedString("-" + inner.text.text), mapping)
    }
}

/**
 * What the reconciliation page draws: the state that the model hands out, an immutable value that [showPage] puts in a Compose state after
 * each call of the model, so each change draws the screen again. A message goes to [show] once.
 */
internal class ReconciliationScreenState(
    initial: ReconciliationPageState,
    private val show: (String, Boolean) -> Unit,
) {
    private val messages = MessageRelay(show)

    var page by mutableStateOf(initial)
        private set

    fun showPage(state: ReconciliationPageState) {
        page = state
        messages.offer(newestReconciliationMessage(state))
    }

    /**
     * An error that no model caught (the database did not open): the loading ends, so no spinner stays, and the query failure shows. The
     * page keeps what it shows (the rows of an earlier read, or nothing).
     */
    fun failed() {
        page = page.copy(loading = false)
        show(QUERY_FAILED_MESSAGE, true)
    }
}

/** What the page sends: one handler for each tap. */
internal class ReconciliationPageHandlers(
    val onBack: () -> Unit,
    val onPreviousMonth: () -> Unit,
    val onNextMonth: () -> Unit,
    val onEdit: (String) -> Unit,
    val onAdjust: (String) -> Unit,
    val onUndo: (String) -> Unit,
    val onCancelDialog: () -> Unit,
    val onConfirmDialog: () -> Unit,
    val onActualChange: (String) -> Unit,
    val onCancelInput: () -> Unit,
    val onSaveInput: () -> Unit,
    val onCancelAdjust: () -> Unit,
    val onConfirmAdjust: () -> Unit,
) {
    companion object {
        /** Handlers that do nothing, for a test that only draws a state. */
        val None = ReconciliationPageHandlers({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}

/**
 * Every handler of the reconciliation page: what a tap on an icon, a button, or the cancel dialog does. The composable only passes these on,
 * and a test runs the same handlers. A handler calls the model, puts the new state on the [screen], and runs the reads and writes in
 * [runner] (off the main thread). A tap that starts a write first calls the `begin` function of the model, so the screen shows the mask
 * before the write runs. The state of the model decides every refusal (the page loads, a dialog is open, a write runs).
 */
internal class ReconciliationScreenActions(
    private val screen: ReconciliationScreenState,
    scope: CoroutineScope,
    private val runner: BlockingRunner,
) {
    private var model: ReconciliationPageModel? = null

    /** The guarded launches of the page; an error that no model caught shows the query failure and ends the loading. */
    private val guard = GuardedLaunch(scope) { screen.failed() }

    /** True while the entry reads or the cancel write runs: a reload that is asked meanwhile waits for its end. */
    private var running = false

    /**
     * Enters the page: [create] makes the model on the first call (it opens the database), then the page shows the loading state on the
     * month before the month of today and reads it. A later call (the page is entered again) goes back to that month.
     */
    suspend fun enter(create: suspend () -> ReconciliationPageModel) {
        running = true
        try {
            val m = model ?: create().also { model = it }
            screen.showPage(m.open())
            screen.showPage(runner.run { m.load() })
        } catch (e: Exception) {
            rethrowCancellation(e)
            guard.failed()
        } finally {
            running = false
        }
        readWaitingReload()
    }

    /** A tap on a month icon: the page shows the new month and the loading state, then the rows of the month. */
    private fun switchMonth(call: ReconciliationPageModel.() -> ReconciliationPageState) {
        val m = model ?: return
        guard.tap(m.acceptsTaps, after = ::readWaitingReload) {
            screen.showPage(m.call())
            if (m.needsLoad) screen.showPage(runner.run { m.load() })
        }
    }

    fun previousMonth() = switchMonth { tapPreviousMonth() }

    fun nextMonth() = switchMonth { tapNextMonth() }

    /** A tap that reads first (the object is read again before the tap acts): runs only while the page takes taps and no such tap runs. */
    private fun go(call: ReconciliationPageModel.() -> Unit) {
        val m = model ?: return
        guard.tap(m.acceptsTaps, after = ::readWaitingReload) {
            runner.run { m.call() }
            screen.showPage(m.state)
        }
    }

    /** The tap on `edit`: the input dialog opens for an active object; an archived object shows its error and the page reloads (the model's scenarios). */
    fun edit(key: String) = go { tapEdit(key) }

    /** The tap on 建立調整紀錄: the adjustment dialog opens with the difference of now, or the page shows the error of the scenario and reloads. */
    fun adjust(key: String) = go { tapCreateAdjustment(key) }

    fun undo(key: String) = go { tapUndo(key) }

    /**
     * The end of a catch-up that made records: the page reads its month again, off the main thread. A reload that comes while an action
     * runs (the entry read, a tap, a month switch, the cancel write, an earlier reload) or while a dialog is open is never lost and never
     * stops that action: the model remembers it, and it is read once when the action ends or the dialog closes. Many asks give one read.
     */
    fun reloadAfterCatchUp() {
        val m = model ?: return
        m.askReload()
        readWaitingReload()
    }

    /** The end of an action: a reload that waits is read now, unless another action still runs or a dialog is open. */
    private fun readWaitingReload() {
        val m = model ?: return
        if (running || guard.working || !m.takeWaitingReload()) return
        guard.tap(accepts = true, after = ::readWaitingReload) {
            runner.run { m.reloadAfterCatchUp() }
            screen.showPage(m.state)
        }
    }

    /** Types in the field of the input dialog: the dialog shows the text again with its message and the state of 儲存. Nothing happens while the save runs. */
    fun setActual(text: String) {
        val m = model ?: return
        if (running) return // a write runs: the field takes no key until its result is drawn
        screen.showPage(m.setActualText(text))
    }

    /** 取消 of a dialog: the dialog closes, and a reload that waited behind it is read now. */
    private fun closeDialog(close: ReconciliationPageModel.() -> ReconciliationPageState) {
        val m = model ?: return
        screen.showPage(m.close())
        readWaitingReload()
    }

    fun cancelUndo() = closeDialog { dismissCancel() }

    fun cancelInput() = closeDialog { dismissInput() }

    fun cancelAdjust() = closeDialog { dismissAdjustment() }

    /**
     * The tap on 儲存, 確認 of the adjustment dialog, or 確認 of the cancel dialog: the model starts the write with its `begin` function (it
     * refuses a repeated tap, an empty field, or a message), the screen shows the mask, and then the write runs off the main thread.
     */
    private fun write(begin: ReconciliationPageModel.() -> Boolean, perform: ReconciliationPageModel.() -> ReconciliationPageState) {
        val m = model ?: return
        if (!m.begin()) return
        screen.showPage(m.state)
        running = true
        guard.launch(
            after = {
                running = false
                readWaitingReload()
            },
        ) {
            runner.run { m.perform() }
            screen.showPage(m.state) // the newest state of the model, never an older copy
        }
    }

    fun confirmUndo() = write({ beginUndo() }, { undo() })

    fun saveInput() = write({ beginSave() }, { save() })

    fun confirmAdjust() = write({ beginAdjust() }, { adjust() })

    fun handlers(onBack: () -> Unit): ReconciliationPageHandlers = ReconciliationPageHandlers(
        onBack = onBack,
        onPreviousMonth = ::previousMonth,
        onNextMonth = ::nextMonth,
        onEdit = ::edit,
        onAdjust = ::adjust,
        onUndo = ::undo,
        onCancelDialog = ::cancelUndo,
        onConfirmDialog = ::confirmUndo,
        onActualChange = ::setActual,
        onCancelInput = ::cancelInput,
        onSaveInput = ::saveInput,
        onCancelAdjust = ::cancelAdjust,
        onConfirmAdjust = ::confirmAdjust,
    )
}

/**
 * The reconciliation page (frames `stage-4 對帳 ...`, `stage-4 輸入實際金額 ...`, `stage-4 建立調整紀錄 ...`, `stage-4 取消對帳 ...`): the bar with the
 * back arrow and the title, under it the month switcher and the object cards, which scroll as one page; the open dialog above it. The page has no bottom bar. Every decision comes
 * from [ReconciliationPageModel] of `:shared`; this code draws its state and sends the taps to it. The page opens on the last month at each
 * entry: the model is made for this entry and [ReconciliationPageModel.open] runs once. A new [reload] key reads the selected month again
 * (the end of a catch-up that made records).
 */
@Composable
fun ReconciliationScreen(
    app: AppContainer,
    reload: Int,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val screen = remember { ReconciliationScreenState(reconciliationEntering(systemToday())) { text, isError -> latestOnMessage(text, isError) } }
    val actions = remember {
        ReconciliationScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
        )
    }

    LaunchedEffect(Unit) {
        actions.enter { app.db { ReconciliationPageModel(it.reconciliation, ::systemToday) } }
    }

    // A new reload key after the first composition is a catch-up that made records, or the end of a dialog that held it back: the
    // selected month is read again. An open dialog keeps its state (the model refuses), and the page does not go back to the last month.
    var seenReloadKey by remember { mutableIntStateOf(reload) }
    LaunchedEffect(reload) {
        if (reload == seenReloadKey) return@LaunchedEffect
        seenReloadKey = reload
        actions.reloadAfterCatchUp()
    }

    val state = screen.page
    ReconciliationPageContent(state, actions.handlers(onBack))
    ReportDialogOpen(reconciliationDialogOpen(state), onDialogChange)
}

/**
 * What the page draws for [state], and nothing else: the bar, the month switcher, the area under it, and the dialog that is open (the model
 * holds at most one). The state is the only input, so a change of it draws again.
 */
@Composable
internal fun ReconciliationPageContent(state: ReconciliationPageState, handlers: ReconciliationPageHandlers) {
    val parts = reconciliationPageParts(state)
    Column(Modifier.fillMaxSize()) {
        PageTopBar(parts.title, handlers.onBack)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(PAGE_PADDING),
            verticalArrangement = Arrangement.spacedBy(PAGE_GAP),
        ) {
            item(key = "switcher") { MonthSwitcher(parts.switcher, handlers.onPreviousMonth, handlers.onNextMonth) }
            when (parts.area) {
                // Frame 261:442: the loading card of every page, 128 high.
                ReconciliationArea.Loading -> item(key = "loading") { LoadingCard(LoadingSite.AccountList, margin = 0.dp) }
                ReconciliationArea.Rows -> items(state.rows, key = { it.key }) { row -> ObjectCard(row, handlers) }
                ReconciliationArea.Empty -> item(key = "empty") { EmptyTableCard(parts.emptyText.orEmpty()) }
                ReconciliationArea.Blank -> Unit
            }
        }
    }
    state.inputDialog?.let { InputDialogView(it, handlers) }
    state.adjustmentDialog?.let { AdjustmentDialogView(it, handlers) }
    state.cancelDialog?.let { CancelDialogView(it, handlers) }
}

/** The margin of the page content and the gap between its parts (frame node 260:8). */
private val PAGE_PADDING = 16.dp
private val PAGE_GAP = 16.dp

/** The switcher is 40 high, its parts 8 apart (frame node 260:9). */
private val SWITCHER_HEIGHT = 40.dp
private val SWITCHER_GAP = 8.dp

/** The opacity of the disabled `chevron_right` (frame node 261:359: the text colour at 0.38). */
private const val DISABLED_ICON_ALPHA = 0.38f

/**
 * The month switcher (frames 260:9, 261:358): `chevron_left`, the month, and `chevron_right`, centred. The icons are 40 x 40 buttons with a
 * title that a press-and-hold shows; a disabled `chevron_right` shows no title and takes no tap.
 */
@Composable
private fun MonthSwitcher(parts: ReconciliationSwitcherParts, onPrevious: () -> Unit, onNext: () -> Unit) {
    DrawnControlSizes {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SWITCHER_HEIGHT),
            Arrangement.spacedBy(SWITCHER_GAP, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) {
            SwitcherArrow(TealFinanceIcons.ChevronLeft, parts.previousTitle, onPrevious)
            Text(parts.monthText, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, softWrap = false)
            val nextTitle = parts.nextTitle
            if (nextTitle != null) {
                SwitcherArrow(TealFinanceIcons.ChevronRight, nextTitle, onNext)
            } else {
                Box(Modifier.size(SWITCHER_HEIGHT).semantics { role = Role.Button; disabled() }, contentAlignment = Alignment.Center) {
                    Icon(
                        TealFinanceIcons.ChevronRight,
                        contentDescription = null,
                        Modifier.size(ICON_SIZE),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ICON_ALPHA),
                    )
                }
            }
        }
    }
}

private val ICON_SIZE = 24.dp

/** An arrow of the switcher: a tap switches, a press-and-hold shows its [title]. */
@Composable
private fun SwitcherArrow(icon: ImageVector, title: String, onClick: () -> Unit) {
    TooltipOnLongPress(title, onClick = onClick) { trigger ->
        Box(Modifier.minimumInteractiveComponentSize().size(SWITCHER_HEIGHT).clip(CircleShape).then(trigger), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = title, Modifier.size(ICON_SIZE))
        }
    }
}

/** The card of an empty table (frame node 261:475): 80 high, the text muted and centred. */
@Composable
private fun EmptyTableCard(text: String) {
    Box(Modifier.cardModifier().heightIn(min = EMPTY_CARD_HEIGHT).padding(CARD_PADDING), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}

private val EMPTY_CARD_HEIGHT = 80.dp

/** The space between the edge of a card and its content: 16 and the 1 dp border, which the frame counts in (frame node 260:17), as the card page does. */
private val CARD_PADDING = 17.dp

/** The gap between the parts of a card (frame node 260:17). */
private val CARD_GAP = 8.dp

/** The status tag is 24 high with its border (frame node 260:22). */
private val STATUS_TAG_HEIGHT = 24.dp

/** The height of the button 建立調整紀錄 and its horizontal padding (frame node 260:68). */
private val ADJUST_BUTTON_HEIGHT = 36.dp
private val ADJUST_BUTTON_PADDING = 16.dp

/** The space between the lines of the data block (frame node 260:24), and between a label and its value (frame node 260:25). */
private val DATA_ROW_GAP = 4.dp
private val DATA_COLUMN_GAP = 8.dp

/** The line boxes of a label (12, line 18: frame node 260:26) and of a value (14, line 21: frame node 260:27); the hint takes the line of a label. */
private val LABEL_LINE = 18.dp
private val VALUE_LINE = 21.dp

/** The label column is at least 64 wide (frame node 260:26) and takes the width of its longest label when the system font is larger. */
private val LABEL_MIN_WIDTH = 64.dp

/**
 * One object as a card (frames 260:17, 261:208): the name with its second line and the status tag, the data rows, and at the bottom the
 * button 建立調整紀錄 (when the model gives it) with the action icon at the end. The name ends with an ellipsis and its tooltip is the whole name.
 */
@Composable
private fun ObjectCard(item: ReconciliationRowItem, handlers: ReconciliationPageHandlers) {
    val content = reconciliationCardContent(item)
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.cardModifier().padding(CARD_PADDING), Arrangement.spacedBy(CARD_GAP)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(CARD_GAP), Alignment.Top) {
            // The tooltip box ignores a weight on itself, so the name column takes what the tag leaves in a box of its own.
            Box(Modifier.weight(1f)) {
                TooltipOnLongPress(content.nameTooltip, Modifier.fillMaxWidth()) { trigger ->
                    Column(trigger.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NAME_LINE_GAP)) {
                        Text(
                            content.name,
                            Modifier.lineBox(NAME_LINE),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(content.kindText, Modifier.lineBox(KIND_LINE), style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(scheme))
                    }
                }
            }
            OutlineTag(content.statusText, reconciliationStatusColors(content.reconciled, scheme), Modifier.heightIn(min = STATUS_TAG_HEIGHT))
        }
        DataRows(content.rows)
        CardActions(content, item.key, handlers)
    }
}

private val NAME_LINE = 24.dp
private val NAME_LINE_GAP = 2.dp
private val KIND_LINE = 18.dp

/**
 * The data block of a card (frame node 260:24): rows 4 apart, the label column as wide as the widest label (at least 64) and the values
 * after it, 8 away. A value that is too wide for its line wraps; the hint has no label, so it starts in the column of the values.
 */
@Composable
private fun DataRows(rows: List<ReconciliationDataRow>) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val secondary = tealFinanceSecondaryTextColor(scheme)
    Layout(
        content = {
            rows.forEach { row ->
                when (row) {
                    is ReconciliationDataRow.Value -> {
                        Text(row.label, Modifier.lineBox(LABEL_LINE), style = MaterialTheme.typography.bodySmall, color = secondary)
                        Text(
                            row.value,
                            Modifier.lineBox(VALUE_LINE),
                            style = MaterialTheme.typography.bodyMedium.let {
                                if (row.role == ReconciliationValueRole.Normal) it else it.copy(fontWeight = FontWeight.Bold)
                            },
                            color = reconciliationValueColor(row.role, scheme, extra),
                        )
                    }
                    is ReconciliationDataRow.Hint -> {
                        Box(Modifier)
                        Text(row.text, Modifier.lineBox(LABEL_LINE), style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val columnGap = DATA_COLUMN_GAP.roundToPx()
        val rowGap = DATA_ROW_GAP.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val widest = rows.indices.maxOfOrNull { measurables[it * 2].maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val labelWidth = maxOf(LABEL_MIN_WIDTH.roundToPx(), widest).coerceAtMost(constraints.maxWidth / 2)
        val valueWidth = (constraints.maxWidth - labelWidth - columnGap).coerceAtLeast(0)
        val placeables = rows.indices.map { i ->
            measurables[i * 2].measure(loose.copy(minWidth = labelWidth, maxWidth = labelWidth)) to
                measurables[i * 2 + 1].measure(loose.copy(maxWidth = valueWidth))
        }
        val height = placeables.sumOf { (label, value) -> maxOf(label.height, value.height) } + rowGap * (rows.size - 1).coerceAtLeast(0)
        layout(constraints.maxWidth, height) {
            var y = 0
            placeables.forEach { (label, value) ->
                label.place(0, y)
                value.place(labelWidth + columnGap, y)
                y += maxOf(label.height, value.height) + rowGap
            }
        }
    }
}

/**
 * The action row at the bottom of a card (frame nodes 260:40, 260:67): the button 建立調整紀錄 at the start when the model gives it, and the
 * icon of the row action at the end, 40 x 40. A card with no button holds only the icon, at the end.
 */
@Composable
private fun CardActions(content: ReconciliationCardContent, key: String, handlers: ReconciliationPageHandlers) {
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    DrawnControlSizes {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val label = content.adjustmentLabel
            if (label != null) AdjustmentButton(label) { handlers.onAdjust(key) } else Box(Modifier)
            content.icon?.let { action ->
                IconButton(
                    onClick = { if (action == ReconciliationAction.UNDO) handlers.onUndo(key) else handlers.onEdit(key) },
                    Modifier.size(ACTION_ICON_BUTTON),
                ) {
                    Icon(
                        if (action == ReconciliationAction.UNDO) TealFinanceIcons.Undo else TealFinanceIcons.Edit,
                        contentDescription = action.label,
                        tint = secondary,
                    )
                }
            }
        }
    }
}

private val ACTION_ICON_BUTTON = 40.dp

/** The button 建立調整紀錄: an outlined pill 36 high with the accent label (frame node 260:68); its touch target is 48 high. */
@Composable
private fun AdjustmentButton(label: String, onClick: () -> Unit) {
    val shape = TealFinancePillShape
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = ADJUST_BUTTON_HEIGHT)
            .clip(shape)
            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ADJUST_BUTTON_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
    }
}

/** The space between the lines of the book amount block: the label and its value (frame node 262:5). */
private val BOOK_LINE_GAP = 2.dp

/** The line boxes of the label (12, line 18: frame node 262:6) and of the value (16, line 24: frame node 262:7) of the book amount. */
private val BOOK_LABEL_LINE = 18.dp

/** The book amount of the input dialog, read only (frame node 262:5): a small muted label over the value in the text colour. */
@Composable
private fun BookAmountBlock(label: String, value: String) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(BOOK_LINE_GAP)) {
        Text(label, Modifier.lineBox(BOOK_LABEL_LINE), style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        Text(value, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The input dialog of the actual amount, size S (frames `stage-4 輸入實際金額 Dialog ...`): the title, the object and month in the muted colour,
 * the book amount, and the field of the amount with the label of its object kind; 取消 and 儲存 under it. The field opens with the focus (the frames
 * draw its accent border and label). While the save runs, a mask covers the whole dialog with the spinner and the text 儲存中. Everything drawn
 * comes from [reconciliationInputParts]; a failed save keeps the dialog and its input, and the message goes to the snackbar of the app.
 */
@Composable
private fun InputDialogView(dialog: ReconciliationInputDialog, handlers: ReconciliationPageHandlers) {
    val parts = reconciliationInputParts(dialog)
    val focus = remember { FocusRequester() }
    DialogFrame(
        title = parts.title,
        saving = parts.maskText != null,
        savingLabel = parts.maskText,
        savingLayer = LayerKind.ReconciliationDialog,
        onDismiss = handlers.onCancelInput,
        actions = {
            DialogCancelButton(parts.cancelLabel, parts.buttonLook, DialogKind.InputDialog, handlers.onCancelInput)
            SaveButton(parts.saveLook, handlers.onSaveInput)
        },
    ) {
        Text(parts.objectLine, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        BookAmountBlock(parts.bookLabel, parts.bookLine)
        FormTextField(
            value = parts.value,
            onValueChange = handlers.onActualChange,
            label = parts.fieldLabel,
            placeholder = parts.placeholder,
            error = parts.error,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (parts.keyboard == ReconciliationAmountKeyboard.Integer) KeyboardType.Number else KeyboardType.Decimal,
            ),
            valueTransformation = SignedThousandsSeparatorTransformation,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT,
            focusRequester = focus,
        )
        // The effect runs in the window of the dialog after the field is attached, so the focus request finds it.
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

/**
 * The adjustment dialog, size S (frames `stage-4 建立調整紀錄 Dialog ...`): the title and the body of the account or the card, 取消 and 確認 under
 * it. While the create runs, a mask covers the whole dialog with the spinner and the text 處理中. A failed create keeps the dialog; the message
 * goes to the snackbar of the app.
 */
@Composable
private fun AdjustmentDialogView(dialog: ReconciliationAdjustmentDialog, handlers: ReconciliationPageHandlers) {
    val parts = reconciliationAdjustmentParts(dialog)
    BodyDialog(
        title = parts.title,
        body = parts.body,
        cancelLabel = parts.cancelLabel,
        confirmLabel = parts.confirmLabel,
        look = parts.buttonLook,
        maskText = parts.maskText,
        onCancel = handlers.onCancelAdjust,
        onConfirm = handlers.onConfirmAdjust,
    )
}

/**
 * The cancel dialog, size S (frames 264:880, 264:976, 264:1072): the texts and the look of the buttons come from [dialog]. While the write
 * runs, a mask covers the whole dialog with the spinner and the text 處理中.
 */
@Composable
private fun CancelDialogView(dialog: ReconciliationCancelDialog, handlers: ReconciliationPageHandlers) {
    BodyDialog(
        title = dialog.title,
        body = dialog.body,
        cancelLabel = dialog.cancelLabel,
        confirmLabel = dialog.confirmLabel,
        look = dialog.buttonLook,
        maskText = if (dialog.saving) ReconciliationScreenTexts.PROCESSING else null,
        onCancel = handlers.onCancelDialog,
        onConfirm = handlers.onConfirmDialog,
    )
}

/**
 * The size S dialog of this page with one body text, 取消 and 確認 under it: both the adjustment dialog and the cancel dialog draw it. A
 * [maskText] that is not null covers the whole dialog with the spinner and that text.
 */
@Composable
private fun BodyDialog(
    title: String,
    body: String,
    cancelLabel: String,
    confirmLabel: String,
    look: DialogButtonLook,
    maskText: String?,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    DialogFrame(
        title = title,
        saving = maskText != null,
        savingLabel = maskText,
        savingLayer = LayerKind.ReconciliationDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(cancelLabel, look, DialogKind.ArchiveAccount, onCancel)
            DialogConfirmButton(confirmLabel, look, DialogKind.ArchiveAccount, onConfirm)
        },
    ) {
        Text(body, style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography), color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme))
    }
}
