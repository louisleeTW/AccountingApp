package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_HINT_BLOCK
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_PICK_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_RETRY_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_SHEET_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_OPTION_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceFieldIconColor
import com.accountingapp.app.theme.tealFinanceOverlayTitleStyle
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.app.theme.tealFinanceSheetGroupTitleStyle
import com.accountingapp.app.theme.tealFinanceSheetOptionTextStyle
import com.accountingapp.presentation.CardField
import com.accountingapp.presentation.CardFormModel
import com.accountingapp.presentation.CardFormTarget
import com.accountingapp.presentation.CardFormTexts
import com.accountingapp.presentation.CardFormView
import com.accountingapp.presentation.CardOptionsRead
import com.accountingapp.presentation.CardSaveOutcome
import com.accountingapp.presentation.FormCancelResult
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope

/**
 * The rows of the form, from the top (the order of the frames 200:28, 200:67, 200:118, 202:277). 繳款截止日 shows only while 結帳日 has a
 * value, and 回饋帳戶 only while 回饋率 has a value; the error box of a failed options read is above the name.
 */
internal enum class CardFormRow { OptionsError, Name, BoundAccount, ClosingDay, DueDay, RewardRate, RewardAccount, InitialUnpaid }

internal fun cardFormRows(view: CardFormView): List<CardFormRow> = buildList {
    if (view.optionsError != null) add(CardFormRow.OptionsError)
    add(CardFormRow.Name)
    add(CardFormRow.BoundAccount)
    add(CardFormRow.ClosingDay)
    if (view.showsDueDay) add(CardFormRow.DueDay)
    add(CardFormRow.RewardRate)
    if (view.showsRewardAccount) add(CardFormRow.RewardAccount)
    add(CardFormRow.InitialUnpaid)
}

/** The area under the bar: the spinner while the card of an edit is read, the form, or nothing (an add form before its model exists). */
internal enum class CardFormArea { Loading, Form, Blank }

/**
 * What the form draws for a state (frames 200:28, 200:623, 202:148, 202:363): the title of the bar, the area under it, whether the
 * button row shows (the loading frame of an edit has none), whether the mask of a save covers the whole screen, and the discard dialog.
 */
internal data class CardFormParts(
    val title: String,
    val area: CardFormArea,
    val showsButtons: Boolean,
    val showsSavingMask: Boolean,
    val showsDiscardDialog: Boolean,
)

internal fun cardFormParts(view: CardFormView?, editId: String?): CardFormParts {
    val title = CardFormModel.titleFor(editId)
    if (view == null) {
        return CardFormParts(title, if (editId != null) CardFormArea.Loading else CardFormArea.Blank, false, false, false)
    }
    val area = if (view.cardLoading) CardFormArea.Loading else CardFormArea.Form
    return CardFormParts(
        title = title,
        area = area,
        showsButtons = area == CardFormArea.Form,
        showsSavingMask = view.saving,
        showsDiscardDialog = view.discardDialogOpen,
    )
}

/** What a pick field draws at its end: the loading ring while the options are read, else the arrow (frames 202:222, 200:28). */
internal enum class PickTrailing { Spinner, Arrow }

internal fun cardPickTrailing(view: CardFormView): PickTrailing = if (view.optionsLoading) PickTrailing.Spinner else PickTrailing.Arrow

/** A row of a bottom sheet: the title of a group (the reward account sheet) or an option with its mark of the chosen one. */
internal sealed class CardSheetRow {
    data class GroupTitle(val text: String) : CardSheetRow()
    data class Option(val id: String, val label: String, val selected: Boolean) : CardSheetRow()
}

internal fun boundSheetRows(view: CardFormView): List<CardSheetRow.Option> =
    view.boundOptions.map { CardSheetRow.Option(it.id, it.label, it.id == view.form.boundAccountId) }

/** The reward account sheet (frame 200:263): each group with its title, then its accounts, in the order of the model. */
internal fun rewardSheetRows(view: CardFormView): List<CardSheetRow> = view.rewardGroups.flatMap { group ->
    listOf<CardSheetRow>(CardSheetRow.GroupTitle(group.title)) + group.options.map { CardSheetRow.Option(it.id, it.label, it.id == view.form.rewardAccountId) }
}

/** The text of a pick field: the name of the chosen account, or empty (the placeholder shows) when the options do not hold the choice. */
internal fun cardBoundValue(view: CardFormView): String = view.boundOptions.firstOrNull { it.id == view.form.boundAccountId }?.label.orEmpty()

internal fun cardRewardValue(view: CardFormView): String =
    view.rewardGroups.flatMap { it.options }.firstOrNull { it.id == view.form.rewardAccountId }?.label.orEmpty()

/**
 * How the form ends. [message] shows as a snackbar on the page that shows next ([isError] picks the look); [target] is the page that the
 * model names (an archived or missing card), or null for the page before the form.
 */
internal data class CardFormLeave(val message: String?, val isError: Boolean, val target: CardFormTarget?)

/** The page that shows after the form (信用卡-新增編輯.md 情境: 返回進入此頁前的頁面並重新載入). */
internal sealed class CardFormDestination {
    data object AccountList : CardFormDestination()
    data class CardPage(val cardId: String) : CardFormDestination()
}

/**
 * The page before the form is the account list for an add and the card page of the card for an edit. A target of the model wins: the
 * card page for an archived card, the account list for a card that is gone (and for an add, which has no card page).
 */
internal fun cardFormDestination(editId: String?, target: CardFormTarget?): CardFormDestination = when (target) {
    CardFormTarget.Accounts -> CardFormDestination.AccountList
    CardFormTarget.CardPage, null -> editId?.let { CardFormDestination.CardPage(it) } ?: CardFormDestination.AccountList
}

/**
 * What the form draws: the [CardFormView] that the model hands out. The model is a plain object that Compose cannot observe, so [publish]
 * takes a new immutable view after every call of the model into a `mutableStateOf` value; the composables get that value, so Compose
 * compares it and redraws what changed (a view that is equal draws nothing).
 */
internal class CardFormScreenState {
    var view by mutableStateOf<CardFormView?>(null)
        private set

    fun publish(model: CardFormModel?) {
        view = model?.view()
    }

    /** One edit of the form: the model changes, then its new view goes to the screen. */
    fun edit(model: CardFormModel, edit: CardFormModel.() -> Unit) {
        model.edit()
        publish(model)
    }
}

/**
 * Every handler of the form: what an edit of a field, a tap on a button, a link, or a dialog action does. The composable only passes
 * these handlers on, and a test runs the same handlers. A handler calls the model, puts the new view on the [screen], and runs the reads
 * and the write in [runner] (off the main thread). The form ends once, through [onLeave].
 */
internal class CardFormScreenActions(
    private val screen: CardFormScreenState,
    scope: CoroutineScope,
    private val runner: BlockingRunner,
    private val onMessage: (String, Boolean) -> Unit,
    private val onLeave: (CardFormLeave) -> Unit,
    private val onLink: (FormLink) -> Unit,
) {
    private var model: CardFormModel? = null
    private var left = false

    private val guard = GuardedLaunch(scope) { onMessage(QUERY_FAILED_MESSAGE, true) }

    private fun leave(leave: CardFormLeave) {
        if (left) return
        left = true
        onLeave(leave)
    }

    /**
     * Enters the form: [create] makes the model (it opens the database); an edit shows the loading area until the card is read; a card that
     * cannot be edited ends the form with its message; then the options load. An error that no model caught ends the form with the query failure.
     */
    suspend fun enter(create: suspend () -> CardFormModel) {
        try {
            val m = model ?: create().also { model = it }
            m.open()
            screen.publish(m)
            if (m.state.cardLoading) {
                val exit = m.finishCardRead(runner.run { m.readCard() })
                if (exit != null) {
                    leave(CardFormLeave(exit.message, true, exit.target))
                    return
                }
                screen.publish(m)
            }
            loadOptions(m)
        } catch (e: Exception) {
            rethrowCancellation(e)
            if (model == null) leave(CardFormLeave(QUERY_FAILED_MESSAGE, true, null)) else onMessage(QUERY_FAILED_MESSAGE, true)
        }
    }

    private suspend fun loadOptions(m: CardFormModel) {
        val read = try {
            runner.run { m.readOptions() }
        } catch (e: Exception) {
            rethrowCancellation(e)
            CardOptionsRead.Failed
        }
        m.finishOptionsRead(read)
        screen.publish(m)
    }

    private fun edit(block: CardFormModel.() -> Unit) {
        val m = model ?: return
        screen.edit(m, block)
    }

    fun setName(text: String) = edit { setName(text) }

    fun selectBound(id: String) = edit { selectBoundAccount(id) }

    fun setClosingDay(text: String) = edit { setClosingDay(text) }

    fun setDueDay(text: String) = edit { setDueDay(text) }

    fun setRewardRate(text: String) = edit { setRewardRate(text) }

    fun selectReward(id: String) = edit { selectRewardAccount(id) }

    fun setInitialUnpaid(text: String) = edit { setInitialUnpaid(text) }

    /** The user opened a select and left it without a choice (the sheet was dismissed). */
    fun touch(field: CardField) = edit { touch(field) }

    /** The tap on 重試 of the error box: the options load again. */
    fun retry() {
        val m = model ?: return
        if (!m.tapRetry()) return
        screen.publish(m)
        guard.launch { loadOptions(m) }
    }

    /** The tap on 前往新增帳戶: the form is left and its input is not kept. */
    fun addAccountLink() {
        val m = model ?: return
        m.tapAddAccountLink()?.let(onLink)
    }

    /** The tap on 取消, on `arrow_back`, or the system back key. */
    fun cancel() {
        val m = model ?: return leave(CardFormLeave(null, false, null))
        when (m.tapCancel()) {
            FormCancelResult.Leave -> leave(CardFormLeave(null, false, null))
            FormCancelResult.ShowDiscardDialog -> screen.publish(m)
            FormCancelResult.Ignored -> Unit
        }
    }

    fun cancelDiscard() {
        val m = model ?: return
        m.cancelDiscard()
        screen.publish(m)
    }

    fun confirmDiscard() {
        val m = model ?: return
        if (m.confirmDiscard()) leave(CardFormLeave(null, false, null))
    }

    /** The tap on 儲存: the mask shows first, then the write runs; a failure that stays shows its message once more for each tap. */
    fun save() {
        val m = model ?: return
        val request = m.beginSave() ?: return
        screen.publish(m)
        guard.launch {
            val outcome = try {
                runner.run { m.performSave(request) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                m.saveFailedOutcome()
            }
            when (val result = m.finishSave(outcome)) {
                is CardSaveOutcome.Saved -> leave(CardFormLeave(result.message, false, null))
                is CardSaveOutcome.GoBack -> leave(CardFormLeave(result.message, true, result.target))
                is CardSaveOutcome.Stay -> {
                    screen.publish(m)
                    onMessage(result.message, true)
                }
                is CardSaveOutcome.NameTaken -> screen.publish(m)
            }
        }
    }
}

/**
 * The add and edit form of a credit card (frames 200:28 to 202:363). Every decision (the fields, the options, the messages, the save
 * scenarios, the discard dialog) comes from [CardFormModel] of `:shared`; this code draws its view and sends the edits and taps to it.
 * [onLeave] ends the form with an optional message; [onLink] leaves it for the page of the link 前往新增帳戶.
 */
@Composable
internal fun CardFormScreen(
    app: AppContainer,
    editId: String?,
    onMessage: (String, Boolean) -> Unit,
    onLeave: (CardFormLeave) -> Unit,
    onLink: (FormLink) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val latestOnLeave by rememberUpdatedState(onLeave)
    val latestOnLink by rememberUpdatedState(onLink)
    // After every change of the model the screen takes a new immutable view (see [CardFormScreenState]); the composables get that value.
    val screen = remember(editId) { CardFormScreenState() }
    val actions = remember(editId) {
        CardFormScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
            onMessage = { text, isError -> latestOnMessage(text, isError) },
            onLeave = { latestOnLeave(it) },
            onLink = { latestOnLink(it) },
        )
    }

    LaunchedEffect(editId) {
        actions.enter { app.db { CardFormModel(it.cards, it.accounts, editId) } }
    }
    CardFormContent(editId, screen, actions)
}

/**
 * What the form draws for the view on [screen]: the bar, the area under it, the button row, the mask of a save over the whole screen, and the
 * discard dialog; and the system back key, which does what 取消 does. A test draws it over its own [screen] and [actions].
 */
@Composable
internal fun CardFormContent(editId: String?, screen: CardFormScreenState, actions: CardFormScreenActions) {
    BackHandler { actions.cancel() }

    val view = screen.view
    val parts = cardFormParts(view, editId)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PageTopBar(parts.title, onBack = actions::cancel)
            when (parts.area) {
                // Frame 202:148: the white circle with the spinner, centred under the bar, and no button row.
                CardFormArea.Loading -> Box(Modifier.weight(1f).fillMaxWidth()) { BusyScrim(Color.Transparent, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER) }
                CardFormArea.Blank -> Unit
                CardFormArea.Form -> if (view != null) {
                    CardFormFields(view, actions, Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(TEAL_FINANCE_CARD_FORM_PADDING))
                    FormButtonRow(onCancel = actions::cancel, saveLook = view.saveLook, onSave = actions::save)
                }
            }
        }
        // Frame 200:623: the mask covers the whole screen, the top bar too, with the spinner in a white circle.
        if (parts.showsSavingMask) BusyScrim()
    }
    if (parts.showsDiscardDialog) {
        FormDiscardDialog(
            title = CardFormTexts.DISCARD_TITLE,
            body = CardFormTexts.DISCARD_BODY,
            cancelLabel = CardFormTexts.DISCARD_CANCEL,
            confirmLabel = CardFormTexts.DISCARD_CONFIRM,
            onCancel = actions::cancelDiscard,
            onConfirm = actions::confirmDiscard,
        )
    }
}

/** The fields, in the order of [cardFormRows]. They draw [view], an immutable value that Compose compares; every edit goes to [actions]. */
@Composable
private fun CardFormFields(view: CardFormView, actions: CardFormScreenActions, modifier: Modifier) {
    val form = view.form
    val shape = MaterialTheme.shapes.small
    Column(modifier, Arrangement.spacedBy(TEAL_FINANCE_CARD_FORM_GAP)) {
        // The state of a field (its focus and its keyboard) follows its row, not its position: a row that comes or goes does not move it.
        cardFormRows(view).forEach { row ->
            key(row) {
                when (row) {
                    CardFormRow.OptionsError -> view.optionsError?.let { CardOptionsError(it, view.retryLabel, actions::retry) }
                    CardFormRow.Name -> FormTextField(
                        value = form.name,
                        onValueChange = actions::setName,
                        label = CardFormTexts.NAME_LABEL,
                        placeholder = CardFormTexts.NAME_PLACEHOLDER,
                        error = view.errors[CardField.Name],
                        shape = shape,
                    )
                    CardFormRow.BoundAccount -> FieldWithHint(view.noBindableHint, view.addAccountLinkLabel, onLink = actions::addAccountLink, emphasizedLink = true, block = TEAL_FINANCE_CARD_FORM_HINT_BLOCK) {
                        CardPickField(
                            label = CardFormTexts.BOUND_ACCOUNT_LABEL,
                            placeholder = CardFormTexts.BOUND_ACCOUNT_PLACEHOLDER,
                            value = cardBoundValue(view),
                            enabled = view.boundFieldEnabled,
                            error = view.errors[CardField.BoundAccount],
                            trailing = cardPickTrailing(view),
                        ) { close ->
                            OptionSheet(
                                title = CardFormTexts.BOUND_SHEET_TITLE,
                                options = boundSheetRows(view).map { it.id to it.label },
                                selectedId = form.boundAccountId,
                                onDismiss = { close(); actions.touch(CardField.BoundAccount) },
                            ) { id -> close(); actions.selectBound(id) }
                        }
                    }
                    CardFormRow.ClosingDay -> FormTextField(
                        value = form.closingDayText,
                        onValueChange = actions::setClosingDay,
                        label = CardFormTexts.CLOSING_DAY_LABEL,
                        placeholder = CardFormTexts.CLOSING_DAY_PLACEHOLDER,
                        error = view.errors[CardField.ClosingDay],
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = shape,
                    )
                    CardFormRow.DueDay -> FormTextField(
                        value = form.dueDayText,
                        onValueChange = actions::setDueDay,
                        label = CardFormTexts.DUE_DAY_LABEL,
                        placeholder = CardFormTexts.DUE_DAY_PLACEHOLDER,
                        error = view.errors[CardField.DueDay],
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = shape,
                    )
                    CardFormRow.RewardRate -> FormTextField(
                        value = form.rewardRateText,
                        onValueChange = actions::setRewardRate,
                        label = CardFormTexts.REWARD_RATE_LABEL,
                        placeholder = CardFormTexts.REWARD_RATE_PLACEHOLDER,
                        error = view.errors[CardField.RewardRate],
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = shape,
                    )
                    CardFormRow.RewardAccount -> CardPickField(
                        label = CardFormTexts.REWARD_ACCOUNT_LABEL,
                        placeholder = CardFormTexts.REWARD_ACCOUNT_PLACEHOLDER,
                        value = cardRewardValue(view),
                        enabled = view.rewardFieldEnabled,
                        error = view.errors[CardField.RewardAccount],
                        trailing = cardPickTrailing(view),
                    ) { close ->
                        GroupedOptionSheet(
                            title = CardFormTexts.REWARD_SHEET_TITLE,
                            rows = rewardSheetRows(view),
                            onDismiss = { close(); actions.touch(CardField.RewardAccount) },
                        ) { id -> close(); actions.selectReward(id) }
                    }
                    CardFormRow.InitialUnpaid -> FormTextField(
                        value = form.initialUnpaidText,
                        onValueChange = actions::setInitialUnpaid,
                        label = CardFormTexts.INITIAL_UNPAID_LABEL,
                        placeholder = CardFormTexts.INITIAL_UNPAID_PLACEHOLDER,
                        error = view.errors[CardField.InitialUnpaid],
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        valueTransformation = ThousandsSeparatorTransformation,
                        shape = shape,
                    )
                }
            }
        }
    }
}

/**
 * A pick field with a bottom sheet: a tap opens [sheet], which gets the function that closes it. The field is dimmed to 0.5 and takes no
 * tap while [enabled] is false (frames 202:222, 202:320); [trailing] draws the loading ring or the arrow.
 */
@Composable
private fun CardPickField(
    label: String,
    placeholder: String,
    value: String,
    enabled: Boolean,
    error: String?,
    trailing: PickTrailing,
    sheet: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PressField(
        value = value,
        label = label,
        placeholder = placeholder,
        error = error,
        enabled = enabled,
        onClick = { open = true },
        trailing = {
            when (trailing) {
                PickTrailing.Spinner -> TealFinanceSpinner(TEAL_FINANCE_CARD_FORM_PICK_SPINNER)
                PickTrailing.Arrow -> Icon(TealFinanceIcons.ArrowDropDown, contentDescription = null, Modifier.size(24.dp), tint = tealFinanceFieldIconColor(MaterialTheme.colorScheme))
            }
        },
        kind = FieldKind.Plain,
    )
    if (open && enabled) sheet { open = false }
}

/**
 * The reward account sheet (frame 200:263): the title, then each group with its title above its accounts. A row is 56 high; the chosen
 * account is in the accent colour with a check mark, as in [OptionSheet].
 */
@Composable
private fun GroupedOptionSheet(title: String, rows: List<CardSheetRow>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TealFinanceBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = TEAL_FINANCE_CARD_FORM_SHEET_PADDING)) {
            Text(
                title,
                Modifier.padding(top = TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE, bottom = TEAL_FINANCE_SHEET_OPTION_GAP),
                style = tealFinanceOverlayTitleStyle(MaterialTheme.typography),
                color = scheme.onSurface,
            )
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = TEAL_FINANCE_CARD_FORM_SHEET_PADDING), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_SHEET_OPTION_GAP)) {
                items(rows, key = { row -> if (row is CardSheetRow.Option) row.id else (row as CardSheetRow.GroupTitle).text }) { row ->
                    when (row) {
                        is CardSheetRow.GroupTitle -> Text(
                            row.text,
                            style = tealFinanceSheetGroupTitleStyle(MaterialTheme.typography),
                            color = tealFinanceSecondaryTextColor(scheme),
                        )
                        is CardSheetRow.Option -> Row(
                            Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_SHEET_OPTION_HEIGHT).selectable(selected = row.selected, role = Role.RadioButton, onClick = { onPick(row.id) }),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically,
                        ) {
                            Text(
                                row.label,
                                Modifier.weight(1f),
                                style = tealFinanceSheetOptionTextStyle(MaterialTheme.typography, row.selected),
                                color = if (row.selected) scheme.primary else scheme.onSurface,
                            )
                            if (row.selected) Icon(TealFinanceIcons.Check, contentDescription = null, Modifier.size(24.dp), tint = scheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The error box above the form after a failed read of the options (frame 202:277): the surface colour with a 1dp danger outline, the
 * message in danger text, and 重試 in the accent colour at the end.
 */
@Composable
private fun CardOptionsError(text: String, retryLabel: String, onRetry: () -> Unit) {
    val danger = MaterialTheme.colorScheme.error
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surface)
            .border(BorderStroke(1.dp, danger), MaterialTheme.shapes.small)
            .padding(
                start = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_START,
                end = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_END,
                top = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL,
                bottom = TEAL_FINANCE_CARD_FORM_ERROR_PADDING_VERTICAL,
            ),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = danger)
        Text(
            retryLabel,
            Modifier.clickable(role = Role.Button, onClick = onRetry).padding(horizontal = TEAL_FINANCE_CARD_FORM_RETRY_PADDING),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
