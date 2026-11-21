package com.accountingapp.app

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountEditLoad
import com.accountingapp.presentation.AccountFormModel
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.AccountListState
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.AccountSaveOutcome
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.AddAccountField
import com.accountingapp.presentation.AddAccountForm
import com.accountingapp.presentation.validate
import kotlinx.coroutines.launch

@Composable
fun AccountListScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit) {
    var showArchived by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<AccountListState?>(null) }
    var key by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var archiving by remember { mutableStateOf<AccountRow?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(showArchived, key, reloadKey) {
        try {
            state = app.db { AccountListModel(it.accounts, it.balances).load(showArchived) }
        } catch (e: Exception) {
            onMessage("查詢失敗，請重新操作。", true)
        }
    }

    fun run(block: (AccountListModel) -> ActionOutcome, closeDialog: Boolean) {
        busy = true
        scope.launch {
            val outcome = try {
                app.db { block(AccountListModel(it.accounts, it.balances)) }
            } catch (e: Exception) {
                ActionOutcome.Failure("儲存失敗，請重新操作。")
            }
            when (outcome) {
                is ActionOutcome.Success -> onMessage(outcome.message, false)
                is ActionOutcome.Failure -> onMessage(outcome.message, true)
            }
            if (closeDialog) archiving = null
            key++
            busy = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("帳戶", style = MaterialTheme.typography.titleLarge)
                Button(onClick = onAdd) { Text("新增帳戶") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("顯示已封存")
                Switch(checked = showArchived, onCheckedChange = { showArchived = it }, modifier = Modifier.padding(start = 8.dp))
            }
            val s = state
            when {
                s == null -> Text("載入中", Modifier.padding(top = 24.dp))
                s.rows.isEmpty() -> Text("尚無帳戶，請先新增帳戶。", Modifier.padding(top = 24.dp))
                else -> LazyColumn {
                    items(s.rows, key = { it.id }) { row ->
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
                            onUnarchive = { run({ it.unarchive(row.id) }, false) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
        if (busy && archiving == null) LoadingOverlay()
    }

    archiving?.let { row ->
        ConfirmDialog(
            title = "封存",
            text = "是否確認封存此帳戶(${row.name})？封存後不可編輯，也不能再用於新增紀錄，既有紀錄會保留。",
            busy = busy,
            onCancel = { archiving = null },
            onConfirm = { run({ it.archive(row.id) }, true) },
        )
    }
}

@Composable
private fun AccountCard(row: AccountRow, onEdit: () -> Unit, onArchive: () -> Unit, onUnarchive: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(row.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("${row.typeLabel}　${row.balanceText}", style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
            if (row.detailText != "-") Text(row.detailText, style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
            if (row.archived) Text("已封存", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        if (row.archived) {
            TextButton(onClick = onUnarchive) { Text("還原") }
        } else {
            TextButton(onClick = onEdit) { Text("編輯") }
            TextButton(onClick = onArchive) { Text("封存") }
        }
    }
}

/** Add form when [editId] is null, else the edit form of that account. */
@Composable
fun AccountFormScreen(app: AppContainer, editId: String?, onMessage: (String, Boolean) -> Unit, onDone: (String?, Boolean) -> Unit) {
    var form by remember { mutableStateOf<AddAccountForm?>(null) }
    var initial by remember { mutableStateOf<AddAccountForm?>(null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(editId) {
        if (editId == null) {
            AddAccountForm().also { form = it; initial = it }
        } else {
            try {
                when (val load = app.db { AccountFormModel(it.accounts).loadForEdit(editId) }) {
                    is AccountEditLoad.Form -> { form = load.form; initial = load.form }
                    is AccountEditLoad.Rejected -> onDone(load.message, true)
                }
            } catch (e: Exception) {
                onDone("查詢失敗，請重新操作。", true)
            }
        }
    }

    val f = form
    if (f == null) {
        Text("載入中", Modifier.padding(16.dp))
        return
    }
    val validation = f.validate()
    fun cancel() { if (f == initial) onDone(null, false) else discarding = true }
    androidx.activity.compose.BackHandler { cancel() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Text(if (editId == null) "新增帳戶" else "編輯帳戶", style = MaterialTheme.typography.titleLarge)
            FormTextField(
                value = f.name,
                onValueChange = { form = f.copy(name = it); nameError = null },
                label = "名稱",
                placeholder = "請輸入帳戶名稱",
                error = validation.nameError?.message ?: nameError,
            )
            listOf(AccountType.CURRENT to "活存", AccountType.FIXED_DEPOSIT to "定存", AccountType.CASH to "隨身現金").forEach { (t, label) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = f.type == t, enabled = editId == null, onClick = { form = f.copy(type = t) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = f.type == t, enabled = editId == null, onClick = { form = f.copy(type = t) })
                    Text(label)
                }
            }
            FormTextField(
                value = f.balanceText,
                onValueChange = { form = f.copy(balanceText = it) },
                label = "初始餘額",
                placeholder = "請輸入初始餘額",
                error = validation.balanceError?.message,
            )
            if (f.type == AccountType.FIXED_DEPOSIT) {
                DateField("到期日", f.maturityDate, { form = f.copy(maturityDate = it) }, clearable = true)
                FormTextField(
                    value = f.interestRateText,
                    onValueChange = { form = f.copy(interestRateText = it) },
                    label = "利率（%）",
                    placeholder = "請輸入年利率",
                    error = validation.interestRateError?.message,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = ::cancel) { Text("取消") }
                Button(
                    enabled = validation.canSave && nameError == null && !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val outcome = try {
                                app.db {
                                    val m = AccountFormModel(it.accounts)
                                    if (editId == null) m.create(f) else m.update(editId, f)
                                }
                            } catch (e: Exception) {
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
                ) { Text("儲存") }
            }
        }
        if (saving) LoadingOverlay()
    }
    if (discarding) DiscardDialog({ discarding = false }) { onDone(null, false) }
}
