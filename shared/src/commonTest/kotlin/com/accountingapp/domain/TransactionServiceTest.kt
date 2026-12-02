package com.accountingapp.domain

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TransactionServiceTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val service = TransactionService(InMemoryTransactionRepository(), accountRepo, categoryRepo, stores = InMemoryStoreRepository())

    private val bank = accounts.create("活存", AccountType.CURRENT, 10_000)
    private val cash = accounts.create("現金", AccountType.CASH, 2_000)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val day = CalendarDate(2026, 10, 3)

    private fun expense(amount: Long = 500, accountId: String = bank.id, categoryId: String? = food.id, note: String = "") =
        TransactionDraft(TransactionType.EXPENSE, day, amount, accountId = accountId, categoryId = categoryId, note = note)

    @Test
    fun expenseIsSavedWithAllFields() {
        val saved = service.add(expense(amount = 120, note = "午餐"))

        assertEquals(TransactionType.EXPENSE, saved.type)
        assertEquals(day, saved.date)
        assertEquals(120, saved.amount)
        assertEquals(bank.id, saved.accountId)
        assertEquals(food.id, saved.categoryId)
        assertEquals("午餐", saved.note)
        assertEquals(saved, service.get(saved.id))
    }

    @Test
    fun incomeNeedsAnIncomeCategory() {
        val income = TransactionDraft(TransactionType.INCOME, day, 50_000, accountId = bank.id, categoryId = salary.id)

        assertEquals(salary.id, service.add(income).categoryId)
        assertEquals(
            DomainError.CategoryTypeMismatch,
            assertFailsWith<DomainException> { service.add(income.copy(categoryId = food.id)) }.error,
        )
    }

    @Test
    fun transferNeedsTwoDifferentAccountsAndNoCategory() {
        val transfer = TransactionDraft(TransactionType.TRANSFER, day, 1_000, accountId = bank.id, toAccountId = cash.id)

        val saved = service.add(transfer)

        assertEquals(cash.id, saved.toAccountId)
        assertNull(saved.categoryId)
        assertEquals(DomainError.SameTransferAccounts, assertFailsWith<DomainException> { service.add(transfer.copy(toAccountId = bank.id)) }.error)
        assertEquals(DomainError.AccountRequired, assertFailsWith<DomainException> { service.add(transfer.copy(toAccountId = null)) }.error)
        assertEquals(DomainError.CategoryNotAllowed, assertFailsWith<DomainException> { service.add(transfer.copy(categoryId = food.id)) }.error)
    }

    @Test
    fun amountMustBeWholeNumberFromOneToLimit() {
        service.add(expense(amount = 1))
        service.add(expense(amount = 999_999_999))

        assertEquals(DomainError.AmountOutOfRange, assertFailsWith<DomainException> { service.add(expense(amount = 0)) }.error)
        assertEquals(DomainError.AmountOutOfRange, assertFailsWith<DomainException> { service.add(expense(amount = 1_000_000_000)) }.error)
    }

    @Test
    fun noteIsAtMostHundredCharacters() {
        service.add(expense(note = "x".repeat(100)))

        assertEquals(DomainError.NoteTooLong, assertFailsWith<DomainException> { service.add(expense(note = "x".repeat(101))) }.error)
    }

    @Test
    fun accountAndCategoryAreRequiredAndMustExist() {
        assertEquals(DomainError.CategoryRequired, assertFailsWith<DomainException> { service.add(expense(categoryId = null)) }.error)
        assertEquals(DomainError.AccountNotFound, assertFailsWith<DomainException> { service.add(expense(accountId = "missing")) }.error)
        assertEquals(DomainError.CategoryNotFound, assertFailsWith<DomainException> { service.add(expense(categoryId = "missing")) }.error)
    }

    @Test
    fun newTransactionCannotUseArchivedAccountOrDisabledCategory() {
        accounts.archive(cash.id)
        val drinks = categories.add(CategoryType.EXPENSE, "飲料")
        categories.disable(drinks.id)

        assertEquals(DomainError.AccountArchived, assertFailsWith<DomainException> { service.add(expense(accountId = cash.id)) }.error)
        assertEquals(DomainError.CategoryDisabled, assertFailsWith<DomainException> { service.add(expense(categoryId = drinks.id)) }.error)
    }

    @Test
    fun editChangesFieldsButNotType() {
        val saved = service.add(expense(amount = 500))

        val edited = service.edit(saved.id, expense(amount = 300, accountId = cash.id, note = "改"))

        assertEquals(300, edited.amount)
        assertEquals(cash.id, service.get(saved.id)?.accountId)
        assertEquals(
            DomainError.TransactionTypeChanged,
            assertFailsWith<DomainException> {
                service.edit(saved.id, TransactionDraft(TransactionType.INCOME, day, 1, accountId = bank.id, categoryId = salary.id))
            }.error,
        )
    }

    @Test
    fun editMayKeepTheArchivedAccountAndDisabledCategoryItAlreadyUses() {
        val saved = service.add(expense(amount = 500, accountId = cash.id))
        accounts.archive(cash.id)
        categories.disable(food.id)

        val edited = service.edit(saved.id, expense(amount = 600, accountId = cash.id))

        assertEquals(600, edited.amount)
        val other = categories.add(CategoryType.EXPENSE, "其他")
        categories.disable(other.id)
        assertEquals(DomainError.CategoryDisabled, assertFailsWith<DomainException> { service.edit(saved.id, expense(accountId = cash.id, categoryId = other.id)) }.error)
    }

    @Test
    fun deleteRemovesTheTransaction() {
        val saved = service.add(expense())

        service.delete(saved.id)

        assertNull(service.get(saved.id))
        assertEquals(DomainError.TransactionNotFound, assertFailsWith<DomainException> { service.delete(saved.id) }.error)
        assertEquals(DomainError.TransactionNotFound, assertFailsWith<DomainException> { service.edit(saved.id, expense()) }.error)
    }
}
