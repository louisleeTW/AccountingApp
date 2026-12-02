package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransactionFormModelTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val model = TransactionFormModel(transactions, accounts, categories, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository()))
    private val today = CalendarDate(2026, 11, 14)

    private val wallet = accounts.create("錢包", AccountType.CASH, 0)
    private val bank = accounts.create("銀行", AccountType.CURRENT, 0)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    private fun expenseForm(amount: String = "100") =
        TransactionForm(TransactionType.EXPENSE, today, amount, wallet.id, null, food.id, "")

    @Test
    fun emptyFormIsExpenseDatedTodayAndCannotBeSaved() {
        val form = TransactionForm.empty(today)

        assertEquals(TransactionType.EXPENSE, form.type)
        assertEquals(today, form.date)
        assertFalse(model.validate(form).canSave)
    }

    @Test
    fun amountMessagesFollowTheSpec() {
        assertEquals("請輸入金額。", model.validate(expenseForm("")).amount)
        assertEquals("金額須為大於 0 的整數。", model.validate(expenseForm("0")).amount)
        assertEquals("金額須為大於 0 的整數。", model.validate(expenseForm("1.5")).amount)
        assertEquals("金額須為大於 0 的整數。", model.validate(expenseForm("-3")).amount)
        assertEquals("金額不可超過 999,999,999。", model.validate(expenseForm("1000000000")).amount)
        assertNull(model.validate(expenseForm("1,000")).amount)
        assertTrue(model.validate(expenseForm()).canSave)
    }

    @Test
    fun missingSelectionsAndLongNoteAreReported() {
        val form = TransactionForm(TransactionType.EXPENSE, today, "5", null, null, null, "字".repeat(101))
        val errors = model.validate(form)

        assertEquals("請選擇帳戶。", errors.account)
        assertEquals("請選擇分類。", errors.category)
        assertEquals("備註不可超過 100 字。", errors.note)

        val transfer = TransactionForm(TransactionType.TRANSFER, today, "5", null, null, null, "")
        assertEquals("請選擇轉出帳戶。", model.validate(transfer).account)
        assertEquals("請選擇轉入帳戶。", model.validate(transfer).toAccount)
    }

    @Test
    fun switchingTypeKeepsDateAmountNoteAndClearsSelections() {
        val form = expenseForm("50").copy(note = "x")

        val switched = model.switchType(form, TransactionType.INCOME)

        assertEquals(TransactionType.INCOME, switched.type)
        assertEquals("50", switched.amountText)
        assertEquals("x", switched.note)
        assertNull(switched.accountId)
        assertNull(switched.categoryId)
    }

    @Test
    fun pickingTheFromAccountClearsAnEqualToAccountAndOptionsExcludeIt() {
        val form = TransactionForm(TransactionType.TRANSFER, today, "5", wallet.id, bank.id, null, "")

        val changed = model.selectFromAccount(form, bank.id)

        assertNull(changed.toAccountId)
        assertEquals(listOf(wallet.id), model.toAccountOptions(changed).map { it.id })
    }

    @Test
    fun optionsListOnlyActiveAccountsAndEnabledCategoriesOfTheType() {
        accounts.archive(bank.id)
        categories.add(CategoryType.EXPENSE, "交通").also { categories.disable(it.id) }

        assertEquals(listOf(wallet.id), model.accountOptions().map { it.id })
        assertEquals(setOf(bank.id, wallet.id), model.accountOptions(keep = setOf(bank.id)).map { it.id }.toSet())
        assertEquals(listOf(food.id), model.categoryOptions(TransactionType.EXPENSE).map { it.id })
        assertEquals(listOf(salary.id), model.categoryOptions(TransactionType.INCOME).map { it.id })
    }

    @Test
    fun addSavesTheRecordAndReportsSuccess() {
        val outcome = model.save(expenseForm("1,200"), editingId = null)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        assertEquals(1_200, transactionRepo.getAll().single().amount)
    }

    @Test
    fun editSavesAndMissingRecordGoesBack() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expenseForm("7"), id))
        assertEquals(7, transactionRepo.get(id)!!.amount)
        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), model.save(expenseForm(), "nope"))
    }

    @Test
    fun archivedAccountAtSaveTimeClearsTheFieldAndStays() {
        accounts.archive(wallet.id)

        val outcome = model.save(expenseForm(), null)

        assertEquals(
            SaveOutcome.Stay("儲存失敗，帳戶(錢包)已封存，請重新選擇。", setOf(FormField.Account)),
            outcome,
        )
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun disabledCategoryAtSaveTimeClearsTheFieldAndStays() {
        categories.disable(food.id)

        val outcome = model.save(expenseForm(), null)

        assertEquals(
            SaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(FormField.Category)),
            outcome,
        )
    }

    @Test
    fun editKeepsAnArchivedAccountThatTheRecordAlreadyUses() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id
        accounts.archive(wallet.id)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expenseForm("9"), id))
    }

    @Test
    fun editKeepsADisabledCategoryThatTheRecordAlreadyUses() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id
        categories.disable(food.id)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expenseForm("9"), id))
        assertEquals(9, transactionRepo.get(id)!!.amount)
        assertEquals(food.id, transactionRepo.get(id)!!.categoryId)
    }

    @Test
    fun editKeepsTheArchivedAccountAndDisabledCategoryTogether() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id
        accounts.archive(wallet.id)
        categories.disable(food.id)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expenseForm("9").copy(note = "新"), id))
        val stored = transactionRepo.get(id)!!
        assertEquals(9, stored.amount)
        assertEquals("新", stored.note)
        assertEquals(wallet.id, stored.accountId)
        assertEquals(food.id, stored.categoryId)
    }

    @Test
    fun editStillRefusesADisabledCategoryThatTheRecordDidNotUse() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id
        val traffic = categories.add(CategoryType.EXPENSE, "交通").also { categories.disable(it.id) }

        val outcome = model.save(expenseForm("9").copy(categoryId = traffic.id), id)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertEquals(100, transactionRepo.get(id)!!.amount)
    }

    @Test
    fun editStillRefusesAnArchivedAccountThatTheRecordDidNotUse() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id
        accounts.archive(bank.id)

        val outcome = model.save(expenseForm("9").copy(accountId = bank.id), id)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(銀行)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        assertEquals(100, transactionRepo.get(id)!!.amount)
        assertEquals(wallet.id, transactionRepo.get(id)!!.accountId)
    }

    @Test
    fun editOfATransferKeepsBothArchivedAccounts() {
        val transferForm = TransactionForm(TransactionType.TRANSFER, today, "5", wallet.id, bank.id, null, "")
        model.save(transferForm, null)
        val id = transactionRepo.getAll().single().id
        accounts.archive(wallet.id)
        accounts.archive(bank.id)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(transferForm.copy(amountText = "8"), id))
        assertEquals(8, transactionRepo.get(id)!!.amount)
        assertEquals(wallet.id, transactionRepo.get(id)!!.accountId)
        assertEquals(bank.id, transactionRepo.get(id)!!.toAccountId)
    }

    @Test
    fun deleteReportsSuccessThenMissing() {
        model.save(expenseForm(), null)
        val id = transactionRepo.getAll().single().id

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), model.delete(id))
        assertEquals(DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。"), model.delete(id))
    }

    @Test
    fun loadBuildsTheEditFormFromTheRecord() {
        model.save(expenseForm("1200"), null)
        val id = transactionRepo.getAll().single().id

        val form = assertIs<TransactionForm>(model.load(id))

        assertEquals("1200", form.amountText)
        assertEquals(wallet.id, form.accountId)
        assertNull(model.load("nope"))
    }
}
