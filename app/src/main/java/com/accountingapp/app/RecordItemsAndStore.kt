package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.PickForm
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_HEIGHT
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.pickFieldSpinner
import com.accountingapp.app.theme.tealFinanceFieldIconColor
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceOutlinedButtonLabelColor
import com.accountingapp.app.theme.tealFinanceOverlayTitleStyle
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.presentation.FieldLook
import com.accountingapp.presentation.LineItemTexts
import com.accountingapp.presentation.LineItemView
import com.accountingapp.presentation.PastItemRow
import com.accountingapp.presentation.PastItemsState
import com.accountingapp.presentation.PastItemsTexts
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.StoreFormModel
import com.accountingapp.presentation.StoreFormState
import com.accountingapp.presentation.StorePickerState
import com.accountingapp.presentation.StorePickerTexts
import com.accountingapp.presentation.StoreSort
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

// --- the values that the frames give and that a test asserts ---

/** The opacity of a pill button, a row of the past items, and the sort of the sheet while they cannot be used (frames 78:424, 78:1010, 124:115). */
internal const val PILL_BUTTON_DISABLED_ALPHA = 0.38f

internal fun pillButtonAlpha(enabled: Boolean): Float = if (enabled) 1f else PILL_BUTTON_DISABLED_ALPHA

/** The title of the line item at [position] (1 is the first): `明細項目 1` (frames 76:634, 124:115). */
internal fun lineItemTitle(position: Int): String = "明細項目 $position"

/**
 * The messages under the row with 數量 and 折扣 (frame 77:294): the quantity message first, then the discount message. The two fields
 * share one row, so the frame draws their messages under the row and not under each field.
 */
internal fun quantityDiscountMessages(item: LineItemView): List<String> = listOfNotNull(item.quantityError, item.discountError)

/**
 * The option that the sort of the sheet shows. While the position of the distance order is requested the sheet still holds the old
 * sort, and the sort already shows the option that the user picked (frame 78:479); a failed request gives the old option back.
 */
internal fun pickerShownSort(state: StorePickerState, choosing: StoreSort?): StoreSort =
    if (state.loading && !state.sortEnabled && choosing != null) choosing else state.sort

/** The opacity of the store field: dimmed to 0.6 while its options load (frame 77:711); a failed read draws it in full (frame 77:787). */
internal fun storeFieldAlpha(look: FieldLook): Float = if (look == FieldLook.Loading) 0.6f else 1f

/** What the store field draws at its end. */
internal enum class StoreFieldTrailing { Spinner, Close, Arrow }

/** The spinner while the options load, else the `close` icon of a chosen store, else the arrow (frames 77:563, 77:637, 77:711). */
internal fun storeFieldTrailing(look: FieldLook, showsClear: Boolean): StoreFieldTrailing = when {
    look == FieldLook.Loading -> StoreFieldTrailing.Spinner
    showsClear -> StoreFieldTrailing.Close
    else -> StoreFieldTrailing.Arrow
}

/** How a row of the past items is drawn: the name in Medium and the accent colour while it is checked, and dimmed while it is off (frame 78:895). */
internal data class PastItemRowLook(val nameMedium: Boolean, val nameAccent: Boolean, val alpha: Float)

internal fun pastItemRowLook(row: PastItemRow) = PastItemRowLook(nameMedium = row.checked, nameAccent = row.checked, alpha = pillButtonAlpha(row.enabled))

// --- what the screen draws, and the steps that change it ---

/**
 * What the record form screen draws: the form, the open dialogs, and the add store dialog, each an immutable value that a model hands
 * out. [publish] puts every new value here after each call of a model, so each edit changes a Compose state that the body reads
 * (a state that is the same value draws nothing new). [choosing] is the sort option that the user picked and whose position is still
 * requested.
 *
 * The steps "call the model, then show its state" are functions of this class, so a test runs the same steps as the screen. A message
 * of the add store dialog goes to [show] once.
 */
internal class RecordFormScreenState(private val show: (String, Boolean) -> Unit = { _, _ -> }) {
    private val addStoreMessages = MessageRelay(show)

    var view by mutableStateOf<RecordFormView?>(null)
        private set
    var picker by mutableStateOf<StorePickerState?>(null)
        private set
    var pastItems by mutableStateOf<PastItemsState?>(null)
        private set
    var addStore by mutableStateOf<StoreFormState?>(null)
        private set
    var choosing by mutableStateOf<StoreSort?>(null)

    /** Takes a new value of everything that the model shows. A new add store dialog counts its messages from 1 again. */
    fun publish(model: RecordFormModel?) {
        view = model?.view()
        picker = model?.storePicker?.state
        pastItems = model?.pastItems?.state
        val add = model?.storePicker?.addForm?.state
        if (addStore == null && add != null) addStoreMessages.reset()
        addStore = add
        addStoreMessages.offer(add?.message)
    }

    /** One edit of the form: the model changes, then its new state goes to the screen. */
    fun edit(model: RecordFormModel, edit: RecordFormModel.() -> Unit) {
        model.edit()
        publish(model)
    }

    // --- 選擇商店 ---

    fun openStorePicker(model: RecordFormModel): Boolean {
        val opened = model.openStorePicker() != null
        publish(model)
        return opened
    }

    /** The choice of a sort option: false when nothing starts, else the sheet shows the wait of the distance order. */
    fun beginSort(model: RecordFormModel, sort: StoreSort): Boolean {
        val picker = model.storePicker ?: return false
        if (!picker.beginSort(sort)) return false
        choosing = sort
        publish(model)
        return true
    }

    /** The request that [beginSort] started; the result runs in [context] and its state shows after it. */
    suspend fun completeSort(model: RecordFormModel, context: CoroutineContext = EmptyCoroutineContext) {
        val picker = model.storePicker ?: return
        try {
            withContext(context) { picker.completeSort() }
        } finally {
            choosing = null
            publish(model)
        }
    }

    fun tapStore(model: RecordFormModel, id: String): Boolean {
        val chosen = model.storePicker?.tapStore(id) ?: false
        publish(model)
        return chosen
    }

    fun cancelStorePicker(model: RecordFormModel): Boolean {
        val closed = model.storePicker?.cancel() ?: false
        publish(model)
        return closed
    }

    // --- 新增商店 ---

    fun openAddStore(model: RecordFormModel): Boolean {
        val opened = model.storePicker?.tapAddStore() != null
        publish(model)
        return opened
    }

    /** One edit of the open add store dialog. */
    fun editAddStore(model: RecordFormModel, edit: StoreFormModel.() -> Unit) {
        model.storePicker?.addForm?.edit()
        publish(model)
    }

    /** The tap on 使用目前位置: false when nothing starts, else the dialog shows the wait. */
    fun beginLocate(model: RecordFormModel): Boolean {
        val form = model.storePicker?.addForm ?: return false
        if (!form.beginLocate()) return false
        publish(model)
        return true
    }

    /** The request of the position that [beginLocate] started; the result runs in [context] and its state shows after it. */
    suspend fun locate(model: RecordFormModel, context: CoroutineContext = EmptyCoroutineContext) {
        val form = model.storePicker?.addForm ?: return
        try {
            withContext(context) { form.locate() }
        } finally {
            publish(model)
        }
    }

    fun cancelAddStore(model: RecordFormModel): Boolean {
        val closed = model.storePicker?.cancelAddStore() ?: false
        publish(model)
        return closed
    }

    /**
     * The tap on 儲存 of the add dialog: the dialog shows the save, [runner] saves (off the main thread), then the screen shows the
     * result: a saved store is chosen and both dialogs close; a failure keeps the dialog open with its message.
     */
    suspend fun saveNewStore(model: RecordFormModel, runner: BlockingRunner) {
        val picker = model.storePicker ?: return
        if (!picker.beginSaveNewStore()) return
        publish(model)
        try {
            runner.run { picker.saveNewStore() }
        } finally {
            publish(model)
        }
    }

    // --- 從過去品項帶入 ---

    fun openPastItems(model: RecordFormModel): Boolean {
        val opened = model.openPastItems() != null
        publish(model)
        return opened
    }

    /** Reads the items of the open sheet through [runner] (off the main thread); the sheet shows the wait before and the rows after. */
    suspend fun loadPastItems(model: RecordFormModel, runner: BlockingRunner) {
        val items = model.pastItems ?: return
        if (!items.needsLoad) return
        try {
            runner.run { items.load() }
        } finally {
            publish(model)
        }
    }

    /** The tap on 重試: false when the read did not fail, else the sheet shows the wait and the caller reads again. */
    fun retryPastItems(model: RecordFormModel): Boolean {
        val retried = model.pastItems?.tapRetry() ?: false
        publish(model)
        return retried
    }

    fun togglePastItem(model: RecordFormModel, key: String): Boolean {
        val changed = model.pastItems?.toggle(key) ?: false
        publish(model)
        return changed
    }

    fun bringInPastItems(model: RecordFormModel): Boolean {
        val closed = model.pastItems?.bringIn() ?: false
        publish(model)
        return closed
    }

    fun cancelPastItems(model: RecordFormModel): Boolean {
        val closed = model.pastItems?.cancel() ?: false
        publish(model)
        return closed
    }
}

// --- buttons ---

/**
 * An outlined pill button of the form (從過去品項帶入, 新增明細項目, the buttons of the sheets): 40 high, the label in the accent colour, a
 * 1dp border in the border colour. While [enabled] is false it is dimmed to [PILL_BUTTON_DISABLED_ALPHA] and takes no tap; [disabledTitle] is
 * then its spoken description (the Title of the specification).
 */
@Composable
internal fun PillButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    disabledTitle: String? = null,
    icon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val labelColor = tealFinanceOutlinedButtonLabelColor(scheme)
    DrawnControlSizes {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier
                .alpha(pillButtonAlpha(enabled))
                .semantics { if (!enabled && disabledTitle != null) stateDescription = disabledTitle },
            enabled = enabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = labelColor, disabledContentColor = labelColor),
            border = BorderStroke(1.dp, tealFinanceFieldOutlineColor(scheme)),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The filled pill button of a sheet (帶入): dimmed to [PILL_BUTTON_DISABLED_ALPHA] while it is off. */
@Composable
private fun FilledPillButton(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    DrawnControlSizes {
        Button(
            onClick = onClick,
            modifier = modifier.alpha(pillButtonAlpha(enabled)),
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(disabledContainerColor = scheme.primary, disabledContentColor = scheme.onPrimary),
        ) { Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}

// --- the store field ---

/**
 * 商店 (frames 77:563, 77:637, 77:711, 77:787): a field that opens the sheet, with the arrow, the `close` icon of a chosen store (title
 * 清除商店), or the spinner while the options load. After a failed read the field takes no tap, and the message with 重試 shows under it.
 */
@Composable
internal fun StoreFieldBlock(view: RecordFormView, onOpen: () -> Unit, onClear: () -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        val iconColor = tealFinanceFieldIconColor(MaterialTheme.colorScheme)
        PressField(
            value = view.storeName.orEmpty(),
            label = view.storeLabel,
            placeholder = view.storePlaceholder,
            error = null,
            enabled = view.storeEnabled,
            onClick = onOpen,
            trailing = {
                when (storeFieldTrailing(view.storeLook, view.showsClearStore)) {
                    StoreFieldTrailing.Spinner -> TealFinanceSpinner(pickFieldSpinner(PickForm.Record))
                    StoreFieldTrailing.Close -> Icon(
                        TealFinanceIcons.Close,
                        contentDescription = view.clearStoreTitle,
                        Modifier.size(24.dp).clickable(role = Role.Button, onClick = onClear),
                        tint = iconColor,
                    )
                    StoreFieldTrailing.Arrow -> Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp), tint = iconColor)
                }
            },
            kind = FieldKind.OptionPick,
            alpha = storeFieldAlpha(view.storeLook),
        )
        val message = view.storeError
        if (message != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                view.storeRetryLabel?.let { label ->
                    Text(
                        label,
                        Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onRetry).padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

// --- the line items ---

/** What the line items send: one handler for each field of an item, for the delete icon, and for the add button. */
internal class LineItemHandlers(
    val onName: (Long, String) -> Unit,
    val onUnitPrice: (Long, String) -> Unit,
    val onQuantity: (Long, String) -> Unit,
    val onDiscount: (Long, String) -> Unit,
    val onDelete: (Long) -> Unit,
    val onAdd: () -> Unit,
)

/** The items of the form (frames 76:634, 77:184, 77:294) with 新增明細項目 after them. Each item is a card; its fields draw the value of [view]. */
@Composable
internal fun LineItemsBlock(view: RecordFormView, handlers: LineItemHandlers) {
    view.lineItems.forEachIndexed { index, item ->
        LineItemCard(
            title = lineItemTitle(index + 1),
            item = item,
            currencyCode = view.lineItemCurrencyCode,
            handlers = handlers,
        )
    }
    PillButton(
        view.addLineItemLabel,
        enabled = view.addLineItemEnabled,
        onClick = handlers.onAdd,
        modifier = Modifier.fillMaxWidth(),
        disabledTitle = view.addLineItemDisabledTitle,
        icon = TealFinanceIcons.Add,
    )
}

/**
 * One item (frame 76:634): a card with the title and the `delete` icon (title 刪除明細項目), 品項名稱, 單價, 數量 and 折扣 side by side, and the
 * subtotal. The messages of 數量 and 折扣 show under their row.
 */
@Composable
private fun LineItemCard(title: String, item: LineItemView, currencyCode: String?, handlers: LineItemHandlers) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                Icon(
                    TealFinanceIcons.Delete,
                    contentDescription = LineItemTexts.DELETE_ITEM_TITLE,
                    Modifier.size(24.dp).clickable(role = Role.Button) { handlers.onDelete(item.key) },
                    tint = tealFinanceFieldIconColor(scheme),
                )
            }
            FormTextField(
                value = item.name,
                onValueChange = { handlers.onName(item.key, it) },
                label = LineItemTexts.NAME_LABEL,
                placeholder = LineItemTexts.NAME_PLACEHOLDER,
                error = item.nameError,
            )
            FormTextField(
                value = item.unitPrice,
                onValueChange = { handlers.onUnitPrice(item.key, it) },
                label = LineItemTexts.UNIT_PRICE_LABEL,
                placeholder = LineItemTexts.UNIT_PRICE_PLACEHOLDER,
                error = item.unitPriceError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                valueTransformation = ThousandsSeparatorTransformation,
                suffix = currencyCode,
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    FormTextField(
                        value = item.quantity,
                        onValueChange = { handlers.onQuantity(item.key, it) },
                        label = LineItemTexts.QUANTITY_LABEL,
                        placeholder = LineItemTexts.QUANTITY_PLACEHOLDER,
                        error = item.quantityError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        showMessage = false,
                    )
                }
                Box(Modifier.weight(1f)) {
                    FormTextField(
                        value = item.discount,
                        onValueChange = { handlers.onDiscount(item.key, it) },
                        label = LineItemTexts.DISCOUNT_LABEL,
                        placeholder = LineItemTexts.DISCOUNT_PLACEHOLDER,
                        error = item.discountError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        valueTransformation = ThousandsSeparatorTransformation,
                        suffix = currencyCode,
                        showMessage = false,
                    )
                }
            }
            quantityDiscountMessages(item).forEach { message ->
                Text(message, Modifier.fillMaxWidth().padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = scheme.error)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(LineItemTexts.SUBTOTAL_LABEL, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(scheme))
                Text(
                    item.subtotalText,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                )
            }
        }
    }
}

/** 整單折扣 (frame 76:634): shown while the form has items, with the currency code at its end. */
@Composable
internal fun ReceiptDiscountField(view: RecordFormView, onChange: (String) -> Unit) {
    FormTextField(
        value = view.receiptDiscountText,
        onValueChange = onChange,
        label = view.receiptDiscountLabel,
        placeholder = view.receiptDiscountPlaceholder,
        error = view.receiptDiscountError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        valueTransformation = ThousandsSeparatorTransformation,
        suffix = view.lineItemCurrencyCode,
    )
}

// --- the sheets ---

/** The area of the list of a sheet while it loads or shows a message (frames 78:479, 78:796, 78:1010 to 78:1188). */
private val SHEET_LIST_MESSAGE_HEIGHT = 120.dp

/** What the 選擇商店 sheet sends. */
internal class StorePickerHandlers(
    val onSort: (StoreSort) -> Unit,
    val onPick: (String) -> Unit,
    val onAdd: () -> Unit,
    val onCancel: () -> Unit,
)

/**
 * 選擇商店 as a bottom sheet (frames 78:261 to 78:796): the title, the sort, the error box of a failed position, the stores (with the
 * distance in the distance order), and 新增商店 and 取消. While the position is requested the list is a spinner and the sort is dimmed.
 */
@Composable
internal fun StorePickerSheet(state: StorePickerState, shownSort: StoreSort, handlers: StorePickerHandlers) {
    val scheme = MaterialTheme.colorScheme
    TealFinanceBottomSheet(onDismiss = handlers.onCancel) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP)) {
            Text(
                StorePickerTexts.TITLE,
                Modifier.padding(top = TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE),
                style = tealFinanceOverlayTitleStyle(MaterialTheme.typography),
                color = scheme.onSurface,
            )
            SortRow(shownSort, enabled = state.sortEnabled, onSort = handlers.onSort)
            state.message?.let { MessageBanner(it.text) }
            val emptyText = state.emptyText
            when {
                state.loading -> Box(Modifier.fillMaxWidth().height(SHEET_LIST_MESSAGE_HEIGHT), Alignment.Center) { TealFinanceSpinner(SpinnerKind.K1) }
                emptyText != null -> SheetMessage(emptyText)
                else -> LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP)) {
                    items(state.rows, key = { it.id }) { row ->
                        Row(
                            Modifier.fillMaxWidth().height(TEAL_FINANCE_SHEET_OPTION_HEIGHT).clickable(role = Role.Button) { handlers.onPick(row.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(row.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                            row.distanceText?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(scheme)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                PillButton(StorePickerTexts.ADD, enabled = true, onClick = handlers.onAdd, modifier = Modifier.weight(1f))
                PillButton(StorePickerTexts.CANCEL, enabled = true, onClick = handlers.onCancel, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** 排序 with its two options in one row (frame 78:261); dimmed while the position is requested. */
@Composable
private fun SortRow(shown: StoreSort, enabled: Boolean, onSort: (StoreSort) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = RadioButtonDefaults.colors(disabledSelectedColor = scheme.primary, disabledUnselectedColor = scheme.onSurfaceVariant)
    Row(
        Modifier.fillMaxWidth().alpha(pillButtonAlpha(enabled)).padding(vertical = 8.dp),
        Arrangement.spacedBy(20.dp),
        Alignment.CenterVertically,
    ) {
        Text(StorePickerTexts.SORT_LABEL, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        StoreSort.entries.forEach { sort ->
            Row(
                Modifier.selectable(selected = shown == sort, enabled = enabled, role = Role.RadioButton, onClick = { onSort(sort) }),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                RadioButton(selected = shown == sort, enabled = enabled, onClick = null, colors = colors)
                Text(sort.label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
            }
        }
    }
}

/** The text that takes the place of a list in a sheet: centred, muted (frames 78:796, 78:1188). */
@Composable
private fun SheetMessage(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = SHEET_LIST_MESSAGE_HEIGHT), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}

/** What the 從過去品項帶入 sheet sends. */
internal class PastItemsHandlers(
    val onToggle: (String) -> Unit,
    val onRetry: () -> Unit,
    val onBringIn: () -> Unit,
    val onCancel: () -> Unit,
)

/**
 * 從過去品項帶入 as a bottom sheet (frames 78:895 to 78:1188): a checkbox row for each item with its latest price, the wait, the failure with
 * 重試, or the empty text; 取消 and 帶入 (off until an item is checked). An unchecked row beyond the limit is dimmed and takes no tap.
 */
@Composable
internal fun PastItemsSheet(state: PastItemsState, handlers: PastItemsHandlers) {
    val scheme = MaterialTheme.colorScheme
    TealFinanceBottomSheet(onDismiss = handlers.onCancel) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP)) {
            Text(
                PastItemsTexts.TITLE,
                Modifier.padding(top = TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE),
                style = tealFinanceOverlayTitleStyle(MaterialTheme.typography),
                color = scheme.onSurface,
            )
            val failed = state.failedMessage
            val emptyText = state.emptyText
            when {
                state.loading -> Box(Modifier.fillMaxWidth().height(SHEET_LIST_MESSAGE_HEIGHT), Alignment.Center) { TealFinanceSpinner(SpinnerKind.K1) }
                failed != null -> Column(
                    Modifier.fillMaxWidth().heightIn(min = SHEET_LIST_MESSAGE_HEIGHT),
                    Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    Alignment.CenterHorizontally,
                ) {
                    Text(failed, style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                    state.retryLabel?.let { label ->
                        DrawnControlSizes { FormOutlinedButton(onClick = handlers.onRetry) { Text(label, style = MaterialTheme.typography.labelLarge) } }
                    }
                }
                emptyText != null -> SheetMessage(emptyText)
                else -> LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP)) {
                    items(state.rows, key = { it.key }) { row -> PastItemRowView(row, handlers.onToggle) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                PillButton(PastItemsTexts.CANCEL, enabled = true, onClick = handlers.onCancel, modifier = Modifier.weight(1f))
                FilledPillButton(PastItemsTexts.BRING_IN, enabled = state.canBringIn, onClick = handlers.onBringIn, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** One row: the checkbox (24 with a box of 18, radius 3), the name, and the latest price in muted 14 (frame 78:895). */
@Composable
private fun PastItemRowView(row: PastItemRow, onToggle: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val look = pastItemRowLook(row)
    val disabledTitle = row.disabledTitle.takeIf { !row.enabled }
    Row(
        Modifier
            .fillMaxWidth()
            .height(TEAL_FINANCE_SHEET_OPTION_HEIGHT)
            .alpha(look.alpha)
            .toggleable(value = row.checked, enabled = row.enabled, role = Role.Checkbox, onValueChange = { onToggle(row.key) })
            .semantics { if (disabledTitle != null) stateDescription = disabledTitle },
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), Alignment.Center) {
            val shape = RoundedCornerShape(3.dp)
            if (row.checked) {
                Box(Modifier.size(18.dp).clip(shape).background(scheme.primary), Alignment.Center) {
                    Icon(TealFinanceIcons.Check, contentDescription = null, Modifier.size(14.dp), tint = scheme.onPrimary)
                }
            } else {
                Box(Modifier.size(18.dp).border(2.dp, tealFinanceSecondaryTextColor(scheme), shape))
            }
        }
        Text(
            row.name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (look.nameMedium) FontWeight.Medium else FontWeight.Normal,
            ),
            color = if (look.nameAccent) scheme.primary else scheme.onSurface,
        )
        Text(row.priceText, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(scheme))
    }
}
