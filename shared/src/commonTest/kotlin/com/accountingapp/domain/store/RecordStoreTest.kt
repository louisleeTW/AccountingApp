package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The store of a record (the rules of `TransactionService`) and the past items of a store (`PastItems`). */
class RecordStoreTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val storeRepo = InMemoryStoreRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)

    /** A clock that never moves: the service alone makes each save later than the one before. */
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo)
    private val stores = StoreService(storeRepo, transactionRepo)

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 100_000)
    private val cash: Account = accounts.create("現金帳戶", AccountType.CASH, 100_000)
    private val usdAccount: Account = accounts.create(
        "美元帳戶", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )
    private val shop: Store = stores.add(StoreDraft("全聯"))
    private val other: Store = stores.add(StoreDraft("好市多"))

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error

    private fun expense(storeId: String?, note: String = "") = TransactionDraft(
        TransactionType.EXPENSE, CalendarDate(2026, 11, 21), 100, checking.id, categoryId = food.id, note = note, storeId = storeId,
    )

    // ---- the store of a record ----

    @Test
    fun anExpenseAndAnIncomeKeepTheirStore() {
        val expense = transactions.add(expense(shop.id))
        val income = transactions.add(
            TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 21), 500, checking.id, categoryId = salary.id, storeId = other.id),
        )

        assertEquals(shop.id, transactions.get(expense.id)!!.storeId)
        assertEquals(other.id, transactions.get(income.id)!!.storeId)
    }

    @Test
    fun aRecordWithoutAStoreHasNone() {
        assertNull(transactions.add(expense(null)).storeId)
    }

    @Test
    fun aNewRecordCannotTakeADisabledStore() {
        stores.disable(shop.id)

        assertEquals(DomainError.RecordStoreDisabled, errorOf { transactions.add(expense(shop.id)) })
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aRecordCannotTakeAStoreThatDoesNotExist() {
        assertEquals(DomainError.StoreNotFound, errorOf { transactions.add(expense("store-404")) })
    }

    @Test
    fun aTransferHasNoStore() {
        val transfer = TransactionDraft(
            TransactionType.TRANSFER, CalendarDate(2026, 11, 21), 100, checking.id, toAccountId = cash.id, storeId = shop.id,
        )

        assertEquals(DomainError.StoreNotAllowed, errorOf { transactions.add(transfer) })
    }

    @Test
    fun anEditKeepsTheStoreThatTheRecordAlreadyHasEvenWhenItIsDisabled() {
        val saved = transactions.add(expense(shop.id))
        stores.disable(shop.id)

        transactions.edit(saved.id, expense(shop.id, note = "改備註"))

        val edited = transactions.get(saved.id)!!
        assertEquals(shop.id, edited.storeId)
        assertEquals("改備註", edited.note)
    }

    @Test
    fun anEditCannotChangeToAnotherStoreThatIsDisabled() {
        val saved = transactions.add(expense(shop.id))
        stores.disable(other.id)

        assertEquals(DomainError.RecordStoreDisabled, errorOf { transactions.edit(saved.id, expense(other.id)) })
        assertEquals(shop.id, transactions.get(saved.id)!!.storeId)
    }

    @Test
    fun anEditCanChangeTheStoreOrClearIt() {
        val saved = transactions.add(expense(shop.id))

        transactions.edit(saved.id, expense(other.id))
        assertEquals(other.id, transactions.get(saved.id)!!.storeId)

        transactions.edit(saved.id, expense(null))
        assertNull(transactions.get(saved.id)!!.storeId)
    }

    @Test
    fun theLineItemsStayWhenTheStoreIsCleared() {
        val items = listOf(LineItem("牛奶", 92, 1, 0))
        val saved = transactions.add(expense(shop.id).copy(amount = 92, lineItems = items))

        transactions.edit(saved.id, expense(null).copy(amount = 92, lineItems = items))

        assertEquals(items, transactions.get(saved.id)!!.lineItems)
        assertNull(transactions.get(saved.id)!!.storeId)
    }

    @Test
    fun theCheckOfADraftAllowsTheDisabledStoreThatIsKept() {
        stores.disable(shop.id)

        assertEquals(DomainError.RecordStoreDisabled, errorOf { transactions.check(expense(shop.id)) })
        transactions.check(expense(shop.id), keepStoreId = shop.id)
    }

    // ---- 從過去品項帶入 : the list of a store (收支紀錄.md 計算範例) ----

    private val day10 = CalendarDate(2026, 11, 10)
    private val day15 = CalendarDate(2026, 11, 15)
    private val day18 = CalendarDate(2026, 11, 18)
    private val day20 = CalendarDate(2026, 11, 20)

    private fun record(
        account: Account,
        date: CalendarDate,
        vararg items: Pair<String, Long>,
        store: Store? = shop,
    ): Transaction {
        val lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) }
        val rate = ExchangeRate.parse("32").takeIf { account.currency.isForeign }
        return transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, requireNotNull(LineItems.amountOf(lineItems, 0)), account.id,
                categoryId = food.id, rate = rate, lineItems = lineItems, storeId = store?.id,
            ),
        )
    }

    private fun editPrice(record: Transaction, name: String, price: Long) {
        val items = record.lineItems.map { if (it.name == name) it.copy(unitPrice = price) else it }
        transactions.edit(
            record.id,
            TransactionDraft(
                TransactionType.EXPENSE, record.date, requireNotNull(LineItems.amountOf(items, 0)), record.accountId,
                categoryId = food.id, lineItems = items, storeId = record.storeId,
            ),
        )
    }

    private fun pastItems(currency: Currency = Currency.TWD, store: Store = shop) = transactions.pastItems(store.id, currency)

    /** Records A to E of the table, saved in this order. */
    private fun theExampleRecords(): Map<String, Transaction> = mapOf(
        "A" to record(checking, day10, "牛奶" to 85, "coke" to 30, "雞蛋" to 60),
        "B" to record(cash, day15, "Coke" to 35),
        "C" to record(cash, day18, "牛奶" to 90),
        "D" to record(checking, day18, "牛奶" to 92),
        "E" to record(usdAccount, day20, "牛奶" to 300),
    )

    @Test
    fun theExampleListsMilkCokeAndEggsInThisOrderWithTheirLatestPrice() {
        theExampleRecords()

        val list = pastItems()

        assertEquals(listOf("牛奶", "Coke", "雞蛋"), list.map { it.name })
        assertEquals(listOf(92L, 35L, 60L), list.map { it.unitPrice })
        assertEquals(listOf(day18, day15, day10), list.map { it.lastDate })
    }

    @Test
    fun theLineItemsComeFromARepositoryReadThatGivesTheItemsAndNotFromTheReadWithoutThem() {
        theExampleRecords()

        // The plain read of every record has no items: the list needs the read with the items.
        assertTrue(transactionRepo.getAll().all { it.lineItems.isEmpty() })
        assertEquals(3, pastItems().size)
    }

    @Test
    fun aRecordInAnotherCurrencyNeverCountsAndItsOwnCurrencyListsOnlyIt() {
        theExampleRecords()

        val usd = pastItems(Currency.USD)

        assertEquals(listOf("牛奶"), usd.map { it.name })
        assertEquals(listOf(300L), usd.map { it.unitPrice })
        assertEquals(listOf(92L), pastItems(Currency.TWD).filter { it.name == "牛奶" }.map { it.unitPrice })
    }

    @Test
    fun aLaterPriceOfTheLatestRecordShowsAfterItIsEdited() {
        val records = theExampleRecords()

        editPrice(transactions.get(records.getValue("D").id)!!, "牛奶", 95)

        assertEquals(95L, pastItems().first { it.name == "牛奶" }.unitPrice)
    }

    @Test
    fun anEditThatMakesTheSaveTimeOfAnEarlierRecordTheLatestOnTheSameDayShowsItsPrice() {
        val records = theExampleRecords()
        editPrice(transactions.get(records.getValue("D").id)!!, "牛奶", 95)

        editPrice(transactions.get(records.getValue("C").id)!!, "牛奶", 91)

        assertEquals(91L, pastItems().first { it.name == "牛奶" }.unitPrice)
    }

    @Test
    fun aRecordOfAFutureDateCounts() {
        theExampleRecords()
        record(checking, CalendarDate(2099, 1, 1), "牛奶" to 99)

        val milk = pastItems().first { it.name == "牛奶" }

        assertEquals(99L, milk.unitPrice)
        assertEquals(CalendarDate(2099, 1, 1), milk.lastDate)
    }

    @Test
    fun namesAreComparedWithoutSpacesAroundThemAndWithoutCaseAndTheLatestNameShows() {
        record(checking, day10, " 牛奶 " to 80, "COKE" to 30)
        record(checking, day15, "牛奶" to 85, "  coke " to 35)

        val list = pastItems()

        assertEquals(listOf("coke", "牛奶"), list.map { it.name })
        assertEquals(listOf(35L, 85L), list.map { it.unitPrice })
    }

    @Test
    fun theLaterItemOfTheSameNameInOneRecordWins() {
        record(checking, day10, "牛奶" to 80, "雞蛋" to 60, "牛奶" to 85)

        assertEquals(85L, pastItems().first { it.name == "牛奶" }.unitPrice)
    }

    @Test
    fun theListIsByLatestDateDescendingThenByNameAscending() {
        record(checking, day10, "banana" to 10, "Apple" to 10, "cherry" to 10)
        record(checking, day15, "zebra" to 10, "蘋果" to 10)

        assertEquals(listOf("zebra", "蘋果", "Apple", "banana", "cherry"), pastItems().map { it.name })
    }

    @Test
    fun theRecordsOfAnotherStoreAndOfNoStoreDoNotCount() {
        record(checking, day10, "牛奶" to 80)
        record(checking, day15, "雞蛋" to 60, store = other)
        record(checking, day18, "吐司" to 40, store = null)

        assertEquals(listOf("牛奶"), pastItems().map { it.name })
        assertEquals(listOf("雞蛋"), pastItems(store = other).map { it.name })
    }

    @Test
    fun aRecordWithoutLineItemsAddsNothingAndAStoreWithoutRecordsHasNoItems() {
        transactions.add(expense(shop.id))

        assertTrue(pastItems().isEmpty())
        assertTrue(pastItems(store = other).isEmpty())
    }

    @Test
    fun aDisabledStoreStillGivesItsPastItems() {
        record(checking, day10, "牛奶" to 80)
        stores.disable(shop.id)

        assertEquals(listOf("牛奶"), pastItems().map { it.name })
    }

    @Test
    fun twoRecordsWithTheSameDateAndSaveTimeTakeTheLaterCreatedOne() {
        val earlier = stored("transaction-1", createdOrder = 1, items = listOf(LineItem("牛奶", 80, 1, 0)))
        val later = stored("transaction-2", createdOrder = 2, items = listOf(LineItem("牛奶", 90, 1, 0)))

        assertEquals(90L, PastItems.of(listOf(earlier, later), shop.id) { true }.single().unitPrice)
        assertEquals(90L, PastItems.of(listOf(later, earlier), shop.id) { true }.single().unitPrice)
    }

    @Test
    fun namesOfStoredItemsThatStillHaveSpacesAroundThemAreMatchedAndShownWithoutThem() {
        val padded = stored("transaction-1", createdOrder = 1, items = listOf(LineItem("  Coke  ", 30, 1, 0)))
        val plain = stored("transaction-2", createdOrder = 2, items = listOf(LineItem("coke", 35, 1, 0)))

        val list = PastItems.of(listOf(padded, plain), shop.id) { true }

        assertEquals(listOf("coke"), list.map { it.name })
        assertEquals(35L, list.single().unitPrice)
        assertEquals("Coke", PastItems.of(listOf(padded), shop.id) { true }.single().name)
    }

    private fun stored(id: String, createdOrder: Long, items: List<LineItem>) = Transaction(
        id = id, type = TransactionType.EXPENSE, date = day10, amount = 100, accountId = checking.id, categoryId = food.id,
        createdOrder = createdOrder, savedAt = 0, storeId = shop.id, lineItems = items,
    )
}
