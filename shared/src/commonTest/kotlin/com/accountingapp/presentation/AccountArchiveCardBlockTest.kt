package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardWorld
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.card.errorOf
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The archive block of an account that a card uses (帳戶管理.md 封存規則, 帳戶管理-帳戶列表.md 情境 `點擊 archive icon` and
 * 封存 Dialog 情境; decision D-75): the tap on the archive icon and the confirm of the dialog, each in the order of its table.
 */
class AccountArchiveCardBlockTest {
    private val world = CardWorld()
    private val model = AccountListModel(
        world.accounts,
        BalanceService(world.accountRepository, InMemoryTransactionRepository(), InMemoryPointsRecordRepository()),
    )
    private val bound = world.current("活存 A")
    private val cash = world.cash("現金")
    private val points = world.points("點數 B")
    private val unrelated = world.fixedDeposit("定存")

    private fun blocked(name: String) =
        "封存失敗，此帳戶($name)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。"

    private fun addCard(
        name: String = "玉山",
        boundAccount: Account = bound,
        reward: Account? = null,
    ) = world.cards.create(
        CardDraft(
            name = name,
            boundAccountId = boundAccount.id,
            rewardRate = reward?.let { RewardRate.parse("1.5") },
            rewardAccountId = reward?.id,
        ),
    )

    // ---- 點擊 archive icon ----

    @Test
    fun tableRow1TheTapOnAnAccountThatNoActiveCardUsesGivesTheDialog() {
        addCard()

        assertEquals(ActionOutcome.Success(""), model.checkArchivable(unrelated.id))
        assertEquals(ActionOutcome.Success(""), model.checkArchivable(cash.id))
        assertFalse(world.accounts.get(unrelated.id)!!.archived)
    }

    @Test
    fun tableRow2TheTapOnTheBoundAccountOfAnActiveCardGivesTheBlockMessageAndWritesNothing() {
        addCard()

        assertEquals(ActionOutcome.Failure(blocked("活存 A")), model.checkArchivable(bound.id))
        assertFalse(world.accounts.get(bound.id)!!.archived)
    }

    @Test
    fun tableRow2TheTapOnACashRewardAccountOfAnActiveCardGivesTheBlockMessage() {
        addCard(reward = cash)

        assertEquals(ActionOutcome.Failure(blocked("現金")), model.checkArchivable(cash.id))
    }

    @Test
    fun tableRow2TheTapOnAPointsRewardAccountOfAnActiveCardGivesTheBlockMessage() {
        addCard(reward = points)

        assertEquals(ActionOutcome.Failure(blocked("點數 B")), model.checkArchivable(points.id))
    }

    @Test
    fun theBlockMessageIsExactlyTheTextOfTheSpecificationWithTheAccountName() {
        addCard()

        val outcome = model.checkArchivable(bound.id) as ActionOutcome.Failure

        assertEquals(
            "封存失敗，此帳戶(活存 A)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。",
            outcome.message,
        )
        assertFalse(outcome.retryable)
    }

    @Test
    fun tableRow3TheTapOnAnArchivedAccountGivesTheArchivedMessage() {
        world.accounts.archive(unrelated.id)

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(定存)已封存。"), model.checkArchivable(unrelated.id))
    }

    @Test
    fun theTapOnAnAccountThatDoesNotExistGivesTheMissingMessage() {
        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶已不存在。"), model.checkArchivable("account-404"))
    }

    @Test
    fun anArchivedAccountThatAnActiveCardStillNamesGivesTheArchivedMessageBeforeTheBlockMessage() {
        addCard()
        world.archiveAccount(bound)

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(活存 A)已封存。"), model.checkArchivable(bound.id))
    }

    // ---- 封存 Dialog 情境 ----

    @Test
    fun dialogRow1ConfirmOnAnAccountThatIsAlreadyArchivedGivesTheArchivedMessageAndClosesTheDialog() {
        world.accounts.archive(unrelated.id)

        val outcome = model.archive(unrelated.id)

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(定存)已封存。"), outcome)
        assertTrue(outcome.closesArchiveDialog)
    }

    @Test
    fun dialogRow2ConfirmOnTheBoundAccountOfAnActiveCardGivesTheBlockMessageAndClosesTheDialog() {
        addCard()

        val outcome = model.archive(bound.id)

        assertEquals(ActionOutcome.Failure(blocked("活存 A")), outcome)
        assertTrue(outcome.closesArchiveDialog)
        assertFalse(world.accounts.get(bound.id)!!.archived)
    }

    @Test
    fun dialogRow2ConfirmOnTheRewardAccountOfAnActiveCardGivesTheBlockMessage() {
        addCard(reward = points)

        assertEquals(ActionOutcome.Failure(blocked("點數 B")), model.archive(points.id))
        assertFalse(world.accounts.get(points.id)!!.archived)
    }

    @Test
    fun dialogRow2AnAccountThatIsArchivedAndStillNamedByAnActiveCardGivesTheArchivedMessageFirst() {
        addCard()
        world.archiveAccount(bound)

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(活存 A)已封存。"), model.archive(bound.id))
    }

    @Test
    fun dialogRow3AFailedWriteKeepsTheDialogOpenWithTheRetryMessage() {
        val failing = FailingSaveAccounts(InMemoryAccountRepository())
        val failingWorld = CardWorld(accountRepository = failing)
        val account = failingWorld.current("活存 F")
        failing.failSave = true
        val failingModel = AccountListModel(
            failingWorld.accounts,
            BalanceService(failing, InMemoryTransactionRepository(), InMemoryPointsRecordRepository()),
        )

        val outcome = failingModel.archive(account.id)

        assertEquals(ActionOutcome.Failure("封存失敗，請重新操作。", retryable = true), outcome)
        assertFalse(outcome.closesArchiveDialog)
    }

    @Test
    fun dialogRow4ConfirmOnAnAccountThatNoActiveCardUsesArchivesItAndClosesTheDialog() {
        addCard()

        val outcome = model.archive(unrelated.id)

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(定存)已封存。"), outcome)
        assertTrue(outcome.closesArchiveDialog)
        assertTrue(world.accounts.get(unrelated.id)!!.archived)
    }

    // ---- the account of an archived card, and the way out the message names ----

    @Test
    fun theAccountsOfAnArchivedCardCanBeArchived() {
        val card = addCard(reward = points)
        world.cards.archive(card.id)

        assertEquals(ActionOutcome.Success(""), model.checkArchivable(bound.id))
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存 A)已封存。"), model.archive(bound.id))
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(點數 B)已封存。"), model.archive(points.id))
    }

    @Test
    fun afterTheCardIsArchivedTheSameAccountThatWasBlockedCanBeArchived() {
        val card = addCard()
        assertEquals(ActionOutcome.Failure(blocked("活存 A")), model.archive(bound.id))

        world.cards.archive(card.id)

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存 A)已封存。"), model.archive(bound.id))
    }

    @Test
    fun afterTheCardMovesToAnotherBoundAccountTheOldAccountCanBeArchivedAndTheNewOneIsBlocked() {
        val card = addCard()
        val other = world.current("活存 C")

        world.cards.update(
            card.id,
            CardDraft(name = "玉山", boundAccountId = other.id),
        )

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存 A)已封存。"), model.archive(bound.id))
        assertEquals(ActionOutcome.Failure(blocked("活存 C")), model.archive(other.id))
    }

    @Test
    fun afterTheCardMovesToAnotherRewardAccountOrDropsTheRateTheOldRewardAccountCanBeArchived() {
        val card = addCard(reward = points)
        assertEquals(ActionOutcome.Failure(blocked("點數 B")), model.archive(points.id))

        world.cards.update(
            card.id,
            CardDraft(
                name = "玉山",
                boundAccountId = bound.id,
                rewardRate = RewardRate.parse("1"),
                rewardAccountId = cash.id,
            ),
        )
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(點數 B)已封存。"), model.archive(points.id))
        assertEquals(ActionOutcome.Failure(blocked("現金")), model.archive(cash.id))

        world.cards.update(card.id, CardDraft(name = "玉山", boundAccountId = bound.id))
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(現金)已封存。"), model.archive(cash.id))
    }

    @Test
    fun aRestoredCardBlocksItsAccountsAgain() {
        val card = addCard()
        world.cards.archive(card.id)
        world.cards.unarchive(card.id)

        assertEquals(ActionOutcome.Failure(blocked("活存 A")), model.archive(bound.id))
    }

    @Test
    fun anAccountThatOneActiveAndOneArchivedCardUseIsBlocked() {
        val archivedCard = addCard(name = "舊卡")
        world.cards.archive(archivedCard.id)
        addCard(name = "新卡")

        assertEquals(ActionOutcome.Failure(blocked("活存 A")), model.archive(bound.id))
    }

    @Test
    fun anAccountThatAnotherActiveCardAlsoUsesStaysBlockedWhenOneCardIsArchived() {
        val first = addCard(name = "卡A")
        addCard(name = "卡B", reward = bound)
        world.cards.archive(first.id)

        assertEquals(ActionOutcome.Failure(blocked("活存 A")), model.archive(bound.id))
    }

    // ---- the rule of the service under the screen logic ----

    @Test
    fun theServiceRefusesTheArchiveOfAnAccountThatAnActiveCardUsesWithTheDomainError() {
        addCard(reward = cash)

        assertEquals(DomainError.AccountUsedByCard, errorOf { world.accounts.archive(bound.id) })
        assertEquals(DomainError.AccountUsedByCard, errorOf { world.accounts.archive(cash.id) })
        assertFalse(world.accounts.get(bound.id)!!.archived)
        assertFalse(world.accounts.get(cash.id)!!.archived)
    }

    @Test
    fun theServiceChecksTheArchivedStateBeforeTheCardBlock() {
        addCard()
        world.archiveAccount(bound)

        assertEquals(DomainError.AccountArchived, errorOf { world.accounts.archive(bound.id) })
    }

    @Test
    fun theServiceTellsWhetherAnAccountIsUsedByAnActiveCard() {
        val card = addCard(reward = points)

        assertTrue(world.accounts.isUsedByActiveCard(bound.id))
        assertTrue(world.accounts.isUsedByActiveCard(points.id))
        assertFalse(world.accounts.isUsedByActiveCard(cash.id))
        world.cards.archive(card.id)
        assertFalse(world.accounts.isUsedByActiveCard(bound.id))
    }
}

/** An account repository whose save fails on demand, to show the failure of the write after the checks. */
private class FailingSaveAccounts(private val delegate: AccountRepository) : AccountRepository {
    var failSave = false

    override fun get(id: String) = delegate.get(id)
    override fun getAll() = delegate.getAll()
    override fun save(account: Account) {
        if (failSave) throw IllegalStateException("disk full")
        delegate.save(account)
    }
}
