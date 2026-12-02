package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An atomic write that only counts its runs, to show that a save, an edit and a delete each run as one unit. */
private class CountingAtomicWrite : AtomicWrite {
    var runs = 0

    override fun <T> run(block: () -> T): T {
        runs += 1
        return block()
    }
}

/**
 * The services of the card rewards over in-memory repositories. The clock never moves, so each save must get a later
 * save time from the services alone. The fixed categories exist as after the first open of the app, unless
 * [fixedCategories] is false. [archiveAccount] writes straight into the repository, so a test can reach an archived
 * reward account that the archive rule of a card would refuse.
 */
private class RewardWorld(fixedCategories: Boolean = true, atomic: AtomicWrite = AtomicWrite.None) {
    val accountRepository = InMemoryAccountRepository()
    val cardRepository = InMemoryCardRepository()
    val categoryRepository = InMemoryCategoryRepository()
    val transactionRepository = InMemoryTransactionRepository()
    val pointsRepository = InMemoryPointsRecordRepository()
    val paymentRepository = InMemoryCardPaymentRepository()
    val storeRepository = InMemoryStoreRepository()

    val accounts = AccountService(accountRepository, pointsRepository, cardRepository)
    val cards = CardService(cardRepository, accountRepository)
    val categories = CategoryService(categoryRepository)
    val transactions = TransactionService(
        transactionRepository, accountRepository, categoryRepository, clock = { 5_000L }, stores = storeRepository,
        cards = cardRepository, pointsRecords = pointsRepository, atomic = atomic,
    )
    val points = PointsService(pointsRepository, accountRepository, clock = { 5_000L })
    val balances = BalanceService(accountRepository, transactionRepository, pointsRepository, paymentRepository)
    val unpaid = CardUnpaidService(cardRepository, transactionRepository, paymentRepository)
    val monthly = MonthlyService(transactionRepository, categoryRepository, accountRepository, storeRepository)

    val day = CalendarDate(2026, 11, 25)
    val november = YearMonth(2026, 11)

    init {
        if (fixedCategories) categories.ensureFixedCategories()
    }

    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary = categories.add(CategoryType.INCOME, "薪資")
    val bank: Account = accounts.create("活存", AccountType.CURRENT, 10_000)
    val rewardBank: Account = accounts.create("回饋活存", AccountType.CURRENT, 1_000)
    val rewardCash: Account = accounts.create("回饋現金", AccountType.CASH, 0)
    val pointsA: Account = accounts.create("點數A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
    val pointsB: Account = accounts.create("點數B", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)

    fun fixedCategory(type: CategoryType, name: String) = categoryRepository.getAll().first { it.fixed && it.type == type && it.name == name }

    /** A card on [bank] with the rate [rate] percent (none for no rate) and the reward account [reward]. */
    fun card(name: String, rate: String?, reward: Account?): Card =
        cards.create(CardDraft(name, bank.id, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward?.id.takeIf { rate != null }))

    fun expense(
        card: Card?,
        amount: Long,
        reward: Long? = null,
        manual: Boolean = false,
        date: CalendarDate = day,
        categoryId: String = food.id,
        currency: Currency = Currency.TWD,
        rate: String? = null,
        twdAmount: Long? = null,
    ) = TransactionDraft(
        TransactionType.EXPENSE, date, amount, bank.id, categoryId = categoryId, cardId = card?.id, consumptionCurrency = currency,
        rate = rate?.let(ExchangeRate::parse), twdAmount = twdAmount, reward = reward, rewardManual = manual,
    )

    fun refund(card: Card, amount: Long, reward: Long? = null) = TransactionDraft(
        TransactionType.INCOME, day, amount, bank.id, categoryId = salary.id, cardId = card.id, reward = reward,
    )

    fun add(card: Card?, amount: Long, reward: Long? = null, manual: Boolean = false, date: CalendarDate = day): Transaction =
        transactions.add(expense(card, amount, reward, manual, date))

    fun postedCash(purchaseId: String): List<Transaction> = transactionRepository.getAll().filter { it.rewardForId == purchaseId }

    fun postedPoints(purchaseId: String): List<PointsRecord> = pointsRepository.getAll().filter { it.rewardForId == purchaseId }

    fun balance(account: Account): Long = balances.balanceOf(account.id)

    fun pointsBalance(account: Account): Long = points.balanceOf(account.id)

    fun archiveAccount(account: Account) {
        accountRepository.save(accountRepository.get(account.id)!!.copy(archived = true))
    }

    fun setRate(card: Card, rate: String?, reward: Account?) {
        cards.update(card.id, CardDraft(card.name, card.boundAccountId, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward?.id.takeIf { rate != null }))
    }
}

/**
 * The reward of a card expense and its posting to the reward account (信用卡.md 回饋 and 計算範例; 收支紀錄.md 固定分類的紀錄;
 * 帳戶管理.md 狀態, 點數帳戶, 功能權限; decisions D-89, D-90, D-91).
 */
class CardRewardTest {
    private val world = RewardWorld()
    private val cashCard = world.card("現金卡", "1.5", world.rewardBank)
    private val pointsCard = world.card("點數卡", "1", world.pointsA)

    // ---- 回饋: the formula and the three examples ----

    @Test
    fun aCreditedAmountOf1234AtTheRate1_5PercentGivesTheReward19() {
        assertEquals(19L, CardReward.calculate(1_234, RewardRate.parse("1.5")))

        val record = world.add(cashCard, 1_234)

        assertEquals(19L, record.reward)
        assertEquals(19L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aForeignExpenseOfUsd20_00AtTheRate31_50HasTheCreditedAmount630AndTheRate1PercentGivesTheReward6() {
        assertEquals(6L, CardReward.calculate(630, RewardRate.parse("1")))
        val oneCard = world.card("一趴卡", "1", world.rewardBank)

        val record = world.transactions.add(world.expense(oneCard, 2_000, currency = Currency.USD, rate = "31.5", twdAmount = 630))

        assertEquals(630L, record.creditedTwd)
        assertEquals(6L, record.reward)
        assertEquals(6L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aCreditedAmountOf100AtTheRate0_5PercentGivesTheRewardOneBecauseTheHalfRoundsUp() {
        assertEquals(1L, CardReward.calculate(100, RewardRate.parse("0.5")))
        val halfCard = world.card("半趴卡", "0.5", world.rewardBank)

        val record = world.add(halfCard, 100)

        assertEquals(1L, record.reward)
        assertEquals(1L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aCreditedAmountOf1233AtTheRate1_5PercentGivesTheReward18BecauseTheValue18_495IsBelowTheHalf() {
        assertEquals(18L, CardReward.calculate(1_233, RewardRate.parse("1.5")))

        assertEquals(18L, world.add(cashCard, 1_233).reward)
    }

    @Test
    fun aCreditedAmountOf80AtTheRate0_5PercentGivesTheReward0AndPostsNothing() {
        val halfCard = world.card("半趴卡", "0.5", world.rewardBank)

        val record = world.add(halfCard, 80)

        assertEquals(0L, record.reward)
        assertTrue(world.postedCash(record.id).isEmpty())
        assertTrue(world.postedPoints(record.id).isEmpty())
    }

    @Test
    fun theLargestCreditedAmountAtTheHighestRateGivesTheLargestReward() {
        val full = world.card("全額卡", "100", world.rewardBank)

        val record = world.add(full, 999_999_999)

        assertEquals(999_999_999L, record.reward)
        assertEquals(999_999_999L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun theRewardOfTheFormulaTableIsTheSameForEveryRow() {
        val rows = listOf(Triple(1_234L, "1.5", 19L), Triple(630L, "1", 6L), Triple(100L, "0.5", 1L), Triple(1_233L, "1.5", 18L), Triple(1L, "0.01", 0L), Triple(50L, "1", 1L), Triple(49L, "1", 0L))
        for ((credited, rate, expected) in rows) {
            assertEquals(expected, CardReward.calculate(credited, RewardRate.parse(rate)), "$credited at $rate")
        }
    }

    @Test
    fun aCardWithoutARateGivesNoRewardAndPostsNothing() {
        val plain = world.card("無回饋卡", null, null)

        val record = world.add(plain, 1_000)

        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertTrue(world.transactionRepository.getAll().none { it.rewardForId != null })
        assertTrue(world.pointsRepository.getAll().isEmpty())
    }

    @Test
    fun aCardWithoutARateGivesNoRewardEvenWhenTheDraftCarriesOne() {
        val plain = world.card("無回饋卡", null, null)

        val record = world.add(plain, 1_000, reward = 50, manual = true)

        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertTrue(world.pointsRepository.getAll().isEmpty())
        assertTrue(world.transactionRepository.getAll().none { it.rewardForId != null })
    }

    @Test
    fun aRefundHasNoRewardAndPostsNothingEvenWhenTheDraftCarriesOne() {
        val refund = world.transactions.add(world.refund(cashCard, 500, reward = 9))

        assertEquals(0L, refund.reward)
        assertFalse(refund.rewardManual)
        assertTrue(world.postedCash(refund.id).isEmpty())
    }

    @Test
    fun aRefundChangesNoRewardOfThePurchase() {
        val purchase = world.add(cashCard, 1_000)
        world.transactions.add(world.refund(cashCard, 400))

        assertEquals(15L, world.transactions.get(purchase.id)!!.reward)
        assertEquals(15L, world.postedCash(purchase.id).single().amount)
        assertEquals(1, world.transactionRepository.getAll().count { it.rewardForId != null })
    }

    @Test
    fun aCardExpenseInTheCategoryReconciliationAdjustmentHasNoReward() {
        val adjustment = world.fixedCategory(CategoryType.EXPENSE, "對帳調整")

        val record = world.transactions.add(world.expense(cashCard, 1_000, categoryId = adjustment.id, reward = 15))

        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aChangeOfTheRateOfACardAppliesOnlyToTheRecordsThatAreSavedLater() {
        val first = world.add(cashCard, 1_000)
        world.setRate(cashCard, "2", world.rewardBank)

        val second = world.add(cashCard, 1_000)

        assertEquals(15L, world.transactions.get(first.id)!!.reward)
        assertEquals(15L, world.postedCash(first.id).single().amount)
        assertEquals(20L, second.reward)
        assertEquals(20L, world.postedCash(second.id).single().amount)
    }

    // ---- the reward value and the manual mark of a card expense ----

    @Test
    fun aNewCardExpenseWithoutAFormValueGetsTheCalculatedRewardAndNoManualMark() {
        val record = world.add(cashCard, 1_000)

        assertEquals(15L, record.reward)
        assertFalse(record.rewardManual)
        assertEquals(record, world.transactions.get(record.id))
    }

    @Test
    fun aRewardThatTheUserChangedIsKeptWithTheManualMarkAndIsPosted() {
        val record = world.add(cashCard, 1_000, reward = 12, manual = true)

        assertEquals(12L, record.reward)
        assertTrue(record.rewardManual)
        assertEquals(12L, world.postedCash(record.id).single().amount)
        assertTrue(world.transactions.get(record.id)!!.rewardManual)
    }

    @Test
    fun aFormValueWithoutTheManualMarkIsKeptAsItIsAndHasNoMark() {
        val record = world.add(cashCard, 1_000, reward = 15, manual = false)

        assertEquals(15L, record.reward)
        assertFalse(record.rewardManual)
    }

    @Test
    fun aManualRewardOfZeroIsKeptWithTheMarkAndPostsNothing() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)

        assertEquals(0L, record.reward)
        assertTrue(record.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aRewardCanBeAnyIntegerFrom0To999999999AndNothingOutsideIt() {
        assertEquals(999_999_999L, world.add(cashCard, 1_000, reward = 999_999_999, manual = true).reward)
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.add(cashCard, 1_000, reward = 1_000_000_000, manual = true) })
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.add(cashCard, 1_000, reward = -1, manual = true) })
    }

    @Test
    fun aRewardOutsideTheRangeSavesNothingAndPostsNothing() {
        errorOf { world.add(cashCard, 1_000, reward = 1_000_000_000, manual = true) }

        assertTrue(world.transactionRepository.getAll().isEmpty())
        assertTrue(world.pointsRepository.getAll().isEmpty())
    }

    @Test
    fun theRewardRangeIsCheckedAfterTheOtherChecksOfTheRecord() {
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.add(cashCard, 0, reward = -1, manual = true) })
        assertEquals(DomainError.CardNotFound, errorOf { world.transactions.add(world.expense(cashCard, 1_000, reward = -1).copy(cardId = "missing")) })
        assertEquals(
            DomainError.CategoryTypeMismatch,
            errorOf { world.transactions.add(world.expense(cashCard, 1_000, reward = -1, categoryId = world.salary.id)) },
        )
    }

    @Test
    fun theCheckOfADraftRefusesARewardOutsideTheRangeAndAcceptsTheLimits() {
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.check(world.expense(cashCard, 1_000, reward = 1_000_000_000)) })
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.check(world.expense(cashCard, 1_000, reward = -1)) })
        world.transactions.check(world.expense(cashCard, 1_000, reward = 0))
        world.transactions.check(world.expense(cashCard, 1_000, reward = 999_999_999))
        assertTrue(world.transactionRepository.getAll().isEmpty())
    }

    @Test
    fun aRecordWithoutACardHasNoRewardAndNoManualMarkEvenWhenTheDraftCarriesOne() {
        val record = world.transactions.add(world.expense(null, 1_000, reward = 30, manual = true))

        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertTrue(world.transactionRepository.getAll().none { it.rewardForId != null })
    }

    @Test
    fun aFormValueOutsideTheRangeIsRefusedAlsoForARecordWithoutACard() {
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.add(world.expense(null, 1_000, reward = -5)) })
    }

    // ---- 入帳日期, 現金回饋, 點數回饋 ----

    @Test
    fun aCashRewardIsAnIncomeOnTheRewardAccountInTheFixedCategoryOnThePurchaseDate() {
        val date = CalendarDate(2026, 11, 20)
        val record = world.add(cashCard, 1_234, date = date)

        val posted = world.postedCash(record.id).single()

        assertEquals(TransactionType.INCOME, posted.type)
        assertEquals(world.rewardBank.id, posted.accountId)
        assertEquals(world.fixedCategory(CategoryType.INCOME, "信用卡回饋").id, posted.categoryId)
        assertEquals(19L, posted.amount)
        assertEquals(date, posted.date)
        assertNull(posted.cardId)
        assertTrue(posted.isPostedReward)
        assertEquals(1_019L, world.balance(world.rewardBank))
    }

    @Test
    fun aCashRewardCountsInTheIncomeOfTheMonthOfThePurchase() {
        world.add(cashCard, 1_234, date = CalendarDate(2026, 11, 20))
        world.add(cashCard, 1_000, date = CalendarDate(2026, 12, 2))

        val income = world.monthly.categoryTotals(world.november, CategoryType.INCOME)

        assertEquals(listOf("信用卡回饋" to 19L), income.rows.map { it.category.name to it.amount })
        assertEquals(19L, income.total)
    }

    @Test
    fun aPointsRewardIsAnIncreaseRecordWithTheOriginRewardOnThePointsAccountOnThePurchaseDate() {
        val date = CalendarDate(2026, 11, 20)
        val record = world.add(pointsCard, 1_234, date = date)

        val posted = world.postedPoints(record.id).single()

        assertEquals(world.pointsA.id, posted.accountId)
        assertEquals(PointsRecordType.INCREASE, posted.type)
        assertEquals(PointsRecordOrigin.CARD_REWARD, posted.origin)
        assertEquals(12L, posted.points)
        assertEquals(date, posted.date)
        assertEquals(12L, world.pointsBalance(world.pointsA))
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aPointsRewardIsNotAMoneyRecordAndShowsInNoMonthList() {
        val record = world.add(pointsCard, 1_234)

        assertEquals(listOf(record.id), world.monthly.transactionsIn(world.november).map { it.id })
        assertEquals(listOf(12L), world.points.list(world.pointsA.id).map { it.points })
    }

    @Test
    fun aRewardDoesNotLowerTheUnpaidAmountOfTheCard() {
        world.add(cashCard, 1_000)

        assertEquals(1_000L, world.unpaid.of(cashCard.id, world.day).unpaid)
    }

    // ---- 與消費的連結: one rule for each row ----

    @Test
    fun aChangeOfTheRewardValueChangesThePostedCashRewardAndKeepsItsRecord() {
        val record = world.add(cashCard, 1_000)
        val before = world.postedCash(record.id).single()

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 40, manual = true))

        val after = world.postedCash(record.id).single()
        assertEquals(before.id, after.id)
        assertEquals(40L, after.amount)
        assertEquals(40L, world.transactions.get(record.id)!!.reward)
        assertEquals(1_040L, world.balance(world.rewardBank))
        assertEquals(1, world.transactionRepository.getAll().count { it.rewardForId != null })
    }

    @Test
    fun aChangeOfTheRewardValueChangesThePostedPointsRewardAndKeepsItsRecord() {
        val record = world.add(pointsCard, 1_000)
        val before = world.postedPoints(record.id).single()

        world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 25, manual = true))

        val after = world.postedPoints(record.id).single()
        assertEquals(before.id, after.id)
        assertEquals(25L, after.points)
        assertEquals(25L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aChangeOfTheAmountCalculatesTheRewardAgainWhenTheDraftCarriesNoValue() {
        val record = world.add(cashCard, 1_000)

        world.transactions.edit(record.id, world.expense(cashCard, 2_000))

        assertEquals(30L, world.transactions.get(record.id)!!.reward)
        assertEquals(30L, world.postedCash(record.id).single().amount)
    }

    // ---- an edit without a form value keeps the saved reward (收支紀錄-新增編輯.md 回饋; 信用卡.md 回饋) ----

    private fun withNote(draft: TransactionDraft, note: String) = draft.copy(note = note)

    @Test
    fun anEditOfOnlyTheNoteAfterTheRateOfTheCardChangedKeepsTheSavedRewardAndThePostedCashReward() {
        val record = world.add(cashCard, 1_000)
        world.setRate(cashCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, withNote(world.expense(cashCard, 1_000), "午餐"))

        assertEquals(15L, edited.reward)
        assertFalse(edited.rewardManual)
        assertEquals(15L, world.transactions.get(record.id)!!.reward)
        assertEquals(15L, world.postedCash(record.id).single().amount)
        assertEquals(1_015L, world.balance(world.rewardBank))
    }

    @Test
    fun anEditOfOnlyTheNoteAfterTheRateOfTheCardChangedKeepsTheSavedRewardAndThePostedPointsReward() {
        val record = world.add(pointsCard, 1_000)
        world.setRate(pointsCard, "3", world.pointsA)

        val edited = world.transactions.edit(record.id, withNote(world.expense(pointsCard, 1_000), "午餐"))

        assertEquals(10L, edited.reward)
        assertEquals(10L, world.postedPoints(record.id).single().points)
        assertEquals(10L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun anEditOfOnlyTheNoteOfARecordWithAManualRewardKeepsTheValueTheMarkAndThePostedReward() {
        val record = world.add(cashCard, 1_000, reward = 12, manual = true)

        val edited = world.transactions.edit(record.id, withNote(world.expense(cashCard, 1_000), "午餐"))

        assertEquals(12L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.transactions.get(record.id)!!.rewardManual)
        assertEquals(12L, world.postedCash(record.id).single().amount)
        assertEquals(1_012L, world.balance(world.rewardBank))
    }

    @Test
    fun aManualRewardStaysWhenTheAmountChangesAndTheDraftCarriesNoValue() {
        val record = world.add(cashCard, 1_000, reward = 12, manual = true)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 2_000))

        assertEquals(12L, edited.reward)
        assertTrue(edited.rewardManual)
        assertEquals(12L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aManualRewardOfZeroStaysWhenTheNoteChangesAndPostsNothing() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)

        val edited = world.transactions.edit(record.id, withNote(world.expense(cashCard, 1_000), "午餐"))

        assertEquals(0L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun anEditOfOnlyTheNoteOfAForeignCurrencyExpenseKeepsTheSavedReward() {
        val oneCard = world.card("一趴卡", "1", world.rewardBank)
        val draft = world.expense(oneCard, 2_000, currency = Currency.USD, rate = "31.5", twdAmount = 630)
        val record = world.transactions.add(draft)
        world.setRate(oneCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, withNote(draft, "午餐"))

        assertEquals(6L, record.reward)
        assertEquals(6L, edited.reward)
        assertEquals(6L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeOfTheCreditedAmountOfARecordThatIsNotManualCalculatesTheRewardAgainWithTheCurrentRate() {
        val record = world.add(cashCard, 1_000)
        world.setRate(cashCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_100))

        assertEquals(22L, edited.reward)
        assertEquals(22L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeOfThePaymentMethodToTheCardCalculatesTheRewardWithTheCurrentRateOfTheCard() {
        val record = world.add(null, 1_000)
        world.setRate(cashCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_000))

        assertEquals(20L, edited.reward)
        assertEquals(20L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeBackFromTheCategoryReconciliationAdjustmentCalculatesTheRewardWithTheCurrentRate() {
        val adjustment = world.fixedCategory(CategoryType.EXPENSE, "對帳調整")
        val record = world.add(cashCard, 1_000)
        world.transactions.edit(record.id, world.expense(cashCard, 1_000, categoryId = adjustment.id))
        assertTrue(world.postedCash(record.id).isEmpty())
        world.setRate(cashCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_000))

        assertEquals(20L, edited.reward)
        assertFalse(edited.rewardManual)
        assertEquals(20L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeOfTheRewardToZeroDeletesThePostedRewardAndAChangeBackPostsItAgain() {
        val record = world.add(cashCard, 1_000)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 0, manual = true))
        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 7, manual = true))
        assertEquals(7L, world.postedCash(record.id).single().amount)
        assertEquals(1_007L, world.balance(world.rewardBank))
    }

    @Test
    fun aChangeOfThePurchaseDateMovesThePostedCashRewardAndThePostedPointsRewardToTheNewDate() {
        val cash = world.add(cashCard, 1_000)
        val points = world.add(pointsCard, 1_000)
        val newDate = CalendarDate(2026, 11, 3)

        world.transactions.edit(cash.id, world.expense(cashCard, 1_000, date = newDate))
        world.transactions.edit(points.id, world.expense(pointsCard, 1_000, date = newDate))

        assertEquals(newDate, world.postedCash(cash.id).single().date)
        assertEquals(newDate, world.postedPoints(points.id).single().date)
    }

    @Test
    fun theDeleteOfAPurchaseDeletesItsPostedCashReward() {
        val record = world.add(cashCard, 1_000)
        val other = world.add(cashCard, 2_000)

        world.transactions.delete(record.id)

        assertTrue(world.postedCash(record.id).isEmpty())
        assertNull(world.transactions.get(record.id))
        assertEquals(30L, world.postedCash(other.id).single().amount)
        assertEquals(1_030L, world.balance(world.rewardBank))
    }

    @Test
    fun theDeleteOfAPurchaseDeletesItsPostedPointsReward() {
        val record = world.add(pointsCard, 1_000)
        val other = world.add(pointsCard, 2_000)

        world.transactions.delete(record.id)

        assertTrue(world.postedPoints(record.id).isEmpty())
        assertEquals(20L, world.postedPoints(other.id).single().points)
        assertEquals(20L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aChangeOfACardExpenseToAccountDebitDeletesTheCashIncomeOfTheCategoryCardReward() {
        val record = world.add(cashCard, 1_000)

        val edited = world.transactions.edit(record.id, world.expense(null, 1_000))

        assertNull(edited.cardId)
        assertEquals(0L, edited.reward)
        assertFalse(edited.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(9_000L, world.balance(world.bank))
    }

    @Test
    fun aChangeOfACardExpenseToAccountDebitDeletesThePostedPointsReward() {
        val record = world.add(pointsCard, 1_000)

        world.transactions.edit(record.id, world.expense(null, 1_000))

        assertTrue(world.postedPoints(record.id).isEmpty())
        assertEquals(0L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aChangeToACardWithoutARateDeletesThePostedCashRewardAndThePostedPointsReward() {
        val plain = world.card("無回饋卡", null, null)
        val cash = world.add(cashCard, 1_000)
        val points = world.add(pointsCard, 1_000)

        val editedCash = world.transactions.edit(cash.id, world.expense(plain, 1_000, reward = 15, manual = true))
        world.transactions.edit(points.id, world.expense(plain, 1_000))

        assertEquals(0L, editedCash.reward)
        assertFalse(editedCash.rewardManual)
        assertEquals(plain.id, editedCash.cardId)
        assertTrue(world.postedCash(cash.id).isEmpty())
        assertTrue(world.postedPoints(points.id).isEmpty())
    }

    @Test
    fun aChangeToTheCategoryReconciliationAdjustmentDeletesThePostedRewardAndAChangeBackPostsTheFormValueAgain() {
        val adjustment = world.fixedCategory(CategoryType.EXPENSE, "對帳調整")
        val record = world.add(cashCard, 1_000)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_000, categoryId = adjustment.id, reward = 15))
        assertEquals(0L, edited.reward)
        assertTrue(world.postedCash(record.id).isEmpty())

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 11, manual = true))
        assertEquals(11L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeToAnotherCardWithAPointsRewardPostsTheFormValueAsAnIncreaseOnThePointsAccountOfTheNewCard() {
        val cardB = world.card("卡B", "2", world.pointsB)
        val record = world.add(cashCard, 1_000)

        val edited = world.transactions.edit(record.id, world.expense(cardB, 1_000, reward = 33, manual = true))

        assertEquals(33L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
        val posted = world.postedPoints(record.id).single()
        assertEquals(world.pointsB.id, posted.accountId)
        assertEquals(PointsRecordType.INCREASE, posted.type)
        assertEquals(PointsRecordOrigin.CARD_REWARD, posted.origin)
        assertEquals(33L, posted.points)
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(33L, world.pointsBalance(world.pointsB))
    }

    @Test
    fun aChangeToAnotherCardWithACashRewardDeletesThePointsRewardAndPostsTheCashIncomeOnTheAccountOfTheNewCard() {
        val cardB = world.card("卡B", "2", world.rewardCash)
        val record = world.add(pointsCard, 1_000)

        world.transactions.edit(record.id, world.expense(cardB, 1_000, reward = 20))

        assertTrue(world.postedPoints(record.id).isEmpty())
        val posted = world.postedCash(record.id).single()
        assertEquals(world.rewardCash.id, posted.accountId)
        assertEquals(20L, posted.amount)
        assertEquals(0L, world.pointsBalance(world.pointsA))
        assertEquals(20L, world.balance(world.rewardCash))
    }

    @Test
    fun aChangeToAnotherCardWithACashRewardOnAnotherAccountMovesTheRewardToThatAccount() {
        val cardB = world.card("卡B", "2", world.rewardCash)
        val record = world.add(cashCard, 1_000)

        world.transactions.edit(record.id, world.expense(cardB, 1_000, reward = 20))

        val posted = world.postedCash(record.id).single()
        assertEquals(world.rewardCash.id, posted.accountId)
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(20L, world.balance(world.rewardCash))
    }

    @Test
    fun aChangeToAnotherCardPostsTheCalculatedRewardOfTheNewCardWhenTheDraftCarriesNoValue() {
        val cardB = world.card("卡B", "2", world.pointsB)
        val record = world.add(cashCard, 1_000)

        val edited = world.transactions.edit(record.id, world.expense(cardB, 1_000))

        assertEquals(20L, edited.reward)
        assertEquals(20L, world.postedPoints(record.id).single().points)
    }

    @Test
    fun aManualRewardStaysWhenTheCardChangesToAnotherCardAndThePostedRewardMovesToTheNewCard() {
        val cardB = world.card("卡B", "2", world.pointsB)
        val record = world.add(cashCard, 1_000, reward = 50, manual = true)

        val edited = world.transactions.edit(record.id, world.expense(cardB, 1_000))

        assertEquals(50L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.transactions.get(record.id)!!.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(50L, world.postedPoints(record.id).single().points)
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(50L, world.pointsBalance(world.pointsB))
    }

    @Test
    fun aManualRewardOfZeroStaysWhenTheCardChangesToAnotherCardAndPostsNothing() {
        val cardB = world.card("卡B", "2", world.rewardCash)
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)

        val edited = world.transactions.edit(record.id, world.expense(cardB, 1_000))

        assertEquals(0L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aManualRewardOfZeroKeepsTheMarkWhenTheCardLostItsRateAndNothingIsPosted() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)
        world.setRate(cashCard, null, null)

        val kept = world.transactions.edit(record.id, world.expense(cashCard, 1_000))

        assertEquals(0L, kept.reward)
        assertTrue(kept.rewardManual)
        assertTrue(world.transactions.get(record.id)!!.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aManualRewardOfZeroStaysZeroWhenTheCardGetsItsRateBackAndTheAmountChanges() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)
        world.setRate(cashCard, null, null)
        world.transactions.edit(record.id, world.expense(cashCard, 1_000))
        world.setRate(cashCard, "2", world.rewardBank)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 2_000))

        assertEquals(0L, edited.reward)
        assertTrue(edited.rewardManual)
        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))
    }

    @Test
    fun aPostedRewardKeepsItsAccountAndUnitWhenTheCardChangesItsRewardAccountToAPointsAccount() {
        val record = world.add(cashCard, 1_000)
        world.setRate(cashCard, "1.5", world.pointsB)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 40, manual = true))

        val posted = world.postedCash(record.id).single()
        assertEquals(world.rewardBank.id, posted.accountId)
        assertEquals(40L, posted.amount)
        assertTrue(world.pointsRepository.getAll().isEmpty())
        assertEquals(1_040L, world.balance(world.rewardBank))
    }

    @Test
    fun aPostedPointsRewardKeepsItsAccountAndUnitWhenTheCardChangesItsRewardAccountToACashAccount() {
        val record = world.add(pointsCard, 1_000)
        world.setRate(pointsCard, "1", world.rewardCash)

        world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 40, manual = true))

        val posted = world.postedPoints(record.id).single()
        assertEquals(world.pointsA.id, posted.accountId)
        assertEquals(40L, posted.points)
        assertTrue(world.transactionRepository.getAll().none { it.rewardForId != null })
        assertEquals(0L, world.balance(world.rewardCash))
    }

    @Test
    fun aPostedRewardKeepsItsAccountWhenTheCardLosesItsRateAndTheSavedValueStaysWithoutAFormValue() {
        val record = world.add(cashCard, 1_000)
        world.setRate(cashCard, null, null)

        val kept = world.transactions.edit(record.id, world.expense(cashCard, 3_000))

        assertEquals(15L, kept.reward)
        assertEquals(15L, world.postedCash(record.id).single().amount)
        assertEquals(world.rewardBank.id, world.postedCash(record.id).single().accountId)
    }

    @Test
    fun aPostedRewardChangesInItsOwnAccountWhenTheCardLostItsRateAndTheFormValueChanges() {
        val record = world.add(pointsCard, 1_000)
        world.setRate(pointsCard, null, null)

        val edited = world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 3, manual = true))

        assertEquals(3L, edited.reward)
        assertTrue(edited.rewardManual)
        val posted = world.postedPoints(record.id).single()
        assertEquals(world.pointsA.id, posted.accountId)
        assertEquals(3L, posted.points)
    }

    @Test
    fun aRecordWithTheManualMarkOfACardThatLostItsRateKeepsTheMarkWithoutAFormValue() {
        val record = world.add(cashCard, 1_000, reward = 12, manual = true)
        world.setRate(cashCard, null, null)

        val kept = world.transactions.edit(record.id, world.expense(cashCard, 1_000))

        assertEquals(12L, kept.reward)
        assertTrue(kept.rewardManual)
    }

    @Test
    fun aPostedRewardOfACardThatLostItsRateIsDeletedWhenTheFormValueIsZero() {
        val record = world.add(cashCard, 1_000)
        world.setRate(cashCard, null, null)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 0, manual = true))

        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aRecordWithoutAPostedRewardOfACardThatLostItsRateStaysWithoutReward() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)
        world.setRate(cashCard, null, null)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 5, manual = true))

        assertEquals(0L, edited.reward)
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aChangeOfTheRewardFromZeroToMoreThanZeroPostsToTheCurrentRewardAccountOfTheCard() {
        val record = world.add(cashCard, 1_000, reward = 0, manual = true)
        world.setRate(cashCard, "1.5", world.pointsB)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 9, manual = true))

        assertTrue(world.postedCash(record.id).isEmpty())
        val posted = world.postedPoints(record.id).single()
        assertEquals(world.pointsB.id, posted.accountId)
        assertEquals(9L, posted.points)
    }

    // ---- an archived reward account does not block ----

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhoseCashAccountIsArchivedChangesTheRewardRecordAndTheBalance() {
        val record = world.add(cashCard, 1_000)
        world.archiveAccount(world.rewardBank)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 40, manual = true))

        assertEquals(40L, world.postedCash(record.id).single().amount)
        assertEquals(1_040L, world.balance(world.rewardBank))
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhoseCashAccountIsArchivedMovesTheRewardRecordBecauseOfANewDate() {
        val record = world.add(cashCard, 1_000)
        world.archiveAccount(world.rewardBank)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, date = CalendarDate(2026, 11, 2)))

        assertEquals(CalendarDate(2026, 11, 2), world.postedCash(record.id).single().date)
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhoseCashAccountIsArchivedToZeroDeletesTheRewardRecord() {
        val record = world.add(cashCard, 1_000)
        world.archiveAccount(world.rewardBank)

        world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 0, manual = true))

        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhoseCashAccountIsArchivedWithoutAnyOtherChangeStillSaves() {
        val record = world.add(cashCard, 1_000)
        world.archiveAccount(world.rewardBank)

        val edited = world.transactions.edit(record.id, world.expense(cashCard, 1_000))

        assertEquals(15L, edited.reward)
        assertEquals(15L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhoseCashAccountIsArchivedToAnotherCardDeletesTheRewardRecord() {
        val record = world.add(cashCard, 1_000)
        world.archiveAccount(world.rewardBank)
        val plain = world.card("無回饋卡", null, null)

        world.transactions.edit(record.id, world.expense(plain, 1_000))

        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhosePointsAccountIsArchivedChangesTheRewardRecordAndThePointsBalance() {
        val record = world.add(pointsCard, 1_000)
        world.archiveAccount(world.pointsA)

        world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 25, manual = true))

        assertEquals(25L, world.postedPoints(record.id).single().points)
        assertEquals(25L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun theDeleteOfAPurchaseWhosePointsAccountIsArchivedDeletesTheRewardRecordAndLowersThePointsBalance() {
        val record = world.add(pointsCard, 1_000)
        world.archiveAccount(world.pointsA)

        world.transactions.delete(record.id)

        assertTrue(world.postedPoints(record.id).isEmpty())
        assertEquals(0L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aChangeToAccountDebitOfAPurchaseWhosePointsAccountIsArchivedDeletesTheRewardRecord() {
        val record = world.add(pointsCard, 1_000)
        world.archiveAccount(world.pointsA)

        world.transactions.edit(record.id, world.expense(null, 1_000))

        assertTrue(world.postedPoints(record.id).isEmpty())
    }

    @Test
    fun aRewardChangedFromZeroToMoreThanZeroPostsToAnArchivedPointsAccountWithoutBlocking() {
        val record = world.add(pointsCard, 1_000, reward = 0, manual = true)
        world.archiveAccount(world.pointsA)

        world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 6, manual = true))

        assertEquals(6L, world.postedPoints(record.id).single().points)
    }

    // ---- no minimum-balance check, and a points balance can go below 0 ----

    @Test
    fun aDeleteOfAPurchaseThatLowersTheRewardAccountBelowItsMinimumBalanceIsNotChecked() {
        val guarded = world.accounts.create("有下限", AccountType.CURRENT, 5_000, minimumBalance = 5_050)
        val card = world.card("下限卡", "10", guarded)
        val record = world.add(card, 1_000)
        assertEquals(5_100L, world.balance(guarded))

        world.transactions.delete(record.id)

        assertEquals(5_000L, world.balance(guarded))
        assertTrue(world.postedCash(record.id).isEmpty())
    }

    @Test
    fun aChangeOfTheRewardThatLowersTheRewardAccountBelowItsMinimumBalanceIsNotChecked() {
        val guarded = world.accounts.create("有下限", AccountType.CURRENT, 5_000, minimumBalance = 5_050)
        val card = world.card("下限卡", "10", guarded)
        val record = world.add(card, 1_000)

        world.transactions.edit(record.id, world.expense(card, 1_000, reward = 10, manual = true))

        assertEquals(5_010L, world.balance(guarded))
    }

    @Test
    fun aPostedRewardOnAnAccountBelowItsMinimumBalanceIsNotChecked() {
        val guarded = world.accounts.create("有下限", AccountType.CURRENT, 100, minimumBalance = 5_000)
        val card = world.card("下限卡", "1", guarded)

        val record = world.add(card, 1_000)

        assertEquals(10L, world.postedCash(record.id).single().amount)
    }

    @Test
    fun aDeleteOfAPurchaseCanLowerThePointsBalanceBelowZero() {
        val record = world.add(pointsCard, 5_000)
        world.points.add(world.pointsA.id, PointsRecordType.DECREASE, 30, world.day)
        assertEquals(20L, world.pointsBalance(world.pointsA))

        world.transactions.delete(record.id)

        assertEquals(-30L, world.pointsBalance(world.pointsA))
        assertTrue(world.postedPoints(record.id).isEmpty())
    }

    @Test
    fun aChangeOfTheRewardCanLowerThePointsBalanceBelowZero() {
        val record = world.add(pointsCard, 5_000)
        world.points.add(world.pointsA.id, PointsRecordType.DECREASE, 30, world.day)

        world.transactions.edit(record.id, world.expense(pointsCard, 5_000, reward = 5, manual = true))

        assertEquals(-25L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aChangeToAccountDebitCanLowerThePointsBalanceBelowZero() {
        val record = world.add(pointsCard, 5_000)
        world.points.add(world.pointsA.id, PointsRecordType.DECREASE, 30, world.day)

        world.transactions.edit(record.id, world.expense(null, 5_000))

        assertEquals(-30L, world.pointsBalance(world.pointsA))
    }

    // ---- 單獨操作: the posted reward cannot be edited or deleted alone ----

    @Test
    fun anEditOfThePostedCashRewardAloneIsRefusedAndTheRecordStaysAsItWas() {
        val purchase = world.add(cashCard, 1_000)
        val posted = world.postedCash(purchase.id).single()

        val error = errorOf {
            world.transactions.edit(posted.id, TransactionDraft(TransactionType.INCOME, world.day, 99, world.rewardBank.id, categoryId = posted.categoryId))
        }

        assertEquals(DomainError.RewardRecordLocked, error)
        assertEquals(posted, world.transactions.get(posted.id))
    }

    @Test
    fun aDeleteOfThePostedCashRewardAloneIsRefusedAndTheRecordStays() {
        val purchase = world.add(cashCard, 1_000)
        val posted = world.postedCash(purchase.id).single()

        val error = errorOf { world.transactions.delete(posted.id) }

        assertEquals(DomainError.RewardRecordLocked, error)
        assertEquals(posted, world.transactions.get(posted.id))
        assertEquals(1_015L, world.balance(world.rewardBank))
    }

    @Test
    fun anEditOfThePostedPointsRewardAloneIsRefusedAndTheRecordStaysAsItWas() {
        val purchase = world.add(pointsCard, 1_000)
        val posted = world.postedPoints(purchase.id).single()

        val error = errorOf { world.points.update(world.pointsA.id, posted.id, 99, world.day, "x") }

        assertEquals(DomainError.PointsRecordNotManual, error)
        assertEquals(posted, world.pointsRepository.get(posted.id))
    }

    @Test
    fun aDeleteOfThePostedPointsRewardAloneIsRefusedAndTheRecordStays() {
        val purchase = world.add(pointsCard, 1_000)
        val posted = world.postedPoints(purchase.id).single()

        val error = errorOf { world.points.delete(world.pointsA.id, posted.id) }

        assertEquals(DomainError.PointsRecordNotManual, error)
        assertEquals(posted, world.pointsRepository.get(posted.id))
    }

    @Test
    fun theEditOfARecordIsRefusedForAPostedRewardBeforeTheTypeCheckAndAfterTheMissingCheck() {
        val purchase = world.add(cashCard, 1_000)
        val posted = world.postedCash(purchase.id).single()

        val locked = errorOf {
            world.transactions.edit(posted.id, TransactionDraft(TransactionType.EXPENSE, world.day, 5, world.bank.id, categoryId = world.food.id))
        }
        val missing = errorOf { world.transactions.edit("transaction-99", world.expense(null, 5)) }

        assertEquals(DomainError.RewardRecordLocked, locked)
        assertEquals(DomainError.TransactionNotFound, missing)
        assertEquals(DomainError.TransactionNotFound, errorOf { world.transactions.delete("transaction-99") })
    }

    @Test
    fun aPurchaseThatIsNotARewardCanStillBeEditedAndDeleted() {
        val purchase = world.add(cashCard, 1_000)
        assertFalse(purchase.isPostedReward)
        val plain = world.transactions.add(world.expense(null, 100))

        world.transactions.edit(plain.id, world.expense(null, 200))
        world.transactions.delete(plain.id)

        assertNull(world.transactions.get(plain.id))
        assertNotNull(world.transactions.get(purchase.id))
    }

    // ---- the order of the checks and a refused save ----

    @Test
    fun aCashRewardWithoutTheFixedCategoryRefusesTheSaveAndSavesNothing() {
        val bare = RewardWorld(fixedCategories = false)
        val card = bare.card("現金卡", "1.5", bare.rewardBank)

        val error = errorOf { bare.add(card, 1_000) }

        assertEquals(DomainError.FixedCategoryMissing, error)
        assertTrue(bare.transactionRepository.getAll().isEmpty())
    }

    @Test
    fun aPointsRewardNeedsNoFixedCategoryAndARewardOfZeroNeedsNone() {
        val bare = RewardWorld(fixedCategories = false)
        val pointsCardOfBare = bare.card("點數卡", "1", bare.pointsA)
        val cashCardOfBare = bare.card("現金卡", "1.5", bare.rewardBank)

        val points = bare.add(pointsCardOfBare, 1_000)
        val zero = bare.add(cashCardOfBare, 1_000, reward = 0, manual = true)

        assertEquals(10L, bare.postedPoints(points.id).single().points)
        assertTrue(bare.postedCash(zero.id).isEmpty())
    }

    @Test
    fun anEditThatNeedsAMissingFixedCategoryKeepsThePurchaseAndItsOldRewardAsTheyWere() {
        val bare = RewardWorld(fixedCategories = false)
        val cardA = bare.card("點數卡", "1", bare.pointsA)
        val cardB = bare.card("現金卡", "1.5", bare.rewardBank)
        val record = bare.add(cardA, 1_000)
        val before = bare.transactions.get(record.id)

        val error = errorOf { bare.transactions.edit(record.id, bare.expense(cardB, 1_000)) }

        assertEquals(DomainError.FixedCategoryMissing, error)
        assertEquals(before, bare.transactions.get(record.id))
        assertEquals(10L, bare.postedPoints(record.id).single().points)
    }

    @Test
    fun anEditThatTheRecordChecksRefuseKeepsThePostedRewardAsItWas() {
        val purchase = world.add(cashCard, 1_000)
        val posted = world.postedCash(purchase.id).single()

        val error = errorOf { world.transactions.edit(purchase.id, world.expense(cashCard, 0)) }

        assertEquals(DomainError.AmountOutOfRange, error)
        assertEquals(posted, world.postedCash(purchase.id).single())
        assertEquals(15L, world.transactions.get(purchase.id)!!.reward)
    }

    @Test
    fun aSaveAnEditAndADeleteEachRunAsOneUnitOfWrites() {
        val counting = CountingAtomicWrite()
        val counted = RewardWorld(atomic = counting)
        val card = counted.card("現金卡", "1.5", counted.rewardBank)

        val record = counted.add(card, 1_000)
        assertEquals(1, counting.runs)
        counted.transactions.edit(record.id, counted.expense(card, 2_000))
        assertEquals(2, counting.runs)
        counted.transactions.delete(record.id)
        assertEquals(3, counting.runs)
    }

    // ---- ids and the first reward of a new database ----

    @Test
    fun theFirstCardExpenseOfANewDatabasePostsItsFirstCashRewardAndFirstPointsReward() {
        val first = world.add(cashCard, 1_000)
        val second = world.add(pointsCard, 1_000)

        assertEquals("transaction-1", first.id)
        assertEquals("transaction-2", world.postedCash(first.id).single().id)
        assertEquals("transaction-3", second.id)
        assertEquals("points-record-1", world.postedPoints(second.id).single().id)
    }

    @Test
    fun theIdsOfPostedPointsRewardsAndOfManualPointsRecordsNeverCollide() {
        val first = world.add(pointsCard, 1_000)
        val manual = world.points.add(world.pointsA.id, PointsRecordType.INCREASE, 5, world.day)
        val second = world.add(pointsCard, 2_000)
        val manualAgain = world.points.add(world.pointsA.id, PointsRecordType.DECREASE, 1, world.day)

        val ids = world.pointsRepository.getAll().map { it.id }
        assertEquals(4, ids.toSet().size)
        assertEquals(listOf("points-record-1", "points-record-2", "points-record-3", "points-record-4"), ids)
        assertEquals("points-record-2", manual.id)
        assertEquals("points-record-4", manualAgain.id)
        assertEquals(10L, world.postedPoints(first.id).single().points)
        assertEquals(20L, world.postedPoints(second.id).single().points)
        assertEquals(34L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun aPostedRewardGetsALaterSaveTimeAndCreationOrderThanEveryStoredRecord() {
        val first = world.add(cashCard, 1_000)
        val second = world.add(cashCard, 2_000)

        val firstReward = world.postedCash(first.id).single()
        val secondReward = world.postedCash(second.id).single()

        assertTrue(firstReward.createdOrder > first.createdOrder)
        assertTrue(second.createdOrder > firstReward.createdOrder)
        assertTrue(secondReward.createdOrder > second.createdOrder)
        assertTrue(firstReward.savedAt > first.savedAt)
        assertTrue(secondReward.savedAt > second.savedAt)
    }

    // ---- one record of a fixed value: a refused refund edit, a card record of a stage-3 file ----

    @Test
    fun aRecordOfStage3WithoutTheRewardFieldsReadsAsNoReward() {
        val plain = Transaction(id = "t", type = TransactionType.EXPENSE, date = world.day, amount = 5, accountId = "a", createdOrder = 1)

        assertEquals(0L, plain.reward)
        assertFalse(plain.rewardManual)
        assertNull(plain.rewardForId)
        assertFalse(plain.isPostedReward)
    }

    @Test
    fun aRefundEditKeepsNoRewardAndTheRefundDoesNotPostOnEdit() {
        val refund = world.transactions.add(world.refund(cashCard, 500))

        val edited = world.transactions.edit(refund.id, world.refund(cashCard, 800, reward = 4))

        assertEquals(0L, edited.reward)
        assertTrue(world.postedCash(refund.id).isEmpty())
    }

    // ---- QA round 1 (NORMAL-001, INVAL-001, INVAL-002, BOUND-001, DATA-004, DATA-006, DATA-008): rules that no test asserted ----

    @Test
    fun aRateWithTwoDecimalsIsUsedInFullSoTheCreditedAmount1000At12_34PercentGivesTheReward123() {
        assertEquals(123L, CardReward.calculate(1_000, RewardRate.parse("12.34")))
        // A rate cut to one decimal (12.3) would still give 123 for 1,000, so these rows tell the full rate from the cut one.
        assertEquals(617L, CardReward.calculate(5_000, RewardRate.parse("12.34")))
        assertEquals(1L, CardReward.calculate(1_000, RewardRate.parse("0.05")))
        assertEquals(3L, CardReward.calculate(1_000, RewardRate.parse("0.25")))
        val card = world.card("十二卡", "12.34", world.rewardBank)

        val record = world.add(card, 1_000)

        assertEquals(123L, record.reward)
        assertFalse(record.rewardManual)
        assertEquals(123L, world.postedCash(record.id).single().amount)
        assertEquals(1_123L, world.balance(world.rewardBank))
        assertEquals(617L, world.add(card, 5_000).reward)
    }

    @Test
    fun theHalfRoundsUpAtTheRates0_5And1WhileTheValueJustBelowTheHalfRoundsDown() {
        // 99 x 0.5% = 0.495, 150 x 1% = 1.5 (exact half), 149 x 1% = 1.49
        assertEquals(0L, CardReward.calculate(99, RewardRate.parse("0.5")))
        assertEquals(2L, CardReward.calculate(150, RewardRate.parse("1")))
        assertEquals(1L, CardReward.calculate(149, RewardRate.parse("1")))
        val halfCard = world.card("半趴卡", "0.5", world.rewardBank)
        val oneCard = world.card("一趴卡", "1", world.rewardBank)

        assertEquals(0L, world.add(halfCard, 99).reward)
        assertEquals(2L, world.add(oneCard, 150).reward)
        assertEquals(1L, world.add(oneCard, 149).reward)
    }

    @Test
    fun anEditOfACardExpenseToARewardOutsideTheRangeIsRefusedAndTheSavedRewardAndThePostedCashRewardStay() {
        val record = world.add(cashCard, 1_000)
        val posted = world.postedCash(record.id).single()

        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = 1_000_000_000, manual = true)) })
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.edit(record.id, world.expense(cashCard, 1_000, reward = -1, manual = true)) })

        assertEquals(record, world.transactions.get(record.id))
        assertEquals(15L, world.transactions.get(record.id)!!.reward)
        assertFalse(world.transactions.get(record.id)!!.rewardManual)
        assertEquals(listOf(posted), world.postedCash(record.id))
        assertEquals(1_015L, world.balance(world.rewardBank))
    }

    @Test
    fun anEditOfACardExpenseToARewardOutsideTheRangeIsRefusedAndTheSavedRewardAndThePostedPointsRewardStay() {
        val record = world.add(pointsCard, 1_000)
        val posted = world.postedPoints(record.id).single()

        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = 1_000_000_000, manual = true)) })
        assertEquals(DomainError.RewardOutOfRange, errorOf { world.transactions.edit(record.id, world.expense(pointsCard, 1_000, reward = -1, manual = true)) })

        assertEquals(record, world.transactions.get(record.id))
        assertEquals(listOf(posted), world.postedPoints(record.id))
        assertEquals(10L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun anEditOfTheAmountTheDateTheCategoryOrTheAccountOfThePostedCashRewardAloneIsRefusedAndTheRecordStaysAsItWas() {
        val purchase = world.add(cashCard, 1_234)
        val posted = world.postedCash(purchase.id).single()
        val otherIncome = world.categories.add(CategoryType.INCOME, "獎金")
        val drafts = listOf(
            TransactionDraft(TransactionType.INCOME, world.day, 30, world.rewardBank.id, categoryId = posted.categoryId),
            TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 21), posted.amount, world.rewardBank.id, categoryId = posted.categoryId),
            TransactionDraft(TransactionType.INCOME, world.day, posted.amount, world.rewardBank.id, categoryId = otherIncome.id),
            TransactionDraft(TransactionType.INCOME, world.day, posted.amount, world.bank.id, categoryId = posted.categoryId),
        )

        for (draft in drafts) {
            assertEquals(DomainError.RewardRecordLocked, errorOf { world.transactions.edit(posted.id, draft) }, draft.toString())
            assertEquals(posted, world.transactions.get(posted.id))
        }
        assertEquals(DomainError.RewardRecordLocked, errorOf { world.transactions.delete(posted.id) })

        assertEquals(posted, world.transactions.get(posted.id))
        assertEquals(1_019L, world.balance(world.rewardBank))
        assertEquals(10_000L, world.balance(world.bank))
    }

    @Test
    fun aManualIncomeInTheCategoryCardRewardCanBeAddedEditedAndDeletedAndTheBalanceFollows() {
        val purchase = world.add(cashCard, 1_000)
        val rewardCategory = world.fixedCategory(CategoryType.INCOME, "信用卡回饋")
        fun income(amount: Long) = TransactionDraft(TransactionType.INCOME, world.day, amount, world.rewardBank.id, categoryId = rewardCategory.id)

        val manual = world.transactions.add(income(50))
        assertNull(manual.rewardForId)
        assertFalse(manual.isPostedReward)
        assertEquals(1_065L, world.balance(world.rewardBank))

        world.transactions.edit(manual.id, income(60))
        assertEquals(60L, world.transactions.get(manual.id)!!.amount)
        assertEquals(1_075L, world.balance(world.rewardBank))

        world.transactions.delete(manual.id)
        assertNull(world.transactions.get(manual.id))
        assertEquals(1_015L, world.balance(world.rewardBank))
        assertEquals(15L, world.postedCash(purchase.id).single().amount)
    }

    @Test
    fun aChangeOfTheRewardOfThePurchaseStillChangesThePostedCashRewardAfterRefusedEditsOfTheRewardRecordAlone() {
        val purchase = world.add(cashCard, 1_234)
        val posted = world.postedCash(purchase.id).single()
        errorOf { world.transactions.edit(posted.id, TransactionDraft(TransactionType.INCOME, world.day, 30, world.rewardBank.id, categoryId = posted.categoryId)) }
        errorOf { world.transactions.delete(posted.id) }

        world.transactions.edit(purchase.id, world.expense(cashCard, 1_234, reward = 25, manual = true))

        assertEquals(25L, world.postedCash(purchase.id).single().amount)
        assertEquals(posted.id, world.postedCash(purchase.id).single().id)
        assertEquals(1_025L, world.balance(world.rewardBank))
    }

    @Test
    fun aRewardOf999999999OnAPointsAccountPostsAnIncreaseAndTheBalanceIsTheInitialPointsPlusTheReward() {
        val miles = world.accounts.create("里程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 100)
        val card = world.card("里程卡", "1", miles)

        val record = world.add(card, 1_000, reward = 999_999_999, manual = true)

        assertEquals(999_999_999L, record.reward)
        val posted = world.postedPoints(record.id).single()
        assertEquals(PointsRecordType.INCREASE, posted.type)
        assertEquals(PointsRecordOrigin.CARD_REWARD, posted.origin)
        assertEquals(999_999_999L, posted.points)
        assertEquals(1_000_000_099L, world.pointsBalance(miles))
        assertTrue(world.transactionRepository.getAll().none { it.rewardForId != null })
    }

    @Test
    fun aRewardOf999999999OnACashAccountPostsTheIncomeAndTheBalanceIsTheInitialBalancePlusTheReward() {
        val record = world.add(cashCard, 1_000, reward = 999_999_999, manual = true)

        val posted = world.postedCash(record.id).single()
        assertEquals(999_999_999L, posted.amount)
        assertEquals(world.rewardBank.id, posted.accountId)
        assertEquals(world.fixedCategory(CategoryType.INCOME, "信用卡回饋").id, posted.categoryId)
        assertEquals(1_000_000_999L, world.balance(world.rewardBank))
    }

    @Test
    fun aChangeOfAPointsRewardPurchaseToTheCategoryReconciliationAdjustmentDeletesThePostedPointsReward() {
        val adjustment = world.fixedCategory(CategoryType.EXPENSE, "對帳調整")
        val record = world.add(pointsCard, 630)
        assertEquals(6L, record.reward)
        assertEquals(6L, world.pointsBalance(world.pointsA))

        val edited = world.transactions.edit(record.id, world.expense(pointsCard, 630, categoryId = adjustment.id))

        assertEquals(0L, edited.reward)
        assertFalse(edited.rewardManual)
        assertEquals(adjustment.id, edited.categoryId)
        assertTrue(world.postedPoints(record.id).isEmpty())
        assertTrue(world.pointsRepository.getAll().isEmpty())
        assertEquals(0L, world.pointsBalance(world.pointsA))
    }

    @Test
    fun theDeleteOfAPurchaseAfterTheCardChangedItsRewardAccountToAPointsAccountDeletesTheCashRewardOnItsOriginalAccount() {
        val record = world.add(cashCard, 1_234)
        world.setRate(cashCard, "1.5", world.pointsB)
        world.transactions.edit(record.id, world.expense(cashCard, 1_234, reward = 25, manual = true))
        assertEquals(1_025L, world.balance(world.rewardBank))

        world.transactions.delete(record.id)

        assertTrue(world.postedCash(record.id).isEmpty())
        assertTrue(world.pointsRepository.getAll().isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(0L, world.pointsBalance(world.pointsB))
        assertNull(world.transactions.get(record.id))
    }

    @Test
    fun theDeleteOfAPurchaseAfterTheCardLostItsRateDeletesThePointsRewardOnItsOriginalAccount() {
        val record = world.add(pointsCard, 630)
        world.setRate(pointsCard, null, null)
        world.transactions.edit(record.id, world.expense(pointsCard, 630, reward = 8, manual = true))
        assertEquals(8L, world.pointsBalance(world.pointsA))

        world.transactions.delete(record.id)

        assertTrue(world.postedPoints(record.id).isEmpty())
        assertEquals(0L, world.pointsBalance(world.pointsA))
        assertNull(world.transactions.get(record.id))
    }

    @Test
    fun theDeleteOfAPurchaseAfterTheCardChangedItsRewardAccountToACashAccountDeletesThePointsRewardOnItsOriginalAccount() {
        val record = world.add(pointsCard, 630)
        world.setRate(pointsCard, "1", world.rewardCash)
        world.transactions.edit(record.id, world.expense(pointsCard, 630, reward = 9, manual = true))
        assertEquals(9L, world.pointsBalance(world.pointsA))

        world.transactions.delete(record.id)

        assertTrue(world.postedPoints(record.id).isEmpty())
        assertEquals(0L, world.pointsBalance(world.pointsA))
        assertEquals(0L, world.balance(world.rewardCash))
    }

    @Test
    fun theDeleteOfAPurchaseWhoseCashRewardAccountIsArchivedDeletesTheRewardRecordAndTheBalanceFollows() {
        val savings = world.accounts.create("儲蓄", AccountType.CURRENT, 500)
        val record = world.add(cashCard, 1_234)
        world.setRate(cashCard, "1.5", savings)
        world.archiveAccount(world.rewardBank)
        world.transactions.edit(record.id, world.expense(cashCard, 1_234, reward = 25, manual = true))
        assertEquals(1_025L, world.balance(world.rewardBank))

        world.transactions.delete(record.id)

        assertTrue(world.postedCash(record.id).isEmpty())
        assertEquals(1_000L, world.balance(world.rewardBank))
        assertEquals(500L, world.balance(savings))
        assertNull(world.transactions.get(record.id))
    }
}
