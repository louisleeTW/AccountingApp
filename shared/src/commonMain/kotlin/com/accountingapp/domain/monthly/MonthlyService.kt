package com.accountingapp.domain.monthly

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.store.StoreRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/** [amount] is the sum of the TWD values of the records of the category. */
data class CategoryTotal(val category: Category, val amount: Long)

/** The per-category totals of one month for one type, and the sum of all rows. */
data class CategoryTotals(val rows: List<CategoryTotal>, val total: Long)

/**
 * One record of the month list with what its row needs. [twdValue] is the TWD value that the record itself holds
 * (its amount, or its amount times its own rate); null for a transfer, which has none. [itemCount] is 0 for a record
 * without line items and for a transfer. [toAccount] is set for a transfer only. [storeName] is the current name of
 * the store, also when the store is disabled; null when the record has no store. [card] is the card of a card record (also an
 * archived card); null for a record without a card. A card record whose card is missing fails the read with `CardNotFound`, as a payment does.
 */
data class MonthRecord(
    val transaction: Transaction,
    val category: Category?,
    val account: Account,
    val toAccount: Account?,
    val storeName: String?,
    val itemCount: Int,
    val twdValue: Long?,
    val card: Card? = null,
)

/** One payment (繳款) of the month list: [account] is the deduct account and [card] the card that was paid, each also when archived. */
data class MonthPayment(val payment: CardPayment, val card: Card, val account: Account)

/**
 * Everything of one month: both category tables, the record rows, and the payments of the month, read together. The payments are
 * in no category table.
 */
data class MonthData(
    val expense: CategoryTotals,
    val income: CategoryTotals,
    val records: List<MonthRecord>,
    val payments: List<MonthPayment> = emptyList(),
)

/**
 * A record belongs to a month when its date is from the first to the last day of that month. [cards] and [payments] give the card
 * names and the payments of the month list; the services of the app always give them, and the empty defaults are for tests of records
 * without a card.
 */
class MonthlyService(
    private val transactions: TransactionRepository,
    private val categories: CategoryRepository,
    private val accounts: AccountRepository,
    private val stores: StoreRepository,
    private val cards: CardRepository = InMemoryCardRepository(),
    private val payments: CardPaymentRepository = InMemoryCardPaymentRepository(),
) {
    /** All income, expense, and transfer records of the month: date descending, then newest added first. */
    fun transactionsIn(month: YearMonth): List<Transaction> = sorted(transactions.getAll().filter { it.date in month })

    /**
     * Sums the TWD values of the records of the month by category. A card record counts by its credited amount, a transfer counts
     * only by its fee (an expense of the category 手續費 on the transfer date), and a payment counts nowhere. Categories without
     * records are left out, and disabled categories are kept. Rows sort by amount descending, then name ascending.
     */
    fun categoryTotals(month: YearMonth, type: CategoryType): CategoryTotals {
        val inMonth = transactions.getAll().filter { it.date in month }
        val accountsById = accountsById()
        val values = twdValues(inMonth, accountsById)
        val categoriesById = categoriesById()
        return totalsOf(inMonth, values, fees(inMonth, accountsById, categoriesById), type, categoriesById)
    }

    /**
     * Both category tables and the record rows of the month. The records are read once, with their line items, and the
     * accounts, categories, cards, and stores are read once each, whatever the number of rows.
     */
    fun monthData(month: YearMonth): MonthData {
        val inMonth = transactions.getAllWithItems().filter { it.date in month }
        val accountsById = accountsById()
        val categoriesById = categoriesById()
        val values = twdValues(inMonth, accountsById)
        val fees = fees(inMonth, accountsById, categoriesById)
        val paymentsOfMonth = payments.getAll().filter { it.date in month }
        val cardsById = if (paymentsOfMonth.isNotEmpty() || inMonth.any { it.cardId != null }) cards.getAll().associateBy { it.id } else emptyMap()
        val storeNames = if (inMonth.any { it.storeId != null }) stores.getAll().associate { it.id to it.name } else emptyMap()
        val rows = sorted(inMonth).map { record ->
            MonthRecord(
                transaction = record,
                category = record.categoryId?.let(categoriesById::get),
                account = account(record.accountId, accountsById),
                toAccount = record.toAccountId?.let { account(it, accountsById) },
                storeName = record.storeId?.let(storeNames::get),
                itemCount = record.lineItems.size,
                twdValue = values[record.id],
                card = record.cardId?.let { cardsById[it] ?: fail(DomainError.CardNotFound) },
            )
        }
        return MonthData(
            expense = totalsOf(inMonth, values, fees, CategoryType.EXPENSE, categoriesById),
            income = totalsOf(inMonth, values, fees, CategoryType.INCOME, categoriesById),
            records = rows,
            payments = paymentsIn(paymentsOfMonth, cardsById, accountsById),
        )
    }

    /** The payments of the month, in no particular order: the month list sorts them with the records. */
    private fun paymentsIn(
        paymentsOfMonth: List<CardPayment>,
        cardsById: Map<String, Card>,
        accountsById: Map<String, Account>,
    ): List<MonthPayment> = paymentsOfMonth.map {
        MonthPayment(it, cardsById[it.cardId] ?: fail(DomainError.CardNotFound), account(it.accountId, accountsById))
    }

    private fun sorted(records: List<Transaction>): List<Transaction> =
        records.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdOrder })

    private fun accountsById(): Map<String, Account> = accounts.getAll().associateBy { it.id }

    private fun categoriesById(): Map<String, Category> = categories.getAll().associateBy { it.id }

    private fun account(id: String, accountsById: Map<String, Account>): Account = accountsById[id] ?: fail(DomainError.AccountNotFound)

    /**
     * The TWD value of each expense and income, by record id: the credited amount (入帳金額) of a card record, the amount for a TWD
     * account, else the exact conversion by the rate of the record.
     */
    private fun twdValues(records: List<Transaction>, accountsById: Map<String, Account>): Map<String, Long> =
        records.filter { it.type != TransactionType.TRANSFER }.associate {
            it.id to it.twdValue(account(it.accountId, accountsById).currency)
        }

    /**
     * The TWD value of the fee of each transfer with a fee, by record id (the fee itself for a source account in TWD, else the fee times
     * the rate of the transfer, rounded half up). Reading the fixed category 手續費 is part of it: a fee without that category fails.
     */
    private fun fees(inMonth: List<Transaction>, accountsById: Map<String, Account>, categoriesById: Map<String, Category>): Fees {
        val withFee = inMonth.filter { it.type == TransactionType.TRANSFER && it.fee > 0 }
        if (withFee.isEmpty()) return Fees(null, emptyMap())
        val category = FixedCategories.find(categoriesById.values, CategoryType.EXPENSE, FixedCategories.FEE)
            ?: fail(DomainError.FixedCategoryMissing)
        return Fees(category, withFee.associate { it.id to it.feeTwdValue(account(it.accountId, accountsById).currency) })
    }

    private class Fees(val category: Category?, val values: Map<String, Long>)

    private fun totalsOf(
        inMonth: List<Transaction>,
        values: Map<String, Long>,
        fees: Fees,
        type: CategoryType,
        categoriesById: Map<String, Category>,
    ): CategoryTotals {
        val recordType = if (type == CategoryType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME
        val ofRecords = inMonth
            .filter { it.type == recordType }
            .groupBy({ requireNotNull(it.categoryId) }, { values.getValue(it.id) })
        val feeCategory = fees.category?.takeIf { type == CategoryType.EXPENSE }
        val amounts = if (feeCategory == null) ofRecords else ofRecords + (feeCategory.id to (ofRecords[feeCategory.id].orEmpty() + fees.values.values))
        val rows = amounts
            .mapNotNull { (categoryId, parts) -> categoriesById[categoryId]?.let { CategoryTotal(it, TwdSum.of(parts)) } }
            .sortedWith(compareByDescending<CategoryTotal> { it.amount }.thenBy { it.category.name })
        return CategoryTotals(rows, TwdSum.of(rows.map { it.amount }))
    }
}
