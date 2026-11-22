package com.accountingapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_BALANCE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_RADIO_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_SUMMARY_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LOADING_CARD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_OPTION_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_OPTION_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_TEXT_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_LABEL_LINE
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import androidx.compose.foundation.layout.heightIn
import com.accountingapp.app.theme.tealFinanceLoadingCardTextStyle
import com.accountingapp.app.theme.TEAL_FINANCE_DISABLED_ROW_ALPHA
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceAccountFormScrimColor
import com.accountingapp.app.theme.tealFinanceDisabledRadioColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.draw.alpha
import com.accountingapp.presentation.AccountListTable
import com.accountingapp.presentation.accountListTable
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountEditLoad
import com.accountingapp.presentation.AccountFormModel
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.AccountListState
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.AccountSaveOutcome
import com.accountingapp.presentation.ActionGate
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.AddAccountForm
import com.accountingapp.presentation.accountSaveButtonLook
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.rethrowCancellation
import com.accountingapp.presentation.validate
import kotlinx.coroutines.launch
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.loadingCardStyle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

/** Account list. Layout of the `stage-2 ` frames of account management: top bar, page actions, account cards, archive dialog. */
@Composable
fun AccountListScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onDialogChange: (Boolean) -> Unit = {},
) {
    var showArchived by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<AccountListState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var archiving by remember { mutableStateOf<AccountRow?>(null) }
    val gate = remember { ActionGate() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(showArchived, key, reloadKey) {
        loading = true
        try {
            state = app.db { AccountListModel(it.accounts, it.balances).load(showArchived) }
            loadFailed = false
        } catch (e: Exception) {
            rethrowCancellation(e)
            loadFailed = true
            onMessage(QUERY_FAILED_MESSAGE, true)
        }
        loading = false
        // A tap that is already queued can still land on the old screen: wait until two frames of the new state are drawn.
        withFrameNanos { }
        withFrameNanos { }
        gate.screenShowsNewState()
    }

    fun run(block: (AccountListModel) -> ActionOutcome, closeDialog: Boolean, failureMessage: String) {
        if (!gate.tryStart()) return
        busy = true
        scope.launch {
            val outcome = try {
                app.db { block(AccountListModel(it.accounts, it.balances)) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                ActionOutcome.Failure(failureMessage, retryable = true)
            }
            when (outcome) {
                is ActionOutcome.Success -> onMessage(outcome.message, false)
                is ActionOutcome.Failure -> onMessage(outcome.message, true)
            }
            if (closeDialog && outcome.closesArchiveDialog) archiving = null
            gate.finish(outcome)
            key++
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageTopBar("帳戶")
        // The loading layer covers the content area below the top bar (frame 24:497: 390x708 at (0,56)).
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP)) {
                // The row is 40 high in the layout (frames 24:6, 24:7, 24:11): toggle top 76 and button top 72; touch targets stay 48.
                DrawnControlSizes {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Switch(
                                checked = showArchived,
                                onCheckedChange = { showArchived = it },
                                colors = SwitchDefaults.colors(
                                    uncheckedTrackColor = Color.Transparent,
                                    uncheckedBorderColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                    uncheckedThumbColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                ),
                            )
                            Text("顯示已封存", style = MaterialTheme.typography.bodyLarge)
                        }
                        Button(onClick = onAdd, contentPadding = PaddingValues(horizontal = 24.dp)) {
                            Icon(TealFinanceIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("新增帳戶", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                when (val table = accountListTable(state, loading, loadFailed)) {
                    AccountListTable.Loading -> LoadingCard(LoadingSite.AccountList, margin = 0.dp)
                    is AccountListTable.Empty -> EmptyCard(table.message)
                    AccountListTable.Unavailable -> Unit
                    is AccountListTable.Rows -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP)) {
                        items(table.rows, key = { it.id }) { row ->
                            AccountCard(
                                row,
                                onEdit = {
                                    scope.launch {
                                        val check = app.db { AccountListModel(it.accounts, it.balances).checkEditable(row.id) }
                                        when (check) {
                                            is ActionOutcome.Success -> onEdit(row.id)
                                            is ActionOutcome.Failure -> {
                                                onMessage(check.message, true)
                                                key++
                                            }
                                        }
                                    }
                                },
                                onArchive = { archiving = row },
                                onUnarchive = { run({ it.unarchive(row.id) }, false, "還原失敗，請重新操作。") },
                            )
                        }
                    }
                }
            }
            if (busy && archiving == null) {
                SavingLayer(savingLayerOf(LayerKind.AccountList))
            }
        }
    }

    ReportDialogOpen(archiving != null, onDialogChange)
    archiving?.let { row ->
        ArchiveDialog(
            accountName = row.name,
            busy = busy,
            onCancel = { archiving = null },
            onConfirm = { run({ it.archive(row.id) }, true, "封存失敗，請重新操作。") },
        )
    }
}

/** The card shape of the frames: surface, 1dp border, radius 16. */
@Composable
internal fun Modifier.cardModifier(): Modifier = this
    .fillMaxWidth()
    .clip(MaterialTheme.shapes.medium)
    .background(MaterialTheme.colorScheme.surface)
    .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.medium)

@Composable
internal fun EmptyCard(message: String) {
    Box(Modifier.cardModifier().height(96.dp).padding(16.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}

/**
 * One account as a card: name with the warning mark or the archived tag, balance, summary, and the action icons. The card is
 * 102 high in every state: the text lines are boxes of 24, 27 and 21 (frame nodes 24:17, 24:19, 24:20) and the action buttons
 * are 40 x 40, ending 9 from the card edge (24:21).
 */
@Composable
private fun AccountCard(row: AccountRow, onEdit: () -> Unit, onArchive: () -> Unit, onUnarchive: () -> Unit) {
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    val primary = if (row.archived) secondary else MaterialTheme.colorScheme.onSurface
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
            AccountNameRow(row.name, row.warningHint, Modifier.heightIn(min = TEAL_FINANCE_ACCOUNT_NAME_LINE), nameColor = primary) {
                if (row.archived) {
                    // 54 x 24: the text line 18 with 9 and 3 around it (frame 24:172).
                    Text(
                        "已封存",
                        Modifier
                            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = TEAL_FINANCE_TAG_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_TAG_PADDING_VERTICAL)
                            .lineBox(TEAL_FINANCE_TAG_LINE),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                }
            }
            Text(row.balanceText, Modifier.lineBox(TEAL_FINANCE_ACCOUNT_BALANCE_LINE), style = MaterialTheme.typography.titleMedium, color = primary)
            Text(row.summaryText, Modifier.lineBox(TEAL_FINANCE_ACCOUNT_SUMMARY_LINE), style = MaterialTheme.typography.bodyMedium, color = secondary)
        }
        // 40 x 40 buttons side by side (pitch 40); the touch target of each is still 48 high (frames 24:22, 24:25, 24:177).
        DrawnControlSizes {
            Row {
                if (row.archived) {
                    IconButton(onClick = onUnarchive, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                        Icon(TealFinanceIcons.Unarchive, contentDescription = "還原", tint = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    IconButton(onClick = onEdit, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                        Icon(TealFinanceIcons.Edit, contentDescription = "編輯", tint = secondary)
                    }
                    IconButton(onClick = onArchive, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                        Icon(TealFinanceIcons.Archive, contentDescription = "封存", tint = secondary)
                    }
                }
            }
        }
    }
}

/**
 * Archive dialog, size S (312dp wide). While it saves, a layer covers it with a spinner only, and the buttons take no tap.
 */
@Composable
private fun ArchiveDialog(accountName: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(busy)
    DialogFrame(
        title = "封存",
        saving = busy,
        savingLayer = LayerKind.ArchiveDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton("取消", look, DialogKind.ArchiveAccount, onCancel)
            DialogConfirmButton("確認", look, DialogKind.ArchiveAccount, onConfirm)
        },
    ) {
        Text(
            "是否確認封存此帳戶($accountName)？封存後不可編輯，也不能再用於新增紀錄，既有紀錄會保留。",
            style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography),
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
    }
}

/** Add form when [editId] is null, else the edit form of that account. Layout of the `stage-2 ` frames of account management. */
@Composable
fun AccountFormScreen(app: AppContainer, editId: String?, onMessage: (String, Boolean) -> Unit, onDone: (String?, Boolean) -> Unit) {
    var form by remember { mutableStateOf(if (editId == null) AddAccountForm() else null) }
    var initial by remember { mutableStateOf(if (editId == null) AddAccountForm() else null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(editId) {
        if (editId != null) {
            try {
                when (val load = app.db { AccountFormModel(it.accounts).loadForEdit(editId) }) {
                    is AccountEditLoad.Form -> { form = load.form; initial = load.form }
                    is AccountEditLoad.Rejected -> onDone(load.message, true)
                }
            } catch (e: Exception) {
                rethrowCancellation(e)
                onDone(QUERY_FAILED_MESSAGE, true)
            }
        }
    }

    val f = form
    fun cancel() {
        if (saving) return
        val start = initial
        if (f == null || start == null || !f.hasChangesFrom(start)) onDone(null, false) else discarding = true
    }
    androidx.activity.compose.BackHandler { cancel() }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(if (editId == null) "新增帳戶" else "編輯帳戶", onBack = ::cancel)
        if (f == null) {
            LoadingCard(LoadingSite.AccountForm)
        } else {
            val validation = f.validate()
            val isAdd = editId == null
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        Arrangement.spacedBy(16.dp),
                    ) {
                        FormTextField(
                            value = f.name,
                            onValueChange = { form = f.copy(name = it); nameError = null },
                            label = "名稱 *",
                            placeholder = "請輸入帳戶名稱",
                            error = validation.nameError?.message ?: nameError,
                        )
                        AccountTypeOptions(f.type, enabled = isAdd) { form = f.copy(type = it) }
                        FormTextField(
                            value = f.balanceText,
                            onValueChange = { form = f.copy(balanceText = it) },
                            label = "初始餘額 *",
                            placeholder = "請輸入初始餘額",
                            error = validation.balanceError?.message,
                        )
                        if (f.type == AccountType.FIXED_DEPOSIT) {
                            DateField("到期日", f.maturityDate, { form = f.copy(maturityDate = it) }, clearable = true, showIcon = true)
                            FormTextField(
                                value = f.interestRateText,
                                onValueChange = { form = f.copy(interestRateText = it) },
                                label = "利率 (%)",
                                placeholder = "請輸入年利率",
                                error = validation.interestRateError?.message,
                            )
                        }
                        FormTextField(
                            value = f.minimumBalanceText,
                            onValueChange = { form = f.copy(minimumBalanceText = it) },
                            label = "存款下限",
                            placeholder = "請輸入存款下限",
                            error = validation.minimumBalanceError?.message,
                            helper = "選填，空白表示不設下限",
                        )
                    }
                    // The same row as the other forms: 40 high drawn buttons that end 16 above the page bottom (frame 24:862).
                    FormButtonRow(
                        onCancel = ::cancel,
                        saveLook = accountSaveButtonLook(validation, nameError, saving),
                        onSave = {
                            saving = true
                            scope.launch {
                                val outcome = try {
                                    app.db {
                                        val m = AccountFormModel(it.accounts)
                                        if (editId == null) m.create(f) else m.update(editId, f)
                                    }
                                } catch (e: Exception) {
                                    rethrowCancellation(e)
                                    AccountSaveOutcome.Failed("儲存失敗，請重新操作。")
                                }
                                saving = false
                                when (outcome) {
                                    is AccountSaveOutcome.Saved -> onDone(outcome.message, false)
                                    is AccountSaveOutcome.GoBack -> onDone(outcome.message, true)
                                    is AccountSaveOutcome.NameError -> nameError = outcome.message
                                    is AccountSaveOutcome.Failed -> onMessage(outcome.message, true)
                                }
                            }
                        },
                    )
                }
                if (saving) BusyScrim(tealFinanceAccountFormScrimColor(MaterialTheme.colorScheme))
            }
        }
    }
    if (discarding) DiscardDialog({ discarding = false }, { onDone(null, false) })
}

/**
 * Loading card: spinner and the text 載入中, drawn by the style of the [site] ([loadingCardStyle]: height, padding, spinner
 * kind, text line height). Used by the edit forms while a record is read, and by the lists and pages while they load.
 * [margin] is the outer space; a list gives none because its content area already has the page margin.
 */
@Composable
internal fun LoadingCard(site: LoadingSite, margin: Dp = 16.dp) {
    val style = loadingCardStyle(site)
    Box(Modifier.fillMaxWidth().padding(margin)) {
        Column(
            Modifier.cardModifier().height(style.height).padding(style.padding),
            Arrangement.spacedBy(TEAL_FINANCE_LOADING_CARD_GAP, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            TealFinanceSpinner(style.spinner)
            Text(
                "載入中",
                style = tealFinanceLoadingCardTextStyle(MaterialTheme.typography, style),
                color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            )
        }
    }
}

/** Type radio buttons in one row. Disabled in the edit form: the type cannot change after the account exists. */
@Composable
private fun AccountTypeOptions(selected: AccountType, enabled: Boolean, onSelect: (AccountType) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val labelColor = if (enabled) scheme.onSurface else tealFinanceSecondaryTextColor(scheme)
    // Frames 24:980 and 24:1022: the radio row is one group at 0.5 with circle, dot and labels in the muted colour.
    val optionColor = if (enabled) scheme.onSurface else tealFinanceDisabledRadioColor(scheme)
    val radioColors = RadioButtonDefaults.colors(
        disabledSelectedColor = tealFinanceDisabledRadioColor(scheme),
        disabledUnselectedColor = tealFinanceDisabledRadioColor(scheme),
    )
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text("類型 *", Modifier.lineBox(TEAL_FINANCE_TYPE_LABEL_LINE), style = MaterialTheme.typography.labelLarge, color = labelColor)
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else TEAL_FINANCE_DISABLED_ROW_ALPHA)
                .semantics { if (!enabled) stateDescription = "建立後不可更改類型" },
            Arrangement.spacedBy(TEAL_FINANCE_RADIO_OPTION_GAP),
            Alignment.CenterVertically,
        ) {
            listOf(AccountType.CURRENT to "活存", AccountType.FIXED_DEPOSIT to "定存", AccountType.CASH to "隨身現金").forEach { (type, label) ->
                Row(
                    Modifier.selectable(selected = selected == type, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(type) }),
                    Arrangement.spacedBy(TEAL_FINANCE_RADIO_TEXT_GAP),
                    Alignment.CenterVertically,
                ) {
                    // The circle is 20 with no padding (frames 24:841 to 24:848): the options are 84 apart.
                    RadioButton(
                        selected = selected == type,
                        enabled = enabled,
                        onClick = null,
                        modifier = Modifier.size(TEAL_FINANCE_ACCOUNT_RADIO_SIZE),
                        colors = radioColors,
                    )
                    Text(label, Modifier.lineBox(TEAL_FINANCE_RADIO_OPTION_LINE), style = MaterialTheme.typography.bodyLarge, color = optionColor)
                }
            }
        }
    }
}
