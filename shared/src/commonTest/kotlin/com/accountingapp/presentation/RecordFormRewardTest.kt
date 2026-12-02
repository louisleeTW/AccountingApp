package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The services over in-memory stores for the tests of the reward of the record form. The record service posts the rewards: it
 * gets the points repository, so a points reward lands where the points service reads it. The fixed categories exist as after
 * the first open of the app ([firstOpen] false leaves the database as new, see [prepareFirstOpen]).
 */
/** Counts the reads of every record, so a test can show that a read scans nothing. */
private class RewardReadCountingTransactions(
    private val inner: InMemoryTransactionRepository = InMemoryTransactionRepository(),
) : TransactionRepository by inner {
    var scans = 0

    override fun getAll(): List<Transaction> = inner.getAll().also { scans++ }

    override fun getAllWithItems(): List<Transaction> = inner.getAllWithItems().also { scans++ }
}

private class RewardReadCountingPoints(
    private val inner: InMemoryPointsRecordRepository = InMemoryPointsRecordRepository(),
) : PointsRecordRepository by inner {
    var scans = 0

    override fun getAll(): List<PointsRecord> = inner.getAll().also { scans++ }
}

private class RewardFormWorld(firstOpen: Boolean = true) {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = RewardReadCountingTransactions()
    val storeRepo = InMemoryStoreRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = RewardReadCountingPoints()
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cardService = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo, cards = cardRepo, pointsRecords = pointsRepo,
    )
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo)
    val points = PointsService(pointsRepo, accountRepo, clock = { 5_000L })
    val storeService = StoreService(storeRepo, transactionRepo)
    val today = CalendarDate(2026, 11, 25)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("31.50")) }

    init {
        if (firstOpen) prepareFirstOpen()
    }

    /** The work of the first open of the app (`AccountingServices.prepareOnFirstOpen`): the initial and the fixed categories. */
    fun prepareFirstOpen() {
        categories.seedDefaultsIfEmpty()
        categories.ensureFixedCategories()
    }

    val bank: Account get() = accountRepo.getAll().first { it.name == "活存" }
    val food: Category get() = categoryRepo.getAll().first { it.name == "餐飲" }
    val salary: Category get() = categoryRepo.getAll().first { it.name == "薪資" }

    fun createAccounts() {
        accounts.create("活存", AccountType.CURRENT, 10_000)
        accounts.create("回饋活存", AccountType.CURRENT, 1_000)
        accounts.create("點數A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
    }

    val rewardBank: Account get() = accountRepo.getAll().first { it.name == "回饋活存" }
    val pointsAccount: Account get() = accountRepo.getAll().first { it.name == "點數A" }

    fun fixed(type: CategoryType, name: String): Category = categoryRepo.getAll().first { it.fixed && it.type == type && it.name == name }

    /** A card on the account 活存 with the rate [rate] percent (null: no rate) and the reward account [reward]. */
    fun card(name: String, rate: String?, reward: Account? = rewardBank): Card =
        cardService.create(CardDraft(name, bank.id, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward?.id.takeIf { rate != null }))

    fun setRate(card: Card, rate: String?, reward: Account? = rewardBank) {
        cardService.update(card.id, CardDraft(card.name, card.boundAccountId, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward?.id.takeIf { rate != null }))
    }

    fun store(name: String = "全聯") = storeService.add(StoreDraft(name, null))

    fun newModel(editId: String? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId,
        fetchRate = { _, _, _ -> fetchAnswer() },
        stores = storeService, cards = cardService,
    )

    /** Opens the form and applies the three reads, as the screen does. */
    fun opened(editId: String? = null): RecordFormModel {
        val m = newModel(editId)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    /** An open add form of an expense of 活存 in the category 餐飲, paid with [card]; the amount is typed when [amount] is given. */
    fun cardForm(card: Card, amount: String? = null): RecordFormModel {
        val m = opened()
        m.selectAccount(bank.id)
        m.selectCategory(food.id)
        m.selectPaymentMethod(card.id)
        if (amount != null) m.setAmount(amount)
        return m
    }

    /** A card expense of [amount] TWD saved by the service, as an earlier save of the form would have stored it. */
    fun savedExpense(card: Card, amount: Long, reward: Long? = null, manual: Boolean = false, categoryId: String = food.id): Transaction =
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, today, amount, bank.id, categoryId = categoryId, cardId = card.id, reward = reward, rewardManual = manual,
            ),
        )

    fun save(m: RecordFormModel): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }

    fun savedOk(m: RecordFormModel) = assertIs<SaveOutcome.Saved>(save(m))

    fun postedCash(purchaseId: String): List<Transaction> = transactionRepo.getAll().filter { it.rewardForId == purchaseId }

    fun postedPoints(purchaseId: String): List<PointsRecord> = pointsRepo.getAll().filter { it.rewardForId == purchaseId }

    fun stored(id: String): Transaction = assertNotNull(transactions.get(id))
}

private fun rewardWorld(): RewardFormWorld = RewardFormWorld().also { it.createAccounts() }

/**
 * The reward field and the button 重新計算 of the record form (收支紀錄-新增編輯.md 表單 欄位「回饋」、「重新計算」, 情境「變更付款方式」、
 * 「點擊重新計算」, 「點擊儲存」; 信用卡.md 回饋; 收支紀錄.md 使用流程 step 12; decisions D-89, D-90, D-91).
 */
class RecordFormRewardTest {
    private val f = rewardWorld()
    private val cardA = f.card("卡A", "1")
    private val cardB = f.card("卡B", null)
    private val adjustment: Category get() = f.fixed(CategoryType.EXPENSE, "對帳調整")

    // ---- 表單: when the field shows, its texts, its default value ----

    @Test
    fun aNewCardExpenseOf1000WithACardOfOnePercentShowsTheReward10AndTheButtonRecalculate() {
        val m = f.cardForm(cardA)

        m.setAmount("1000")

        val view = m.view()
        assertTrue(view.showsReward)
        assertEquals("10", view.rewardText)
        assertTrue(view.showsRecalculate)
        assertTrue(view.recalculateEnabled)
        assertNull(view.recalculateDisabledTitle)
        assertNull(view.rewardError)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun theTextsOfTheRewardFieldAndOfTheButtonAreTheTextsOfTheDocument() {
        assertEquals("回饋 *", RecordRewardTexts.REWARD_LABEL)
        assertEquals("請輸入回饋", RecordRewardTexts.REWARD_PLACEHOLDER)
        assertEquals("請輸入回饋。", RecordRewardTexts.REWARD_REQUIRED)
        assertEquals("回饋須為 0 到 999,999,999 的整數。", RecordRewardTexts.REWARD_INVALID)
        assertEquals("重新計算", RecordRewardTexts.RECALCULATE_LABEL)
        assertEquals("此信用卡沒有回饋率", RecordRewardTexts.NO_RATE_TITLE)
        val view = f.cardForm(cardA, "1000").view()
        assertEquals("回饋 *", view.rewardLabel)
        assertEquals("請輸入回饋", view.rewardPlaceholder)
        assertEquals("重新計算", view.recalculateLabel)
    }

    @Test
    fun theUnitOfTheRewardIsTheUnitOfTheRewardAccountOfTheCard() {
        val pointsCard = f.card("點數卡", "2", f.pointsAccount)

        assertEquals("TWD", f.cardForm(cardA, "1000").view().rewardUnit)
        assertEquals("點", f.cardForm(pointsCard, "1000").view().rewardUnit)
    }

    @Test
    fun theRewardOfAPointsCardIsAnIntegerInPoints() {
        val pointsCard = f.card("點數卡", "2", f.pointsAccount)

        val view = f.cardForm(pointsCard, "1250").view()

        assertEquals("25", view.rewardText)
    }

    @Test
    fun aCardWithoutARateShowsNeitherTheRewardNorTheButton() {
        val m = f.cardForm(cardB, "1000")

        val view = m.view()

        assertFalse(view.showsReward)
        assertFalse(view.showsRecalculate)
        assertEquals("", view.rewardText)
        assertNull(view.recalculateDisabledTitle)
    }

    @Test
    fun aRecordPaidFromTheAccountShowsNoReward() {
        val m = f.cardForm(cardA, "1000")

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        val view = m.view()
        assertFalse(view.showsReward)
        assertFalse(view.showsRecalculate)
        assertEquals("", view.rewardText)
    }

    @Test
    fun aRefundOfACardWithARateShowsNoReward() {
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(f.bank.id)
        m.selectCategory(f.salary.id)
        m.selectPaymentMethod(cardA.id)
        m.setAmount("1000")

        val view = m.view()

        assertTrue(view.showsPaymentMethod)
        assertFalse(view.showsReward)
        assertFalse(view.showsRecalculate)
    }

    @Test
    fun aTransferShowsNoReward() {
        val m = f.cardForm(cardA, "1000")

        m.setType(TransactionType.TRANSFER)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    @Test
    fun theRewardFieldOfACardWithARateShowsEmptyWithoutMessageBeforeTheAmountIsEntered() {
        val m = f.cardForm(cardA)

        val view = m.view()

        assertTrue(view.showsReward)
        assertEquals("", view.rewardText)
        assertNull(view.rewardError)
        assertTrue(view.showsRecalculate)
        assertFalse(view.recalculateEnabled)
        assertNull(view.recalculateDisabledTitle)
    }

    @Test
    fun aFormWithoutACardServiceHasNoRewardField() {
        val m = RecordFormModel(f.transactions, f.accounts, f.categories, f.balances, { f.today })
        m.open()
        m.finishOptionsRead(m.readOptions())
        m.selectAccount(f.bank.id)
        m.setAmount("1000")

        assertFalse(m.view().showsReward)
        assertFalse(m.view().showsRecalculate)
    }

    // ---- 回饋 is calculated from 入帳金額 ----

    @Test
    fun theRewardIsTheCreditedAmountTimesTheRateRoundedHalfUpAsInTheDocumentExamples() {
        val rate15 = f.card("卡1.5", "1.5")
        val rate05 = f.card("卡0.5", "0.5")

        assertEquals("19", f.cardForm(rate15, "1234").view().rewardText)
        assertEquals("1", f.cardForm(rate05, "100").view().rewardText)
        assertEquals("0", f.cardForm(rate05, "80").view().rewardText)
    }

    @Test
    fun aForeignCardExpenseOfUsd20_00At31_50HasTheCreditedAmount630AndTheReward6() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")

        val view = m.view()

        assertEquals("630", view.form.creditedText)
        assertEquals("6", view.rewardText)
    }

    @Test
    fun changingTheCreditedAmountOfAForeignCardExpenseTo650CalculatesTheReward7WhileTheUserDidNotChangeIt() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")

        m.setCredited("650")

        assertEquals("7", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun aChangeOfTheRateOfAForeignCardExpenseCalculatesTheRewardAgain() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")

        m.setRate("50")

        assertEquals("1000", m.view().form.creditedText)
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun theRewardIsEmptyWithoutMessageWhileTheRateOfAForeignCardExpenseIsMissing() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")

        val withoutRate = m.view()

        assertTrue(withoutRate.showsReward)
        assertEquals("", withoutRate.form.creditedText)
        assertEquals("", withoutRate.rewardText)
        assertNull(withoutRate.rewardError)
        assertFalse(withoutRate.recalculateEnabled)
        m.setRate("31.50")
        assertEquals("6", m.view().rewardText)
    }

    @Test
    fun theRewardIsEmptyWithoutMessageWhileTheForeignAmountIsMissingAndTheRateIsTyped() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setRate("31.50")

        val view = m.view()

        assertEquals("", view.form.creditedText)
        assertEquals("", view.rewardText)
        assertNull(view.rewardError)
        assertFalse(view.recalculateEnabled)
        m.setAmount("20.00")
        assertEquals("6", m.view().rewardText)
    }

    @Test
    fun theRewardIsEmptyWhileTheCreditedAmountItselfIsNotValid() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")

        m.setCredited("abc")

        assertEquals("", m.view().rewardText)
        assertNull(m.view().rewardError)
        assertFalse(m.view().recalculateEnabled)
    }

    @Test
    fun aChangeOfTheConsumptionCurrencyClearsTheCreditedAmountAndSoTheRewardUntilANewOneIsValid() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")
        assertEquals("6", m.view().rewardText)

        m.selectConsumptionCurrency(Currency.JPY)

        assertTrue(m.view().showsReward)
        assertEquals("", m.view().rewardText)
        assertNull(m.view().rewardError)
    }

    @Test
    fun theRewardIsEmptyWithoutMessageWhileTheAmountOfATwdCardExpenseIsNotValid() {
        val m = f.cardForm(cardA, "1000")
        assertEquals("10", m.view().rewardText)

        m.setAmount("12.5")

        assertEquals("", m.view().rewardText)
        assertNull(m.view().rewardError)
        assertFalse(m.view().recalculateEnabled)
        m.setAmount("0")
        assertEquals("", m.view().rewardText)
        m.setAmount("1000000000")
        assertEquals("", m.view().rewardText)
        assertNull(m.view().rewardError)
    }

    @Test
    fun anAmountThatBecomesValidAgainCalculatesTheRewardAgain() {
        val m = f.cardForm(cardA, "1000")
        m.setAmount("")
        assertEquals("", m.view().rewardText)

        m.setAmount("3000")

        assertEquals("30", m.view().rewardText)
    }

    @Test
    fun theRewardOfTheCalculatedAmountOfLineItemsFollowsTheItems() {
        val m = f.cardForm(cardA)
        assertTrue(m.addLineItem())
        val key = m.state.form.items.single().key
        m.setItemName(key, "牛肉")
        m.setItemUnitPrice(key, "500")
        m.setItemQuantity(key, "2")

        assertEquals("1000", m.view().amountFieldText)
        assertEquals("10", m.view().rewardText)

        m.setReceiptDiscount("300")

        assertEquals("7", m.view().rewardText)
    }

    @Test
    fun itemsThatAreBroughtInFromPastRecordsCalculateTheReward() {
        val store = f.store()
        f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 1), 500, f.bank.id, categoryId = f.food.id,
                lineItems = listOf(LineItem("牛奶", 500, 1, 0)), storeId = store.id,
            ),
        )
        val m = f.cardForm(cardA)
        assertTrue(assertNotNull(m.openStorePicker()).tapStore(store.id))
        assertEquals("", m.view().rewardText)

        val dialog = assertNotNull(m.openPastItems())
        dialog.load()
        assertTrue(dialog.toggle(dialog.state.rows.single().key))
        assertTrue(dialog.bringIn())

        assertEquals("500", m.view().amountFieldText)
        assertEquals("5", m.view().rewardText)
    }

    @Test
    fun aFetchedRateCalculatesTheRewardOfAForeignCardExpense() = runTest {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        val request = assertNotNull(m.beginFetchRate())

        m.finishFetchRate(request, m.performFetchRate(request))

        assertEquals("630", m.view().form.creditedText)
        assertEquals("6", m.view().rewardText)
    }

    // ---- 新增: until the user changes the value ----

    @Test
    fun afterTheUserTypes12AChangeOfTheAmountTo2000Keeps12AndTheButtonRecalculateShows20() {
        val m = f.cardForm(cardA, "1000")
        assertEquals("10", m.view().rewardText)

        m.setReward("12")
        m.setAmount("2000")

        assertEquals("12", m.view().rewardText)
        assertTrue(m.tapRecalculate())
        assertEquals("20", m.view().rewardText)
    }

    @Test
    fun theValueTheUserTypedStaysWhateverTheAmountDoesAndTheUserChangeIsMarked() {
        val m = f.cardForm(cardA, "1000")

        m.setReward("12")

        assertTrue(m.state.form.rewardManual)
        m.setAmount("2000")
        m.setAmount("")
        m.setAmount("7000")
        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
    }

    @Test
    fun theValueTheUserTypedStaysWhenTheCardChangesToAnotherCardWithARate() {
        val cardC = f.card("卡C", "3")
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectPaymentMethod(cardC.id)

        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
        assertTrue(m.tapRecalculate())
        assertEquals("30", m.view().rewardText)
    }

    @Test
    fun aNewFormCalculatesTheRewardAgainWhenTheCardChangesToAnotherCardWithARateWhileTheUserDidNotChangeIt() {
        val cardC = f.card("卡C", "3")
        val m = f.cardForm(cardA, "1000")

        m.selectPaymentMethod(cardC.id)

        assertEquals("30", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun theUserCanClearAndTypeTheRewardWithoutTheFormTakingTheValueBack() {
        val m = f.cardForm(cardA, "1000")

        m.setReward("")
        m.setAmount("2000")

        assertEquals("", m.view().rewardText)
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)
    }

    @Test
    fun typingTheRewardOfAFormThatShowsNoRewardChangesNothing() {
        val m = f.cardForm(cardB, "1000")
        val before = m.state.form

        m.setReward("12")

        assertEquals(before, m.state.form)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun theRewardOfAFormIsNotChangedWhileTheFormTakesNoInput() {
        val m = f.cardForm(cardA, "1000")
        assertNotNull(m.beginSave())

        m.setReward("12")

        assertEquals("10", m.view().rewardText)
    }

    // ---- 驗證訊息 ----

    @Test
    fun aClearedRewardShowsTheRequiredMessageAndTheFormCannotBeSaved() {
        val m = f.cardForm(cardA, "1000")

        m.setReward("")

        val view = m.view()
        assertEquals("請輸入回饋。", view.rewardError)
        assertFalse(view.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun aRewardBelow0AboveTheLimitWithDecimalsOrNoNumberShowsTheRangeMessageAndTheFormCannotBeSaved() {
        val m = f.cardForm(cardA, "1000")

        listOf("-1", "1000000000", "12.5", "abc", "1e3", "0.0").forEach { text ->
            m.setReward(text)
            assertEquals("回饋須為 0 到 999,999,999 的整數。", m.view().rewardError, text)
            assertFalse(m.view().canSave, text)
            assertNull(m.beginSave(), text)
        }
    }

    @Test
    fun aRewardFrom0To999999999IsValidAndTheFormCanBeSaved() {
        val m = f.cardForm(cardA, "1000")

        listOf("0", "1", "999999999", "999,999,999", " 12 ").forEach { text ->
            m.setReward(text)
            assertNull(m.view().rewardError, text)
            assertTrue(m.view().canSave, text)
        }
    }

    @Test
    fun theRequiredMessageOfAnEmptyRewardShowsOnlyWhileTheCreditedAmountIsValid() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("")
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)

        m.setAmount("0")

        assertEquals("", m.view().rewardText)
        assertNull(m.view().rewardError)
        m.setAmount("1000")
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)
    }

    @Test
    fun theMessageOfAWrongRewardIsNotHiddenBecauseOfTheCreditedAmount() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12.5")

        m.setAmount("0")

        assertEquals("12.5", m.view().rewardText)
        assertEquals(RecordRewardTexts.REWARD_INVALID, m.view().rewardError)
    }

    // 收支紀錄-新增編輯.md, 欄位「回饋」: "入帳金額...無效時，欄位為空，不顯示驗證訊息" holds for the value that the form calculated and
    // for an empty field; the message of the amount shows, the field is empty, and it has no message of the reward.
    @Test
    fun anInvalidAmountShowsTheMessageOfTheAmountAndTheCalculatedRewardLeavesTheFieldEmptyWithoutAMessage() {
        val m = f.cardForm(cardA, "1000")
        assertEquals("10", m.view().rewardText)

        m.setAmount("0")

        val view = m.view()
        assertEquals("金額須為大於 0 的整數。", view.amountError)
        assertEquals("", view.rewardText)
        assertNull(view.rewardError)
        assertFalse(view.canSave)
    }

    @Test
    fun anInvalidAmountAndAFieldTheUserClearedShowTheMessageOfTheAmountOnlyAndTheRequiredMessageComesBackWithTheValidAmount() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("")
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)

        m.setAmount("0")

        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        assertNull(m.view().rewardError)
        assertNull(m.beginSave())
        m.setAmount("1000")
        assertNull(m.view().amountError)
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)
    }

    @Test
    fun anInvalidCreditedAmountOfAForeignCardExpenseShowsTheMessageOfTheCreditedAmountAndNoMessageOfTheReward() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")
        assertEquals("6", m.view().rewardText)

        m.setCredited("0")

        val view = m.view()
        assertEquals("入帳金額須為大於 0 的整數。", view.creditedError)
        assertEquals("", view.rewardText)
        assertNull(view.rewardError)
        assertFalse(view.canSave)
    }

    // The value that the user typed is not a calculation of the form: it stays with its own message while the amount is not valid.
    @Test
    fun anInvalidAmountDoesNotHideTheMessageOfARewardThatTheUserTypedWrongAndTheMessageOfTheAmountShowsToo() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12.5")

        m.setAmount("0")

        val view = m.view()
        assertEquals("金額須為大於 0 的整數。", view.amountError)
        assertEquals("12.5", view.rewardText)
        assertEquals(RecordRewardTexts.REWARD_INVALID, view.rewardError)
        assertNull(m.beginSave())
    }

    // ---- 點擊重新計算 ----

    @Test
    fun theButtonIsOffWhileTheCreditedAmountIsNotValidWithoutTitleAndATapDoesNothing() {
        val m = f.cardForm(cardA)

        val view = m.view()

        assertTrue(view.showsRecalculate)
        assertFalse(view.recalculateEnabled)
        assertNull(view.recalculateDisabledTitle)
        val before = m.state.form
        assertFalse(m.tapRecalculate())
        assertEquals(before, m.state.form)
    }

    @Test
    fun aTapSetsTheCalculatedValueShowsNoMessageAndDropsTheManualMark() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("")
        assertEquals(RecordRewardTexts.REWARD_REQUIRED, m.view().rewardError)

        assertTrue(m.tapRecalculate())

        val view = m.view()
        assertEquals("10", view.rewardText)
        assertNull(view.rewardError)
        assertNull(m.state.saveError)
        assertFalse(m.state.form.rewardManual)
        assertTrue(view.canSave)
    }

    @Test
    fun afterATapAChangeOfTheAmountCalculatesTheRewardAgain() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.tapRecalculate()

        m.setAmount("3000")

        assertEquals("30", m.view().rewardText)
    }

    @Test
    fun aTapCalculatesWithTheCurrentAmountOfAForeignCardExpense() {
        val m = f.cardForm(cardA)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("31.50")
        m.setReward("99")

        assertTrue(m.tapRecalculate())

        assertEquals("6", m.view().rewardText)
    }

    @Test
    fun aTapOfAFormThatShowsNoRewardDoesNothing() {
        val m = f.cardForm(cardB, "1000")
        val before = m.state.form

        assertFalse(m.tapRecalculate())

        assertEquals(before, m.state.form)
    }

    @Test
    fun aTapIsIgnoredWhileTheFormIsSaving() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        assertNotNull(m.beginSave())

        assertFalse(m.tapRecalculate())

        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
    }

    @Test
    fun aTapIsIgnoredWhileADialogIsOpen() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())

        assertFalse(m.tapRecalculate())

        assertEquals("12", m.view().rewardText)
    }

    // ---- 變更付款方式, 變更帳戶, 切換類型 ----

    @Test
    fun fromAccountDebitToACardWithARateTheRewardShowsCalculatedAndTheAmountStays() {
        val m = f.opened()
        m.selectAccount(f.bank.id)
        m.selectCategory(f.food.id)
        m.setAmount("1000")
        assertFalse(m.view().showsReward)

        m.selectPaymentMethod(cardA.id)

        assertTrue(m.view().showsReward)
        assertEquals("10", m.view().rewardText)
        assertEquals("1000", m.state.form.amountText)
    }

    @Test
    fun fromAccountDebitToACardWithoutARateTheRewardStaysHidden() {
        val m = f.opened()
        m.selectAccount(f.bank.id)
        m.selectCategory(f.food.id)
        m.setAmount("1000")

        m.selectPaymentMethod(cardB.id)

        assertFalse(m.view().showsReward)
    }

    @Test
    fun fromACardToAccountDebitTheRewardIsHiddenAndClearedAndTheAmountStays() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        val form = m.state.form
        assertFalse(m.view().showsReward)
        assertEquals("", form.rewardText)
        assertFalse(form.rewardManual)
        assertEquals("1000", form.amountText)
    }

    @Test
    fun backToACardAfterAccountDebitCalculatesTheRewardAgainAndTheUsersOldValueIsGone() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        m.selectPaymentMethod(cardA.id)

        assertEquals("10", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun fromCardAWithARateToCardBWithoutARateTheFieldIsHiddenAndTheUsersValueIsCleared() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectPaymentMethod(cardB.id)

        val view = m.view()
        assertFalse(view.showsReward)
        assertFalse(view.showsRecalculate)
        assertEquals("", view.rewardText)
        assertEquals("", m.state.form.rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun cardBWithoutARateThenBackToCardACalculatesTheRewardOfCardA() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.selectPaymentMethod(cardB.id)

        m.selectPaymentMethod(cardA.id)

        assertEquals("10", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun aChangeOfTheAccountBringsTheCardBackToAccountDebitAndClearsTheReward() {
        val other = f.accounts.create("現金", AccountType.CASH, 500)
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectAccount(other.id)

        val form = m.state.form
        assertFalse(m.view().showsReward)
        assertEquals("", form.rewardText)
        assertFalse(form.rewardManual)
        assertFalse(form.rewardShown)
    }

    @Test
    fun theSameAccountChosenAgainKeepsTheCardAndTheReward() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectAccount(f.bank.id)

        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
    }

    @Test
    fun aSwitchOfTheTypeOfANewRecordClearsTheReward() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.setType(TransactionType.INCOME)

        val form = m.state.form
        assertEquals("", form.rewardText)
        assertFalse(form.rewardManual)
        assertFalse(m.view().showsReward)
        m.setType(TransactionType.EXPENSE)
        assertFalse(m.view().showsReward)
    }

    @Test
    fun aSwitchToATransferWithLineItemsClearsTheRewardAfterTheConfirmation() {
        val m = f.cardForm(cardA)
        assertTrue(m.addLineItem())
        m.setType(TransactionType.TRANSFER)
        assertNotNull(m.view().transferDialog)

        m.confirmSwitchToTransfer()

        assertEquals("", m.state.form.rewardText)
        assertFalse(m.view().showsReward)
    }

    // ---- 分類為「對帳調整」 ----

    @Test
    fun selectingTheCategoryReconciliationAdjustmentHidesTheRewardField() {
        val m = f.cardForm(cardA, "1000")
        assertTrue(m.view().showsReward)

        m.selectCategory(adjustment.id)

        val view = m.view()
        assertFalse(view.showsReward)
        assertFalse(view.showsRecalculate)
        assertEquals("", view.rewardText)
    }

    @Test
    fun theCategoryReconciliationAdjustmentClearsTheValueTheUserTyped() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        m.selectCategory(adjustment.id)

        assertEquals("", m.state.form.rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun backToAnotherCategoryCalculatesTheRewardWithTheCurrentRateAndTheUsersOldValueIsGone() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.selectCategory(adjustment.id)

        m.selectCategory(f.food.id)

        assertTrue(m.view().showsReward)
        assertEquals("10", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun backToAnotherCategoryOfACardWithoutARateKeepsTheFieldHidden() {
        val m = f.cardForm(cardB, "1000")
        m.selectCategory(adjustment.id)

        m.selectCategory(f.food.id)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    // ---- 編輯既有紀錄 ----

    @Test
    fun editingASavedCardExpenseShowsItsSavedReward() {
        val saved = f.savedExpense(cardA, 1_000)

        val m = f.opened(saved.id)

        val view = m.view()
        assertTrue(view.showsReward)
        assertEquals("10", view.rewardText)
        assertTrue(view.recalculateEnabled)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun theSavedRewardShowsWhateverReadEndsFirstTheRecordOrTheOptions() {
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)
        val m = f.newModel(saved.id)
        m.open()

        m.finishOptionsRead(m.readOptions())
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishStoreOptionsRead(m.readStoreOptions())

        assertTrue(m.view().showsReward)
        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun theSavedRewardOfARecordWhoseCardLostItsRateShowsWhateverReadEndsFirst() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.newModel(saved.id)
        m.open()

        m.finishOptionsRead(m.readOptions())
        assertNull(m.finishRecordRead(m.readRecord()))

        assertTrue(m.view().showsReward)
        assertEquals("10", m.view().rewardText)
        assertEquals("此信用卡沒有回饋率", m.view().recalculateDisabledTitle)
    }

    @Test
    fun editingASavedCardExpenseAndLeavingWithoutAChangeAsksNoConfirmation() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun changingTheRewardOfASavedRecordAsksTheConfirmationOfTheDiscardDialog() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.setReward("11")

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    @Test
    fun aChangeOfTheRateOfTheCardAfterTheSaveDoesNotChangeTheShownRewardOfTheRecord() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, "2")

        val m = f.opened(saved.id)

        assertEquals("10", m.view().rewardText)
        assertTrue(m.view().recalculateEnabled)
    }

    @Test
    fun aTapOnASavedRecordCalculatesWithTheCurrentRateOfTheCard() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, "2")
        val m = f.opened(saved.id)

        assertTrue(m.tapRecalculate())

        assertEquals("20", m.view().rewardText)
    }

    @Test
    fun aChangeOfAnotherFieldOfASavedRecordDoesNotCalculateTheRewardAgainWhenTheRateChangedAfterTheSave() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, "2")
        val m = f.opened(saved.id)

        m.setNote("早餐")
        m.setDate(CalendarDate(2026, 11, 20))
        m.selectCategory(f.fixed(CategoryType.EXPENSE, "手續費").id)

        assertEquals("10", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun aNewFormHasNoRewardNoManualMarkAndNoPostedRewardByDefault() {
        val form = TransactionForm.empty(f.today)

        assertEquals("", form.rewardText)
        assertFalse(form.rewardManual)
        assertFalse(form.rewardShown)
        assertFalse(form.rewardPosted)
        assertFalse(f.opened().view().showsReward)
    }

    @Test
    fun afterATapAChangeOfTheCardCalculatesTheRewardAgainWithTheNewCard() {
        val cardC = f.card("卡C", "3")
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.tapRecalculate()

        m.selectPaymentMethod(cardC.id)

        assertEquals("30", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun theCardOfARecordThatLostItsRateChosenAgainAfterAnotherCardWithARateShowsNoRewardToo() {
        val cardC = f.card("卡C", "3")
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardC.id)
        assertEquals("30", m.view().rewardText)
        m.selectPaymentMethod(cardA.id)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    @Test
    fun aChangeOfTheAmountOfASavedRecordCalculatesTheRewardWithTheCurrentRate() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, "2")
        val m = f.opened(saved.id)

        m.setAmount("3000")

        assertEquals("60", m.view().rewardText)
    }

    // ---- an input between the read of the record and the read of the options ----

    /** An edit form of [editId] where [input] runs after the record is read and before the options are read. */
    private fun openedWithInputBeforeTheOptions(editId: String, input: (RecordFormModel) -> Unit): RecordFormModel {
        val m = f.newModel(editId)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))
        input(m)
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    private fun savedForeignExpense(): Transaction = f.transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, f.today, 2_000, f.bank.id, categoryId = f.food.id, cardId = cardA.id,
            consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.50"), twdAmount = 630,
        ),
    )

    @Test
    fun anAmountTypedBeforeTheOptionsAreReadCalculatesTheRewardWhenTheyAreRead() {
        val saved = f.savedExpense(cardA, 1_000)

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setAmount("5000") }

        assertEquals("50", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
    }

    @Test
    fun anAmountTypedBeforeTheOptionsAreReadIsSavedWithTheCalculatedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = openedWithInputBeforeTheOptions(saved.id) { it.setAmount("5000") }

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(5_000L, purchase.amount)
        assertEquals(50L, purchase.reward)
        assertFalse(purchase.rewardManual)
        assertEquals(50L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun anAmountTypedBeforeTheOptionsAreReadOfARecordWithTheManualMarkKeepsTheValue() {
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setAmount("5000") }

        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
    }

    @Test
    fun aRewardThatTheOptionsAloneLoadIsNoChangeAfterAnInputBeforeThem() {
        val saved = f.savedExpense(cardA, 1_000)

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setAmount("5000"); it.setAmount("1000") }

        assertEquals("10", m.view().rewardText)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun aCardChosenBeforeTheOptionsAreReadIsNotTakenSoTheSavedRewardStays() {
        val cardC = f.card("卡C", "3")
        val saved = f.savedExpense(cardA, 1_000)

        val m = openedWithInputBeforeTheOptions(saved.id) { it.selectPaymentMethod(cardC.id) }

        assertEquals(cardA.id, m.state.form.cardId)
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aCreditedAmountTypedBeforeTheOptionsAreReadCalculatesTheRewardWhenTheyAreRead() {
        val saved = savedForeignExpense()

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setCredited("650") }

        assertEquals("7", m.view().rewardText)
    }

    @Test
    fun aRateTypedBeforeTheOptionsAreReadCalculatesTheRewardWhenTheyAreRead() {
        val saved = savedForeignExpense()

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setRate("50") }

        assertEquals("1000", m.view().form.creditedText)
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aLineItemEditedBeforeTheOptionsAreReadCalculatesTheRewardWhenTheyAreRead() {
        val saved = f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 500, f.bank.id, categoryId = f.food.id, cardId = cardA.id,
                lineItems = listOf(LineItem("牛奶", 500, 1, 0)),
            ),
        )

        val m = openedWithInputBeforeTheOptions(saved.id) { it.setItemUnitPrice(it.state.form.items.single().key, "1000") }

        assertEquals("1000", m.view().amountFieldText)
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aChangeOfTheCardOfASavedRecordCalculatesTheRewardWithTheCurrentRateOfTheNewCard() {
        val cardC = f.card("卡C", "3")
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardC.id)

        assertEquals("30", m.view().rewardText)
    }

    @Test
    fun aChangeOfThePaymentMethodOfASavedAccountDebitRecordToACardCalculatesTheReward() {
        val debit = f.transactions.add(TransactionDraft(TransactionType.EXPENSE, f.today, 1_000, f.bank.id, categoryId = f.food.id))
        val m = f.opened(debit.id)
        assertFalse(m.view().showsReward)

        m.selectPaymentMethod(cardA.id)

        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aSavedRecordWithTheManualMarkKeepsItsValueWhenTheAmountTheCardOrThePaymentMethodChanges() {
        val cardC = f.card("卡C", "3")
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)
        val m = f.opened(saved.id)
        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)

        m.setAmount("2000")
        assertEquals("12", m.view().rewardText)
        m.selectPaymentMethod(cardC.id)
        assertEquals("12", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
    }

    @Test
    fun aTapOnASavedRecordWithTheManualMarkCalculatesAndTheLaterChangesCalculateAgain() {
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)
        val m = f.opened(saved.id)
        m.setAmount("2000")

        assertTrue(m.tapRecalculate())
        assertEquals("20", m.view().rewardText)
        assertFalse(m.state.form.rewardManual)
        m.setAmount("5000")

        assertEquals("50", m.view().rewardText)
    }

    @Test
    fun aSavedRecordWithARewardOf0BecauseTheAmountWasSmallShowsThe0AndCalculatesAgainOnAChange() {
        val saved = f.savedExpense(cardA, 30)
        assertEquals(0L, saved.reward)
        val m = f.opened(saved.id)

        assertTrue(m.view().showsReward)
        assertEquals("0", m.view().rewardText)

        m.setAmount("1000")
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aSavedRecordOfACardThatHadNoRateAndHasOneNowShowsTheSavedRewardOf0() {
        val saved = f.savedExpense(cardB, 1_000)
        f.setRate(cardB, "1")

        val m = f.opened(saved.id)

        assertTrue(m.view().showsReward)
        assertEquals("0", m.view().rewardText)
        assertTrue(m.tapRecalculate())
        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun aSavedRecordWithoutAPostedRewardWhoseCardHasNoRateShowsNoReward() {
        val saved = f.savedExpense(cardB, 1_000)

        val m = f.opened(saved.id)

        assertFalse(m.view().showsReward)
        assertFalse(m.view().showsRecalculate)
    }

    // ---- 編輯: the card lost its rate after the save ----

    @Test
    fun editingASavedRecordWhoseCardLostItsRateKeepsTheSavedRewardAndDisablesTheButtonWithTheTitle() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)

        val m = f.opened(saved.id)

        val view = m.view()
        assertTrue(view.showsReward)
        assertEquals("10", view.rewardText)
        assertTrue(view.showsRecalculate)
        assertFalse(view.recalculateEnabled)
        assertEquals("此信用卡沒有回饋率", view.recalculateDisabledTitle)
        assertNull(view.rewardError)
    }

    @Test
    fun readingTheRecordOfAnEditWithoutACardScansNoTransactionAndNoPointsRecord() {
        val plain = f.transactions.add(TransactionDraft(TransactionType.EXPENSE, f.today, 300, f.bank.id, categoryId = f.food.id))
        val m = f.newModel(plain.id)
        m.open()
        f.transactionRepo.scans = 0
        f.pointsRepo.scans = 0

        val read = m.readRecord()

        assertIs<RecordRead.Found>(read)
        assertNull(read.postedRewardAccountId)
        assertEquals(0, f.transactionRepo.scans)
        assertEquals(0, f.pointsRepo.scans)
    }

    @Test
    fun readingTheRecordOfAnEditWithACardStillFindsTheAccountOfThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.newModel(saved.id)
        m.open()

        val read = m.readRecord()

        assertIs<RecordRead.Found>(read)
        assertEquals(f.rewardBank.id, read.postedRewardAccountId)
    }

    @Test
    fun theRewardUnitOfARecordWhoseCardLostItsRateIsTwdWhenTheSavedRewardWasPostedAsCash() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)

        val m = f.opened(saved.id)

        assertTrue(m.view().showsReward)
        assertEquals("10", m.view().rewardText)
        assertEquals("TWD", m.view().rewardUnit)
    }

    @Test
    fun theRewardUnitOfARecordWhoseCardLostItsRateIsTheUnitOfThePointsAccountWhenTheSavedRewardWasPostedAsPoints() {
        val pointsCard = f.card("點數卡", "1", f.pointsAccount)
        val saved = f.savedExpense(pointsCard, 700)
        f.setRate(pointsCard, null)

        val m = f.opened(saved.id)

        assertTrue(m.view().showsReward)
        assertEquals("7", m.view().rewardText)
        assertEquals("點", m.view().rewardUnit)
    }

    @Test
    fun theRewardUnitOfARecordWhoseCardLostItsRateIsNullAfterTheRewardFieldGoesAway() {
        val pointsCard = f.card("點數卡", "1", f.pointsAccount)
        val saved = f.savedExpense(pointsCard, 700)
        f.setRate(pointsCard, null)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardB.id)

        assertFalse(m.view().showsReward)
        assertNull(m.view().rewardUnit)
    }

    @Test
    fun typingTheTextThatTheFieldShowsIsNoEditAndTheAmountStillCalculatesTheReward() {
        val m = f.cardForm(cardA, "1000")

        m.setReward("10")

        assertFalse(m.state.form.rewardManual)
        m.setAmount("2000")
        assertEquals("20", m.view().rewardText)
    }

    @Test
    fun aCardChosenAndThenTheOriginalCardChosenAgainLeavesTheFormWithoutTheDiscardDialog() {
        val cardC = f.card("卡C", "1")
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardC.id)
        m.selectPaymentMethod(cardA.id)

        assertEquals("10", m.view().rewardText)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun accountDebitChosenAndThenTheOriginalCardChosenAgainLeavesTheFormWithoutTheDiscardDialog() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        m.selectPaymentMethod(cardA.id)

        assertEquals("10", m.view().rewardText)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun theAdjustmentCategoryChosenAndThenTheOriginalCategoryChosenAgainLeavesTheFormWithoutTheDiscardDialog() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectCategory(adjustment.id)
        m.selectCategory(f.food.id)

        assertEquals("10", m.view().rewardText)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun aChangeOfTheCardThatStaysChangedStillShowsTheDiscardDialog() {
        val cardC = f.card("卡C", "3")
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardC.id)

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    @Test
    fun theTitleOfACardWithoutARateShowsWhetherOrNotTheCreditedAmountIsValid() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        m.setAmount("")

        val view = m.view()
        assertFalse(view.recalculateEnabled)
        assertEquals("此信用卡沒有回饋率", view.recalculateDisabledTitle)
    }

    @Test
    fun aChangeOfTheAmountOfASavedRecordWhoseCardLostItsRateKeepsTheSavedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        m.setAmount("2000")
        assertEquals("10", m.view().rewardText)
        m.setAmount("")
        assertEquals("10", m.view().rewardText)
        assertNull(m.view().rewardError)
    }

    @Test
    fun aTapOnARecordWhoseCardLostItsRateDoesNothing() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        assertFalse(m.tapRecalculate())

        assertEquals("10", m.view().rewardText)
    }

    @Test
    fun theUserCanStillChangeTheRewardOfARecordWhoseCardLostItsRate() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        m.setReward("15")

        assertEquals("15", m.view().rewardText)
        assertTrue(m.state.form.rewardManual)
        assertTrue(m.view().canSave)
    }

    @Test
    fun anotherCardWithoutARateHidesTheFieldOfASavedRecordAndClearsIt() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardB.id)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    @Test
    fun theCardOfARecordThatLostItsRateChosenAgainAfterAnotherCardShowsNoRewardBecauseTheSavedRewardIsGone() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)

        m.selectPaymentMethod(cardB.id)
        m.selectPaymentMethod(cardA.id)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    @Test
    fun theCategoryReconciliationAdjustmentHidesTheSavedRewardOfARecordWhoseCardLostItsRateAndItStaysHiddenBackInAnotherCategory() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)
        assertTrue(m.view().showsReward)

        m.selectCategory(adjustment.id)
        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
        m.selectCategory(f.food.id)

        assertFalse(m.view().showsReward)
        assertEquals("", m.state.form.rewardText)
    }

    // ---- 儲存: the value and the manual mark go to the reward of the card ----

    @Test
    fun savingANewCardExpenseOf1000OfACardOfOnePercentStoresTheReward10WithoutTheMarkAndPostsIt() {
        val m = f.cardForm(cardA, "1000")

        val outcome = f.savedOk(m)

        assertEquals("新增成功，紀錄已儲存。", outcome.message)
        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(10L, purchase.reward)
        assertFalse(purchase.rewardManual)
        val posted = f.postedCash(purchase.id).single()
        assertEquals(10L, posted.amount)
        assertEquals(TransactionType.INCOME, posted.type)
        assertEquals(f.rewardBank.id, posted.accountId)
        assertEquals(f.fixed(CategoryType.INCOME, "信用卡回饋").id, posted.categoryId)
        assertEquals(f.today, posted.date)
    }

    @Test
    fun savingTheValueTheUserTypedStoresItWithTheMarkAndPostsIt() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(12L, purchase.reward)
        assertTrue(purchase.rewardManual)
        assertEquals(12L, f.postedCash(purchase.id).single().amount)
    }

    @Test
    fun savingAfterATapStoresTheCalculatedValueWithoutTheMark() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.tapRecalculate()

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(10L, purchase.reward)
        assertFalse(purchase.rewardManual)
    }

    @Test
    fun savingTheValueTheUserTypedAfterAnotherAmountKeepsTheTypedValueNotTheCalculatedOne() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.setAmount("2000")

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(2_000L, purchase.amount)
        assertEquals(12L, purchase.reward)
        assertTrue(purchase.rewardManual)
    }

    @Test
    fun aRewardOf0TheUserTypedIsStoredWithTheMarkAndPostsNothing() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("0")

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(0L, purchase.reward)
        assertTrue(purchase.rewardManual)
        assertEquals(emptyList(), f.postedCash(purchase.id))
    }

    @Test
    fun aPointsRewardIsPostedToThePointsAccountOfTheCardWithTheValueOfTheForm() {
        val pointsCard = f.card("點數卡", "2", f.pointsAccount)
        val m = f.cardForm(pointsCard, "1250")
        m.setReward("30")

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == pointsCard.id }
        assertEquals(30L, purchase.reward)
        val posted = f.postedPoints(purchase.id).single()
        assertEquals(30L, posted.points)
        assertEquals(f.pointsAccount.id, posted.accountId)
        assertEquals(30L, f.points.balanceOf(f.pointsAccount.id))
        assertEquals(emptyList(), f.postedCash(purchase.id))
    }

    @Test
    fun aCardExpenseOfACardWithoutARateIsSavedWithoutRewardAndPostsNothing() {
        val m = f.cardForm(cardB, "1000")

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardB.id }
        assertEquals(0L, purchase.reward)
        assertFalse(purchase.rewardManual)
        assertEquals(emptyList(), f.postedCash(purchase.id))
    }

    @Test
    fun aRecordPaidFromTheAccountIsSavedWithoutRewardEvenAfterAnUnsavedCard() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        f.savedOk(m)

        val record = f.transactionRepo.getAll().single { !it.isPostedReward }
        assertNull(record.cardId)
        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertEquals(1, f.transactionRepo.getAll().size)
    }

    @Test
    fun aRefundOfACardWithARateIsSavedWithoutRewardAndPostsNothing() {
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(f.bank.id)
        m.selectCategory(f.salary.id)
        m.selectPaymentMethod(cardA.id)
        m.setAmount("1000")

        f.savedOk(m)

        val refund = f.transactionRepo.getAll().single()
        assertEquals(TransactionType.INCOME, refund.type)
        assertEquals(0L, refund.reward)
        assertEquals(1, f.transactionRepo.getAll().size)
    }

    @Test
    fun aCardExpenseInTheCategoryReconciliationAdjustmentIsSavedWithoutReward() {
        val m = f.cardForm(cardA, "1000")
        m.selectCategory(adjustment.id)

        f.savedOk(m)

        val purchase = f.transactionRepo.getAll().single { it.cardId == cardA.id }
        assertEquals(0L, purchase.reward)
        assertEquals(1, f.transactionRepo.getAll().size)
    }

    @Test
    fun aWrongRewardCannotBeSavedAndNothingIsStored() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12.5")

        assertNull(m.beginSave())

        assertEquals(0, f.transactionRepo.getAll().size)
    }

    @Test
    fun aSaveWithACardArchivedMeanwhileClearsTheRewardWithThePaymentMethod() {
        val m = f.cardForm(cardA, "1000")
        m.setReward("12")
        f.cardRepo.save(f.cardRepo.get(cardA.id)!!.copy(archived = true))

        val outcome = f.save(m)

        assertIs<SaveOutcome.Stay>(outcome)
        val form = m.state.form
        assertNull(form.cardId)
        assertEquals("", form.rewardText)
        assertFalse(form.rewardManual)
        assertFalse(m.view().showsReward)
        assertEquals("1000", form.amountText)
        assertEquals(0, f.transactionRepo.getAll().size)
    }

    // 收支紀錄-新增編輯.md 情境「點擊儲存」: the original card of a record may be archived (the exception of the row of a card archived
    // before the save); the saved reward shows and is kept with its posted income.
    @Test
    fun editingASavedRewardOfARecordWhoseOriginalCardWasArchivedShowsTheSavedRewardAndSavesItWithItsPostedIncome() {
        val cardC = f.card("卡C", "2")
        val saved = f.savedExpense(cardC, 1_000)
        assertEquals(20L, saved.reward)
        f.cardService.archive(cardC.id)

        val m = f.opened(saved.id)

        val view = m.view()
        assertTrue(view.showsReward)
        assertEquals("20", view.rewardText)
        assertNull(view.rewardError)
        assertEquals(cardC.id, view.paymentMethodId)
        val outcome = f.savedOk(m)
        assertEquals("儲存成功，紀錄已更新。", outcome.message)
        val purchase = f.stored(saved.id)
        assertEquals(20L, purchase.reward)
        assertEquals(cardC.id, purchase.cardId)
        assertFalse(purchase.rewardManual)
        assertEquals(20L, f.postedCash(saved.id).single().amount)
        assertEquals(1, f.transactionRepo.getAll().count { it.rewardForId == saved.id })
    }

    @Test
    fun aChangedAmountOfARecordWhoseOriginalCardWasArchivedCalculatesTheRewardAgainAndChangesThePostedIncomeInPlace() {
        val cardC = f.card("卡C", "2")
        val saved = f.savedExpense(cardC, 1_000)
        val postedBefore = f.postedCash(saved.id).single()
        f.cardService.archive(cardC.id)
        val m = f.opened(saved.id)

        m.setAmount("2000")

        assertEquals("40", m.view().rewardText)
        f.savedOk(m)
        assertEquals(40L, f.stored(saved.id).reward)
        val posted = f.postedCash(saved.id).single()
        assertEquals(postedBefore.id, posted.id)
        assertEquals(40L, posted.amount)
    }

    // ---- 儲存 an edit ----

    @Test
    fun savingASavedRecordWithoutAChangeKeepsTheRewardTheMarkAndThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)

        val outcome = f.savedOk(m)

        assertEquals("儲存成功，紀錄已更新。", outcome.message)
        val purchase = f.stored(saved.id)
        assertEquals(10L, purchase.reward)
        assertFalse(purchase.rewardManual)
        assertEquals(10L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingASavedManualRecordWithoutAChangeKeepsTheMark() {
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)
        val m = f.opened(saved.id)

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(12L, purchase.reward)
        assertTrue(purchase.rewardManual)
    }

    @Test
    fun savingAChangedRewardOfASavedRecordChangesThePostedRewardInPlace() {
        val saved = f.savedExpense(cardA, 1_000)
        val postedBefore = f.postedCash(saved.id).single()
        val m = f.opened(saved.id)
        m.setReward("15")

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(15L, purchase.reward)
        assertTrue(purchase.rewardManual)
        val posted = f.postedCash(saved.id).single()
        assertEquals(postedBefore.id, posted.id)
        assertEquals(15L, posted.amount)
    }

    @Test
    fun savingASavedRecordAfterATapDropsTheMarkAndPostsTheCalculatedValue() {
        val saved = f.savedExpense(cardA, 1_000, reward = 12, manual = true)
        val m = f.opened(saved.id)
        m.tapRecalculate()

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(10L, purchase.reward)
        assertFalse(purchase.rewardManual)
        assertEquals(10L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingAChangedAmountOfASavedRecordStoresTheRewardOfTheCurrentRate() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, "2")
        val m = f.opened(saved.id)
        m.setAmount("3000")

        f.savedOk(m)

        assertEquals(60L, f.stored(saved.id).reward)
        assertEquals(60L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingASavedRecordWhoseCardLostItsRateKeepsTheSavedRewardAndTheMarkAfterAChangeOfTheAmount() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)
        m.setAmount("2000")

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(2_000L, purchase.amount)
        assertEquals(10L, purchase.reward)
        assertFalse(purchase.rewardManual)
        assertEquals(10L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingASavedRecordWhoseCardLostItsRateWithAChangedRewardStoresTheNewValue() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)
        m.setReward("15")

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(15L, purchase.reward)
        assertTrue(purchase.rewardManual)
        assertEquals(15L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingAChangeToACardWithoutARateStoresNoRewardAndDeletesThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)
        m.selectPaymentMethod(cardB.id)

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertEquals(cardB.id, purchase.cardId)
        assertEquals(0L, purchase.reward)
        assertEquals(emptyList(), f.postedCash(saved.id))
    }

    @Test
    fun savingAChangeToAccountDebitStoresNoRewardAndDeletesThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)
        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        f.savedOk(m)

        val purchase = f.stored(saved.id)
        assertNull(purchase.cardId)
        assertEquals(0L, purchase.reward)
        assertEquals(emptyList(), f.postedCash(saved.id))
    }

    @Test
    fun savingAChangeToAnotherCardWithAPointsRewardPostsTheCalculatedRewardToThePointsAccountOfThatCard() {
        val pointsCard = f.card("點數卡", "2", f.pointsAccount)
        val saved = f.savedExpense(cardA, 1_000)
        val m = f.opened(saved.id)
        m.selectPaymentMethod(pointsCard.id)

        f.savedOk(m)

        assertEquals(20L, f.stored(saved.id).reward)
        assertEquals(emptyList(), f.postedCash(saved.id))
        assertEquals(20L, f.postedPoints(saved.id).single().points)
    }

    @Test
    fun savingAChangeToTheCategoryReconciliationAdjustmentDeletesThePostedRewardAndBackToAnotherCategoryPostsTheCalculatedOne() {
        val saved = f.savedExpense(cardA, 1_000)
        val toAdjustment = f.opened(saved.id)
        toAdjustment.selectCategory(adjustment.id)
        f.savedOk(toAdjustment)
        assertEquals(0L, f.stored(saved.id).reward)
        assertEquals(emptyList(), f.postedCash(saved.id))

        val back = f.opened(saved.id)
        assertFalse(back.view().showsReward)
        back.selectCategory(f.food.id)
        assertEquals("10", back.view().rewardText)
        f.savedOk(back)

        assertEquals(10L, f.stored(saved.id).reward)
        assertEquals(10L, f.postedCash(saved.id).single().amount)
    }

    @Test
    fun savingACardThatLostItsRateAfterAnotherCardAndBackDeletesThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)
        m.selectPaymentMethod(cardB.id)
        m.selectPaymentMethod(cardA.id)

        f.savedOk(m)

        assertEquals(0L, f.stored(saved.id).reward)
        assertEquals(emptyList(), f.postedCash(saved.id))
    }

    @Test
    fun savingARecordWhoseCardLostItsRateWithTheCategoryReconciliationAdjustmentDeletesThePostedReward() {
        val saved = f.savedExpense(cardA, 1_000)
        f.setRate(cardA, null)
        val m = f.opened(saved.id)
        m.selectCategory(adjustment.id)

        f.savedOk(m)

        assertEquals(0L, f.stored(saved.id).reward)
        assertEquals(emptyList(), f.postedCash(saved.id))
    }

    @Test
    fun savingARewardOf0OfASavedRecordDeletesThePostedRewardAndAChangeBackPostsItAgain() {
        val saved = f.savedExpense(cardA, 1_000)
        val toZero = f.opened(saved.id)
        toZero.setReward("0")
        f.savedOk(toZero)
        assertEquals(emptyList(), f.postedCash(saved.id))

        val back = f.opened(saved.id)
        assertEquals("0", back.view().rewardText)
        assertTrue(back.state.form.rewardManual)
        back.tapRecalculate()
        f.savedOk(back)

        assertEquals(10L, f.postedCash(saved.id).single().amount)
        assertFalse(f.stored(saved.id).rewardManual)
    }

    // ---- 首次開啟 ----

    @Test
    fun theFirstCardExpenseOfANewDatabaseShowsNoRewardUntilTheFirstCardWithARateExistsThenPostsTheFirstReward() {
        val world = RewardFormWorld()
        world.accounts.create("活存", AccountType.CURRENT, 10_000)
        val rewardAccount = world.accounts.create("回饋活存", AccountType.CURRENT, 0)
        val firstForm = world.opened()
        firstForm.selectAccount(world.bank.id)
        assertFalse(firstForm.view().showsPaymentMethod)
        assertFalse(firstForm.view().showsReward)

        val card = world.card("卡A", "1", rewardAccount)
        val m = world.opened()
        m.selectAccount(world.bank.id)
        m.selectCategory(world.categoryRepo.getAll().first { it.type == CategoryType.EXPENSE && !it.fixed }.id)
        m.selectPaymentMethod(card.id)
        m.setAmount("1000")
        assertEquals("10", m.view().rewardText)
        world.savedOk(m)

        val purchase = world.stored("transaction-1")
        assertEquals(10L, purchase.reward)
        val reward = world.stored("transaction-2")
        assertEquals("transaction-1", reward.rewardForId)
        assertEquals(10L, reward.amount)
        assertEquals(rewardAccount.id, reward.accountId)
    }

    @Test
    fun theFirstPointsRewardOfANewDatabaseGetsTheFirstPointsRecordId() {
        val world = RewardFormWorld()
        val bank = world.accounts.create("活存", AccountType.CURRENT, 10_000)
        val pointsAccount = world.accounts.create("點數A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        val card = world.card("點數卡", "2", pointsAccount)
        val m = world.opened()
        m.selectAccount(bank.id)
        m.selectCategory(world.categoryRepo.getAll().first { it.type == CategoryType.EXPENSE && !it.fixed }.id)
        m.selectPaymentMethod(card.id)
        m.setAmount("1250")
        assertEquals("25", m.view().rewardText)

        world.savedOk(m)

        assertEquals("points-record-1", world.pointsRepo.getAll().single().id)
        assertEquals(25L, world.points.balanceOf(pointsAccount.id))
    }

    @Test
    fun aDatabaseWithoutTheFixedCategoryOfTheCashRewardCannotSaveACashRewardAndKeepsTheFormOpen() {
        val world = RewardFormWorld(firstOpen = false)
        world.categories.add(CategoryType.EXPENSE, "餐飲")
        world.categories.add(CategoryType.INCOME, "薪資")
        val bank = world.accounts.create("活存", AccountType.CURRENT, 10_000)
        val rewardAccount = world.accounts.create("回饋活存", AccountType.CURRENT, 0)
        val card = world.card("卡A", "1", rewardAccount)
        val m = world.opened()
        m.selectAccount(bank.id)
        m.selectCategory(world.categoryRepo.getAll().first { it.type == CategoryType.EXPENSE }.id)
        m.selectPaymentMethod(card.id)
        m.setAmount("1000")

        val outcome = world.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals(0, world.transactionRepo.getAll().size)
        assertEquals("10", m.view().rewardText)
        assertEquals("1000", m.view().form.amountText)
    }
}
