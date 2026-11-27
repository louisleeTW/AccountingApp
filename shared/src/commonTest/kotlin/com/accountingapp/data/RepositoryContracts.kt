package com.accountingapp.data

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Behavior that every [AccountRepository] implementation must have. */
abstract class AccountRepositoryContract {
    abstract fun newRepository(): AccountRepository

    private val fixedDeposit = Account(
        id = "account-1",
        name = "台銀定存",
        type = AccountType.FIXED_DEPOSIT,
        initialBalance = -1_500,
        maturityDate = CalendarDate(2027, 2, 28),
        interestRate = InterestRate.parse("1.65"),
        archived = true,
    )
    private val cash = Account(id = "account-2", name = "錢包", type = AccountType.CASH, initialBalance = 999_999_999)

    @Test
    fun missingAccountIsNull() {
        assertNull(newRepository().get("account-404"))
    }

    @Test
    fun savedAccountReadsBackWithAllFields() {
        val repository = newRepository()

        repository.save(fixedDeposit)
        repository.save(cash)

        assertEquals(fixedDeposit, repository.get("account-1"))
        assertEquals(cash, repository.get("account-2"))
        assertEquals(listOf(fixedDeposit, cash), repository.getAll())
    }

    @Test
    fun minimumBalanceIsSavedWithTheAccount() {
        val repository = newRepository()

        repository.save(cash.copy(minimumBalance = 0))
        repository.save(fixedDeposit.copy(minimumBalance = 999_999_999))

        assertEquals(0L, repository.get("account-2")!!.minimumBalance)
        assertEquals(999_999_999L, repository.get("account-1")!!.minimumBalance)
    }

    @Test
    fun minimumBalanceIsClearedWhenTheAccountIsSavedWithNull() {
        val repository = newRepository()
        repository.save(cash.copy(minimumBalance = 0))

        repository.save(cash.copy(minimumBalance = null))

        assertNull(repository.get("account-2")!!.minimumBalance)
    }

    @Test
    fun anInitialRateAboveTheLimitThatWasStoredReadsBackAsItIsWithNoError() {
        val repository = newRepository()
        // The services refuse a rate above 9,999.999999; a stored value is read as it is (decision requirement 7).
        val aboveLimit = cash.copy(
            id = "account-usd", currency = Currency.USD, initialRate = ExchangeRate.ofMicros(10_000_000_000L),
        )
        val atLimit = cash.copy(
            id = "account-jpy", currency = Currency.JPY, initialRate = ExchangeRate.ofMicros(9_999_999_999L),
        )

        repository.save(aboveLimit)
        repository.save(atLimit)

        assertEquals(10_000_000_000L, repository.get("account-usd")!!.initialRate!!.micros)
        assertEquals(aboveLimit, repository.get("account-usd"))
        assertEquals(9_999_999_999L, repository.get("account-jpy")!!.initialRate!!.micros)
        assertEquals(
            listOf(10_000_000_000L, 9_999_999_999L),
            repository.getAll().map { it.initialRate!!.micros },
        )
    }

    @Test
    fun saveWithSameIdReplacesTheAccountAndKeepsItsPlace() {
        val repository = newRepository()
        repository.save(fixedDeposit)
        repository.save(cash)
        val edited = fixedDeposit.copy(name = "台銀定存二", maturityDate = null, interestRate = null, archived = false)

        repository.save(edited)

        assertEquals(edited, repository.get("account-1"))
        assertEquals(listOf(edited, cash), repository.getAll())
    }
}

/** Behavior that every [CategoryRepository] implementation must have. */
abstract class CategoryRepositoryContract {
    abstract fun newRepository(): CategoryRepository

    private val food = Category(id = "category-1", type = CategoryType.EXPENSE, name = "餐飲", createdOrder = 1)
    private val salary = Category(id = "category-2", type = CategoryType.INCOME, name = "薪資", enabled = false, createdOrder = 2)

    @Test
    fun missingCategoryIsNull() {
        assertNull(newRepository().get("category-404"))
    }

    @Test
    fun savedCategoryReadsBackWithAllFields() {
        val repository = newRepository()

        repository.save(food)
        repository.save(salary)

        assertEquals(salary, repository.get("category-2"))
        assertEquals(listOf(food, salary), repository.getAll())
    }

    @Test
    fun saveWithSameIdReplacesTheCategory() {
        val repository = newRepository()
        repository.save(food)
        repository.save(salary)
        val renamed = food.copy(name = "外食", enabled = false)

        repository.save(renamed)

        assertEquals(listOf(renamed, salary), repository.getAll())
    }
}

/** Behavior that every [TransactionRepository] implementation must have. */
abstract class TransactionRepositoryContract {
    abstract fun newRepository(): TransactionRepository

    private val expense = Transaction(
        id = "transaction-1",
        type = TransactionType.EXPENSE,
        date = CalendarDate(2026, 10, 31),
        amount = 120,
        accountId = "account-1",
        categoryId = "category-1",
        note = "午餐 便當",
        createdOrder = 1,
    )
    private val transfer = Transaction(
        id = "transaction-2",
        type = TransactionType.TRANSFER,
        date = CalendarDate(2026, 11, 1),
        amount = 999_999_999,
        accountId = "account-1",
        toAccountId = "account-2",
        createdOrder = 2,
    )

    @Test
    fun missingTransactionIsNull() {
        assertNull(newRepository().get("transaction-404"))
    }

    @Test
    fun savedTransactionsReadBackWithAllFields() {
        val repository = newRepository()

        repository.save(expense)
        repository.save(transfer)

        assertEquals(expense, repository.get("transaction-1"))
        assertEquals(transfer, repository.get("transaction-2"))
        assertEquals(listOf(expense, transfer), repository.getAll())
    }

    @Test
    fun getAllReadsTheRecordsWithoutTheirLineItemsAndGetAllWithItemsReadsThemInTheOrderOfAdding() {
        val repository = newRepository()
        val items = listOf(LineItem("丙", 10, 1, 0), LineItem("甲", 100, 2, 5))
        val withItems = expense.copy(amount = 205, lineItems = items, receiptDiscount = 5)
        repository.save(withItems)
        repository.save(transfer)

        assertEquals(listOf(withItems.copy(lineItems = emptyList()), transfer), repository.getAll())
        assertEquals(listOf(withItems, transfer), repository.getAllWithItems())
        assertEquals(withItems, repository.get("transaction-1"))
    }

    @Test
    fun aRecordReadWithGetAllAndSavedAgainKeepsItsStoredItems() {
        val repository = newRepository()
        val items = listOf(LineItem("丙", 10, 1, 0), LineItem("甲", 100, 2, 5))
        repository.save(expense.copy(amount = 205, lineItems = items, receiptDiscount = 5))
        val withoutItems = repository.getAll().single()

        repository.save(withoutItems.copy(note = "改"))

        val after = repository.get("transaction-1")!!
        assertEquals(items, after.lineItems)
        assertEquals("改", after.note)
        assertEquals(205L, after.amount)
        assertEquals(5L, after.receiptDiscount)
        assertEquals(items, repository.getAllWithItems().single().lineItems)
    }

    @Test
    fun aRecordReadWithGetAllAndSavedAgainAsItIsKeepsTheItemsOfEveryRecord() {
        val repository = newRepository()
        val firstItems = listOf(LineItem("甲", 100, 2, 5))
        val secondItems = listOf(LineItem("乙", 7, 3, 1), LineItem("丙", 9, 1, 0))
        repository.save(expense.copy(amount = 195, lineItems = firstItems, receiptDiscount = 0))
        repository.save(expense.copy(id = "transaction-3", amount = 28, lineItems = secondItems, receiptDiscount = 1, createdOrder = 3))
        repository.save(transfer)

        repository.getAll().forEach { repository.save(it) }

        assertEquals(firstItems, repository.get("transaction-1")!!.lineItems)
        assertEquals(secondItems, repository.get("transaction-3")!!.lineItems)
        assertEquals(emptyList(), repository.get("transaction-2")!!.lineItems)
    }

    @Test
    fun aRecordReadWithItemsStillReplacesItsItemsWhenItIsSavedWithOtherItems() {
        val repository = newRepository()
        val items = listOf(LineItem("丙", 10, 1, 0), LineItem("甲", 100, 2, 5))
        repository.save(expense.copy(amount = 205, lineItems = items, receiptDiscount = 5))
        val read = repository.getAllWithItems().single()

        repository.save(read.copy(amount = 7, lineItems = listOf(LineItem("丁", 7, 1, 0)), receiptDiscount = 0))

        assertEquals(listOf(LineItem("丁", 7, 1, 0)), repository.get("transaction-1")!!.lineItems)
    }

    @Test
    fun aRecordReadWithItemsStillRemovesItsItemsWhenItIsSavedWithNoItems() {
        val repository = newRepository()
        val items = listOf(LineItem("丙", 10, 1, 0), LineItem("甲", 100, 2, 5))
        repository.save(expense.copy(amount = 205, lineItems = items, receiptDiscount = 5))
        val read = repository.getAllWithItems().single()

        repository.save(read.copy(amount = 50, lineItems = emptyList(), receiptDiscount = 0))

        assertEquals(emptyList(), repository.get("transaction-1")!!.lineItems)
        assertEquals(emptyList(), repository.getAllWithItems().single().lineItems)
    }

    @Test
    fun aRecordReadWithGetAllAndSavedAfterItWasDeletedHasNoItems() {
        val repository = newRepository()
        repository.save(expense.copy(amount = 205, lineItems = listOf(LineItem("丙", 10, 1, 0), LineItem("甲", 100, 2, 5)), receiptDiscount = 5))
        val withoutItems = repository.getAll().single()
        repository.delete("transaction-1")

        repository.save(withoutItems)

        assertEquals(emptyList(), repository.get("transaction-1")!!.lineItems)
        assertEquals(1, repository.getAll().size)
    }

    @Test
    fun theRateTheAmountInAndTheSaveTimeReadBack() {
        val repository = newRepository()
        val foreignExpense = expense.copy(rate = ExchangeRate.parse("32.15"), savedAt = 1_764_000_000_123)
        val crossCurrencyTransfer = transfer.copy(
            amount = 3_215, rate = ExchangeRate.parse("32.311558"), amountIn = 9_950, savedAt = 1_764_000_000_456,
        )

        repository.save(foreignExpense)
        repository.save(crossCurrencyTransfer)

        assertEquals(32_150_000L, repository.get("transaction-1")!!.rate!!.micros)
        assertEquals(foreignExpense, repository.get("transaction-1"))
        assertEquals(crossCurrencyTransfer, repository.get("transaction-2"))
        assertEquals(9_950L, repository.get("transaction-2")!!.amountIn)
        assertEquals(1_764_000_000_456L, repository.get("transaction-2")!!.savedAt)
    }

    @Test
    fun aRateAboveTheLimitThatWasStoredReadsBackAsItIsWithNoError() {
        val repository = newRepository()
        // The services refuse a rate above 9,999.999999; a stored value is read as it is (decision requirement 7).
        val aboveLimit = expense.copy(rate = ExchangeRate.ofMicros(10_000_000_000L), savedAt = 11)
        val atLimit = transfer.copy(amount = 3_215, rate = ExchangeRate.ofMicros(9_999_999_999L), amountIn = 9_950, savedAt = 12)

        repository.save(aboveLimit)
        repository.save(atLimit)

        assertEquals(10_000_000_000L, repository.get("transaction-1")!!.rate!!.micros)
        assertEquals(aboveLimit, repository.get("transaction-1"))
        assertEquals(9_999_999_999L, repository.get("transaction-2")!!.rate!!.micros)
        assertEquals(
            listOf(10_000_000_000L, 9_999_999_999L),
            repository.getAll().map { it.rate!!.micros },
        )
    }

    @Test
    fun savingAgainReplacesTheRateTheAmountInAndTheSaveTime() {
        val repository = newRepository()
        repository.save(transfer.copy(rate = ExchangeRate.parse("32.15"), amountIn = 100, savedAt = 5))

        repository.save(transfer.copy(rate = ExchangeRate.parse("31"), amountIn = 90, savedAt = 9))

        val read = repository.get("transaction-2")!!
        assertEquals(31_000_000L, read.rate!!.micros)
        assertEquals(90L, read.amountIn)
        assertEquals(9L, read.savedAt)
    }

    @Test
    fun saveWithSameIdReplacesTheTransaction() {
        val repository = newRepository()
        repository.save(expense)
        repository.save(transfer)
        val edited = expense.copy(amount = 80, date = CalendarDate(2026, 10, 30), note = "")

        repository.save(edited)

        assertEquals(listOf(edited, transfer), repository.getAll())
    }

    @Test
    fun deleteRemovesOnlyThatTransactionAndIgnoresMissingIds() {
        val repository = newRepository()
        repository.save(expense)
        repository.save(transfer)

        repository.delete("transaction-1")
        repository.delete("transaction-404")

        assertNull(repository.get("transaction-1"))
        assertEquals(listOf(transfer), repository.getAll())
    }
}
