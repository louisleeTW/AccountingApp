package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 信用卡.md 繳款 and 信用卡-繳款.md: what a payment is, which card and which account it takes, and the order of the checks. */
class CardPaymentServiceTest {
    private val world = CardRecordWorld()
    private val bank = world.current("活存", 10_000)
    private val cardA = world.card(bank, "卡A")
    private val day = CalendarDate(2026, 11, 15)

    private fun draft(amount: Long = 2_000, accountId: String? = bank.id, date: CalendarDate = day, note: String = "") =
        CardPaymentDraft(amount = amount, date = date, accountId = accountId, note = note)

    // ---- the values of a payment ----

    @Test
    fun aPaymentKeepsTheCardTheAmountTheDateTheDeductAccountAndTheNote() {
        val payment = world.payments.add(cardA.id, draft(2_000, bank.id, day, "11 月帳單"))

        assertEquals(
            CardPayment(
                id = "payment-1", cardId = cardA.id, amount = 2_000, date = day, accountId = bank.id, note = "11 月帳單",
                createdOrder = 1, savedAt = 5_000,
            ),
            payment,
        )
        assertEquals(payment, world.paymentRepository.get(payment.id))
    }

    @Test
    fun theIdAndTheCreationOrderOfEachPaymentFollowTheStoredOnesAndEachSaveIsLaterThanTheOneBeforeWhenTheClockStandsStill() {
        val first = world.payments.add(cardA.id, draft(100))
        val second = world.payments.add(cardA.id, draft(200))

        assertEquals(listOf("payment-1", "payment-2"), listOf(first.id, second.id))
        assertEquals(listOf(1L, 2L), listOf(first.createdOrder, second.createdOrder))
        assertTrue(second.savedAt > first.savedAt)
    }

    @Test
    fun theAmountIsAtLeast1AndAtMost999999999() {
        for (amount in listOf(0L, -1L, 1_000_000_000L, Long.MAX_VALUE)) {
            assertEquals(DomainError.AmountOutOfRange, errorOf { world.payments.add(cardA.id, draft(amount)) }, "$amount")
        }
        assertEquals(1L, world.payments.add(cardA.id, draft(1)).amount)
        assertEquals(999_999_999L, world.payments.add(cardA.id, draft(999_999_999)).amount)
        assertEquals(2, world.paymentRepository.getAll().size)
    }

    @Test
    fun paymentsOf1And999999999LeaveTheBalanceAtMinus999990000AndTheUnpaidAmountAtMinus1000000000() {
        world.payments.add(cardA.id, draft(1))
        world.payments.add(cardA.id, draft(999_999_999))

        assertEquals(-999_990_000, world.balances.balanceOf(bank.id))
        assertEquals(-1_000_000_000, world.unpaidOf(cardA))
    }

    @Test
    fun aPaymentCanBeLargerThanTheUnpaidAmount() {
        world.addCardExpense(cardA, bank, 100)

        val payment = world.payments.add(cardA.id, draft(5_000))

        assertEquals(5_000L, payment.amount)
        assertEquals(-4_900, world.unpaidOf(cardA))
    }

    @Test
    fun theNoteIsAtMost100CharactersAndTheHundredAndFirstIsRefused() {
        assertEquals(100, world.payments.add(cardA.id, draft(note = "字".repeat(100))).note.length)
        assertEquals(DomainError.NoteTooLong, errorOf { world.payments.add(cardA.id, draft(note = "字".repeat(101))) })
        assertEquals(1, world.paymentRepository.getAll().size)
    }

    @Test
    fun theNoteIsOptionalAndAnyDateIsAcceptedAlsoALongPastAndAFutureDate() {
        val past = world.payments.add(cardA.id, draft(date = CalendarDate(1999, 1, 1)))
        val future = world.payments.add(cardA.id, draft(date = CalendarDate(2099, 12, 31)))

        assertEquals("", past.note)
        assertEquals(CalendarDate(1999, 1, 1), past.date)
        assertEquals(CalendarDate(2099, 12, 31), future.date)
    }

    // ---- the deduct account ----

    @Test
    fun aCurrentAccountAFixedDepositAndACashAccountInTwdAreDeductAccounts() {
        val deposit = world.accounts.create("定存", AccountType.FIXED_DEPOSIT, 5_000)
        val cash = world.cash("現金", 700)

        assertEquals(bank.id, world.payments.add(cardA.id, draft(accountId = bank.id)).accountId)
        assertEquals(deposit.id, world.payments.add(cardA.id, draft(accountId = deposit.id)).accountId)
        assertEquals(cash.id, world.payments.add(cardA.id, draft(accountId = cash.id)).accountId)
    }

    @Test
    fun aPointsAccountAndAForeignAccountAreNotDeductAccounts() {
        val points = world.points("點數")
        val usd = world.usd("美元")

        assertEquals(DomainError.PaymentAccountInvalid, errorOf { world.payments.add(cardA.id, draft(accountId = points.id)) })
        assertEquals(DomainError.PaymentAccountInvalid, errorOf { world.payments.add(cardA.id, draft(accountId = usd.id)) })
        assertTrue(world.paymentRepository.getAll().isEmpty())
    }

    @Test
    fun noAccountAnAccountThatDoesNotExistAndAnArchivedAccountAreRefused() {
        val archived = world.cash("舊現金")
        world.archiveAccount(archived)

        assertEquals(DomainError.AccountRequired, errorOf { world.payments.add(cardA.id, draft(accountId = null)) })
        assertEquals(DomainError.AccountNotFound, errorOf { world.payments.add(cardA.id, draft(accountId = "account-99")) })
        assertEquals(DomainError.AccountArchived, errorOf { world.payments.add(cardA.id, draft(accountId = archived.id)) })
    }

    @Test
    fun theKindOfTheAccountIsCheckedBeforeItsArchivedState() {
        val archivedUsd = world.usd("舊美元")
        world.archiveAccount(archivedUsd)

        assertEquals(DomainError.PaymentAccountInvalid, errorOf { world.payments.add(cardA.id, draft(accountId = archivedUsd.id)) })
    }

    // ---- the card ----

    @Test
    fun aPaymentCanBeAddedOnlyForAnActiveCard() {
        world.archiveCard(cardA)

        assertEquals(DomainError.CardArchived, errorOf { world.payments.add(cardA.id, draft()) })
        assertEquals(DomainError.CardNotFound, errorOf { world.payments.add("card-99", draft()) })
        assertTrue(world.paymentRepository.getAll().isEmpty())
    }

    @Test
    fun aPaymentOfAnArchivedCardCanBeEditedAndDeleted() {
        val payment = world.payments.add(cardA.id, draft(2_000))
        world.archiveCard(cardA)

        val edited = world.payments.edit(payment.id, draft(1_500))
        world.payments.delete(payment.id)

        assertEquals(1_500L, edited.amount)
        assertNull(world.paymentRepository.get(payment.id))
    }

    // ---- edit and delete ----

    @Test
    fun anEditChangesTheAmountTheDateTheAccountAndTheNoteButNotTheCardTheIdAndTheCreationOrder() {
        val cash = world.cash("現金", 500)
        val payment = world.payments.add(cardA.id, draft(2_000, bank.id, day, "舊"))

        val edited = world.payments.edit(payment.id, draft(1_000, cash.id, CalendarDate(2026, 12, 1), "新"))

        assertEquals(payment.copy(amount = 1_000, accountId = cash.id, date = CalendarDate(2026, 12, 1), note = "新", savedAt = edited.savedAt), edited)
        assertTrue(edited.savedAt > payment.savedAt)
        assertEquals(edited, world.paymentRepository.get(payment.id))
    }

    @Test
    fun anEditAppliesTheLimitsOfTheAmountAndTheNote() {
        val payment = world.payments.add(cardA.id, draft(2_000))

        assertEquals(DomainError.AmountOutOfRange, errorOf { world.payments.edit(payment.id, draft(0)) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.payments.edit(payment.id, draft(1_000_000_000)) })
        assertEquals(DomainError.NoteTooLong, errorOf { world.payments.edit(payment.id, draft(note = "字".repeat(101))) })
        assertEquals(payment, world.paymentRepository.get(payment.id))
    }

    @Test
    fun anEditCanKeepTheDeductAccountThatIsArchivedNowButNotChooseAnotherArchivedAccount() {
        val oldCash = world.cash("舊現金", 500)
        val otherOld = world.cash("另一舊現金", 500)
        val payment = world.payments.add(cardA.id, draft(2_000, oldCash.id))
        world.archiveAccount(oldCash)
        world.archiveAccount(otherOld)

        val edited = world.payments.edit(payment.id, draft(1_000, oldCash.id))

        assertEquals(oldCash.id, edited.accountId)
        assertEquals(DomainError.AccountArchived, errorOf { world.payments.edit(payment.id, draft(1_000, otherOld.id)) })
        assertEquals(1_000L, world.paymentRepository.get(payment.id)!!.amount)
    }

    @Test
    fun anArchivedDeductAccountThatWasLeftCanNotBeChosenAgain() {
        val oldCash = world.cash("舊現金", 500)
        val payment = world.payments.add(cardA.id, draft(2_000, oldCash.id))
        world.archiveAccount(oldCash)
        world.payments.edit(payment.id, draft(2_000, bank.id))

        assertEquals(DomainError.AccountArchived, errorOf { world.payments.edit(payment.id, draft(2_000, oldCash.id)) })
    }

    @Test
    fun anEditOrADeleteOfAPaymentThatDoesNotExistIsRefused() {
        assertEquals(DomainError.PaymentNotFound, errorOf { world.payments.edit("payment-9", draft()) })
        assertEquals(DomainError.PaymentNotFound, errorOf { world.payments.delete("payment-9") })
    }

    @Test
    fun aDeleteRemovesTheOnePaymentAndGivesTheUnpaidAmountAndTheBalanceBack() {
        world.addCardExpense(cardA, bank, 3_000)
        val keep = world.payments.add(cardA.id, draft(100))
        val gone = world.payments.add(cardA.id, draft(2_000))
        assertEquals(900, world.unpaidOf(cardA))

        world.payments.delete(gone.id)

        assertEquals(listOf(keep.id), world.paymentRepository.getAll().map { it.id })
        assertEquals(2_900, world.unpaidOf(cardA))
        assertEquals(9_900, world.balances.balanceOf(bank.id))
    }

    @Test
    fun aListGivesThePaymentsOfOneCardOnly() {
        val cardB = world.card(bank, "卡B")
        val onA = world.payments.add(cardA.id, draft(100))
        world.payments.add(cardB.id, draft(200))

        assertEquals(listOf(onA.id), world.payments.list(cardA.id).map { it.id })
        assertEquals(onA, world.payments.get(onA.id))
        assertNull(world.payments.get("payment-9"))
    }

    // ---- the order of the checks ----

    @Test
    fun theCardThatDoesNotExistIsCheckedBeforeEverythingElseOfAnAdd() {
        val everythingWrong = draft(0, accountId = null, note = "字".repeat(101))

        assertEquals(DomainError.CardNotFound, errorOf { world.payments.add("card-99", everythingWrong) })
    }

    @Test
    fun theCardThatIsArchivedIsCheckedBeforeTheAmountTheNoteAndTheAccount() {
        world.archiveCard(cardA)
        val everythingWrong = draft(0, accountId = null, note = "字".repeat(101))

        assertEquals(DomainError.CardArchived, errorOf { world.payments.add(cardA.id, everythingWrong) })
    }

    @Test
    fun theAmountIsCheckedBeforeTheNoteAndTheAccount() {
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.payments.add(cardA.id, draft(0, accountId = null, note = "字".repeat(101))) })
    }

    @Test
    fun theNoteIsCheckedBeforeTheAccount() {
        assertEquals(DomainError.NoteTooLong, errorOf { world.payments.add(cardA.id, draft(accountId = null, note = "字".repeat(101))) })
    }

    @Test
    fun thePaymentThatDoesNotExistIsCheckedBeforeTheValuesOfAnEdit() {
        assertEquals(DomainError.PaymentNotFound, errorOf { world.payments.edit("payment-9", draft(0, accountId = null)) })
    }

    @Test
    fun theCheckOfADraftIsTheCheckOfAnAddAndTheCheckOfAnEditKeepsTheArchivedCardOfThePayment() {
        val payment = world.payments.add(cardA.id, draft(2_000))
        world.archiveCard(cardA)

        world.payments.check(cardA.id, draft(), original = payment)

        assertEquals(DomainError.CardArchived, errorOf { world.payments.check(cardA.id, draft()) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.payments.check(cardA.id, draft(0), original = payment) })
    }
}
