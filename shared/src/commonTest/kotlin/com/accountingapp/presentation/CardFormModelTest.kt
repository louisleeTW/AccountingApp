package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardWorld
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The add and edit form of a credit card (信用卡-新增編輯.md, headings 欄位說明, 情境, 捨棄變更 Dialog; decisions D-76, D-87,
 * D-88). The card records, the payments and the rewards are other subtasks.
 */
class CardFormModelTest {
    private val flakyCards = CardFormFlakyCards(InMemoryCardRepository())
    private val flakyAccounts = CardFormFlakyAccounts(InMemoryAccountRepository())
    private val world = CardWorld(flakyCards, flakyAccounts)
    private val bound = world.current("活存 A")
    private val reward = world.points("點數 B")

    private fun newModel(editId: String? = null) = CardFormModel(world.cards, world.accounts, editId)

    /** The form as the screen opens it: the card read (edit) and the options read, both finished. */
    private fun ready(editId: String? = null): CardFormModel = readyIn(world, editId)

    /** The same as [ready] over the services of another world. */
    private fun readyIn(source: CardWorld, editId: String? = null): CardFormModel {
        val model = CardFormModel(source.cards, source.accounts, editId)
        model.open()
        if (editId != null) assertNull(model.finishCardRead(model.readCard()))
        model.finishOptionsRead(model.readOptions())
        return model
    }

    private fun CardFormModel.fillRequired(name: String = "玉山", boundId: String = bound.id) {
        setName(name)
        selectBoundAccount(boundId)
    }

    private fun saveOf(model: CardFormModel): CardSaveOutcome {
        val request = assertNotNull(model.beginSave())
        return model.finishSave(model.performSave(request))
    }

    private fun storedCard(): Card = world.cards.list(includeArchived = true).single()

    // ---- titles and fixed texts ----

    @Test
    fun theTitleIsAddForANewCardAndEditForAnExistingOne() {
        assertEquals("新增信用卡", CardFormModel.titleFor(null))
        assertEquals("編輯信用卡", CardFormModel.titleFor("card-1"))
        assertEquals("新增信用卡", newModel().title)
        assertEquals("編輯信用卡", newModel("card-1").title)
    }

    @Test
    fun theLabelsPlaceholdersAndButtonTextsAreTheTextsOfTheFieldTable() {
        assertEquals("名稱 *", CardFormTexts.NAME_LABEL)
        assertEquals("請輸入信用卡名稱", CardFormTexts.NAME_PLACEHOLDER)
        assertEquals("綁定帳戶 *", CardFormTexts.BOUND_ACCOUNT_LABEL)
        assertEquals("請選擇綁定帳戶", CardFormTexts.BOUND_ACCOUNT_PLACEHOLDER)
        assertEquals("結帳日", CardFormTexts.CLOSING_DAY_LABEL)
        assertEquals("選填，1 至 31", CardFormTexts.CLOSING_DAY_PLACEHOLDER)
        assertEquals("繳款截止日", CardFormTexts.DUE_DAY_LABEL)
        assertEquals("選填，1 至 31", CardFormTexts.DUE_DAY_PLACEHOLDER)
        assertEquals("回饋率", CardFormTexts.REWARD_RATE_LABEL)
        assertEquals("選填，例如 1.5", CardFormTexts.REWARD_RATE_PLACEHOLDER)
        assertEquals("回饋帳戶 *", CardFormTexts.REWARD_ACCOUNT_LABEL)
        assertEquals("請選擇回饋帳戶", CardFormTexts.REWARD_ACCOUNT_PLACEHOLDER)
        assertEquals("初始未繳金額", CardFormTexts.INITIAL_UNPAID_LABEL)
        assertEquals("請輸入初始未繳金額", CardFormTexts.INITIAL_UNPAID_PLACEHOLDER)
        assertEquals("取消", CardFormTexts.CANCEL)
        assertEquals("儲存", CardFormTexts.SAVE)
        assertEquals("返回", CardFormTexts.BACK_TITLE)
    }

    @Test
    fun theValidationMessagesAreTheTextsOfTheFieldTable() {
        assertEquals("名稱最多 20 字。", CardFormTexts.NAME_TOO_LONG)
        assertEquals("此信用卡名稱已存在。", CardFormTexts.NAME_TAKEN)
        assertEquals("請選擇綁定帳戶。", CardFormTexts.BOUND_ACCOUNT_REQUIRED)
        assertEquals("結帳日需為 1 到 31 的整數。", CardFormTexts.CLOSING_DAY_INVALID)
        assertEquals("繳款截止日需為 1 到 31 的整數。", CardFormTexts.DUE_DAY_INVALID)
        assertEquals("回饋率需大於 0 且不超過 100。", CardFormTexts.REWARD_RATE_OUT_OF_RANGE)
        assertEquals("回饋率至多兩位小數。", CardFormTexts.REWARD_RATE_TOO_MANY_DECIMALS)
        assertEquals("請選擇回饋帳戶。", CardFormTexts.REWARD_ACCOUNT_REQUIRED)
        assertEquals("初始未繳金額需介於 0 與 999,999,999 之間。", CardFormTexts.INITIAL_UNPAID_OUT_OF_RANGE)
        assertEquals("初始未繳金額需為整數。", CardFormTexts.INITIAL_UNPAID_NOT_INTEGER)
    }

    @Test
    fun theScenarioTextsAreTheTextsOfTheScenarioTables() {
        assertEquals("查詢失敗，請重新操作。", CardFormTexts.QUERY_FAILED)
        assertEquals("重試", CardFormTexts.RETRY)
        assertEquals("尚無可綁定的帳戶，請先新增新台幣活存帳戶。", CardFormTexts.NO_BINDABLE_ACCOUNT_HINT)
        assertEquals("前往新增帳戶", CardFormTexts.ADD_ACCOUNT_LINK)
        assertEquals("儲存失敗，請重新操作。", CardFormTexts.SAVE_FAILED)
        assertEquals("新台幣帳戶", CardFormTexts.CASH_GROUP_TITLE)
        assertEquals("點數帳戶", CardFormTexts.POINTS_GROUP_TITLE)
    }

    @Test
    fun theDiscardDialogHasTheTitleBodyAndTwoButtonsOfTheSpecification() {
        assertEquals("捨棄變更", CardFormTexts.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", CardFormTexts.DISCARD_BODY)
        assertEquals("取消", CardFormTexts.DISCARD_CANCEL)
        assertEquals("確認", CardFormTexts.DISCARD_CONFIRM)
    }

    // ---- 進入頁面: a new form ----

    @Test
    fun aNewFormIsBlankWithZeroAsTheInitialUnpaidAmountAndSaveIsOff() {
        val view = ready().view()

        assertEquals(CardForm(), view.form)
        assertEquals("", view.form.name)
        assertNull(view.form.boundAccountId)
        assertEquals("", view.form.closingDayText)
        assertEquals("", view.form.dueDayText)
        assertEquals("", view.form.rewardRateText)
        assertNull(view.form.rewardAccountId)
        assertEquals("0", view.form.initialUnpaidText)
        assertFalse(view.canSave)
        assertFalse(view.cardLoading)
        assertTrue(view.errors.isEmpty())
    }

    @Test
    fun aNewFormHidesTheDueDayAndTheRewardAccount() {
        val view = ready().view()

        assertFalse(view.showsDueDay)
        assertFalse(view.showsRewardAccount)
    }

    @Test
    fun theViewHoldsTheMessagesOfTheFieldsAndTheTitle() {
        val model = ready()
        model.fillRequired(name = "一".repeat(21))
        model.setClosingDay("0")

        val view = model.view()

        assertEquals(
            mapOf(CardField.Name to "名稱最多 20 字。", CardField.ClosingDay to "結帳日需為 1 到 31 的整數。"),
            view.errors,
        )
        assertEquals("新增信用卡", view.title)
        assertEquals("編輯信用卡", ready(addStoredCard().id).view().title)
    }

    @Test
    fun saveTurnsOnWhenTheNameAndTheBoundAccountAreFilled() {
        val model = ready()
        assertFalse(model.canSave)
        assertEquals(SaveButtonLook.DISABLED, model.view().saveLook)
        model.setName("玉山")
        assertFalse(model.canSave)
        assertEquals(SaveButtonLook.DISABLED, model.view().saveLook)
        model.selectBoundAccount(bound.id)

        assertTrue(model.canSave)
        assertEquals(SaveButtonLook.ENABLED, model.view().saveLook)
    }

    // ---- 名稱 ----

    @Test
    fun aNameOfOnlySpacesCountsAsEmptyAndShowsNoMessage() {
        val model = ready()
        model.fillRequired(name = "   ")

        assertFalse(model.canSave)
        assertNull(model.shownError(CardField.Name))
    }

    @Test
    fun aNameOfTwentyCharactersIsFineAndTwentyOneShowsTheLimitMessageAndTurnsSaveOff() {
        val model = ready()
        model.fillRequired(name = "一".repeat(20))
        assertTrue(model.canSave)
        assertNull(model.shownError(CardField.Name))

        model.setName("一".repeat(21))

        assertEquals("名稱最多 20 字。", model.shownError(CardField.Name))
        assertFalse(model.canSave)
    }

    @Test
    fun theSpacesAroundTheNameAreNotCountedTowardTheLimit() {
        val model = ready()
        model.fillRequired(name = "  " + "二".repeat(20) + " ")

        assertNull(model.shownError(CardField.Name))
        assertTrue(model.canSave)
    }

    // ---- 綁定帳戶 ----

    @Test
    fun theBoundAccountMessageShowsOnlyAfterTheFieldWasTouchedAndIsGoneOnceAnAccountIsChosen() {
        val model = ready()
        model.setName("玉山")
        assertNull(model.shownError(CardField.BoundAccount))

        model.touch(CardField.BoundAccount)
        assertEquals("請選擇綁定帳戶。", model.shownError(CardField.BoundAccount))
        assertFalse(model.canSave)

        model.selectBoundAccount(bound.id)
        assertNull(model.shownError(CardField.BoundAccount))
    }

    @Test
    fun anAccountThatIsNotAnOptionCannotBeChosenAsTheBoundAccount() {
        val model = ready()

        model.selectBoundAccount(world.usdCurrent().id)
        model.selectBoundAccount(world.cash().id)
        model.selectBoundAccount(reward.id)
        model.selectBoundAccount("account-404")

        assertNull(model.view().form.boundAccountId)
    }

    // ---- 結帳日 and 繳款截止日 ----

    @Test
    fun theClosingDayAcceptsOneAndThirtyOneAndAnEmptyField() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("1", "31", "15", "", " 5 ", "05")) {
            model.setClosingDay(text)
            assertNull(model.shownError(CardField.ClosingDay), text)
            assertTrue(model.canSave, text)
        }
    }

    @Test
    fun aClosingDayOutsideOneToThirtyOneOrNotAWholeNumberShowsTheMessageAndTurnsSaveOff() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("0", "32", "-1", "5.5", "5.0", "abc", "1e1", "100", "9999999999", "2147483648", "99999999999")) {
            model.setClosingDay(text)
            assertEquals("結帳日需為 1 到 31 的整數。", model.shownError(CardField.ClosingDay), text)
            assertFalse(model.canSave, text)
            assertEquals(SaveButtonLook.DISABLED, model.view().saveLook, text)
        }
    }

    @Test
    fun theDueDayShowsOnlyWhileTheClosingDayHasAValue() {
        val model = ready()

        assertFalse(model.view().showsDueDay)
        model.setClosingDay("5")
        assertTrue(model.view().showsDueDay)
        model.setClosingDay("")
        assertFalse(model.view().showsDueDay)
    }

    @Test
    fun clearingTheClosingDayHidesTheDueDayAndClearsItsValue() {
        val model = ready()
        model.setClosingDay("5")
        model.setDueDay("20")
        assertEquals("20", model.view().form.dueDayText)

        model.setClosingDay("")

        assertEquals("", model.view().form.dueDayText)
        assertFalse(model.view().showsDueDay)
        model.setClosingDay("6")
        assertEquals("", model.view().form.dueDayText)
    }

    @Test
    fun aChangeOfTheClosingDayToAnotherValueKeepsTheDueDay() {
        val model = ready()
        model.setClosingDay("5")
        model.setDueDay("20")

        model.setClosingDay("6")

        assertEquals("20", model.view().form.dueDayText)
    }

    @Test
    fun theDueDayTakesNoInputWhileTheClosingDayIsEmpty() {
        val model = ready()

        model.setDueDay("20")

        assertEquals("", model.view().form.dueDayText)
    }

    @Test
    fun aDueDayOutsideOneToThirtyOneOrNotAWholeNumberShowsTheMessageAndTurnsSaveOff() {
        val model = ready()
        model.fillRequired()
        model.setClosingDay("5")

        for (text in listOf("0", "32", "-3", "2.5", "x", "2147483648", "9999999999")) {
            model.setDueDay(text)
            assertEquals("繳款截止日需為 1 到 31 的整數。", model.shownError(CardField.DueDay), text)
            assertFalse(model.canSave, text)
        }
        for (text in listOf("1", "31", "")) {
            model.setDueDay(text)
            assertNull(model.shownError(CardField.DueDay), text)
            assertTrue(model.canSave, text)
        }
    }

    @Test
    fun anInvalidDueDayShowsNoMessageAndBlocksNothingOnceTheClosingDayIsCleared() {
        val model = ready()
        model.fillRequired()
        model.setClosingDay("5")
        model.setDueDay("40")
        assertFalse(model.canSave)

        model.setClosingDay("")

        assertNull(model.shownError(CardField.DueDay))
        assertTrue(model.canSave)
    }

    // ---- 回饋率 and 回饋帳戶 ----

    @Test
    fun theRewardRateAcceptsTheLimitsAndAnEmptyField() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("", "0.01", "100", "100.00", "1.5", "0.5", "12.34", " 1.5 ")) {
            model.setRewardRate(text)
            assertNull(model.shownError(CardField.RewardRate), text)
        }
    }

    @Test
    fun aRewardRateOfZeroOrBelowOrAboveOneHundredShowsTheRangeMessage() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)
        assertTrue(model.canSave)

        for (text in listOf("0", "0.00", "-1", "100.01", "101", "120", "abc", "120.555")) {
            model.setRewardRate(text)
            assertEquals("回饋率需大於 0 且不超過 100。", model.shownError(CardField.RewardRate), text)
            assertFalse(model.canSave, text)
        }
    }

    @Test
    fun aRewardRateWithMoreThanTwoDecimalsShowsTheDecimalsMessage() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)
        assertTrue(model.canSave)

        for (text in listOf("1.255", "0.001", "1.500")) {
            model.setRewardRate(text)
            assertEquals("回饋率至多兩位小數。", model.shownError(CardField.RewardRate), text)
            assertFalse(model.canSave, text)
        }
    }

    @Test
    fun theRewardAccountShowsOnlyWhileTheRewardRateHasAValue() {
        val model = ready()

        assertFalse(model.view().showsRewardAccount)
        model.setRewardRate("1.5")
        assertTrue(model.view().showsRewardAccount)
        model.setRewardRate("")
        assertFalse(model.view().showsRewardAccount)
    }

    @Test
    fun clearingTheRewardRateHidesTheRewardAccountAndClearsTheChosenAccount() {
        val model = ready()
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)
        assertEquals(reward.id, model.view().form.rewardAccountId)

        model.setRewardRate("")

        assertNull(model.view().form.rewardAccountId)
        assertFalse(model.view().showsRewardAccount)
        model.setRewardRate("2")
        assertNull(model.view().form.rewardAccountId)
    }

    @Test
    fun aChangeOfTheRewardRateToAnotherValueKeepsTheRewardAccount() {
        val model = ready()
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)

        model.setRewardRate("2")

        assertEquals(reward.id, model.view().form.rewardAccountId)
    }

    @Test
    fun theRewardAccountTakesNoChoiceWhileTheRewardRateIsEmpty() {
        val model = ready()

        model.selectRewardAccount(reward.id)

        assertNull(model.view().form.rewardAccountId)
    }

    @Test
    fun aRateNeedsARewardAccountAndTheMessageShowsAfterTheFieldWasTouched() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1.5")

        assertFalse(model.canSave)
        assertNull(model.shownError(CardField.RewardAccount))
        model.touch(CardField.RewardAccount)
        assertEquals("請選擇回饋帳戶。", model.shownError(CardField.RewardAccount))

        model.selectRewardAccount(reward.id)

        assertNull(model.shownError(CardField.RewardAccount))
        assertTrue(model.canSave)
    }

    @Test
    fun aHiddenRewardAccountBlocksNothingAndShowsNoMessage() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1")
        model.touch(CardField.RewardAccount)
        model.setRewardRate("")

        assertNull(model.shownError(CardField.RewardAccount))
        assertTrue(model.canSave)
        model.setRewardRate("2")
        assertNull(model.shownError(CardField.RewardAccount))
    }

    @Test
    fun anInvalidRateStillShowsTheRewardAccountFieldBecauseTheRateHasAValue() {
        val model = ready()
        model.setRewardRate("120")

        assertTrue(model.view().showsRewardAccount)
    }

    // ---- 初始未繳金額 ----

    @Test
    fun theInitialUnpaidAmountAcceptsZeroTheLimitAndAnEmptyFieldAndIgnoresCommas() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("0", "999999999", "999,999,999", "", "1,000", "00")) {
            model.setInitialUnpaid(text)
            assertNull(model.shownError(CardField.InitialUnpaid), text)
            assertTrue(model.canSave, text)
        }
    }

    @Test
    fun anInitialUnpaidAmountBelowZeroOrAboveTheLimitShowsTheRangeMessage() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("-1", "1000000000", "-5")) {
            model.setInitialUnpaid(text)
            assertEquals("初始未繳金額需介於 0 與 999,999,999 之間。", model.shownError(CardField.InitialUnpaid), text)
            assertFalse(model.canSave, text)
        }
    }

    @Test
    fun anInitialUnpaidAmountWithADecimalPartOrTextShowsTheIntegerMessage() {
        val model = ready()
        model.fillRequired()

        for (text in listOf("100.5", "0.5", "abc", "1.0", "1000000000.5")) {
            model.setInitialUnpaid(text)
            assertEquals("初始未繳金額需為整數。", model.shownError(CardField.InitialUnpaid), text)
            assertFalse(model.canSave, text)
        }
    }

    @Test
    fun theInitialUnpaidAmountShowsWithThousandsSeparators() {
        val model = ready()

        assertEquals("0", model.view().initialUnpaidShown)
        model.setInitialUnpaid("2000")
        assertEquals("2,000", model.view().initialUnpaidShown)
        model.setInitialUnpaid("999999999")
        assertEquals("999,999,999", model.view().initialUnpaidShown)
        model.setInitialUnpaid("1,234,567")
        assertEquals("1,234,567", model.view().initialUnpaidShown)
        model.setInitialUnpaid("999")
        assertEquals("999", model.view().initialUnpaidShown)
    }

    @Test
    fun anInitialUnpaidTextThatIsNotAPlainWholeNumberShowsAsTyped() {
        val model = ready()

        for (text in listOf("", "100.5", "abc", "-5", "007", "1 000")) {
            model.setInitialUnpaid(text)
            assertEquals(text, model.view().initialUnpaidShown, text)
        }
    }

    // ---- the options ----

    @Test
    fun theBoundAccountOptionsAreTheActiveTwdCurrentAccountsByNameAndNothingElse() {
        val localWorld = CardWorld()
        localWorld.current("b活存")
        localWorld.current("A活存")
        localWorld.current("C活存")
        localWorld.cash("現金")
        localWorld.fixedDeposit("定存")
        localWorld.usdCurrent("美元活存")
        localWorld.points("點數")
        val archived = localWorld.current("封存活存")
        localWorld.archiveAccount(archived)
        val model = readyIn(localWorld)

        assertEquals(listOf("A活存", "b活存", "C活存"), model.view().boundOptions.map { it.label })
    }

    @Test
    fun theRewardOptionsAreTwoGroupsTheTwdAccountsThatAreNotPointsAndThePointsAccountsEachByName() {
        val localWorld = CardWorld()
        localWorld.current("b活存")
        localWorld.cash("A現金")
        localWorld.fixedDeposit("c定存")
        localWorld.usdCurrent("美元活存")
        localWorld.points("z點數")
        localWorld.points("M哩程")
        val archivedPoints = localWorld.points("封存點數")
        localWorld.archiveAccount(archivedPoints)
        val archivedCash = localWorld.cash("封存現金")
        localWorld.archiveAccount(archivedCash)
        val model = readyIn(localWorld)

        val groups = model.view().rewardGroups

        assertEquals(listOf("新台幣帳戶", "點數帳戶"), groups.map { it.title })
        assertEquals(listOf("A現金", "b活存", "c定存"), groups[0].options.map { it.label })
        assertEquals(listOf("M哩程", "z點數"), groups[1].options.map { it.label })
    }

    @Test
    fun noAccountCanBeChosenWhileTheOptionsLoad() {
        val model = newModel()
        model.open()

        model.selectBoundAccount(bound.id)
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)

        assertNull(model.view().form.boundAccountId)
        assertNull(model.view().form.rewardAccountId)
    }

    @Test
    fun anOptionHasTheIdOfTheAccountAndTheNameAsItsLabel() {
        val view = ready().view()

        assertEquals(listOf(CardOption(bound.id, "活存 A")), view.boundOptions)
        assertEquals(CardOption(reward.id, "點數 B"), view.rewardGroups.single { it.title == "點數帳戶" }.options.single())
    }

    @Test
    fun aRewardGroupWithoutAccountsIsLeftOut() {
        val view = ready().view()

        assertEquals(listOf("新台幣帳戶", "點數帳戶"), view.rewardGroups.map { it.title })
        val onlyCash = CardWorld()
        onlyCash.current("活存 A")
        val model = readyIn(onlyCash)
        assertEquals(listOf("新台幣帳戶"), model.view().rewardGroups.map { it.title })
    }

    @Test
    fun theRewardAccountCanBeAChosenFromEitherGroupAndNotFromAnAccountOutsideTheGroups() {
        val cash = world.cash("現金")
        val usd = world.usdCurrent()
        val model = ready()
        model.setRewardRate("1")

        model.selectRewardAccount(usd.id)
        assertNull(model.view().form.rewardAccountId)
        model.selectRewardAccount(cash.id)
        assertEquals(cash.id, model.view().form.rewardAccountId)
        model.selectRewardAccount(reward.id)
        assertEquals(reward.id, model.view().form.rewardAccountId)
    }

    // ---- 帳戶選項讀取中、失敗、沒有可選的綁定帳戶 ----

    @Test
    fun whileTheOptionsLoadTheFormShowsSaveIsOffAndBothDropDownsAreOffWithALoadingIcon() {
        val model = newModel()
        model.open()
        model.setName("玉山")

        val view = model.view()

        assertTrue(view.optionsLoading)
        assertFalse(view.boundFieldEnabled)
        assertFalse(view.rewardFieldEnabled)
        assertFalse(view.canSave)
        assertNull(view.optionsError)
        assertNull(view.noBindableHint)
        assertEquals("玉山", view.form.name)
    }

    @Test
    fun whenTheOptionsAreReadTheDropDownsTurnOnAndSaveFollowsTheForm() {
        val model = ready()
        model.fillRequired()

        val view = model.view()

        assertFalse(view.optionsLoading)
        assertTrue(view.boundFieldEnabled)
        assertTrue(view.rewardFieldEnabled)
        assertTrue(view.canSave)
    }

    @Test
    fun aFailedReadOfTheOptionsKeepsTheFormShowsTheMessageWithRetryAndSaveOff() {
        flakyAccounts.failGetAll = true
        val model = newModel()
        model.open()
        model.setName("玉山")

        model.finishOptionsRead(model.readOptions())
        val view = model.view()

        assertEquals("查詢失敗，請重新操作。", view.optionsError)
        assertEquals("重試", view.retryLabel)
        assertFalse(view.canSave)
        assertFalse(view.optionsLoading)
        assertFalse(view.boundFieldEnabled)
        assertEquals("玉山", view.form.name)
        assertNull(view.noBindableHint)
    }

    @Test
    fun theRetryReadsTheOptionsAgainAndTheFormWorksWhenTheReadSucceeds() {
        flakyAccounts.failGetAll = true
        val model = newModel()
        model.open()
        model.finishOptionsRead(model.readOptions())

        assertTrue(model.tapRetry())
        assertTrue(model.view().optionsLoading)
        assertNull(model.view().optionsError)
        flakyAccounts.failGetAll = false
        model.finishOptionsRead(model.readOptions())

        assertNull(model.view().optionsError)
        assertEquals(listOf("活存 A"), model.view().boundOptions.map { it.label })
        model.fillRequired()
        assertTrue(model.canSave)
    }

    @Test
    fun aRetryThatFailsAgainShowsTheMessageAgain() {
        flakyAccounts.failGetAll = true
        val model = newModel()
        model.open()
        model.finishOptionsRead(model.readOptions())

        assertTrue(model.tapRetry())
        model.finishOptionsRead(model.readOptions())

        assertEquals("查詢失敗，請重新操作。", model.view().optionsError)
        assertTrue(model.tapRetry())
    }

    @Test
    fun theRetryDoesNothingWhenTheOptionsDidNotFail() {
        val model = newModel()
        model.open()
        assertFalse(model.tapRetry())
        model.finishOptionsRead(model.readOptions())
        assertFalse(model.tapRetry())
        assertTrue(model.view().boundFieldEnabled)
    }

    @Test
    fun withoutABindableAccountTheBoundDropDownIsOffTheHintAndTheLinkShowAndSaveIsOff() {
        val empty = CardWorld()
        empty.cash("現金")
        empty.usdCurrent("美元活存")
        empty.points("點數")
        val model = readyIn(empty)
        model.setName("玉山")

        val view = model.view()

        assertEquals("尚無可綁定的帳戶，請先新增新台幣活存帳戶。", view.noBindableHint)
        assertEquals("前往新增帳戶", view.addAccountLinkLabel)
        assertFalse(view.boundFieldEnabled)
        assertTrue(view.boundOptions.isEmpty())
        assertFalse(view.canSave)
        assertEquals(FormLink.ToAddAccount, model.tapAddAccountLink())
    }

    @Test
    fun anEditWhoseBoundAccountCanNoLongerBeBoundShowsTheHintAndSaveStaysOffEvenWhenTheFormIsFilled() {
        val card = world.cards.create(world.fullDraft(bound, reward))
        world.archiveAccount(bound)
        val model = ready(card.id)

        assertTrue(model.check.isValid)
        assertEquals("尚無可綁定的帳戶，請先新增新台幣活存帳戶。", model.view().noBindableHint)
        assertFalse(model.canSave)
        assertNull(model.beginSave())
    }

    @Test
    fun theHintAndTheLinkAreNotShownWhenAnAccountCanBeBound() {
        val model = ready()

        assertNull(model.view().noBindableHint)
        assertNull(model.tapAddAccountLink())
    }

    @Test
    fun theHintDoesNotShowWhileTheOptionsLoadOrAfterTheyFailed() {
        val model = newModel()
        model.open()
        assertNull(model.tapAddAccountLink())
        flakyAccounts.failGetAll = true
        model.finishOptionsRead(model.readOptions())

        assertNull(model.view().noBindableHint)
        assertNull(model.tapAddAccountLink())
    }

    @Test
    fun theLinkLeavesTheFormAndTheInputIsNotKept() {
        val empty = CardWorld()
        val model = readyIn(empty)
        model.setName("玉山")

        assertEquals(FormLink.ToAddAccount, model.tapAddAccountLink())
    }

    @Test
    fun anAccountThatIsArchivedAfterTheOptionsWereReadStaysAnOptionUntilTheNextRead() {
        val model = ready()
        world.archiveAccount(bound)

        assertEquals(listOf("活存 A"), model.view().boundOptions.map { it.label })
        assertFalse(model.tapRetry())
    }

    // ---- 進入頁面: an existing card ----

    private fun addStoredCard(name: String = "玉山") =
        world.cards.create(world.fullDraft(bound, reward, name))

    @Test
    fun anEditFormShowsTheLoadingStateUntilTheCardIsRead() {
        val card = addStoredCard()
        val model = newModel(card.id)

        model.open()

        assertTrue(model.view().cardLoading)
        assertFalse(model.view().canSave)
        assertEquals(CardForm(), model.view().form)
    }

    @Test
    fun aFilledEditFormStaysOffWhileTheOptionsLoadAndAfterTheyFailed() {
        val card = addStoredCard()
        val loading = newModel(card.id)
        loading.open()
        assertNull(loading.finishCardRead(loading.readCard()))
        assertTrue(loading.check.isValid)
        assertFalse(loading.canSave)

        flakyAccounts.failGetAll = true
        val failed = newModel(card.id)
        failed.open()
        assertNull(failed.finishCardRead(failed.readCard()))
        failed.finishOptionsRead(failed.readOptions())
        assertTrue(failed.check.isValid)
        assertFalse(failed.canSave)
    }

    @Test
    fun theDropDownsStayOffWhileTheCardOfAnEditIsRead() {
        val card = addStoredCard()
        val model = newModel(card.id)
        model.open()
        model.finishOptionsRead(model.readOptions())

        assertTrue(model.view().cardLoading)
        assertFalse(model.view().boundFieldEnabled)
        assertFalse(model.view().rewardFieldEnabled)
    }

    @Test
    fun theFormTakesNoInputWhileTheCardOfAnEditIsRead() {
        val card = addStoredCard()
        val model = newModel(card.id)
        model.open()

        model.setName("改")
        model.setClosingDay("5")
        model.setInitialUnpaid("9")
        model.setRewardRate("2")
        model.touch(CardField.BoundAccount)

        assertEquals(CardForm(), model.view().form)
        assertTrue(model.state.touched.isEmpty())
    }

    @Test
    fun theRetryDoesNothingWhileTheCardOfAnEditIsRead() {
        val card = addStoredCard()
        flakyAccounts.failGetAll = true
        val model = newModel(card.id)
        model.open()
        model.finishOptionsRead(model.readOptions())

        assertFalse(model.tapRetry())
    }

    @Test
    fun anEditFormOpensWithTheValuesOfTheCard() {
        val card = addStoredCard()
        val model = ready(card.id)

        val view = model.view()

        assertFalse(view.cardLoading)
        assertEquals(
            CardForm(
                name = "玉山",
                boundAccountId = bound.id,
                closingDayText = "31",
                dueDayText = "",
                rewardRateText = "1.5",
                rewardAccountId = reward.id,
                initialUnpaidText = "2000",
            ),
            view.form,
        )
        assertTrue(view.showsRewardAccount)
        assertTrue(view.showsDueDay)
        assertTrue(view.canSave)
    }

    @Test
    fun anEditFormOfACardWithBothDaysAndNoRateShowsTheDueDayAndHidesTheRewardAccount() {
        val card = world.cards.create(CardDraft("卡A", bound.id, closingDay = 5, dueDay = 20, initialUnpaid = 0))
        val view = ready(card.id).view()

        assertEquals("5", view.form.closingDayText)
        assertEquals("20", view.form.dueDayText)
        assertEquals("", view.form.rewardRateText)
        assertNull(view.form.rewardAccountId)
        assertEquals("0", view.form.initialUnpaidText)
        assertTrue(view.showsDueDay)
        assertFalse(view.showsRewardAccount)
    }

    @Test
    fun theEditOfAnActiveCardOpensTheForm() {
        val card = addStoredCard()
        val model = newModel(card.id)

        val read = model.readCard()

        assertIs<CardRead.Found>(read)
        assertEquals(card, read.card)
        assertNull(model.finishCardRead(read))
    }

    @Test
    fun theEditByLinkOfAnArchivedCardReturnsToTheCardPageWithTheArchivedMessage() {
        val card = addStoredCard("卡A")
        world.cards.archive(card.id)
        val model = newModel(card.id)

        val exit = model.finishCardRead(model.readCard())

        assertEquals(CardFormExit("編輯失敗，此信用卡(卡A)已封存，無法編輯。", CardFormTarget.CardPage), exit)
    }

    @Test
    fun theEditByLinkOfACardThatDoesNotExistReturnsToTheAccountsTabWithTheMissingMessage() {
        val model = newModel("card-404")

        val exit = model.finishCardRead(model.readCard())

        assertEquals(CardFormExit("編輯失敗，此信用卡已不存在。", CardFormTarget.Accounts), exit)
    }

    @Test
    fun aFailedReadOfTheCardReturnsToTheCardPageWithTheQueryMessage() {
        val card = addStoredCard()
        flakyCards.failGet = true
        val model = newModel(card.id)

        val exit = model.finishCardRead(model.readCard())

        assertEquals(CardFormExit("查詢失敗，請重新操作。", CardFormTarget.CardPage), exit)
    }

    @Test
    fun aCardThatCouldNotBeReadCanBeOpenedAgainOnTheNextEntry() {
        val card = addStoredCard()
        flakyCards.failGet = true
        newModel(card.id).let { it.finishCardRead(it.readCard()) }
        flakyCards.failGet = false

        val model = ready(card.id)

        assertEquals("玉山", model.view().form.name)
    }

    @Test
    fun aReadThatIsCancelledIsNotAFailure() {
        val card = addStoredCard()
        flakyCards.cancelGet = true
        val model = newModel(card.id)

        assertFailsWith<CancellationException> { model.readCard() }
    }

    @Test
    fun aReadOfTheOptionsThatIsCancelledIsNotAFailure() {
        flakyAccounts.cancelGetAll = true
        val model = newModel()
        model.open()

        assertFailsWith<CancellationException> { model.readOptions() }
    }

    // ---- 修改 and 取消 ----

    @Test
    fun cancelOnAFormThatIsUnchangedLeavesAtOnce() {
        val model = ready()

        assertEquals(FormCancelResult.Leave, model.tapCancel())
        assertFalse(model.view().discardDialogOpen)
    }

    @Test
    fun cancelOnAFormThatChangedShowsTheDiscardDialog() {
        val model = ready()
        model.setName("玉")

        assertEquals(FormCancelResult.ShowDiscardDialog, model.tapCancel())
        assertTrue(model.view().discardDialogOpen)
    }

    @Test
    fun aChangeThatWasUndoneIsNoChange() {
        val model = ready()
        model.setName("玉")
        model.setName("")

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun everyFieldCountsAsAChangeOfTheForm() {
        val steps: List<(CardFormModel) -> Unit> = listOf(
            { it.setName("玉") },
            { it.selectBoundAccount(bound.id) },
            { it.setClosingDay("5") },
            { it.setRewardRate("1") },
            { it.setInitialUnpaid("10") },
        )
        for (step in steps) {
            val model = ready()
            step(model)
            assertEquals(FormCancelResult.ShowDiscardDialog, model.tapCancel())
        }
    }

    @Test
    fun anEditFormThatIsUnchangedLeavesAndAChangedOneAsks() {
        val card = addStoredCard()
        val unchanged = ready(card.id)
        assertEquals(FormCancelResult.Leave, unchanged.tapCancel())

        val changed = ready(card.id)
        changed.setInitialUnpaid("2001")
        assertEquals(FormCancelResult.ShowDiscardDialog, changed.tapCancel())
    }

    @Test
    fun cancelInTheDiscardDialogClosesItAndKeepsTheInput() {
        val model = ready()
        model.setName("玉山")
        model.tapCancel()

        model.cancelDiscard()

        assertFalse(model.view().discardDialogOpen)
        assertEquals("玉山", model.view().form.name)
    }

    @Test
    fun confirmInTheDiscardDialogLeavesWithoutSaving() {
        val model = ready()
        model.fillRequired()
        model.tapCancel()

        assertTrue(model.confirmDiscard())
        assertFalse(model.view().discardDialogOpen)
        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    @Test
    fun confirmDoesNothingWhenNoDialogIsOpen() {
        val model = ready()
        model.setName("玉")

        assertFalse(model.confirmDiscard())
    }

    @Test
    fun cancelWhileTheCardIsStillLoadingLeaves() {
        val card = addStoredCard()
        val model = newModel(card.id)
        model.open()

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun cancelWhileTheDialogIsOpenIsIgnored() {
        val model = ready()
        model.setName("玉")
        model.tapCancel()

        assertEquals(FormCancelResult.Ignored, model.tapCancel())
    }

    // ---- 點擊儲存: the checks in the order of the table ----

    @Test
    fun theSaveOfANewCardStoresItAndReportsTheSuccessMessageWithTheName() {
        val model = ready()
        model.setName("  玉山 ")
        model.selectBoundAccount(bound.id)
        model.setClosingDay("31")
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)
        model.setInitialUnpaid("2,000")

        val outcome = saveOf(model)

        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山)已建立。"), outcome)
        assertEquals(
            Card(
                id = storedCard().id,
                name = "玉山",
                boundAccountId = bound.id,
                closingDay = 31,
                dueDay = null,
                rewardRate = RewardRate.parse("1.5"),
                rewardAccountId = reward.id,
                initialUnpaid = 2_000,
                archived = false,
            ),
            storedCard(),
        )
    }

    @Test
    fun aNewCardWithOnlyTheRequiredFieldsSavesWithNoDaysNoRateAndNoInitialUnpaidAmount() {
        val model = ready()
        model.fillRequired()

        saveOf(model)

        val card = storedCard()
        assertNull(card.closingDay)
        assertNull(card.dueDay)
        assertNull(card.rewardRate)
        assertNull(card.rewardAccountId)
        assertEquals(0L, card.initialUnpaid)
    }

    @Test
    fun anEmptyInitialUnpaidAmountSavesAsZero() {
        val model = ready()
        model.fillRequired()
        model.setInitialUnpaid("")

        saveOf(model)

        assertEquals(0L, storedCard().initialUnpaid)
    }

    @Test
    fun theDueDayIsSavedWithTheClosingDayAndNotWithoutIt() {
        val model = ready()
        model.fillRequired()
        model.setClosingDay("5")
        model.setDueDay("20")
        model.setClosingDay("")

        saveOf(model)

        assertNull(storedCard().closingDay)
        assertNull(storedCard().dueDay)
    }

    @Test
    fun theRewardAccountIsSavedWithTheRateAndNotWithoutIt() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)
        model.setRewardRate("")

        saveOf(model)

        assertNull(storedCard().rewardRate)
        assertNull(storedCard().rewardAccountId)
    }

    @Test
    fun theSaveOfAnEditedCardChangesTheStoredCardAndReportsTheEditSuccessMessage() {
        val card = addStoredCard()
        val other = world.current("活存 C")
        val model = ready(card.id)
        model.setName("國泰")
        model.selectBoundAccount(other.id)
        model.setClosingDay("5")
        model.setDueDay("20")
        model.setRewardRate("")
        model.setInitialUnpaid("100")

        val outcome = saveOf(model)

        assertEquals(CardSaveOutcome.Saved("儲存成功，信用卡(國泰)已更新。"), outcome)
        assertEquals(
            Card(card.id, "國泰", other.id, 5, 20, null, null, 100, false),
            storedCard(),
        )
    }

    @Test
    fun theSaveOfAnEditedCardLeavesAnotherStoredCardUnchanged() {
        val card = addStoredCard("卡A")
        val second = addStoredCard("卡B")
        val secondBefore = world.cards.get(second.id)
        val model = ready(card.id)
        model.setName("卡C")
        model.setInitialUnpaid("100")

        assertEquals(CardSaveOutcome.Saved("儲存成功，信用卡(卡C)已更新。"), saveOf(model))

        assertEquals(secondBefore, world.cards.get(second.id))
        assertEquals("卡C", world.cards.get(card.id)!!.name)
    }

    @Test
    fun tableRow1AnEditOfACardThatWasArchivedSinceTheOpeningGoesBackToTheCardPageWithTheArchivedMessage() {
        val card = addStoredCard("卡A")
        val model = ready(card.id)
        model.setInitialUnpaid("5")
        world.cards.archive(card.id)

        val outcome = saveOf(model)

        assertEquals(
            CardSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法編輯。", CardFormTarget.CardPage),
            outcome,
        )
        assertFalse(model.view().saving)
        assertNull(model.beginSave())
        assertEquals(2_000L, storedCard().initialUnpaid)
    }

    @Test
    fun anEditOfACardThatNoLongerExistsGoesBackToTheAccountsTabWithTheMissingMessage() {
        val card = addStoredCard()
        val model = ready(card.id)
        model.setInitialUnpaid("5")
        flakyCards.hidden = card.id

        val outcome = saveOf(model)

        assertEquals(CardSaveOutcome.GoBack("儲存失敗，此信用卡已不存在。", CardFormTarget.Accounts), outcome)
        assertFalse(model.view().saving)
        assertNull(model.beginSave())
    }

    @Test
    fun tableRow2ABoundAccountArchivedBeforeTheSaveStaysOnTheFormClearsTheFieldAndKeepsTheOtherInput() {
        val model = ready()
        model.fillRequired()
        model.setClosingDay("5")
        model.setInitialUnpaid("300")
        world.archiveAccount(bound)

        val outcome = saveOf(model)

        assertEquals(
            CardSaveOutcome.Stay("儲存失敗，帳戶(活存 A)已封存，請重新選擇。", setOf(CardField.BoundAccount)),
            outcome,
        )
        val view = model.view()
        assertNull(view.form.boundAccountId)
        assertEquals("玉山", view.form.name)
        assertEquals("5", view.form.closingDayText)
        assertEquals("300", view.form.initialUnpaidText)
        assertFalse(view.saving)
        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    @Test
    fun tableRow2ARewardAccountArchivedBeforeTheSaveClearsOnlyTheRewardAccount() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)
        world.archiveAccount(reward)

        val outcome = saveOf(model)

        assertEquals(
            CardSaveOutcome.Stay("儲存失敗，帳戶(點數 B)已封存，請重新選擇。", setOf(CardField.RewardAccount)),
            outcome,
        )
        assertNull(model.view().form.rewardAccountId)
        assertEquals(bound.id, model.view().form.boundAccountId)
        assertEquals("1.5", model.view().form.rewardRateText)
        assertTrue(model.view().rewardGroups.none { group -> group.options.any { it.id == reward.id } })
        model.selectRewardAccount(reward.id)
        assertNull(model.view().form.rewardAccountId)
    }

    @Test
    fun tableRow2AClearedRewardAccountShowsNoRequiredMessageUntilTheFieldIsTouchedAgain() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)
        model.touch(CardField.RewardAccount)
        world.archiveAccount(reward)
        saveOf(model)

        assertNull(model.shownError(CardField.RewardAccount))
        assertFalse(model.canSave)
    }

    @Test
    fun tableRow2WhenOneArchivedAccountIsTheBoundAndTheRewardAccountBothFieldsAreCleared() {
        val other = world.current("活存 C")
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1.5")
        model.selectRewardAccount(bound.id)
        model.touch(CardField.RewardAccount)
        world.archiveAccount(bound)

        val outcome = saveOf(model)

        assertEquals(
            CardSaveOutcome.Stay("儲存失敗，帳戶(活存 A)已封存，請重新選擇。", setOf(CardField.BoundAccount)),
            outcome,
        )
        assertNull(model.view().form.boundAccountId)
        assertNull(model.view().form.rewardAccountId)
        assertNull(model.shownError(CardField.RewardAccount))
        model.selectBoundAccount(other.id)
        assertFalse(model.canSave)
        model.selectRewardAccount(other.id)
        assertTrue(model.canSave)
        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山)已建立。"), saveOf(model))
        assertEquals(other.id, storedCard().rewardAccountId)
    }

    @Test
    fun tableRow2WhenBothAccountsAreArchivedTheBoundAccountIsNamedFirst() {
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1.5")
        model.selectRewardAccount(reward.id)
        world.archiveAccount(bound)
        world.archiveAccount(reward)

        val outcome = saveOf(model)

        assertEquals(
            CardSaveOutcome.Stay("儲存失敗，帳戶(活存 A)已封存，請重新選擇。", setOf(CardField.BoundAccount)),
            outcome,
        )
    }

    @Test
    fun afterTheClearedAccountIsChosenAgainTheSaveWorks() {
        val other = world.current("活存 C")
        val model = ready()
        model.fillRequired()
        world.archiveAccount(bound)
        saveOf(model)

        model.selectBoundAccount(other.id)

        assertTrue(model.canSave)
        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山)已建立。"), saveOf(model))
        assertEquals(other.id, storedCard().boundAccountId)
    }

    @Test
    fun anAccountThatTheSaveFoundArchivedIsNoLongerAnOptionInTheFieldThatItCleared() {
        world.current("活存 C")
        val model = ready()
        model.fillRequired()
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)
        world.archiveAccount(bound)
        saveOf(model)

        assertEquals(listOf("活存 C"), model.view().boundOptions.map { it.label })
        model.selectBoundAccount(bound.id)
        assertNull(model.view().form.boundAccountId)
        assertEquals(listOf("點數 B"), model.view().rewardGroups.single { it.title == "點數帳戶" }.options.map { it.label })
    }

    @Test
    fun aClearedAccountShowsNoRequiredMessageUntilTheFieldIsTouched() {
        val model = ready()
        model.fillRequired()
        model.touch(CardField.BoundAccount)
        world.archiveAccount(bound)
        saveOf(model)

        assertNull(model.shownError(CardField.BoundAccount))
        assertFalse(model.canSave)
    }

    @Test
    fun tableRow3ADuplicateNameStaysOnTheFormKeepsTheInputAndShowsTheMessageUnderTheName() {
        world.cards.create(CardDraft("玉山", bound.id))
        val model = ready()
        model.fillRequired(name = "玉山")
        model.setClosingDay("5")

        val outcome = saveOf(model)

        assertEquals(CardSaveOutcome.NameTaken("此信用卡名稱已存在。"), outcome)
        assertEquals("此信用卡名稱已存在。", model.shownError(CardField.Name))
        assertEquals("玉山", model.view().form.name)
        assertEquals("5", model.view().form.closingDayText)
        assertFalse(model.canSave)
        assertEquals(1, world.cards.list(includeArchived = true).size)
    }

    @Test
    fun theDuplicateNameMessageGoesAwayWhenTheNameChangesAndSaveWorksAgain() {
        world.cards.create(CardDraft("玉山", bound.id))
        val model = ready()
        model.fillRequired(name = "玉山")
        saveOf(model)

        model.setName("玉山2")

        assertNull(model.shownError(CardField.Name))
        assertTrue(model.canSave)
        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山2)已建立。"), saveOf(model))
    }

    @Test
    fun aNameOfAnArchivedCardAndANameThatDiffersOnlyInCaseAreDuplicatesToo() {
        val archived = world.cards.create(CardDraft("Esun", bound.id))
        world.cards.archive(archived.id)
        val model = ready()
        model.fillRequired(name = " esun ")

        assertEquals(CardSaveOutcome.NameTaken("此信用卡名稱已存在。"), saveOf(model))
    }

    @Test
    fun anEditThatKeepsTheNameOfTheCardIsNotADuplicate() {
        val card = addStoredCard()
        val model = ready(card.id)
        model.setInitialUnpaid("1")

        assertEquals(CardSaveOutcome.Saved("儲存成功，信用卡(玉山)已更新。"), saveOf(model))
    }

    @Test
    fun anEditToTheNameOfAnotherCardIsADuplicate() {
        addStoredCard("卡A")
        val second = world.cards.create(CardDraft("卡B", bound.id))
        val model = ready(second.id)
        model.setName("卡a")

        assertEquals(CardSaveOutcome.NameTaken("此信用卡名稱已存在。"), saveOf(model))
        assertEquals("卡B", world.cards.get(second.id)!!.name)
    }

    @Test
    fun tableRow4AFailedWriteStaysOnTheFormKeepsTheInputAndASecondTapSavesIt() {
        val model = ready()
        model.fillRequired()
        model.setInitialUnpaid("300")
        flakyCards.failSave = true

        val outcome = saveOf(model)

        assertEquals(CardSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals("玉山", model.view().form.name)
        assertEquals("300", model.view().form.initialUnpaidText)
        assertFalse(model.view().saving)
        assertTrue(model.canSave)
        assertTrue(world.cards.list(includeArchived = true).isEmpty())

        flakyCards.failSave = false
        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山)已建立。"), saveOf(model))
        assertEquals(300L, storedCard().initialUnpaid)
    }

    @Test
    fun aSaveThatIsCancelledIsNotAFailure() {
        val model = ready()
        model.fillRequired()
        flakyCards.cancelSave = true
        val request = assertNotNull(model.beginSave())

        assertFailsWith<CancellationException> { model.performSave(request) }
    }

    @Test
    fun theCardStateIsCheckedBeforeAnArchivedAccountADuplicateNameAndAFailedWrite() {
        val card = addStoredCard("卡A")
        world.cards.create(CardDraft("卡B", bound.id))
        val model = ready(card.id)
        model.setName("卡B")
        world.cards.archive(card.id)
        world.archiveAccount(bound)
        flakyCards.failSave = true

        assertEquals(
            CardSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法編輯。", CardFormTarget.CardPage),
            saveOf(model),
        )
        assertFalse(model.view().saving)
        assertNull(model.beginSave())
    }

    @Test
    fun anArchivedAccountIsCheckedBeforeADuplicateNameAndAFailedWrite() {
        world.cards.create(CardDraft("玉山", bound.id))
        val model = ready()
        model.fillRequired(name = "玉山")
        world.archiveAccount(bound)
        flakyCards.failSave = true

        assertEquals(
            CardSaveOutcome.Stay("儲存失敗，帳戶(活存 A)已封存，請重新選擇。", setOf(CardField.BoundAccount)),
            saveOf(model),
        )
    }

    @Test
    fun aNameThatIsADuplicateIsReportedBeforeAFailedWrite() {
        world.cards.create(CardDraft("玉山", bound.id))
        val model = ready()
        model.fillRequired(name = "玉山")
        flakyCards.failSave = true

        assertIs<CardSaveOutcome.NameTaken>(saveOf(model))
    }

    // ---- the saving state ----

    @Test
    fun theSaveCoversTheFormWithTheMaskAndTakesNoSecondTapNorEdit() {
        val model = ready()
        model.fillRequired()

        val request = model.beginSave()

        assertNotNull(request)
        val view = model.view()
        assertTrue(view.saving)
        assertEquals(SaveButtonLook.SAVING, view.saveLook)
        assertNull(model.beginSave())
        model.setName("改")
        assertEquals("玉山", model.view().form.name)
        assertEquals(FormCancelResult.Ignored, model.tapCancel())
        assertFalse(model.view().boundFieldEnabled)
    }

    @Test
    fun noFieldAndNoDropDownTakesInputWhileTheSaveRuns() {
        val model = ready()
        model.fillRequired()
        model.setClosingDay("5")
        model.setRewardRate("1")
        model.selectRewardAccount(reward.id)
        val before = model.view().form
        assertNotNull(model.beginSave())

        model.setClosingDay("6")
        model.setDueDay("7")
        model.setInitialUnpaid("9")
        model.setRewardRate("2")
        model.touch(CardField.RewardAccount)

        assertEquals(before, model.view().form)
        assertTrue(model.state.touched.isEmpty())
        assertFalse(model.view().rewardFieldEnabled)
    }

    @Test
    fun saveCannotStartWhileTheFormIsInvalid() {
        val model = ready()
        model.setName("玉山")

        assertNull(model.beginSave())
        assertFalse(model.view().saving)
    }

    @Test
    fun afterASuccessfulSaveASecondTapStartsNothing() {
        val model = ready()
        model.fillRequired()
        saveOf(model)

        assertNull(model.beginSave())
        assertEquals(1, world.cards.list(includeArchived = true).size)
    }

    @Test
    fun aRequestWithAnInvalidValueIsAFailedSaveAndStoresNothing() {
        val model = ready()
        val forms = listOf(
            CardForm(name = "玉山", boundAccountId = bound.id, closingDayText = "0"),
            CardForm(name = "玉山", boundAccountId = bound.id, closingDayText = "5", dueDayText = "32"),
            CardForm(name = "玉山", boundAccountId = bound.id, rewardRateText = "abc"),
            CardForm(name = "玉山", boundAccountId = bound.id, initialUnpaidText = "abc"),
        )

        for (form in forms) {
            assertEquals(CardSaveOutcome.Stay("儲存失敗，請重新操作。"), model.performSave(CardSaveRequest(form, null)), form.toString())
        }

        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    @Test
    fun aDomainErrorThatNoScenarioNamesIsAFailedSave() {
        val model = ready()
        val form = CardForm(name = "玉山", boundAccountId = "account-404")

        assertEquals(CardSaveOutcome.Stay("儲存失敗，請重新操作。"), model.performSave(CardSaveRequest(form, null)))
        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    @Test
    fun theRequestOfANewCardHoldsTheFormAndNoCardId() {
        val model = ready()
        model.fillRequired()

        val request = assertNotNull(model.beginSave())

        assertEquals("玉山", request.form.name)
        assertEquals(bound.id, request.form.boundAccountId)
        assertNull(request.editId)
    }

    @Test
    fun theRequestOfAnEditHoldsTheIdOfTheCard() {
        val card = addStoredCard("卡Z")
        val model = ready(card.id)
        model.setInitialUnpaid("7")

        assertEquals(card.id, assertNotNull(model.beginSave()).editId)
    }

    @Test
    fun theDiscardDialogCannotOpenWhileTheSaveRuns() {
        val model = ready()
        model.fillRequired()
        model.beginSave()

        assertEquals(FormCancelResult.Ignored, model.tapCancel())
        assertFalse(model.view().discardDialogOpen)
    }
}

/** A card repository whose read, write and visibility fail or change on demand. */
private class CardFormFlakyCards(private val delegate: CardRepository) : CardRepository {
    var failGet = false
    var cancelGet = false
    var failSave = false
    var cancelSave = false

    /** The id of a card that reads as missing. */
    var hidden: String? = null

    override fun get(id: String): Card? {
        if (cancelGet) throw CancellationException("cancelled")
        if (failGet) throw IllegalStateException("cannot read")
        return if (id == hidden) null else delegate.get(id)
    }

    override fun getAll(): List<Card> = delegate.getAll()

    override fun save(card: Card) {
        if (cancelSave) throw CancellationException("cancelled")
        if (failSave) throw IllegalStateException("disk full")
        delegate.save(card)
    }
}

/** An account repository whose list read fails or is cancelled on demand. */
private class CardFormFlakyAccounts(private val delegate: AccountRepository) : AccountRepository {
    var failGetAll = false
    var cancelGetAll = false

    override fun get(id: String): Account? = delegate.get(id)

    override fun getAll(): List<Account> {
        if (cancelGetAll) throw CancellationException("cancelled")
        if (failGetAll) throw IllegalStateException("cannot read")
        return delegate.getAll()
    }

    override fun save(account: Account) = delegate.save(account)
}
