package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FORM_FIELD_LAYOUT
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_PAGE_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_LABEL_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_TYPE_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_FIELD_VALUE_LINE
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.StoreAction
import com.accountingapp.presentation.StoreDisableDialog
import com.accountingapp.presentation.StoreFormModel
import com.accountingapp.presentation.StoreFormState
import com.accountingapp.presentation.StoreFormTexts
import com.accountingapp.presentation.StoreListLayout
import com.accountingapp.presentation.StoreListModel
import com.accountingapp.presentation.StoreListState
import com.accountingapp.presentation.StoreListTexts
import com.accountingapp.presentation.StoreRow
import com.accountingapp.presentation.StoreSort
import com.accountingapp.presentation.UserMessage
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * What the store screens draw: the state of the page and of the open dialog, each an immutable value that a model hands out. A
 * screen puts every new value here after each call of a model, so each edit changes a Compose state that the body reads and
 * the dialog draws again (a state that is the same value draws nothing new). [choosing] is the option that the user picked and
 * whose position is still requested.
 *
 * The steps "call the model, then show its state" are functions of this class, so a test runs the same steps as the screen. A
 * message of a model goes to [show] once (the page and the dialog each have a relay); [show] is the snackbar of the page.
 */
internal class StoreScreenState(initial: StoreListState, private val show: (String, Boolean) -> Unit = { _, _ -> }) {
    private val listMessages = MessageRelay(show)
    private val formMessages = MessageRelay(show)

    var list by mutableStateOf(initial)
        private set
    var form by mutableStateOf<StoreFormState?>(null)
        private set
    var choosing by mutableStateOf<StoreSort?>(null)

    /** A page state: the dialog goes when the page says it is closed, and the page message shows once. */
    fun showList(state: StoreListState) {
        list = state
        if (!state.formOpen) form = null
        listMessages.offer(state.message)
    }

    /** A dialog state (null: no dialog): the dialog message shows once. */
    fun showForm(state: StoreFormState?) {
        form = state
        formMessages.offer(state?.message)
    }

    /** A tap on add or edit gave [opened] (null: no dialog opens). A new dialog counts its messages from 1 again. */
    fun openDialog(opened: StoreFormModel?, model: StoreListModel) {
        if (opened != null) {
            formMessages.reset()
            form = opened.state
        }
        showList(model.state)
    }

    /** One edit of the open dialog: the model changes, then its new state goes to the screen. */
    fun editForm(model: StoreFormModel, edit: StoreFormModel.() -> Unit) {
        model.edit()
        showForm(model.state)
    }

    /** The tap on 使用目前位置: false when nothing starts, else the dialog shows the wait. */
    fun beginLocate(model: StoreFormModel): Boolean {
        if (!model.beginLocate()) return false
        showForm(model.state)
        return true
    }

    /** The request of the position that [beginLocate] started; the result runs in [context] and its state shows after it. */
    suspend fun locate(model: StoreFormModel, context: CoroutineContext = EmptyCoroutineContext) {
        showForm(withContext(context) { model.locate() })
    }

    /**
     * The tap on 儲存: the dialog shows the save, [write] saves (off the main thread), then the dialog or the page shows the
     * result. Nothing is written when the dialog may not save.
     */
    suspend fun saveForm(model: StoreListModel, write: suspend () -> StoreListState) {
        val open = model.form ?: return
        if (!model.beginSaveForm()) return
        showForm(open.state)
        val after = write()
        if (after.formOpen) showForm(open.state)
        showList(after)
    }

    /**
     * An error that no model caught. The dropdown goes back to the sort of the list. Without a model (the database did not
     * open) the page has no read to wait for: the loading ends, and the page shows no rows. The query failure shows.
     */
    fun failed(hasModel: Boolean) {
        choosing = null
        if (!hasModel) showList(STORE_LIST_ENTERING.copy(loading = false))
        show(QUERY_FAILED_MESSAGE, true)
    }
}

/**
 * The option that the dropdown shows. While the position of the distance order is requested the page still holds the old sort,
 * and the dropdown already shows the option that the user picked (frame 126:2); a failed request gives the old option back.
 */
internal fun shownSort(state: StoreListState, choosing: StoreSort?): StoreSort =
    shownSort(state.loading, state.sortEnabled, state.sort, choosing)

/** The rule of [shownSort] for a state with these three fields (the store list and the 選擇商店 sheet of the record form hold them). */
internal fun shownSort(loading: Boolean, sortEnabled: Boolean, sort: StoreSort, choosing: StoreSort?): StoreSort =
    if (loading && !sortEnabled && choosing != null) choosing else sort

/** Passes each message of a model to the page once: the same message (same serial) offered again shows nothing. */
internal class MessageRelay(private val show: (String, Boolean) -> Unit) {
    private var last: UserMessage? = null

    /** A new dialog counts its messages from 1 again: its first message must show even when it equals the last one of the dialog before. */
    fun reset() {
        last = null
    }

    fun offer(message: UserMessage?) {
        if (message == null || message == last) return
        last = message
        show(message.text, message.isError)
    }
}

/** The page before its model exists: the loading state of the entry. */
internal val STORE_LIST_ENTERING = StoreListState(
    sort = StoreSort.DEFAULT,
    loading = true,
    sortEnabled = true,
    rows = emptyList(),
    emptyText = null,
    busy = false,
    message = null,
    disableDialog = null,
    formOpen = false,
)

/**
 * The 商店清單 page: sort dropdown, add button, the stores as cards, and the add, edit and disable dialogs. Every decision (rows,
 * order, messages, the masks, what a dialog does) comes from [StoreListModel] and [StoreFormModel] of `:shared`; this code draws
 * their state and sends the taps to them. The reads and writes run off the main thread, as in the other pages.
 */
@Composable
fun StoreListScreen(
    app: AppContainer,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val source = rememberDeviceLocationSource()
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val screen = remember { StoreScreenState(STORE_LIST_ENTERING) { text, isError -> latestOnMessage(text, isError) } }
    val actions = remember {
        StoreScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
        )
    }

    LaunchedEffect(Unit) {
        actions.enter { app.db { StoreListModel(it.stores, source, app.storeListMemory) } }
    }

    val state = screen.list
    Column(Modifier.fillMaxSize()) {
        PageTopBar(StoreListTexts.TITLE, onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(TEAL_FINANCE_LIST_PAGE_PADDING),
            verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP),
        ) {
            StoreListActionRow(
                sortField = {
                    FormDropdownField(
                        label = StoreListTexts.SORT_LABEL,
                        options = StoreSort.entries.map { it to it.label },
                        selected = shownSort(state, screen.choosing),
                        enabled = state.sortEnabled,
                        onPick = actions::pickSort,
                    )
                },
                onAdd = actions::openAdd,
            )
            Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium)) {
                StoreTable(
                    state = state,
                    onRowAction = actions::onRowAction,
                )
                if (state.busy) SavingLayer(savingLayerOf(LayerKind.CategoryList))
            }
        }
    }

    ReportDialogOpen(state.formOpen || state.disableDialog != null, onDialogChange)
    val formModel = actions.model?.form
    val formState = screen.form
    if (state.formOpen && formModel != null && formState != null) {
        StoreFormDialog(state = formState, handlers = actions.formHandlers(formModel))
    }
    state.disableDialog?.let { dialog ->
        StoreDisableDialogView(dialog = dialog, onCancel = actions::cancelDisable, onConfirm = actions::confirmDisable)
    }
}

/**
 * The action row of the 商店清單 page: the sort field and the button 新增商店. The row is 60 high (frame 90:34): the add button is
 * 130 wide, the sort field up to 220 (`StoreListLayout`, the narrower phone gets the narrower field). 130 leaves exactly the four
 * characters of the label at font scale 1.0, so with a larger system font the button grows to keep its label on one line, and the
 * sort field gives up that width.
 */
@Composable
internal fun StoreListActionRow(sortField: @Composable () -> Unit, onAdd: () -> Unit) {
    DrawnControlSizes {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widths = StoreListLayout.actionRow(maxWidth.value.toInt())
            Row(
                Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT),
                Arrangement.spacedBy(StoreListLayout.ACTION_GAP_DP.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f, fill = false).widthIn(max = widths.sortFieldDp.dp)) { sortField() }
                Button(
                    onClick = onAdd,
                    modifier = Modifier.widthIn(min = widths.addButtonDp.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                ) {
                    Icon(TealFinanceIcons.Add, contentDescription = null, Modifier.size(18.dp))
                    Text(StoreListTexts.ADD, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** The table area under the page actions: loading card, the empty text, or the cards. Nothing before the first read ended. */
@Composable
private fun StoreTable(
    state: StoreListState,
    onRowAction: (StoreAction, String) -> Unit,
) {
    val emptyText = state.emptyText
    when {
        state.loading -> LoadingCard(LoadingSite.CategoryList, margin = 0.dp)
        emptyText != null -> TableMessageCard(TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL) {
            // 96 high, the text line 21 centred in it (frame 90:604).
            SecondaryText(emptyText, Modifier.lineBox(TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE))
        }
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CATEGORY_CARD_GAP)) {
            items(state.rows, key = { it.id }) { row ->
                StoreCard(
                    row = row,
                    onAction = { action -> onRowAction(action, row.id) },
                )
            }
        }
    }
}

/** The lines of a card (frame 90:46): the name 24, the state tag and the location 20, the note 18, 2 apart; the card is 92 high. */
private val STORE_SUMMARY_ROW_HEIGHT = 20.dp
private val STORE_NOTE_LINE = 18.dp

/**
 * One store as a card: the name, then the state tag with the location (and the distance in the distance order), then the note,
 * with the action icons on the right, centred in the card. The name of a disabled store takes the muted colour.
 */
@Composable
private fun StoreCard(row: StoreRow, onAction: (StoreAction) -> Unit) {
    val muted = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(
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
                Row(
                    Modifier.heightIn(min = STORE_SUMMARY_ROW_HEIGHT),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    StatusTag(row.stateText, row.enabled)
                    SummaryText(row.summaryLocation)
                    row.summaryDistance?.let { SummaryText(it) }
                }
                SummaryText(row.summaryNote, Modifier.lineBox(STORE_NOTE_LINE), maxLines = 1)
            }
            // 40 x 40 buttons side by side (frame 90:54); the touch target of each is still 48.
            DrawnControlSizes {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    row.actions.forEach { action ->
                        when (action) {
                            StoreAction.EDIT -> ActionIcon(R.drawable.ic_category_edit, action.label, muted) { onAction(action) }
                            StoreAction.DISABLE -> ActionIcon(R.drawable.ic_category_visibility_off, action.label, muted) { onAction(action) }
                            StoreAction.ENABLE -> ActionIcon(R.drawable.ic_category_visibility, action.label, MaterialTheme.colorScheme.primary) { onAction(action) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryText(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 停用 (frames 94:1085, 94:1228, 94:1496): the texts and the look of the buttons come from [StoreDisableDialog]. */
@Composable
private fun StoreDisableDialogView(dialog: StoreDisableDialog, onCancel: () -> Unit, onConfirm: () -> Unit) {
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        savingLayer = LayerKind.DisableDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(dialog.cancelLabel, dialog.buttonLook, DialogKind.DisableCategory, onCancel)
            DialogConfirmButton(dialog.confirmLabel, dialog.buttonLook, DialogKind.DisableCategory, onConfirm)
        },
    ) {
        Text(dialog.body, style = MaterialTheme.typography.bodyLarge, color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme))
    }
}

/**
 * The add and edit dialog (frames 93:2 to 94:964): the name, the location with its two buttons, and the note. Every value, the
 * button states and the texts come from [state]; while the position is requested 使用目前位置 shows a spinner and 取消 and 儲存
 * are off, and while the save runs a layer covers the dialog.
 */
@Composable
internal fun StoreFormDialog(
    state: StoreFormState,
    handlers: StoreFormHandlers,
) {
    DialogFrame(
        title = state.title,
        saving = state.saving,
        savingLayer = LayerKind.CategoryDialog,
        onDismiss = handlers.onCancel,
        actions = {
            DialogCancelButton(
                StoreFormTexts.CANCEL, DialogButtonLook.READY, DialogKind.InputDialog, handlers.onCancel,
                TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS, enabled = state.canCancel,
            )
            SaveButton(look = state.saveLook, onClick = handlers.onSave)
        },
    ) {
        FormTextField(
            value = state.name,
            onValueChange = handlers.onName,
            label = StoreFormTexts.NAME_LABEL_REQUIRED,
            placeholder = StoreFormTexts.NAME_PLACEHOLDER,
            error = state.nameError,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
        LocationBlock(state, handlers.onLocate, handlers.onClearLocation)
        FormTextField(
            value = state.note,
            onValueChange = handlers.onNote,
            label = StoreFormTexts.NOTE_LABEL,
            placeholder = StoreFormTexts.NOTE_PLACEHOLDER,
            error = state.noteError,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
    }
}

/**
 * 位置 (frame 93:309): the label 21, the value 24, then the buttons 40 high, 8 apart; 清除位置 shows only while a location is set.
 * The two buttons leave 8 of the dialog width at font scale 1.0, so with a larger system font 清除位置 goes to the next line and
 * each label stays on one line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationBlock(state: StoreFormState, onLocate: () -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_TYPE_LABEL_GAP)) {
        Text(
            StoreFormTexts.LOCATION_LABEL,
            Modifier.lineBox(TEAL_FINANCE_TYPE_LABEL_LINE),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            state.locationText,
            Modifier.lineBox(TEAL_FINANCE_FIELD_VALUE_LINE),
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.location != null) MaterialTheme.colorScheme.onSurface else tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
        DrawnControlSizes {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FormOutlinedButton(
                    onClick = onLocate,
                    enabled = state.canUseLocation,
                    contentPadding = PaddingValues(start = 14.dp, end = 16.dp),
                ) {
                    if (state.locating) {
                        TealFinanceSpinner(SpinnerKind.K5, Modifier.size(18.dp))
                    } else {
                        Icon(TealFinanceIcons.MyLocation, contentDescription = null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(StoreFormTexts.USE_LOCATION, style = MaterialTheme.typography.labelLarge)
                }
                if (state.showsClearLocation) {
                    FormOutlinedButton(
                        onClick = onClear,
                        enabled = state.canClearLocation,
                        contentPadding = PaddingValues(start = 14.dp, end = 16.dp),
                    ) {
                        Icon(TealFinanceIcons.LocationOff, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(StoreFormTexts.CLEAR_LOCATION, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
