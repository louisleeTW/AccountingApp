package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_RADIO_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_ACTION_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_TAG_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_TAG_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_PAGE_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_OPTION_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_OPTION_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_RADIO_TEXT_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_LABEL_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_LABEL_LINE
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceCategoryCardHeight
import com.accountingapp.app.theme.extraColors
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
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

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
            Modifier.fillMaxWidth().height(TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("分類列表", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(TEAL_FINANCE_LIST_PAGE_PADDING),
            verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP),
        ) {
            // The row is 40 high in the layout (frames 29:8, 29:9, 29:13): the drawn parts start at 72 and the first card at 124;
            // the touch targets stay 48.
            DrawnControlSizes {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { TypeTabs(type) { type = it } }
                    Button(
                        onClick = { dialog = CategoryDialog.Add(type) },
                        contentPadding = PaddingValues(horizontal = 24.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_category_add), contentDescription = null, Modifier.size(18.dp))
                        Text("新增分類", Modifier.padding(start = 8.dp))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium)) {
                when (categoryTableState(rows, rowsType, type, loading)) {
                    CategoryTableState.LOADING -> LoadingCard(LoadingSite.CategoryList, margin = 0.dp)
                    CategoryTableState.EMPTY -> TableMessageCard(TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL) {
                        // 96 high, the text line 21 centred in it (frame 29:378).
                        SecondaryText("尚無分類", Modifier.lineBox(TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE))
                    }
                    CategoryTableState.BLANK -> Unit
                    CategoryTableState.LIST -> LazyColumn(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CATEGORY_CARD_GAP)) {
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
                if (busy && dialog == null) SavingLayer(savingLayerOf(LayerKind.CategoryList))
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

/**
 * One category as a card: the name as title, the state as summary, the action icons on the right. The card is 72 high for any name
 * (frame 29:19): the name line is a box of 24 and the tag is 54 x 20 (29:21, 29:23), so the card does not follow the height of the glyphs.
 */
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
            Modifier
                .fillMaxWidth()
                .heightIn(min = tealFinanceCategoryCardHeight())
                .padding(
                    start = TEAL_FINANCE_CATEGORY_CARD_PADDING_START,
                    end = TEAL_FINANCE_CATEGORY_CARD_PADDING_END,
                    top = TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL,
                    bottom = TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL,
                ),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CATEGORY_LINE_GAP)) {
                Text(
                    row.name,
                    Modifier.lineBox(TEAL_FINANCE_CATEGORY_NAME_LINE),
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
                        .padding(horizontal = TEAL_FINANCE_CATEGORY_TAG_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_CATEGORY_TAG_PADDING_VERTICAL)
                        .lineBox(TEAL_FINANCE_CATEGORY_TAG_LINE),
                    style = MaterialTheme.typography.labelMedium,
                    color = tagColor,
                )
            }
            // 40 x 40 buttons side by side, 16 below the card top (frame 29:25); the touch target of each is still 48.
            DrawnControlSizes {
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
}

@Composable
private fun ActionIcon(drawable: Int, description: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, Modifier.size(TEAL_FINANCE_CATEGORY_ACTION_SIZE)) {
        Icon(painterResource(drawable), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun DisableDialog(name: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(busy)
    DialogFrame(
        title = "停用",
        saving = busy,
        savingLayer = LayerKind.DisableDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton("取消", look, DialogKind.DisableCategory, onCancel)
            DialogConfirmButton("確認", look, DialogKind.DisableCategory, onConfirm)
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
        savingLayer = LayerKind.CategoryDialog,
        onDismiss = onCancel,
        actions = {
            // 52 x 40 (frames 31:186, 31:1133): the label 28 and 12 on each side; the Material minimum width of 58 does not apply.
            TextButton(
                enabled = !saving,
                onClick = onCancel,
                modifier = Modifier.widthIn(min = TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS.cancelMinWidth),
                contentPadding = PaddingValues(
                    horizontal = TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS.cancelPadding,
                    vertical = ButtonDefaults.TextButtonContentPadding.calculateTopPadding(),
                ),
            ) { Text("取消") }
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
            Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_TYPE_LABEL_GAP)) {
                Text("類型 *", Modifier.lineBox(TEAL_FINANCE_TYPE_LABEL_LINE), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_RADIO_OPTION_GAP)) {
                    listOf(CategoryType.EXPENSE to "支出", CategoryType.INCOME to "收入").forEach { (t, label) ->
                        Row(
                            Modifier.selectable(selected = type == t, role = Role.RadioButton, onClick = { type = t }),
                            Arrangement.spacedBy(TEAL_FINANCE_RADIO_TEXT_GAP),
                            Alignment.CenterVertically,
                        ) {
                            // The circle is 20 with no padding (frames 31:174 to 31:180): the options are 84 apart.
                            RadioButton(selected = type == t, onClick = null, modifier = Modifier.size(TEAL_FINANCE_ACCOUNT_RADIO_SIZE))
                            Text(label, Modifier.lineBox(TEAL_FINANCE_RADIO_OPTION_LINE), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
        // The box is 62 high in the normal state (frames 31:182, 31:1129).
        FormTextField(
            name, { name = it; fieldError = null }, "名稱 *", "請輸入分類名稱", error,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT,
        )
    }
}
