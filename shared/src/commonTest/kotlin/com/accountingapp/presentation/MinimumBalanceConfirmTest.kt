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
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The minimum balance confirmation of a save (收支紀錄.md 存款下限確認): which accounts it lists, and how. */
class MinimumBalanceConfirmTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    private val model = TransactionFormModel(transactions, accounts, categories, balances)
    private val today = CalendarDate(2026, 11, 21)

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    private fun expense(accountId: String, amount: String) =
        TransactionForm(TransactionType.EXPENSE, today, amount, accountId, null, food.id, "")

    private fun income(accountId: String, amount: String) =
        TransactionForm(TransactionType.INCOME, today, amount, accountId, null, salary.id, "")

    private fun transfer(from: String, to: String, amount: String) =
        TransactionForm(TransactionType.TRANSFER, today, amount, from, to, null, "")

    private fun lines(outcome: SaveOutcome) = assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text }

    @Test
    fun anExpenseThatTakesTheBalanceBelowTheMinimumAsksFirstAndSavesNothing() {
        val bank = accounts.create("帳戶名稱", AccountType.CURRENT, 1_200, minimumBalance = 1_000)

        val outcome = model.save(expense(bank.id, "400"), editingId = null)

        assertEquals(listOf("帳戶名稱：儲存後餘額 NT$ 800，存款下限 NT$ 1,000"), lines(outcome))
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun theDialogLineHoldsTheNameTheBalanceAfterAndTheMinimumAsSeparateParts() {
        val bank = accounts.create("活存帳戶", AccountType.CURRENT, 6_000, minimumBalance = 5_000)

        val line = assertIs<SaveOutcome.ConfirmMinimum>(model.save(expense(bank.id, "1,800"), null)).lines.single()

        assertEquals("活存帳戶", line.accountName)
        assertEquals("儲存後餘額 NT$ 4,200", line.balanceText)
        assertEquals("存款下限 NT$ 5,000", line.minimumText)
    }

    @Test
    fun aNegativeBalanceAfterTheSaveIsWrittenWithTheSignBeforeNT() {
        val bank = accounts.create("活存", AccountType.CURRENT, 0, minimumBalance = 1_000)

        assertEquals(listOf("活存：儲存後餘額 -NT$ 1,200，存款下限 NT$ 1,000"), lines(model.save(expense(bank.id, "1200"), null)))
    }

    @Test
    fun aBalanceEqualToTheMinimumIsNotBelowIt() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_500, minimumBalance = 1_000)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), model.save(expense(bank.id, "500"), null))
    }

    @Test
    fun anAccountWithoutAMinimumNeverAsks() {
        val bank = accounts.create("活存", AccountType.CURRENT, 0)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), model.save(expense(bank.id, "9999"), null))
    }

    @Test
    fun aSaveThatDoesNotLowerAnyBalanceShowsNoDialogEvenWhenTheAccountIsAlreadyBelow() {
        val bank = accounts.create("活存", AccountType.CURRENT, 500, minimumBalance = 1_000)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), model.save(income(bank.id, "100"), null))
    }

    @Test
    fun loweringAnExpenseAmountRaisesTheBalanceSoItShowsNoDialogEvenWhenTheAccountStaysBelowTheMinimum() {
        val bank = accounts.create("活存", AccountType.CURRENT, 2_000, minimumBalance = 1_000)
        transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 1_500, accountId = bank.id, categoryId = food.id))
        val id = transactionRepo.getAll().single().id

        // The balance goes from 500 to 800: it rises and is still below the minimum of 1,000.
        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expense(bank.id, "1200"), id))
    }

    @Test
    fun anEditThatRaisesAnExpenseAmountListsTheAccountWithTheBalanceAfterTheChange() {
        val bank = accounts.create("活存", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 500, accountId = bank.id, categoryId = food.id))
        val id = transactionRepo.getAll().single().id

        assertEquals(listOf("活存：儲存後餘額 NT$ 800，存款下限 NT$ 1,000"), lines(model.save(expense(bank.id, "2200"), id)))
    }

    @Test
    fun anEditThatLowersAnIncomeBelowTheMinimumShowsTheDialog() {
        val bank = accounts.create("活存", AccountType.CURRENT, 0, minimumBalance = 1_000)
        transactions.add(TransactionDraft(TransactionType.INCOME, today, 3_000, accountId = bank.id, categoryId = salary.id))
        val id = transactionRepo.getAll().single().id

        assertEquals(listOf("活存：儲存後餘額 NT$ 500，存款下限 NT$ 1,000"), lines(model.save(income(bank.id, "500"), id)))
    }

    @Test
    fun aTransferThatTakesBothAccountsBelowTheirMinimumsListsTheSourceOnly() {
        val source = accounts.create("來源", AccountType.CURRENT, 1_000, minimumBalance = 900)
        val target = accounts.create("目標", AccountType.CASH, 0, minimumBalance = 5_000)

        val outcome = model.save(transfer(source.id, target.id, "500"), null)

        assertEquals(listOf("來源：儲存後餘額 NT$ 500，存款下限 NT$ 900"), lines(outcome))
    }

    @Test
    fun anEditThatMovesAnExpenseToAnotherAccountListsTheAccountThatLoses() {
        val a = accounts.create("甲", AccountType.CURRENT, 2_000, minimumBalance = 1_500)
        val b = accounts.create("乙", AccountType.CASH, 1_000, minimumBalance = 900)
        transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 300, accountId = a.id, categoryId = food.id))
        val id = transactionRepo.getAll().single().id

        val outcome = model.save(expense(b.id, "300"), id)

        assertEquals(listOf("乙：儲存後餘額 NT$ 700，存款下限 NT$ 900"), lines(outcome))
    }

    @Test
    fun aTransferEditThatRaisesTheAmountListsTheSourceWithItsNewBalance() {
        val source = accounts.create("來源", AccountType.CURRENT, 2_000, minimumBalance = 1_000)
        val target = accounts.create("目標", AccountType.CASH, 0)
        transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 500, accountId = source.id, toAccountId = target.id))
        val id = transactionRepo.getAll().single().id

        assertEquals(listOf("來源：儲存後餘額 NT$ 800，存款下限 NT$ 1,000"), lines(model.save(transfer(source.id, target.id, "1200"), id)))
    }

    @Test
    fun severalAccountsAreListedOneLineEachSortedByAccountNameAscending() {
        val second = accounts.create("B帳戶", AccountType.CURRENT, 2_000, minimumBalance = 2_100)
        val first = accounts.create("A帳戶", AccountType.CASH, 0, minimumBalance = 100)
        val third = accounts.create("C帳戶", AccountType.CASH, 1_000)
        // Stored: C sends 500 to B. The edit moves it: A sends 500 to C, so B loses the 500 it received.
        transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 500, accountId = third.id, toAccountId = second.id))
        val id = transactionRepo.getAll().single().id

        val outcome = model.save(transfer(first.id, third.id, "500"), id)

        assertEquals(
            listOf(
                "A帳戶：儲存後餘額 -NT$ 500，存款下限 NT$ 100",
                "B帳戶：儲存後餘額 NT$ 2,000，存款下限 NT$ 2,100",
            ),
            lines(outcome),
        )
    }

    @Test
    fun aFutureDatedRecordCountsInTheBalanceThatTheDialogShows() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_000, minimumBalance = 5_500)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2099, 1, 1), 5_000, accountId = bank.id, categoryId = salary.id))

        assertEquals(listOf("活存：儲存後餘額 NT$ 5,000，存款下限 NT$ 5,500"), lines(model.save(expense(bank.id, "1000"), null)))
    }

    @Test
    fun savingAnywayWritesTheRecordWithoutTheDialogAndGivesTheNormalSuccessMessage() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_200, minimumBalance = 1_000)

        val outcome = model.save(expense(bank.id, "400"), editingId = null, minimumConfirmed = true)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        assertEquals(800, balances.balanceOf(bank.id))
    }

    @Test
    fun savingAnywayAnEditGivesTheEditSuccessMessage() {
        val bank = accounts.create("活存", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 500, accountId = bank.id, categoryId = food.id))
        val id = transactionRepo.getAll().single().id

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), model.save(expense(bank.id, "2200"), id, minimumConfirmed = true))
    }

    @Test
    fun theArchivedAccountCheckComesBeforeTheDialog() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_200, minimumBalance = 1_000)
        accounts.archive(bank.id)

        val outcome = model.save(expense(bank.id, "400"), null)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
    }

    @Test
    fun theDisabledCategoryCheckComesBeforeTheDialog() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_200, minimumBalance = 1_000)
        categories.disable(food.id)

        val outcome = model.save(expense(bank.id, "400"), null)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aMissingRecordGoesBackBeforeTheDialog() {
        val bank = accounts.create("活存", AccountType.CURRENT, 1_200, minimumBalance = 1_000)

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), model.save(expense(bank.id, "400"), "nope"))
    }

    @Test
    fun deletingNeverShowsTheDialogEvenWhenTheDeleteLowersTheBalanceBelowTheMinimum() {
        val bank = accounts.create("活存", AccountType.CURRENT, 0, minimumBalance = 1_000)
        transactions.add(TransactionDraft(TransactionType.INCOME, today, 3_000, accountId = bank.id, categoryId = salary.id))
        val id = transactionRepo.getAll().single().id

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), model.delete(id))
        assertEquals(0, balances.balanceOf(bank.id))
    }

    @Test
    fun theCalculationExampleOfTheSpecStillGivesTheListedBalancesThroughTheForm() {
        val bank = accounts.create("活存帳戶", AccountType.CURRENT, 10_000)
        val cash = accounts.create("現金帳戶", AccountType.CASH, 2_000)
        fun state() = Triple(balances.balanceOf(bank.id), balances.balanceOf(cash.id), balances.totalAssets())
        assertEquals(Triple(10_000L, 2_000L, 12_000L), state())

        model.save(expense(bank.id, "500"), null)
        val expenseId = transactionRepo.getAll().single().id
        assertEquals(Triple(9_500L, 2_000L, 11_500L), state())

        model.save(transfer(bank.id, cash.id, "1000"), null)
        assertEquals(Triple(8_500L, 3_000L, 11_500L), state())

        model.save(expense(bank.id, "300"), expenseId)
        assertEquals(Triple(8_700L, 3_000L, 11_700L), state())

        model.delete(expenseId)
        assertEquals(Triple(9_000L, 3_000L, 12_000L), state())
    }
}
