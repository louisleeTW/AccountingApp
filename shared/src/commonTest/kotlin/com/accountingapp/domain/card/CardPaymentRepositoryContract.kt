package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The contract that every [CardPaymentRepository] passes: the in-memory one and the SQLDelight one. */
abstract class CardPaymentRepositoryContract {
    abstract fun newRepository(): CardPaymentRepository

    private fun payment(id: String, cardId: String = "card-1", amount: Long = 1_000, note: String = "") = CardPayment(
        id = id,
        cardId = cardId,
        amount = amount,
        date = CalendarDate(2026, 11, 28),
        accountId = "account-1",
        note = note,
        createdOrder = 7,
        savedAt = 1_764_000_000_000,
    )

    @Test
    fun aSavedPaymentIsReadBackWithEveryField() {
        val repository = newRepository()
        val saved = CardPayment(
            id = "payment-1",
            cardId = "card-3",
            amount = 999_999_999,
            date = CalendarDate(2099, 2, 28),
            accountId = "account-9",
            note = "繳款 \"本期\"\n第二行",
            createdOrder = 42,
            savedAt = 1_764_000_123_456,
        )

        repository.save(saved)

        assertEquals(saved, repository.get("payment-1"))
    }

    @Test
    fun aPaymentThatWasNeverSavedIsNull() {
        assertNull(newRepository().get("payment-1"))
    }

    @Test
    fun getAllGivesThePaymentsInTheOrderOfTheFirstSave() {
        val repository = newRepository()
        repository.save(payment("payment-2"))
        repository.save(payment("payment-1"))
        repository.save(payment("payment-3"))

        assertEquals(listOf("payment-2", "payment-1", "payment-3"), repository.getAll().map { it.id })
    }

    @Test
    fun savingAnExistingIdReplacesThePaymentAndKeepsItsPlaceInTheList() {
        val repository = newRepository()
        repository.save(payment("payment-1", amount = 100))
        repository.save(payment("payment-2", amount = 200))

        repository.save(payment("payment-1", amount = 150, note = "改"))

        assertEquals(listOf("payment-1", "payment-2"), repository.getAll().map { it.id })
        assertEquals(150L, repository.get("payment-1")!!.amount)
        assertEquals("改", repository.get("payment-1")!!.note)
    }

    @Test
    fun getOfGivesOnlyThePaymentsOfOneCardInTheOrderOfTheFirstSave() {
        val repository = newRepository()
        repository.save(payment("payment-1", cardId = "card-1"))
        repository.save(payment("payment-2", cardId = "card-2"))
        repository.save(payment("payment-3", cardId = "card-1"))

        assertEquals(listOf("payment-1", "payment-3"), repository.getOf("card-1").map { it.id })
        assertEquals(listOf("payment-2"), repository.getOf("card-2").map { it.id })
        assertEquals(emptyList(), repository.getOf("card-3"))
    }

    @Test
    fun aDeleteRemovesOnlyThatPaymentAndAMissingIdChangesNothing() {
        val repository = newRepository()
        repository.save(payment("payment-1"))
        repository.save(payment("payment-2"))

        repository.delete("payment-1")
        repository.delete("payment-9")

        assertNull(repository.get("payment-1"))
        assertEquals(listOf("payment-2"), repository.getAll().map { it.id })
    }
}
