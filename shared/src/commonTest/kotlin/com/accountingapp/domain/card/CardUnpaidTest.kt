package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 信用卡.md 未繳金額, 本期應繳與未出帳 and 計算範例: the unpaid amount, 本期應繳, 未出帳, and the two dates of a card. */
class CardUnpaidTest {
    private val world = CardRecordWorld()
    private val bank = world.current("活存", 100_000)
    private val today = CalendarDate(2026, 11, 25)

    private fun date(month: Int, day: Int) = CalendarDate(2026, month, day)

    // ---- 計算範例: 卡A (結帳日 5, 繳款截止日 20, 初始未繳金額 2,000, today 2026/11/25) ----

    private val cardA = world.card(bank, "卡A", closingDay = 5, dueDay = 20, initialUnpaid = 2_000)

    private data class Row(val unpaid: Long, val currentDue: Long, val notYetBilled: Long)

    /** Applies the operations of the first [rows] rows of the table, and reads the three amounts of the last one. */
    private fun cardAAfter(rows: Int): Row {
        if (rows >= 2) world.addCardExpense(cardA, bank, 3_000, date(10, 20))
        if (rows >= 3) world.addCardExpense(cardA, bank, 1_000, date(11, 2))
        if (rows >= 4) world.addCardRefund(cardA, bank, 500, date(11, 3))
        if (rows >= 5) world.addCardExpense(cardA, bank, 4_000, date(11, 10))
        if (rows >= 6) world.payments.add(cardA.id, CardPaymentDraft(2_000, date(11, 15), bank.id))
        if (rows >= 7) world.payments.add(cardA.id, CardPaymentDraft(3_500, date(11, 20), bank.id))
        val result = world.unpaid.of(cardA.id, today)
        return Row(result.unpaid, result.currentDue!!, result.notYetBilled!!)
    }

    @Test
    fun row1TheStartHasOnlyTheInitialUnpaidAmount() {
        assertEquals(Row(2_000, 2_000, 0), cardAAfter(1))
    }

    @Test
    fun row2AnExpenseOf3000OnOctober20GivesUnpaid5000AndDue5000() {
        assertEquals(Row(5_000, 5_000, 0), cardAAfter(2))
    }

    @Test
    fun row3AnExpenseOf1000OnNovember2GivesUnpaid6000AndDue6000() {
        assertEquals(Row(6_000, 6_000, 0), cardAAfter(3))
    }

    @Test
    fun row4ARefundOf500OnNovember3GivesUnpaid5500AndDue5500() {
        assertEquals(Row(5_500, 5_500, 0), cardAAfter(4))
    }

    @Test
    fun row5AnExpenseOf4000OnNovember10AfterTheStatementDateGivesUnpaid9500DueStays5500AndNotYetBilled4000() {
        assertEquals(Row(9_500, 5_500, 4_000), cardAAfter(5))
    }

    @Test
    fun row6APaymentOf2000OnNovember15GivesUnpaid7500Due3500AndNotYetBilled4000() {
        assertEquals(Row(7_500, 3_500, 4_000), cardAAfter(6))
    }

    @Test
    fun row7APaymentOf3500OnNovember20GivesUnpaid4000Due0AndNotYetBilled4000() {
        assertEquals(Row(4_000, 0, 4_000), cardAAfter(7))
    }

    @Test
    fun cardAHasTheLatestStatementDateNovember5AndTheNextDueDateDecember20() {
        val result = world.unpaid.of(cardA.id, today)

        assertEquals(date(11, 5), result.latestStatementDate)
        assertEquals(CalendarDate(2026, 12, 20), result.nextDueDate)
        assertEquals(cardA, result.card)
    }

    // ---- 計算範例: 卡B (no 結帳日) ----

    private val cardB = world.card(bank, "卡B")

    @Test
    fun cardBStartsWithoutAnyAmountAndHasNoDueAndNoNotYetBilledAndNoDates() {
        val result = world.unpaid.of(cardB.id, today)

        assertEquals(0L, result.unpaid)
        assertNull(result.currentDue)
        assertNull(result.notYetBilled)
        assertNull(result.latestStatementDate)
        assertNull(result.nextDueDate)
    }

    @Test
    fun cardBAfterAnExpenseOf1000Has1000Unpaid() {
        world.addCardExpense(cardB, bank, 1_000)

        assertEquals(1_000L, world.unpaid.of(cardB.id, today).unpaid)
    }

    @Test
    fun cardBAfterAPaymentOf1000Has0Unpaid() {
        world.addCardExpense(cardB, bank, 1_000)
        world.payments.add(cardB.id, CardPaymentDraft(1_000, date(11, 10), bank.id))

        assertEquals(0L, world.unpaid.of(cardB.id, today).unpaid)
    }

    @Test
    fun cardBAfterARefundOf200HasTheUnpaidAmountMinus200AndAnOverpaidAmountOf200() {
        world.addCardExpense(cardB, bank, 1_000)
        world.payments.add(cardB.id, CardPaymentDraft(1_000, date(11, 10), bank.id))
        world.addCardRefund(cardB, bank, 200)

        val result = world.unpaid.of(cardB.id, today)

        assertEquals(-200L, result.unpaid)
        assertEquals(200L, result.overpaid)
        assertTrue(result.isOverpaid)
    }

    @Test
    fun aCardThatIsNotOverpaidHasNoOverpaidAmount() {
        world.addCardExpense(cardB, bank, 1_000)
        val zero = world.unpaid.of(cardB.id, today)
        world.payments.add(cardB.id, CardPaymentDraft(1_000, date(11, 10), bank.id))
        val settled = world.unpaid.of(cardB.id, today)

        assertEquals(0L, zero.overpaid)
        assertFalse(zero.isOverpaid)
        assertEquals(0L, settled.overpaid)
        assertFalse(settled.isOverpaid)
    }

    // ---- 未繳金額 ----

    @Test
    fun theUnpaidAmountIsTheInitialAmountPlusTheExpensesMinusTheRefundsMinusThePaymentsOverEveryDate() {
        val card = world.card(bank, "卡C", initialUnpaid = 100)
        world.addCardExpense(card, bank, 1_000, CalendarDate(2099, 1, 1))
        world.addCardExpense(card, bank, 20, CalendarDate(2001, 1, 1))
        world.addCardRefund(card, bank, 7, CalendarDate(2099, 6, 1))
        world.payments.add(card.id, CardPaymentDraft(300, CalendarDate(2099, 7, 1), bank.id))

        assertEquals(813L, world.unpaid.of(card.id, today).unpaid)
    }

    @Test
    fun aForeignCardExpenseCountsByItsCreditedAmountAndNotByTheForeignAmount() {
        world.transactions.add(world.cardExpense(cardB, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 643))
        world.transactions.add(world.cardRefund(cardB, bank, 1_000, currency = Currency.JPY, rate = "0.21", twdAmount = 210))

        assertEquals(433L, world.unpaid.of(cardB.id, today).unpaid)
    }

    @Test
    fun anArchivedCardStillHasItsUnpaidAmount() {
        world.addCardExpense(cardB, bank, 900)
        world.archiveCard(cardB)

        assertEquals(900L, world.unpaid.of(cardB.id, today).unpaid)
    }

    @Test
    fun theRecordsAndThePaymentsOfAnotherCardAreNotCounted() {
        val other = world.card(bank, "卡D", initialUnpaid = 50)
        world.addCardExpense(other, bank, 400)
        world.payments.add(other.id, CardPaymentDraft(100, date(11, 1), bank.id))

        assertEquals(0L, world.unpaid.of(cardB.id, today).unpaid)
        assertEquals(350L, world.unpaid.of(other.id, today).unpaid)
    }

    @Test
    fun aRecordWithoutACardIsNotCounted() {
        world.transactions.add(world.accountExpense(bank, 400))

        assertEquals(0L, world.unpaid.of(cardB.id, today).unpaid)
    }

    @Test
    fun theUnpaidAmountOfACardThatDoesNotExistIsRefused() {
        assertEquals(DomainError.CardNotFound, errorOf { world.unpaid.of("card-99", today) })
    }

    @Test
    fun theListGivesEveryCardWithItsAmountsAlsoAnArchivedOneInTheOrderOfTheStoredCards() {
        world.addCardExpense(cardB, bank, 900)
        world.archiveCard(cardB)

        val all = world.unpaid.all(today)

        assertEquals(listOf(cardA.id, cardB.id), all.map { it.card.id })
        assertEquals(listOf(2_000L, 900L), all.map { it.unpaid })
        assertEquals(true, all[1].card.archived)
    }

    // ---- 本期應繳與未出帳 ----

    @Test
    fun anExpenseOnTheStatementDateCountsInTheDueAndAnExpenseOneDayLaterDoesNot() {
        world.addCardExpense(cardA, bank, 100, date(11, 5))
        world.addCardExpense(cardA, bank, 10, date(11, 6))

        val result = world.unpaid.of(cardA.id, today)

        assertEquals(2_100L, result.currentDue)
        assertEquals(10L, result.notYetBilled)
    }

    @Test
    fun aRefundOnTheStatementDateLowersTheDueAndARefundOneDayLaterDoesNot() {
        world.addCardRefund(cardA, bank, 100, date(11, 5))
        world.addCardRefund(cardA, bank, 10, date(11, 6))

        val result = world.unpaid.of(cardA.id, today)

        assertEquals(1_900L, result.currentDue)
        assertEquals(-10L, result.notYetBilled)
    }

    @Test
    fun everyPaymentLowersTheDueAlsoOneDatedAfterTheStatementDateOrAfterToday() {
        world.payments.add(cardA.id, CardPaymentDraft(300, date(11, 20), bank.id))
        world.payments.add(cardA.id, CardPaymentDraft(200, CalendarDate(2099, 1, 1), bank.id))

        assertEquals(1_500L, world.unpaid.of(cardA.id, today).currentDue)
    }

    @Test
    fun theDueIsNeverBelow0AndTheNotYetBilledTakesTheNegativeRest() {
        world.payments.add(cardA.id, CardPaymentDraft(5_000, date(11, 10), bank.id))

        val result = world.unpaid.of(cardA.id, today)

        assertEquals(-3_000L, result.unpaid)
        assertEquals(0L, result.currentDue)
        assertEquals(-3_000L, result.notYetBilled)
    }

    @Test
    fun aNotYetBilledBelow0IsKeptWhenARefundAfterTheStatementDateIsLargerThanTheDue() {
        world.addCardRefund(cardA, bank, 3_000, date(11, 10))

        val result = world.unpaid.of(cardA.id, today)

        assertEquals(-1_000L, result.unpaid)
        assertEquals(2_000L, result.currentDue)
        assertEquals(-3_000L, result.notYetBilled)
    }

    @Test
    fun theDueUsesTheLatestStatementDateOfTheDayThatIsGiven() {
        world.addCardExpense(cardA, bank, 100, date(11, 10))

        assertEquals(2_000L, world.unpaid.of(cardA.id, date(11, 25)).currentDue)
        assertEquals(2_100L, world.unpaid.of(cardA.id, date(12, 5)).currentDue)
        assertEquals(date(12, 5), world.unpaid.of(cardA.id, date(12, 5)).latestStatementDate)
    }

    @Test
    fun theDueOfAForeignCardExpenseCountsByItsCreditedAmount() {
        world.transactions.add(world.cardExpense(cardA, bank, 2_000, date(11, 1), Currency.USD, "32.15", 643))

        assertEquals(2_643L, world.unpaid.of(cardA.id, today).currentDue)
    }

    @Test
    fun aCardWithTheClosingDay31UsesOctober31AsTheStatementDateOnNovember25() {
        val card = world.card(bank, "卡E", closingDay = 31)
        world.addCardExpense(card, bank, 100, date(10, 31))
        world.addCardExpense(card, bank, 10, date(11, 1))

        val result = world.unpaid.of(card.id, today)

        assertEquals(date(10, 31), result.latestStatementDate)
        assertEquals(100L, result.currentDue)
        assertEquals(10L, result.notYetBilled)
    }

    @Test
    fun aCardWithAClosingDayAndNoDueDayHasTheDueAndTheNotYetBilledAndNoNextDueDate() {
        val card = world.card(bank, "卡F", closingDay = 5, initialUnpaid = 70)

        val result = world.unpaid.of(card.id, today)

        assertEquals(70L, result.currentDue)
        assertEquals(0L, result.notYetBilled)
        assertEquals(date(11, 5), result.latestStatementDate)
        assertNull(result.nextDueDate)
    }
}
