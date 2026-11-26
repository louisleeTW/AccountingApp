package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.TEAL_FINANCE_CATEGORY_ACTION_SIZE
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
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        if (!hasModel) showList(ENTERING.copy(loading = false))
        show(QUERY_FAILED_MESSAGE, true)
    }
}

/**
 * The option that the dropdown shows. While the position of the distance order is requested the page still holds the old sort,
 * and the dropdown already shows the option that the user picked (frame 126:2); a failed request gives the old option back.
 */
internal fun shownSort(state: StoreListState, choosing: StoreSort?): StoreSort =
    if (state.loading && !state.sortEnabled && choosing != null) choosing else state.sort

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
internal val ENTERING = StoreListState(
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
    var model by remember { mutableStateOf<StoreListModel?>(null) }
    val latestOnMessage by rememberUpdatedState(onMessage)
    val screen = remember { StoreScreenState(ENTERING) { text, isError -> latestOnMessage(text, isError) } }
    var working by remember { mutableStateOf(false) }

    /** An error that no model caught (the database cannot open): the query failure shows. */
    fun failed() {
        working = false
        screen.failed(hasModel = model != null)
    }

    /** Runs [block] off the caller; an error that no model caught shows the failure, and [after] runs at the end. */
    fun launchGuarded(after: () -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                rethrowCancellation(e)
                failed()
            } finally {
                after()
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val m = app.db { StoreListModel(it.stores, source, app.storeListMemory) }
            model = m
            screen.showList(m.open())
            screen.showList(app.db { m.load() })
        } catch (e: Exception) {
            rethrowCancellation(e)
            failed()
        }
    }

    /** One tap that reads first (edit, disable); a second tap while it runs does nothing. */
    fun tap(run: suspend (StoreListModel) -> Unit) {
        val m = model ?: return
        if (working || !m.acceptsTaps) return
        working = true
        launchGuarded(after = { working = false }) { run(m) }
    }

    fun pickSort(sort: StoreSort) {
        val m = model ?: return
        if (!m.beginSort(sort)) return
        screen.choosing = sort
        screen.showList(m.state)
        // The position is requested here; the permission question needs the main thread of its own and the reads need an I/O thread.
        launchGuarded(after = { screen.choosing = null }) {
            screen.showList(withContext(Dispatchers.IO) { m.completeSort() })
        }
    }

    fun enable(id: String) {
        val m = model ?: return
        if (!m.beginEnable()) return
        screen.showList(m.state)
        launchGuarded { screen.showList(app.db { m.enable(id) }) }
    }

    fun openAdd() = tap { m -> screen.openDialog(app.db { m.tapAdd() }, m) }

    fun openEdit(id: String) = tap { m -> screen.openDialog(app.db { m.tapEdit(id) }, m) }

    fun openDisable(id: String) = tap { m ->
        app.db { m.tapDisable(id) }
        screen.showList(m.state)
    }

    fun confirmDisable() {
        val m = model ?: return
        if (!m.beginDisable()) return
        screen.showList(m.state)
        launchGuarded { screen.showList(app.db { m.confirmDisable() }) }
    }

    fun locate(form: StoreFormModel) {
        launchGuarded {
            if (screen.beginLocate(form)) screen.locate(form, Dispatchers.IO)
        }
    }

    fun saveForm() {
        val m = model ?: return
        launchGuarded { screen.saveForm(m) { app.db { m.saveForm() } } }
    }

    fun cancelForm() {
        val m = model ?: return
        if (m.cancelForm()) screen.showList(m.state)
    }

    val state = screen.list
    Column(Modifier.fillMaxSize()) {
        PageTopBar(StoreListTexts.TITLE, onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(TEAL_FINANCE_LIST_PAGE_PADDING),
            verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP),
        ) {
            // The row is 60 high (frame 90:34): the add button is 130 wide, the sort field up to 220 (`StoreListLayout`, the narrower phone gets the narrower field).
            DrawnControlSizes {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val widths = StoreListLayout.actionRow(maxWidth.value.toInt())
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT),
                        Arrangement.spacedBy(StoreListLayout.ACTION_GAP_DP.dp),
                        Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(widths.sortFieldDp.dp)) {
                            FormDropdownField(
                                label = StoreListTexts.SORT_LABEL,
                                options = StoreSort.entries.map { it to it.label },
                                selected = shownSort(state, screen.choosing),
                                enabled = state.sortEnabled,
                                onPick = ::pickSort,
                            )
                        }
                        Button(
                            onClick = ::openAdd,
                            modifier = Modifier.width(widths.addButtonDp.dp),
                            contentPadding = PaddingValues(horizontal = 24.dp),
                        ) {
                            Icon(TealFinanceIcons.Add, contentDescription = null, Modifier.size(18.dp))
                            Text(StoreListTexts.ADD, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium)) {
                StoreTable(
                    state = state,
                    onEdit = ::openEdit,
                    onDisable = ::openDisable,
                    onEnable = ::enable,
                )
                if (state.busy) SavingLayer(savingLayerOf(LayerKind.CategoryList))
            }
        }
    }

    ReportDialogOpen(state.formOpen || state.disableDialog != null, onDialogChange)
    val formModel = model?.form
    val formState = screen.form
    if (state.formOpen && formModel != null && formState != null) {
        StoreFormDialog(
            state = formState,
            onName = { screen.editForm(formModel) { setName(it) } },
            onNote = { screen.editForm(formModel) { setNote(it) } },
            onLocate = { locate(formModel) },
            onClearLocation = { screen.editForm(formModel) { clearLocation() } },
            onCancel = ::cancelForm,
            onSave = ::saveForm,
        )
    }
    state.disableDialog?.let { dialog ->
        StoreDisableDialogView(
            dialog = dialog,
            onCancel = { model?.let { screen.showList(it.cancelDisable()) } },
            onConfirm = ::confirmDisable,
        )
    }
}

/** The table area under the page actions: loading card, the empty text, or the cards. Nothing before the first read ended. */
@Composable
private fun StoreTable(
    state: StoreListState,
    onEdit: (String) -> Unit,
    onDisable: (String) -> Unit,
    onEnable: (String) -> Unit,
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
                    onAction = { action ->
                        when (action) {
                            StoreAction.EDIT -> onEdit(row.id)
                            StoreAction.DISABLE -> onDisable(row.id)
                            StoreAction.ENABLE -> onEnable(row.id)
                        }
                    },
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
                            StoreAction.EDIT -> StoreActionIcon(R.drawable.ic_category_edit, action.label, muted) { onAction(action) }
                            StoreAction.DISABLE -> StoreActionIcon(R.drawable.ic_category_visibility_off, action.label, muted) { onAction(action) }
                            StoreAction.ENABLE -> StoreActionIcon(R.drawable.ic_category_visibility, action.label, MaterialTheme.colorScheme.primary) { onAction(action) }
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

@Composable
private fun StoreActionIcon(drawable: Int, description: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, Modifier.size(TEAL_FINANCE_CATEGORY_ACTION_SIZE)) {
        Icon(painterResource(drawable), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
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
private fun StoreFormDialog(
    state: StoreFormState,
    onName: (String) -> Unit,
    onNote: (String) -> Unit,
    onLocate: () -> Unit,
    onClearLocation: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    DialogFrame(
        title = state.title,
        saving = state.saving,
        savingLayer = LayerKind.CategoryDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton(
                StoreFormTexts.CANCEL, DialogButtonLook.READY, DialogKind.InputDialog, onCancel,
                TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS, enabled = state.canCancel,
            )
            SaveButton(look = state.saveLook, onClick = onSave)
        },
    ) {
        FormTextField(
            value = state.name,
            onValueChange = onName,
            label = StoreFormTexts.NAME_LABEL_REQUIRED,
            placeholder = StoreFormTexts.NAME_PLACEHOLDER,
            error = state.nameError,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
        LocationBlock(state, onLocate, onClearLocation)
        FormTextField(
            value = state.note,
            onValueChange = onNote,
            label = StoreFormTexts.NOTE_LABEL,
            placeholder = StoreFormTexts.NOTE_PLACEHOLDER,
            error = state.noteError,
            accentLabelWhenFocused = true,
            layout = TEAL_FINANCE_FORM_FIELD_LAYOUT,
        )
    }
}

/** 位置 (frame 93:309): the label 21, the value 24, then the buttons 40 high, 8 apart; 清除位置 shows only while a location is set. */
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
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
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
