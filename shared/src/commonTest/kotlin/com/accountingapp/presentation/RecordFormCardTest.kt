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
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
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
 * The services over in-memory stores for the tests of the payment method of the record form: accounts, cards, a store
 * service, a fake rate source ([fetchAnswer], [fetchCalls]) and helpers to open and fill the form as the screen does.
 */
internal class CardFormFixture {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val storeRepo = InMemoryStoreRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cardService = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)

    /** A clock that never moves: the service alone makes each save later than the one before. */
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo, cards = cardRepo,
    )
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo)
    val storeService = StoreService(storeRepo, transactionRepo)
    val today = CalendarDate(2026, 11, 25)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }
    val fetchCalls = mutableListOf<Triple<Currency, CalendarDate, CalendarDate>>()

    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary: Category = categories.add(CategoryType.INCOME, "薪資")

    fun current(name: String = "活存", balance: Long = 10_000, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    fun cash(name: String = "現金", balance: Long = 2_000): Account = accounts.create(name, AccountType.CASH, balance)

    fun usdAccount(name: String = "美元帳戶", balanceMinor: Long = 50_000): Account =
        accounts.create(name, AccountType.CURRENT, balanceMinor, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))

    fun points(name: String = "點數"): Account = accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun card(bound: Account, name: String = "卡A"): Card = cardService.create(CardDraft(name, bound.id))

    fun store(name: String = "全聯"): Store = storeService.add(StoreDraft(name, null))

    fun newModel(editId: String? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId,
        fetchRate = { currency, date, asOf ->
            fetchCalls += Triple(currency, date, asOf)
            fetchAnswer()
        },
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

    /** An open add form of an expense with the account and the category chosen. */
    fun expenseForm(account: Account): RecordFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(food.id)
        return m
    }

    /** An open add form of an expense paid with [card] (consumption currency TWD) on its bound [account]. */
    fun cardExpenseForm(card: Card, account: Account): RecordFormModel {
        val m = expenseForm(account)
        m.selectPaymentMethod(card.id)
        return m
    }

    /** An open add form of a card expense in [currency] with the foreign amount, the rate and the category typed. */
    fun foreignCardForm(card: Card, account: Account, currency: Currency = Currency.USD, amount: String = "20.00", rate: String = "32.15"): RecordFormModel {
        val m = cardExpenseForm(card, account)
        m.selectConsumptionCurrency(currency)
        m.setAmount(amount)
        m.setRate(rate)
        return m
    }

    fun save(m: RecordFormModel): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }

    fun archive(card: Card) {
        cardRepo.save(cardRepo.get(card.id)!!.copy(archived = true))
    }

    fun fetch(m: RecordFormModel) = runTest {
        val request = assertNotNull(m.beginFetchRate())
        m.finishFetchRate(request, m.performFetchRate(request))
    }

    fun add(draft: TransactionDraft): Transaction = transactions.add(draft)

    /** The ids and the labels of the payment method options of the form. */
    fun paymentLabels(m: RecordFormModel): List<String> = m.view().paymentMethodOptions.map { it.label }
}

/** The payment method, the consumption currency and 入帳金額 of the record form (收支紀錄.md 付款方式與信用卡, 刷卡紀錄的消費幣別). */
class RecordFormCardTest {
    private val f = CardFormFixture()

    // ---- 付款方式: when the field shows ----

    @Test
    fun selectingTheAccountOfCardAShowsThePaymentMethodWithAccountDebitAndCardA() {
        val checking = f.current()
        f.card(checking, "卡A")
        val m = f.opened()

        m.selectAccount(checking.id)

        val view = m.view()
        assertTrue(view.showsPaymentMethod)
        assertEquals("付款方式 *", view.paymentMethodLabel)
        assertEquals(listOf("帳戶扣款", "卡A"), f.paymentLabels(m))
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertEquals("帳戶扣款", view.paymentMethodName)
    }

    @Test
    fun anAccountWithoutCardsShowsNoPaymentMethod() {
        val checking = f.current()
        val cash = f.cash()
        f.card(checking, "卡A")
        val m = f.opened()

        m.selectAccount(cash.id)

        assertFalse(m.view().showsPaymentMethod)
        assertTrue(m.view().paymentMethodOptions.isEmpty())
        assertNull(m.view().form.cardId)
    }

    @Test
    fun beforeAnAccountIsChosenThereIsNoPaymentMethod() {
        f.card(f.current(), "卡A")

        assertFalse(f.opened().view().showsPaymentMethod)
    }

    @Test
    fun theCardOptionsAreTheActiveCardsBoundToTheAccountByNameAscendingAndNoOtherCard() {
        val checking = f.current()
        val cash = f.cash()
        f.card(checking, "Gamma")
        f.card(checking, "alpha")
        f.card(checking, "Beta")
        f.card(f.current("活存二"), "OtherAccountCard")
        val archived = f.card(checking, "Archived")
        f.cardService.archive(archived.id)
        val m = f.opened()

        m.selectAccount(checking.id)

        assertEquals(listOf("帳戶扣款", "alpha", "Beta", "Gamma"), f.paymentLabels(m))
        m.selectAccount(cash.id)
        assertTrue(m.view().paymentMethodOptions.isEmpty())
    }

    @Test
    fun anAccountWhoseOnlyCardIsArchivedShowsNoPaymentMethod() {
        val checking = f.current()
        f.cardService.archive(f.card(checking, "卡A").id)
        val m = f.opened()

        m.selectAccount(checking.id)

        assertFalse(m.view().showsPaymentMethod)
    }

    @Test
    fun anIncomeShowsThePaymentMethodAndATransferDoesNot() {
        val checking = f.current()
        f.card(checking, "卡A")
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(checking.id)

        assertTrue(m.view().showsPaymentMethod)

        m.setType(TransactionType.TRANSFER)
        m.selectAccount(checking.id)
        assertFalse(m.view().showsPaymentMethod)
        assertFalse(m.view().showsConsumptionCurrency)
    }

    @Test
    fun theDefaultPaymentMethodOfANewRecordIsAccountDebit() {
        val checking = f.current()
        f.card(checking, "卡A")
        val m = f.opened()
        m.selectAccount(checking.id)

        assertNull(m.view().form.cardId)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, m.view().paymentMethodId)
        assertFalse(m.view().showsConsumptionCurrency)
    }

    @Test
    fun aChoiceThatTheFieldDoesNotOfferChangesNothing() {
        val checking = f.current()
        val cash = f.cash()
        val own = f.card(checking, "卡A")
        val foreign = f.card(f.current("活存二"), "卡B")
        val m = f.cardExpenseForm(own, checking)

        m.selectPaymentMethod(foreign.id)
        m.selectPaymentMethod("card-missing")

        assertEquals(own.id, m.view().form.cardId)
        m.selectAccount(cash.id)
        m.selectPaymentMethod(own.id)
        assertNull(m.view().form.cardId)
    }

    // ---- 付款方式: on edit ----

    @Test
    fun anEditOfACardRecordShowsItsStoredPaymentMethodAndForeignValues() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val record = f.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 2000, checking.id, categoryId = f.food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.15"), twdAmount = 643,
            ),
        )

        val view = f.opened(record.id).view()

        assertEquals(card.id, view.paymentMethodId)
        assertEquals("卡A", view.paymentMethodName)
        assertEquals(Currency.USD, view.consumptionCurrency)
        assertEquals("20.00", view.form.amountText)
        assertEquals("32.15", view.form.rateText)
        assertEquals("643", view.form.creditedText)
        assertEquals("外幣金額 *", view.amountLabel)
        assertEquals("USD", view.amountCurrencyCode)
    }

    @Test
    fun onEditTheCardOfTheRecordStaysWhenItIsArchivedAndIsDroppedAfterAnotherChoice() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        f.card(checking, "卡B")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        f.cardService.archive(card.id)
        val m = f.opened(record.id)

        assertEquals(listOf("帳戶扣款", "卡A", "卡B"), f.paymentLabels(m))
        assertEquals(card.id, m.view().paymentMethodId)
        assertEquals("卡A", m.view().paymentMethodName)

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        assertTrue(f.paymentLabels(m).none { it == "卡A" })
        assertNull(m.view().form.cardId)
    }

    @Test
    fun onEditTheOnlyCardOfTheAccountStillShowsThePaymentMethodWhenTheRecordCardIsArchived() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        f.cardService.archive(card.id)

        val view = f.opened(record.id).view()

        assertTrue(view.showsPaymentMethod)
        assertEquals(listOf("帳戶扣款", "卡A"), view.paymentMethodOptions.map { it.label })
        assertEquals("卡A", view.paymentMethodName)
        assertTrue(view.showsConsumptionCurrency)
    }

    @Test
    fun onEditTheCardOfTheRecordStaysWhenItIsBoundToAnotherAccountNow() {
        val checking = f.current()
        val other = f.current("活存二")
        val card = f.card(checking, "卡A")
        val active = f.card(checking, "卡B")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        f.cardRepo.save(f.cardRepo.get(card.id)!!.copy(boundAccountId = other.id))
        val m = f.opened(record.id)

        assertEquals(listOf("帳戶扣款", "卡A", "卡B"), f.paymentLabels(m))
        assertEquals("卡A", m.view().paymentMethodName)

        m.selectPaymentMethod(active.id)

        assertEquals(listOf("帳戶扣款", "卡B"), f.paymentLabels(m))
    }

    @Test
    fun anEditOfARecordWithoutACardListsNoArchivedCard() {
        val checking = f.current()
        val archived = f.card(checking, "卡A")
        f.card(checking, "卡B")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id))
        f.cardService.archive(archived.id)

        assertEquals(listOf("帳戶扣款", "卡B"), f.paymentLabels(f.opened(record.id)))
    }

    @Test
    fun thePaymentMethodCanChangeOnEditButTheTypeCannot() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id))
        val m = f.opened(record.id)

        assertFalse(m.view().typeEnabled)
        m.setType(TransactionType.INCOME)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
        m.selectPaymentMethod(card.id)
        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        assertEquals(card.id, f.transactions.get(record.id)!!.cardId)
    }

    // ---- 消費幣別 ----

    @Test
    fun theConsumptionCurrencyShowsWithACardWithNewTaiwanDollarAndTheTenCurrenciesInOrder() {
        val checking = f.current()
        val card = f.card(checking)
        val m = f.cardExpenseForm(card, checking)

        val view = m.view()

        assertTrue(view.showsConsumptionCurrency)
        assertEquals("消費幣別 *", view.consumptionCurrencyLabel)
        assertEquals(
            listOf("新台幣", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            view.consumptionCurrencyOptions.map { it.label },
        )
        assertEquals(Currency.entries.map { it.name }, view.consumptionCurrencyOptions.map { it.id })
        assertEquals(Currency.TWD, view.consumptionCurrency)
    }

    @Test
    fun withoutACardThereIsNoConsumptionCurrencyAndItCannotBeChosen() {
        val checking = f.current()
        f.card(checking)
        val m = f.expenseForm(checking)

        assertFalse(m.view().showsConsumptionCurrency)
        m.selectConsumptionCurrency(Currency.USD)

        assertEquals(Currency.TWD, m.view().form.consumptionCurrency)
        assertFalse(m.view().showsRate)
    }

    @Test
    fun aCardRecordInTwdShowsTheAmountLabelAndNoRateAndNoCreditedAmount() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)

        val view = m.view()

        assertEquals("金額 *", view.amountLabel)
        assertEquals("TWD", view.amountCurrencyCode)
        assertFalse(view.showsRate)
        assertFalse(view.showsCredited)
        assertFalse(view.showsTwdValue)
    }

    @Test
    fun aForeignConsumptionCurrencyShowsTheForeignAmountLabelTheRateWithGetRateAndTheCreditedAmount() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)

        m.selectConsumptionCurrency(Currency.USD)

        val view = m.view()
        assertEquals("外幣金額 *", view.amountLabel)
        assertEquals("USD", view.amountCurrencyCode)
        assertTrue(view.showsRate)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertTrue(view.fetchRateEnabled)
        assertTrue(view.showsCredited)
        assertEquals("入帳金額 *", view.creditedLabel)
        assertEquals("請輸入入帳金額", view.creditedPlaceholder)
        assertEquals("TWD", view.creditedCurrencyCode)
        assertFalse(view.showsTwdValue)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.creditedText)
    }

    @Test
    fun theAmountOfACardRecordFollowsTheDecimalsAndTheLimitsOfTheConsumptionCurrencyNotOfTheAccount() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)

        m.setAmount("20.50")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.selectConsumptionCurrency(Currency.USD)
        assertNull(m.view().amountError)
        m.setAmount("20.555")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", m.view().amountError)
        m.setAmount("1000000000.00")
        assertEquals("金額不可超過 999,999,999.99。", m.view().amountError)
        m.setAmount("999,999,999.99")
        assertNull(m.view().amountError)
        m.selectConsumptionCurrency(Currency.JPY)
        m.setAmount("20.5")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
    }

    // ---- 入帳金額 ----

    @Test
    fun aCardExpenseOfUsd2000At3215ShowsTheCreditedAmount643AndChangingItTo650ShowsTheRate32_5() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        assertEquals("643", m.view().form.creditedText)
        assertNull(m.view().creditedError)

        m.setCredited("650")

        assertEquals(ExchangeRate.parse("32.5"), ExchangeRate.parse(m.view().form.rateText))
        assertEquals("32.50", m.view().form.rateText)
        assertEquals("650", m.view().form.creditedText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theCreditedAmountIsTheForeignAmountTimesTheRateRoundedHalfUp() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "0.01", rate = "50")

        assertEquals("1", m.view().form.creditedText)
        m.setRate("49.99")
        assertEquals("0", m.view().form.creditedText)
        m.setAmount("20.01")
        m.setRate("32.15")
        assertEquals("643", m.view().form.creditedText)
        m.setAmount("30.00")
        assertEquals("965", m.view().form.creditedText)
    }

    @Test
    fun aChangeOfTheAmountOrTheRateRecalculatesTheCreditedAmountEvenAfterTheUserEditedIt() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)
        m.setCredited("650")

        m.setAmount("10.00")
        assertEquals("325", m.view().form.creditedText)
        m.setRate("40")
        assertEquals("400", m.view().form.creditedText)
    }

    @Test
    fun aChangeOfTheCreditedAmountRecalculatesTheRateAtSixDecimalsRoundedHalfUp() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "99.50", rate = "32.15")

        m.setCredited("3215")

        assertEquals("32.311558", m.view().form.rateText)
    }

    @Test
    fun aCreditedAmountOf1000And2000OverUsd300GiveTheRates333_333333And666_666667RoundedHalfUp() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "3.00", rate = "1")

        m.setCredited("1000")
        assertEquals("333.333333", m.view().form.rateText)
        m.setCredited("2000")
        assertEquals("666.666667", m.view().form.rateText)
    }

    @Test
    fun aCreditedAmountOf1OverJpy2000000IsATieAtTheSeventhDecimalAndRoundsUpToTheRate0_000001() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, currency = Currency.JPY, amount = "2000000", rate = "1")

        m.setCredited("1")

        assertEquals("0.000001", m.view().form.rateText)
        assertNull(m.view().rateError)
        assertEquals("1", m.view().form.creditedText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aRateThatRoundedToZeroIsLeftByTheRate32WhichRecalculatesTheCreditedAmountAndClearsTheMessage() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, currency = Currency.JPY, amount = "2000000", rate = "1")
        m.setCredited("1")
        m.setAmount("3000000")
        m.setCredited("1")

        assertEquals("0", m.view().form.rateText)
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
        assertFalse(m.view().canSave)

        m.setRate("32")

        assertEquals("96000000", m.view().form.creditedText)
        assertNull(m.view().rateError)
        assertNull(m.view().creditedError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aTenUsdAt3215GivesTheCreditedAmount322BecauseTheHalfRoundsUp() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "10.00", rate = "32.15")

        assertEquals("322", m.view().form.creditedText)
        assertNull(m.view().creditedError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aCreditedAmountChangeKeepsTheRateWhenTheForeignAmountIsEmptyOrNotValid() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "", rate = "32.15")

        m.setCredited("650")
        assertEquals("32.15", m.view().form.rateText)

        m.setAmount("abc")
        m.setCredited("700")
        assertEquals("32.15", m.view().form.rateText)
    }

    @Test
    fun aCreditedAmountThatIsNotValidKeepsTheRateAndShowsItsMessage() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        listOf("0", "6.5", "-3", "abc").forEach {
            m.setCredited(it)
            assertEquals("32.15", m.view().form.rateText, "text $it")
            assertEquals("入帳金額須為大於 0 的整數。", m.view().creditedError, "text $it")
            assertFalse(m.view().canSave)
        }
        m.setCredited("1000000000")
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("入帳金額不可超過 999,999,999。", m.view().creditedError)
    }

    @Test
    fun aCreditedAmountOf1And999999999AreValid() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "199999999.80", rate = "5")

        assertEquals("999999999", m.view().form.creditedText)
        assertNull(m.view().creditedError)
        assertTrue(m.view().canSave)
        m.setAmount("0.20")
        assertEquals("1", m.view().form.creditedText)
        assertNull(m.view().creditedError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aCalculatedCreditedAmountBelow1ShowsTheResultWithItsMessageAndSaveIsOff() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "0.01", rate = "49.99")

        assertEquals("0", m.view().form.creditedText)
        assertEquals("入帳金額須為大於 0 的整數。", m.view().creditedError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aCalculatedCreditedAmountAbove999999999ShowsTheResultWithItsMessageAndSaveIsOff() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "200000.00", rate = "5000")

        assertEquals("1000000000", m.view().form.creditedText)
        assertEquals("入帳金額不可超過 999,999,999。", m.view().creditedError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aRecalculatedRateThatRoundsTo0ShowsZeroWithItsMessageAndSaveIsOff() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "9999999.99", rate = "32.15")

        m.setCredited("1")

        assertEquals("0", m.view().form.rateText)
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aRecalculatedRateAboveTheLimitShowsTheLimitMessage() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "0.01", rate = "32.15")

        m.setCredited("100000")

        assertEquals("匯率不可大於 9,999.999999。", m.view().rateError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aRateOf10000OnAForeignCardExpenseShowsTheLimitMessageAndSaveIsOff() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, rate = "10000")

        assertEquals("匯率不可大於 9,999.999999。", m.view().rateError)
        assertFalse(m.view().canSave)
        m.setRate("9999.999999")
        assertNull(m.view().rateError)
        assertEquals("200000", m.view().form.creditedText)
    }

    @Test
    fun aFetchedRateOf10000OnAForeignCardExpenseShowsTheLimitMessageAndSaveIsOff() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, rate = "")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000)) }

        f.fetch(m)

        assertEquals("匯率不可大於 9,999.999999。", m.view().rateError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theMessagesOfAnEmptyCreditedAmountAndOfAnEmptyRateShowOnlyAfterTheUserTypedInTheField() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")

        assertNull(m.view().creditedError)
        assertNull(m.view().rateError)
        assertFalse(m.view().canSave)

        m.setCredited("5")
        m.setCredited("")
        assertEquals("請輸入入帳金額。", m.view().creditedError)
        m.setRate("5")
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError)
    }

    @Test
    fun theLineItemsAndTheReceiptDiscountOfACardRecordAreInTheConsumptionCurrencyAndTheCreditedAmountFollowsTheAmount() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)
        m.selectConsumptionCurrency(Currency.USD)
        m.setRate("32.15")
        assertTrue(m.addLineItem())
        val first = m.view().lineItems.single().key
        m.setItemName(first, "A")
        m.setItemUnitPrice(first, "12.50")
        m.setItemQuantity(first, "2")
        m.setItemDiscount(first, "1.00")
        assertTrue(m.addLineItem())
        val second = m.view().lineItems.last().key
        m.setItemName(second, "B")
        m.setItemUnitPrice(second, "8.00")
        m.setReceiptDiscount("2.00")

        val view = m.view()

        assertEquals("30.00", view.amountFieldText)
        assertEquals("965", view.form.creditedText)
        assertEquals("USD", view.lineItemCurrencyCode)
        assertEquals(listOf("USD 24.00", "USD 8.00"), view.lineItems.map { it.subtotalText })
        m.setReceiptDiscount("1.00")
        assertEquals("997", m.view().form.creditedText)
        val outcome = f.save(m)
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        val saved = f.transactionRepo.getAll().single()
        assertEquals(3100L, saved.amount)
        assertEquals(997L, saved.twdAmount)
        assertEquals(1250L, f.transactionRepo.getAllWithItems().single().lineItems.first().unitPrice)
    }

    @Test
    fun theItemPricesOfACardRecordInUsdTakeTwoDecimalsAndAWholeNumberIsRefusedInJpy() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)
        m.selectConsumptionCurrency(Currency.JPY)
        assertTrue(m.addLineItem())
        val key = m.view().lineItems.single().key

        m.setItemUnitPrice(key, "12.50")

        assertEquals("單價須為大於 0 的整數。", m.view().lineItems.single().unitPriceError)
        m.selectConsumptionCurrency(Currency.USD)
        assertNull(m.view().lineItems.single().unitPriceError)
    }

    @Test
    fun theRateOfACardRecordFollowsTheMessagesOfTheOtherRates() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)
        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")

        listOf("0", "-1", "1.1234567", "abc").forEach {
            m.setRate(it)
            assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError, "text $it")
            assertFalse(m.view().canSave)
        }
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError)
        m.setRate("9999.999999")
        assertNull(m.view().rateError)
        m.setRate("1.123456")
        assertNull(m.view().rateError)
    }

    @Test
    fun theCreditedAmountOfAnIntegerCurrencyUsesTheWholeUnits() {
        val checking = f.current()
        val jpy = f.foreignCardForm(f.card(checking), checking, currency = Currency.JPY, amount = "2000", rate = "0.215")
        assertEquals("430", jpy.view().form.creditedText)
        assertEquals("1 JPY = ? 新台幣", jpy.view().rateUnitText)

        val krw = f.foreignCardForm(f.card(checking, "卡B"), checking, currency = Currency.KRW, amount = "1000", rate = "0.0245")
        assertEquals("25", krw.view().form.creditedText)
    }

    @Test
    fun aFormWithoutACardServiceShowsNoPaymentMethodAndKeepsTheStageThreeFields() {
        val checking = f.current()
        f.card(checking)
        val m = RecordFormModel(f.transactions, f.accounts, f.categories, f.balances, { f.today })
        m.open()
        m.finishOptionsRead(m.readOptions())

        m.selectAccount(checking.id)

        assertFalse(m.view().showsPaymentMethod)
        assertTrue(m.view().paymentMethodOptions.isEmpty())
        m.selectPaymentMethod("card-1")
        assertNull(m.view().form.cardId)
    }

    @Test
    fun theFirstOpenOfTheFormWithoutAnyCardShowsNoPaymentMethodAndTheFirstRecordIsAnAccountDebitRecord() {
        val cash = f.cash()
        val m = f.opened()

        assertFalse(m.view().showsPaymentMethod)
        assertFalse(m.view().showsConsumptionCurrency)
        assertFalse(m.view().showsCredited)
        m.selectAccount(cash.id)
        m.selectCategory(f.food.id)
        m.setAmount("70")
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))
        assertNull(f.transactionRepo.getAll().single().cardId)
    }

    @Test
    fun theFirstCardOfTheAppIsOfferedAtOnceAfterItIsCreatedAndTheFirstCardRecordIsSaved() {
        val checking = f.current()
        val before = f.opened()
        before.selectAccount(checking.id)
        assertFalse(before.view().showsPaymentMethod)

        val card = f.card(checking, "卡A")
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("1000")

        assertEquals(listOf("帳戶扣款", "卡A"), f.paymentLabels(m))
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))
        assertEquals(card.id, f.transactionRepo.getAll().single().cardId)
    }

    @Test
    fun anEditOfAForeignCardRecordRecalculatesTheCreditedAmountAndSavesTheNewValues() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 2000, checking.id, categoryId = f.food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.15"), twdAmount = 643,
            ),
        )
        val m = f.opened(record.id)

        m.setAmount("30.00")
        assertEquals("965", m.view().form.creditedText)
        m.setCredited("990")
        assertEquals("33.00", m.view().form.rateText)
        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), f.save(m))

        val saved = f.transactions.get(record.id)!!
        assertEquals(3000L, saved.amount)
        assertEquals(ExchangeRate.parse("33"), saved.rate)
        assertEquals(990L, saved.twdAmount)
    }

    @Test
    fun anEditOfACardRecordInTwdAcceptsAChangeToAForeignCurrencyWithItsRateAndCreditedAmount() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        val m = f.opened(record.id)

        m.selectConsumptionCurrency(Currency.USD)
        m.setAmount("20.00")
        m.setRate("32.15")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), f.save(m))
        val saved = f.transactions.get(record.id)!!
        assertEquals(Currency.USD, saved.consumptionCurrency)
        assertEquals(643L, saved.twdAmount)
    }

    @Test
    fun theStageOneSaveRefusesACardThatWasArchivedAndAcceptsOneThatIsNotAndTheCardOfTheRecord() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val base = TransactionFormModel(f.transactions, f.accounts, f.categories, f.balances, cards = f.cardService)
        val form = TransactionForm(TransactionType.EXPENSE, f.today, "100", checking.id, null, f.food.id, "", cardId = card.id)

        assertIs<SaveOutcome.Saved>(base.save(form, editingId = null))
        f.archive(card)
        assertEquals(
            SaveOutcome.Stay("儲存失敗，信用卡(卡A)已封存，請重新選擇。", setOf(FormField.Card)),
            base.save(form, editingId = null),
        )
        val stored = f.transactionRepo.getAll().single()
        assertIs<SaveOutcome.Saved>(base.save(form.copy(amountText = "120"), editingId = stored.id))
    }

    // ---- 變更帳戶 ----

    @Test
    fun changingTheAccountOfACardRecordBringsBackAccountDebitTwdAndClearsTheRateAndTheCreditedAmount() {
        val checking = f.current()
        val cash = f.cash()
        val m = f.foreignCardForm(f.card(checking), checking)
        m.setCredited("650")

        m.selectAccount(cash.id)

        val form = m.view().form
        assertNull(form.cardId)
        assertEquals(Currency.TWD, form.consumptionCurrency)
        assertEquals("", form.rateText)
        assertEquals("", form.creditedText)
        assertEquals("20.00", form.amountText)
        assertFalse(m.view().showsConsumptionCurrency)
        assertFalse(m.view().showsRate)
        assertEquals("金額 *", m.view().amountLabel)
    }

    @Test
    fun changingTheCardRecordToAForeignAccountShowsTheEmptyRateField() {
        val checking = f.current()
        val usd = f.usdAccount()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.selectAccount(usd.id)

        assertTrue(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
        assertTrue(m.view().showsTwdValue)
        assertFalse(m.view().showsCredited)
        assertNull(m.view().form.cardId)
    }

    @Test
    fun choosingTheSameAccountAgainKeepsTheCardRecord() {
        val checking = f.current()
        val card = f.card(checking)
        val m = f.foreignCardForm(card, checking)

        m.selectAccount(checking.id)

        assertEquals(card.id, m.view().form.cardId)
        assertEquals(Currency.USD, m.view().form.consumptionCurrency)
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("643", m.view().form.creditedText)
    }

    @Test
    fun switchingTheTypeOfANewRecordClearsThePaymentMethodTheConsumptionCurrencyTheRateAndTheCreditedAmount() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.setType(TransactionType.INCOME)

        val form = m.view().form
        assertNull(form.accountId)
        assertNull(form.cardId)
        assertEquals(Currency.TWD, form.consumptionCurrency)
        assertEquals("", form.rateText)
        assertEquals("", form.creditedText)
        assertEquals("20.00", form.amountText)
    }

    @Test
    fun switchingToATransferClearsThePaymentMethodToo() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().form.cardId)
        assertEquals(Currency.TWD, m.view().form.consumptionCurrency)
        assertEquals("", m.view().form.creditedText)
    }

    // ---- 變更付款方式 ----

    @Test
    fun fromAccountDebitToACardTheConsumptionCurrencyDefaultsToTwdAndTheAmountTheItemsAndTheStoreStay() {
        val checking = f.current()
        val card = f.card(checking)
        val store = f.store()
        val m = f.expenseForm(checking)
        m.setAmount("100")
        val picker = assertNotNull(m.openStorePicker())
        assertTrue(picker.tapStore(store.id))
        assertTrue(m.addLineItem())
        val item = m.view().lineItems.single().key
        m.setItemName(item, "牛奶")
        m.setItemUnitPrice(item, "85")

        m.selectPaymentMethod(card.id)

        val view = m.view()
        assertEquals(card.id, view.form.cardId)
        assertEquals(Currency.TWD, view.consumptionCurrency)
        assertEquals(store.id, view.form.storeId)
        assertEquals(listOf("牛奶"), view.lineItems.map { it.name })
        assertEquals("85", view.amountFieldText)
        assertTrue(view.showsConsumptionCurrency)
    }

    @Test
    fun fromACardToAccountDebitTheConsumptionCurrencyTheRateAndTheCreditedAmountAreClearedAndTheAmountStays() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        val view = m.view()
        assertNull(view.form.cardId)
        assertEquals(Currency.TWD, view.form.consumptionCurrency)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.creditedText)
        assertEquals("20.00", view.form.amountText)
        assertFalse(view.showsConsumptionCurrency)
        assertFalse(view.showsRate)
        assertFalse(view.showsCredited)
        assertEquals("金額 *", view.amountLabel)
    }

    @Test
    fun fromACardToAccountDebitAnAmountWithDecimalsShowsTheMessageAndStaysUnchanged() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "20.50")

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        assertEquals("20.50", m.view().form.amountText)
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun fromOneCardToAnotherTheConsumptionCurrencyAndTheEnteredValuesStay() {
        val checking = f.current()
        val first = f.card(checking, "卡A")
        val second = f.card(checking, "卡B")
        val m = f.foreignCardForm(first, checking)
        m.setCredited("650")

        m.selectPaymentMethod(second.id)

        val form = m.view().form
        assertEquals(second.id, form.cardId)
        assertEquals(Currency.USD, form.consumptionCurrency)
        assertEquals("20.00", form.amountText)
        assertEquals("32.50", form.rateText)
        assertEquals("650", form.creditedText)
        assertEquals("卡B", m.view().paymentMethodName)
    }

    @Test
    fun choosingTheCurrentPaymentMethodAgainChangesNothing() {
        val checking = f.current()
        val card = f.card(checking)
        val m = f.foreignCardForm(card, checking)

        m.selectPaymentMethod(card.id)

        assertEquals("643", m.view().form.creditedText)
        assertEquals(Currency.USD, m.view().form.consumptionCurrency)
    }

    // ---- 變更消費幣別 ----

    @Test
    fun fromTwdToAForeignCurrencyTheRateAndTheCreditedAmountShowEmptyAndTheAmountStays() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)
        m.setAmount("100")

        m.selectConsumptionCurrency(Currency.USD)

        val view = m.view()
        assertEquals("100", view.form.amountText)
        assertEquals("外幣金額 *", view.amountLabel)
        assertTrue(view.showsRate)
        assertTrue(view.showsCredited)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.creditedText)
    }

    @Test
    fun fromOneForeignCurrencyToAnotherTheRateAndTheCreditedAmountAreClearedAndTheAmountStays() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.selectConsumptionCurrency(Currency.EUR)

        val form = m.view().form
        assertEquals("", form.rateText)
        assertEquals("", form.creditedText)
        assertEquals("20.00", form.amountText)
        assertEquals("1 EUR = ? 新台幣", m.view().rateUnitText)
        assertTrue(m.view().showsRate)
    }

    @Test
    fun fromAForeignCurrencyToTwdTheRateAndTheCreditedAmountAreClearedAndTheForeignAmountStaysAsTheAmount() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "20")

        m.selectConsumptionCurrency(Currency.TWD)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.creditedText)
        assertEquals("20", view.form.amountText)
        assertEquals("金額 *", view.amountLabel)
        assertFalse(view.showsRate)
        assertFalse(view.showsCredited)
    }

    @Test
    fun anAmountWithMoreDecimalsThanTheNewConsumptionCurrencyShowsTheMessageAndStaysUnchanged() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "20.50")

        m.selectConsumptionCurrency(Currency.JPY)
        assertEquals("20.50", m.view().form.amountText)
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        assertFalse(m.view().canSave)

        m.selectConsumptionCurrency(Currency.TWD)
        assertEquals("20.50", m.view().form.amountText)
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
    }

    @Test
    fun choosingTheCurrentConsumptionCurrencyAgainKeepsTheRateAndTheCreditedAmount() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)

        m.selectConsumptionCurrency(Currency.USD)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("643", m.view().form.creditedText)
    }

    @Test
    fun aClearedRateAndCreditedAmountShowNoRequiredMessageUntilTheUserTypesInThem() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)
        m.setCredited("650")

        m.selectConsumptionCurrency(Currency.EUR)

        assertNull(m.view().rateError)
        assertNull(m.view().creditedError)
    }

    // ---- 取得匯率 ----

    @Test
    fun whileTheRateIsFetchedTheDateTheAccountThePaymentMethodTheCurrencyAndSaveAreOff() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val second = f.card(checking, "卡B")
        val m = f.foreignCardForm(card, checking)
        assertTrue(m.view().paymentMethodEnabled)
        assertTrue(m.view().consumptionCurrencyEnabled)

        val request = assertNotNull(m.beginFetchRate())

        val view = m.view()
        assertFalse(view.paymentMethodEnabled)
        assertFalse(view.consumptionCurrencyEnabled)
        assertFalse(view.dateEnabled)
        assertFalse(view.accountFieldsEnabled)
        assertFalse(view.canSave)
        m.selectPaymentMethod(second.id)
        m.selectConsumptionCurrency(Currency.EUR)
        assertEquals(card.id, m.view().form.cardId)
        assertEquals(Currency.USD, m.view().form.consumptionCurrency)
        m.finishFetchRate(request, RateFetchResult.ServiceFailure)
        assertTrue(m.view().paymentMethodEnabled)
        assertTrue(m.view().consumptionCurrencyEnabled)
    }

    @Test
    fun theFetchOfACardRecordAsksTheConsumptionCurrencyAndASuccessRecalculatesTheCreditedAmount() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, rate = "")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }

        f.fetch(m)

        assertEquals(listOf(Triple(Currency.USD, f.today, f.today)), f.fetchCalls)
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("643", m.view().form.creditedText)
        assertNull(m.view().banner)
    }

    @Test
    fun aSuccessfulFetchWithAnEmptyForeignAmountLeavesTheCreditedAmountEmpty() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking, amount = "", rate = "")

        f.fetch(m)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("", m.view().form.creditedText)
    }

    @Test
    fun aFailedFetchKeepsTheRateAndTheCreditedAmountAndShowsTheMessage() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)
        f.fetchAnswer = { RateFetchResult.NoNetwork }

        f.fetch(m)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("643", m.view().form.creditedText)
        assertEquals(RecordFormModel.FETCH_NO_NETWORK_MESSAGE, m.view().banner?.text)
    }

    @Test
    fun aCardRecordInTwdHasNoRateToFetch() {
        val checking = f.current()
        val m = f.cardExpenseForm(f.card(checking), checking)

        assertFalse(m.view().fetchRateEnabled)
        assertNull(m.beginFetchRate())
    }

    // ---- 儲存 ----

    @Test
    fun aCardExpenseInTwdIsSavedWithItsCardAndChangesNoBalance() {
        val checking = f.current(balance = 10_000)
        val card = f.card(checking)
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("1000")

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        val saved = f.transactionRepo.getAll().single()
        assertEquals(card.id, saved.cardId)
        assertEquals(Currency.TWD, saved.consumptionCurrency)
        assertNull(saved.rate)
        assertNull(saved.twdAmount)
        assertEquals(1000L, saved.creditedTwd)
        assertEquals(10_000L, f.balances.balanceOf(checking.id))
    }

    @Test
    fun aForeignCardExpenseIsSavedWithTheConsumptionCurrencyTheRateAndTheCreditedAmount() {
        val checking = f.current()
        val card = f.card(checking)
        val m = f.foreignCardForm(card, checking)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        val saved = f.transactionRepo.getAll().single()
        assertEquals(2000L, saved.amount)
        assertEquals(Currency.USD, saved.consumptionCurrency)
        assertEquals(ExchangeRate.parse("32.15"), saved.rate)
        assertEquals(643L, saved.twdAmount)
        assertEquals(card.id, saved.cardId)
    }

    @Test
    fun aForeignCardExpenseWithAnEditedCreditedAmountIsSavedWithTheRecalculatedRate() {
        val checking = f.current()
        val m = f.foreignCardForm(f.card(checking), checking)
        m.setCredited("650")

        f.save(m)

        val saved = f.transactionRepo.getAll().single()
        assertEquals(ExchangeRate.parse("32.5"), saved.rate)
        assertEquals(650L, saved.twdAmount)
    }

    @Test
    fun aCardIncomeIsSavedAsARefundOfTheCard() {
        val checking = f.current()
        val card = f.card(checking)
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(checking.id)
        m.selectCategory(f.salary.id)
        m.selectPaymentMethod(card.id)
        m.setAmount("300")

        f.save(m)

        val saved = f.transactionRepo.getAll().single()
        assertEquals(TransactionType.INCOME, saved.type)
        assertEquals(card.id, saved.cardId)
        assertEquals(10_000L, f.balances.balanceOf(checking.id))
    }

    @Test
    fun aRecordOfAnAccountWithoutCardsIsSavedAsAccountDebit() {
        val cash = f.cash()
        val m = f.expenseForm(cash)
        m.setAmount("50")

        f.save(m)

        val saved = f.transactionRepo.getAll().single()
        assertNull(saved.cardId)
        assertEquals(Currency.TWD, saved.consumptionCurrency)
        assertNull(saved.twdAmount)
        assertEquals(1_950L, f.balances.balanceOf(cash.id))
    }

    @Test
    fun aSaveOfACardExpenseThatTakesTheAccountBelowItsMinimumBalanceOnPaperShowsNoMinimumBalanceDialog() {
        val checking = f.current(balance = 3_000, minimum = 1_000)
        val card = f.card(checking)
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("2500")

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        assertNull(m.view().minimumDialog)
        assertEquals(3_000L, f.balances.balanceOf(checking.id))
    }

    @Test
    fun theSameExpenseOf2500PaidFromTheAccountShowsTheMinimumBalanceDialog() {
        val checking = f.current(balance = 3_000, minimum = 1_000)
        f.card(checking)
        val m = f.expenseForm(checking)
        m.setAmount("2500")

        val outcome = f.save(m)

        val confirm = assertIs<SaveOutcome.ConfirmMinimum>(outcome)
        assertEquals(listOf("活存：儲存後餘額 NT\$ 500，存款下限 NT\$ 1,000"), confirm.lines.map { it.text })
    }

    @Test
    fun anEditThatMovesACardExpenseToAccountDebitShowsTheMinimumBalanceDialogAndTheReverseEditDoesNot() {
        val checking = f.current(balance = 3_000, minimum = 1_000)
        val card = f.card(checking)
        val cardRecord = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 2_500, checking.id, categoryId = f.food.id, cardId = card.id))
        val debitRecord = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id))

        val toDebit = f.opened(cardRecord.id)
        toDebit.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        assertIs<SaveOutcome.ConfirmMinimum>(f.save(toDebit))

        // As a debit record the 2,500 would take the balance from 2,900 to 500, below the minimum 1,000; as a card record it does not.
        val toCard = f.opened(debitRecord.id)
        toCard.setAmount("2500")
        toCard.selectPaymentMethod(card.id)
        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), f.save(toCard))
        assertNull(toCard.view().minimumDialog)
    }

    @Test
    fun aSaveWithACardThatWasArchivedKeepsTheFormClearsThePaymentFieldsAndShowsTheMessage() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val m = f.foreignCardForm(card, checking)
        m.setCredited("650")
        f.archive(card)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，信用卡(卡A)已封存，請重新選擇。", setOf(FormField.Card)), outcome)
        val view = m.view()
        assertFalse(view.saving)
        assertNull(view.form.cardId)
        assertEquals(Currency.TWD, view.form.consumptionCurrency)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.creditedText)
        assertEquals("20.00", view.form.amountText)
        assertEquals(checking.id, view.form.accountId)
        assertEquals(f.food.id, view.form.categoryId)
        assertEquals("儲存失敗，信用卡(卡A)已封存，請重新選擇。", view.banner?.text)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun theArchivedCardIsNotOfferedAgainAfterTheFailedSave() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val other = f.card(checking, "卡B")
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("100")
        f.archive(card)
        f.save(m)

        assertEquals(listOf("帳戶扣款", "卡B"), f.paymentLabels(m))
        m.selectPaymentMethod(card.id)
        assertNull(m.view().form.cardId)
        m.selectPaymentMethod(other.id)
        assertEquals(other.id, m.view().form.cardId)
    }

    @Test
    fun afterTheClearedCardTheRateAndTheCreditedAmountShowNoRequiredMessageWhenTheCardComesBack() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val other = f.card(checking, "卡B")
        val m = f.foreignCardForm(card, checking)
        m.setRate("32.15")
        f.archive(card)
        f.save(m)

        m.selectPaymentMethod(other.id)
        m.selectConsumptionCurrency(Currency.USD)

        assertNull(m.view().rateError)
        assertNull(m.view().creditedError)
    }

    @Test
    fun anEditCanKeepTheCardOfTheRecordAfterItWasArchivedAndSavesIt() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        val m = f.opened(record.id)
        f.archive(card)
        m.setAmount("120")

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        assertEquals(card.id, f.transactions.get(record.id)!!.cardId)
        assertEquals(120L, f.transactions.get(record.id)!!.amount)
    }

    @Test
    fun anEditThatChoosesAnotherCardThatWasArchivedBeforeTheSaveIsRefusedWithThatCardsName() {
        val checking = f.current()
        val original = f.card(checking, "卡A")
        val other = f.card(checking, "卡B")
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = original.id))
        val m = f.opened(record.id)
        m.selectPaymentMethod(other.id)
        f.archive(other)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，信用卡(卡B)已封存，請重新選擇。", setOf(FormField.Card)), outcome)
        assertEquals(original.id, f.transactions.get(record.id)!!.cardId)
    }

    @Test
    fun theCardCheckComesBeforeTheStoreCheck() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val store = f.store("全聯")
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("100")
        assertTrue(assertNotNull(m.openStorePicker()).tapStore(store.id))
        f.archive(card)
        f.storeService.disable(store.id)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，信用卡(卡A)已封存，請重新選擇。", setOf(FormField.Card)), outcome)
    }

    @Test
    fun theCategoryCheckComesBeforeTheCardCheck() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("100")
        f.archive(card)
        f.categories.disable(f.food.id)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
    }

    @Test
    fun theAccountCheckComesBeforeTheCardCheck() {
        val checking = f.current()
        val card = f.card(checking, "卡A")
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("100")
        f.archive(card)
        f.accountRepo.save(f.accountRepo.get(checking.id)!!.copy(archived = true))

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
    }

    // ---- 刪除 Dialog ----

    @Test
    fun theDeleteDialogOfAnAccountDebitRecordHasTheGeneralText() {
        val checking = f.current()
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id))
        val m = f.opened(record.id)

        assertTrue(m.tapDelete())

        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。", m.view().deleteDialog?.body)
    }

    @Test
    fun theDeleteDialogOfACardExpenseTellsThatTheUnpaidAmountAndTheRewardAreRecalculated() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        val m = f.opened(record.id)

        assertTrue(m.tapDelete())

        assertEquals(
            "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。",
            m.view().deleteDialog?.body,
        )
    }

    @Test
    fun theDeleteDialogOfARefundTellsThatTheUnpaidAmountIsRecalculated() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(TransactionDraft(TransactionType.INCOME, f.today, 100, checking.id, categoryId = f.salary.id, cardId = card.id))
        val m = f.opened(record.id)

        assertTrue(m.tapDelete())

        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算。", m.view().deleteDialog?.body)
    }

    @Test
    fun theDeleteDialogTextFollowsTheStoredRecordNotTheUnsavedPaymentMethod() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        val m = f.opened(record.id)
        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        assertTrue(m.tapDelete())

        assertEquals(RecordFormModel.DELETE_BODY_CARD_EXPENSE, m.view().deleteDialog?.body)
    }

    @Test
    fun deletingACardExpenseRemovesItAndTheUnpaidAmountFollows() {
        val checking = f.current()
        val card = f.card(checking)
        val record = f.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, checking.id, categoryId = f.food.id, cardId = card.id))
        val m = f.opened(record.id)
        m.tapDelete()
        val id = assertNotNull(m.beginDelete())

        val outcome = m.finishDelete(m.performDelete(id))

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), outcome)
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    // ---- the texts of the form ----

    @Test
    fun theTextsOfThePaymentMethodAreInOneObject() {
        assertEquals("付款方式 *", RecordPaymentTexts.PAYMENT_METHOD_LABEL)
        assertEquals("帳戶扣款", RecordPaymentTexts.ACCOUNT_DEBIT_LABEL)
        assertEquals("消費幣別 *", RecordPaymentTexts.CONSUMPTION_CURRENCY_LABEL)
        assertEquals("新台幣", RecordPaymentTexts.TWD_LABEL)
        assertEquals("外幣金額 *", RecordPaymentTexts.FOREIGN_AMOUNT_LABEL)
        assertEquals("入帳金額 *", RecordPaymentTexts.CREDITED_LABEL)
        assertEquals("請輸入入帳金額", RecordPaymentTexts.CREDITED_PLACEHOLDER)
        assertEquals("請輸入入帳金額。", RecordPaymentTexts.CREDITED_REQUIRED)
        assertEquals("儲存失敗，信用卡(卡A)已封存，請重新選擇。", RecordPaymentTexts.cardArchivedMessage("卡A"))
    }

    @Test
    fun theThreeDeleteTextsAreTheTextsOfTheDocument() {
        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。", RecordFormModel.DELETE_BODY)
        assertEquals(
            "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。",
            RecordFormModel.DELETE_BODY_CARD_EXPENSE,
        )
        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算。", RecordFormModel.DELETE_BODY_REFUND)
    }
}
