package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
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
import com.accountingapp.app.theme.tealFinanceBudgetSummaryAutoSize
import com.accountingapp.app.theme.tealFinanceStatValueTextStyle
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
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
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.recurring.RecurringBar
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRingPart
import com.accountingapp.domain.recurring.RecurringStats
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.RecurringAction
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.FormCancelResult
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
import com.accountingapp.presentation.RecurringSaveRequest
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.PickForm
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE

/**
 * The 週期紀錄 page: the totals, the four charts, and the rules as cards, with pause, resume, edit, and delete. Every decision (figures, rows,
 * messages, the mask, the dialog) comes from [RecurringListModel]; this code draws its state ([RecurringListPage]) and sends the taps to it.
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
                RecurringListModel(it.recurring, it.accounts, it.categories, ::systemToday, app.recurringListMemory, cards = it.cards)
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
        RecurringListPage(
            state = state,
            onAdd = onAdd,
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
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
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

/** The texts that the page draws and that `:shared` does not hold: the titles of the four charts (frame nodes 240:157, 240:168, 240:179, 240:206). */
internal object RecurringListTexts {
    const val MONTHLY_BARS = "每月收入與支出"
    const val YEARLY_BARS = "每年收入與支出"
    const val EXPENSE_RING = "支出規則佔比"
    const val INCOME_RING = "收入規則佔比"

    /** The description of a ring for a screen reader and for a test; the ring is not a control that has a text. */
    const val RING_DESCRIPTION = "環形圖"
}

/** The parts of the page below the button 新增週期紀錄, in the order that the frames draw them (週期紀錄-清單.md 情境 載入). */
internal enum class RecurringListSection {
    LoadingTotals, LoadingCharts, LoadingRules, Totals, MonthlyBars, YearlyBars, ExpenseRing, IncomeRing, Rules, NoRules,
}

/**
 * The parts that the page draws for [state]. While it loads: one loading card for the totals, one for the charts, one for the rules (frame
 * `stage-4 週期紀錄 清單 載入中 統計圖表與清單`). After a read that has figures: the totals and the four charts, then the rules, or the message of no
 * rule. After a failed first read, nothing (the totals, the charts, and the rows are blank).
 */
internal fun recurringListSections(state: RecurringListState): List<RecurringListSection> {
    if (state.loading) return listOf(RecurringListSection.LoadingTotals, RecurringListSection.LoadingCharts, RecurringListSection.LoadingRules)
    return buildList {
        if (state.stats != null) {
            addAll(
                listOf(
                    RecurringListSection.Totals, RecurringListSection.MonthlyBars, RecurringListSection.YearlyBars,
                    RecurringListSection.ExpenseRing, RecurringListSection.IncomeRing,
                ),
            )
        }
        if (state.emptyText != null) add(RecurringListSection.NoRules) else if (state.rows.isNotEmpty()) add(RecurringListSection.Rules)
    }
}

/** The bars of a pair of totals as `:shared` gives them (income, then expense): the first is green, the second red. */
internal fun recurringBars(bars: List<RecurringBar>): List<ChartBar> = bars.mapIndexed { index, bar ->
    ChartBar(bar.name, bar.amountText, bar.amount, if (index == 0) ChartBarKind.Income else ChartBarKind.Expense, bar.tapText)
}

/** The parts of a ring as `:shared` gives them; the arc of a part follows its amount. */
internal fun recurringParts(parts: List<RecurringRingPart>): List<ChartPart> =
    parts.map { ChartPart(it.name, it.amountText, it.shareText, it.amount, it.isOther, it.tapText) }

/** The chart whose detail shows, and the bar or the part that it shows. */
internal data class RecurringChartSelection(val chart: RecurringListSection, val index: Int)

/**
 * The page 週期紀錄 below the top bar: the button 新增週期紀錄, the totals, the four charts, and the rules, and the mask of an action over all of it. It
 * draws [state] and sends the taps out. A tap on a bar or on a part of a ring shows its detail; a tap anywhere else closes it, and so does a change of
 * the figures.
 */
@Composable
internal fun RecurringListPage(
    state: RecurringListState,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selection = remember(state.stats) { mutableStateOf<RecurringChartSelection?>(null) }
    val close = remember(selection) { { selection.value = null } }
    Box(modifier) {
        Column(Modifier.fillMaxSize().padding(16.dp).onAnyTap(close), Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth().height(40.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Icon(TealFinanceIcons.Add, contentDescription = null, Modifier.size(24.dp))
                Text("新增週期紀錄", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
            }
            RuleList(state, selection.value, { selection.value = it }, onEdit, onPause, onResume, onDelete)
        }
        if (state.busy) SavingLayer(savingLayerOf(LayerKind.RecurringList))
    }
}

@Composable
private fun RuleList(
    state: RecurringListState,
    selection: RecurringChartSelection?,
    onSelect: (RecurringChartSelection?) -> Unit,
    onEdit: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val stats = state.stats
    fun selectedOf(chart: RecurringListSection): Int? = selection?.takeIf { it.chart == chart }?.index
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        recurringListSections(state).forEach { section ->
            when (section) {
                RecurringListSection.LoadingTotals, RecurringListSection.LoadingCharts, RecurringListSection.LoadingRules ->
                    item(key = section) { LoadingCard(LoadingSite.RecurringList, margin = 0.dp) }
                RecurringListSection.Totals -> if (stats != null) item(key = section) { TotalsCard(stats) }
                RecurringListSection.MonthlyBars -> if (stats != null) item(key = section) {
                    BarChartCard(
                        RecurringListTexts.MONTHLY_BARS, recurringBars(stats.monthlyBars), stats.barsEmptyText, selectedOf(section),
                        onTap = { onSelect(RecurringChartSelection(section, it)) },
                    )
                }
                RecurringListSection.YearlyBars -> if (stats != null) item(key = section) {
                    BarChartCard(
                        RecurringListTexts.YEARLY_BARS, recurringBars(stats.yearlyBars), stats.barsEmptyText, selectedOf(section),
                        onTap = { onSelect(RecurringChartSelection(section, it)) },
                    )
                }
                RecurringListSection.ExpenseRing -> if (stats != null) item(key = section) {
                    RingChartCard(
                        RecurringListTexts.EXPENSE_RING, recurringParts(stats.expenseParts), stats.monthlyBars[1].name, stats.monthlyExpenseText,
                        stats.expenseEmptyText, selectedOf(section), { index -> onSelect(index?.let { RecurringChartSelection(section, it) }) },
                        RecurringListTexts.RING_DESCRIPTION,
                    )
                }
                RecurringListSection.IncomeRing -> if (stats != null) item(key = section) {
                    RingChartCard(
                        RecurringListTexts.INCOME_RING, recurringParts(stats.incomeParts), stats.monthlyBars[0].name, stats.monthlyIncomeText,
                        stats.incomeEmptyText, selectedOf(section), { index -> onSelect(index?.let { RecurringChartSelection(section, it) }) },
                        RecurringListTexts.RING_DESCRIPTION,
                    )
                }
                RecurringListSection.NoRules -> item(key = section) {
                    // 71 high, the text line 21 at 25 below the card top (frame 40:27).
                    TableMessageCard(TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL) {
                        Text(
                            state.emptyText.orEmpty(),
                            Modifier.lineBox(TEAL_FINANCE_RULE_VALUE_ROW),
                            style = MaterialTheme.typography.bodyMedium,
                            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                        )
                    }
                }
                RecurringListSection.Rules -> items(state.rows, key = { it.id }) { row ->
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
}

/**
 * The four totals: 每月收入 and 每月支出 in the first row, 每年收入 and 每年支出 in the second, each a label of 12 and a figure of 20 Bold, green for
 * income and red for expense (frame node 240:141: padding 16, rows 16 apart, columns 16 apart). The texts come from [RecurringStats].
 */
@Composable
private fun TotalsCard(stats: RecurringStats) {
    val monthly = stats.monthlyBars
    val yearly = stats.yearlyBars
    val income = MaterialTheme.extraColors.success
    val expense = MaterialTheme.colorScheme.error
    val cells = listOf(
        Triple(monthly[0].name, stats.monthlyIncomeText, income),
        Triple(monthly[1].name, stats.monthlyExpenseText, expense),
        Triple(yearly[0].name, stats.yearlyIncomeText, income),
        Triple(yearly[1].name, stats.yearlyExpenseText, expense),
    )
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(17.dp)) {
            // Two figures in a row as the frame draws them; when a figure is too long for its half of the row (a large system font, a huge amount)
            // each figure has a row of its own, so that no figure is cut.
            val sideBySide = textsFitSideBySide(cells.map { it.second }, tealFinanceStatValueTextStyle(MaterialTheme.typography), (maxWidth - 16.dp) / 2)
            if (sideBySide) {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                    cells.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                            pair.forEach { (label, value, color) -> TotalCell(label, value, color, Modifier.weight(1f)) }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                    cells.forEach { (label, value, color) -> TotalCell(label, value, color, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

/** One total: a label of 12 with a line of 14 and a figure of 20 Bold with a line of 24, 2 apart. A figure that is wider than its column is drawn smaller, whole, on one line. */
@Composable
private fun TotalCell(label: String, value: String, color: Color, modifier: Modifier) {
    val valueStyle = tealFinanceStatValueTextStyle(MaterialTheme.typography)
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            Modifier.lineBox(14.dp),
            style = MaterialTheme.typography.bodySmall,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value,
            Modifier.lineBox(24.dp),
            style = valueStyle,
            color = color,
            maxLines = 1,
            autoSize = tealFinanceBudgetSummaryAutoSize(valueStyle),
        )
    }
}

/**
 * One rule: type, amount and state as the title, the details as rows, the action icons on the right. The card is 203 high with one reason line (224 with
 * two): padding 13, title row 27, six rows of 21 and 4 apart, the reason lines of 21 (frame nodes 240:222 to 240:243: 帳戶, 分類, 週期, 起始日, 備註, 說明).
 */
@Composable
private fun RuleCard(row: RecurringRowItem, onAction: (RecurringAction) -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL, bottom = TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL),
            Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_RULE_ROW_GAP)) {
                // A press-and-hold on the amount shows the full amount (週期紀錄-清單.md 資料表格 金額: 提示 完整金額); the amount is cut with … when it is too long (frame 111:2).
                TooltipOnLongPress(row.amountTooltip, Modifier.fillMaxWidth()) { trigger ->
                    RuleTitleRow(
                        type = { Text(row.typeText, Modifier.lineBox(TEAL_FINANCE_RULE_TYPE_LINE), style = MaterialTheme.typography.titleSmall) },
                        amount = {
                            Text(
                                row.amountText,
                                Modifier.lineBox(TEAL_FINANCE_RULE_AMOUNT_LINE).then(trigger),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tealFinanceAmountColor(row.type, MaterialTheme.colorScheme, MaterialTheme.extraColors),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        tag = { StateTag(row.stateText, if (row.actions.contains(RecurringAction.PAUSE)) MaterialTheme.colorScheme.primary else muted) },
                    )
                }
                DetailRow("帳戶") { DetailText(row.accountText, singleLine = true) }
                DetailRow("分類") { DetailText(row.categoryText, singleLine = true) }
                DetailRow("週期") { DetailText(row.periodText) }
                DetailRow("起始日") { DetailText(row.startDateText) }
                // 備註 is one line, cut with … when it is too long; a press-and-hold shows the whole note (週期紀錄-清單.md 資料表格 備註: 提示 完整備註).
                DetailRow("備註") {
                    TooltipOnLongPress(row.noteTooltip, Modifier.fillMaxWidth()) { trigger ->
                        DetailText(row.noteText, singleLine = true, modifier = trigger)
                    }
                }
                // The reasons are plain text of 14, one per line, as every other row of the card (frame nodes 240:243, 240:743); the placeholder - is the same.
                DetailRow("說明") {
                    Column(Modifier.fillMaxWidth()) {
                        row.reasonLines.forEach { DetailText(it) }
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

/** Where the state chip and the amount go in the title row of a rule card (frames 110:983 and 111:2). */
internal enum class RuleTitleShape {
    /** Type, amount, and chip on one line. */
    OneLine,

    /** The amount does not leave room for the chip: the chip goes under the type, at the left edge (frame 110:983). */
    TagBelow,

    /** The amount does not even fit beside the type: it is cut with … and the chip stays on the line (frame 111:2). */
    AmountCut,
}

/** The shape of the title row from the widths of its parts in pixels: [available] is the row, [gap] the space between two parts. */
internal fun ruleTitleShape(available: Int, type: Int, amount: Int, tag: Int, gap: Int): RuleTitleShape = when {
    type + gap + amount + gap + tag <= available -> RuleTitleShape.OneLine
    type + gap + amount <= available -> RuleTitleShape.TagBelow
    else -> RuleTitleShape.AmountCut
}

/** The width that a cut amount keeps: what the type, the chip, and the two gaps leave of the row. */
internal fun ruleAmountCutWidth(available: Int, type: Int, tag: Int, gap: Int): Int = (available - type - tag - 2 * gap).coerceAtLeast(0)

/**
 * The title row of a rule card: [type], [amount], and [tag], 8 apart and centred in the line. The shape comes from [ruleTitleShape]:
 * the chip wraps under the type when it does not fit, and an amount that is too long for its line is cut with an ellipsis.
 */
@Composable
private fun RuleTitleRow(type: @Composable () -> Unit, amount: @Composable () -> Unit, tag: @Composable () -> Unit) {
    Layout(
        content = {
            type()
            amount()
            tag()
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_RULE_TITLE_ROW),
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val available = constraints.maxWidth
        val (typeBox, amountBox, tagBox) = measurables
        val typePlaceable = typeBox.measure(Constraints())
        val tagPlaceable = tagBox.measure(Constraints())
        val shape = ruleTitleShape(available, typePlaceable.width, amountBox.maxIntrinsicWidth(Constraints.Infinity), tagPlaceable.width, gap)
        val amountPlaceable = amountBox.measure(
            if (shape == RuleTitleShape.AmountCut) {
                Constraints(maxWidth = ruleAmountCutWidth(available, typePlaceable.width, tagPlaceable.width, gap))
            } else {
                Constraints()
            },
        )
        val line = maxOf(typePlaceable.height, amountPlaceable.height, if (shape == RuleTitleShape.TagBelow) 0 else tagPlaceable.height)
        val height = (if (shape == RuleTitleShape.TagBelow) line + tagPlaceable.height else line).coerceAtLeast(constraints.minHeight)
        layout(available, height) {
            val amountX = typePlaceable.width + gap
            typePlaceable.placeRelative(0, (line - typePlaceable.height) / 2)
            amountPlaceable.placeRelative(amountX, (line - amountPlaceable.height) / 2)
            if (shape == RuleTitleShape.TagBelow) {
                tagPlaceable.placeRelative(0, line)
            } else {
                tagPlaceable.placeRelative(amountX + amountPlaceable.width + gap, (line - tagPlaceable.height) / 2)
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

/** The width of the label column of a rule card, in characters of the label text: 4 x 12 = 48 at font scale 1.0. */
private const val RULE_LABEL_CHARACTERS = 4

@Composable
private fun DetailRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text(
            label,
            // 48 at font scale 1.0 (frames 40:60 to 40:72): four characters of the label, so 起始日 stays on one line with a large system font.
            Modifier.width(with(LocalDensity.current) { MaterialTheme.typography.bodySmall.fontSize.toDp() } * RULE_LABEL_CHARACTERS).lineBox(TEAL_FINANCE_RULE_LABEL_LINE),
            style = MaterialTheme.typography.bodySmall,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
        // Every value row is 21 high for any text (frames 240:229 to 240:241); the 說明 row is as high as its lines (42 for two reason lines).
        Box(Modifier.weight(1f).heightIn(min = TEAL_FINANCE_RULE_VALUE_ROW)) { value() }
    }
}

@Composable
private fun DetailText(
    text: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    line: Dp = TEAL_FINANCE_RULE_VALUE_ROW,
) {
    Text(
        text,
        modifier.lineBox(line),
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
 * What the rule form screen draws: the [RecurringFormView] that the model hands out. The model is a plain object that Compose cannot
 * observe, so [publish] takes a new immutable view after every call of the model into a `mutableStateOf` value; the composables get
 * that value, so Compose compares it and redraws what changed (a view that is equal draws nothing). The steps "call the model, then
 * show its state" are functions of this class, so a test runs the same steps as the screen.
 */
internal class RecurringFormScreenState {
    var view by mutableStateOf<RecurringFormView?>(null)
        private set

    /**
     * The message of a failed save that the form draws in a box above its fields (frame `stage-4 週期紀錄 新增 儲存失敗 信用卡已封存`); null
     * when there is none. A new edit or a new save takes it away. The other failures of a save go to the snackbar ([recurringStayShowsInBox]).
     */
    var saveFailure by mutableStateOf<String?>(null)
        private set

    fun publish(model: RecurringFormModel?) {
        view = model?.view()
    }

    /** One edit of the form by the user: the box of a failed save goes away, then the new view goes to the screen. */
    fun edited(model: RecurringFormModel?) {
        saveFailure = null
        publish(model)
    }

    /** One edit of the form: the model changes, then its new view goes to the screen. */
    fun edit(model: RecurringFormModel, edit: RecurringFormModel.() -> Unit) {
        model.edit()
        edited(model)
    }

    /** The tap on 儲存: the mask covers the form (the view says so) and an earlier box goes away. Null when nothing starts. */
    fun beginSave(model: RecurringFormModel): RecurringSaveRequest? {
        val request = model.beginSave() ?: return null
        saveFailure = null
        publish(model)
        return request
    }

    /**
     * The end of a save: the model applies [outcome], the mask ends, and the result tells the screen what to do. A save that ended leaves the
     * form for the list with a message; a failure that stays shows its message in the box, or gives it to the snackbar.
     */
    fun finishSave(model: RecurringFormModel, outcome: RecurringSaveOutcome): RecurringSaveEnd {
        val result = model.finishSave(outcome)
        publish(model)
        return when (result) {
            is RecurringSaveOutcome.Saved -> RecurringSaveEnd.Done(result.message, error = false)
            is RecurringSaveOutcome.GoBack -> RecurringSaveEnd.Done(result.message, error = true)
            is RecurringSaveOutcome.Stay -> if (recurringStayShowsInBox(result)) {
                saveFailure = result.message
                RecurringSaveEnd.Stay(snackbar = null)
            } else {
                RecurringSaveEnd.Stay(snackbar = result.message)
            }
        }
    }

    /**
     * The tap on 取得匯率: the button loads and the account fields and 儲存 are off (the view says so) until the source answers; then
     * the rate (or the message of the failure) shows. The request itself waits off the main thread and ends in 15 seconds
     * ([RecurringFormModel.performFetchRate]). False when nothing starts (no rate field, a fetch or a save runs, a dialog is open).
     */
    suspend fun fetchRate(model: RecurringFormModel): Boolean {
        val request = model.beginFetchRate() ?: return false
        publish(model)
        try {
            val result = model.performFetchRate(request)
            model.finishFetchRate(request, result)
        } finally {
            publish(model)
        }
        return true
    }
}

/**
 * The tap on 儲存: the mask, the write in [runner] (off the main thread), and what follows. A save that ended leaves the form through [onDone];
 * a failure that stays gives its message to [onMessage] (the snackbar) or to the box of [screen]. A test runs the same steps with an inline runner.
 */
internal class RecurringFormSave(
    private val screen: RecurringFormScreenState,
    private val scope: CoroutineScope,
    private val runner: BlockingRunner,
    private val onDone: (String?, Boolean) -> Unit,
    private val onMessage: (String, Boolean) -> Unit,
) {
    fun save(model: RecurringFormModel) {
        val request = screen.beginSave(model) ?: return
        scope.launch {
            val outcome = try {
                runner.run { model.performSave(request) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                model.saveFailedOutcome()
            }
            when (val end = screen.finishSave(model, outcome)) {
                is RecurringSaveEnd.Done -> onDone(end.message, end.error)
                is RecurringSaveEnd.Stay -> end.snackbar?.let { onMessage(it, true) }
            }
        }
    }
}

/** What the screen does when a save ends. */
internal sealed class RecurringSaveEnd {
    /** The form leaves for the list and the list shows [message] (as an error when [error]). */
    data class Done(val message: String, val error: Boolean) : RecurringSaveEnd()

    /** The form stays open; [snackbar] is the message for the snackbar, or null when the form draws it in its box. */
    data class Stay(val snackbar: String?) : RecurringSaveEnd()
}

/**
 * The code that stands before the fee inside the field: the code of a foreign source account, once a fee is typed. An empty fee draws its
 * placeholder alone (frame `stage-4 週期紀錄 新增 轉帳 同一種外幣 手續費空白 不顯示匯率`, node 237:599).
 */
internal fun recurringFeePrefix(view: RecurringFormView): String? = view.feePrefix.takeIf { view.form.feeText.isNotEmpty() }

/**
 * True for the failure that frame `stage-4 週期紀錄 新增 儲存失敗 信用卡已封存` draws as a box above the form: the card that was archived since the
 * choice (the save clears 付款方式). The other failures of a save keep the snackbar of the stage-3 frames.
 */
internal fun recurringStayShowsInBox(stay: RecurringSaveOutcome.Stay): Boolean = RecurringField.PaymentMethod in stay.clear

/** The rows of the rule form. The order that the form draws them is set by [recurringFormRows] (frames 108:2, 110:2, 110:311, 235:2, 236:151, 237:296), not by this order. */
internal enum class RecurringFormRow {
    OptionsError, FetchError, Type, Amount, Account, ToAccount, Category, Rate, FetchRate, AmountIn, Period, StartDate, Note,
    SaveFailure, PaymentMethod, ConsumptionCurrency, Credited, Fee, Interval,
}

/**
 * The rows that the form draws, in order: the boxes (the message of a failed save, a failed read of the options, then a failed 取得匯率), 類型,
 * 金額, the account (a transfer: both accounts, else the account, the payment method and the consumption currency of a card, and the
 * category), the rate with 取得匯率 when it shows, 入帳金額 of a foreign card, 轉入金額 when it shows, 手續費 of a transfer, 週期, 間隔天數 of 每 N 天,
 * 起始日, 備註.
 */
internal fun recurringFormRows(
    showsToAccount: Boolean,
    showsRate: Boolean,
    showsAmountIn: Boolean,
    optionsError: String?,
    fetchError: String?,
    showsPaymentMethod: Boolean = false,
    showsConsumptionCurrency: Boolean = false,
    showsCredited: Boolean = false,
    showsFee: Boolean = false,
    showsInterval: Boolean = false,
    saveFailure: String? = null,
): List<RecurringFormRow> = buildList {
    if (saveFailure != null) add(RecurringFormRow.SaveFailure)
    if (optionsError != null) add(RecurringFormRow.OptionsError)
    if (fetchError != null) add(RecurringFormRow.FetchError)
    add(RecurringFormRow.Type)
    add(RecurringFormRow.Amount)
    add(RecurringFormRow.Account)
    if (showsPaymentMethod) add(RecurringFormRow.PaymentMethod)
    if (showsConsumptionCurrency) add(RecurringFormRow.ConsumptionCurrency)
    add(if (showsToAccount) RecurringFormRow.ToAccount else RecurringFormRow.Category)
    if (showsRate) {
        add(RecurringFormRow.Rate)
        add(RecurringFormRow.FetchRate)
    }
    if (showsCredited) add(RecurringFormRow.Credited)
    if (showsAmountIn) add(RecurringFormRow.AmountIn)
    if (showsFee) add(RecurringFormRow.Fee)
    add(RecurringFormRow.Period)
    if (showsInterval) add(RecurringFormRow.Interval)
    add(RecurringFormRow.StartDate)
    add(RecurringFormRow.Note)
}

/**
 * Draws [content] for each of [rows]. The state of what [content] draws (the focus and the keyboard of the rate field) follows the
 * row, not its position: when the failure box of 取得匯率 goes away at the first edit of the rate, the rows after it keep their
 * own state. The key is fixed here, so a test of this function tests the key that the form gets. It is inline so that [content]
 * keeps the scope of the column that it is drawn in.
 */
@Composable
internal inline fun RecurringFormRowsKeyed(rows: List<RecurringFormRow>, content: @Composable (RecurringFormRow) -> Unit) {
    rows.forEach { row -> key(row) { content(row) } }
}

internal fun recurringFormRows(view: RecurringFormView, saveFailure: String? = null): List<RecurringFormRow> =
    recurringFormRows(
        view.showsToAccount, view.showsRate, view.showsAmountIn, view.optionsError, view.fetchError,
        showsPaymentMethod = view.showsPaymentMethod,
        showsConsumptionCurrency = view.showsConsumptionCurrency,
        showsCredited = view.showsCredited,
        showsFee = view.showsFee,
        showsInterval = view.showsInterval,
        saveFailure = saveFailure,
    )

/**
 * The add and edit form of a recurring rule. Every decision (field options, hints, messages, save scenarios, the
 * discard dialog, 取得匯率) comes from [RecurringFormModel]; this code draws its state and sends the taps to it.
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
    // After every change of the model the screen takes a new immutable [RecurringFormView] (see [RecurringFormScreenState]); the
    // composables get that value, so Compose compares it and redraws what changed.
    val screen = remember { RecurringFormScreenState() }
    val scope = rememberCoroutineScope()
    val latestOnDone by rememberUpdatedState(onDone)
    val latestOnMessage by rememberUpdatedState(onMessage)

    // An edit of a field takes the box of a failed save away; the rest (a read, a save) only shows the new view.
    fun changed() = screen.publish(model)

    fun edited() = screen.edited(model)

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
            val m = app.db {
                RecurringFormModel(it.recurring, it.accounts, it.categories, ::systemToday, editId, fetchRate = app.rateFetcher::fetch, cards = it.cards)
            }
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

    val saveFlow = remember {
        RecurringFormSave(
            screen, scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
            onDone = { text, error -> latestOnDone(text, error) },
            onMessage = { text, error -> latestOnMessage(text, error) },
        )
    }

    fun save() {
        saveFlow.save(model ?: return)
    }

    /** The tap on 取得匯率 (see [RecurringFormScreenState.fetchRate]). */
    fun fetchRate() {
        val current = model ?: return
        scope.launch { screen.fetchRate(current) }
    }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(RecurringFormModel.titleFor(editId), onBack = ::cancel)
        if (m == null || v == null || v.state.ruleLoading) {
            RecurringFormLoading(onCancel = ::cancel)
        } else {
            RecurringFormContent(
                m, v, screen.saveFailure,
                onChange = ::edited,
                onFetchRate = ::fetchRate,
                onRetry = {
                    if (m.tapRetry()) {
                        changed()
                        scope.launch { loadOptions(m) }
                    }
                },
                onLink = { link -> link?.let(onLink) },
                onCancel = ::cancel,
                onSave = ::save,
                onDiscardCancel = { m.cancelDiscard(); changed() },
                onDiscardConfirm = { if (m.confirmDiscard()) onDone(null, false) },
            )
        }
    }
}

/** The form area while the rule of an edit is read: the loading card, and the button row with 儲存 off (frame 編輯 Loading). */
@Composable
internal fun RecurringFormLoading(onCancel: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { LoadingCard(LoadingSite.RecurringForm) }
        FormButtonRow(onCancel = onCancel, saveLook = SaveButtonLook.DISABLED, onSave = {}, disabledSave = DisabledSaveStyle.MUTED)
    }
}

/**
 * The form once the model exists and the rule is read: the fields, the button row, the mask over the form while the save runs (frame 儲存中,
 * 49:1841), and the dialog 捨棄變更. It draws [view] and sends every tap to the handlers.
 */
@Composable
internal fun RecurringFormContent(
    m: RecurringFormModel,
    view: RecurringFormView,
    saveFailure: String?,
    onChange: () -> Unit,
    onFetchRate: () -> Unit,
    onRetry: () -> Unit,
    onLink: (FormLink?) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onDiscardCancel: () -> Unit,
    onDiscardConfirm: () -> Unit,
) {
    val scroll = rememberScrollState()
    // The box of a failed save is the first row of the scrolled form: bring it into view, as the snackbar of the other failures is at any offset.
    LaunchedEffect(saveFailure) { if (saveFailure != null) scroll.animateScrollTo(0) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RecurringFormFields(
                m,
                view,
                saveFailure,
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
                onChange = onChange,
                onFetchRate = onFetchRate,
                onRetry = onRetry,
                onLink = onLink,
            )
            FormButtonRow(onCancel = onCancel, saveLook = view.saveButton, onSave = onSave, disabledSave = DisabledSaveStyle.MUTED)
        }
        if (view.saving) SavingLayer(savingLayerOf(LayerKind.RecurringFormSaving)) // frame 儲存中 (49:1841)
    }
    if (view.discardDialogOpen) {
        FormDiscardDialog(
            title = RecurringFormModel.DISCARD_TITLE,
            body = RecurringFormModel.DISCARD_BODY,
            cancelLabel = RecurringFormModel.DISCARD_CANCEL_LABEL,
            confirmLabel = RecurringFormModel.DISCARD_CONFIRM_LABEL,
            onCancel = onDiscardCancel,
            onConfirm = onDiscardConfirm,
            buttons = TEAL_FINANCE_RECURRING_DIALOG_BUTTONS,
        )
    }
}

/**
 * The fields of the form, in the order of [recurringFormRows]. They draw [view] (an immutable value that Compose compares) and the
 * [saveFailure] box; every edit goes to [m], and [onChange] then gives the screen a new view.
 */
@Composable
internal fun RecurringFormFields(
    m: RecurringFormModel,
    view: RecurringFormView,
    saveFailure: String?,
    modifier: Modifier,
    onChange: () -> Unit,
    onFetchRate: () -> Unit,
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
        RecurringFormRowsKeyed(recurringFormRows(view, saveFailure)) { row ->
            when (row) {
                // The failure of a save that the frame draws as a box above the form (frame 236:980).
                RecurringFormRow.SaveFailure -> saveFailure?.let { error -> MessageBanner(error) }
                RecurringFormRow.OptionsError -> view.optionsError?.let { error -> OptionsErrorBanner(error, view.retryLabel, onRetry) }
                // The failure of 取得匯率 shows above the form (frames 109:80, 109:159, 109:238).
                RecurringFormRow.FetchError -> view.fetchError?.let { error -> MessageBanner(error) }
                RecurringFormRow.Type -> RadioOptions(
                    label = view.typeLabel,
                    options = TRANSACTION_TYPE_OPTIONS,
                    selected = form.type,
                    enabled = view.typeEnabled && !view.saving,
                    onSelect = { type -> edit { m.setType(type) } },
                    disabledTitle = view.typeDisabledTitle,
                )
                RecurringFormRow.Amount -> FormTextField(
                    value = form.amountText,
                    onValueChange = { text -> edit { m.setAmount(text) } },
                    label = view.amountLabel,
                    placeholder = view.amountPlaceholder,
                    error = view.errors[RecurringField.Amount],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    // The code of a foreign account (or of a foreign consumption currency) stands before the amount inside the field (frames 108:2, 109:317, 236:151).
                    valueTransformation = ThousandsSeparatorTransformation,
                    currencyCode = view.amountPrefix,
                    shape = fieldShape,
                )
                RecurringFormRow.Account -> FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
                    OptionPickerField(
                        label = view.accountLabel,
                        placeholder = view.accountPlaceholder,
                        selectedId = form.accountId,
                        options = pairs(view.accountOptions),
                        enabled = view.accountFieldEnabled, // off while 取得匯率 runs, dimmed to 0.6 (frames 109:2, 110:745)
                        error = view.errors[RecurringField.Account],
                        loading = view.optionsLoading,
                        form = PickForm.Recurring,
                        helper = view.accountHint,
                        helperWarning = true,
                        framedMenu = true,
                        onPick = { id -> edit { m.selectAccount(id) } },
                    )
                }
                // Frame 236:643: 帳戶扣款 first, then the cards of the account by name; the hint of an archived card is muted text (frame 236:1124).
                RecurringFormRow.PaymentMethod -> OptionPickerField(
                    label = view.paymentMethodLabel,
                    placeholder = "",
                    selectedId = view.paymentMethodId,
                    options = pairs(view.paymentMethodOptions),
                    enabled = view.paymentMethodEnabled,
                    error = view.errors[RecurringField.PaymentMethod],
                    loading = view.optionsLoading,
                    form = PickForm.Recurring,
                    helper = view.paymentMethodHint,
                    helperWarning = false,
                    framedMenu = true,
                    onPick = { id -> edit { m.selectPaymentMethod(id) } },
                )
                // Frame 236:808: 新台幣 and the ten currencies in one menu; off while 取得匯率 runs.
                RecurringFormRow.ConsumptionCurrency -> OptionPickerField(
                    label = view.consumptionCurrencyLabel,
                    placeholder = "",
                    selectedId = view.consumptionCurrency.name,
                    options = pairs(view.consumptionCurrencyOptions),
                    enabled = view.consumptionCurrencyEnabled,
                    error = null,
                    loading = false,
                    form = PickForm.Recurring,
                    framedMenu = true,
                    onPick = { id -> edit { m.selectConsumptionCurrency(Currency.valueOf(id)) } },
                )
                RecurringFormRow.ToAccount -> FieldWithHint(view.noAccountsHint, view.addAccountLinkLabel, onLink = { onLink(m.tapAddAccountLink()) }) {
                    OptionPickerField(
                        label = view.toAccountLabel,
                        placeholder = view.toAccountPlaceholder,
                        selectedId = form.toAccountId,
                        options = pairs(view.toAccountOptions),
                        enabled = view.accountFieldEnabled,
                        error = view.errors[RecurringField.ToAccount],
                        loading = view.optionsLoading,
                        form = PickForm.Recurring,
                        helper = view.toAccountHint,
                        helperWarning = true,
                        framedMenu = true,
                        onPick = { id -> edit { m.selectToAccount(id) } },
                    )
                }
                RecurringFormRow.Category -> FieldWithHint(view.noCategoriesHint, view.addCategoryLinkLabel, onLink = { onLink(m.tapAddCategoryLink()) }) {
                    OptionPickerField(
                        label = view.categoryLabel,
                        placeholder = view.categoryPlaceholder,
                        selectedId = form.categoryId,
                        options = pairs(view.categoryOptions),
                        enabled = view.categoryFieldEnabled,
                        error = view.errors[RecurringField.Category],
                        loading = view.optionsLoading,
                        form = PickForm.Recurring,
                        helper = view.categoryHint,
                        helperWarning = true,
                        framedMenu = true,
                        onPick = { id -> edit { m.selectCategory(id) } },
                    )
                }
                RecurringFormRow.Rate -> FormTextField(
                    value = form.rateText,
                    onValueChange = { text -> edit { m.setRate(text) } },
                    label = view.rateLabel,
                    placeholder = view.ratePlaceholder,
                    error = view.errors[RecurringField.Rate],
                    helper = view.rateUnitText, // `1 USD = ? 新台幣` under the box; a message replaces it
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = fieldShape,
                )
                RecurringFormRow.FetchRate -> FetchRateButton(view.fetchRateLabel, loading = view.fetchingRate, enabled = view.fetchRateEnabled, onClick = onFetchRate)
                // Frame 236:151: the calculated 入帳金額 is a read-only field filled with the border colour (node 236:285).
                RecurringFormRow.Credited -> ReadOnlyValueField(view.creditedLabel, view.creditedText, tinted = true)
                RecurringFormRow.AmountIn -> FormTextField(
                    value = form.amountInText,
                    onValueChange = { text -> edit { m.setAmountIn(text) } },
                    label = view.amountInLabel,
                    placeholder = view.amountInPlaceholder,
                    error = view.errors[RecurringField.AmountIn],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    valueTransformation = ThousandsSeparatorTransformation,
                    currencyCode = view.amountInPrefix,
                    shape = fieldShape,
                )
                // Frames 237:2 to 237:1323: after 轉入金額, before 週期; the code of a foreign source account stands before the fee.
                RecurringFormRow.Fee -> FormTextField(
                    value = form.feeText,
                    onValueChange = { text -> edit { m.setFee(text) } },
                    label = view.feeLabel,
                    placeholder = view.feePlaceholder,
                    error = view.errors[RecurringField.Fee],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    valueTransformation = ThousandsSeparatorTransformation,
                    currencyCode = recurringFeePrefix(view),
                    shape = fieldShape,
                )
                RecurringFormRow.Period -> PickerField(
                    label = view.periodLabel,
                    placeholder = view.periodPlaceholder,
                    selectedId = form.period?.name,
                    options = pairs(view.periodOptions),
                    enabled = !view.saving,
                    error = view.errors[RecurringField.Period],
                    showArrow = true,
                    shape = fieldShape,
                    framedMenu = true,
                    onPick = { id -> edit { m.selectPeriod(RecurringPeriod.valueOf(id)) } },
                )
                // Frames 235:2 to 235:284: between 週期 and 起始日, for 每 N 天 only.
                RecurringFormRow.Interval -> FormTextField(
                    value = form.intervalText,
                    onValueChange = { text -> edit { m.setIntervalDays(text) } },
                    label = view.intervalLabel,
                    placeholder = view.intervalPlaceholder,
                    error = view.errors[RecurringField.IntervalDays],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = fieldShape,
                )
                RecurringFormRow.StartDate -> DateField(
                    label = view.startDateLabel,
                    date = form.startDate,
                    onChange = { date -> date?.let { edit { m.selectStartDate(it) } } },
                    clearable = false,
                    placeholder = view.startDatePlaceholder,
                    error = view.errors[RecurringField.StartDate],
                    enabled = view.startDateEnabled && !view.saving,
                    showIcon = true,
                    disabledTitle = view.startDateDisabledTitle,
                    shape = fieldShape,
                )
                RecurringFormRow.Note -> FormTextField(
                    value = form.note,
                    onValueChange = { text -> edit { m.setNote(text) } },
                    label = view.noteLabel,
                    placeholder = view.notePlaceholder,
                    error = view.errors[RecurringField.Note],
                    // A multi-line box, 96 high, with no counter (frames 108:58, 110:2).
                    singleLine = TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE,
                    shape = fieldShape,
                )
            }
        }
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
