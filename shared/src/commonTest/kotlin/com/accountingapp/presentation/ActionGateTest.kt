package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ActionGateTest {
    private val gate = ActionGate()
    private val accountRepo = InMemoryAccountRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountListModel(accounts, BalanceService(accountRepo, InMemoryTransactionRepository(), InMemoryPointsRecordRepository()))

    /** What a screen does for one tap: ignore it when the gate says no, else run the action and report the outcome. */
    private fun tap(action: () -> ActionOutcome): ActionOutcome? {
        if (!gate.tryStart()) return null
        return action().also { gate.finish(it) }
    }

    @Test
    fun aTapWhileAnActionRunsStartsNothing() {
        assertTrue(gate.tryStart())

        assertFalse(gate.tryStart())
    }

    @Test
    fun aTapAfterASuccessAndBeforeTheScreenShowsTheNewStateStartsNothing() {
        gate.tryStart()
        gate.finish(ActionOutcome.Success("ok"))

        assertFalse(gate.tryStart())
    }

    @Test
    fun aTapAfterAStateFailureAndBeforeTheScreenShowsTheNewStateStartsNothing() {
        gate.tryStart()
        gate.finish(ActionOutcome.Failure("already archived", retryable = false))

        assertFalse(gate.tryStart())
    }

    @Test
    fun theNextActionIsAllowedWhenTheScreenShowsTheNewState() {
        gate.tryStart()
        gate.finish(ActionOutcome.Success("ok"))

        gate.screenShowsNewState()

        assertTrue(gate.tryStart())
    }

    @Test
    fun aFailedSaveThatCanBeTriedAgainAllowsTheNextTapAtOnce() {
        gate.tryStart()
        gate.finish(ActionOutcome.Failure("save failed", retryable = true))

        assertTrue(gate.tryStart())
    }

    @Test
    fun aReloadThatEndsWhileAnActionRunsDoesNotAllowAnotherTap() {
        gate.tryStart()

        gate.screenShowsNewState()

        assertFalse(gate.tryStart())
    }

    @Test
    fun aReloadWithNoActionChangesNothing() {
        gate.screenShowsNewState()

        assertTrue(gate.tryStart())
        assertFalse(gate.tryStart())
    }

    @Test
    fun twoTapsOnConfirmGiveOneArchiveAndOneMessage() {
        val wallet = accounts.create("零錢包", AccountType.CASH, 100)

        val outcomes = listOfNotNull(tap { model.archive(wallet.id) }, tap { model.archive(wallet.id) })

        assertEquals(listOf<ActionOutcome>(ActionOutcome.Success("封存成功，此帳戶(零錢包)已封存。")), outcomes)
        assertTrue(accounts.get(wallet.id)!!.archived)
    }

    @Test
    fun twoTapsOnRestoreGiveOneRestoreAndOneMessage() {
        val old = accounts.create("舊薪轉戶", AccountType.CURRENT, 100)
        accounts.archive(old.id)

        val outcomes = listOfNotNull(tap { model.unarchive(old.id) }, tap { model.unarchive(old.id) })

        assertEquals(listOf<ActionOutcome>(ActionOutcome.Success("還原成功，此帳戶(舊薪轉戶)已還原。")), outcomes)
    }

    @Test
    fun aRealStateFailureIsStillShownOnceForTheFirstTap() {
        val wallet = accounts.create("零錢包", AccountType.CASH, 100)
        accounts.archive(wallet.id)

        val outcomes = listOfNotNull(tap { model.archive(wallet.id) }, tap { model.archive(wallet.id) })

        assertEquals(listOf<ActionOutcome>(ActionOutcome.Failure("封存失敗，此帳戶(零錢包)已封存。")), outcomes)
    }

    @Test
    fun afterTheScreenShowsTheNewStateTheNextActionRuns() {
        val a = accounts.create("甲", AccountType.CASH, 100)
        val b = accounts.create("乙", AccountType.CASH, 100)
        tap { model.archive(a.id) }
        gate.screenShowsNewState()

        val second = tap { model.archive(b.id) }

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(乙)已封存。"), second)
    }
}
