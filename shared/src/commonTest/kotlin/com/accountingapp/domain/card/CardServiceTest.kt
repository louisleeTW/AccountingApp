package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The card (信用卡.md 信用卡的性質, 綁定帳戶與回饋帳戶, 結帳日與繳款截止日, 回饋; 信用卡-新增編輯.md 欄位說明; decisions
 * D-74, D-75, D-76, D-84, D-87, D-88): the values, the field rules, the order of the checks, archive and restore.
 */
class CardServiceTest {
    private val world = CardWorld()
    private val cards = world.cards
    private val bound = world.current("活存 A")
    private val reward = world.points("點數 B")

    private fun draft(
        name: String = "玉山",
        boundAccountId: String? = bound.id,
        closingDay: Int? = null,
        dueDay: Int? = null,
        rewardRate: RewardRate? = null,
        rewardAccountId: String? = null,
        initialUnpaid: Long = 0,
    ) = CardDraft(name, boundAccountId, closingDay, dueDay, rewardRate, rewardAccountId, initialUnpaid)

    // ---- the values of a card ----

    @Test
    fun aCardWithEveryFieldIsStoredWithItsValues() {
        val card = cards.create(world.fullDraft(bound, reward))

        assertEquals("玉山", card.name)
        assertEquals(bound.id, card.boundAccountId)
        assertEquals(31, card.closingDay)
        assertNull(card.dueDay)
        assertEquals(RewardRate.parse("1.5"), card.rewardRate)
        assertEquals(reward.id, card.rewardAccountId)
        assertEquals(2_000L, card.initialUnpaid)
        assertFalse(card.archived)
        assertEquals(card, cards.get(card.id))
    }

    @Test
    fun aCardWithOnlyTheRequiredFieldsHasNoDaysNoRateNoRewardAccountAndNoInitialUnpaid() {
        val card = cards.create(draft())

        assertNull(card.closingDay)
        assertNull(card.dueDay)
        assertNull(card.rewardRate)
        assertNull(card.rewardAccountId)
        assertEquals(0L, card.initialUnpaid)
        assertFalse(card.archived)
    }

    @Test
    fun aNewCardIsActiveAndEachCardGetsItsOwnId() {
        val first = cards.create(draft(name = "卡A"))
        val second = cards.create(draft(name = "卡B"))

        assertTrue(first.id != second.id)
        assertEquals(listOf("卡A", "卡B"), cards.list().map { it.name })
    }

    @Test
    fun aCardIsNotAnAccountAndAddsNoAccountToTheAccountList() {
        val before = world.accounts.list(includeArchived = true).map { it.id }

        cards.create(draft())

        assertEquals(before, world.accounts.list(includeArchived = true).map { it.id })
    }

    // ---- 名稱 ----

    @Test
    fun theNameIsTrimmedWhenTheCardIsSaved() {
        assertEquals("玉山", cards.create(draft(name = "  玉山 ")).name)
    }

    @Test
    fun aNameOfOnlySpacesCountsAsEmpty() {
        assertEquals(DomainError.NameRequired, errorOf { cards.create(draft(name = "   ")) })
        assertEquals(DomainError.NameRequired, errorOf { cards.create(draft(name = "")) })
    }

    @Test
    fun aNameOfTwentyCharactersIsAcceptedAndTwentyOneIsRefused() {
        assertEquals("一".repeat(20), cards.create(draft(name = "一".repeat(20))).name)
        assertEquals(DomainError.NameTooLong, errorOf { cards.create(draft(name = "二".repeat(21))) })
    }

    @Test
    fun theSpacesAroundTheNameAreNotCountedTowardTheLimit() {
        assertEquals("三".repeat(20), cards.create(draft(name = "  " + "三".repeat(20) + "  ")).name)
    }

    @Test
    fun aNameThatAnotherCardHasIsRefused() {
        cards.create(draft(name = "玉山"))

        assertEquals(DomainError.DuplicateName, errorOf { cards.create(draft(name = "玉山")) })
    }

    @Test
    fun theNameComparisonIgnoresTheSpacesAroundAndTheCaseOfEnglishLetters() {
        cards.create(draft(name = "Esun"))

        assertEquals(DomainError.DuplicateName, errorOf { cards.create(draft(name = " esun ")) })
        assertEquals(DomainError.DuplicateName, errorOf { cards.create(draft(name = "ESUN")) })
    }

    @Test
    fun anArchivedCardKeepsItsNameAndAnotherCardCannotTakeIt() {
        val card = cards.create(draft(name = "玉山"))
        cards.archive(card.id)

        assertEquals(DomainError.DuplicateName, errorOf { cards.create(draft(name = "玉山")) })
    }

    @Test
    fun aCardMayKeepItsOwnNameOnEditAndMayNotTakeTheNameOfAnotherCard() {
        val first = cards.create(draft(name = "卡A"))
        cards.create(draft(name = "卡B"))

        assertEquals("卡A", cards.update(first.id, draft(name = "卡A", closingDay = 5)).name)
        assertEquals(DomainError.DuplicateName, errorOf { cards.update(first.id, draft(name = "卡b")) })
        assertEquals("卡A", cards.get(first.id)!!.name)
    }

    @Test
    fun aCardMayHaveTheNameOfAnAccount() {
        assertEquals("活存 A", cards.create(draft(name = "活存 A")).name)
    }

    // ---- 綁定帳戶 ----

    @Test
    fun aCardWithoutABoundAccountIsRefused() {
        assertEquals(DomainError.CardBoundAccountRequired, errorOf { cards.create(draft(boundAccountId = null)) })
    }

    @Test
    fun theBoundAccountMustBeATwdCurrentAccount() {
        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = world.usdCurrent().id)) })
        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = world.fixedDeposit().id)) })
        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = world.cash().id)) })
        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = reward.id)) })
        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = "account-404")) })
    }

    @Test
    fun anArchivedBoundAccountIsRefused() {
        world.archiveAccount(bound)

        assertEquals(DomainError.CardBoundAccountArchived, errorOf { cards.create(draft()) })
    }

    @Test
    fun theKindOfTheBoundAccountIsCheckedBeforeItsArchivedState() {
        val archivedPoints = world.points("封存點數")
        world.archiveAccount(archivedPoints)

        assertEquals(DomainError.CardBoundAccountInvalid, errorOf { cards.create(draft(boundAccountId = archivedPoints.id)) })
    }

    // ---- 結帳日與繳款截止日 ----

    @Test
    fun theClosingDayAcceptsOneAndThirtyOneAndRefusesZeroAndThirtyTwo() {
        assertEquals(1, cards.create(draft(name = "卡A", closingDay = 1)).closingDay)
        assertEquals(31, cards.create(draft(name = "卡B", closingDay = 31)).closingDay)
        assertEquals(DomainError.ClosingDayOutOfRange, errorOf { cards.create(draft(name = "卡C", closingDay = 0)) })
        assertEquals(DomainError.ClosingDayOutOfRange, errorOf { cards.create(draft(name = "卡D", closingDay = 32)) })
        assertEquals(DomainError.ClosingDayOutOfRange, errorOf { cards.create(draft(name = "卡E", closingDay = -1)) })
    }

    @Test
    fun theDueDayAcceptsOneAndThirtyOneAndRefusesZeroAndThirtyTwoWhenThereIsAClosingDay() {
        assertEquals(1, cards.create(draft(name = "卡A", closingDay = 5, dueDay = 1)).dueDay)
        assertEquals(31, cards.create(draft(name = "卡B", closingDay = 5, dueDay = 31)).dueDay)
        assertEquals(DomainError.DueDayOutOfRange, errorOf { cards.create(draft(name = "卡C", closingDay = 5, dueDay = 0)) })
        assertEquals(DomainError.DueDayOutOfRange, errorOf { cards.create(draft(name = "卡D", closingDay = 5, dueDay = 32)) })
    }

    @Test
    fun aDueDayEarlierThanTheClosingDayIsAccepted() {
        val card = cards.create(draft(closingDay = 25, dueDay = 10))

        assertEquals(25, card.closingDay)
        assertEquals(10, card.dueDay)
    }

    @Test
    fun theDueDayIsNotSavedWhenThereIsNoClosingDayAndIsNotChecked() {
        val card = cards.create(draft(closingDay = null, dueDay = 99))

        assertNull(card.closingDay)
        assertNull(card.dueDay)
    }

    @Test
    fun anEditThatRemovesTheClosingDayRemovesTheDueDay() {
        val card = cards.create(draft(closingDay = 5, dueDay = 20))

        val edited = cards.update(card.id, draft(closingDay = null, dueDay = 20))

        assertNull(edited.closingDay)
        assertNull(edited.dueDay)
    }

    // ---- 回饋率與回饋帳戶 ----

    @Test
    fun aCardWithARateNeedsARewardAccount() {
        assertEquals(
            DomainError.CardRewardAccountRequired,
            errorOf { cards.create(draft(rewardRate = RewardRate.parse("1"), rewardAccountId = null)) },
        )
    }

    @Test
    fun theRewardAccountIsNotSavedWhenThereIsNoRateAndIsNotChecked() {
        val card = cards.create(draft(rewardRate = null, rewardAccountId = world.usdCurrent().id))

        assertNull(card.rewardRate)
        assertNull(card.rewardAccountId)
    }

    @Test
    fun anEditThatRemovesTheRateRemovesTheRewardAccount() {
        val card = cards.create(world.fullDraft(bound, reward))

        val edited = cards.update(card.id, draft(rewardRate = null, rewardAccountId = reward.id))

        assertNull(edited.rewardRate)
        assertNull(edited.rewardAccountId)
    }

    @Test
    fun aTwdAccountOfAnyTypeThatIsNotPointsCanBeACashRewardAccount() {
        val rate = RewardRate.parse("0.5")

        assertEquals(bound.id, cards.create(draft(name = "卡A", rewardRate = rate, rewardAccountId = bound.id)).rewardAccountId)
        val deposit = world.fixedDeposit()
        assertEquals(deposit.id, cards.create(draft(name = "卡B", rewardRate = rate, rewardAccountId = deposit.id)).rewardAccountId)
        val cash = world.cash()
        assertEquals(cash.id, cards.create(draft(name = "卡C", rewardRate = rate, rewardAccountId = cash.id)).rewardAccountId)
    }

    @Test
    fun anActivePointsAccountCanBeAPointsRewardAccount() {
        val card = cards.create(draft(rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id))

        assertEquals(reward.id, card.rewardAccountId)
    }

    @Test
    fun aForeignAccountAndAnUnknownAccountCannotBeTheRewardAccount() {
        val rate = RewardRate.parse("1")

        assertEquals(
            DomainError.CardRewardAccountInvalid,
            errorOf { cards.create(draft(name = "卡A", rewardRate = rate, rewardAccountId = world.usdCurrent().id)) },
        )
        assertEquals(
            DomainError.CardRewardAccountInvalid,
            errorOf { cards.create(draft(name = "卡B", rewardRate = rate, rewardAccountId = "account-404")) },
        )
    }

    @Test
    fun anArchivedRewardAccountIsRefused() {
        val cash = world.cash()
        world.archiveAccount(cash)
        world.archiveAccount(reward)
        val rate = RewardRate.parse("1")

        assertEquals(DomainError.CardRewardAccountArchived, errorOf { cards.create(draft(name = "卡A", rewardRate = rate, rewardAccountId = cash.id)) })
        assertEquals(DomainError.CardRewardAccountArchived, errorOf { cards.create(draft(name = "卡B", rewardRate = rate, rewardAccountId = reward.id)) })
    }

    @Test
    fun theKindOfTheRewardAccountIsCheckedBeforeItsArchivedState() {
        val archivedUsd = world.usdCurrent("封存美元")
        world.archiveAccount(archivedUsd)

        assertEquals(
            DomainError.CardRewardAccountInvalid,
            errorOf { cards.create(draft(rewardRate = RewardRate.parse("1"), rewardAccountId = archivedUsd.id)) },
        )
    }

    // ---- 初始未繳金額 ----

    @Test
    fun theInitialUnpaidAmountAcceptsZeroAndNineHundredNinetyNineMillion() {
        assertEquals(0L, cards.create(draft(name = "卡A", initialUnpaid = 0)).initialUnpaid)
        assertEquals(999_999_999L, cards.create(draft(name = "卡B", initialUnpaid = 999_999_999)).initialUnpaid)
    }

    @Test
    fun theInitialUnpaidAmountBelowZeroOrAboveTheLimitIsRefused() {
        assertEquals(DomainError.InitialUnpaidOutOfRange, errorOf { cards.create(draft(name = "卡A", initialUnpaid = -1)) })
        assertEquals(DomainError.InitialUnpaidOutOfRange, errorOf { cards.create(draft(name = "卡B", initialUnpaid = 1_000_000_000)) })
    }

    // ---- the order of the checks ----

    @Test
    fun theNameIsCheckedBeforeEveryOtherField() {
        assertEquals(
            DomainError.NameRequired,
            errorOf { cards.create(draft(name = " ", boundAccountId = null, closingDay = 0, initialUnpaid = -1)) },
        )
    }

    @Test
    fun theFieldChecksRunInTheOrderClosingDayDueDayInitialUnpaidThenTheAccounts() {
        assertEquals(DomainError.ClosingDayOutOfRange, errorOf { cards.create(draft(closingDay = 0, dueDay = 0, initialUnpaid = -1, boundAccountId = null)) })
        assertEquals(DomainError.DueDayOutOfRange, errorOf { cards.create(draft(closingDay = 5, dueDay = 0, initialUnpaid = -1, boundAccountId = null)) })
        assertEquals(DomainError.InitialUnpaidOutOfRange, errorOf { cards.create(draft(initialUnpaid = -1, boundAccountId = null)) })
    }

    @Test
    fun theBoundAccountIsCheckedBeforeTheRewardAccount() {
        val rate = RewardRate.parse("1")

        assertEquals(DomainError.CardBoundAccountRequired, errorOf { cards.create(draft(boundAccountId = null, rewardRate = rate, rewardAccountId = null)) })
        assertEquals(DomainError.CardRewardAccountRequired, errorOf { cards.create(draft(rewardRate = rate, rewardAccountId = null)) })
        world.archiveAccount(bound)
        world.archiveAccount(reward)
        assertEquals(DomainError.CardBoundAccountArchived, errorOf { cards.create(draft(rewardRate = rate, rewardAccountId = reward.id)) })
    }

    @Test
    fun aMissingRewardAccountIsReportedBeforeTheStateOfTheBoundAccount() {
        val rate = RewardRate.parse("1")

        world.archiveAccount(bound)
        assertEquals(DomainError.CardRewardAccountRequired, errorOf { cards.create(draft(rewardRate = rate, rewardAccountId = null)) })
        assertEquals(
            DomainError.CardRewardAccountRequired,
            errorOf { cards.create(draft(boundAccountId = world.cash().id, rewardRate = rate, rewardAccountId = null)) },
        )
    }

    @Test
    fun anArchivedAccountIsReportedBeforeADuplicateName() {
        cards.create(draft(name = "玉山"))
        world.archiveAccount(bound)

        assertEquals(DomainError.CardBoundAccountArchived, errorOf { cards.create(draft(name = "玉山")) })
    }

    @Test
    fun anArchivedRewardAccountIsReportedBeforeADuplicateName() {
        cards.create(draft(name = "玉山"))
        world.archiveAccount(reward)

        assertEquals(
            DomainError.CardRewardAccountArchived,
            errorOf { cards.create(draft(name = "玉山", rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id)) },
        )
    }

    @Test
    fun aDuplicateNameIsReportedWhenTheAccountsAreFine() {
        cards.create(draft(name = "玉山"))

        assertEquals(DomainError.DuplicateName, errorOf { cards.create(draft(name = "玉山", rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id)) })
    }

    @Test
    fun aRefusedCreateStoresNothing() {
        errorOf { cards.create(draft(closingDay = 0)) }

        assertTrue(cards.list(includeArchived = true).isEmpty())
    }

    // ---- edit ----

    @Test
    fun anEditChangesEveryFieldAndKeepsTheIdAndTheActiveState() {
        val card = cards.create(world.fullDraft(bound, reward))
        val other = world.current("活存 C")
        val cash = world.cash("現金")

        val edited = cards.update(
            card.id,
            CardDraft("國泰", other.id, closingDay = 5, dueDay = 20, rewardRate = RewardRate.parse("0.5"), rewardAccountId = cash.id, initialUnpaid = 100),
        )

        assertEquals(card.id, edited.id)
        assertEquals("國泰", edited.name)
        assertEquals(other.id, edited.boundAccountId)
        assertEquals(5, edited.closingDay)
        assertEquals(20, edited.dueDay)
        assertEquals(RewardRate.parse("0.5"), edited.rewardRate)
        assertEquals(cash.id, edited.rewardAccountId)
        assertEquals(100L, edited.initialUnpaid)
        assertFalse(edited.archived)
        assertEquals(edited, cards.get(card.id))
        assertEquals(1, cards.list(includeArchived = true).size)
    }

    @Test
    fun anEditOfOneCardLeavesEveryValueOfAnotherStoredCardUnchanged() {
        val first = cards.create(world.fullDraft(bound, reward, "卡A"))
        val second = cards.create(
            CardDraft("卡B", world.current("活存 D").id, closingDay = 10, dueDay = 25, rewardRate = RewardRate.parse("2"), rewardAccountId = reward.id, initialUnpaid = 700),
        )
        val secondBefore = cards.get(second.id)!!

        cards.update(first.id, CardDraft("卡C", world.current("活存 C").id, closingDay = 5, dueDay = 20, rewardRate = null, rewardAccountId = null, initialUnpaid = 100))

        assertEquals(secondBefore, cards.get(second.id))
        assertEquals(2, cards.list(includeArchived = true).size)
    }

    @Test
    fun aCardThatDoesNotExistCannotBeEdited() {
        assertEquals(DomainError.CardNotFound, errorOf { cards.update("card-404", draft()) })
    }

    @Test
    fun anArchivedCardCannotBeEditedAndTheStateIsCheckedBeforeTheFields() {
        val card = cards.create(draft())
        cards.archive(card.id)

        assertEquals(DomainError.CardArchived, errorOf { cards.update(card.id, draft(name = " ", closingDay = 0)) })
        assertEquals("玉山", cards.get(card.id)!!.name)
    }

    @Test
    fun aRefusedEditKeepsTheStoredCard() {
        val card = cards.create(world.fullDraft(bound, reward))

        errorOf { cards.update(card.id, draft(name = "新名稱", initialUnpaid = -5)) }

        assertEquals(card, cards.get(card.id))
    }

    @Test
    fun aChangeOfTheBoundAccountIsStoredAndTheOldAccountIsNoLongerUsedByTheCard() {
        val card = cards.create(draft())
        val other = world.current("活存 C")

        cards.update(card.id, draft(boundAccountId = other.id))

        assertEquals(other.id, cards.get(card.id)!!.boundAccountId)
    }

    // ---- archive and restore ----

    @Test
    fun anActiveCardIsArchivedAndKeepsEveryValue() {
        val card = cards.create(world.fullDraft(bound, reward))

        val archived = cards.archive(card.id)

        assertTrue(archived.archived)
        assertEquals(card.copy(archived = true), cards.get(card.id))
    }

    @Test
    fun aCardThatDoesNotExistCannotBeArchivedOrRestored() {
        assertEquals(DomainError.CardNotFound, errorOf { cards.archive("card-404") })
        assertEquals(DomainError.CardNotFound, errorOf { cards.unarchive("card-404") })
    }

    @Test
    fun aCardThatIsAlreadyArchivedCannotBeArchivedAgain() {
        val card = cards.create(draft())
        cards.archive(card.id)

        assertEquals(DomainError.CardArchived, errorOf { cards.archive(card.id) })
    }

    @Test
    fun anArchivedCardIsRestoredWhenItsAccountsAreActive() {
        val card = cards.create(world.fullDraft(bound, reward))
        cards.archive(card.id)

        val restored = cards.unarchive(card.id)

        assertFalse(restored.archived)
        assertEquals(card, cards.get(card.id))
    }

    @Test
    fun aCardThatIsAlreadyActiveCannotBeRestored() {
        val card = cards.create(draft())

        assertEquals(DomainError.CardNotArchived, errorOf { cards.unarchive(card.id) })
    }

    @Test
    fun anActiveCardWhoseAccountsAreArchivedIsRefusedAsAlreadyActiveAndStaysActive() {
        val card = cards.create(world.fullDraft(bound, reward))
        world.archiveAccount(bound)

        assertEquals(DomainError.CardNotArchived, errorOf { cards.unarchive(card.id) })
        world.archiveAccount(reward)
        assertEquals(DomainError.CardNotArchived, errorOf { cards.unarchive(card.id) })
        assertEquals(card, cards.get(card.id))
        assertFalse(cards.get(card.id)!!.archived)
    }

    @Test
    fun aCardWhoseBoundAccountIsArchivedCannotBeRestored() {
        val card = cards.create(draft())
        cards.archive(card.id)
        world.archiveAccount(bound)

        assertEquals(DomainError.CardBoundAccountArchived, errorOf { cards.unarchive(card.id) })
        assertTrue(cards.get(card.id)!!.archived)
    }

    @Test
    fun aCardWhoseRewardAccountIsArchivedCannotBeRestored() {
        val card = cards.create(world.fullDraft(bound, reward))
        cards.archive(card.id)
        world.archiveAccount(reward)

        assertEquals(DomainError.CardRewardAccountArchived, errorOf { cards.unarchive(card.id) })
        assertTrue(cards.get(card.id)!!.archived)
    }

    @Test
    fun theCashRewardAccountOfACardThatIsArchivedAlsoBlocksTheRestore() {
        val cash = world.cash()
        val card = cards.create(draft(rewardRate = RewardRate.parse("1"), rewardAccountId = cash.id))
        cards.archive(card.id)
        world.archiveAccount(cash)

        assertEquals(DomainError.CardRewardAccountArchived, errorOf { cards.unarchive(card.id) })
    }

    @Test
    fun theRestoreChecksTheStateThenTheBoundAccountThenTheRewardAccount() {
        val card = cards.create(world.fullDraft(bound, reward))
        assertEquals(DomainError.CardNotArchived, errorOf { cards.unarchive(card.id) })
        cards.archive(card.id)
        world.archiveAccount(bound)
        world.archiveAccount(reward)

        assertEquals(DomainError.CardBoundAccountArchived, errorOf { cards.unarchive(card.id) })
        world.restoreAccount(bound)
        assertEquals(DomainError.CardRewardAccountArchived, errorOf { cards.unarchive(card.id) })
        world.restoreAccount(reward)
        assertFalse(cards.unarchive(card.id).archived)
    }

    @Test
    fun aCardWithoutARewardAccountIsNotBlockedByAnArchivedAccountThatItDoesNotUse() {
        val card = cards.create(draft())
        cards.archive(card.id)
        world.archiveAccount(reward)

        assertFalse(cards.unarchive(card.id).archived)
    }

    @Test
    fun aFailingBeforeUnarchiveHookLeavesTheCardArchivedAndSavesNothing() {
        val hooked = CardService(world.cardRepository, world.accountRepository, beforeUnarchive = { error("skip failed") })
        val card = cards.create(draft())
        cards.archive(card.id)

        assertFailsWith<IllegalStateException> { hooked.unarchive(card.id) }

        assertTrue(cards.get(card.id)!!.archived)
    }

    @Test
    fun theBeforeUnarchiveHookRunsOnlyAfterTheChecksPassAndGetsTheCardId() {
        val calls = mutableListOf<String>()
        val hooked = CardService(world.cardRepository, world.accountRepository, beforeUnarchive = { calls += it })
        val card = cards.create(draft())

        assertEquals(DomainError.CardNotArchived, errorOf { hooked.unarchive(card.id) })
        assertEquals(DomainError.CardNotFound, errorOf { hooked.unarchive("card-404") })
        assertEquals(emptyList(), calls)
        hooked.archive(card.id)
        hooked.unarchive(card.id)
        assertEquals(listOf(card.id), calls)
    }

    @Test
    fun theBeforeUnarchiveHookDoesNotRunWhenTheBoundOrTheRewardAccountIsArchived() {
        val calls = mutableListOf<String>()
        val hooked = CardService(world.cardRepository, world.accountRepository, beforeUnarchive = { calls += it })
        val card = cards.create(world.fullDraft(bound, reward))
        cards.archive(card.id)
        world.archiveAccount(reward)

        assertEquals(DomainError.CardRewardAccountArchived, errorOf { hooked.unarchive(card.id) })
        assertEquals(emptyList(), calls)
        world.archiveAccount(bound)
        assertEquals(DomainError.CardBoundAccountArchived, errorOf { hooked.unarchive(card.id) })
        assertEquals(emptyList(), calls)
        world.restoreAccount(bound)
        world.restoreAccount(reward)
        hooked.unarchive(card.id)
        assertEquals(listOf(card.id), calls)
    }

    // ---- list ----

    @Test
    fun theListHasTheActiveCardsFirstThenTheArchivedOnesWhenRequestedEachByNameIgnoringCase() {
        cards.create(draft(name = "b卡"))
        val z = cards.create(draft(name = "Z卡"))
        cards.create(draft(name = "C卡"))
        val a = cards.create(draft(name = "a卡"))
        cards.archive(z.id)
        cards.archive(a.id)

        assertEquals(listOf("b卡", "C卡"), cards.list().map { it.name })
        assertEquals(listOf("b卡", "C卡", "a卡", "Z卡"), cards.list(includeArchived = true).map { it.name })
        assertEquals(listOf(false, false, true, true), cards.list(includeArchived = true).map { it.archived })
    }

    @Test
    fun aCardThatDoesNotExistIsNull() {
        assertNull(cards.get("card-404"))
    }
}
