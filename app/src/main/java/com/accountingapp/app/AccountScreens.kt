package com.accountingapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_BALANCE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_END
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_START
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_SUMMARY_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LOADING_CARD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_VERTICAL
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import androidx.compose.foundation.layout.heightIn
import com.accountingapp.app.theme.tealFinanceLoadingCardTextStyle
import com.accountingapp.presentation.dialogButtonLook
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceAccountFormScrimColor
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.key
import com.accountingapp.presentation.AccountFormItem
import com.accountingapp.presentation.AccountFormPlaceholders
import com.accountingapp.presentation.AccountListEntry
import com.accountingapp.presentation.AddAccountValidation
import com.accountingapp.presentation.accountTypeOptions
import com.accountingapp.presentation.AccountListTable
import com.accountingapp.presentation.accountListTable
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountEditLoad
import com.accountingapp.presentation.AccountFormModel
import com.accountingapp.presentation.AccountCardRows
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.data.AccountingServices
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_GROUP_GAP
import com.accountingapp.presentation.AccountListState
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.AccountSaveOutcome
import com.accountingapp.presentation.ActionGate
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.AddAccountForm
import com.accountingapp.presentation.accountSaveButtonLook
import com.accountingapp.presentation.FormCancelResult
import com.accountingapp.presentation.AccountFormLabels
import com.accountingapp.presentation.INTEREST_RATE_HINT
import com.accountingapp.presentation.MINIMUM_BALANCE_HINT
import com.accountingapp.presentation.accountCurrencyDisabledTitle
import com.accountingapp.presentation.accountCurrencyEnabled
import com.accountingapp.presentation.accountCurrencyOptions
import com.accountingapp.presentation.accountFormExit
import com.accountingapp.presentation.bodyLines
import com.accountingapp.presentation.currencyOptionLabel
import com.accountingapp.presentation.initialRateHint
import com.accountingapp.presentation.accountTypeDisabledTitle
import com.accountingapp.presentation.accountTypeEnabled
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.rethrowCancellation
import com.accountingapp.presentation.validate
import kotlinx.coroutines.launch
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.loadingCardStyle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.accountingapp.app.theme.TEAL_FINANCE_COMPACT_RADIO_STYLE
import com.accountingapp.app.theme.TEAL_FINANCE_LIST_PAGE_PADDING
import com.accountingapp.app.theme.tealFinanceAccountCardHeight

/** Account list. Layout of the `stage-2 ` and `stage-3 ` frames of account management: top bar, page actions, account cards, archive dialog. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountListScreen(
    app: AppContainer,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onDialogChange: (Boolean) -> Unit = {},
    onOpenPoints: (String) -> Unit = {},
    onOpenCard: (String) -> Unit = {},
) {
    var showArchived by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<AccountListState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var archiving by remember { mutableStateOf<AccountRow?>(null) }
    val gate = remember { ActionGate() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(showArchived, key, reloadKey) {
        loading = true
        try {
            state = app.db { accountListModel(it).load(showArchived) }
            loadFailed = false
        } catch (e: Exception) {
            rethrowCancellation(e)
            loadFailed = true
            onMessage(QUERY_FAILED_MESSAGE, true)
        }
        loading = false
        // A tap that is already queued can still land on the old screen: wait until two frames of the new state are drawn.
        withFrameNanos { }
        withFrameNanos { }
        gate.screenShowsNewState()
    }

    fun run(block: (AccountListModel) -> ActionOutcome, closeDialog: Boolean, failureMessage: String) {
        if (!gate.tryStart()) return
        busy = true
        scope.launch {
            val outcome = try {
                app.db { block(AccountListModel(it.accounts, it.balances)) }
            } catch (e: Exception) {
                rethrowCancellation(e)
                ActionOutcome.Failure(failureMessage, retryable = true)
            }
            when (outcome) {
                is ActionOutcome.Success -> onMessage(outcome.message, false)
                is ActionOutcome.Failure -> onMessage(outcome.message, true)
            }
            if (closeDialog && outcome.closesArchiveDialog) archiving = null
            gate.finish(outcome)
            key++
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageTopBar("帳戶")
        // The loading layer covers the content area below the top bar (frame 24:497: 390x708 at (0,56)).
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(TEAL_FINANCE_LIST_PAGE_PADDING), Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP)) {
                // The row is 40 high in the layout (frames 24:6, 24:7, 24:11): toggle top 76 and button top 72; touch targets stay 48.
                // With a large system font the button goes to a second line when the row has no room for it.
                DrawnControlSizes {
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(min = TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = showArchived,
                                onCheckedChange = { showArchived = it },
                                colors = SwitchDefaults.colors(
                                    uncheckedTrackColor = Color.Transparent,
                                    uncheckedBorderColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                    uncheckedThumbColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                ),
                            )
                            Text("顯示已封存", style = MaterialTheme.typography.bodyLarge)
                        }
                        Button(onClick = onAdd, contentPadding = PaddingValues(horizontal = 24.dp)) {
                            Icon(TealFinanceIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("新增帳戶", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                when (val table = accountListTable(state, loading, loadFailed)) {
                    AccountListTable.Loading -> LoadingCard(LoadingSite.AccountList, margin = 0.dp)
                    is AccountListTable.Empty -> EmptyCard(table.message)
                    AccountListTable.Unavailable -> Unit
                    is AccountListTable.Rows -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_LIST_GAP)) {
                        items(table.entries, key = { it.key }) { entry ->
                            when (entry) {
                                is AccountListEntry.PointsTitle -> PointsGroupTitle(entry.text)
                                is AccountListEntry.Card -> {
                                    val row = entry.row
                                    // The cards bound to the account stand under its card, 8 apart (frame 218:299).
                                    Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_ROW_GROUP_GAP)) {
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
                                            onOpen = { onOpenPoints(row.id) },
                                            onArchive = {
                                                scope.launch {
                                                    // Frame 218:281: an account that an active card uses, or that is archived already, opens no dialog; the list shows the message and reads again.
                                                    val tap = try {
                                                        accountArchiveTap(app.db { accountListModel(it).checkArchivable(row.id) })
                                                    } catch (e: Exception) {
                                                        rethrowCancellation(e)
                                                        AccountArchiveTap.Stay(QUERY_FAILED_MESSAGE)
                                                    }
                                                    when (tap) {
                                                        AccountArchiveTap.OpenDialog -> archiving = row
                                                        is AccountArchiveTap.Stay -> {
                                                            onMessage(tap.message, true)
                                                            key++
                                                        }
                                                    }
                                                }
                                            },
                                            onUnarchive = { run({ it.unarchive(row.id) }, false, "還原失敗，請重新操作。") },
                                        )
                                        row.cards.forEach { card -> CardSubRow(card) { onOpenCard(card.id) } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (busy && archiving == null) {
                SavingLayer(savingLayerOf(LayerKind.AccountList))
            }
        }
    }

    ReportDialogOpen(archiving != null, onDialogChange)
    archiving?.let { row ->
        ArchiveDialog(
            accountName = row.name,
            busy = busy,
            onCancel = { archiving = null },
            onConfirm = { run({ it.archive(row.id) }, true, "封存失敗，請重新操作。") },
        )
    }
}

/** The account list model with the card rows under each account: 信用卡列 shows the cards of an account, and an archived card only while 顯示已封存 is on. */
internal fun accountListModel(s: AccountingServices): AccountListModel =
    AccountListModel(s.accounts, s.balances, AccountCardRows(s.cards, s.cardUnpaid))

/** The padding inside a card of an account or of a points record (frames 212:114, 214:174): the same four values. */
internal fun Modifier.accountCardPadding(): Modifier = padding(
    start = TEAL_FINANCE_ACCOUNT_CARD_PADDING_START,
    end = TEAL_FINANCE_ACCOUNT_CARD_PADDING_END,
    top = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
    bottom = TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL,
)

/** The card shape of the frames: surface, 1dp border, radius 16 (12 for a card row under an account: [shape]). */
@Composable
internal fun Modifier.cardModifier(shape: Shape = MaterialTheme.shapes.medium): Modifier = this
    .fillMaxWidth()
    .clip(shape)
    .background(MaterialTheme.colorScheme.surface)
    .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), shape)

@Composable
internal fun EmptyCard(message: String) {
    // 96 high; higher when the text needs more lines with a large system font.
    Box(Modifier.cardModifier().heightIn(min = 96.dp).padding(16.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
    }
}

/** What the tap on the archive icon of an account does (帳戶管理-帳戶列表.md 情境 點擊 `archive` icon). */
internal sealed class AccountArchiveTap {
    /** The account can be archived: the archive dialog opens. */
    data object OpenDialog : AccountArchiveTap()

    /** The list stays and reads again, and shows [message] as an error. */
    data class Stay(val message: String) : AccountArchiveTap()
}

internal fun accountArchiveTap(check: ActionOutcome): AccountArchiveTap = when (check) {
    is ActionOutcome.Success -> AccountArchiveTap.OpenDialog
    is ActionOutcome.Failure -> AccountArchiveTap.Stay(check.message)
}

/** What an account card draws, decided by its row alone. */
internal enum class AccountCardAction { EDIT, ARCHIVE, UNARCHIVE }

internal data class AccountCardContent(
    val name: String,
    /** The text of the tag after the name; null for an active account. */
    val archivedTag: String?,
    val balance: String,
    /** The lines under the balance, in the order of the frames: the TWD value of a foreign account, then the summary. */
    val detailLines: List<String>,
    val warningHint: String?,
    val actions: List<AccountCardAction>,
    /** An archived card draws its name and balance in the muted colour. */
    val muted: Boolean,
)

internal fun accountCardContent(row: AccountRow): AccountCardContent = AccountCardContent(
    name = row.name,
    archivedTag = "已封存".takeIf { row.archived },
    balance = row.bodyLines.first(),
    detailLines = row.bodyLines.drop(1),
    warningHint = row.warningHint,
    actions = if (row.archived) listOf(AccountCardAction.UNARCHIVE) else listOf(AccountCardAction.EDIT, AccountCardAction.ARCHIVE),
    muted = row.archived,
)

/** A tap on the card of a points account opens the points account page, whether the account is active or archived (資料表格, column 名稱). */
internal fun accountCardOpensPointsPage(row: AccountRow): Boolean = row.isPoints

/** The title 點數 above the points cards: 16 Medium in the text colour, a 24 high line (frame node 212:113). */
@Composable
private fun PointsGroupTitle(text: String) {
    Text(
        text,
        Modifier.lineBox(TEAL_FINANCE_ACCOUNT_NAME_LINE),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * One account as a card: name with the warning mark or the archived tag, balance, the TWD value of a foreign account,
 * summary, and the action icons ([accountCardContent]). A TWD card is 102 high: the text lines are boxes of 24, 27 and 21 (frame nodes 24:17,
 * 24:19, 24:20). A foreign card has one more 21 line and grows to 125 (frames 70:2, 70:113). A points card has the same
 * lines as a TWD card (frame 212:114). The action buttons are 40 x 40, ending 9 from the card edge (24:21).
 */
@Composable
private fun AccountCard(row: AccountRow, onOpen: () -> Unit, onEdit: () -> Unit, onArchive: () -> Unit, onUnarchive: () -> Unit) {
    val content = accountCardContent(row)
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    val primary = if (content.muted) secondary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.cardModifier()
            .then(if (accountCardOpensPointsPage(row)) Modifier.clickable(onClick = onOpen) else Modifier)
            .heightIn(min = tealFinanceAccountCardHeight()).accountCardPadding(),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(TEAL_FINANCE_ACCOUNT_LINE_GAP)) {
            AccountNameRow(content.name, content.warningHint, Modifier.heightIn(min = TEAL_FINANCE_ACCOUNT_NAME_LINE), nameColor = primary) {
                content.archivedTag?.let { tag ->
                    // 54 x 24: the text line 18 with 9 and 3 around it (frame 24:172).
                    Text(
                        tag,
                        Modifier
                            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = TEAL_FINANCE_TAG_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_TAG_PADDING_VERTICAL)
                            .lineBox(TEAL_FINANCE_TAG_LINE),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                }
            }
            // The lines follow `bodyLines`: balance, the TWD value of a foreign account, then the summary (frames 70:2, 70:113, 212:114).
            Text(content.balance, Modifier.lineBox(TEAL_FINANCE_ACCOUNT_BALANCE_LINE), style = MaterialTheme.typography.titleMedium, color = primary)
            content.detailLines.forEach { line ->
                Text(line, Modifier.lineBox(TEAL_FINANCE_ACCOUNT_SUMMARY_LINE), style = MaterialTheme.typography.bodyMedium, color = secondary)
            }
        }
        // 40 x 40 buttons side by side (pitch 40); the touch target of each is still 48 high (frames 24:22, 24:25, 24:177).
        DrawnControlSizes {
            Row {
                content.actions.forEach { action ->
                    when (action) {
                        AccountCardAction.UNARCHIVE -> IconButton(onClick = onUnarchive, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                            Icon(TealFinanceIcons.Unarchive, contentDescription = "還原", tint = MaterialTheme.colorScheme.primary)
                        }
                        AccountCardAction.EDIT -> IconButton(onClick = onEdit, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                            Icon(TealFinanceIcons.Edit, contentDescription = "編輯", tint = secondary)
                        }
                        AccountCardAction.ARCHIVE -> IconButton(onClick = onArchive, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                            Icon(TealFinanceIcons.Archive, contentDescription = "封存", tint = secondary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Archive dialog, size S (312dp wide). While it saves, a layer covers it with a spinner only, and the buttons take no tap.
 */
@Composable
private fun ArchiveDialog(accountName: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val look = dialogButtonLook(busy)
    DialogFrame(
        title = "封存",
        saving = busy,
        savingLayer = LayerKind.ArchiveDialog,
        onDismiss = onCancel,
        actions = {
            DialogCancelButton("取消", look, DialogKind.ArchiveAccount, onCancel)
            DialogConfirmButton("確認", look, DialogKind.ArchiveAccount, onConfirm)
        },
    ) {
        Text(
            "是否確認封存此帳戶($accountName)？封存後不可編輯，也不能再用於新增紀錄，既有紀錄會保留。",
            style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography),
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        )
    }
}

/** Add form when [editId] is null, else the edit form of that account. Layout of the `stage-2 ` and `stage-3 ` frames of account management. */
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
                rethrowCancellation(e)
                onDone(QUERY_FAILED_MESSAGE, true)
            }
        }
    }

    val f = form
    fun cancel() {
        when (accountFormExit(f, initial, saving)) {
            FormCancelResult.Leave -> onDone(null, false)
            FormCancelResult.ShowDiscardDialog -> discarding = true
            FormCancelResult.Ignored -> Unit
        }
    }
    androidx.activity.compose.BackHandler { cancel() }

    Column(Modifier.fillMaxSize()) {
        PageTopBar(if (editId == null) "新增帳戶" else "編輯帳戶", onBack = ::cancel)
        if (f == null) {
            LoadingCard(LoadingSite.AccountForm)
        } else {
            val validation = f.validate()
            val isAdd = editId == null
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        Arrangement.spacedBy(16.dp),
                    ) {
                        f.visibleItems.forEach { item ->
                            key(item) {
                                AccountFormField(item, f, validation, nameError, isAdd) { form = it; if (item == AccountFormItem.Name) nameError = null }
                            }
                        }
                    }
                    // The same row as the other forms: 40 high drawn buttons that end 16 above the page bottom (frame 24:862).
                    FormButtonRow(
                        onCancel = ::cancel,
                        saveLook = accountSaveButtonLook(validation, nameError, saving),
                        onSave = {
                            saving = true
                            scope.launch {
                                val outcome = try {
                                    app.db {
                                        val m = AccountFormModel(it.accounts)
                                        if (editId == null) m.create(f) else m.update(editId, f)
                                    }
                                } catch (e: Exception) {
                                    rethrowCancellation(e)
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
                    )
                }
                if (saving) BusyScrim(tealFinanceAccountFormScrimColor(MaterialTheme.colorScheme))
            }
        }
    }
    if (discarding) DiscardDialog({ discarding = false }, { onDone(null, false) })
}

/**
 * Loading card: spinner and the text 載入中, drawn by the style of the [site] ([loadingCardStyle]: height, padding, spinner
 * kind, text line height). Used by the edit forms while a record is read, and by the lists and pages while they load.
 * [margin] is the outer space; a list gives none because its content area already has the page margin.
 */
@Composable
internal fun LoadingCard(site: LoadingSite, margin: Dp = 16.dp) {
    val style = loadingCardStyle(site)
    Box(Modifier.fillMaxWidth().padding(margin)) {
        Column(
            Modifier.cardModifier().height(style.height).padding(style.padding),
            Arrangement.spacedBy(TEAL_FINANCE_LOADING_CARD_GAP, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            TealFinanceSpinner(style.spinner)
            Text(
                "載入中",
                style = tealFinanceLoadingCardTextStyle(MaterialTheme.typography, style),
                color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            )
        }
    }
}

/** The label of each field of the form: the radio, the dropdown, the date field and the text fields ([accountFieldText]). */
internal fun accountFormItemLabel(item: AccountFormItem): String = when (item) {
    AccountFormItem.Name -> AccountFormLabels.Name
    AccountFormItem.Type -> AccountFormLabels.Type
    AccountFormItem.Currency -> AccountFormLabels.Currency
    AccountFormItem.Balance -> AccountFormLabels.Balance
    AccountFormItem.InitialRate -> AccountFormLabels.InitialRate
    AccountFormItem.MaturityDate -> AccountFormLabels.MaturityDate
    AccountFormItem.InterestRate -> AccountFormLabels.InterestRate
    AccountFormItem.MinimumBalance -> AccountFormLabels.MinimumBalance
    AccountFormItem.PointsUnit -> AccountFormLabels.PointsUnit
    AccountFormItem.InitialPoints -> AccountFormLabels.InitialPoints
}

/** What a text field of the account form draws: label, placeholder of the empty field, the message, and the hint under the box. */
internal data class AccountFieldText(val label: String, val placeholder: String, val error: String?, val helper: String? = null)

/**
 * The texts of the text field [item]. A message of the live check ([validation]) comes before the message of the save
 * ([nameError], a duplicate name). A field that is no text field has no texts: it is drawn by its own widget.
 */
internal fun accountFieldText(
    item: AccountFormItem,
    form: AddAccountForm,
    validation: AddAccountValidation,
    nameError: String?,
): AccountFieldText {
    val label = accountFormItemLabel(item)
    return when (item) {
        AccountFormItem.Name -> AccountFieldText(label, AccountFormPlaceholders.Name, validation.nameError?.message ?: nameError)
        AccountFormItem.Balance -> AccountFieldText(label, AccountFormPlaceholders.Balance, validation.balanceError?.message)
        AccountFormItem.InitialRate ->
            AccountFieldText(label, AccountFormPlaceholders.InitialRate, validation.initialRateError?.message, initialRateHint(form.currency))
        AccountFormItem.InterestRate -> AccountFieldText(label, AccountFormPlaceholders.InterestRate, validation.interestRateError?.message, INTEREST_RATE_HINT)
        AccountFormItem.MinimumBalance ->
            AccountFieldText(label, AccountFormPlaceholders.MinimumBalance, validation.minimumBalanceError?.message, MINIMUM_BALANCE_HINT)
        AccountFormItem.PointsUnit ->
            AccountFieldText(label, AccountFormPlaceholders.PointsUnit, validation.pointsUnitError?.message)
        AccountFormItem.InitialPoints ->
            AccountFieldText(label, AccountFormPlaceholders.InitialPoints, validation.initialPointsError?.message)
        AccountFormItem.Type, AccountFormItem.Currency, AccountFormItem.MaturityDate -> AccountFieldText(label, "", null)
    }
}

/** One field of the account form; [onForm] gets the changed form. */
@Composable
private fun AccountFormField(
    item: AccountFormItem,
    f: AddAccountForm,
    validation: AddAccountValidation,
    nameError: String?,
    isAdd: Boolean,
    onForm: (AddAccountForm) -> Unit,
) {
    val text = accountFieldText(item, f, validation, nameError)
    @Composable
    fun AccountTextField(value: String, onValue: (String) -> Unit) =
        FormTextField(value, onValue, text.label, text.placeholder, text.error, helper = text.helper)
    when (item) {
        AccountFormItem.Name -> AccountTextField(f.name) { onForm(f.copy(name = it)) }
        AccountFormItem.Type -> AccountTypeOptions(f.type, isEdit = !isAdd) { onForm(f.copy(type = it)) }
        // Frames 71:2, 71:57, 71:323: the currency sits between the type and the balance; disabled on edit.
        AccountFormItem.Currency -> FormDropdownField(
            label = text.label,
            options = accountCurrencyOptions.map { it to currencyOptionLabel(it) },
            selected = f.currency,
            enabled = accountCurrencyEnabled(isEdit = !isAdd),
            onPick = { onForm(f.withCurrency(it)) },
            disabledTitle = accountCurrencyDisabledTitle(isEdit = !isAdd),
        )
        AccountFormItem.Balance -> AccountTextField(f.balanceText) { onForm(f.copy(balanceText = it)) }
        AccountFormItem.InitialRate -> AccountTextField(f.initialRateText) { onForm(f.copy(initialRateText = it)) }
        AccountFormItem.MaturityDate ->
            DateField(text.label, f.maturityDate, { onForm(f.copy(maturityDate = it)) }, clearable = true, showIcon = true)
        AccountFormItem.InterestRate -> AccountTextField(f.interestRateText) { onForm(f.copy(interestRateText = it)) }
        AccountFormItem.MinimumBalance -> AccountTextField(f.minimumBalanceText) { onForm(f.copy(minimumBalanceText = it)) }
        // Frames 213:2, 213:98, 213:196, 213:296, 213:394: the two points fields follow the type row.
        AccountFormItem.PointsUnit -> AccountTextField(f.pointsUnit) { onForm(f.copy(pointsUnit = it)) }
        AccountFormItem.InitialPoints -> AccountTextField(f.initialPointsText) { onForm(f.copy(initialPointsText = it)) }
    }
}

/** Type radio buttons in one row. Disabled in the edit form: the type cannot change after the account exists. */
@Composable
private fun AccountTypeOptions(selected: AccountType, isEdit: Boolean, onSelect: (AccountType) -> Unit) {
    // Frames 24:980 and 24:1022: the radio row is one group at 0.5 with circle, dot and labels in the muted colour.
    RadioOptions(
        label = AccountFormLabels.Type,
        options = accountTypeOptions,
        selected = selected,
        enabled = accountTypeEnabled(isEdit),
        onSelect = onSelect,
        disabledTitle = accountTypeDisabledTitle(isEdit),
        style = TEAL_FINANCE_COMPACT_RADIO_STYLE,
    )
}
