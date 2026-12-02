package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a payment does to the balance of the deduct account and to the unpaid amount (信用卡.md 繳款, 帳戶管理.md
 * 帳戶類型與幣別), the minimum-balance breach of a payment save, and that a payment is in no report and no budget.
 */
class CardPaymentBalanceTest {
    private val world = CardRecordWorld()
    private val bank = world.current("活存", 10_000, minimum = 9_000)
    private val cardA = world.card(bank, "卡A")
    private val day = CalendarDate(2026, 11, 15)

    private fun pay(amount: Long, accountId: String = bank.id, date: CalendarDate = day) =
        world.payments.add(cardA.id, CardPaymentDraft(amount, date, accountId))

    private fun balanceOfBank() = world.balances.balanceOf(bank.id)

    @Test
    fun aPaymentOf2000FromTheCurrentAccountLowersItsBalanceBy2000AndTheUnpaidAmountBy2000() {
        world.addCardExpense(cardA, bank, 3_000)

        pay(2_000)

        assertEquals(8_000, balanceOfBank())
        assertEquals(1_000, world.unpaidOf(cardA))
    }

    @Test
    fun theBalanceFormulaTakesTheIncomeAndTheTransferInAddsAndTheExpenseTheTransferOutAndThePaymentSubtractsAndACardRecordIsNotInIt() {
        val cash = world.cash("現金", 2_000)
        world.transactions.add(world.accountIncome(bank, 500))
        world.transactions.add(world.accountExpense(bank, 200))
        world.transactions.add(TransactionDraft(TransactionType.TRANSFER, day, 300, bank.id, toAccountId = cash.id))
        world.transactions.add(TransactionDraft(TransactionType.TRANSFER, day, 100, cash.id, toAccountId = bank.id))
        world.addCardExpense(cardA, bank, 4_000)
        world.addCardRefund(cardA, bank, 50)
        pay(2_000)

        // 10,000 + 500 + 100 - 200 - 300 - 2,000
        assertEquals(8_100, balanceOfBank())
        assertEquals(2_200, world.balances.balanceOf(cash.id))
    }

    @Test
    fun aPaymentFromAnotherAccountLowersThatAccountAndLeavesTheBoundAccount() {
        val cash = world.cash("現金", 2_000)

        pay(700, cash.id)

        assertEquals(1_300, world.balances.balanceOf(cash.id))
        assertEquals(10_000, balanceOfBank())
        assertEquals(-700, world.unpaidOf(cardA))
    }

    @Test
    fun aPaymentWithAFutureDateLowersTheBalanceAtOnce() {
        pay(2_000, date = CalendarDate(2099, 1, 1))

        assertEquals(8_000, balanceOfBank())
    }

    @Test
    fun theTotalAssetsFallByThePayment() {
        pay(2_000)

        assertEquals(8_000, world.balances.totalAssets())
    }

    @Test
    fun anEditOfTheAmountMovesTheBalanceAndTheUnpaidAmountByTheDifference() {
        world.addCardExpense(cardA, bank, 3_000)
        val payment = pay(2_000)

        world.payments.edit(payment.id, CardPaymentDraft(500, day, bank.id))

        assertEquals(9_500, balanceOfBank())
        assertEquals(2_500, world.unpaidOf(cardA))
    }

    @Test
    fun anEditOfTheDeductAccountGivesTheOldAccountItsMoneyBackAndLowersTheNewOne() {
        val cash = world.cash("現金", 2_000)
        val payment = pay(2_000)

        world.payments.edit(payment.id, CardPaymentDraft(2_000, day, cash.id))

        assertEquals(10_000, balanceOfBank())
        assertEquals(0, world.balances.balanceOf(cash.id))
    }

    @Test
    fun aDeleteGivesTheBalanceBack() {
        val payment = pay(2_000)

        world.payments.delete(payment.id)

        assertEquals(10_000, balanceOfBank())
    }

    @Test
    fun theBalanceOfAnArchivedDeductAccountStillCountsThePayment() {
        val cash = world.cash("現金", 2_000)
        pay(700, cash.id)
        world.archiveAccount(cash)

        assertEquals(1_300, world.balances.balanceOf(cash.id))
    }

    // ---- the minimum-balance breach of a payment save ----

    private fun breachesOf(replacing: CardPayment?, accountId: String, amount: Long) =
        world.balances.minimumBalanceBreachesOfPayment(replacing, accountId, amount).map { it.account.id to it.balanceAfter }

    @Test
    fun aPaymentOf2000FromTheAccountWithTheMinimum9000IsReportedWithTheBalance8000() {
        assertEquals(listOf(bank.id to 8_000L), breachesOf(null, bank.id, 2_000))
    }

    @Test
    fun aPaymentThatLeavesTheBalanceEqualToTheMinimumIsNotAnyBreachAndOneMoreIs() {
        assertEquals(emptyList(), breachesOf(null, bank.id, 1_000))
        assertEquals(listOf(bank.id to 8_999L), breachesOf(null, bank.id, 1_001))
    }

    @Test
    fun anAccountWithoutAMinimumBalanceIsNeverReported() {
        val cash = world.cash("現金", 100)

        assertEquals(emptyList(), breachesOf(null, cash.id, 99_999))
    }

    @Test
    fun anEditThatRaisesThePaymentIsReportedWithTheBalanceAfterTheEdit() {
        val payment = pay(1_000)

        assertEquals(listOf(bank.id to 8_500L), breachesOf(payment, bank.id, 1_500))
    }

    @Test
    fun anEditThatLowersThePaymentIsNotReportedEvenWhenTheBalanceStaysBelowTheMinimum() {
        val payment = pay(3_000)
        assertEquals(7_000, balanceOfBank())

        // after the edit the balance is 7,500: still below 9,000, but it did not fall
        assertEquals(emptyList(), breachesOf(payment, bank.id, 2_500))
    }

    @Test
    fun anEditThatKeepsTheAmountIsNotReportedWhenTheBalanceIsAlreadyBelowTheMinimum() {
        val payment = pay(1_500)

        assertEquals(emptyList(), breachesOf(payment, bank.id, 1_500))
    }

    @Test
    fun anEditThatMovesThePaymentToAnotherAccountReportsTheNewAccountOnly() {
        val low = world.current("活存乙", 3_000, minimum = 2_900)
        val payment = pay(1_500)

        assertEquals(listOf(low.id to 1_500L), breachesOf(payment, low.id, 1_500))
    }

    @Test
    fun aDeleteOfAPaymentHasNoCheckBecauseTheBalanceRises() {
        val payment = pay(1_500)

        world.payments.delete(payment.id)

        assertEquals(10_000, balanceOfBank())
    }

    // ---- a payment is in no report and no budget ----

    @Test
    fun aPaymentIsNotInTheMonthTotalsTheMonthListNorTheBudgetUsedAmounts() {
        val month = YearMonth(2026, 11)
        val monthly = MonthlyService(world.transactionRepository, world.categoryRepository, world.accountRepository, InMemoryStoreRepository())
        val budgets = BudgetService(
            InMemoryBudgetRepository(),
            AccountService(world.accountRepository, world.pointsRepository, world.cardRepository),
            world.categories,
            world.transactionRepository,
        )
        world.transactions.add(world.accountExpense(bank, 300, day))
        val totalsBefore = monthly.categoryTotals(month, CategoryType.EXPENSE)
        val recordsBefore = monthly.monthData(month).records.map { it.transaction.id }
        val accountsUsedBefore = budgets.rows(month).accounts.map { it.used }
        val categoriesUsedBefore = budgets.rows(month).categories.map { it.used }

        pay(2_000)

        assertEquals(totalsBefore, monthly.categoryTotals(month, CategoryType.EXPENSE))
        assertEquals(300L, monthly.categoryTotals(month, CategoryType.EXPENSE).total)
        assertEquals(0L, monthly.categoryTotals(month, CategoryType.INCOME).total)
        assertEquals(recordsBefore, monthly.monthData(month).records.map { it.transaction.id })
        assertEquals(listOf(300L), accountsUsedBefore.filter { it != 0L })
        assertEquals(accountsUsedBefore, budgets.rows(month).accounts.map { it.used })
        assertEquals(categoriesUsedBefore, budgets.rows(month).categories.map { it.used })
    }
}
