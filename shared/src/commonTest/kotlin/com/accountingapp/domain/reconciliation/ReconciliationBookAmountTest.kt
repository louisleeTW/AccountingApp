package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 每月對帳.md 對帳對象與月份 and 比對金額: the objects of a month, the comparison date and the book amount of each kind of object,
 * the difference, and the name of the actual amount.
 */
class ReconciliationBookAmountTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)

    // ---- 帳戶: the balance on the last day of the month, in the currency of the account ----

    @Test
    fun anAccountIsComparedOnTheLastDayOfTheMonthWithTheKindAccountBalance() {
        val bank = world.current("活存", 10_000)

        val row = world.rowOf(bank, october)

        assertEquals(day(2026, 10, 31), row.compareDate)
        assertEquals(ReconciliationAmountKind.ACCOUNT_BALANCE, row.amountKind)
        assertEquals(Currency.TWD, row.currency)
        assertEquals(10_000L, row.bookAmount)
    }

    @Test
    fun theLastDayOfTheMonthDependsOnTheMonthAndTheLeapYear() {
        val bank = world.current("活存", 0)

        assertEquals(day(2027, 2, 28), world.rowOf(bank, month(2027, 2)).compareDate)
        assertEquals(day(2028, 2, 29), world.rowOf(bank, month(2028, 2)).compareDate)
        assertEquals(day(2026, 11, 30), world.rowOf(bank, month(2026, 11)).compareDate)
        assertEquals(day(2026, 12, 31), world.rowOf(bank, month(2026, 12)).compareDate)
    }

    @Test
    fun onlyRecordsDatedOnOrBeforeTheComparisonDateCountAndTheComparisonDateItselfCounts() {
        val bank = world.current("活存", 1_000)
        world.income(bank, 300, day(2026, 10, 31))
        world.income(bank, 5_000, day(2026, 11, 1))
        world.expense(bank, 50, day(2026, 10, 1))
        world.expense(bank, 7_000, day(2026, 11, 30))

        assertEquals(1_000L + 300 - 50, world.rowOf(bank, october).bookAmount)
    }

    @Test
    fun aRecordAfterTodayButNotAfterTheComparisonDateCounts() {
        world.today = day(2026, 10, 5)
        val bank = world.current("活存", 1_000)
        world.income(bank, 400, day(2026, 10, 20))

        assertEquals(1_400L, world.rowOf(bank, october).bookAmount)
    }

    @Test
    fun aTransferTakesItsAmountAndFeeOutOfTheSourceAndItsAmountIntoTheTargetOnlyWhenDatedOnOrBeforeTheComparisonDate() {
        val bank = world.current("活存", 10_000)
        val cash = world.cash("現金", 500)
        world.transfer(bank, cash, 2_000, day(2026, 10, 10), fee = 30)
        world.transfer(bank, cash, 3_000, day(2026, 11, 1), fee = 30)

        assertEquals(10_000L - 2_000 - 30, world.rowOf(bank, october).bookAmount)
        assertEquals(500L + 2_000, world.rowOf(cash, october).bookAmount)
    }

    @Test
    fun aPaymentOfACardLowersTheDeductAccountOnlyWhenDatedOnOrBeforeTheComparisonDate() {
        val bank = world.current("活存", 10_000)
        val card = world.card(bank, "卡A")
        world.pay(card, 800, day(2026, 10, 31), bank)
        world.pay(card, 1_500, day(2026, 11, 1), bank)

        assertEquals(10_000L - 800, world.rowOf(bank, october).bookAmount)
    }

    @Test
    fun aCardRecordChangesNoAccountBookAmount() {
        val bank = world.current("活存", 10_000)
        val card = world.card(bank, "卡A")
        world.cardExpense(card, 900, day(2026, 10, 5))

        assertEquals(10_000L, world.rowOf(bank, october).bookAmount)
    }

    @Test
    fun aForeignAccountIsComparedInItsOwnCurrencyWithNoConversionToTwd() {
        val dollars = world.usd("美元", balance = 50_000, rate = "31.5")
        world.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, day(2026, 10, 3), 1_234, dollars.id, categoryId = world.salary.id, rate = ExchangeRate.parse("32"),
            ),
        )

        val row = world.rowOf(dollars, october)

        assertEquals(Currency.USD, row.currency)
        assertEquals(51_234L, row.bookAmount)
        assertEquals(ReconciliationAmountKind.ACCOUNT_BALANCE, row.amountKind)
    }

    // ---- 信用卡: the unpaid amount on the statement date, or on the last day without a closing day ----

    @Test
    fun aCardWithAClosingDayIsComparedOnTheStatementDateOfTheMonthWithTheKindCardStatement() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = 15)

        val row = world.rowOf(card, october)

        assertEquals(day(2026, 10, 15), row.compareDate)
        assertEquals(ReconciliationAmountKind.CARD_STATEMENT, row.amountKind)
        assertEquals(Currency.TWD, row.currency)
    }

    @Test
    fun aCardWithoutAClosingDayIsComparedOnTheLastDayWithTheKindCardEndUnpaid() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null)

        val row = world.rowOf(card, october)

        assertEquals(day(2026, 10, 31), row.compareDate)
        assertEquals(ReconciliationAmountKind.CARD_END_UNPAID, row.amountKind)
    }

    @Test
    fun aClosingDayThatTheMonthDoesNotHaveGivesTheLastDayOfTheMonth() {
        val bank = world.current("活存")
        val card31 = world.card(bank, "卡31", closingDay = 31)
        val card30 = world.card(bank, "卡30", closingDay = 30)

        assertEquals(day(2027, 2, 28), world.rowOf(card31, month(2027, 2)).compareDate)
        assertEquals(day(2028, 2, 29), world.rowOf(card30, month(2028, 2)).compareDate)
        assertEquals(day(2026, 11, 30), world.rowOf(card31, month(2026, 11)).compareDate)
        assertEquals(day(2026, 10, 31), world.rowOf(card31, october).compareDate)
        assertEquals(day(2026, 10, 30), world.rowOf(card30, october).compareDate)
    }

    @Test
    fun theUnpaidAmountOfACardCountsTheInitialUnpaidAmountTheExpensesAndTheRefundsAndThePaymentsOnOrBeforeTheDate() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = 15, initialUnpaid = 2_000)
        world.cardExpense(card, 3_000, day(2026, 9, 20))
        world.cardExpense(card, 500, day(2026, 10, 15))
        world.cardRefund(card, 100, day(2026, 10, 1))
        world.cardExpense(card, 9_000, day(2026, 10, 16))
        world.pay(card, 1_000, day(2026, 10, 15), bank)
        world.pay(card, 4_000, day(2026, 10, 16), bank)

        assertEquals(2_000L + 3_000 + 500 - 100 - 1_000, world.rowOf(card, october).bookAmount)
    }

    @Test
    fun aCardRecordAfterTodayButNotAfterTheStatementDateCounts() {
        world.today = day(2026, 10, 5)
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = 15)
        world.cardExpense(card, 800, day(2026, 10, 12))

        assertEquals(800L, world.rowOf(card, october).bookAmount)
    }

    @Test
    fun theBookAmountOfACardWithoutAClosingDayCountsEverythingUpToTheLastDay() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.cardExpense(card, 500, day(2026, 10, 31))
        world.cardExpense(card, 700, day(2026, 11, 1))
        world.pay(card, 300, day(2026, 10, 31), bank)
        world.pay(card, 600, day(2026, 11, 1), bank)

        assertEquals(1_000L + 500 - 300, world.rowOf(card, october).bookAmount)
    }

    @Test
    fun aNegativeBookAmountOfACardMeansOverpayment() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 100)
        world.pay(card, 1_000, day(2026, 10, 10), bank)

        assertEquals(-900L, world.rowOf(card, october).bookAmount)
    }

    @Test
    fun theBookAmountOfACardIsInTwdByTheCreditedAmountOfAForeignCurrencyRecord() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null)
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(2026, 10, 9), 10_000, bank.id, categoryId = world.food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 3_150,
            ),
        )

        assertEquals(3_150L, world.rowOf(card, october).bookAmount)
    }

    @Test
    fun theBookAmountOfACardFollowsTheUnpaidAmountRuleOfTheCardService() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 250)
        world.cardExpense(card, 1_100, day(2026, 10, 2))
        world.payments.add(card.id, CardPaymentDraft(400, day(2026, 10, 3), bank.id))

        assertEquals(world.unpaid.of(card.id, day(2026, 10, 31)).unpaid, world.rowOf(card, october).bookAmount)
    }

    // ---- 差額 = 實際金額 − 帳面金額 ----

    @Test
    fun theDifferenceIsTheActualAmountMinusTheBookAmountAlsoForAnActualAmountBelowZero() {
        val bank = world.current("活存", 10_000)

        world.saveActual(bank, october, 12_500)
        assertEquals(2_500L, world.rowOf(bank, october).difference)
        world.saveActual(bank, october, 9_000)
        assertEquals(-1_000L, world.rowOf(bank, october).difference)
        world.saveActual(bank, october, -50)
        assertEquals(-10_050L, world.rowOf(bank, october).difference)
    }

    @Test
    fun theDifferenceIsNullWhileThereIsNoActualAmount() {
        val bank = world.current("活存", 10_000)

        val row = world.rowOf(bank, october)

        assertNull(row.actualAmount)
        assertNull(row.difference)
    }

    @Test
    fun theDifferenceOfAForeignAccountIsInItsSmallestUnit() {
        val dollars = world.usd("美元", balance = 50_000)

        world.saveActual(dollars, october, 50_075)

        assertEquals(75L, world.rowOf(dollars, october).difference)
    }

    // ---- 對帳對象 ----

    @Test
    fun theObjectsAreTheActiveAccountsThatAreNotPointsAccountsAndTheActiveCards() {
        val bank = world.current("活存")
        world.cash("現金")
        world.points("點數")
        world.card(bank, "卡A")

        val rows = world.rows(october)

        assertEquals(listOf("活存", "現金", "卡A"), rows.map { it.name })
    }

    @Test
    fun anArchivedAccountAndAnArchivedCardAreNotListed() {
        val bank = world.current("活存")
        val cash = world.cash("現金")
        val card = world.card(bank, "卡A")
        val other = world.card(bank, "卡B")
        world.archive(cash)
        world.archive(card)

        assertEquals(listOf("活存", "卡B"), world.rows(october).map { it.name })
        assertEquals(other.id, world.rows(october).last().target.id)
    }

    @Test
    fun accountsComeBeforeCardsEachGroupByNameWithoutRegardToLetterCase() {
        val bank = world.current("B 活存")
        world.cash("a 現金")
        world.cash("c 錢包")
        world.card(bank, "Z卡")
        world.card(bank, "a卡")

        assertEquals(listOf("a 現金", "B 活存", "c 錢包", "a卡", "Z卡"), world.rows(october).map { it.name })
    }

    @Test
    fun theKindOfTheTargetOfARowTellsAnAccountFromACard() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A")

        val rows = world.rows(october)

        assertEquals(listOf(world.target(bank), world.target(card)), rows.map { it.target })
    }

    @Test
    fun noObjectGivesNoRows() {
        assertEquals(emptyList(), world.rows(october))
    }

    @Test
    fun anArchivedAccountKeepsItsActualAmountItsStatusAndItsDateAndShowsThemAgainAfterTheRestore() {
        val bank = world.current("活存", 10_000)
        val cash = world.cash("現金", 500)
        world.saveActual(cash, october, 500)
        world.saveActual(bank, october, 9_000)
        world.archive(cash)
        world.archive(bank)
        assertEquals(emptyList(), world.rows(october))

        world.restore(cash)
        world.restore(bank)

        val rows = world.rows(october).associateBy { it.name }
        assertEquals(ReconciliationStatus.RECONCILED, rows.getValue("現金").status)
        assertEquals(day(2026, 11, 5), rows.getValue("現金").reconcileDate)
        assertEquals(500L, rows.getValue("現金").actualAmount)
        assertEquals(ReconciliationStatus.UNRECONCILED, rows.getValue("活存").status)
        assertEquals(9_000L, rows.getValue("活存").actualAmount)
    }

    @Test
    fun anArchivedCardKeepsItsActualAmountItsStatusAndItsDateAndShowsThemAgainAfterTheRestore() {
        val bank = world.current("活存")
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        world.saveActual(card, october, 1_000)
        world.archive(card)
        assertEquals(listOf("活存"), world.rows(october).map { it.name })

        world.restore(card)

        val row = world.rows(october).single { it.target == world.target(card) }
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(1_000L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    // ---- the amounts of a month with no data ----

    @Test
    fun aMonthWithNoRecordIsListedWithTheInitialAmountsAndAnyPastMonthCanBeRead() {
        val bank = world.current("活存", 10_000)
        val card = world.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)

        assertEquals(10_000L, world.rowOf(bank, month(2020, 1)).bookAmount)
        assertEquals(1_000L, world.rowOf(card, month(2020, 1)).bookAmount)
    }

    @Test
    fun theRowsOfTwoMonthsKeepTheirOwnActualAmounts() {
        val bank = world.current("活存", 10_000)
        world.saveActual(bank, month(2026, 9), 10_000)
        world.saveActual(bank, october, 9_500)

        assertEquals(ReconciliationStatus.RECONCILED, world.rowOf(bank, month(2026, 9)).status)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.rowOf(bank, october).status)
        assertNull(world.rowOf(bank, month(2026, 8)).actualAmount)
    }
}
