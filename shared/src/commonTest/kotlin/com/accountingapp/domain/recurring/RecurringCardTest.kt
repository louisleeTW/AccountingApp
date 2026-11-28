package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The recurring fixture with cards: the record service posts the rewards, the card service restores a card through the
 * recurring service (as `AccountingServices` wires it), and "today" can be set.
 */
internal class CardRuleWorld : RecurringFixture(clock = { 5_000L }) {
    val points = PointsService(pointsRepo, accountRepo, clock = { 5_000L })
    val unpaid = CardUnpaidService(cardRepo, transactionRepo, paymentRepo)
    val payments = CardPaymentService(paymentRepo, cardRepo, accountRepo, clock = { 5_000L }, records = transactionRepo)

    init {
        categories.ensureFixedCategories()
    }

    val otherBank: Account = accounts.create("另一個活存", AccountType.CURRENT, 5_000)
    val rewardBank: Account = accounts.create("回饋活存", AccountType.CURRENT, 0)
    val pointsAccount: Account = accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)

    val cardRewardCategory: Category
        get() = categoryRepo.getAll().first { it.fixed && it.type == CategoryType.INCOME && it.name == "信用卡回饋" }

    /** A card on [bound] (the account 活存 unless given) with the reward rate [rate] percent (none for no rate) and the reward account [reward]. */
    fun card(name: String = "玉山", rate: String? = "1", reward: Account? = rewardBank, bound: Account = bank): Card =
        cards.create(
            CardDraft(name, bound.id, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward?.id.takeIf { rate != null }),
        )

    /** Rebinds [card] to [bound] (the change that "only affects later payments"). */
    fun rebind(card: Card, bound: Account): Card = cards.update(
        card.id,
        CardDraft(card.name, bound.id, card.closingDay, card.dueDay, card.rewardRate, card.rewardAccountId, card.initialUnpaid),
    )

    /** An expense rule paid with [card]; [amount] is in the smallest unit of [currency]. */
    fun cardRule(
        card: Card,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        start: CalendarDate = today,
        amount: Long = 1_000,
        currency: Currency = Currency.USD,
        rate: String? = if (currency == Currency.TWD) null else "32.5",
        account: Account = bank,
        note: String = "",
    ) = RecurringRuleDraft(
        TransactionType.EXPENSE, amount, account.id, null, food.id, period, start, note,
        rate = rate?.let(ExchangeRate::parse), cardId = card.id, consumptionCurrency = currency,
    )

    /** The card expenses that rules generated (not the posted rewards). */
    fun cardRecords(): List<Transaction> = records().filter { it.cardId != null }

    fun postedCash(purchaseId: String): List<Transaction> = transactionRepo.getAll().filter { it.rewardForId == purchaseId }

    fun postedPoints(purchaseId: String): List<PointsRecord> = pointsRepo.getAll().filter { it.rewardForId == purchaseId }
}

/**
 * The card payment of an expense rule (週期紀錄.md 使用流程 step 1, 產生規則, 帳戶或分類無法使用, 金額與匯率, 跨功能; 信用卡.md 回饋 and 跨功能): the
 * generated card expense with its reward, the archived card, the restore of a card, and the checks of a rule with a card.
 */
class RecurringCardTest {
    private val w = CardRuleWorld()

    // ---- 產生規則 and 信用卡.md 回饋: the generated card expense ----

    @Test
    fun aMonthlyCardRuleOfUsd10At32Point5GeneratesACardExpenseWithCredited325OnTheBoundAccountAndPostsTheRewardOf3OfA1PercentCard() {
        val card = w.card(rate = "1", reward = w.rewardBank)
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), note = "訂閱"), w.today)

        val record = w.cardRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(card.id, record.cardId)
        assertEquals(Currency.USD, record.consumptionCurrency)
        assertEquals(1_000L, record.amount)
        assertEquals(325L, record.twdAmount)
        assertEquals(325L, record.creditedTwd)
        assertEquals(ExchangeRate.parse("32.5"), record.rate)
        assertEquals(w.bank.id, record.accountId)
        assertEquals(w.food.id, record.categoryId)
        assertEquals("訂閱", record.note)
        assertTrue(record.recurring)
        assertNull(record.storeId)
        assertEquals(emptyList(), record.lineItems)
        assertEquals(date(2027, 1, 10), record.date)
        assertEquals(3L, record.reward)
        assertFalse(record.rewardManual)
        val posted = w.postedCash(record.id).single()
        assertEquals(3L, posted.amount)
        assertEquals(TransactionType.INCOME, posted.type)
        assertEquals(w.rewardBank.id, posted.accountId)
        assertEquals(w.cardRewardCategory.id, posted.categoryId)
        assertEquals(date(2027, 1, 10), posted.date)
        assertEquals(325L, w.unpaid.of(card.id, w.today).unpaid)
    }

    @Test
    fun aCardRuleOfAPointsRewardCardPostsAPointsIncreaseOnTheDateOfTheDueDate() {
        val card = w.card(rate = "1", reward = w.pointsAccount)
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today)

        val record = w.cardRecords().single()
        assertEquals(3L, record.reward)
        val posted = w.postedPoints(record.id).single()
        assertEquals(3L, posted.points)
        assertEquals(w.pointsAccount.id, posted.accountId)
        assertEquals(date(2027, 1, 10), posted.date)
        assertEquals(3L, w.points.balanceOf(w.pointsAccount.id))
        assertEquals(emptyList(), w.postedCash(record.id))
    }

    @Test
    fun aCardRuleInNewTaiwanDollarsGeneratesACardExpenseOfTheAmountWithTheRewardOfTheFormula() {
        val card = w.card(rate = "1.5")
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), amount = 1_234, currency = Currency.TWD), w.today)

        val record = w.cardRecords().single()
        assertEquals(Currency.TWD, record.consumptionCurrency)
        assertEquals(1_234L, record.amount)
        assertNull(record.twdAmount)
        assertEquals(1_234L, record.creditedTwd)
        assertNull(record.rate)
        assertEquals(19L, record.reward)
        assertEquals(19L, w.postedCash(record.id).single().amount)
    }

    @Test
    fun theCreditedAmountOfAForeignCardRuleIsTheAmountTimesTheRateOfTheRuleRoundedHalfUp() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        // USD 10.05 x 30 = 301.5 -> 302; USD 10.04 x 30 = 301.2 -> 301
        w.recurring.create(w.cardRule(card, RecurringPeriod.DAILY, date(2027, 1, 10), amount = 1_005, rate = "30"), w.today)
        w.recurring.create(w.cardRule(card, RecurringPeriod.DAILY, date(2027, 1, 10), amount = 1_004, rate = "30"), w.today)

        assertEquals(listOf(302L, 301L), w.cardRecords().map { it.twdAmount })
    }

    @Test
    fun aJpyCardRuleCreditsTheAmountTimesTheRateWithNoDecimalsInTheAmount() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), amount = 3_000, currency = Currency.JPY, rate = "0.215"), w.today)

        val record = w.cardRecords().single()
        assertEquals(Currency.JPY, record.consumptionCurrency)
        assertEquals(645L, record.twdAmount)
    }

    @Test
    fun aCardWithoutARewardRateGeneratesTheCardExpenseWithNoReward() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today)

        val record = w.cardRecords().single()
        assertEquals(0L, record.reward)
        assertEquals(emptyList(), w.postedCash(record.id))
        assertEquals(emptyList(), w.postedPoints(record.id))
        assertEquals(1, w.records().size)
    }

    @Test
    fun theRewardOfAGeneratedRecordFollowsTheRateOfTheCardAtThatMomentAndTheLaterChangeOfTheRateChangesNoEarlierReward() {
        val card = w.card(rate = "1")
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, RecurringPeriod.DAILY, date(2027, 1, 10), amount = 10_000, currency = Currency.TWD), w.today)
        w.cards.update(card.id, CardDraft(card.name, w.bank.id, rewardRate = RewardRate.parse("2"), rewardAccountId = w.rewardBank.id))

        w.recurring.catchUp(date(2027, 1, 11))

        assertEquals(listOf(100L, 200L), w.cardRecords().map { it.reward })
        assertEquals(listOf(false, false), w.cardRecords().map { it.rewardManual })
    }

    @Test
    fun theRecordOfARuleWhoseCardWasRebuiltToAnotherAccountIsOnTheNewBoundAccountAndTheRuleKeepsItsAccount() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 2, 10)), w.today).rule
        w.rebind(card, w.otherBank)

        w.recurring.catchUp(date(2027, 2, 10))

        assertEquals(w.otherBank.id, w.cardRecords().single().accountId)
        assertEquals(w.bank.id, w.recurring.get(rule.id)!!.accountId)
    }

    @Test
    fun aRecordMadeBeforeTheCardWasRebuiltToAnotherAccountStaysOnTheOldAccountAndTheLaterRecordIsOnTheNewBoundAccount() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2026, 11, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2026, 11, 10), amount = 300, currency = Currency.TWD), w.today).rule
        w.today = date(2026, 11, 12)
        w.rebind(card, w.otherBank)

        w.recurring.catchUp(date(2026, 12, 10))

        val records = w.cardRecords().sortedBy { it.date }
        assertEquals(listOf(date(2026, 11, 10), date(2026, 12, 10)), records.map { it.date })
        assertEquals(w.bank.id, records[0].accountId)
        assertEquals(w.otherBank.id, records[1].accountId)
        assertEquals(listOf(card.id, card.id), records.map { it.cardId })
        assertEquals(w.bank.id, w.recurring.get(rule.id)!!.accountId)
        assertEquals(600L, w.unpaid.of(card.id, date(2026, 12, 10)).unpaid)
        assertEquals(10_000L, w.balances.balanceOf(w.bank.id))
        assertEquals(5_000L, w.balances.balanceOf(w.otherBank.id))
    }

    @Test
    fun aCatchUpOfSeveralDueDatesSavesAllCardExpensesAndPostsTheRewardOfEachOnItsOwnDate() {
        val card = w.card(rate = "1")
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), amount = 1_000, currency = Currency.TWD), w.today)

        val result = w.recurring.catchUp(date(2027, 3, 10))

        assertEquals(CatchUpResult.Done(2), result)
        val records = w.cardRecords()
        assertEquals(listOf(date(2027, 1, 10), date(2027, 2, 10), date(2027, 3, 10)), records.map { it.date })
        assertEquals(listOf(10L, 10L, 10L), records.map { it.reward })
        assertEquals(records.map { it.date }, records.map { w.postedCash(it.id).single().date })
        assertEquals(3_000L, w.unpaid.of(card.id, date(2027, 3, 10)).unpaid)
    }

    @Test
    fun aGeneratedCardExpenseIsAGeneralRecordThatTheUserCanDeleteAndItsRewardGoesWithItAndTheDueDateIsNotGeneratedAgain() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, RecurringPeriod.DAILY, date(2027, 1, 10)), w.today)
        val record = w.cardRecords().single()
        assertEquals(1, w.postedCash(record.id).size)

        w.transactions.delete(record.id)

        assertEquals(emptyList(), w.records())
        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(date(2027, 1, 10)))
        assertEquals(emptyList(), w.records())
    }

    // ---- 產生規則: the immediate record of a save ----

    @Test
    fun aSaveOfACardRuleThatStartsTodayGeneratesTheRecordAtOnce() {
        val card = w.card()
        w.today = date(2027, 1, 10)

        val saved = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today)

        assertEquals(1, saved.generated)
        assertEquals(1, w.cardRecords().size)
        assertTrue(saved.rule.generated)
        assertEquals(date(2027, 1, 10), saved.rule.lastProcessedDue)
    }

    @Test
    fun aSaveOfACardRuleThatStartsLaterGeneratesNothingAtOnce() {
        val card = w.card()
        w.today = date(2027, 1, 10)

        val saved = w.recurring.create(w.cardRule(card, start = date(2027, 1, 11)), w.today)

        assertEquals(0, saved.generated)
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun anEditThatMakesTheStartDateTodayGeneratesNoRecordWhileTheCardOfTheRuleIsArchived() {
        val card = w.card()
        w.today = date(2027, 1, 9)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 12)), w.today).rule
        w.cards.archive(card.id)
        w.today = date(2027, 1, 12)

        val saved = w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 1, 12)), w.today)

        assertEquals(0, saved.generated)
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun anEditThatMakesTheStartDateTodayGeneratesTheRecordAtOnceWhenTheCardIsUsable() {
        val card = w.card()
        w.today = date(2027, 1, 9)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 12)), w.today).rule
        w.today = date(2027, 1, 12)

        val saved = w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 1, 12)), w.today)

        assertEquals(1, saved.generated)
        assertEquals(1, w.cardRecords().size)
    }

    // ---- 帳戶或分類無法使用: an archived card ----

    @Test
    fun aRuleWhoseCardIsArchivedMakesNoRecordAndTheListOfBlockersNamesTheCard() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today).rule
        w.cards.archive(card.id)

        val result = w.recurring.catchUp(date(2027, 3, 12))

        assertEquals(CatchUpResult.Done(0), result)
        assertEquals(1, w.cardRecords().size)
        assertEquals(listOf<RuleBlocker>(RuleBlocker.ArchivedCard(card.id)), w.recurring.blockers(w.recurring.get(rule.id)!!))
    }

    @Test
    fun theBlockersOfARuleListTheAccountThenTheCategoryThenTheCard() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 20)), w.today).rule
        w.cards.archive(card.id)
        w.accounts.archive(w.bank.id)
        w.categories.disable(w.food.id)

        assertEquals(
            listOf(RuleBlocker.ArchivedAccount(w.bank.id), RuleBlocker.DisabledCategory(w.food.id), RuleBlocker.ArchivedCard(card.id)),
            w.recurring.blockers(w.recurring.get(rule.id)!!),
        )
    }

    @Test
    fun aRuleWithAnArchivedCardAndAnArchivedAccountMakesNoRecord() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 20)), w.today)
        w.cards.archive(card.id)
        w.accounts.archive(w.bank.id)

        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(date(2027, 2, 20)))
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun theDueDatesOfTheTimeThatTheCardWasArchivedAreSkippedAfterTheRestoreAndTheNextDueDateGenerates() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today).rule
        w.cards.archive(card.id)
        w.today = date(2027, 3, 12)
        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(w.today))

        w.cards.unarchive(card.id)

        assertEquals(date(2027, 3, 10), w.recurring.get(rule.id)!!.lastProcessedDue)
        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(w.today))
        assertEquals(listOf(date(2027, 1, 10)), w.cardRecords().map { it.date })
        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(date(2027, 4, 9)))
        assertEquals(CatchUpResult.Done(1), w.recurring.catchUp(date(2027, 4, 10)))
        assertEquals(listOf(date(2027, 1, 10), date(2027, 4, 10)), w.cardRecords().map { it.date })
        assertEquals(3L, w.cardRecords().last().reward)
    }

    @Test
    fun theRestoreOfACardMakesNoRecordAndTheDueDateOfTodayGeneratesAtTheNextCatchUp() {
        val card = w.card()
        w.today = date(2027, 1, 9)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), period = RecurringPeriod.DAILY), w.today).rule
        w.cards.archive(card.id)
        w.today = date(2027, 1, 12)

        w.cards.unarchive(card.id)

        assertEquals(emptyList(), w.records())
        assertEquals(date(2027, 1, 11), w.recurring.get(rule.id)!!.lastProcessedDue)
        assertEquals(CatchUpResult.Done(1), w.recurring.catchUp(w.today))
        assertEquals(listOf(date(2027, 1, 12)), w.cardRecords().map { it.date })
    }

    @Test
    fun theRestoreOfACardSkipsTheDueDatesOfTheRulesOfThatCardOnly() {
        val card = w.card("玉山")
        val other = w.card("國泰")
        w.today = date(2027, 1, 9)
        val ofCard = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), period = RecurringPeriod.DAILY), w.today).rule
        val ofOther = w.recurring.create(w.cardRule(other, start = date(2027, 1, 10), period = RecurringPeriod.DAILY), w.today).rule
        val plain = w.recurring.create(RecurringRuleDraft(TransactionType.EXPENSE, 100, w.bank.id, null, w.food.id, RecurringPeriod.DAILY, date(2027, 1, 10)), w.today).rule
        w.cards.archive(card.id)
        w.cards.archive(other.id)
        w.today = date(2027, 1, 12)

        w.cards.unarchive(card.id)

        assertEquals(date(2027, 1, 11), w.recurring.get(ofCard.id)!!.lastProcessedDue)
        assertNull(w.recurring.get(ofOther.id)!!.lastProcessedDue)
        assertNull(w.recurring.get(plain.id)!!.lastProcessedDue)
    }

    @Test
    fun aPausedRuleOfARestoredCardStaysPausedAndItsEarlierDueDatesAreSkipped() {
        val card = w.card()
        w.today = date(2027, 1, 9)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), period = RecurringPeriod.DAILY), w.today).rule
        w.recurring.pause(rule.id)
        w.cards.archive(card.id)
        w.today = date(2027, 1, 12)

        w.cards.unarchive(card.id)

        val stored = w.recurring.get(rule.id)!!
        assertEquals(RecurringState.PAUSED, stored.state)
        assertEquals(date(2027, 1, 11), stored.lastProcessedDue)
        assertEquals(CatchUpResult.Done(0), w.recurring.catchUp(w.today))
    }

    @Test
    fun aRestoreThatTheCardRefusesSkipsNoDueDate() {
        val card = w.card()
        w.today = date(2027, 1, 9)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), period = RecurringPeriod.DAILY), w.today).rule
        w.cards.archive(card.id)
        w.accounts.archive(w.bank.id)
        w.today = date(2027, 1, 12)

        assertEquals(DomainError.CardBoundAccountArchived, errorOf { w.cards.unarchive(card.id) })

        assertNull(w.recurring.get(rule.id)!!.lastProcessedDue)
    }

    // ---- the checks of a rule with a card ----

    @Test
    fun aRuleCannotBeCreatedWithACardThatIsArchived() {
        val card = w.card()
        w.cards.archive(card.id)

        assertEquals(DomainError.RecordCardArchived, errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today) })

        assertEquals(emptyList(), w.recurring.list())
    }

    @Test
    fun aRuleCannotBeCreatedWithACardThatDoesNotExist() {
        val draft = RecurringRuleDraft(
            TransactionType.EXPENSE, 100, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, date(2027, 3, 1), cardId = "card-404",
        )

        assertEquals(DomainError.CardNotFound, errorOf { w.recurring.create(draft, w.today) })
    }

    @Test
    fun anEditKeepsTheArchivedCardOfTheRuleAndSavesWithoutARecord() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today).rule
        w.cards.archive(card.id)

        val saved = w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 3, 1), amount = 2_000), w.today)

        assertEquals(card.id, saved.rule.cardId)
        assertEquals(2_000L, saved.rule.amount)
        assertEquals(0, saved.generated)
    }

    @Test
    fun anEditCannotSelectAnotherArchivedCard() {
        val card = w.card("玉山")
        val other = w.card("國泰")
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today).rule
        w.cards.archive(other.id)

        assertEquals(
            DomainError.RecordCardArchived,
            errorOf { w.recurring.update(rule.id, w.cardRule(other, start = date(2027, 3, 1)), w.today) },
        )
        assertEquals(card.id, w.recurring.get(rule.id)!!.cardId)
    }

    @Test
    fun anEditCanChangeTheCardAndTheCurrencyAndTheRateOfTheRuleAndTheLaterRecordUsesTheNewValues() {
        val card = w.card("玉山")
        val other = w.card("國泰", rate = "2")
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 2, 10)), w.today).rule

        w.recurring.update(rule.id, w.cardRule(other, start = date(2027, 2, 10), amount = 3_000, currency = Currency.JPY, rate = "0.215"), w.today)
        w.recurring.catchUp(date(2027, 2, 10))

        val record = w.cardRecords().single()
        assertEquals(other.id, record.cardId)
        assertEquals(Currency.JPY, record.consumptionCurrency)
        assertEquals(3_000L, record.amount)
        assertEquals(645L, record.twdAmount)
        assertEquals(13L, record.reward)
    }

    @Test
    fun theRuleKeepsNoCreditedAmountSoARateChangeOfAnEditChangesTheCreditedAmountOfLaterRecords() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), rate = "32.5"), w.today).rule
        assertEquals(listOf(325L), w.cardRecords().map { it.twdAmount })

        w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 1, 10), rate = "33"), w.today)
        w.recurring.catchUp(date(2027, 2, 10))

        assertEquals(listOf(325L, 330L), w.cardRecords().map { it.twdAmount })
        assertEquals(ExchangeRate.parse("33"), w.recurring.get(rule.id)!!.rate)
    }

    @Test
    fun aRecordThatWasGeneratedBeforeAnEditKeepsItsOwnRateAndCredit() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 1, 10), rate = "32.5"), w.today).rule

        w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 1, 10), rate = "40"), w.today)

        val record = w.cardRecords().single()
        assertEquals(ExchangeRate.parse("32.5"), record.rate)
        assertEquals(325L, record.twdAmount)
    }

    @Test
    fun aForeignCardRuleNeedsARate() {
        val card = w.card()

        assertEquals(
            DomainError.RecordRateRequired,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), rate = null), w.today) },
        )
    }

    @Test
    fun aCardRuleTakesARateUpTo9999Point999999AndRefusesALargerOne() {
        val card = w.card(rate = null, reward = null)

        w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 10_000, rate = "9999.999999"), w.today)

        assertEquals(
            DomainError.ExchangeRateTooLarge,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 10_000, rate = "10000"), w.today) },
        )
        assertEquals(1, w.recurring.list().size)
    }

    @Test
    fun aCardRuleInNewTaiwanDollarsTakesNoRate() {
        val card = w.card()

        assertEquals(
            DomainError.RecordRateNotAllowed,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), currency = Currency.TWD, rate = "32.5"), w.today) },
        )
    }

    @Test
    fun theAmountOfACardRuleIsCheckedInTheConsumptionCurrencyNotInTheCurrencyOfTheAccount() {
        val card = w.card(rate = null, reward = null)

        w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 99_999_999_999L, currency = Currency.USD, rate = "0.01"), w.today)
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 100_000_000_000L, rate = "0.01"), w.today) },
        )
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 1_000_000_000L, currency = Currency.TWD), w.today) },
        )
    }

    @Test
    fun aCardRuleWhoseCreditedAmountIsBelow1OrAbove999999999IsRefused() {
        val card = w.card(rate = null, reward = null)

        assertEquals(
            DomainError.CreditedAmountOutOfRange,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 1, rate = "0.01"), w.today) },
        )
        assertEquals(
            DomainError.CreditedAmountOutOfRange,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 99_999_999_999L, rate = "9999.999999"), w.today) },
        )
    }

    @Test
    fun anAmountOrARateThatMakesTheCreditedProductOverflowIsRefusedWithTheAmountOrRateErrorNotWithTheConversionError() {
        val card = w.card(rate = null, reward = null)
        val maxRate = ExchangeRate.ofMicros(9_999_999_999L)
        val overflowingRate = ExchangeRate.ofMicros(Long.MAX_VALUE)

        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 9_000_000_000_000_000_000L).copy(rate = maxRate), w.today) },
        )
        assertEquals(
            DomainError.ExchangeRateTooLarge,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 3, 1), amount = 99_999_999_999L).copy(rate = overflowingRate), w.today) },
        )
    }

    @Test
    fun anEditThatMakesTheCreditedProductOverflowIsRefusedWithTheAmountOrRateErrorAndKeepsTheRule() {
        val card = w.card(rate = null, reward = null)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today).rule

        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 3, 1), amount = 9_000_000_000_000_000_000L).copy(rate = ExchangeRate.ofMicros(9_999_999_999L)), w.today) },
        )
        assertEquals(
            DomainError.ExchangeRateTooLarge,
            errorOf { w.recurring.update(rule.id, w.cardRule(card, start = date(2027, 3, 1), amount = 99_999_999_999L).copy(rate = ExchangeRate.ofMicros(Long.MAX_VALUE)), w.today) },
        )
        assertEquals(rule, w.recurring.get(rule.id))
    }

    @Test
    fun theCheckOfTheAmountComesBeforeTheCheckOfTheCardAndTheCheckOfTheCardComesBeforeTheCheckOfTheStartDate() {
        val card = w.card()
        w.cards.archive(card.id)
        val tooSmall = w.cardRule(card, start = date(2027, 1, 1), amount = 0)
        val pastStart = w.cardRule(card, start = date(2027, 1, 1))

        assertEquals(DomainError.AmountOutOfRange, errorOf { w.recurring.create(tooSmall, w.today) })
        assertEquals(DomainError.RecordCardArchived, errorOf { w.recurring.create(pastStart, w.today) })
    }

    @Test
    fun theStartDateCheckStillAppliesToACardRuleWithAUsableCard() {
        val card = w.card()

        assertEquals(
            DomainError.StartDateBeforeToday,
            errorOf { w.recurring.create(w.cardRule(card, start = date(2027, 2, 19)), w.today) },
        )
    }

    @Test
    fun anIncomeRuleAndATransferRuleKeepNoCardEvenWhenTheDraftHasOne() {
        val card = w.card()
        val income = RecurringRuleDraft(
            TransactionType.INCOME, 100, w.bank.id, null, w.salary.id, RecurringPeriod.MONTHLY, date(2027, 3, 1),
            cardId = card.id, consumptionCurrency = Currency.USD,
        )
        val transfer = RecurringRuleDraft(
            TransactionType.TRANSFER, 100, w.bank.id, w.otherBank.id, null, RecurringPeriod.MONTHLY, date(2027, 3, 1),
            cardId = card.id, consumptionCurrency = Currency.USD,
        )

        val incomeRule = w.recurring.create(income, w.today).rule
        val transferRule = w.recurring.create(transfer, w.today).rule

        for (rule in listOf(incomeRule, transferRule)) {
            assertNull(rule.cardId)
            assertEquals(Currency.TWD, rule.consumptionCurrency)
        }
    }

    @Test
    fun aRuleThatPaysFromTheAccountKeepsNoCardAndTheConsumptionCurrencyNewTaiwanDollars() {
        val rule = w.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 100, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, date(2027, 3, 1),
                consumptionCurrency = Currency.USD,
            ),
            w.today,
        ).rule

        assertNull(rule.cardId)
        assertEquals(Currency.TWD, rule.consumptionCurrency)
    }

    @Test
    fun anEditCanMoveARuleFromTheCardBackToThePaymentFromTheAccount() {
        val card = w.card()
        w.today = date(2027, 1, 10)
        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 2, 10)), w.today).rule

        w.recurring.update(
            rule.id,
            RecurringRuleDraft(TransactionType.EXPENSE, 500, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, date(2027, 2, 10)),
            w.today,
        )
        w.recurring.catchUp(date(2027, 2, 10))

        val stored = w.recurring.get(rule.id)!!
        assertNull(stored.cardId)
        assertEquals(Currency.TWD, stored.consumptionCurrency)
        assertNull(stored.rate)
        val record = w.records().single()
        assertNull(record.cardId)
        assertEquals(500L, record.amount)
    }

    @Test
    fun theCardCurrencyAndTheRateOfARuleAreStoredOnTheRule() {
        val card = w.card()

        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today).rule

        val stored = w.recurring.get(rule.id)!!
        assertEquals(card.id, stored.cardId)
        assertEquals(Currency.USD, stored.consumptionCurrency)
        assertEquals(ExchangeRate.parse("32.5"), stored.rate)
        assertEquals(1_000L, stored.amount)
        assertEquals(w.bank.id, stored.accountId)
    }

    @Test
    fun aCardRuleOfAnotherAccountThanTheBoundAccountOfTheCardIsKeptAsItIs() {
        val card = w.card()
        w.rebind(card, w.otherBank)

        val rule = w.recurring.create(w.cardRule(card, start = date(2027, 3, 1)), w.today).rule

        assertEquals(w.bank.id, rule.accountId)
        assertEquals(card.id, rule.cardId)
    }

    @Test
    fun aCardExpenseOfARuleIsNotCountedAsABalanceChangeOfTheBoundAccountUntilThePaymentButTheUnpaidAmountOfTheCardGrows() {
        val card = w.card(rate = null, reward = null)
        w.today = date(2027, 1, 10)
        w.recurring.create(w.cardRule(card, start = date(2027, 1, 10)), w.today)

        assertEquals(10_000L, w.balances.balanceOf(w.bank.id))
        assertEquals(325L, w.unpaid.of(card.id, w.today).unpaid)
    }

    @Test
    fun aRuleOfAnotherTypeStillGeneratesItsRecordWithNoCardFields() {
        w.today = date(2027, 1, 10)
        w.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 100, w.bank.id, null, w.food.id, RecurringPeriod.DAILY, date(2027, 1, 10)),
            w.today,
        )

        val record = w.records().single()
        assertNull(record.cardId)
        assertEquals(Currency.TWD, record.consumptionCurrency)
        assertEquals(0L, record.reward)
    }
}
