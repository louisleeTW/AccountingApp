package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TealFinanceCategoryDialogSavingLayer
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.BusyDialogButtonStyle
import com.accountingapp.app.theme.TealFinanceCategoryListLoadingLayer
import com.accountingapp.app.theme.TealFinanceDisableDialogSavingLayer
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.CategoryAction
import com.accountingapp.presentation.CategoryListModel
import com.accountingapp.presentation.CategoryRow
import com.accountingapp.presentation.CategoryTableState
import com.accountingapp.presentation.NameOutcome
import com.accountingapp.presentation.categorySaveButtonLook
import com.accountingapp.presentation.categoryActions
import com.accountingapp.presentation.categoryStatusLabel
import com.accountingapp.presentation.categoryTableState
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.launch

private sealed class CategoryDialog {
    data class Add(val type: CategoryType) : CategoryDialog()
    data class Rename(val row: CategoryRow) : CategoryDialog()
    data class Disable(val row: CategoryRow) : CategoryDialog()
}

@Composable
fun CategoryScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
    /** When set, the add category dialog opens at once on this type (the link 前往新增分類 of the recurring rule form). */
    initialAddType: CategoryType? = null,
    onInitialAddShown: () -> Unit = {},
) {
    var type by remember { mutableStateOf(initialAddType ?: CategoryType.EXPENSE) }
    var rows by remember { mutableStateOf<List<CategoryRow>?>(null) }
    var rowsType by remember { mutableStateOf<CategoryType?>(null) }
    var loading by remember { mutableStateOf(true) }
    var key by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<CategoryDialog?>(initialAddType?.let { CategoryDialog.Add(it) }) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The request is used once: a later visit of the tab opens the plain list.
    LaunchedEffect(Unit) {
        if (initialAddType != null) onInitialAddShown()
    }

    LaunchedEffect(type, key, reloadKey) {
        loading = true
        try {
            rows = app.db { CategoryListModel(it.categories).load(type) }
            rowsType = type
        } catch (e: Exception) {
            rethrowCancellation(e)
            onMessage("查詢失敗，請重新操作。", true)
        }
        loading = false
    }

    fun enable(row: CategoryRow) {
        scope.launch {
            busy = true
            val o = try { app.db { CategoryListModel(it.categories).enable(row.id) } }
            catch (e: Exception) {
                rethrowCancellation(e)
                ActionOutcome.Failure("啟用失敗，請重新操作。")
            }
            when (o) {
                is ActionOutcome.Success -> onMessage(o.message, false)
                is ActionOutcome.Failure -> onMessage(o.message, true)
            }
            key++
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(56.dp).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("分類列表", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TypeTabs(type) { type = it } }
                Button(
                    onClick = { dialog = CategoryDialog.Add(type) },
                    contentPadding = PaddingValues(horizontal = 24.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_category_add), contentDescription = null, Modifier.size(18.dp))
                    Text("新增分類", Modifier.padding(start = 8.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium)) {
                when (categoryTableState(rows, rowsType, type, loading)) {
                    CategoryTableState.LOADING -> TableMessageCard {
                        CircularProgressIndicator()
                        SecondaryText("載入中")
                    }
                    CategoryTableState.EMPTY -> TableMessageCard { SecondaryText("尚無分類") }
                    CategoryTableState.BLANK -> Unit
                    CategoryTableState.LIST -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(rows.orEmpty(), key = { it.id }) { row ->
                            CategoryCard(
                                row,
                                onRename = { dialog = CategoryDialog.Rename(row) },
                                onDisable = { dialog = CategoryDialog.Disable(row) },
                                onEnable = { enable(row) },
                            )
                        }
                    }
                }
                if (busy && dialog == null) SavingLayer(TealFinanceCategoryListLoadingLayer)
            }
        }
    }

    ReportDialogOpen(dialog != null, onDialogChange)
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
        is CategoryDialog.Disable -> DisableDialog(
            name = d.row.name,
            busy = busy,
            onCancel = { dialog = null },
            onConfirm = {
                scope.launch {
                    busy = true
                    val o = try { app.db { CategoryListModel(it.categories).disable(d.row.id) } }
                    catch (e: Exception) {
                        rethrowCancellation(e)
                        ActionOutcome.Failure("停用失敗，請重新操作。")
                    }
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

/** Pill switch of the category type, fixed above the list. */
@Composable
private fun TypeTabs(selected: CategoryType, onSelect: (CategoryType) -> Unit) {
    Row(Modifier.clip(TealFinancePillShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, TealFinancePillShape)) {
        listOf(CategoryType.EXPENSE to "支出", CategoryType.INCOME to "收入").forEach { (t, label) ->
            val on = selected == t
            Box(
                Modifier
                    .width(72.dp)
                    .height(40.dp)
                    .clip(TealFinancePillShape)
                    .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(t) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.primary else tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                )
            }
        }
    }
}

/** One category as a card: the name as title, the state as summary, the action icons on the right. */
@Composable
private fun CategoryCard(row: CategoryRow, onRename: () -> Unit, onDisable: () -> Unit, onEnable: () -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (row.enabled) MaterialTheme.colorScheme.onSurface else muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val tagColor = if (row.enabled) MaterialTheme.extraColors.success else muted
                Text(
                    categoryStatusLabel(row.enabled),
                    Modifier
                        .border(
                            1.dp,
                            if (row.enabled) MaterialTheme.extraColors.success else MaterialTheme.colorScheme.outlineVariant,
                            MaterialTheme.shapes.extraSmall,
                        )
                        .padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = tagColor,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                categoryActions(row.enabled).forEach { action ->
                    when (action) {
                        CategoryAction.RENAME -> ActionIcon(R.drawable.ic_category_edit, "改名", muted, onRename)
                        CategoryAction.DISABLE -> ActionIcon(R.drawable.ic_category_visibility_off, "停用", muted, onDisable)
                        CategoryAction.ENABLE -> ActionIcon(R.drawable.ic_category_visibility, "啟用", MaterialTheme.colorScheme.primary, onEnable)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionIcon(drawable: Int, description: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, Modifier.size(40.dp)) {
        Icon(painterResource(drawable), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun DisableDialog(name: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(busy)
    DialogFrame(
        title = "停用",
        saving = busy,
        savingLayer = TealFinanceDisableDialogSavingLayer,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton("取消", look, BusyDialogButtonStyle.NORMAL, onCancel)
            DialogConfirmButton("確認", look, BusyDialogButtonStyle.NORMAL, onConfirm)
        },
    ) {
        Text(
            "是否確認停用此分類($name)？停用後新增紀錄時無法選擇此分類，既有紀錄不變，可隨時重新啟用。",
            style = MaterialTheme.typography.bodyLarge,
            color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme),
        )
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
        liveError = try {
            app.db { CategoryListModel(it.categories).validateName(type, name, exceptId) }
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }
    }
    val error = liveError ?: fieldError
    DialogFrame(
        title = title,
        saving = saving,
        savingLayer = TealFinanceCategoryDialogSavingLayer,
        onDismiss = onCancel,
        actions = {
            TextButton(enabled = !saving, onClick = onCancel) { Text("取消") }
            SaveButton(
                look = categorySaveButtonLook(name, error, saving, currentName = initialName.takeIf { !chooseType }),
                onClick = {
                    saving = true
                    scope.launch {
                        val o = try {
                            submit(type, name)
                        } catch (e: Exception) {
                            rethrowCancellation(e)
                            NameOutcome.Failed("儲存失敗，請重新操作。")
                        }
                        saving = false
                        when (o) {
                            is NameOutcome.Saved -> onResult(o.message, type)
                            is NameOutcome.FieldError -> fieldError = o.message
                            is NameOutcome.Failed -> onFail(o.message)
                        }
                    }
                },
            )
        },
    ) {
        if (chooseType) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("類型 *", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    listOf(CategoryType.EXPENSE to "支出", CategoryType.INCOME to "收入").forEach { (t, label) ->
                        Row(
                            Modifier.selectable(selected = type == t, role = Role.RadioButton, onClick = { type = t }),
                            Arrangement.spacedBy(8.dp),
                            Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = type == t, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
        FormTextField(name, { name = it; fieldError = null }, "名稱 *", "請輸入分類名稱", error, accentLabelWhenFocused = true)
    }
}
