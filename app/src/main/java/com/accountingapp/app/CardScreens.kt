package com.accountingapp.app

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.DialogKind
import com.accountingapp.app.theme.DrawnControlSizes
import com.accountingapp.app.theme.LayerKind
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_ACTION_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_BAR_END_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_BAR_ICON_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_EMPTY_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_HEADER_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_NAME_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_PADDING
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_AMOUNT_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_COLUMN_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_SUMMARY_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_RECORD_TITLE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_TAG_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_TYPE_TAG_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_UNPAID_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_PAGE_VALUE_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_BILLING_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_BILLING_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_INDENT
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_ITEM_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_LINE_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_NAME_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_CARD_ROW_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_TAG_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.savingLayerOf
import com.accountingapp.app.theme.tealFinanceCardRowAmountTextStyle
import com.accountingapp.app.theme.tealFinanceCardRowBillingAmountTextStyle
import com.accountingapp.app.theme.tealFinanceCardUnpaidTextStyle
import com.accountingapp.app.theme.tealFinanceDialogBodyColor
import com.accountingapp.app.theme.tealFinanceDialogBodyTextStyle
import com.accountingapp.app.theme.tealFinanceFieldOutlineColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.AccountCardRow
import com.accountingapp.presentation.CardArchiveDialog
import com.accountingapp.presentation.CardPageAction
import com.accountingapp.presentation.CardPageHeader
import com.accountingapp.presentation.CardPageModel
import com.accountingapp.presentation.CardPageNavigation
import com.accountingapp.presentation.CardPageState
import com.accountingapp.presentation.CardPageTexts
import com.accountingapp.presentation.CardRecordKind
import com.accountingapp.presentation.CardRecordRow
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope

/**
 * The texts of the card page that the frames draw and the document does not name as a field: the title of the bar, the label above the
 * record cards (窄版呈現: 紀錄以卡片清單呈現), and the summary line of a record card (摘要為分類、金額與備註; frame nodes 198:70, 198:63).
 */
internal object CardScreenTexts {
    const val TITLE = "信用卡"
    const val RECORD_LIST_LABEL = "紀錄清單"

    fun summary(category: String, note: String): String = "分類 $category · 備註 $note"
}

/** The area under the bar: the spinner while the page loads, the content, or nothing (a page that failed to load is left at once). */
internal enum class CardArea { Loading, Content, Blank }

/**
 * What the card page draws for a state of the page (frames 198:29, 198:234, 198:293, 198:321, 199:589): the title, the icons of the bar
 * (the loading frame draws 編輯 and 封存, because the card is not read yet), the area under the bar, whether the button 繳款 shows,
 * the label above the record cards, the empty text, and whether the mask of a restore covers the page.
 */
internal data class CardPageParts(
    val title: String,
    val icons: List<CardPageAction>,
    val area: CardArea,
    val showsPayButton: Boolean,
    val listLabel: String?,
    val emptyText: String?,
    val showsRestoreMask: Boolean,
)

internal fun cardPageParts(state: CardPageState): CardPageParts = CardPageParts(
    title = CardScreenTexts.TITLE,
    icons = state.header?.actions?.filter { it.isIcon } ?: listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE),
    area = when {
        state.loading -> CardArea.Loading
        state.hasContent -> CardArea.Content
        else -> CardArea.Blank
    },
    showsPayButton = state.header?.actions?.contains(CardPageAction.PAY) == true,
    listLabel = CardScreenTexts.RECORD_LIST_LABEL.takeIf { state.hasContent },
    emptyText = state.emptyText,
    showsRestoreMask = state.restoring,
)

/** One label and its value in a row of the header card or of a card row. */
internal data class CardDetailLine(val label: String, val value: String)

/** What the header card draws (frames 198:29, 198:171, 198:234): the details follow the unpaid amount and exist only for a card with a closing day. */
internal data class CardHeaderContent(
    val name: String,
    /** The tag after the name; null for an active card. */
    val archivedTag: String?,
    /** An archived card draws its name in the muted colour. */
    val muted: Boolean,
    val boundAccountLabel: String,
    val boundAccountName: String,
    val unpaidLabel: String,
    val unpaidText: String,
    /** An overpaid card (label 溢繳) draws its amount in the success colour (frame node 198:118). */
    val overpaid: Boolean,
    val details: List<CardDetailLine>,
)

internal fun cardHeaderContent(header: CardPageHeader): CardHeaderContent = CardHeaderContent(
    name = header.name,
    archivedTag = header.archivedTag,
    muted = header.archived,
    boundAccountLabel = CardPageTexts.BOUND_ACCOUNT_LABEL,
    boundAccountName = header.boundAccountName,
    unpaidLabel = header.amounts.unpaidLabel,
    unpaidText = header.amounts.unpaidText,
    overpaid = header.amounts.unpaidLabel == CardPageTexts.OVERPAID_LABEL,
    details = listOfNotNull(
        header.amounts.currentDueText?.let { CardDetailLine(CardPageTexts.CURRENT_DUE_LABEL, it) },
        header.amounts.notYetBilledText?.let { CardDetailLine(CardPageTexts.NOT_YET_BILLED_LABEL, it) },
        header.nextDueText?.let { CardDetailLine(CardPageTexts.NEXT_DUE_LABEL, it) },
    ),
)

/**
 * What a record card draws, decided by its row alone (frames 198:64, 198:222): the date and the type tag on the first line, the summary
 * under them, and the amount at the end. A foreign record has the foreign amount above the credited amount.
 */
internal data class CardRecordCardContent(
    val dateText: String,
    val typeText: String,
    val kind: CardRecordKind,
    val summary: String,
    val foreignAmountText: String?,
    val amountText: String,
)

internal fun cardRecordCardContent(row: CardRecordRow): CardRecordCardContent = CardRecordCardContent(
    dateText = row.dateText,
    typeText = row.typeText,
    kind = row.kind,
    summary = CardScreenTexts.summary(row.categoryText, row.noteText),
    foreignAmountText = row.amountText.takeIf { row.secondAmountText != null },
    amountText = row.secondAmountText ?: row.amountText,
)

/** The amount of a record card: an expense in the danger colour, a refund in the success colour, a payment in the text colour. */
internal fun cardAmountColor(kind: CardRecordKind, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (kind) {
    CardRecordKind.EXPENSE -> scheme.error
    CardRecordKind.REFUND -> extra.success
    CardRecordKind.PAYMENT -> scheme.onSurface
}

/** The type tag of a record card: text and outline in the danger, success or accent colour (frame nodes 198:68, 198:86, 198:95). */
internal fun cardTypeTagColors(kind: CardRecordKind, scheme: ColorScheme, extra: TealFinanceExtraColors): OutlineTagColors =
    when (kind) {
        CardRecordKind.EXPENSE -> OutlineTagColors(scheme.error, scheme.error)
        CardRecordKind.REFUND -> OutlineTagColors(extra.success, extra.success)
        CardRecordKind.PAYMENT -> OutlineTagColors(scheme.primary, scheme.primary)
    }

/**
 * What a card row of the account list draws (frame nodes 218:313, 218:320): the name with the tag of an archived card, the unpaid amount
 * with its label, and the second line 本期應繳 and 未出帳 for a card with a closing day.
 */
internal data class CardSubRowContent(
    val name: String,
    val archivedTag: String?,
    val muted: Boolean,
    val unpaidLabel: String,
    val unpaidText: String,
    val billing: List<CardDetailLine>,
)

internal fun cardSubRowContent(row: AccountCardRow): CardSubRowContent = CardSubRowContent(
    name = row.name,
    archivedTag = row.archivedTag,
    muted = row.archived,
    unpaidLabel = row.amounts.unpaidLabel,
    unpaidText = row.amounts.unpaidText,
    billing = listOfNotNull(
        row.amounts.currentDueText?.let { CardDetailLine(CardPageTexts.CURRENT_DUE_LABEL, it) },
        row.amounts.notYetBilledText?.let { CardDetailLine(CardPageTexts.NOT_YET_BILLED_LABEL, it) },
    ),
)

/** The page before its model exists: the loading state of the entry, with nothing read yet. */
internal val CARD_PAGE_ENTERING = CardPageState(
    loading = true,
    hasContent = false,
    header = null,
    rows = emptyList(),
    emptyText = null,
    message = null,
    leave = null,
    archiveDialog = null,
    restoring = false,
)

/** The newest message of a state: the page and the archive dialog can each hold one, and the message with the largest serial was posted last. */
internal fun newestCardMessage(state: CardPageState): UserMessage? =
    listOfNotNull(state.message, state.archiveDialog?.message).maxByOrNull { it.serial }

/**
 * What the card page draws: the state that the model hands out, an immutable value that [showPage] puts in a Compose state after each
 * call of the model, so each edit changes a state that the body reads and the screen draws again (a state that is the same value draws
 * nothing new). A message goes to [show] once; a page that leaves goes to [onLeave] once, with the message for the page before.
 */
internal class CardScreenState(
    initial: CardPageState,
    private val show: (String, Boolean) -> Unit,
    private val onLeave: (String) -> Unit,
) {
    private val messages = MessageRelay(show)
    private var left = false

    var page by mutableStateOf(initial)
        private set

    fun showPage(state: CardPageState) {
        page = state
        messages.offer(newestCardMessage(state))
        val leave = state.leave
        if (leave != null && !left) {
            left = true
            onLeave(leave.message)
        }
    }

    /**
     * An error that no model caught. Without a model (the database did not open) the page cannot be read: the loading ends and the
     * page is left once with the query failure, as every other read failure of the page does.
     */
    fun failed(hasModel: Boolean) {
        if (hasModel) {
            show(QUERY_FAILED_MESSAGE, true)
            return
        }
        page = CARD_PAGE_ENTERING.copy(loading = false)
        if (!left) {
            left = true
            onLeave(QUERY_FAILED_MESSAGE)
        }
    }
}

/**
 * Every handler of the card page: what a tap on a record card, a button, an icon, or the archive dialog does. The composable only
 * passes these handlers on, and a test runs the same handlers. A handler calls the model, puts the new state on the [screen], and runs
 * the reads and writes in [runner] (off the main thread). A tap that starts a write first calls the `begin` function of the model,
 * so the screen shows the mask before the write runs. A tap that leads to another page calls [navigate] with the value of the model.
 */
internal class CardScreenActions(
    private val screen: CardScreenState,
    scope: CoroutineScope,
    private val runner: BlockingRunner,
    private val navigate: (CardPageNavigation) -> Unit,
) {
    private var model: CardPageModel? = null

    /** The guarded launches of the page; an error that no model caught shows the query failure. */
    private val guard = GuardedLaunch(scope) { screen.failed(hasModel = model != null) }

    /**
     * Enters the page: [create] makes the model on the first call (it opens the database), then the page shows the loading state
     * and the read. Later calls (the page opens again, or a catch-up asks for a new read) read again with the model that exists.
     */
    suspend fun enter(create: suspend () -> CardPageModel) {
        try {
            val m = model ?: create().also { model = it }
            screen.showPage(m.open())
            screen.showPage(runner.run { m.load() })
        } catch (e: Exception) {
            rethrowCancellation(e)
            guard.failed()
        }
    }

    /** A tap that reads first (the card is read again before the tap acts): runs only while the page takes taps and no such tap runs. */
    private fun go(call: CardPageModel.() -> CardPageNavigation?) {
        val m = model ?: return
        guard.tap(m.acceptsTaps) {
            val navigation = runner.run { m.call() }
            screen.showPage(m.state)
            navigation?.let(navigate)
        }
    }

    fun openRow(key: String) = go { tapRow(key) }

    fun pay() = go { tapPay() }

    fun edit() = go { tapEdit() }

    fun archive() = go { tapArchive() }

    fun cancelArchive() {
        val m = model ?: return
        screen.showPage(m.cancelArchive())
    }

    fun confirmArchive() {
        val m = model ?: return
        if (!m.beginArchive()) return
        screen.showPage(m.state)
        guard.launch { screen.showPage(runner.run { m.confirmArchive() }) }
    }

    fun restore() {
        val m = model ?: return
        if (!m.beginRestore()) return
        screen.showPage(m.state)
        guard.launch { screen.showPage(runner.run { m.restore() }) }
    }
}

/**
 * The card page (frames 198:29 to 199:900): the bar with the back arrow, the title, and the icons 編輯 and 封存 (還原 for an archived
 * card); under it the header card, the button 繳款, the label 紀錄清單, and the record cards, which scroll as one page; the archive dialog
 * above it. Every decision comes from [CardPageModel] of `:shared`; this code draws its state and sends the taps to it. [onLeave] gets the
 * message for the page before when the card cannot be read; [onNavigate] gets the page that a tap leads to.
 */
@Composable
fun CardPageScreen(
    app: AppContainer,
    cardId: String,
    reloadKey: Int,
    onMessage: (String, Boolean) -> Unit,
    onDialogChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onLeave: (String) -> Unit,
    onNavigate: (CardPageNavigation) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnMessage by rememberUpdatedState(onMessage)
    val latestOnLeave by rememberUpdatedState(onLeave)
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    val screen = remember(cardId) { CardScreenState(CARD_PAGE_ENTERING, { text, isError -> latestOnMessage(text, isError) }) { latestOnLeave(it) } }
    val actions = remember(cardId) {
        CardScreenActions(
            screen,
            scope,
            object : BlockingRunner {
                override suspend fun <T> run(block: () -> T): T = app.db { block() }
            },
        ) { latestOnNavigate(it) }
    }

    LaunchedEffect(cardId, reloadKey) {
        actions.enter {
            app.db { CardPageModel(cardId, it.cards, it.accounts, it.cardUnpaid, it.cardPayments, it.transactions, it.categories, ::systemToday) }
        }
    }

    val state = screen.page
    val parts = cardPageParts(state)
    Column(Modifier.fillMaxSize()) {
        PageTopBar(
            parts.title,
            onBack,
            endContent = { CardBarIcons(parts.icons, actions) },
            endPadding = TEAL_FINANCE_CARD_PAGE_BAR_END_PADDING,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (parts.area) {
                // Frame 198:321: the white circle with the spinner, centred under the bar, nothing else.
                CardArea.Loading -> BusyScrim(Color.Transparent, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER)
                CardArea.Content -> CardPageContent(state, parts, actions)
                CardArea.Blank -> Unit
            }
            // Frame 199:589: the mask covers the content under the bar, with the spinner only.
            if (parts.showsRestoreMask) SavingLayer(savingLayerOf(LayerKind.AccountList))
        }
    }

    ReportDialogOpen(state.archiveDialog != null || state.restoring, onDialogChange)
    state.archiveDialog?.let { CardArchiveDialogView(it, actions) }
}

/** The icons at the end of the bar: 40 x 40 buttons 16 apart (frame node 198:30); 還原 in the accent colour, the others muted. */
@Composable
private fun CardBarIcons(icons: List<CardPageAction>, actions: CardScreenActions) {
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    DrawnControlSizes {
        Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_BAR_ICON_GAP)) {
            icons.forEach { action ->
                val onClick: () -> Unit = when (action) {
                    CardPageAction.EDIT -> actions::edit
                    CardPageAction.ARCHIVE -> actions::archive
                    CardPageAction.UNARCHIVE -> actions::restore
                    CardPageAction.PAY -> ({})
                }
                IconButton(onClick = onClick, Modifier.size(TEAL_FINANCE_ACCOUNT_ACTION_SIZE)) {
                    when (action) {
                        CardPageAction.UNARCHIVE -> Icon(TealFinanceIcons.Unarchive, contentDescription = action.label, tint = MaterialTheme.colorScheme.primary)
                        CardPageAction.EDIT -> Icon(TealFinanceIcons.Edit, contentDescription = action.label, tint = secondary)
                        else -> Icon(TealFinanceIcons.Archive, contentDescription = action.label, tint = secondary)
                    }
                }
            }
        }
    }
}

/** The page under the bar: the header card, the button 繳款 of an active card, the label, and the record cards or the empty card. */
@Composable
private fun CardPageContent(state: CardPageState, parts: CardPageParts, actions: CardScreenActions) {
    val header = state.header ?: return
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(TEAL_FINANCE_CARD_PAGE_PADDING),
        verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_GAP),
    ) {
        item(key = "header") { CardHeaderCard(cardHeaderContent(header)) }
        if (parts.showsPayButton) item(key = "pay") { CardPayButton(actions::pay) }
        parts.listLabel?.let { label ->
            item(key = "label") {
                Text(label, Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_LABEL_LINE), style = MaterialTheme.typography.labelLarge, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme))
            }
        }
        parts.emptyText?.let { text -> item(key = "empty") { CardEmptyCard(text) } }
        items(state.rows, key = { it.key }) { row -> CardRecordCard(row) { actions.openRow(row.key) } }
    }
}

/**
 * The header card (frame node 198:42): the name with the tag of an archived card, the bound account, a line, the unpaid amount (32 Bold),
 * and for a card with a closing day 本期應繳, 未出帳 and 下次繳款截止日. Every part is 12 apart; the line boxes are those of the frame.
 */
@Composable
private fun CardHeaderCard(content: CardHeaderContent) {
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Column(
        Modifier.cardModifier().padding(TEAL_FINANCE_CARD_PAGE_HEADER_PADDING),
        Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_GAP),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_NAME_GAP), Alignment.CenterVertically) {
            Text(
                content.name,
                Modifier.weight(1f, fill = false).lineBox(TEAL_FINANCE_CARD_PAGE_NAME_LINE),
                style = MaterialTheme.typography.titleLarge,
                color = if (content.muted) secondary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            content.archivedTag?.let { ArchivedTag(it) }
        }
        CardDetailRow(content.boundAccountLabel, content.boundAccountName, valueEllipsis = true)
        HorizontalDivider(color = tealFinanceFieldOutlineColor(MaterialTheme.colorScheme))
        Column(verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_UNPAID_GAP)) {
            Text(content.unpaidLabel, Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_LABEL_LINE), style = MaterialTheme.typography.bodyMedium, color = secondary)
            Text(
                content.unpaidText,
                style = tealFinanceCardUnpaidTextStyle(MaterialTheme.typography),
                color = if (content.overpaid) MaterialTheme.extraColors.success else MaterialTheme.colorScheme.onSurface,
            )
        }
        content.details.forEach { CardDetailRow(it.label, it.value, valueEllipsis = false) }
    }
}

/**
 * A label at the start and its value at the end (frame nodes 198:45, 198:52). The value of a name ([valueEllipsis]) takes what the label
 * leaves and ends with an ellipsis; any other value takes the width that it needs and shows whole, and the label takes the rest.
 */
@Composable
private fun CardDetailRow(label: String, value: String, valueEllipsis: Boolean) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(
            label,
            (if (valueEllipsis) Modifier else Modifier.weight(1f, fill = false)).lineBox(TEAL_FINANCE_CARD_PAGE_LABEL_LINE),
            style = MaterialTheme.typography.bodyMedium,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            softWrap = !valueEllipsis,
        )
        Text(
            value,
            (if (valueEllipsis) Modifier.weight(1f, fill = false) else Modifier).padding(start = TEAL_FINANCE_CARD_PAGE_NAME_GAP).lineBox(TEAL_FINANCE_CARD_PAGE_VALUE_LINE),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = if (valueEllipsis) 1 else Int.MAX_VALUE,
            overflow = if (valueEllipsis) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}

/** The tag 已封存 after the name of an archived card: a 1 dp outline, the muted text 12 Regular, 54 x 22 for three characters (frame node 198:247). */
@Composable
internal fun ArchivedTag(text: String) {
    Text(
        text,
        Modifier
            .border(1.dp, tealFinanceFieldOutlineColor(MaterialTheme.colorScheme), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = TEAL_FINANCE_TAG_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_CARD_PAGE_TAG_PADDING_VERTICAL)
            .lineBox(TEAL_FINANCE_TAG_LINE),
        style = MaterialTheme.typography.bodySmall,
        color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
        maxLines = 1,
        softWrap = false,
    )
}

/** The button 繳款, as wide as the page and 40 high (frame node 198:61). */
@Composable
private fun CardPayButton(onClick: () -> Unit) {
    DrawnControlSizes {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 24.dp)) {
            Text(CardPageAction.PAY.label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The card 尚無紀錄。 (frame node 198:319): the text 16 muted, centred, 32 above and below. */
@Composable
private fun CardEmptyCard(text: String) {
    Box(
        Modifier.cardModifier().padding(horizontal = TEAL_FINANCE_CARD_PAGE_HEADER_PADDING, vertical = TEAL_FINANCE_CARD_PAGE_EMPTY_PADDING_VERTICAL),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            textAlign = TextAlign.Center,
        )
    }
}

/** The largest share of the width of a record card that the amounts take beside the texts; wider amounts go under the texts. */
private const val CARD_RECORD_AMOUNT_MAX_SHARE = 0.6f

/**
 * One record or payment as a card (frame nodes 198:64, 198:222): the date and the type tag, the summary under them (up to two lines,
 * then an ellipsis), and the amount at the end, centred in the card. A tap opens the edit page. The amounts show whole, and so do the
 * date and the tag: when the amounts need more than [CARD_RECORD_AMOUNT_MAX_SHARE] of the card, or leave less than the date and the
 * tag need (a large amount with a large system font), they go under the texts.
 */
@Composable
private fun CardRecordCard(row: CardRecordRow, onClick: () -> Unit) {
    val content = cardRecordCardContent(row)
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val secondary = tealFinanceSecondaryTextColor(scheme)
    Layout(
        content = {
            Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_NAME_GAP), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    content.dateText,
                    Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_RECORD_TITLE_LINE),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                OutlineTag(content.typeText, cardTypeTagColors(content.kind, scheme, extra), Modifier.heightIn(min = TEAL_FINANCE_CARD_PAGE_TYPE_TAG_HEIGHT))
            }
            Text(
                content.summary,
                Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_RECORD_SUMMARY_LINE),
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Column(horizontalAlignment = Alignment.End) {
                content.foreignAmountText?.let {
                    Text(it, Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_LABEL_LINE), style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1, softWrap = false)
                }
                Text(
                    content.amountText,
                    Modifier.lineBox(TEAL_FINANCE_CARD_PAGE_RECORD_AMOUNT_LINE),
                    style = MaterialTheme.typography.titleMedium,
                    color = cardAmountColor(content.kind, scheme, extra),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        modifier = Modifier.cardModifier().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_CARD_PAGE_RECORD_PADDING_VERTICAL),
    ) { measurables, constraints ->
        val gap = TEAL_FINANCE_CARD_PAGE_RECORD_COLUMN_GAP.roundToPx()
        val lineGap = TEAL_FINANCE_CARD_PAGE_RECORD_LINE_GAP.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val amounts = measurables[2].measure(loose)
        val titleNeeds = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val beside = amounts.width <= constraints.maxWidth * CARD_RECORD_AMOUNT_MAX_SHARE &&
            constraints.maxWidth - amounts.width - gap >= titleNeeds
        val textWidth = if (beside) constraints.maxWidth - amounts.width - gap else constraints.maxWidth
        val textConstraints = loose.copy(maxWidth = textWidth)
        val title = measurables[0].measure(textConstraints)
        val summary = measurables[1].measure(textConstraints)
        val textsHeight = title.height + lineGap + summary.height
        val height = if (beside) maxOf(textsHeight, amounts.height) else textsHeight + lineGap + amounts.height
        layout(constraints.maxWidth, height.coerceIn(constraints.minHeight, maxOf(constraints.minHeight, constraints.maxHeight))) {
            val top = if (beside) (height - textsHeight) / 2 else 0
            title.place(0, top)
            summary.place(0, top + title.height + lineGap)
            if (beside) amounts.place(constraints.maxWidth - amounts.width, (height - amounts.height) / 2)
            else amounts.place(constraints.maxWidth - amounts.width, textsHeight + lineGap)
        }
    }
}

/** The archive dialog, size S (frames 199:308, 199:379, 199:455): the texts and the look of the buttons come from [dialog]. */
@Composable
private fun CardArchiveDialogView(dialog: CardArchiveDialog, actions: CardScreenActions) {
    DialogFrame(
        title = dialog.title,
        saving = dialog.saving,
        savingLayer = LayerKind.ArchiveDialog,
        onDismiss = actions::cancelArchive,
        actions = {
            DialogCancelButton(dialog.cancelLabel, dialog.buttonLook, DialogKind.ArchiveAccount, actions::cancelArchive)
            DialogConfirmButton(dialog.confirmLabel, dialog.buttonLook, DialogKind.ArchiveAccount, actions::confirmArchive)
        },
    ) {
        Text(
            dialog.body,
            style = tealFinanceDialogBodyTextStyle(MaterialTheme.typography),
            color = tealFinanceDialogBodyColor(MaterialTheme.colorScheme),
        )
    }
}

/**
 * A card under its account in the account list (frame nodes 218:313, 218:320): indented 16, radius 12; the name (with the tag of an
 * archived card) and the unpaid amount with its label on the first line, and for a card with a closing day 本期應繳 and 未出帳 on a
 * second line. A tap opens the card page. The amounts show whole and the name ends with an ellipsis.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardSubRow(row: AccountCardRow, onOpen: () -> Unit) {
    val content = cardSubRowContent(row)
    val secondary = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Column(
        Modifier
            .padding(start = TEAL_FINANCE_CARD_ROW_INDENT)
            .cardModifier(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = TEAL_FINANCE_CARD_ROW_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_CARD_ROW_PADDING_VERTICAL),
        Arrangement.spacedBy(TEAL_FINANCE_CARD_ROW_LINE_GAP),
    ) {
        NameAndAmount(
            name = {
                Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_PAGE_NAME_GAP), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        content.name,
                        Modifier.weight(1f, fill = false).lineBox(TEAL_FINANCE_CARD_ROW_NAME_LINE),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (content.muted) secondary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    content.archivedTag?.let { ArchivedTag(it) }
                }
            },
            amount = {
                Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_ROW_ITEM_GAP), verticalAlignment = Alignment.CenterVertically) {
                    Text(content.unpaidLabel, Modifier.lineBox(TEAL_FINANCE_CARD_ROW_LABEL_LINE), style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1, softWrap = false)
                    Text(
                        content.unpaidText,
                        Modifier.lineBox(TEAL_FINANCE_CARD_ROW_NAME_LINE),
                        style = tealFinanceCardRowAmountTextStyle(MaterialTheme.typography),
                        color = if (content.muted) secondary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
        if (content.billing.isNotEmpty()) {
            // 本期應繳 at the start and 未出帳 at the end; with a large system font the second goes to its own line.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_ROW_LINE_GAP),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                content.billing.forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TEAL_FINANCE_CARD_ROW_BILLING_GAP), verticalAlignment = Alignment.CenterVertically) {
                        Text(line.label, Modifier.lineBox(TEAL_FINANCE_CARD_ROW_BILLING_LINE), style = MaterialTheme.typography.bodySmall, color = secondary, maxLines = 1, softWrap = false)
                        Text(
                            line.value,
                            Modifier.lineBox(TEAL_FINANCE_CARD_ROW_BILLING_LINE),
                            style = tealFinanceCardRowBillingAmountTextStyle(MaterialTheme.typography),
                            color = if (content.muted) secondary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The name at the start and the amount at the end of one line (frame node 269:41). The amount shows whole and the name ends with an
 * ellipsis; when the name has no room beside the amount (a large amount or a large system font), the amount goes under the name.
 */
@Composable
private fun NameAndAmount(name: @Composable () -> Unit, amount: @Composable () -> Unit) {
    Layout(content = { name(); amount() }, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = TEAL_FINANCE_CARD_ROW_ITEM_GAP.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val amount = measurables[1].measure(loose)
        val nameNeeds = measurables[0].minIntrinsicWidth(Constraints.Infinity).coerceAtMost(CARD_ROW_NAME_MIN_WIDTH.roundToPx())
        val beside = constraints.maxWidth - amount.width - gap >= nameNeeds
        val name = measurables[0].measure(loose.copy(maxWidth = if (beside) constraints.maxWidth - amount.width - gap else constraints.maxWidth))
        val height = if (beside) maxOf(name.height, amount.height) else name.height + amount.height
        layout(constraints.maxWidth, height) {
            name.place(0, if (beside) (height - name.height) / 2 else 0)
            amount.place(constraints.maxWidth - amount.width, if (beside) (height - amount.height) / 2 else name.height)
        }
    }
}

/** The least width that the name of a card row keeps beside the amount; a name that has less goes above the amount. */
private val CARD_ROW_NAME_MIN_WIDTH = 96.dp
