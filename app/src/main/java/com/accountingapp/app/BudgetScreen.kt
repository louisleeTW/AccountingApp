package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_CARD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_DIALOG_NOTE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_REMAINING_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_SUMMARY_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_TITLE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_VALUE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_UNLIMITED_BUTTON_MIN_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_UNLIMITED_BUTTON_PADDING
import com.accountingapp.app.theme.lineBox
import androidx.compose.foundation.layout.widthIn
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceOutlinedButtonLabelColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.presentation.rethrowCancellation
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.BudgetDialog
import com.accountingapp.presentation.BudgetDialogState
import com.accountingapp.presentation.BudgetPageModel
import com.accountingapp.presentation.BudgetPageState
import com.accountingapp.presentation.BudgetRowItem
import com.accountingapp.presentation.BudgetSaveResult
import com.accountingapp.presentation.BudgetTapResult
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_CARD_BORDER
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.LayerKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_BUDGET_BAR_HEIGHT
import com.accountingapp.app.theme.tealFinanceBudgetCardHeight
import com.accountingapp.app.theme.tealFinanceBudgetDialogHeight
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.presentation.DialogButtonLook
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp

private fun today(): CalendarDate = LocalDate.now().let { CalendarDate(it.year, it.monthValue, it.dayOfMonth) }

/** The page before the model is ready: the current month, loading. */
private fun startState() = BudgetPageState(
    month = today().yearMonth,
    loading = true,
    accounts = emptyList(),
    categories = emptyList(),
    accountsEmptyText = null,
    categoriesEmptyText = null,
    message = null,
)

@Composable
fun BudgetScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit) {
    var model by remember { mutableStateOf<BudgetPageModel?>(null) }
    var state by remember { mutableStateOf(startState()) }
    var dialogState by remember { mutableStateOf<BudgetDialogState?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    /** Reads the loading month; the model keeps the earlier content when the read fails. */
    suspend fun load(m: BudgetPageModel) {
        val s = app.db { m.load() }
        state = s
        when (val message = s.message) {
            is ActionOutcome.Success -> onMessage(message.message, false)
            is ActionOutcome.Failure -> onMessage(message.message, true)
            null -> Unit
        }
    }

    /** An error that the model did not catch (the database cannot open): the loading mask and saving go off, the dialog keeps its input, and the query failure shows. */
    fun failed() {
        state = state.stopLoading()
        model?.abortSave()
        dialogState = model?.dialogState
        working = false
        onMessage(BudgetPageModel.QUERY_FAILURE, true)
    }

    /** Runs one page action. A failure that the model did not catch (the database cannot open) shows the query failure. */
    fun launchAction(block: suspend () -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                rethrowCancellation(e)
                failed()
            } finally {
                working = false
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db { BudgetPageModel(it.budgets, ::today) }
            model = m
            state = app.db { m.open() }
            load(m)
        } catch (e: Exception) {
            rethrowCancellation(e)
            failed()
        }
    }

    // A new reload key after the first composition is a catch-up that generated records (or a tap on the tab): the used
    // amounts are read again. An open dialog keeps its input (the model refuses), and a running action is not disturbed.
    var seenReloadKey by remember { mutableIntStateOf(reloadKey) }
    LaunchedEffect(reloadKey) {
        if (reloadKey == seenReloadKey) return@LaunchedEffect
        seenReloadKey = reloadKey
        val m = model ?: return@LaunchedEffect
        launchAction {
            val loading = app.db { m.reloadAfterCatchUp() }
            if (loading != null) {
                state = loading
                load(m)
            }
        }
    }

    fun switchMonth(next: Boolean) {
        val m = model ?: return
        launchAction {
            state = app.db { if (next) m.nextMonth() else m.previousMonth() }
            load(m)
        }
    }

    fun tap(account: Boolean, id: String) {
        val m = model ?: return
        launchAction {
            when (val result = app.db { if (account) m.tapAccount(id) else m.tapCategory(id) }) {
                is BudgetTapResult.OpenDialog -> dialogState = m.dialogState
                is BudgetTapResult.Rejected -> {
                    dialogState = null
                    state = app.db { m.state }
                    load(m)
                }
            }
        }
    }

    fun save(dialog: BudgetDialog, text: String, unlimited: Boolean) {
        val m = model ?: return
        if (!m.beginSave()) return
        dialogState = m.dialogState
        scope.launch {
            try {
                val result = try {
                    app.db { if (unlimited) m.saveUnlimited(dialog) else m.saveAmount(dialog, text) }
                } catch (e: Exception) {
                    rethrowCancellation(e)
                    m.abortSave()
                }
                dialogState = m.dialogState
                when (result) {
                    is BudgetSaveResult.Closed -> {
                        state = app.db { m.state }
                        load(m)
                    }
                    is BudgetSaveResult.StayOpen -> onMessage(result.message, true)
                    is BudgetSaveResult.FieldError -> Unit
                }
            } catch (e: Exception) {
                rethrowCancellation(e)
                failed()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(56.dp).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("預算", style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { MonthSwitcher(state.monthText, onPrevious = { switchMonth(false) }, onNext = { switchMonth(true) }) }
            section("帳戶預算", state.loading, state.accounts, state.accountsEmptyText) { tap(true, it) }
            section("分類預算", state.loading, state.categories, state.categoriesEmptyText) { tap(false, it) }
        }
    }

    dialogState?.let { shown ->
        BudgetDialogView(
            dialogState = shown,
            onEdit = { text -> dialogState = model?.editAmount(text) ?: shown },
            onCancel = {
                // A catch-up that generated records ended behind the dialog: the page loads again now that it closes.
                val loading = model?.cancelDialog()
                dialogState = null
                val m = model
                if (loading != null && m != null) {
                    state = loading
                    scope.launch {
                        try {
                            load(m)
                        } catch (e: Exception) {
                            rethrowCancellation(e)
                            failed()
                        }
                    }
                }
            },
            onSave = { save(shown.dialog, shown.text, unlimited = false) },
            onUnlimited = { save(shown.dialog, "", unlimited = true) },
        )
    }
}

private fun LazyListScope.section(
    title: String,
    loading: Boolean,
    rows: List<BudgetRowItem>,
    emptyText: String?,
    onTap: (String) -> Unit,
) {
    item { Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
    when {
        loading -> item { LoadingCard(LoadingSite.Budget, margin = 0.dp) }
        emptyText != null -> item { TableMessageCard { SecondaryText(emptyText) } }
        else -> items(rows, key = { "$title/${it.id}" }) { BudgetCard(it) { onTap(it.id) } }
    }
}

@Composable
private fun MonthSwitcher(monthText: String, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, Modifier.size(TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE)) {
            Icon(TealFinanceIcons.ChevronLeft, contentDescription = "上個月", Modifier.size(24.dp))
        }
        Text(monthText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        IconButton(onClick = onNext, Modifier.size(TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE)) {
            Icon(TealFinanceIcons.ChevronRight, contentDescription = "下個月", Modifier.size(24.dp))
        }
    }
}

/** One account or category: the name as title, the budget, used and remaining amounts as summary, and the progress bar. */
@Composable
private fun BudgetCard(row: BudgetRowItem, onClick: () -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        onClick = onClick,
        // 137 high with the progress bar and 117 without it (frames 19:43, 19:57).
        modifier = Modifier.fillMaxWidth().heightIn(min = tealFinanceBudgetCardHeight(hasBar = row.progress != null)),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TEAL_FINANCE_BUDGET_CARD_BORDER, MaterialTheme.colorScheme.outlineVariant),
    ) {
        // The frame puts the content 17 from the card edge (border 1 + padding 16): the bar track is 324 wide in 358.
        Column(Modifier.fillMaxWidth().padding(TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_BUDGET_CARD_GAP)) {
            Text(row.name, Modifier.lineBox(TEAL_FINANCE_BUDGET_TITLE_LINE), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                SummaryColumn("預算", row.budgetText, if (row.progress == null) muted else MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                SummaryColumn("已用金額", row.usedText, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                SummaryColumn(
                    "剩餘金額",
                    row.remainingText,
                    when {
                        row.overspent -> MaterialTheme.extraColors.warning
                        row.progress == null -> muted
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    Modifier.weight(1f),
                    large = true,
                )
            }
            row.progress?.let { ProgressBar(it, if (row.overspent) MaterialTheme.extraColors.warning else MaterialTheme.colorScheme.primary) }
        }
    }
}

/** The smallest size of a label or an amount of a budget card that does not fit in its column, and the step between two sizes. */
private val BUDGET_SUMMARY_MIN_TEXT_SIZE = 8.sp
private val BUDGET_SUMMARY_TEXT_STEP = 0.5.sp

@Composable
private fun SummaryColumn(label: String, value: String, valueColor: Color, modifier: Modifier, large: Boolean = false) {
    // Label box 18 and value box 24 (27 for the remaining amount) for any text (frames 19:46 to 19:54). A label or an amount that
    // is wider than its column (a long amount, a large system font) is drawn in a smaller size, so it shows whole on one line: an
    // amount that ends with an ellipsis reads as another amount.
    val labelStyle = MaterialTheme.typography.bodySmall
    val valueStyle = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Column(modifier, verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_BUDGET_SUMMARY_GAP)) {
        Text(
            label,
            Modifier.lineBox(TEAL_FINANCE_BUDGET_LABEL_LINE),
            style = labelStyle,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = BUDGET_SUMMARY_MIN_TEXT_SIZE, maxFontSize = labelStyle.fontSize, stepSize = BUDGET_SUMMARY_TEXT_STEP),
        )
        Text(
            value,
            Modifier.lineBox(if (large) TEAL_FINANCE_BUDGET_REMAINING_LINE else TEAL_FINANCE_BUDGET_VALUE_LINE),
            style = valueStyle,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = BUDGET_SUMMARY_MIN_TEXT_SIZE, maxFontSize = valueStyle.fontSize, stepSize = BUDGET_SUMMARY_TEXT_STEP),
        )
    }
}

/** Used share of the budget in [color] on the border-colored track. */
@Composable
private fun ProgressBar(progress: Float, color: Color) {
    val shape = TealFinancePillShape
    Box(Modifier.fillMaxWidth().height(TEAL_FINANCE_BUDGET_BAR_HEIGHT).clip(shape).background(MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.fillMaxWidth(progress).height(TEAL_FINANCE_BUDGET_BAR_HEIGHT).clip(shape).background(color))
    }
}

/** The set budget dialog. Everything it shows (field text, error, saving, Save on or off) comes from [BudgetDialogState]. */
@Composable
private fun BudgetDialogView(
    dialogState: BudgetDialogState,
    onEdit: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onUnlimited: () -> Unit,
) {
    val saving = dialogState.saving
    DialogFrame(
        title = dialogState.dialog.title,
        saving = saving,
        savingLabel = "儲存中",
        savingLayer = LayerKind.BudgetDialog,
        onDismiss = onCancel,
        // 286 high, 22 more with the message line under the field (frames 19:470, 19:578).
        minHeight = tealFinanceBudgetDialogHeight(hasError = dialogState.error != null),
        actions = {
            // 不設限 76 (label 42, 17 on each side with the border), 取消 and 儲存 60 (label 28, 16 on each side), as frame 19:477 draws them;
            // the spacer between 不設限 and 取消 takes what is left (44) so the gap is 60.
            val dialogButtons = TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
            OutlinedButton(
                enabled = !saving,
                onClick = onUnlimited,
                modifier = Modifier.widthIn(min = TEAL_FINANCE_UNLIMITED_BUTTON_MIN_WIDTH),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tealFinanceOutlinedButtonLabelColor(MaterialTheme.colorScheme)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(
                    horizontal = TEAL_FINANCE_UNLIMITED_BUTTON_PADDING,
                    vertical = ButtonDefaults.ContentPadding.calculateTopPadding(),
                ),
            ) { Text("不設限") }
            Spacer(Modifier.weight(1f))
            DialogCancelButton("取消", DialogButtonLook.READY, DialogKind.InputDialog, onCancel, dialogButtons, enabled = !saving)
            SaveButton(
                dialogState.saveButton,
                onSave,
                Modifier.widthIn(min = dialogButtons.confirmMinWidth),
                contentPadding = dialogButtons.confirmContentPadding,
            )
        },
    ) {
        Text(
            dialogState.dialog.subjectText,
            Modifier.lineBox(TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE),
            style = MaterialTheme.typography.bodyLarge,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
        FormTextField(
            value = dialogState.text,
            onValueChange = onEdit,
            label = "預算金額",
            placeholder = dialogState.placeholder,
            error = dialogState.error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            emptyDisplay = dialogState.emptyDisplay,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT,
        )
        SecondaryText(dialogState.dialog.scopeNote, Modifier.lineBox(TEAL_FINANCE_BUDGET_DIALOG_NOTE_LINE))
    }
}
