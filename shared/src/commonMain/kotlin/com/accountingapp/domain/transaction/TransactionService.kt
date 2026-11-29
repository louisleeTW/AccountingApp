package com.accountingapp.domain.transaction

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardRewardPosting
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.reconciliation.ReconciliationReset
import com.accountingapp.domain.store.PastItem
import com.accountingapp.domain.store.PastItems
import com.accountingapp.domain.store.StoreRepository
import kotlin.time.Clock

/**
 * Adds, edits, and deletes records. Balances are not checked; they can go negative.
 * [clock] gives the save time in milliseconds; each save gets a time later than every stored one, also when the clock stands still or goes back.
 *
 * A card expense keeps a reward, and the reward is posted to the reward account of the card (信用卡.md 回饋): an add, an edit,
 * and a delete of the record also add, change, or delete the posted reward, in one [atomic] unit of writes. The posted reward
 * of a cash reward is an income record that follows its card expense; an edit or a delete of that record alone is refused with
 * [DomainError.RewardRecordLocked]. A reward on a points account is a points record of [pointsRecords].
 */
class TransactionService(
    private val repository: TransactionRepository,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val newId: () -> String = SequentialIds("transaction") { repository.getAll().map { it.id } },
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** The stores that a record can name. */
    private val stores: StoreRepository,
    /** The cards that a record can be paid with. The services of the app always give it; the empty default is for tests of records without a card. */
    private val cards: CardRepository = InMemoryCardRepository(),
    /** The card payments, whose add orders share one sequence with the records. The services of the app always give it. */
    private val payments: CardPaymentRepository = InMemoryCardPaymentRepository(),
    /** The points records that a points reward is posted to. The services of the app always give it. */
    pointsRecords: PointsRecordRepository = InMemoryPointsRecordRepository(),
    /** Runs the writes of one add, edit, or delete as one unit; the storage gives a database transaction. */
    private val atomic: AtomicWrite = AtomicWrite.None,
    /**
     * Told of each change that is stored, in the same unit of writes, so that the reconciled months that the change affects go back to
     * not reconciled (每月對帳.md 紀錄變更與對帳狀態). The services of the app always give it.
     */
    private val reconciliation: ReconciliationReset = ReconciliationReset.None,
) {
    private val rewards = CardRewardPosting(
        transactions = repository,
        pointsRecords = pointsRecords,
        accounts = accounts,
        cards = cards,
        categories = categories,
        newTransactionId = { newId() },
        nextTransactionOrder = { nextCreatedOrder() },
        nextTransactionSavedAt = { nextSavedAt() },
        clock = clock,
    )

    fun get(id: String): Transaction? = repository.get(id)

    /** The account that holds the reward posted for the card expense [id] (the account of the cash income record, or of the points record), or null. */
    fun postedRewardAccountIdOf(id: String): String? = rewards.postedAccountIdOf(id)

    /** The records that are paid with the card (card expenses and card refunds) of every date, without their line items, in the order of adding. */
    fun listOfCard(cardId: String): List<Transaction> = repository.getAll().filter { it.cardId == cardId }

    /**
     * The past items of a store (收支紀錄-新增編輯.md 從過去品項帶入 Dialog): one entry for each item name in the saved records
     * of the store whose record currency is [currency] (the consumption currency of a card record, else the currency of
     * its account), with the unit price and date of its latest use. Reads the records with their line items.
     */
    fun pastItems(storeId: String, currency: Currency): List<PastItem> {
        val currencies = accounts.getAll().associate { it.id to it.currency }
        val sameCurrency = repository.getAllWithItems().filter { record ->
            val accountCurrency = currencies[record.accountId]
            accountCurrency != null && record.recordCurrency(accountCurrency) == currency
        }
        return PastItems.of(sameCurrency, storeId) { true }
    }

    fun add(draft: TransactionDraft): Transaction {
        validate(draft, original = null)
        val outcome = rewards.decide(draft, original = null)
        val transaction = draft.toTransactionWithReward(outcome, id = newId(), createdOrder = nextCreatedOrder(), savedAt = nextSavedAt())
        val posting = rewards.plan(transaction, previous = null)
        atomic.run {
            repository.save(transaction)
            posting()
            reconciliation.afterRecordChange(listOfNotNull(transaction, rewards.postedCashRecordOf(transaction.id)))
        }
        return transaction
    }

    /**
     * The type cannot change. The record may keep an archived account or a disabled category that it already uses. A posted
     * cash reward cannot be edited alone: the checks are the record is missing, the record is a posted reward, the type
     * changed, then the checks of the values.
     */
    fun edit(id: String, draft: TransactionDraft): Transaction {
        val original = repository.get(id) ?: fail(DomainError.TransactionNotFound)
        if (original.isPostedReward) fail(DomainError.RewardRecordLocked)
        if (draft.type != original.type) fail(DomainError.TransactionTypeChanged)
        validate(draft, original)
        val outcome = rewards.decide(draft, original)
        val transaction = draft.toTransactionWithReward(
            outcome, id = id, createdOrder = original.createdOrder, recurring = original.recurring, savedAt = nextSavedAt(),
        )
        val posting = rewards.plan(transaction, previous = original)
        val postedBefore = rewards.postedCashRecordOf(id)
        atomic.run {
            repository.save(transaction)
            posting()
            // The record before and after, and the cash reward before and after: the month and the object are checked on both sides.
            reconciliation.afterRecordChange(listOfNotNull(original, postedBefore, transaction, rewards.postedCashRecordOf(id)))
        }
        return transaction
    }

    /**
     * Builds one recurring record for each draft, without saving. Ids and creation orders continue after the stored
     * records, in the order of [drafts]. The caller saves them, so that a run saves all records or none. A card expense
     * has its reward (see [planRewards] for the posting).
     */
    fun prepareRecurring(drafts: List<TransactionDraft>): List<Transaction> {
        val firstOrder = nextCreatedOrder()
        val firstSavedAt = nextSavedAt()
        return drafts.mapIndexed { index, draft ->
            // A card expense gets the reward of the formula with the rate of its card now (the draft carries no value, so no manual mark).
            val outcome = rewards.decide(draft, original = null)
            draft.toTransactionWithReward(outcome, id = newId(), createdOrder = firstOrder + index, recurring = true, savedAt = firstSavedAt + index)
        }
    }

    /**
     * The postings of the rewards of [records] that [prepareRecurring] built, as one function that the caller runs after it saved
     * the records, in the same unit of writes ([AtomicWrite]). This reads the cards and the accounts and refuses what cannot be
     * posted, and writes nothing. A record without a reward posts nothing.
     */
    fun planRewards(records: List<Transaction>): () -> Unit {
        val postings = records.map { rewards.plan(it, previous = null) }
        return { postings.forEach { it() } }
    }

    /**
     * The reset of the reconciled months that [records] (built by [prepareRecurring]) affect, as one function that the caller runs after it
     * saved the records and posted the rewards, in the same unit of writes. A cash reward counts with its card expense.
     */
    fun planReconciliationReset(records: List<Transaction>): () -> Unit = {
        // One read of the record table for the whole run: a run has no upper bound and the unit of writes holds the database lock.
        val ids = records.mapTo(hashSetOf()) { it.id }
        val cashRewards = repository.getAll().filter { it.rewardForId in ids }
        reconciliation.afterRecordChange(records + cashRewards)
    }

    /**
     * Checks the values of a draft as [add] does. The accounts of [keepAccountIds], the category [keepCategoryId], the
     * store [keepStoreId] and the card [keepCardId] may be archived or disabled, because the thing that is edited already uses them.
     */
    fun check(
        draft: TransactionDraft,
        keepAccountIds: Set<String> = emptySet(),
        keepCategoryId: String? = null,
        keepStoreId: String? = null,
        keepCardId: String? = null,
    ) {
        validate(draft, keepAccountIds, keepCategoryId, keepStoreId, keepCardId)
    }

    /**
     * The records that a save of [draft] touches, for the reminder of a reconciled month (每月對帳.md 紀錄變更與對帳狀態): the stored record
     * and its posted cash reward before, then the record and its cash reward after the save ([id] null for an add). The records after the
     * save are not stored: the reward is the one that the save would keep. Nothing is written. A record that is gone and a posted cash
     * reward (which the save refuses) give none, and so does a draft that the save refuses (the type of the record changed, or a value
     * that [validate] rejects): the save writes nothing, so it touches no record. It never throws for such a draft.
     */
    fun recordsAffectedBySave(id: String?, draft: TransactionDraft): List<Transaction> {
        val original = id?.let { repository.get(it) ?: return emptyList() }
        if (original?.isPostedReward == true) return emptyList()
        if (original != null && draft.type != original.type) return emptyList()
        try {
            validate(draft, original)
        } catch (e: DomainException) {
            return emptyList()
        }
        val outcome = rewards.decide(draft, original)
        val after = draft.toTransactionWithReward(outcome, id = id.orEmpty(), createdOrder = original?.createdOrder ?: 0)
        return listOfNotNull(original, id?.let(rewards::postedCashRecordOf), after, rewards.cashRecordAfter(after, original))
    }

    /** The records that a delete of [id] touches: the record and its posted cash reward. None when the record is gone or is a posted reward. */
    fun recordsAffectedByDelete(id: String): List<Transaction> {
        val original = repository.get(id) ?: return emptyList()
        if (original.isPostedReward) return emptyList()
        return listOfNotNull(original, rewards.postedCashRecordOf(id))
    }

    /** Deletes the record and the reward that it posted. A posted cash reward cannot be deleted alone. */
    fun delete(id: String) {
        val original = repository.get(id) ?: fail(DomainError.TransactionNotFound)
        if (original.isPostedReward) fail(DomainError.RewardRecordLocked)
        val postedBefore = rewards.postedCashRecordOf(id)
        atomic.run {
            rewards.removeFor(id)
            repository.delete(id)
            reconciliation.afterRecordChange(listOfNotNull(original, postedBefore))
        }
    }

    /** One number above every record and every card payment, so that the two kinds can be sorted by the order of adding. */
    private fun nextCreatedOrder(): Long =
        maxOf(repository.getAll().maxOfOrNull { it.createdOrder } ?: 0, payments.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1

    private fun nextSavedAt(): Long = maxOf(clock(), (repository.getAll().maxOfOrNull { it.savedAt } ?: 0) + 1)

    private fun validate(draft: TransactionDraft, original: Transaction?) {
        validate(
            draft, setOfNotNull(original?.accountId, original?.toAccountId), original?.categoryId, original?.storeId, original?.cardId,
        )
    }

    /**
     * The checks run in this order: the amount (in the currency of the account, or the consumption currency of a card
     * record), the note, the account, the card, the line items, the checks of the type, then the range of the reward.
     * The checks of a transfer: the target account, the same account, the category, the store, the fee range, then the
     * currencies of the two accounts (the rate and the amount in). An expense or income takes no fee; that check comes first.
     */
    private fun validate(
        draft: TransactionDraft,
        originalAccounts: Set<String>,
        originalCategoryId: String?,
        originalStoreId: String?,
        originalCardId: String?,
    ) {
        val source = draft.accountId?.let(accounts::get)
        val amountCurrency = if (draft.cardId != null) draft.consumptionCurrency else source?.currency ?: Currency.TWD
        if (draft.amount !in 1..AmountLimits.maxInput(amountCurrency)) fail(DomainError.AmountOutOfRange)
        if (draft.note.length > MAX_NOTE_LENGTH) fail(DomainError.NoteTooLong)
        checkAccount(draft.accountId, originalAccounts)
        checkCard(draft, originalCardId)
        checkLineItems(draft)
        when (draft.type) {
            TransactionType.TRANSFER -> {
                checkAccount(draft.toAccountId, originalAccounts)
                if (draft.toAccountId == draft.accountId) fail(DomainError.SameTransferAccounts)
                if (draft.categoryId != null) fail(DomainError.CategoryNotAllowed)
                if (draft.storeId != null) fail(DomainError.StoreNotAllowed)
                if (draft.fee !in 0..AmountLimits.maxFee(requireNotNull(source).currency)) fail(DomainError.FeeOutOfRange)
                checkTransferCurrencies(draft, requireNotNull(source), requireNotNull(accounts.get(requireNotNull(draft.toAccountId))))
            }
            TransactionType.EXPENSE, TransactionType.INCOME -> {
                if (draft.fee != 0L) fail(DomainError.FeeNotAllowed)
                val expected = if (draft.type == TransactionType.EXPENSE) CategoryType.EXPENSE else CategoryType.INCOME
                checkCategory(draft.categoryId, expected, originalCategoryId)
                checkStore(draft.storeId, originalStoreId)
                checkExpenseOrIncomeCurrency(draft, requireNotNull(source))
            }
        }
        rewards.checkRewardRange(draft)
    }

    /**
     * A transfer has no line items and no receipt discount. A record without items has no receipt discount. A record
     * with items has 1 to 100 of them, each valid, and its amount is the sum of the subtotals minus the receipt discount.
     * The range of the amount is checked with the amount of every record.
     */
    private fun checkLineItems(draft: TransactionDraft) {
        val items = draft.lineItems
        if (draft.type == TransactionType.TRANSFER) {
            if (items.isNotEmpty() || draft.receiptDiscount != 0L) fail(DomainError.LineItemsNotAllowed)
            return
        }
        if (items.isEmpty()) {
            if (draft.receiptDiscount != 0L) fail(DomainError.ReceiptDiscountWithoutItems)
            return
        }
        if (items.size > LineItems.MAX_COUNT) fail(DomainError.TooManyLineItems)
        items.forEach(::checkLineItem)
        if (draft.receiptDiscount < 0) fail(DomainError.ReceiptDiscountOutOfRange)
        val calculated = LineItems.amountOf(items, draft.receiptDiscount) ?: fail(DomainError.AmountOutOfRange)
        if (calculated != draft.amount) fail(DomainError.LineItemsAmountMismatch)
    }

    private fun checkLineItem(item: LineItem) {
        val name = item.name.trim()
        if (name.isEmpty()) fail(DomainError.LineItemNameRequired)
        if (name.length > LineItems.MAX_NAME_LENGTH) fail(DomainError.LineItemNameTooLong)
        if (item.unitPrice < 1) fail(DomainError.LineItemPriceOutOfRange)
        if (item.quantity !in LineItems.MIN_QUANTITY..LineItems.MAX_QUANTITY) fail(DomainError.LineItemQuantityOutOfRange)
        // A product that does not fit in 64 bits is above any discount that fits.
        val product = LineItems.productOf(item.unitPrice, item.quantity)
        if (item.discount < 0 || (product != null && item.discount > product)) fail(DomainError.LineItemDiscountOutOfRange)
    }

    /**
     * A record without a card has the currency of its account and no credited amount. A card is for an expense or an
     * income, it must exist, and it must not be archived unless the record already has it.
     */
    private fun checkCard(draft: TransactionDraft, originalCardId: String?) {
        val cardId = draft.cardId
        if (cardId == null) {
            if (draft.consumptionCurrency != Currency.TWD) fail(DomainError.ConsumptionCurrencyNotAllowed)
            if (draft.twdAmount != null) fail(DomainError.CreditedAmountNotAllowed)
            return
        }
        if (draft.type == TransactionType.TRANSFER) fail(DomainError.CardNotAllowed)
        val card = cards.get(cardId) ?: fail(DomainError.CardNotFound)
        if (card.archived && cardId != originalCardId) fail(DomainError.RecordCardArchived)
    }

    /**
     * A card record in TWD has no rate and no credited amount; its credited amount is the amount. In a foreign currency
     * it has a rate (at most 9,999.999999) and a credited amount from 1 to 999,999,999 that agrees with the rate: it is the
     * amount converted at the rate, or the rate is the one that the edited credited amount gives. A record with
     * a card does not use the currency of its account.
     */
    private fun checkCardCurrency(draft: TransactionDraft) {
        if (draft.consumptionCurrency == Currency.TWD) {
            if (draft.rate != null) fail(DomainError.RecordRateNotAllowed)
            if (draft.twdAmount != null) fail(DomainError.CreditedAmountNotAllowed)
            return
        }
        val rate = (draft.rate ?: fail(DomainError.RecordRateRequired)).requireWithinLimit()
        val twd = draft.twdAmount ?: fail(DomainError.CreditedAmountRequired)
        if (twd !in 1..Amounts.MAX_INPUT) fail(DomainError.CreditedAmountOutOfRange)
        if (rate == TwdConversion.rateOf(twd, draft.amount, draft.consumptionCurrency)) return
        if (twd != TwdConversion.toTwd(draft.amount, draft.consumptionCurrency, rate)) fail(DomainError.CreditedAmountMismatch)
    }

    /** A foreign account needs a rate, a TWD account takes none, and neither takes an amount in. */
    private fun checkExpenseOrIncomeCurrency(draft: TransactionDraft, account: Account) {
        if (draft.amountIn != null) fail(DomainError.AmountInNotAllowed)
        if (draft.cardId != null) return checkCardCurrency(draft)
        if (account.currency == Currency.TWD) {
            if (draft.rate != null) fail(DomainError.RecordRateNotAllowed)
        } else {
            val rate = (draft.rate ?: fail(DomainError.RecordRateRequired)).requireWithinLimit()
            TwdConversion.toTwd(draft.amount, account.currency, rate)
        }
    }

    /**
     * Two accounts of one currency: one amount, no rate; two foreign accounts of one currency with a fee above 0 need the rate
     * (at most 9,999.999999), which counts as the latest rate of both. A TWD account and a foreign account: the rate and the
     * amount in of the target currency. Two different foreign currencies: not supported.
     */
    private fun checkTransferCurrencies(draft: TransactionDraft, from: Account, to: Account) {
        if (from.currency == to.currency) {
            if (draft.fee > 0 && from.currency != Currency.TWD) (draft.rate ?: fail(DomainError.RecordRateRequired)).requireWithinLimit()
            else if (draft.rate != null) fail(DomainError.RecordRateNotAllowed)
            if (draft.amountIn != null) fail(DomainError.AmountInNotAllowed)
            return
        }
        if (from.currency != Currency.TWD && to.currency != Currency.TWD) fail(DomainError.UnsupportedTransfer)
        val rate = (draft.rate ?: fail(DomainError.RecordRateRequired)).requireWithinLimit()
        val amountIn = draft.amountIn ?: fail(DomainError.AmountInRequired)
        if (amountIn !in 1..AmountLimits.maxInput(to.currency)) fail(DomainError.AmountInOutOfRange)
        checkAmountInAgrees(draft.amount, amountIn, rate, from, to)
    }

    /**
     * The amount in is the amount out converted at the rate, or the rate is the one that the edited amount in gives
     * (TWD amount / foreign amount). Any other mix leaves the target balance, the latest rate and the TWD value
     * of the foreign account out of line with the money that left the source account.
     */
    private fun checkAmountInAgrees(amount: Long, amountIn: Long, rate: ExchangeRate, from: Account, to: Account) {
        val twdOut = from.currency == Currency.TWD
        val recalculated = if (twdOut) TwdConversion.rateOf(amount, amountIn, to.currency)
        else TwdConversion.rateOf(amountIn, amount, from.currency)
        if (rate == recalculated) return
        val converted = if (twdOut) TwdConversion.fromTwd(amount, to.currency, rate) else TwdConversion.toTwd(amount, from.currency, rate)
        if (amountIn != converted) fail(DomainError.AmountInMismatch)
    }

    private fun checkAccount(accountId: String?, allowedArchived: Set<String>) {
        if (accountId == null) fail(DomainError.AccountRequired)
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        if (account.archived && accountId !in allowedArchived) fail(DomainError.AccountArchived)
    }

    private fun checkCategory(categoryId: String?, expected: CategoryType, originalCategoryId: String?) {
        if (categoryId == null) fail(DomainError.CategoryRequired)
        val category = categories.get(categoryId) ?: fail(DomainError.CategoryNotFound)
        if (category.type != expected) fail(DomainError.CategoryTypeMismatch)
        if (!category.enabled && categoryId != originalCategoryId) fail(DomainError.CategoryDisabled)
    }

    /** The store is optional. It must exist, and it must be enabled unless the record already has it. */
    private fun checkStore(storeId: String?, originalStoreId: String?) {
        if (storeId == null) return
        val store = stores.get(storeId) ?: fail(DomainError.StoreNotFound)
        if (!store.enabled && storeId != originalStoreId) fail(DomainError.RecordStoreDisabled)
    }

    companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}

/**
 * The record that a draft makes with the reward that [outcome] decided. A save, a recurring record, and the preview of a save
 * (`recordsAffectedBySave`) all build the record here, so they cannot drift apart.
 */
internal fun TransactionDraft.toTransactionWithReward(
    outcome: CardRewardPosting.Outcome,
    id: String,
    createdOrder: Long,
    recurring: Boolean = false,
    savedAt: Long = 0,
): Transaction = toTransaction(id, createdOrder, recurring, savedAt).copy(reward = outcome.reward, rewardManual = outcome.manual)

/** The record that a draft makes: the target account only for a transfer, the category only for the other types. */
internal fun TransactionDraft.toTransaction(id: String, createdOrder: Long, recurring: Boolean = false, savedAt: Long = 0) = Transaction(
    id = id,
    type = type,
    date = date,
    amount = amount,
    accountId = requireNotNull(accountId),
    toAccountId = toAccountId.takeIf { type == TransactionType.TRANSFER },
    categoryId = categoryId.takeIf { type != TransactionType.TRANSFER },
    note = note,
    createdOrder = createdOrder,
    recurring = recurring,
    rate = rate,
    amountIn = amountIn.takeIf { type == TransactionType.TRANSFER },
    savedAt = savedAt,
    lineItems = lineItems.map { it.copy(name = it.name.trim()) },
    receiptDiscount = receiptDiscount,
    storeId = storeId.takeIf { type != TransactionType.TRANSFER },
    cardId = cardId.takeIf { type != TransactionType.TRANSFER },
    consumptionCurrency = consumptionCurrency,
    twdAmount = twdAmount.takeIf { type != TransactionType.TRANSFER && cardId != null && consumptionCurrency != Currency.TWD },
    fee = if (type == TransactionType.TRANSFER) fee else 0,
)
