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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.CategoryListModel
import com.accountingapp.presentation.CategoryRow
import com.accountingapp.presentation.NameOutcome
import kotlinx.coroutines.launch

private sealed class CategoryDialog {
    data class Add(val type: CategoryType) : CategoryDialog()
    data class Rename(val row: CategoryRow) : CategoryDialog()
    data class Disable(val row: CategoryRow) : CategoryDialog()
}

@Composable
fun CategoryScreen(app: AppContainer, onMessage: (String, Boolean) -> Unit) {
    var type by remember { mutableStateOf(CategoryType.EXPENSE) }
    var rows by remember { mutableStateOf<List<CategoryRow>?>(null) }
    var key by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<CategoryDialog?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(type, key) {
        try {
            rows = app.db { CategoryListModel(it.categories).load(type) }
        } catch (e: Exception) {
            onMessage("查詢失敗，請重新操作。", true)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("分類", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { dialog = CategoryDialog.Add(type) }) { Text("新增分類") }
            }
            TabRow(selectedTabIndex = if (type == CategoryType.EXPENSE) 0 else 1) {
                Tab(selected = type == CategoryType.EXPENSE, onClick = { type = CategoryType.EXPENSE }, text = { Text("支出") })
                Tab(selected = type == CategoryType.INCOME, onClick = { type = CategoryType.INCOME }, text = { Text("收入") })
            }
            val list = rows
            when {
                list == null -> Text("載入中", Modifier.padding(top = 24.dp))
                list.isEmpty() -> Text("尚無分類", Modifier.padding(top = 24.dp))
                else -> LazyColumn {
                    items(list, key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${row.number}. ${row.name}", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(if (row.enabled) "啟用中" else "已停用", style = MaterialTheme.typography.bodySmall, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
                            }
                            TextButton(onClick = { dialog = CategoryDialog.Rename(row) }) { Text("改名") }
                            if (row.enabled) {
                                TextButton(onClick = { dialog = CategoryDialog.Disable(row) }) { Text("停用") }
                            } else {
                                TextButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        val o = try { app.db { CategoryListModel(it.categories).enable(row.id) } }
                                        catch (e: Exception) { ActionOutcome.Failure("啟用失敗，請重新操作。") }
                                        when (o) {
                                            is ActionOutcome.Success -> onMessage(o.message, false)
                                            is ActionOutcome.Failure -> onMessage(o.message, true)
                                        }
                                        key++
                                        busy = false
                                    }
                                }) { Text("啟用") }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        if (busy && dialog == null) LoadingOverlay()
    }

    when (val d = dialog) {
        is CategoryDialog.Add -> NameDialog(
            title = "新增分類",
            initialName = "",
            initialType = d.type,
            chooseType = true,
            app = app,
            exceptId = null,
            onCancel = { dialog = null },
            submit = { t, name -> app.db { CategoryListModel(it.categories).add(t, name) } },
            onResult = { message, t ->
                dialog = null
                type = t
                key++
                onMessage(message, false)
            },
            onFail = { onMessage(it, true) },
        )
        is CategoryDialog.Rename -> NameDialog(
            title = "改名",
            initialName = d.row.name,
            initialType = type,
            chooseType = false,
            app = app,
            exceptId = d.row.id,
            onCancel = { dialog = null },
            submit = { _, name -> app.db { CategoryListModel(it.categories).rename(d.row.id, name) } },
            onResult = { message, _ ->
                dialog = null
                key++
                onMessage(message, false)
            },
            onFail = { onMessage(it, true) },
        )
        is CategoryDialog.Disable -> ConfirmDialog(
            title = "停用",
            text = "是否確認停用此分類(${d.row.name})？停用後新增紀錄時無法選擇此分類，既有紀錄不變，可隨時重新啟用。",
            busy = busy,
            onCancel = { dialog = null },
            onConfirm = {
                scope.launch {
                    busy = true
                    val o = try { app.db { CategoryListModel(it.categories).disable(d.row.id) } }
                    catch (e: Exception) { ActionOutcome.Failure("停用失敗，請重新操作。") }
                    when (o) {
                        is ActionOutcome.Success -> { onMessage(o.message, false); dialog = null }
                        is ActionOutcome.Failure -> {
                            onMessage(o.message, true)
                            if (o.message.contains("已停用")) dialog = null
                        }
                    }
                    key++
                    busy = false
                }
            },
        )
        null -> Unit
    }
}

@Composable
private fun NameDialog(
    title: String,
    initialName: String,
    initialType: CategoryType,
    chooseType: Boolean,
    app: AppContainer,
    exceptId: String?,
    onCancel: () -> Unit,
    submit: suspend (CategoryType, String) -> NameOutcome,
    onResult: (String, CategoryType) -> Unit,
    onFail: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var type by remember { mutableStateOf(initialType) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var liveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(name, type) {
        liveError = try { app.db { CategoryListModel(it.categories).validateName(type, name, exceptId) } } catch (e: Exception) { null }
    }
    val error = liveError ?: fieldError
    AlertDialog(
        onDismissRequest = { if (!saving) onCancel() },
        title = { Text(title) },
        text = {
            Box {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chooseType) {
                        Row {
                            listOf(CategoryType.EXPENSE to "支出", CategoryType.INCOME to "收入").forEach { (t, label) ->
                                Row(Modifier.selectable(selected = type == t, onClick = { type = t }), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = type == t, onClick = { type = t })
                                    Text(label)
                                }
                            }
                        }
                    }
                    FormTextField(name, { name = it; fieldError = null }, "名稱", "請輸入分類名稱", error)
                }
                if (saving) LoadingOverlay()
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty() && error == null && !saving && name.trim() != initialName.takeIf { !chooseType },
                onClick = {
                    saving = true
                    scope.launch {
                        val o = try { submit(type, name) } catch (e: Exception) { NameOutcome.Failed("儲存失敗，請重新操作。") }
                        saving = false
                        when (o) {
                            is NameOutcome.Saved -> onResult(o.message, type)
                            is NameOutcome.FieldError -> fieldError = o.message
                            is NameOutcome.Failed -> onFail(o.message)
                        }
                    }
                },
            ) { Text("儲存") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onCancel) { Text("取消") } },
    )
}
