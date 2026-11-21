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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.CategoryListModel
import com.accountingapp.presentation.CategoryRow
import com.accountingapp.presentation.NameOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Action icons of a category card. Which of them show depends on the state of the category. */
internal enum class CategoryAction { RENAME, DISABLE, ENABLE }

internal fun categoryActions(enabled: Boolean): List<CategoryAction> =
    if (enabled) listOf(CategoryAction.RENAME, CategoryAction.DISABLE) else listOf(CategoryAction.RENAME, CategoryAction.ENABLE)

internal fun categoryStatusLabel(enabled: Boolean): String = if (enabled) "啟用中" else "已停用"

/** What the table area shows. `BLANK` is a failed first load: no rows and nothing to say. */
internal enum class CategoryTableState { LOADING, EMPTY, LIST, BLANK }

/**
 * Loading shows on the first load and when the type changes; a reload of the same type keeps its rows.
 * A failed load leaves the previous rows in place.
 */
internal fun categoryTableState(
    rows: List<CategoryRow>?,
    rowsType: CategoryType?,
    type: CategoryType,
    loading: Boolean,
): CategoryTableState = when {
    loading && (rows == null || rowsType != type) -> CategoryTableState.LOADING
    rows == null -> CategoryTableState.BLANK
    rows.isEmpty() -> CategoryTableState.EMPTY
    else -> CategoryTableState.LIST
}

/** Save of the add and rename dialogs. `currentName` is the name before a rename, and null for an add. */
internal fun canSaveCategoryName(name: String, error: String?, saving: Boolean, currentName: String?): Boolean =
    name.trim().isNotEmpty() && error == null && !saving && name.trim() != currentName

private sealed class CategoryDialog {
    data class Add(val type: CategoryType) : CategoryDialog()
    data class Rename(val row: CategoryRow) : CategoryDialog()
    data class Disable(val row: CategoryRow) : CategoryDialog()
}

@Composable
fun CategoryScreen(app: AppContainer, onMessage: (String, Boolean) -> Unit) {
    var type by remember { mutableStateOf(CategoryType.EXPENSE) }
    var rows by remember { mutableStateOf<List<CategoryRow>?>(null) }
    var rowsType by remember { mutableStateOf<CategoryType?>(null) }
    var loading by remember { mutableStateOf(true) }
    var key by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<CategoryDialog?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(type, key) {
        loading = true
        try {
            rows = app.db { CategoryListModel(it.categories).load(type) }
            rowsType = type
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onMessage("查詢失敗，請重新操作。", true)
        }
        loading = false
    }

    fun enable(row: CategoryRow) {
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
                if (busy && dialog == null) LoadingOverlay()
            }
        }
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
        is CategoryDialog.Disable -> DisableDialog(
            name = d.row.name,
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

/** Pill switch of the category type, fixed above the list. */
@Composable
private fun TypeTabs(selected: CategoryType, onSelect: (CategoryType) -> Unit) {
    Row(Modifier.clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
        listOf(CategoryType.EXPENSE to "支出", CategoryType.INCOME to "收入").forEach { (t, label) ->
            val on = selected == t
            Box(
                Modifier
                    .width(72.dp)
                    .height(40.dp)
                    .clip(CircleShape)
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

@Composable
private fun TableMessageCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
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

/** Size S dialog. While saving, a layer covers the whole dialog and shows only a spinner. */
@Composable
private fun CategoryDialogFrame(
    title: String,
    saving: Boolean,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 24.dp).widthIn(max = 312.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    content()
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically, content = actions)
                }
                if (saving) Box(Modifier.matchParentSize()) { LoadingOverlay() }
            }
        }
    }
}

@Composable
private fun DisableDialog(name: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    CategoryDialogFrame(
        title = "停用",
        saving = busy,
        onDismiss = onCancel,
        actions = {
            TextButton(enabled = !busy, onClick = onCancel) { Text("取消") }
            Button(enabled = !busy, onClick = onConfirm) { Text("確認") }
        },
    ) {
        Text(
            "是否確認停用此分類($name)？停用後新增紀錄時無法選擇此分類，既有紀錄不變，可隨時重新啟用。",
            style = MaterialTheme.typography.bodyMedium,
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
        liveError = try { app.db { CategoryListModel(it.categories).validateName(type, name, exceptId) } } catch (e: Exception) { null }
    }
    val error = liveError ?: fieldError
    CategoryDialogFrame(
        title = title,
        saving = saving,
        onDismiss = onCancel,
        actions = {
            TextButton(enabled = !saving, onClick = onCancel) { Text("取消") }
            Button(
                enabled = canSaveCategoryName(name, error, saving, currentName = initialName.takeIf { !chooseType }),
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
        FormTextField(name, { name = it; fieldError = null }, "名稱 *", "請輸入分類名稱", error)
    }
}
