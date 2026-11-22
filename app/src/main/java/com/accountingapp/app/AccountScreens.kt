package com.accountingapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.accountingapp.app.theme.BusyDialogButtonStyle
import com.accountingapp.app.theme.LoadingCardStyle
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_LOADING_CARD_GAP
import com.accountingapp.app.theme.TealFinanceLoadingCardStandard
import com.accountingapp.app.theme.tealFinanceLoadingCardTextStyle
import com.accountingapp.app.theme.TEAL_FINANCE_DISABLED_ROW_ALPHA
import com.accountingapp.app.theme.TealFinanceArchiveDialogSavingLayer
import com.accountingapp.app.theme.tealFinanceOverlayScrimColor
import com.accountingapp.app.theme.tealFinanceOverlayTitleStyle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountingapp.app.theme.extraColors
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
            Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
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
                when (val table = accountListTable(state, loading, loadFailed)) {
                    AccountListTable.Loading -> LoadingCard(TealFinanceLoadingCardStandard, margin = 0.dp)
                    is AccountListTable.Empty -> EmptyCard(table.message)
                    AccountListTable.Unavailable -> Unit
                    is AccountListTable.Rows -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                BusyScrim(tealFinanceOverlayScrimColor(MaterialTheme.colorScheme), TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER)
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

/** One account as a card: name with the warning mark or the archived tag, balance, summary, and the action icons. */
@Composable
private fun AccountCard(row: AccountRow, onEdit: () -> Unit, onArchive: () -> Unit, onUnarchive: () -> Unit) {
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    val primary = if (row.archived) secondary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.cardModifier().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            AccountNameRow(row.name, row.warningHint, nameColor = primary) {
                if (row.archived) {
                    Text(
                        "已封存",
                        Modifier
                            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                }
            }
            Text(row.balanceText, style = MaterialTheme.typography.titleMedium, color = primary)
            Text(row.summaryText, style = MaterialTheme.typography.bodyMedium, color = secondary)
        }
        Row {
            if (row.archived) {
                IconButton(onClick = onUnarchive) {
                    Icon(TealFinanceIcons.Unarchive, contentDescription = "還原", tint = MaterialTheme.colorScheme.primary)
                }
            } else {
                IconButton(onClick = onEdit) { Icon(TealFinanceIcons.Edit, contentDescription = "編輯", tint = secondary) }
                IconButton(onClick = onArchive) { Icon(TealFinanceIcons.Archive, contentDescription = "封存", tint = secondary) }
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
    Dialog(
        onDismissRequest = { if (!busy) onCancel() },
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy, usePlatformDefaultWidth = false),
    ) {
        DialogDim()
        Box(
            Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 312.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                Text("封存", style = tealFinanceOverlayTitleStyle(MaterialTheme.typography), color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "是否確認封存此帳戶($accountName)？封存後不可編輯，也不能再用於新增紀錄，既有紀錄會保留。",
                    style = MaterialTheme.typography.bodyLarge,
                    color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                )
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
                    DialogCancelButton("取消", look, BusyDialogButtonStyle.DISABLED_FILL, onCancel)
                    DialogConfirmButton("確認", look, BusyDialogButtonStyle.DISABLED_FILL, onConfirm)
                }
            }
            if (busy) Box(Modifier.matchParentSize()) { SavingLayer(TealFinanceArchiveDialogSavingLayer) }
        }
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
            LoadingCard(TealFinanceLoadingCardStandard)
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
                    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        FormOutlinedButton(onClick = ::cancel, modifier = Modifier.weight(1f)) { Text("取消") }
                        SaveButton(
                            look = accountSaveButtonLook(validation, nameError, saving),
                            modifier = Modifier.weight(1f),
                            onClick = {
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
                }
                if (saving) BusyScrim(tealFinanceAccountFormScrimColor(MaterialTheme.colorScheme))
            }
        }
    }
    if (discarding) DiscardDialog({ discarding = false }, { onDone(null, false) })
}

/**
 * Loading card: spinner and the text 載入中, drawn by the [style] of the screen (height, padding, spinner kind, text line
 * height). Used by the edit forms while a record is read, and by the lists and pages while they load.
 * [margin] is the outer space; a list gives none because its content area already has the page margin.
 */
@Composable
internal fun LoadingCard(style: LoadingCardStyle, margin: Dp = 16.dp) {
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
        Text("類型 *", style = MaterialTheme.typography.labelLarge, color = labelColor)
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else TEAL_FINANCE_DISABLED_ROW_ALPHA)
                .semantics { if (!enabled) stateDescription = "建立後不可更改類型" },
            Arrangement.spacedBy(24.dp),
            Alignment.CenterVertically,
        ) {
            listOf(AccountType.CURRENT to "活存", AccountType.FIXED_DEPOSIT to "定存", AccountType.CASH to "隨身現金").forEach { (type, label) ->
                Row(
                    Modifier.selectable(selected = selected == type, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(type) }),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected == type, enabled = enabled, onClick = null, colors = radioColors)
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = optionColor)
                }
            }
        }
    }
}
