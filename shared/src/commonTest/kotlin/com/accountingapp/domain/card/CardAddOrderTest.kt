package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 信用卡-信用卡頁.md 資料表格: the table sorts by the date, then by the add order, over records and payments together. So a
 * record and a payment take their add order from one sequence, and an edit never changes it.
 */
class CardAddOrderTest {
    private val world = CardRecordWorld()
    private val bank = world.current("活存", 10_000)
    private val cardA = world.card(bank, "卡A")
    private val day = CalendarDate(2026, 11, 15)

    private fun payDraft(amount: Long = 70) = CardPaymentDraft(amount = amount, date = day, accountId = bank.id, note = "")

    @Test
    fun aPaymentAddedAfterARecordGetsAnOrderAboveTheRecord() {
        val record = world.addCardExpense(cardA, bank, 1_000, day)

        val payment = world.payments.add(cardA.id, payDraft())

        assertTrue(payment.createdOrder > record.createdOrder, "${payment.createdOrder} > ${record.createdOrder}")
    }

    @Test
    fun aRecordAddedAfterAPaymentGetsAnOrderAboveThePayment() {
        val payment = world.payments.add(cardA.id, payDraft())

        val record = world.addCardExpense(cardA, bank, 1_000, day)

        assertTrue(record.createdOrder > payment.createdOrder, "${record.createdOrder} > ${payment.createdOrder}")
    }

    @Test
    fun theOrdersOfARecordsAndPaymentsAddedOneAfterAnotherRiseByOneEachWhateverTheKind() {
        val first = world.addCardExpense(cardA, bank, 1_000, day)
        val second = world.payments.add(cardA.id, payDraft(70))
        val third = world.addCardRefund(cardA, bank, 300, day)
        val fourth = world.payments.add(cardA.id, payDraft(80))
        val fifth = world.addCardExpense(cardA, bank, 2_000, day)

        assertEquals(
            listOf(1L, 2L, 3L, 4L, 5L),
            listOf(first.createdOrder, second.createdOrder, third.createdOrder, fourth.createdOrder, fifth.createdOrder),
        )
    }

    @Test
    fun aRecordThatIsNotPaidWithACardAlsoTakesAnOrderAboveThePayments() {
        val payment = world.payments.add(cardA.id, payDraft())

        val record = world.transactions.add(world.accountExpense(bank, 500, day))

        assertTrue(record.createdOrder > payment.createdOrder)
    }

    @Test
    fun theRecordsThatARecurringRuleMakesTakeOrdersAbovePaymentsAndRecordsInTheOrderOfTheDrafts() {
        world.addCardExpense(cardA, bank, 1_000, day)
        world.payments.add(cardA.id, payDraft(70))
        val payment = world.payments.add(cardA.id, payDraft(80))

        val made = world.transactions.prepareRecurring(listOf(world.accountExpense(bank, 1, day), world.accountExpense(bank, 2, day)))

        assertEquals(listOf(payment.createdOrder + 1, payment.createdOrder + 2), made.map { it.createdOrder })
    }

    @Test
    fun editingARecordKeepsItsOrderAndTheNextPaymentStillGetsTheNextNumber() {
        val record = world.addCardExpense(cardA, bank, 1_000, day)
        val payment = world.payments.add(cardA.id, payDraft())

        val edited = world.transactions.edit(record.id, world.cardExpense(cardA, bank, 1_500, day))
        val next = world.payments.add(cardA.id, payDraft(90))

        assertEquals(record.createdOrder, edited.createdOrder)
        assertEquals(payment.createdOrder + 1, next.createdOrder)
    }

    @Test
    fun editingAPaymentKeepsItsOrderAndTheNextRecordStillGetsTheNextNumber() {
        val payment = world.payments.add(cardA.id, payDraft())
        val record = world.addCardExpense(cardA, bank, 1_000, day)

        val edited = world.payments.edit(payment.id, payDraft(75))
        val next = world.addCardExpense(cardA, bank, 2_000, day)

        assertEquals(payment.createdOrder, edited.createdOrder)
        assertEquals(record.createdOrder + 1, next.createdOrder)
    }
}
