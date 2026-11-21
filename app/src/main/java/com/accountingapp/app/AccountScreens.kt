package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountEditLoad
import com.accountingapp.presentation.AccountFormModel
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.AccountListState
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.AccountSaveOutcome
import com.accountingapp.presentation.ActionOutcome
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
            SecondaryText("${row.typeLabel}　${row.balanceText}")
            if (row.detailText != "-") SecondaryText(row.detailText)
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
                onDone("查詢失敗，請重新操作。", true)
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
        FormTopBar(if (editId == null) "新增帳戶" else "編輯帳戶", onBack = ::cancel)
        if (f == null) {
            FormLoadingCard()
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
                            DateField("到期日", f.maturityDate, { form = f.copy(maturityDate = it) }, clearable = true)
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
                        OutlinedButton(
                            onClick = ::cancel,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
                        ) { Text("取消") }
                        Button(
                            enabled = validation.canSave && nameError == null && !saving,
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
                if (saving) SavingScrim()
            }
        }
    }
    if (discarding) DiscardDialog({ discarding = false }, { onDone(null, false) })
}

/** The Material `arrow_back` icon of the frames. The project has no icon library, so the path is drawn here. */
private val ArrowBackIcon: ImageVector = ImageVector.Builder(
    name = "arrow_back", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = true,
).addPath(
    pathData = addPathNodes("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z"),
    fill = SolidColor(androidx.compose.ui.graphics.Color.Black),
).build()

/** Top app bar of a form page: `arrow_back` and the title, on the surface color. */
@Composable
private fun FormTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).height(56.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Icon(
            ArrowBackIcon,
            contentDescription = "返回",
            modifier = Modifier.size(24.dp).clickable(onClick = onBack),
        )
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 30.sp))
    }
}

/** Loading card of the edit form while the account is read. */
@Composable
private fun FormLoadingCard() {
    Box(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(
            Modifier.fillMaxWidth().height(128.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.medium)
                .padding(16.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(Modifier.size(32.dp))
            Text("載入中", style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
        }
    }
}

/** Dimmed layer over the form while it saves, with a spinner in a white circle. Blocks all taps below. */
@Composable
private fun SavingScrim() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(Modifier.size(32.dp)) }
    }
}

/** Type radio buttons in one row. Disabled in the edit form: the type cannot change after the account exists. */
@Composable
private fun AccountTypeOptions(selected: AccountType, enabled: Boolean, onSelect: (AccountType) -> Unit) {
    val labelColor = if (enabled) MaterialTheme.colorScheme.onSurface else tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text("類型 *", style = MaterialTheme.typography.labelLarge, color = labelColor)
        Row(
            Modifier.fillMaxWidth().semantics { if (!enabled) stateDescription = "建立後不可更改類型" },
            Arrangement.spacedBy(24.dp),
            Alignment.CenterVertically,
        ) {
            listOf(AccountType.CURRENT to "活存", AccountType.FIXED_DEPOSIT to "定存", AccountType.CASH to "隨身現金").forEach { (type, label) ->
                Row(
                    Modifier.selectable(selected = selected == type, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(type) }),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected == type, enabled = enabled, onClick = null)
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = labelColor)
                }
            }
        }
    }
}
