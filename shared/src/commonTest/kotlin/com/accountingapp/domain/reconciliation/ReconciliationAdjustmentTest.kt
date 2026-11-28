package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 每月對帳.md 調整紀錄: the table of the adjustment record of an account and of a card, and the rules under it. */
class ReconciliationAdjustmentTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)

    // ---- 帳戶: 類型, 分類, 金額, 日期, 帳戶, 匯率, 回饋, 備註、商店、明細項目 ----

    @Test
    fun aPositiveDifferenceOfAnAccountGivesAnIncomeInTheIncomeCategoryAdjustment() {
        world.saveActual(bank, october, 10_300)

        val created = world.adjust(world.target(bank), october, 300)

        assertEquals(TransactionType.INCOME, created.type)
        assertEquals(world.adjustmentCategory(CategoryType.INCOME).id, created.categoryId)
        assertEquals(300L, created.amount)
    }

    @Test
    fun aNegativeDifferenceOfAnAccountGivesAnExpenseInTheExpenseCategoryAdjustmentWithTheAbsoluteAmount() {
        world.saveActual(bank, october, 9_700)

        val created = world.adjust(world.target(bank), october, -300)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, created.categoryId)
        assertEquals(300L, created.amount)
    }

    @Test
    fun theCategoryOfTheAdjustmentIsTheFixedCategoryNamedAdjustment() {
        world.saveActual(bank, october, 9_700)

        val created = world.adjust(world.target(bank), october, -300)

        val category = world.categoryRepo.get(created.categoryId!!)!!
        assertEquals("對帳調整", category.name)
        assertTrue(category.fixed)
    }

    @Test
    fun theDateOfTheAdjustmentOfAnAccountIsTheLastDayOfTheMonthIncludingFebruary() {
        world.today = day(2028, 3, 5)
        world.saveActual(bank, october, 9_700)
        assertEquals(day(2026, 10, 31), world.adjust(world.target(bank), october, -300).date)

        world.saveActual(bank, month(2028, 2), 9_000)
        assertEquals(day(2028, 2, 29), world.adjust(world.target(bank), month(2028, 2), -700).date)
    }

    @Test
    fun theAdjustmentOfAnAccountIsOnThatAccountWithNoRateNoNoteNoStoreNoItemsAndNoReward() {
        val other = world.cash("現金", 0)
        world.saveActual(bank, october, 9_700)

        val created = world.adjust(world.target(bank), october, -300)

        assertEquals(bank.id, created.accountId)
        assertNull(created.rate)
        assertEquals("", created.note)
        assertNull(created.storeId)
        assertEquals(emptyList(), created.lineItems)
        assertEquals(0L, created.receiptDiscount)
        assertEquals(0L, created.reward)
        assertNull(created.cardId)
        assertEquals(false, created.recurring)
        assertEquals(0L, world.balances.balanceOf(other.id))
    }

    @Test
    fun theAdjustmentIsStoredAsAGeneralRecordThatTheBalanceOfTheAccountCounts() {
        world.saveActual(bank, october, 9_700)

        world.adjust(world.target(bank), october, -300)

        assertEquals(9_700L, world.balances.balanceOf(bank.id))
        assertEquals(1, world.adjustmentRecords().size)
        assertEquals(world.adjustmentRecords().single(), world.transactions.get(world.adjustmentRecords().single().id))
    }

    @Test
    fun aForeignAccountGetsAnAdjustmentInItsOwnCurrencyWithTheLatestRateOfTheAccount() {
        val dollars = world.usd("美元", balance = 50_000, rate = "31.5")
        world.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, day(2026, 10, 3), 2_000, dollars.id, categoryId = world.salary.id, rate = ExchangeRate.parse("32.25"),
            ),
        )
        world.saveActual(dollars, october, 52_400)

        val created = world.adjust(world.target(dollars), october, 400)

        assertEquals(TransactionType.INCOME, created.type)
        assertEquals(400L, created.amount)
        assertEquals(ExchangeRate.parse("32.25"), created.rate)
        assertEquals(dollars.id, created.accountId)
        assertEquals(day(2026, 10, 31), created.date)
    }

    @Test
    fun aForeignAccountWithNoRecordRateGetsTheInitialRateOfTheAccount() {
        val dollars = world.usd("美元", balance = 50_000, rate = "31.5")
        world.saveActual(dollars, october, 49_000)

        val created = world.adjust(world.target(dollars), october, -1_000)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(ExchangeRate.parse("31.5"), created.rate)
        assertEquals(Currency.USD, world.accountRepo.get(created.accountId)!!.currency)
        assertEquals(0L, world.rowOf(dollars, october).difference)
    }

    @Test
    fun anAdjustmentOfATwdAccountHasNoRate() {
        world.saveActual(bank, october, 9_000)

        assertNull(world.adjust(world.target(bank), october, -1_000).rate)
    }

    // ---- 信用卡 ----

    @Test
    fun aPositiveDifferenceOfACardGivesACardExpenseOnTheBoundAccountInTwdWithNoRate() {
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 1_250)

        val created = world.adjust(world.target(card), october, 250)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(card.id, created.cardId)
        assertEquals(bank.id, created.accountId)
        assertEquals(250L, created.amount)
        assertEquals(Currency.TWD, created.consumptionCurrency)
        assertNull(created.rate)
        assertNull(created.twdAmount)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, created.categoryId)
    }

    @Test
    fun theAdjustmentOfACardHasNoNoteNoStoreNoItemsNoReceiptDiscountAndNoRecurringFlag() {
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 1_250)

        val created = world.adjust(world.target(card), october, 250)

        assertEquals("", created.note)
        assertNull(created.storeId)
        assertEquals(emptyList(), created.lineItems)
        assertEquals(0L, created.receiptDiscount)
        assertEquals(false, created.recurring)
        val stored = world.transactionRepo.getAllWithItems().single { it.id == created.id }
        assertEquals("", stored.note)
        assertNull(stored.storeId)
        assertEquals(emptyList(), stored.lineItems)
    }

    @Test
    fun theRefundAdjustmentOfACardHasNoNoteNoStoreAndNoItemsEither() {
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 700)

        val created = world.adjust(world.target(card), october, -300)

        assertEquals("", created.note)
        assertNull(created.storeId)
        assertEquals(emptyList(), created.lineItems)
        assertEquals(0L, created.reward)
    }

    @Test
    fun aNegativeDifferenceOfACardGivesACardRefundInTheIncomeCategoryAdjustment() {
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 700)

        val created = world.adjust(world.target(card), october, -300)

        assertEquals(TransactionType.INCOME, created.type)
        assertEquals(card.id, created.cardId)
        assertEquals(300L, created.amount)
        assertEquals(world.adjustmentCategory(CategoryType.INCOME).id, created.categoryId)
    }

    @Test
    fun theDateOfTheAdjustmentOfACardIsTheStatementDateOrTheLastDayWithoutAClosingDay() {
        val withDay = world.card(bank, "卡A", closingDay = 15)
        val withoutDay = world.card(bank, "卡B", closingDay = null)
        val day31 = world.card(bank, "卡C", closingDay = 31)
        world.saveActual(withDay, october, 100)
        world.saveActual(withoutDay, october, 100)
        world.saveActual(day31, month(2026, 11), 100)

        assertEquals(day(2026, 10, 15), world.adjust(world.target(withDay), october, 100).date)
        assertEquals(day(2026, 10, 31), world.adjust(world.target(withoutDay), october, 100).date)
        assertEquals(day(2026, 11, 30), world.adjust(world.target(day31), month(2026, 11), 100).date)
    }

    @Test
    fun theAdjustmentOfACardWithARewardRateHasNoRewardAndPostsNoRewardRecord() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        world.saveActual(card, october, 10_000)

        val created = world.adjust(world.target(card), october, 10_000)

        assertEquals(0L, created.reward)
        assertEquals(0L, world.balances.balanceOf(rewardAccount.id))
        assertEquals(1, world.transactionRepo.getAll().size)
    }

    @Test
    fun theAdjustmentOfACardChangesNoBalanceOfTheBoundAccountAndNotItsStatus() {
        val card = world.card(bank, "卡A", closingDay = null)
        world.reconcile(bank, october)
        world.saveActual(card, october, 500)

        world.adjust(world.target(card), october, 500)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
        assertEquals(10_000L, world.balances.balanceOf(bank.id))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, october))
    }

    @Test
    fun theAdjustmentOfACardOnTheStatementDateIsCountedInItsBookAmount() {
        val card = world.card(bank, "卡A", closingDay = 15)
        world.cardExpense(card, 1_000, day(2026, 10, 12))
        world.saveActual(card, october, 900)

        world.adjust(world.target(card), october, -100)

        assertEquals(900L, world.rowOf(card, october).bookAmount)
        assertEquals(0L, world.rowOf(card, october).difference)
    }

    // ---- the result of the adjustment ----

    @Test
    fun afterTheAdjustmentTheMonthIsReconciledWithTodaysDateAndTheActualAmountStays() {
        world.today = day(2026, 11, 20)
        world.saveActual(bank, october, 9_000)

        world.adjust(world.target(bank), october, -1_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 20), row.reconcileDate)
        assertEquals(9_000L, row.actualAmount)
        assertEquals(0L, row.difference)
    }

    @Test
    fun anAdjustmentDoesNotShowTheMinimumBalanceCheckSoAnAccountBelowItsMinimumIsAdjustedAsWell() {
        val limited = world.accounts.create("活存二", AccountType.CURRENT, 1_000, minimumBalance = 900)
        world.saveActual(limited, october, 100)

        world.adjust(world.target(limited), october, -900)

        assertEquals(100L, world.balances.balanceOf(limited.id))
    }

    @Test
    fun aSecondCallWithTheDifferenceOfTheDialogIsRefusedBecauseTheDifferenceIsGoneAndAddsNoRecord() {
        world.saveActual(bank, october, 9_000)
        world.adjust(world.target(bank), october, -1_000)

        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, -1_000) })
        assertEquals(1, world.adjustmentRecords().size)
    }

    @Test
    fun anAdjustmentRecordCanBeEditedAndDeletedLikeAnyOtherRecordAndEachReturnsTheMonthToNotReconciled() {
        world.saveActual(bank, october, 9_000)
        val created = world.adjust(world.target(bank), october, -1_000)

        world.transactions.edit(created.id, world.draftOf(created).copy(amount = 1_200))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(1_200L, world.transactions.get(created.id)!!.amount)

        world.saveActual(bank, october, world.rowOf(bank, october).bookAmount)
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
        world.transactions.delete(created.id)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(emptyList(), world.adjustmentRecords())
    }

    // ---- 差額大於 999,999,999 ----

    @Test
    fun aDifferenceOf999999999CanBeAdjustedAndOneMoreCannot() {
        val wide = world.accounts.create("零", AccountType.CASH, 0)
        val negative = world.accounts.create("負", AccountType.CASH, -1)
        world.saveActual(wide, october, 999_999_999)
        world.saveActual(negative, october, 999_999_999)

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(negative), october, 1_000_000_000) })
        assertEquals(emptyList(), world.adjustmentRecords())
        val created = world.adjust(world.target(wide), october, 999_999_999)
        assertEquals(999_999_999L, created.amount)
        assertEquals(0L, world.rowOf(wide, october).difference)
    }

    @Test
    fun aNegativeDifferenceBeyondTheLimitCannotBeAdjusted() {
        val wide = world.accounts.create("零", AccountType.CASH, 999_999_999)
        world.expense(wide, 1, day(2026, 10, 2))
        world.saveActual(wide, october, -999_999_999)

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(wide), october, -1_999_999_997) })
    }

    @Test
    fun theLimitOfADecimalCurrencyIs999999999WholeUnitsSoOneCentMoreCannotBeAdjusted() {
        val atLimit = world.usd("美元A", balance = 99)
        val overLimit = world.usd("美元B", balance = 98)
        world.saveActual(atLimit, october, 99_999_999_999)
        world.saveActual(overLimit, october, 99_999_999_999)

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(overLimit), october, 99_999_999_901) })
        val created = world.adjust(world.target(atLimit), october, 99_999_999_900)
        assertEquals(99_999_999_900L, created.amount)
    }

    @Test
    fun theRowTellsThatTheDifferenceIsTooLargeToAdjust() {
        val negative = world.accounts.create("負", AccountType.CASH, -1)
        val ok = world.accounts.create("零", AccountType.CASH, 0)
        world.saveActual(negative, october, 999_999_999)
        world.saveActual(ok, october, 999_999_999)

        assertEquals(true, world.rowOf(negative, october).differenceTooLargeToAdjust)
        assertEquals(false, world.rowOf(ok, october).differenceTooLargeToAdjust)
        assertEquals(false, world.rowOf(bank, october).differenceTooLargeToAdjust)
    }

    // ---- the checks and their order ----

    @Test
    fun anAdjustmentWithADifferenceOfZeroIsRefusedBecauseThereIsNothingToAdjust() {
        world.saveActual(bank, october, 10_000)

        assertEquals(DomainError.ReconciliationNoDifference, errorOf { world.adjust(world.target(bank), october, 0) })
    }

    @Test
    fun anAdjustmentWhoseDifferenceIsNotTheOneOfTheDialogIsRefusedAndCreatesNothing() {
        world.saveActual(bank, october, 9_000)
        world.income(bank, 100, day(2026, 10, 4))

        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, -1_000) })
        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, 1_000) })
        assertEquals(1, world.transactionRepo.getAll().size)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun anAdjustmentWhenTheDifferenceBecameZeroAfterTheDialogIsRefusedAsChanged() {
        world.saveActual(bank, october, 9_000)
        world.expense(bank, 1_000, day(2026, 10, 4))

        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, -1_000) })
    }

    @Test
    fun anAdjustmentOfAMonthWithNoActualAmountIsRefusedAsChanged() {
        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, -1_000) })
    }

    @Test
    fun anAdjustmentOfAReconciledMonthIsRefused() {
        world.saveActual(bank, october, 10_000)
        world.income(bank, 100, day(2026, 11, 3))
        world.income(bank, 700, day(2026, 9, 3))

        // The difference is -700 now, because the record of September counts in October; the month is still reconciled.
        assertEquals(-700L, world.rowOf(bank, october).difference)
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
        assertEquals(DomainError.ReconciliationAlreadyReconciled, errorOf { world.adjust(world.target(bank), october, -700) })
    }

    @Test
    fun theChangedDifferenceIsCheckedBeforeTheStatus() {
        world.saveActual(bank, october, 10_000)
        world.income(bank, 700, day(2026, 9, 3))

        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { world.adjust(world.target(bank), october, -500) })
    }

    @Test
    fun theNothingToAdjustCheckComesBeforeTheChangedDifferenceCheck() {
        assertEquals(DomainError.ReconciliationNoDifference, errorOf { world.adjust(world.target(bank), october, 0) })
    }

    @Test
    fun theStatusIsCheckedBeforeTheLimit() {
        val wide = world.cash("零", 0)
        world.saveActual(wide, month(2026, 9), 0)
        world.income(wide, 999_999_999, day(2026, 8, 3))
        world.income(wide, 1, day(2026, 8, 4))
        // The month September stays reconciled, and the records of August make its difference -1,000,000,000.
        assertEquals(-1_000_000_000L, world.rowOf(wide, month(2026, 9)).difference)

        assertEquals(DomainError.ReconciliationAlreadyReconciled, errorOf { world.adjust(world.target(wide), month(2026, 9), -1_000_000_000) })
    }

    @Test
    fun aMissingFixedCategoryFailsTheAdjustmentAndLeavesTheMonthNotReconciledWithNoRecord() {
        val bare = ReconciliationWorld(withFixedCategories = false)
        val account = bare.current("活存", 10_000)
        bare.saveActual(account, october, 9_000)

        assertEquals(DomainError.FixedCategoryMissing, errorOf { bare.adjust(bare.target(account), october, -1_000) })

        assertEquals(ReconciliationStatus.UNRECONCILED, bare.status(account, october))
        assertEquals(emptyList(), bare.transactionRepo.getAll())
        assertEquals(9_000L, bare.rowOf(account, october).actualAmount)
    }

    // ---- 同時成功或同時不發生 ----

    @Test
    fun aFailedWriteOfTheStatusLeavesNoRecordAndKeepsTheMonthNotReconciledWithItsActualAmount() {
        world.saveActual(bank, october, 9_000)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.adjust(world.target(bank), october, -1_000) }

        world.entryRepo.failOnSave = false
        assertEquals(emptyList(), world.adjustmentRecords())
        assertEquals(emptyList(), world.transactionRepo.getAll())
        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(9_000L, row.actualAmount)
        assertEquals(-1_000L, row.difference)
        assertEquals(10_000L, world.balances.balanceOf(bank.id))
    }

    @Test
    fun aFailedWriteOfTheAdjustmentOfACardLeavesNoRecordAndNoStatus() {
        val card = world.card(bank, "卡A", closingDay = null)
        world.saveActual(card, october, 500)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.adjust(world.target(card), october, 500) }

        world.entryRepo.failOnSave = false
        assertEquals(emptyList(), world.transactionRepo.getAll())
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
    }

    @Test
    fun theAdjustmentSucceedsOnTheNextTryAfterAFailedWrite() {
        world.saveActual(bank, october, 9_000)
        world.entryRepo.failOnSave = true
        assertFailsWith<IllegalStateException> { world.adjust(world.target(bank), october, -1_000) }
        world.entryRepo.failOnSave = false

        world.adjust(world.target(bank), october, -1_000)

        assertEquals(1, world.adjustmentRecords().size)
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }

    @Test
    fun aFailedSaveOfTheActualAmountKeepsTheStoredActualAmountAndTheStatus() {
        world.saveActual(bank, october, 9_000)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.saveActual(bank, october, 10_000) }

        world.entryRepo.failOnSave = false
        assertEquals(9_000L, world.rowOf(bank, october).actualAmount)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun aFailedCancelKeepsTheMonthReconciled() {
        world.saveActual(bank, october, 10_000)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.cancel(world.target(bank), october) }

        world.entryRepo.failOnSave = false
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }

    @Test
    fun aRecordThatTheUserAddsByHandInTheCategoryAdjustmentIsAnOrdinaryRecordThatReturnsAReconciledMonthToNotReconciled() {
        world.reconcile(bank, october)

        val record = world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(2026, 10, 12), 40, bank.id, categoryId = world.adjustmentCategory(CategoryType.EXPENSE).id,
            ),
        )

        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, record.categoryId)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(9_960L, world.rowOf(bank, october).bookAmount)
    }
}
