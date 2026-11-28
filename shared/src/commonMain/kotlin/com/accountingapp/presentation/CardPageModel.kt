package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaid
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.concurrent.Volatile

/** The fixed texts of the card page and its archive dialog (信用卡-信用卡頁.md). The card rows of the account list use the labels too. */
object CardPageTexts {
    /** The title of the `arrow_back` icon. */
    const val BACK_TITLE = "返回"

    const val NAME_LABEL = "名稱"
    const val BOUND_ACCOUNT_LABEL = "綁定帳戶"
    const val UNPAID_LABEL = "未繳金額"
    const val OVERPAID_LABEL = "溢繳"
    const val CURRENT_DUE_LABEL = "本期應繳"
    const val NOT_YET_BILLED_LABEL = "未出帳"
    const val NEXT_DUE_LABEL = "下次繳款截止日"
    const val ARCHIVED_TAG = "已封存"

    /** The next due date of a card that has a closing day and no due day. */
    const val NO_DUE_DATE = "-"

    /** The columns of the table, in order. */
    val COLUMNS = listOf("#", "日期", "類型", "分類", "金額", "備註")
    const val EMPTY = "尚無紀錄。"

    const val EXPENSE = "消費"
    const val REFUND = "刷退"
    const val PAYMENT = "繳款"

    /** The category or the note of a row that has none. */
    const val NO_VALUE = "-"

    const val ARCHIVE_DIALOG_TITLE = "封存"
    const val ARCHIVE_DIALOG_CANCEL = "取消"
    const val ARCHIVE_DIALOG_CONFIRM = "確認"
    const val ARCHIVE_FAILED = "封存失敗，請重新操作。"
    const val RESTORE_FAILED = "還原失敗，請重新操作。"

    /** The summary line of a record card (摘要為分類、金額與備註): the category and the note, each as [NO_VALUE] when it has none. */
    fun summary(category: String, note: String): String = "分類 $category · 備註 $note"

    fun archiveDialogBody(cardName: String): String =
        "是否確認封存此信用卡($cardName)？封存後不可編輯與繳款，也不能再用於新增紀錄，既有紀錄會保留。"

    fun payFailedArchived(cardName: String): String = "繳款失敗，此信用卡($cardName)已封存，無法繳款。"

    fun editFailedArchived(cardName: String): String = "編輯失敗，此信用卡($cardName)已封存，無法編輯。"

    fun archiveFailedArchived(cardName: String): String = "封存失敗，此信用卡($cardName)已封存。"

    fun archiveSucceeded(cardName: String): String = "封存成功，此信用卡($cardName)已封存。"

    fun restoreFailedActive(cardName: String): String = "還原失敗，此信用卡($cardName)已是使用中。"

    fun restoreFailedBoundAccountArchived(accountName: String): String =
        "還原失敗，此信用卡的綁定帳戶($accountName)已封存，請先還原該帳戶。"

    fun restoreFailedRewardAccountArchived(accountName: String): String =
        "還原失敗，此信用卡的回饋帳戶($accountName)已封存，請先還原該帳戶。"

    fun restoreSucceeded(cardName: String): String = "還原成功，此信用卡($cardName)已還原。"
}

/** The actions of the page, in display order. 繳款 is a button with text; the others are icons and [label] is their title. */
enum class CardPageAction(val label: String, val isIcon: Boolean) {
    PAY("繳款", false),
    EDIT("編輯", true),
    ARCHIVE("封存", true),
    UNARCHIVE("還原", true),
}

/**
 * The amounts of a card that the card page and the card row of the account list show: the unpaid amount with its label
 * (未繳金額, or 溢繳 with the positive amount when the unpaid amount is below 0), and 本期應繳 and 未出帳 only for a card that
 * has a closing day (null otherwise). 未出帳 below 0 is written `-NT$ 1,200`.
 */
data class CardAmountLines(
    val unpaidLabel: String,
    val unpaidText: String,
    val currentDueText: String?,
    val notYetBilledText: String?,
)

/** The texts of [unpaid]; the page and the row of the account list call this one function, so both show the same values. */
fun cardAmountLines(unpaid: CardUnpaid): CardAmountLines = CardAmountLines(
    unpaidLabel = if (unpaid.isOverpaid) CardPageTexts.OVERPAID_LABEL else CardPageTexts.UNPAID_LABEL,
    unpaidText = TwdFormat.twd(if (unpaid.isOverpaid) unpaid.overpaid else unpaid.unpaid),
    currentDueText = unpaid.currentDue?.let(TwdFormat::twd),
    notYetBilledText = unpaid.notYetBilled?.let(TwdFormat::twd),
)

/** The data above the table. [archivedTag] is set only for an archived card. [nextDueText] is null for a card without a closing day. */
data class CardPageHeader(
    val name: String,
    val archived: Boolean,
    val archivedTag: String?,
    val boundAccountName: String,
    val amounts: CardAmountLines,
    val nextDueText: String?,
    val actions: List<CardPageAction>,
)

enum class CardRecordKind { EXPENSE, REFUND, PAYMENT }

/**
 * One row of the table. [id] is the id of the record or of the payment, and [key] is unique among the rows. [amountText] is the
 * first line of the amount: 入帳金額 `NT$ 4,000`, or the foreign amount `USD 20.00` of a foreign record; [secondAmountText] is
 * the 入帳金額 under it, or null for a record in TWD. [categoryTooltip] and [noteTooltip] are the full texts.
 */
data class CardRecordRow(
    val key: String,
    val id: String,
    val kind: CardRecordKind,
    val serialText: String,
    val dateText: String,
    val typeText: String,
    val categoryText: String,
    val categoryTooltip: String,
    val amountText: String,
    val secondAmountText: String?,
    val noteText: String,
    val noteTooltip: String,
)

/**
 * The archive dialog (size S). While [saving], a mask with a spinner covers it and both buttons take no tap. [message] is the
 * failure of the last confirm that kept the dialog open.
 */
data class CardArchiveDialog(val cardName: String, val saving: Boolean, val message: UserMessage?) {
    val title: String get() = CardPageTexts.ARCHIVE_DIALOG_TITLE
    val body: String get() = CardPageTexts.archiveDialogBody(cardName)
    val cancelLabel: String get() = CardPageTexts.ARCHIVE_DIALOG_CANCEL
    val confirmLabel: String get() = CardPageTexts.ARCHIVE_DIALOG_CONFIRM
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/** Where a tap leads. A tap that stays on the page returns null. */
sealed class CardPageNavigation {
    /** The edit page of a card expense or a card refund. */
    data class Record(val recordId: String) : CardPageNavigation()

    /** The edit page of a payment. */
    data class Payment(val paymentId: String) : CardPageNavigation()

    /** The payment page, to add a payment of this card. */
    data object NewPayment : CardPageNavigation()

    /** The edit page of this card. */
    data object EditCard : CardPageNavigation()
}

/** The page is left: the user goes back to the page before, which shows [message] as an error. */
data class CardPageLeave(val message: String)

/**
 * What the page shows. While [loading], the content area shows a loading indicator. [restoring] is true while a restore
 * runs: a mask with a spinner covers the page and nothing below it takes a tap. [emptyText] is set only when the card has no
 * record and no payment.
 */
data class CardPageState(
    val loading: Boolean,
    val hasContent: Boolean,
    val header: CardPageHeader?,
    val rows: List<CardRecordRow>,
    val emptyText: String?,
    val message: UserMessage?,
    val leave: CardPageLeave?,
    val archiveDialog: CardArchiveDialog?,
    val restoring: Boolean,
)

/** What a successful read of the page gave. */
private data class CardPageContent(val header: CardPageHeader, val rows: List<CardRecordRow>)

/**
 * Logic of the card page and its archive dialog (信用卡-信用卡頁.md). It has no Android types.
 *
 * [open] enters the page and [load] reads it (call [load] off the main thread). An action that finds a stale page reads again
 * inside its own call, so the state after it already shows the reloaded page. A read of the page that fails, on the first load or
 * on a reload, leaves the page with the query failure. A tap that starts a write first calls its `begin` function (false:
 * nothing may start, for example a second tap while the first runs), so the screen shows the mask before the write runs; then it
 * calls the function that does the write. The state decides every refusal: while the page loads, a dialog is open, or a write
 * runs, no tap starts anything. Call the `tap` and `begin` functions from one thread (the main thread of the screen).
 *
 * The table lists the card expenses, the card refunds and the payments of the card of every date. Its order is the date
 * descending, then the order of adding descending. A record and a payment take their order of adding from one sequence (data
 * from before has two sequences and its numbers are compared as stored); then the save time decides, and when all are equal a
 * payment comes before a record.
 */
class CardPageModel(
    val cardId: String,
    private val cards: CardService,
    private val accounts: AccountService,
    private val cardUnpaid: CardUnpaidService,
    private val payments: CardPaymentService,
    private val transactions: TransactionService,
    private val categories: CategoryService,
    private val today: () -> CalendarDate,
) {
    @Volatile private var pendingLoad = false

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var state: CardPageState = enteredState()
        private set

    /** True while the read of the entry waits for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /**
     * True when a tap on a row, 繳款, `edit`, `archive` or `unarchive` starts something: the page is loaded, it is not left, no
     * dialog is open, and no restore runs. A tap that finds it false starts nothing and shows no message.
     */
    val acceptsTaps: Boolean
        get() = !(state.loading || pendingLoad || state.leave != null || state.archiveDialog != null || state.restoring)

    /** Enters the page: loading. */
    fun open(): CardPageState {
        pendingLoad = true
        state = enteredState()
        return state
    }

    /** Reads the card and its rows. A failed read leaves the page with the query failure. Does nothing when no read waits. */
    fun load(): CardPageState {
        if (!pendingLoad) return state
        state = readInto(state, successMessage = null)
        pendingLoad = false
        return state
    }

    /**
     * The edit page of a record or a payment, or the page after it, failed to open: the page stays and reads again (the row
     * may be gone). Does nothing while a tap is refused.
     */
    fun reloadAfterFailedOpen(): CardPageState {
        if (!acceptsTaps) return state
        reload(null, isError = false)
        return state
    }

    // --- 點擊紀錄列 ---

    /**
     * The tap on a row ([CardRecordRow.key]): the edit page of the record or of the payment. A record or a payment that is gone
     * is handled by that page. A key that the table does not hold stays on the page and reads it again.
     */
    fun tapRow(key: String): CardPageNavigation? {
        if (!acceptsTaps) return null
        val row = state.rows.firstOrNull { it.key == key }
        if (row == null) {
            reload(null, isError = false)
            return null
        }
        return if (row.kind == CardRecordKind.PAYMENT) CardPageNavigation.Payment(row.id) else CardPageNavigation.Record(row.id)
    }

    // --- 點擊繳款, edit icon, archive icon ---

    /** The tap on 繳款: the payment page for an active card, or the error and a reload for a card that is archived now. */
    fun tapPay(): CardPageNavigation? {
        val card = cardOfTap() ?: return null
        if (card.archived) {
            reload(CardPageTexts.payFailedArchived(card.name), isError = true)
            return null
        }
        return CardPageNavigation.NewPayment
    }

    /** The tap on `edit`: the edit page for an active card, or the error and a reload for a card that is archived now. */
    fun tapEdit(): CardPageNavigation? {
        val card = cardOfTap() ?: return null
        if (card.archived) {
            reload(CardPageTexts.editFailedArchived(card.name), isError = true)
            return null
        }
        return CardPageNavigation.EditCard
    }

    /** The tap on `archive`: the archive dialog opens for an active card, or the error and a reload for a card that is archived now. Never navigates. */
    fun tapArchive(): CardPageNavigation? {
        val card = cardOfTap() ?: return null
        if (card.archived) {
            reload(CardPageTexts.archiveFailedArchived(card.name), isError = true)
            return null
        }
        state = state.copy(archiveDialog = CardArchiveDialog(card.name, saving = false, message = null), message = null)
        return null
    }

    // --- 封存 Dialog ---

    /** 取消: the dialog closes and the card stays. Does nothing while the archive runs. */
    fun cancelArchive(): CardPageState {
        val dialog = state.archiveDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(archiveDialog = null)
        return state
    }

    /** The tap on 確認: the mask covers the dialog until [confirmArchive] ends. False when no dialog is open or an archive already runs. */
    fun beginArchive(): Boolean {
        val dialog = state.archiveDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(archiveDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Archives the card. The scenarios run from the top: the card is archived already (the dialog closes, the page reloads,
     * the error), the write fails (the dialog stays open, the mask ends, and 確認 can be tapped again), the card is active (the
     * dialog closes, the card is archived, the page reloads, the success message). Does nothing when [beginArchive] did not
     * start an archive.
     */
    fun confirmArchive(): CardPageState {
        val dialog = state.archiveDialog ?: return state
        if (!dialog.saving) return state
        try {
            val archived = cards.archive(cardId)
            reload(CardPageTexts.archiveSucceeded(archived.name), isError = false)
        } catch (e: DomainException) {
            if (e.error == DomainError.CardArchived) {
                reload(CardPageTexts.archiveFailedArchived(currentCardName(dialog.cardName)), isError = true)
            } else {
                keepDialog(dialog, CardPageTexts.ARCHIVE_FAILED)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepDialog(dialog, CardPageTexts.ARCHIVE_FAILED)
        }
        return state
    }

    private fun keepDialog(dialog: CardArchiveDialog, text: String) {
        state = state.copy(archiveDialog = dialog.copy(saving = false, message = post(text, isError = true)))
    }

    // --- 點擊 unarchive icon ---

    /**
     * The tap on `unarchive`: the mask covers the page until [restore] ends. False when the page shows no archived card, when a
     * tap is refused (a dialog is open, the page loads), or when a restore already runs.
     */
    fun beginRestore(): Boolean {
        if (!acceptsTaps) return false
        if (state.header?.archived != true) return false
        state = state.copy(restoring = true, message = null)
        return true
    }

    /**
     * Restores the card. The scenarios run from the top: the card is active already (the mask ends, the page reloads, the
     * error), the bound account is archived, the reward account is archived (the mask ends and the page stays with the error
     * and the account name), the write fails (the mask ends; the same tap can try again), the card is archived and both
     * accounts are active (the card is restored, the page reloads, the success message). Does nothing when [beginRestore] did
     * not start a restore.
     */
    fun restore(): CardPageState {
        if (!state.restoring) return state
        try {
            val restored = cards.unarchive(cardId)
            reload(CardPageTexts.restoreSucceeded(restored.name), isError = false)
        } catch (e: DomainException) {
            restoreRefused(e.error)
        } catch (e: Exception) {
            rethrowCancellation(e)
            endRestore(CardPageTexts.RESTORE_FAILED)
        }
        return state
    }

    private fun restoreRefused(error: DomainError) {
        when (error) {
            DomainError.CardNotArchived -> reload(CardPageTexts.restoreFailedActive(currentCardName(state.header?.name.orEmpty())), isError = true)
            DomainError.CardBoundAccountArchived ->
                endRestore(CardPageTexts.restoreFailedBoundAccountArchived(accountName { it.boundAccountId }))
            DomainError.CardRewardAccountArchived ->
                endRestore(CardPageTexts.restoreFailedRewardAccountArchived(accountName { it.rewardAccountId }))
            else -> endRestore(CardPageTexts.RESTORE_FAILED)
        }
    }

    private fun endRestore(text: String) {
        state = state.copy(restoring = false, message = post(text, isError = true))
    }

    // --- reading ---

    /**
     * The card of a tap, read again. A refused tap and a failed read return null; a failed read shows the query failure and
     * stays on the page. A card that is gone reads the page again, which leaves it.
     */
    private fun cardOfTap(): Card? {
        if (!acceptsTaps) return null
        val card = try {
            cards.get(cardId)
        } catch (e: Exception) {
            rethrowCancellation(e)
            state = state.copy(message = post(QUERY_FAILED_MESSAGE, isError = true))
            return null
        }
        if (card == null) {
            reload(null, isError = false)
            return null
        }
        return card
    }

    /** The name of the card for a message; [fallback] when the card cannot be read. */
    private fun currentCardName(fallback: String): String = try {
        cards.get(cardId)?.name ?: fallback
    } catch (e: Exception) {
        rethrowCancellation(e)
        fallback
    }

    /** The name of the account that [idOf] picks from the card; empty when the card or the account cannot be read. */
    private fun accountName(idOf: (Card) -> String?): String = try {
        cards.get(cardId)?.let(idOf)?.let { accounts.get(it)?.name }.orEmpty()
    } catch (e: Exception) {
        rethrowCancellation(e)
        ""
    }

    /**
     * Closes the dialog and the mask, reads the page again, and then shows [text] ([text] null shows none). A failed read
     * leaves the page with the query failure.
     */
    private fun reload(text: String?, isError: Boolean) {
        val closed = state.copy(archiveDialog = null, restoring = false, message = null)
        state = readInto(closed, successMessage = text?.let { it to isError })
    }

    private fun readInto(base: CardPageState, successMessage: Pair<String, Boolean>?): CardPageState {
        val content = try {
            contentOfCard()
        } catch (e: Exception) {
            rethrowCancellation(e)
            return base.copy(loading = false, leave = CardPageLeave(QUERY_FAILED_MESSAGE))
        }
        return base.copy(
            loading = false,
            hasContent = true,
            header = content.header,
            rows = content.rows,
            emptyText = CardPageTexts.EMPTY.takeIf { content.rows.isEmpty() },
            message = successMessage?.let { (text, isError) -> post(text, isError) },
            leave = null,
        )
    }

    private fun contentOfCard(): CardPageContent {
        val card = cards.get(cardId) ?: throw DomainException(DomainError.CardNotFound)
        val unpaid = cardUnpaid.of(cardId, today())
        val boundAccountName = accounts.get(card.boundAccountId)?.name.orEmpty()
        val header = CardPageHeader(
            name = card.name,
            archived = card.archived,
            archivedTag = CardPageTexts.ARCHIVED_TAG.takeIf { card.archived },
            boundAccountName = boundAccountName,
            amounts = cardAmountLines(unpaid),
            nextDueText = if (card.closingDay == null) null else unpaid.nextDueDate?.let(::formatDate) ?: CardPageTexts.NO_DUE_DATE,
            actions = if (card.archived) listOf(CardPageAction.UNARCHIVE)
            else listOf(CardPageAction.PAY, CardPageAction.EDIT, CardPageAction.ARCHIVE),
        )
        return CardPageContent(header, rowsOfCard())
    }

    /** The records and the payments of the card in the order of the table, with the serial numbers from 1. */
    private fun rowsOfCard(): List<CardRecordRow> {
        val names = categoryNames()
        val items = transactions.listOfCard(cardId).map { SortItem(it.date, it.createdOrder, it.savedAt, isPayment = false) { serial -> recordRow(it, serial, names) } } +
            payments.list(cardId).map { SortItem(it.date, it.createdOrder, it.savedAt, isPayment = true) { serial -> paymentRow(it, serial) } }
        val ordered = items.sortedWith(
            compareByDescending<SortItem> { it.date }
                .thenByDescending { it.createdOrder }
                .thenByDescending { it.savedAt }
                .thenByDescending { it.isPayment },
        )
        return ordered.mapIndexed { index, item -> item.row(index + 1) }
    }

    private class SortItem(
        val date: CalendarDate,
        val createdOrder: Long,
        val savedAt: Long,
        val isPayment: Boolean,
        val row: (serial: Int) -> CardRecordRow,
    )

    /** The names of all categories (also the disabled ones), read once for a page read. */
    private fun categoryNames(): Map<String, String> =
        (categories.list(CategoryType.EXPENSE) + categories.list(CategoryType.INCOME)).associate { it.id to it.name }

    private fun recordRow(record: Transaction, serial: Int, names: Map<String, String>): CardRecordRow {
        val credited = requireNotNull(record.creditedTwd) { "a card record has a credited amount" }
        val category = record.categoryId?.let { names[it] } ?: CardPageTexts.NO_VALUE
        val foreign = record.consumptionCurrency != Currency.TWD
        val note = record.note.ifEmpty { CardPageTexts.NO_VALUE }
        val refund = record.type == TransactionType.INCOME
        return CardRecordRow(
            key = "record-${record.id}",
            id = record.id,
            kind = if (refund) CardRecordKind.REFUND else CardRecordKind.EXPENSE,
            serialText = serial.toString(),
            dateText = formatDate(record.date),
            typeText = if (refund) CardPageTexts.REFUND else CardPageTexts.EXPENSE,
            categoryText = category,
            categoryTooltip = category,
            amountText = if (foreign) MoneyFormat.format(record.amount, record.consumptionCurrency) else TwdFormat.twd(credited),
            secondAmountText = if (foreign) TwdFormat.twd(credited) else null,
            noteText = note,
            noteTooltip = note,
        )
    }

    private fun paymentRow(payment: CardPayment, serial: Int): CardRecordRow {
        val note = payment.note.ifEmpty { CardPageTexts.NO_VALUE }
        return CardRecordRow(
            key = "payment-${payment.id}",
            id = payment.id,
            kind = CardRecordKind.PAYMENT,
            serialText = serial.toString(),
            dateText = formatDate(payment.date),
            typeText = CardPageTexts.PAYMENT,
            categoryText = CardPageTexts.NO_VALUE,
            categoryTooltip = CardPageTexts.NO_VALUE,
            amountText = TwdFormat.twd(payment.amount),
            secondAmountText = null,
            noteText = note,
            noteTooltip = note,
        )
    }

    private fun post(text: String, isError: Boolean): UserMessage {
        val posted = nextMessage(lastPosted, text, isError)
        lastPosted = posted
        return posted
    }

    private fun enteredState(): CardPageState = CardPageState(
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
}
