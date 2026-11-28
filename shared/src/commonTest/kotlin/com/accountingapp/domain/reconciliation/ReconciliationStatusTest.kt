package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 每月對帳.md 狀態, 對帳對象與月份, and 功能權限: the status of an object and a month, the saving of the actual amount, the cancel, the
 * values that stay, and the checks of each call with their order.
 */
class ReconciliationStatusTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)

    // ---- the first state ----

    @Test
    fun theStatusOfAnObjectAndAMonthStartsNotReconciledWithNoActualAmountAndNoDate() {
        val row = world.rowOf(bank, october)

        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.actualAmount)
        assertNull(row.reconcileDate)
    }

    // ---- 未對帳 + 儲存實際金額 ----

    @Test
    fun savingAnActualAmountThatEqualsTheBookAmountMakesTheMonthReconciledWithTodaysDate() {
        world.saveActual(bank, october, 10_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
        assertEquals(10_000L, row.actualAmount)
    }

    @Test
    fun savingAnActualAmountWithADifferenceKeepsTheMonthNotReconciledAndSavesTheAmount() {
        world.saveActual(bank, october, 9_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.reconcileDate)
        assertEquals(9_000L, row.actualAmount)
    }

    @Test
    fun theSaveGivesTheRowAfterTheSave() {
        val saved = world.saveActual(bank, october, 10_000)

        assertEquals(world.rowOf(bank, october), saved)
    }

    @Test
    fun theReconcileDateIsTheLocalDateOfTodayAtTheMomentOfTheSave() {
        world.today = day(2027, 1, 31)

        world.saveActual(bank, october, 10_000)

        assertEquals(day(2027, 1, 31), world.rowOf(bank, october).reconcileDate)
    }

    @Test
    fun aLaterSaveReplacesTheActualAmount() {
        world.saveActual(bank, october, 9_000)
        world.saveActual(bank, october, 9_500)

        assertEquals(9_500L, world.rowOf(bank, october).actualAmount)
    }

    @Test
    fun theActualAmountAndTheStatusBelongToOneObjectAndOneMonth() {
        val cash = world.cash("現金", 300)

        world.saveActual(bank, october, 10_000)

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cash, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, month(2026, 9)))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }

    @Test
    fun anAccountAndACardKeepTheirOwnStatusForTheSameMonth() {
        val card = world.card(bank, "卡A", closingDay = null)

        world.saveActual(card, october, 0)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    // ---- 已對帳 + 取消對帳 ----

    @Test
    fun aCancelMakesTheMonthNotReconciledAndKeepsTheActualAmountAndTheDate() {
        world.saveActual(bank, october, 10_000)

        world.cancel(world.target(bank), october)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(10_000L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun aCancelOnALaterDayKeepsTheDateOfTheReconcileDayAndStampsNothing() {
        world.saveActual(bank, october, 10_000)
        world.today = day(2026, 11, 20)

        world.cancel(world.target(bank), october)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(10_000L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun aCancelOfAMonthThatIsNotReconciledIsRefused() {
        world.saveActual(bank, october, 9_000)

        assertEquals(DomainError.ReconciliationNotReconciled, errorOf { world.cancel(world.target(bank), october) })
    }

    @Test
    fun aCancelOfAMonthWithNoStatusAtAllIsRefused() {
        assertEquals(DomainError.ReconciliationNotReconciled, errorOf { world.cancel(world.target(bank), october) })
    }

    @Test
    fun aSaveWithADifferenceAfterACancelKeepsTheDateOfTheLastReconciliation() {
        world.saveActual(bank, october, 10_000)
        world.cancel(world.target(bank), october)
        world.today = day(2026, 12, 1)

        world.saveActual(bank, october, 9_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
        assertEquals(9_000L, row.actualAmount)
    }

    @Test
    fun aSaveWithNoDifferenceAfterACancelSetsTheDateOfThatDay() {
        world.saveActual(bank, october, 10_000)
        world.cancel(world.target(bank), october)
        world.today = day(2026, 12, 1)

        world.saveActual(bank, october, 10_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 12, 1), row.reconcileDate)
    }

    @Test
    fun aReconciledMonthCannotTakeAnotherActualAmount() {
        world.saveActual(bank, october, 10_000)

        assertEquals(DomainError.ReconciliationAlreadyReconciled, errorOf { world.saveActual(bank, october, 9_000) })
        assertEquals(10_000L, world.rowOf(bank, october).actualAmount)
    }

    // ---- 已對帳只由 儲存實際金額 與 建立調整紀錄 設定 ----

    @Test
    fun aDifferenceThatReturnsToZeroThroughARecordChangeDoesNotSetReconciled() {
        world.saveActual(bank, october, 10_100)
        assertEquals(100L, world.rowOf(bank, october).difference)

        world.income(bank, 100, day(2026, 10, 3))

        val row = world.rowOf(bank, october)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.reconcileDate)
    }

    @Test
    fun afterTheDifferenceReturnedToZeroTheNextSaveOfTheSameAmountMakesTheMonthReconciled() {
        world.saveActual(bank, october, 10_100)
        world.income(bank, 100, day(2026, 10, 3))

        world.saveActual(bank, october, 10_100)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }

    // ---- the status changes only by records ----

    @Test
    fun aChangeOfTheInitialBalanceOfTheAccountChangesNoStatusAndTheDifferenceFollowsTheLatestData() {
        world.saveActual(bank, october, 10_000)

        world.accounts.update(bank.id, "活存", initialBalance = 12_000)

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(12_000L, row.bookAmount)
        assertEquals(-2_000L, row.difference)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun aChangeOfTheInitialUnpaidAmountOfTheCardChangesNoStatusAndTheDifferenceFollowsTheLatestData() {
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 1_000)

        world.cards.update(card.id, com.accountingapp.domain.card.CardDraft("卡A", bank.id, initialUnpaid = 1_500))

        val row = world.rowOf(card, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(1_500L, row.bookAmount)
        assertEquals(-500L, row.difference)
    }

    @Test
    fun aChangeOfTheClosingDayOfTheCardChangesNoStatusAndTheComparisonDateFollowsTheNewDay() {
        val card = world.card(bank, "卡A", closingDay = 15, initialUnpaid = 0)
        world.cardExpense(card, 400, day(2026, 10, 20))
        world.saveActual(card, october, 0)

        world.cards.update(card.id, com.accountingapp.domain.card.CardDraft("卡A", bank.id, closingDay = 25))

        val row = world.rowOf(card, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 10, 25), row.compareDate)
        assertEquals(400L, row.bookAmount)
        assertEquals(-400L, row.difference)
    }

    @Test
    fun aRecordOfAnotherMonthChangesNoStatusOfAReconciledMonth() {
        world.saveActual(bank, october, 10_000)

        world.income(bank, 500, day(2026, 11, 3))
        world.expense(bank, 50, day(2026, 9, 30))

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }

    @Test
    fun aRecordOfAnEarlierMonthChangesTheBookAmountOfALaterReconciledMonthButNotItsStatus() {
        world.saveActual(bank, october, 10_000)

        world.expense(bank, 50, day(2026, 9, 30))

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(9_950L, row.bookAmount)
        assertEquals(50L, row.difference)
    }

    @Test
    fun anArchiveAndARestoreOfTheAccountChangeNoStatus() {
        val cash = world.cash("現金", 100)
        world.saveActual(cash, october, 100)

        world.archive(cash)
        world.restore(cash)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(cash, october))
    }

    // ---- the checks of a call ----

    @Test
    fun aCallForAnAccountThatDoesNotExistFailsWithAccountNotFound() {
        val missing = ReconciliationTarget.OfAccount("account-404")

        assertEquals(DomainError.AccountNotFound, errorOf { world.saveActual(missing, october, 1) })
        assertEquals(DomainError.AccountNotFound, errorOf { world.cancel(missing, october) })
        assertEquals(DomainError.AccountNotFound, errorOf { world.adjust(missing, october, 1) })
        assertEquals(DomainError.AccountNotFound, errorOf { world.rowOf(missing, october) })
    }

    @Test
    fun aCallForACardThatDoesNotExistFailsWithCardNotFound() {
        val missing = ReconciliationTarget.OfCard("card-404")

        assertEquals(DomainError.CardNotFound, errorOf { world.saveActual(missing, october, 1) })
        assertEquals(DomainError.CardNotFound, errorOf { world.cancel(missing, october) })
        assertEquals(DomainError.CardNotFound, errorOf { world.adjust(missing, october, 1) })
        assertEquals(DomainError.CardNotFound, errorOf { world.rowOf(missing, october) })
    }

    @Test
    fun aPointsAccountIsNoObjectOfTheReconciliation() {
        val points = world.points("點數")
        val target = world.target(points)

        assertEquals(DomainError.ReconciliationObjectInvalid, errorOf { world.saveActual(target, october, 1) })
        assertEquals(DomainError.ReconciliationObjectInvalid, errorOf { world.cancel(target, october) })
        assertEquals(DomainError.ReconciliationObjectInvalid, errorOf { world.adjust(target, october, 1) })
        assertEquals(DomainError.ReconciliationObjectInvalid, errorOf { world.rowOf(target, october) })
    }

    @Test
    fun anArchivedAccountCannotTakeAnActualAmountACancelOrAnAdjustment() {
        val cash = world.cash("現金", 100)
        world.saveActual(cash, october, 100)
        world.archive(cash)

        assertEquals(DomainError.AccountArchived, errorOf { world.saveActual(cash, october, 50) })
        assertEquals(DomainError.AccountArchived, errorOf { world.cancel(world.target(cash), october) })
        assertEquals(DomainError.AccountArchived, errorOf { world.adjust(world.target(cash), october, -50) })
    }

    @Test
    fun anArchivedCardCannotTakeAnActualAmountACancelOrAnAdjustment() {
        val card = world.card(bank, "卡A", closingDay = null)
        world.saveActual(card, october, 0)
        world.archive(card)

        assertEquals(DomainError.CardArchived, errorOf { world.saveActual(card, october, 50) })
        assertEquals(DomainError.CardArchived, errorOf { world.cancel(world.target(card), october) })
        assertEquals(DomainError.CardArchived, errorOf { world.adjust(world.target(card), october, 50) })
    }

    @Test
    fun theCurrentMonthCanTakeAnActualAmountAndAFutureMonthCannot() {
        world.saveActual(bank, month(2026, 11), 10_000)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, month(2026, 11)))
        assertEquals(DomainError.ReconciliationMonthInFuture, errorOf { world.saveActual(bank, month(2026, 12), 10_000) })
        assertEquals(DomainError.ReconciliationMonthInFuture, errorOf { world.saveActual(bank, month(2027, 1), 10_000) })
        assertEquals(DomainError.ReconciliationMonthInFuture, errorOf { world.adjust(world.target(bank), month(2026, 12), 1) })
    }

    @Test
    fun theCurrentMonthIsTheMonthOfTheLocalDateOfToday() {
        world.today = day(2026, 12, 31)

        world.saveActual(bank, month(2026, 12), 10_000)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, month(2026, 12)))
        assertEquals(DomainError.ReconciliationMonthInFuture, errorOf { world.saveActual(bank, month(2027, 1), 10_000) })
    }

    @Test
    fun anActualAmountOfAnIntegerCurrencyIsAcceptedFromMinus999999999To999999999() {
        world.saveActual(bank, october, -999_999_999)
        assertEquals(-999_999_999L, world.rowOf(bank, october).actualAmount)
        world.saveActual(bank, october, 999_999_999)
        assertEquals(999_999_999L, world.rowOf(bank, october).actualAmount)
    }

    @Test
    fun anActualAmountOfAnIntegerCurrencyBeyondTheRangeIsRefusedAndNothingIsSaved() {
        world.saveActual(bank, october, 9_000)

        assertEquals(DomainError.ReconciliationActualOutOfRange, errorOf { world.saveActual(bank, october, 1_000_000_000) })
        assertEquals(DomainError.ReconciliationActualOutOfRange, errorOf { world.saveActual(bank, october, -1_000_000_000) })
        assertEquals(9_000L, world.rowOf(bank, october).actualAmount)
    }

    @Test
    fun anActualAmountOfADecimalCurrencyIsAcceptedUpTo999999999Point99() {
        val dollars = world.usd("美元", 0)

        world.saveActual(dollars, october, 99_999_999_999)
        assertEquals(99_999_999_999L, world.rowOf(dollars, october).actualAmount)
        world.saveActual(dollars, october, -99_999_999_999)

        assertEquals(-99_999_999_999L, world.rowOf(dollars, october).actualAmount)
    }

    @Test
    fun anActualAmountOfADecimalCurrencyAbove999999999Point99IsRefused() {
        val dollars = world.usd("美元", 0)

        assertEquals(DomainError.ReconciliationActualOutOfRange, errorOf { world.saveActual(dollars, october, 100_000_000_000) })
        assertEquals(DomainError.ReconciliationActualOutOfRange, errorOf { world.saveActual(dollars, october, -100_000_000_000) })
    }

    @Test
    fun anActualAmountOfACardIsAcceptedFromMinus999999999To999999999InTwd() {
        val card = world.card(bank, "卡A", closingDay = null)

        world.saveActual(card, october, -999_999_999)
        assertEquals(-999_999_999L, world.rowOf(card, october).actualAmount)
        assertEquals(DomainError.ReconciliationActualOutOfRange, errorOf { world.saveActual(card, october, 1_000_000_000) })
    }

    // ---- the order of the checks ----

    @Test
    fun theArchivedObjectIsCheckedBeforeTheMonth() {
        val cash = world.cash("現金", 100)
        world.archive(cash)

        assertEquals(DomainError.AccountArchived, errorOf { world.saveActual(cash, month(2027, 1), 100) })
    }

    @Test
    fun theMonthIsCheckedBeforeTheRangeOfTheAmount() {
        assertEquals(DomainError.ReconciliationMonthInFuture, errorOf { world.saveActual(bank, month(2027, 1), 1_000_000_000) })
    }

    @Test
    fun theStatusIsCheckedBeforeTheRangeOfTheAmount() {
        world.saveActual(bank, october, 10_000)

        assertEquals(DomainError.ReconciliationAlreadyReconciled, errorOf { world.saveActual(bank, october, 1_000_000_000) })
    }

    @Test
    fun thePointsAccountIsCheckedBeforeTheArchivedState() {
        val points = world.points("點數")
        world.archive(points)

        assertEquals(DomainError.ReconciliationObjectInvalid, errorOf { world.saveActual(world.target(points), october, 1) })
    }
}
