package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceAmountColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.DeleteOutcome
import com.accountingapp.presentation.FormField
import com.accountingapp.presentation.HomeModel
import com.accountingapp.presentation.HomeState
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.SaveOutcome
import com.accountingapp.presentation.TotalRow
import com.accountingapp.presentation.TransactionForm
import com.accountingapp.presentation.TransactionFormModel
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.launch
import java.time.LocalDate

private class FormOptions(val accounts: List<Pair<String, String>>, val categories: List<Pair<String, String>>)

@Composable
fun TransactionFormScreen(app: AppContainer, editId: String?, onMessage: (String, Boolean) -> Unit, onDone: (String?, Boolean) -> Unit) {
    var form by remember { mutableStateOf<TransactionForm?>(null) }
    var initial by remember { mutableStateOf<TransactionForm?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(editId) {
        try {
            val loaded = app.db {
                if (editId == null) {
                    val t = LocalDate.now()
                    TransactionForm.empty(CalendarDate(t.year, t.monthValue, t.dayOfMonth))
                } else {
                    TransactionFormModel(it.transactions, it.accounts, it.categories).load(editId)
                }
            }
            if (loaded == null) onDone("編輯失敗，此紀錄已不存在。", true) else { form = loaded; initial = loaded }
        } catch (e: Exception) {
            rethrowCancellation(e)
            loadFailed = true
            onMessage("查詢失敗，請重新操作。", true)
        }
    }
    val f = form
    if (f == null) {
        Text(if (loadFailed) "查詢失敗，請重新操作。" else "載入中", Modifier.padding(16.dp))
        return
    }

    var options by remember { mutableStateOf<FormOptions?>(null) }
    var errors by remember { mutableStateOf(com.accountingapp.presentation.TransactionFormErrors()) }
    LaunchedEffect(f.type, f.accountId, f.toAccountId, f.categoryId, f.amountText, f.note, f.date) {
        app.db {
            val m = TransactionFormModel(it.transactions, it.accounts, it.categories)
            val keepAccounts = setOfNotNull(initial?.accountId, initial?.toAccountId)
            val accountOpts = m.accountOptions(keepAccounts).map { a -> a.id to a.name }
            errors = m.validate(f)
            options = FormOptions(accountOpts, m.categoryOptions(f.type, initial?.categoryId).map { c -> c.id to c.name })
        }
    }
    val opts = options
    val transfer = f.type == TransactionType.TRANSFER
    fun cancel() { if (f == initial) onDone(null, false) else discarding = true }
    BackHandler { cancel() }
    fun switch(type: TransactionType) {
        scope.launch { form = app.db { TransactionFormModel(it.transactions, it.accounts, it.categories).switchType(f, type) } }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Text(if (editId == null) "新增收支紀錄" else "編輯收支紀錄", style = MaterialTheme.typography.titleLarge)
            Row {
                listOf(TransactionType.EXPENSE to "支出", TransactionType.INCOME to "收入", TransactionType.TRANSFER to "轉帳").forEach { (t, label) ->
                    Row(
                        Modifier.selectable(selected = f.type == t, enabled = editId == null, onClick = { switch(t) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = f.type == t, enabled = editId == null, onClick = { switch(t) })
                        Text(label)
                    }
                }
            }
            DateField("日期", f.date, { d -> if (d != null) form = f.copy(date = d) }, clearable = false)
            FormTextField(f.amountText, { form = f.copy(amountText = it) }, "金額", "請輸入金額", if (f.amountText.isEmpty()) null else errors.amount)
            val accountList = opts?.accounts ?: emptyList()
            val noAccounts = opts != null && accountList.size < (if (transfer) 2 else 1)
            PickerField(
                if (transfer) "轉出帳戶" else "帳戶", if (transfer) "請選擇轉出帳戶" else "請選擇帳戶",
                f.accountId, accountList, opts != null && !noAccounts, null,
            ) { id ->
                form = if (transfer) f.copy(accountId = id, toAccountId = f.toAccountId.takeIf { it != id }) else f.copy(accountId = id)
            }
            if (transfer) {
                PickerField("轉入帳戶", "請選擇轉入帳戶", f.toAccountId, accountList.filter { it.first != f.accountId }, opts != null && !noAccounts, null) {
                    form = f.copy(toAccountId = it)
                }
            }
            if (noAccounts) Text("尚無可用帳戶，請先新增帳戶。", color = MaterialTheme.colorScheme.error)
            if (!transfer) {
                val cats = opts?.categories ?: emptyList()
                PickerField("分類", "請選擇分類", f.categoryId, cats, opts != null && cats.isNotEmpty(), null) { form = f.copy(categoryId = it) }
                if (opts != null && cats.isEmpty()) Text("尚無可用分類，請先新增分類。", color = MaterialTheme.colorScheme.error)
            }
            FormTextField(f.note, { form = f.copy(note = it) }, "備註", "選填備註", errors.note, singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = ::cancel) { Text("取消") }
                Button(
                    enabled = errors.canSave && opts != null && !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val o = try {
                                app.db { TransactionFormModel(it.transactions, it.accounts, it.categories).save(f, editId) }
                            } catch (e: Exception) {
                                rethrowCancellation(e)
                                SaveOutcome.Stay("儲存失敗，請重新操作。")
                            }
                            saving = false
                            when (o) {
                                is SaveOutcome.Saved -> onDone(o.message, false)
                                is SaveOutcome.GoBack -> onDone(o.message, true)
                                is SaveOutcome.Stay -> {
                                    onMessage(o.message, true)
                                    form = f.copy(
                                        accountId = f.accountId.takeUnless { FormField.Account in o.clear },
                                        toAccountId = f.toAccountId.takeUnless { FormField.ToAccount in o.clear },
                                        categoryId = f.categoryId.takeUnless { FormField.Category in o.clear },
                                    )
                                }
                            }
                        }
                    },
                ) { Text("儲存") }
                if (editId != null) TextButton(onClick = { deleting = true }) { Text("刪除") }
            }
        }
        if (saving) LoadingOverlay()
    }
    if (discarding) DiscardDialog({ discarding = false }, { onDone(null, false) }, danger = false)
    if (deleting && editId != null) {
        ConfirmDialog("刪除", "是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。", saving, { deleting = false }, {
            saving = true
            scope.launch {
                val o = try {
                    app.db { TransactionFormModel(it.transactions, it.accounts, it.categories).delete(editId) }
                } catch (e: Exception) {
                    rethrowCancellation(e)
                    DeleteOutcome.Failed("刪除失敗，請重新操作。")
                }
                saving = false
                when (o) {
                    is DeleteOutcome.Deleted -> onDone(o.message, false)
                    is DeleteOutcome.GoBack -> onDone(o.message, true)
                    is DeleteOutcome.Failed -> onMessage(o.message, true)
                }
            }
        })
    }
}

@Composable
fun HomeScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecurring: () -> Unit,
) {
    var state by remember { mutableStateOf<HomeState?>(null) }
    LaunchedEffect(reloadKey) {
        try {
            state = app.db { HomeModel(AccountListModel(it.accounts, it.balances)).load() }
        } catch (e: Exception) {
            rethrowCancellation(e)
            onMessage("查詢失敗，請重新操作。", true)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("首頁", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOpenRecurring,
                    border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme)),
                ) { Text("週期紀錄") }
                Button(onClick = onAddRecord) { Text("新增紀錄") }
            }
        }
        val s = state
        if (s == null) {
            Text("載入中", Modifier.padding(top = 24.dp))
        } else {
            Text("總資產", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
            Text(s.totalText, style = MaterialTheme.typography.headlineMedium)
            if (s.isEmpty) {
                Text("尚無帳戶，請先新增帳戶", Modifier.padding(top = 16.dp))
            } else {
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(s.accounts) { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                SecondaryText(a.typeLabel)
                            }
                            Text(a.balanceText)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun MonthlyScreen(app: AppContainer, reloadKey: Int, onMessage: (String, Boolean) -> Unit, onOpenRecord: (String) -> Unit) {
    var month by remember { mutableStateOf(LocalDate.now().let { YearMonth(it.year, it.monthValue) }) }
    var state by remember { mutableStateOf<MonthlyState?>(null) }
    LaunchedEffect(month, reloadKey) {
        try {
            state = app.db { MonthlyViewModel(it.monthly, it.accounts, it.categories).load(month) }
        } catch (e: Exception) {
            rethrowCancellation(e)
            onMessage("查詢失敗，請重新操作。", true)
        }
    }
    val s = state
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                TextButton(onClick = { month = month.previous() }) { Text("‹ 上個月") }
                Text(s?.monthText ?: "${month.year}/${month.month.toString().padStart(2, '0')}", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { month = month.next() }) { Text("下個月 ›") }
            }
        }
        when {
            s == null -> item { Text("載入中") }
            s.isEmpty -> item { Text("本月無資料", Modifier.padding(top = 16.dp)) }
            else -> {
                item { TotalsTable("支出", s.expense, TransactionType.EXPENSE) }
                item { TotalsTable("收入", s.income, TransactionType.INCOME) }
                item { Text("紀錄", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium) }
                items(s.records, key = { it.id }) { r ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenRecord(r.id) }.padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(if (r.categoryText == "-") r.accountText else r.categoryText)
                            SecondaryText("${r.dateText}　${r.typeLabel}　${r.accountText}　${r.noteText}")
                        }
                        Text(r.amountText, color = tealFinanceAmountColor(r.type, MaterialTheme.colorScheme, MaterialTheme.extraColors))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun TotalsTable(title: String, rows: List<TotalRow>, type: TransactionType) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (rows.isEmpty()) {
            SecondaryText("本月無資料")
        } else {
            rows.forEach {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween) {
                    Text(it.label)
                    Text(it.amountText, color = tealFinanceAmountColor(type, MaterialTheme.colorScheme, MaterialTheme.extraColors))
                }
            }
        }
    }
}
