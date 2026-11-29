package com.accountingapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performScrollTo
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.InMemoryRecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.RecurringField
import com.accountingapp.presentation.RecurringFormModel
import com.accountingapp.presentation.RecurringFormView
import com.accountingapp.presentation.RecurringSaveOutcome
import com.accountingapp.presentation.SaveButtonLook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The services over in-memory stores for the tests of the stage-4 parts of the rule form screen. Values of the frames of
 * `recurring-record/design/figma.json`: today 2026/11/25, the start date 2026/12/01, the accounts 活存帳戶 and 儲蓄帳戶 (TWD), 美元帳戶 and
 * 美元儲蓄帳戶 (USD), the cards 旅遊卡 and 日常卡 bound to 活存帳戶, the expense categories 家用, 餐飲, 訂閱, 交通, 娛樂 (and [extraExpense]) and the
 * income categories 薪資, 投資, after the three fixed categories of each type.
 */
private class RecurringStage4World(extraExpense: List<String> = emptyList()) {
    val today = CalendarDate(2026, 11, 25)
    val start = CalendarDate(2026, 12, 1)
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository(), cards = cardRepo,
        payments = InMemoryCardPaymentRepository(), pointsRecords = pointsRepo,
    )
    val recurring = RecurringService(InMemoryRecurringRuleRepository(transactionRepo), transactions, accountRepo, categoryRepo, cards = cardRepo)
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cards = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)

    var fetchAnswer: suspend () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }

    init {
        categories.ensureFixedCategories()
    }

    val bank: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    val savings: Account = accounts.create("儲蓄帳戶", AccountType.CURRENT, 500_000)
    val usd: Account = accounts.create("美元帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))
    val usdSavings: Account = accounts.create("美元儲蓄帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))
    val jpy: Account = accounts.create("日圓帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.215"))
    val travel: Card = cards.create(CardDraft("旅遊卡", bank.id, rewardRate = RewardRate.parse("1"), rewardAccountId = bank.id))
    val daily: Card = cards.create(CardDraft("日常卡", bank.id))
    val home: Category = categories.add(CategoryType.EXPENSE, "家用")
    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val subscription: Category = categories.add(CategoryType.EXPENSE, "訂閱")
    init {
        categories.add(CategoryType.EXPENSE, "交通")
        categories.add(CategoryType.EXPENSE, "娛樂")
        extraExpense.forEach { categories.add(CategoryType.EXPENSE, it) }
    }
    val salary: Category = categories.add(CategoryType.INCOME, "薪資")
    val invest: Category = categories.add(CategoryType.INCOME, "投資")
    val shopping: Category? get() = categoryRepo.getAll().firstOrNull { it.name == "購物" }

    fun model(editId: String? = null) = RecurringFormModel(
        recurring, accounts, categories, { today }, editId,
        fetchRate = { _, _, _ -> fetchAnswer() },
        cards = cards,
    )

    /** An open form with both reads applied, as the screen does. */
    fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** The form of frame `stage-4 週期紀錄 新增 支出 每 N 天 已填寫`: 1,200 from 活存帳戶, 家用, 每 N 天 with 30, from 2026/12/01, note 雲端儲存. */
    fun everyNDaysForm(interval: String = "30"): RecurringFormModel = opened().also {
        it.setAmount("1200")
        it.selectAccount(bank.id)
        it.selectCategory(home.id)
        it.selectPeriod(RecurringPeriod.EVERY_N_DAYS)
        it.setIntervalDays(interval)
        it.selectStartDate(start)
        it.setNote("雲端儲存")
    }

    /** The form of frame `stage-4 週期紀錄 新增 支出 信用卡付款 新台幣 已填寫`: 旅遊卡 in 新台幣, 1,500, 購物, 每月, note empty. */
    fun twdCardForm(): RecurringFormModel = opened().also {
        it.selectAccount(bank.id)
        it.selectPaymentMethod(travel.id)
        it.setAmount("1500")
        it.selectCategory(requireNotNull(shopping).id)
        it.selectPeriod(RecurringPeriod.MONTHLY)
        it.selectStartDate(start)
    }

    /** The form of frame `stage-4 週期紀錄 新增 支出 信用卡付款 外幣消費 已填寫`: USD 30.00 at 32.15, 訂閱, 每月, note 雲端儲存. */
    fun foreignCardForm(): RecurringFormModel = opened().also {
        it.selectAccount(bank.id)
        it.selectPaymentMethod(travel.id)
        it.selectConsumptionCurrency(Currency.USD)
        it.setAmount("30.00")
        it.setRate("32.15")
        it.selectCategory(subscription.id)
        it.selectPeriod(RecurringPeriod.MONTHLY)
        it.selectStartDate(start)
        it.setNote("雲端儲存")
    }

    /** A transfer from [from] to [to]: [amount], the cycle 每月 from 2026/12/01. */
    fun transferForm(from: Account = bank, to: Account = savings, amount: String = "10000"): RecurringFormModel = opened().also {
        it.setType(TransactionType.TRANSFER)
        it.setAmount(amount)
        it.selectAccount(from.id)
        it.selectToAccount(to.id)
        it.selectPeriod(RecurringPeriod.MONTHLY)
        it.selectStartDate(start)
    }

    /** The rule of an edit: [draft] saved with today, so a rule that starts today has generated a record (start date and type stay off). */
    fun savedRule(draft: RecurringRuleDraft): String = recurring.create(draft, today).rule.id

    fun archive(card: Card) = cardRepo.save(cardRepo.get(card.id)!!.copy(archived = true))
}

private fun RecurringFormView.rows() = recurringFormRows(this)

/**
 * What the rule form screen decides about the stage-4 fields (週期紀錄-新增編輯.md 欄位說明 間隔天數, 付款方式, 消費幣別, 入帳金額, 手續費, 匯率 and
 * 情境「點擊儲存」; frames `stage-4 週期紀錄 ...` of `recurring-record/design/figma.json`; decisions D-86, D-98, D-99, D-114). The rules are asserted in
 * `:shared` (`RecurringFormStage4Test`, `RecurringFormCardTest`, `RecurringFormFeeTest`); here the screen takes them and decides which rows it
 * draws, in which order, and what it does with the outcome of a save.
 */
class RecurringFormStage4ScreenTest {
    private val world = RecurringStage4World(extraExpense = listOf("購物"))
    private val screen = RecurringFormScreenState()

    private fun shown(m: RecurringFormModel): RecurringFormView {
        screen.publish(m)
        return assertNotNull(screen.view)
    }

    private val base = listOf(RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account)

    // ---- 間隔天數 shows for 每 N 天 only, between 週期 and 起始日 ----

    @Test
    fun theIntervalRowComesAfterThePeriodAndBeforeTheStartDateForEveryNDaysOnly() {
        // 活存帳戶 has cards, so its payment method shows before the category.
        assertEquals(
            base + listOf(RecurringFormRow.PaymentMethod, RecurringFormRow.Category, RecurringFormRow.Period, RecurringFormRow.Interval, RecurringFormRow.StartDate, RecurringFormRow.Note),
            shown(world.everyNDaysForm()).rows(),
        )

        val monthly = world.everyNDaysForm().also { it.selectPeriod(RecurringPeriod.MONTHLY) }
        assertEquals(
            base + listOf(RecurringFormRow.PaymentMethod, RecurringFormRow.Category, RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note),
            shown(monthly).rows(),
        )
    }

    @Test
    fun theIntervalRowIsInTheFormOfAnEmptyEveryNDaysCycleToo() {
        val m = world.opened().also { it.selectPeriod(RecurringPeriod.EVERY_N_DAYS) }

        assertTrue(RecurringFormRow.Interval in shown(m).rows())
        assertEquals("", shown(m).form.intervalText)
    }

    @Test
    fun theIntervalFieldHasItsLabelItsPlaceholderAndItsMessages() {
        val m = world.everyNDaysForm("366")
        val view = shown(m)

        assertEquals("間隔天數 *", view.intervalLabel)
        assertEquals("請輸入間隔天數", view.intervalPlaceholder)
        assertEquals("間隔天數須為 2 到 365 的整數。", view.errors[RecurringField.IntervalDays])
        assertEquals(SaveButtonLook.DISABLED, view.saveButton)

        m.setIntervalDays("30")
        assertNull(shown(m).errors[RecurringField.IntervalDays])
        assertEquals(SaveButtonLook.ENABLED, shown(m).saveButton)
    }

    // ---- 付款方式 and 消費幣別: after 帳戶, before 分類 ----

    @Test
    fun theCardRowsComeAfterTheAccountAndBeforeTheCategory() {
        assertEquals(
            base + listOf(
                RecurringFormRow.PaymentMethod, RecurringFormRow.ConsumptionCurrency, RecurringFormRow.Category, RecurringFormRow.Period,
                RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            shown(world.twdCardForm()).rows(),
        )
    }

    @Test
    fun thePaymentMethodShowsForAnExpenseOnAnAccountWithACardAndTheCurrencyOnlyWhileACardIsChosen() {
        val m = world.opened().also { it.selectAccount(world.bank.id) }
        assertEquals(base + listOf(RecurringFormRow.PaymentMethod, RecurringFormRow.Category), shown(m).rows().take(5))
        assertFalse(RecurringFormRow.ConsumptionCurrency in shown(m).rows())

        m.selectPaymentMethod(world.travel.id)
        assertTrue(RecurringFormRow.ConsumptionCurrency in shown(m).rows())

        m.selectPaymentMethod(com.accountingapp.presentation.RecordFormModel.ACCOUNT_DEBIT_ID)
        assertTrue(RecurringFormRow.PaymentMethod in shown(m).rows())
        assertFalse(RecurringFormRow.ConsumptionCurrency in shown(m).rows())
    }

    @Test
    fun noCardRowShowsForAnAccountWithoutACardForAnIncomeOrForATransfer() {
        val noCard = world.opened().also { it.selectAccount(world.savings.id) }
        assertFalse(RecurringFormRow.PaymentMethod in shown(noCard).rows())

        val income = world.opened().also { it.setType(TransactionType.INCOME); it.selectAccount(world.bank.id) }
        assertFalse(RecurringFormRow.PaymentMethod in shown(income).rows())

        assertFalse(RecurringFormRow.PaymentMethod in shown(world.transferForm(world.bank, world.savings)).rows())
    }

    @Test
    fun aForeignConsumptionCurrencyAddsTheRateTheFetchButtonAndTheCreditedAmountAfterTheCategory() {
        assertEquals(
            base + listOf(
                RecurringFormRow.PaymentMethod, RecurringFormRow.ConsumptionCurrency, RecurringFormRow.Category, RecurringFormRow.Rate,
                RecurringFormRow.FetchRate, RecurringFormRow.Credited, RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            shown(world.foreignCardForm()).rows(),
        )
    }

    @Test
    fun theCreditedAmountShowsForAForeignCardRuleOnlyAndTheRateOfAForeignAccountHasNoCreditedRow() {
        assertFalse(RecurringFormRow.Credited in shown(world.twdCardForm()).rows())

        val foreignAccount = world.opened().also { it.selectAccount(world.usd.id) }
        assertTrue(RecurringFormRow.Rate in shown(foreignAccount).rows())
        assertFalse(RecurringFormRow.Credited in shown(foreignAccount).rows())
    }

    @Test
    fun theCreditedAmountShowsADashUntilTheAmountAndTheRateAreValid() {
        val m = world.foreignCardForm()
        assertEquals("NT$ 965", shown(m).creditedText)

        m.setRate("")
        assertEquals("-", shown(m).creditedText)
        m.setRate("32.15")
        m.setAmount("30.123")
        assertEquals("-", shown(m).creditedText)
    }

    @Test
    fun theAmountUnitHintOfTheModelIsNotAPartOfTheRows() {
        // The frames draw no sentence under 金額 for a card in a foreign currency: the row list has no row for it.
        val rows = shown(world.foreignCardForm()).rows()
        assertEquals(1, rows.count { it == RecurringFormRow.Amount })
        assertFalse(rows.any { it.name.contains("Unit") })
    }

    // ---- 手續費: after 轉入金額, before 週期 ----

    @Test
    fun theFeeRowComesAfterTheTargetAccountAndBeforeThePeriodForATransferInOneCurrency() {
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount, RecurringFormRow.Fee,
                RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            shown(world.transferForm()).rows(),
        )
    }

    @Test
    fun theFeeRowFollowsTheRateAndTheAmountInOfATransferBetweenTwdAndAForeignAccount() {
        val expected = listOf(
            RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount, RecurringFormRow.Rate,
            RecurringFormRow.FetchRate, RecurringFormRow.AmountIn, RecurringFormRow.Fee, RecurringFormRow.Period, RecurringFormRow.StartDate,
            RecurringFormRow.Note,
        )
        assertEquals(expected, shown(world.transferForm(world.bank, world.usd, "3200").also { it.setRate("32.00") }).rows())
        assertEquals(expected, shown(world.transferForm(world.usd, world.bank, "100.00").also { it.setRate("32.00") }).rows())
    }

    @Test
    fun theRateRowOfTwoAccountsOfOneForeignCurrencyShowsOnlyWhileTheFeeIsMoreThanZeroAndHasNoAmountIn() {
        val m = world.transferForm(world.usd, world.usdSavings, "100.00")
        assertFalse(RecurringFormRow.Rate in shown(m).rows(), "no fee")

        m.setFee("0")
        assertFalse(RecurringFormRow.Rate in shown(m).rows(), "fee 0")

        m.setFee("1.50")
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount, RecurringFormRow.Rate,
                RecurringFormRow.FetchRate, RecurringFormRow.Fee, RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            shown(m).rows(),
        )

        m.setFee("")
        assertFalse(RecurringFormRow.Rate in shown(m).rows(), "the fee is empty again")
        assertEquals("", shown(m).form.rateText)
    }

    @Test
    fun theFeeRowShowsForATransferOnly() {
        assertFalse(RecurringFormRow.Fee in shown(world.opened().also { it.selectAccount(world.bank.id) }).rows())
        assertFalse(RecurringFormRow.Fee in shown(world.opened().also { it.setType(TransactionType.INCOME) }).rows())
        assertTrue(RecurringFormRow.Fee in shown(world.opened().also { it.setType(TransactionType.TRANSFER) }).rows())
    }

    @Test
    fun theFeeFieldHasItsLabelItsPlaceholderAndTheCodeOfTheSourceAccount() {
        val usdToTwd = shown(world.transferForm(world.usd, world.bank, "100.00").also { it.setFee("1.50") })
        assertEquals("手續費", usdToTwd.feeLabel)
        assertEquals("選填手續費", usdToTwd.feePlaceholder)
        assertEquals("USD", usdToTwd.feePrefix)

        val twdToUsd = shown(world.transferForm(world.bank, world.usd, "3200").also { it.setFee("30") })
        assertNull(twdToUsd.feePrefix, "a TWD source draws no code")
        assertEquals("USD", twdToUsd.amountInPrefix)
    }

    @Test
    fun theCodeOfTheFeeStandsBeforeATypedFeeOnlyAndAnEmptyFeeDrawsItsPlaceholderAlone() {
        val m = world.transferForm(world.usd, world.usdSavings, "100.00")
        assertNull(recurringFeePrefix(shown(m)), "an empty fee")

        m.setFee("1.50")
        assertEquals("USD", recurringFeePrefix(shown(m)))

        m.setFee("")
        assertNull(recurringFeePrefix(shown(m)), "the fee is empty again")

        val twd = world.transferForm().also { it.setFee("30") }
        assertNull(recurringFeePrefix(shown(twd)), "a TWD source draws no code")
    }

    // ---- the order of the rows ----

    @Test
    fun theBoxesComeFirstThenTheFieldsInTheOrderOfTheFrames() {
        val all = recurringFormRows(
            showsToAccount = false, showsRate = true, showsAmountIn = false, optionsError = "查詢失敗，請重新操作。", fetchError = "取得匯率失敗",
            showsPaymentMethod = true, showsConsumptionCurrency = true, showsCredited = true, showsFee = false, showsInterval = true,
            saveFailure = "儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。",
        )

        assertEquals(
            listOf(
                RecurringFormRow.SaveFailure, RecurringFormRow.OptionsError, RecurringFormRow.FetchError, RecurringFormRow.Type, RecurringFormRow.Amount,
                RecurringFormRow.Account, RecurringFormRow.PaymentMethod, RecurringFormRow.ConsumptionCurrency, RecurringFormRow.Category,
                RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.Credited, RecurringFormRow.Period, RecurringFormRow.Interval,
                RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            all,
        )
    }

    @Test
    fun theFeeIsAfterTheAmountInAndBeforeThePeriodWhateverElseShows() {
        val rows = recurringFormRows(
            showsToAccount = true, showsRate = true, showsAmountIn = true, optionsError = null, fetchError = null,
            showsFee = true, showsInterval = true,
        )

        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount, RecurringFormRow.Rate,
                RecurringFormRow.FetchRate, RecurringFormRow.AmountIn, RecurringFormRow.Fee, RecurringFormRow.Period, RecurringFormRow.Interval,
                RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            rows,
        )
    }

    @Test
    fun theSaveFailureBoxIsAboveTheTwoOtherBoxesAndAFormWithoutItHasNone() {
        val withBox = recurringFormRows(false, false, false, "查詢失敗，請重新操作。", null, saveFailure = "儲存失敗，請重新操作。")
        assertEquals(listOf(RecurringFormRow.SaveFailure, RecurringFormRow.OptionsError, RecurringFormRow.Type), withBox.take(3))
        assertFalse(RecurringFormRow.SaveFailure in recurringFormRows(false, false, false, "查詢失敗，請重新操作。", null))
    }

    // ---- 點擊儲存: where the message of a failed save shows (frame 236:980) ----

    private fun cardForm(): RecurringFormModel = world.twdCardForm()

    @Test
    fun aSaveWhoseCardWasArchivedMeanwhileDrawsTheMessageInABoxAboveTheFormAndNoSnackbar() {
        val m = cardForm()
        shown(m)
        world.archive(world.travel)

        val request = assertNotNull(screen.beginSave(m))
        val end = screen.finishSave(m, m.performSave(request))

        val stay = assertIs<RecurringSaveEnd.Stay>(end)
        assertNull(stay.snackbar, "the frame draws the box, not a snackbar")
        assertEquals("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", screen.saveFailure)
        assertEquals(RecurringFormRow.SaveFailure, screen.rows().first())
    }

    @Test
    fun theFormAfterThatFailureHasThePaymentMethodAccountDebitTheInputAndNoCurrency() {
        val m = cardForm()
        shown(m)
        world.archive(world.travel)
        val request = assertNotNull(screen.beginSave(m))
        screen.finishSave(m, m.performSave(request))

        val view = assertNotNull(screen.view)
        assertEquals(com.accountingapp.presentation.RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertEquals("帳戶扣款", view.paymentMethodName)
        assertEquals("1500", view.form.amountText)
        assertFalse(RecurringFormRow.ConsumptionCurrency in screen.rows())
        assertFalse(view.saving)
        assertEquals(SaveButtonLook.ENABLED, view.saveButton)
    }

    @Test
    fun theOtherFailuresOfASaveStayOnTheSnackbarOfTheStageThreeFrames() {
        val closed = RecurringSaveOutcome.Stay("儲存失敗，帳戶(活存帳戶)已封存，請重新選擇。", setOf(RecurringField.Account))
        val category = RecurringSaveOutcome.Stay("儲存失敗，分類(家用)已停用，請重新選擇。", setOf(RecurringField.Category))
        val write = RecurringSaveOutcome.Stay("儲存失敗，請重新操作。")
        val card = RecurringSaveOutcome.Stay("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", setOf(RecurringField.PaymentMethod))

        assertFalse(recurringStayShowsInBox(closed))
        assertFalse(recurringStayShowsInBox(category))
        assertFalse(recurringStayShowsInBox(write))
        assertTrue(recurringStayShowsInBox(card))
    }

    @Test
    fun aFailedWriteGivesTheMessageToTheSnackbarAndDrawsNoBox() {
        val m = cardForm()
        shown(m)
        assertNotNull(screen.beginSave(m))

        val stay = assertIs<RecurringSaveEnd.Stay>(screen.finishSave(m, m.saveFailedOutcome()))

        assertEquals("儲存失敗，請重新操作。", stay.snackbar)
        assertNull(screen.saveFailure)
    }

    @Test
    fun theBoxGoesAwayAtTheNextEditAndAtTheNextSave() {
        val m = cardForm()
        shown(m)
        world.archive(world.travel)
        screen.finishSave(m, m.performSave(assertNotNull(screen.beginSave(m))))
        assertNotNull(screen.saveFailure)

        screen.edit(m) { setNote("n") }
        assertNull(screen.saveFailure, "an edit takes the box away")

        val again = RecurringSaveOutcome.Stay("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", setOf(RecurringField.PaymentMethod))
        screen.finishSave(m, again.also { assertNotNull(screen.beginSave(m)) })
        assertNotNull(screen.saveFailure)
        assertNotNull(screen.beginSave(m))
        assertNull(screen.saveFailure, "a new save takes the box away while it runs")
    }

    @Test
    fun aSavedRuleAndALeaveOfTheListEndTheFormWithTheirMessage() {
        val m = world.everyNDaysForm()
        shown(m)
        val saved = screen.finishSave(m, m.performSave(assertNotNull(screen.beginSave(m))))

        val done = assertIs<RecurringSaveEnd.Done>(saved)
        assertEquals("儲存成功，已建立此週期紀錄規則。", done.message)
        assertFalse(done.error)

        val gone = screen.finishSave(m, RecurringSaveOutcome.GoBack("儲存失敗，此週期紀錄規則已不存在。"))
        val goneDone = assertIs<RecurringSaveEnd.Done>(gone)
        assertEquals("儲存失敗，此週期紀錄規則已不存在。", goneDone.message)
        assertTrue(goneDone.error)
    }

    // ---- the save flow of the screen: the same steps with an inline runner ----

    private class SaveHarness(val flow: RecurringFormSave, val dones: MutableList<Pair<String?, Boolean>>, val messages: MutableList<Pair<String, Boolean>>)

    private fun harness(runner: BlockingRunner = inlineRunner): SaveHarness {
        val dones = mutableListOf<Pair<String?, Boolean>>()
        val messages = mutableListOf<Pair<String, Boolean>>()
        val flow = RecurringFormSave(
            screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner,
            onDone = { text, error -> dones += text to error },
            onMessage = { text, error -> messages += text to error },
        )
        return SaveHarness(flow, dones, messages)
    }

    @Test
    fun aSaveOfACardThatWasArchivedMeanwhileStaysOnTheFormWithTheBoxAndSendsNoMessageToTheSnackbar() {
        val m = cardForm()
        shown(m)
        world.archive(world.travel)
        val h = harness()

        h.flow.save(m)

        assertEquals(emptyList(), h.dones, "the form stays open")
        assertEquals(emptyList(), h.messages, "the frame draws the box, not a snackbar")
        assertEquals("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", screen.saveFailure)
        assertEquals("1500", assertNotNull(screen.view).form.amountText)
    }

    @Test
    fun aSaveOfAnAccountThatWasArchivedMeanwhileGivesItsMessageToTheSnackbarOnly() {
        val m = world.everyNDaysForm().also { it.selectAccount(world.savings.id) }
        shown(m)
        world.accountRepo.save(world.accountRepo.get(world.savings.id)!!.copy(archived = true))
        val h = harness()

        h.flow.save(m)

        assertEquals(emptyList(), h.dones)
        assertEquals(listOf("儲存失敗，帳戶(儲蓄帳戶)已封存，請重新選擇。" to true), h.messages)
        assertNull(screen.saveFailure)
        assertNull(assertNotNull(screen.view).form.accountId, "the account field is cleared")
    }

    @Test
    fun aSavedRuleLeavesTheFormWithTheSuccessMessage() {
        val m = world.everyNDaysForm()
        shown(m)
        val h = harness()

        h.flow.save(m)

        assertEquals(listOf<Pair<String?, Boolean>>("儲存成功，已建立此週期紀錄規則。" to false), h.dones)
        assertEquals(emptyList(), h.messages)
        assertEquals(1, world.recurring.list().size)
        assertEquals(30, world.recurring.list().single().intervalDays)
    }

    @Test
    fun anEditOfARuleThatIsGoneLeavesTheFormWithTheErrorMessage() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.INCOME, 3_000, world.bank.id, categoryId = world.salary.id, period = RecurringPeriod.MONTHLY, startDate = world.start,
            ),
        )
        val m = world.opened(id)
        shown(m)
        world.recurring.delete(id)
        val h = harness()

        h.flow.save(m)

        assertEquals(listOf<Pair<String?, Boolean>>("儲存失敗，此週期紀錄規則已不存在。" to true), h.dones)
    }

    @Test
    fun aFailedWriteKeepsTheFormGivesTheMessageToTheSnackbarAndASecondTapSavesAgain() {
        val m = world.everyNDaysForm()
        shown(m)
        val failing = object : BlockingRunner {
            var fail = true
            override suspend fun <T> run(block: () -> T): T = if (fail) throw IllegalStateException("database closed") else block()
        }
        val h = harness(failing)

        h.flow.save(m)

        assertEquals(emptyList(), h.dones)
        assertEquals(listOf("儲存失敗，請重新操作。" to true), h.messages)
        assertEquals("1200", assertNotNull(screen.view).form.amountText)
        assertEquals(SaveButtonLook.ENABLED, assertNotNull(screen.view).saveButton)

        failing.fail = false
        h.flow.save(m)

        assertEquals(listOf<Pair<String?, Boolean>>("儲存成功，已建立此週期紀錄規則。" to false), h.dones)
    }

    @Test
    fun aSecondTapWhileTheSaveRunsStartsNothingAndTheMaskShows() {
        val m = world.everyNDaysForm()
        shown(m)
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val gated = object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T {
                calls++
                gate.await()
                return block()
            }
        }
        val h = harness(gated)

        h.flow.save(m)
        assertTrue(assertNotNull(screen.view).saving, "the mask covers the form while the write runs")
        h.flow.save(m)
        gate.complete(Unit)

        assertEquals(1, calls)
        assertEquals(1, h.dones.size)
    }

    // ---- the redraw after an edit ----

    @Test
    fun theViewDrawsTheNewValueAfterEachEditOfTheCardAndIntervalFields() {
        val m = world.opened()
        screen.publish(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                screen.view?.let {
                    drawn += "${it.showsPaymentMethod}|${it.paymentMethodName}|${it.consumptionCurrency}|${it.form.amountText}|${it.form.rateText}|${it.creditedText}|" +
                        "${it.showsInterval}|${it.form.intervalText}|${it.errors[RecurringField.IntervalDays]}"
                }
            },
        ) { nextFrame ->
            screen.edit(m) { selectAccount(world.bank.id) }
            nextFrame()
            screen.edit(m) { selectPaymentMethod(world.travel.id) }
            nextFrame()
            screen.edit(m) { selectConsumptionCurrency(Currency.USD) }
            nextFrame()
            screen.edit(m) { setAmount("30") }
            nextFrame()
            screen.edit(m) { setRate("32.15") }
            nextFrame()
            screen.edit(m) { selectPeriod(RecurringPeriod.EVERY_N_DAYS) }
            nextFrame()
            screen.edit(m) { setIntervalDays("366") }
            nextFrame()
            screen.edit(m) { setIntervalDays("30") }
            nextFrame()
            screen.edit(m) { setIntervalDays("30") }
            nextFrame()
        }

        assertEquals(
            listOf(
                "false|帳戶扣款|TWD|||-|false||null",
                "true|帳戶扣款|TWD|||-|false||null",
                "true|旅遊卡|TWD|||-|false||null",
                "true|旅遊卡|USD|||-|false||null",
                "true|旅遊卡|USD|30||-|false||null",
                "true|旅遊卡|USD|30|32.15|NT\$ 965|false||null",
                "true|旅遊卡|USD|30|32.15|NT\$ 965|true||null",
                "true|旅遊卡|USD|30|32.15|NT\$ 965|true|366|間隔天數須為 2 到 365 的整數。",
                "true|旅遊卡|USD|30|32.15|NT\$ 965|true|30|null",
            ),
            drawn,
        )
    }

    @Test
    fun theViewDrawsTheFeeAndItsUnitAfterEachEditOfATransfer() {
        val m = world.opened()
        screen.publish(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { screen.view?.let { drawn += "${it.showsFee}|${it.form.toAccountId}|${it.form.feeText}|${it.feePrefix}|${it.errors[RecurringField.Fee]}" } },
        ) { nextFrame ->
            screen.edit(m) { setType(TransactionType.TRANSFER) }
            nextFrame()
            screen.edit(m) { selectAccount(world.usd.id) }
            screen.edit(m) { selectToAccount(world.bank.id) }
            nextFrame()
            screen.edit(m) { setFee("1.234") }
            nextFrame()
            screen.edit(m) { setFee("1.50") }
            nextFrame()
        }

        assertEquals(
            listOf(
                "false|null||null|null",
                "true|null||null|null",
                "true|${world.bank.id}||USD|null",
                "true|${world.bank.id}|1.234|USD|手續費須為 0 或大於 0 的數字，最多 2 位小數。",
                "true|${world.bank.id}|1.50|USD|null",
            ),
            drawn,
        )
    }

    @Test
    fun aFetchOfAForeignCardRuleDrawsTheLoadingStateAndThenTheRateAndTheCreditedAmount() {
        val m = world.opened()
        screen.edit(m) { selectAccount(world.bank.id) }
        screen.edit(m) { selectPaymentMethod(world.travel.id) }
        screen.edit(m) { selectConsumptionCurrency(Currency.USD) }
        screen.edit(m) { setAmount("30.00") }
        val answer = CompletableDeferred<RateFetchResult>()
        world.fetchAnswer = { answer.await() }
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                screen.view?.let { drawn += "${it.fetchingRate}|${it.paymentMethodEnabled}|${it.consumptionCurrencyEnabled}|${it.accountFieldEnabled}|${it.form.rateText}|${it.creditedText}" }
            },
        ) { nextFrame ->
            nextFrame()
            coroutineScope {
                val job = launch { screen.fetchRate(m) }
                yield()
                nextFrame()
                answer.complete(RateFetchResult.Success(ExchangeRate.parse("32.15")))
                job.join()
                nextFrame()
            }
        }

        assertEquals(
            listOf(
                "false|true|true|true||-",
                "true|false|false|false||-",
                "false|true|true|true|32.15|NT\$ 965",
            ),
            drawn,
        )
    }

    // ---- the edit form ----

    @Test
    fun theEditFormOfAnIncomeRuleOfEveryNDaysHasTheTypeAndTheStartDateOffAndTheIntervalFilled() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.INCOME, 3_000, world.bank.id, categoryId = world.salary.id, period = RecurringPeriod.EVERY_N_DAYS,
                startDate = world.today, note = "雙週薪", intervalDays = 14,
            ),
        )
        val view = shown(world.opened(id))

        assertFalse(view.typeEnabled)
        assertEquals("建立後不可更改類型", view.typeDisabledTitle)
        assertFalse(view.startDateEnabled)
        assertEquals("已產生紀錄，不可更改起始日", view.startDateDisabledTitle)
        assertEquals("14", view.form.intervalText)
        assertTrue(RecurringFormRow.Interval in view.rows())
    }

    @Test
    fun theEditFormOfARuleWhoseCardIsArchivedShowsTheCardWithTheMarkTheHintAndTheOtherOptions() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_500, world.bank.id, categoryId = world.food.id, period = RecurringPeriod.MONTHLY, startDate = world.start,
                cardId = world.travel.id, consumptionCurrency = Currency.TWD,
            ),
        )
        world.archive(world.travel)
        val view = shown(world.opened(id))

        assertTrue(RecurringFormRow.PaymentMethod in view.rows())
        assertEquals("旅遊卡（已封存）", view.paymentMethodName)
        assertEquals("此規則在還原此信用卡或改選其他付款方式前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄", view.paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "旅遊卡（已封存）", "日常卡"), view.paymentMethodOptions.map { it.label })
        assertFalse(view.typeEnabled)
    }

    @Test
    fun theEditFormOfAForeignCardRuleShowsTheRateWithTwoDecimalsAndTheCreditedAmount() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 3_000, world.bank.id, categoryId = world.subscription.id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, note = "雲端儲存", rate = ExchangeRate.parse("32.5"), cardId = world.travel.id, consumptionCurrency = Currency.USD,
            ),
        )
        val view = shown(world.opened(id))

        assertEquals("32.50", view.form.rateText)
        assertEquals("NT$ 975", view.creditedText)
        assertEquals(
            listOf(RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.PaymentMethod, RecurringFormRow.ConsumptionCurrency, RecurringFormRow.Category, RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.Credited),
            view.rows().take(9),
        )
    }

    @Test
    fun theEditFormOfATransferWithAFeeShowsTheFeeAndTheTypeOff() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, world.bank.id, toAccountId = world.savings.id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, note = "定期儲蓄", fee = 30,
            ),
        )
        val view = shown(world.opened(id))

        assertEquals("30", view.form.feeText)
        assertFalse(view.typeEnabled)
        assertTrue(RecurringFormRow.Fee in view.rows())
    }

    // ---- the state of a row stays with the row ----

    /** The composition number that each row got at its last draw: a row that keeps its state keeps its number. */
    private fun numbersAfter(start: List<RecurringFormRow>, next: List<RecurringFormRow>): Map<RecurringFormRow, Int> {
        var rows by mutableStateOf(start)
        var created = 0
        val numbers = mutableMapOf<RecurringFormRow, Int>()
        withComposition(
            draw = {
                RecurringFormRowsKeyed(rows) { row ->
                    val number = remember { created++ }
                    numbers[row] = number
                }
            },
        ) { nextFrame ->
            rows = next
            nextFrame()
        }
        return numbers
    }

    @Test
    fun theFeeRowKeepsItsStateWhenTheRateRowAppearsAboveItAtTheFirstDigitOfTheFee() {
        val without = recurringFormRows(true, false, false, null, null, showsFee = true)
        val with = recurringFormRows(true, true, false, null, null, showsFee = true)

        val numbers = numbersAfter(without, with)

        assertEquals(without.indexOf(RecurringFormRow.Fee), numbers.getValue(RecurringFormRow.Fee))
        assertEquals(without.indexOf(RecurringFormRow.Note), numbers.getValue(RecurringFormRow.Note))
    }

    @Test
    fun theIntervalRowKeepsTheStateOfTheRowsAroundItWhenTheCycleChanges() {
        val monthly = recurringFormRows(false, false, false, null, null)
        val everyNDays = recurringFormRows(false, false, false, null, null, showsInterval = true)

        val numbers = numbersAfter(monthly, everyNDays)

        assertEquals(monthly.indexOf(RecurringFormRow.Period), numbers.getValue(RecurringFormRow.Period))
        assertEquals(monthly.indexOf(RecurringFormRow.StartDate), numbers.getValue(RecurringFormRow.StartDate))
        assertEquals(monthly.indexOf(RecurringFormRow.Note), numbers.getValue(RecurringFormRow.Note))
    }

    @Test
    fun theRowsBelowTheCardRowsKeepTheirStateWhenTheCardRowsAppear() {
        val plain = recurringFormRows(false, false, false, null, null)
        val card = recurringFormRows(false, true, false, null, null, showsPaymentMethod = true, showsConsumptionCurrency = true, showsCredited = true)

        val numbers = numbersAfter(plain, card)

        assertEquals(plain.indexOf(RecurringFormRow.Category), numbers.getValue(RecurringFormRow.Category))
        assertEquals(plain.indexOf(RecurringFormRow.Note), numbers.getValue(RecurringFormRow.Note))
    }

    private fun RecurringFormScreenState.rows() = recurringFormRows(assertNotNull(view), saveFailure)
}

/**
 * The stage-4 parts of the rule form as the Compose runtime draws them (`RecurringFormFields` over a real model): each frame of
 * `recurring-record/design/figma.json` that the description names, in the light and the dark theme. The window is tall so that the whole form
 * is laid out. A text of a field that the frame shows is asserted in the order of the frame from the top.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecurringFormStage4ContentTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 2600, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = RecurringStage4World(extraExpense = listOf("購物"))
    private val screen = RecurringFormScreenState()

    private fun show(m: RecurringFormModel, dark: Boolean = false) {
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val v = screen.view
                    if (v != null) {
                        RecurringFormFields(
                            m, v, screen.saveFailure,
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                            onChange = { screen.edited(m) }, onFetchRate = {}, onRetry = {}, onLink = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The rows of the menu that is open, from the top: the click targets inside the popup. */
    private fun menuItems(): List<String> = compose.onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction()).fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.top }
        .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } }

    private fun opens(label: String) = compose.onAllNodes(hasClickAction() and hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    private fun tapField(label: String) {
        compose.onNode(hasClickAction() and hasText(label)).performClick()
        compose.waitForIdle()
    }

    // --- frame 235:2 `stage-4 週期紀錄 新增 支出 每 N 天 已填寫` ---

    @Test
    fun theEveryNDaysFormDrawsTheIntervalBetweenThePeriodAndTheStartDate() {
        show(world.everyNDaysForm())

        compose.assertShownInOrder(
            "類型 *", "支出", "收入", "轉帳", "金額 *", "1,200", "帳戶 *", "活存帳戶", "分類 *", "家用", "週期 *", "每 N 天", "間隔天數 *", "30",
            "起始日 *", "2026/12/01", "備註", "雲端儲存",
        )
        // The hints of `screens.json` (`2 到 365 的整數`, `最多 100 字`) are in no frame.
        compose.assertNotShown("2 到 365 的整數", "最多 100 字", "格式 yyyy/MM/dd；最早今天")
    }

    // --- frames 235:142 and 235:284 ---

    @Test
    fun anIntervalThatTheUserClearedDrawsTheRequiredMessageUnderTheFieldAndTheSaveButtonIsOff() {
        show(world.everyNDaysForm())

        compose.onNode(hasSetTextAction() and hasText("間隔天數 *")).performTextReplacement("")
        compose.waitForIdle()

        compose.assertShownInOrder("週期 *", "每 N 天", "間隔天數 *", "請輸入間隔天數", "請輸入間隔天數。", "起始日 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun anIntervalOf366DrawsTheRangeMessageUnderTheField() {
        show(world.everyNDaysForm("366"))

        compose.assertShownInOrder("間隔天數 *", "366", "間隔天數須為 2 到 365 的整數。", "起始日 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun typingTheIntervalOnTheScreenDrawsItsMessageAtOnceAndAValidNumberTakesItAway() {
        show(world.everyNDaysForm())

        compose.onNode(hasSetTextAction() and hasText("間隔天數 *")).performTextReplacement("1")
        compose.waitForIdle()
        compose.assertShownInOrder("間隔天數 *", "1", "間隔天數須為 2 到 365 的整數。")

        compose.onNode(hasSetTextAction() and hasText("間隔天數 *")).performTextReplacement("2")
        compose.waitForIdle()
        compose.assertNotShown("間隔天數須為 2 到 365 的整數。")
    }

    @Test
    fun theIntervalFieldGoesAwayWithTheCycleThatIsNotEveryNDaysAndComesBackEmpty() {
        show(world.everyNDaysForm())

        tapField("週期 *")
        compose.onNode(hasClickAction() and hasText("每月")).performClick()
        compose.waitForIdle()
        compose.assertNotShown("間隔天數 *")

        tapField("週期 *")
        compose.onNode(hasClickAction() and hasText("每 N 天") and isEnabled()).performClick()
        compose.waitForIdle()
        compose.assertShownInOrder("週期 *", "每 N 天", "間隔天數 *", "請輸入間隔天數", "起始日 *")
    }

    // --- frame 235:426 `... 週期選單 展開` ---

    @Test
    fun thePeriodMenuListsTheFiveCyclesInTheOrderOfTheFrame() {
        show(world.opened().also { it.selectAccount(world.bank.id); it.selectCategory(world.home.id); it.selectPeriod(RecurringPeriod.EVERY_N_DAYS) })

        tapField("週期 *")

        assertEquals(listOf("每日", "每週", "每月", "每年", "每 N 天"), menuItems())
    }

    // --- frame 235:589 `stage-4 週期紀錄 編輯 收入 每 N 天 類型與起始日停用` ---

    @Test
    fun theEditFormOfAnIncomeRuleOfEveryNDaysDrawsTheTypeAndTheStartDateOff() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.INCOME, 3_000, world.bank.id, categoryId = world.salary.id, period = RecurringPeriod.EVERY_N_DAYS,
                startDate = world.today, note = "雙週薪", intervalDays = 14,
            ),
        )
        show(world.opened(id))

        compose.assertShownInOrder("類型 *", "金額 *", "3,000", "帳戶 *", "活存帳戶", "分類 *", "薪資", "週期 *", "每 N 天", "間隔天數 *", "14", "起始日 *", "備註", "雙週薪")
        assertFalse(opens("起始日 *"), "the start date takes no tap")
        assertFalse(opens("收入"), "the type takes no tap")
        assertTrue(opens("週期 *") && opens("分類 *"))
    }

    // --- frame 236:2 `... 信用卡付款 新台幣 已填寫` ---

    @Test
    fun theCardPaymentInNewTaiwanDollarsDrawsThePaymentMethodAndTheCurrencyAfterTheAccount() {
        show(world.twdCardForm())

        compose.assertShownInOrder(
            "類型 *", "金額 *", "1,500", "帳戶 *", "活存帳戶", "付款方式 *", "旅遊卡", "消費幣別 *", "新台幣", "分類 *", "購物", "週期 *", "每月", "起始日 *",
            "2026/12/01", "備註",
        )
        compose.assertNotShown("匯率 *", "取得匯率", "入帳金額", "單位為消費幣別 新台幣")
    }

    // --- frame 236:151 `... 外幣消費 已填寫` ---

    @Test
    fun theForeignConsumptionDrawsTheRateTheFetchButtonAndTheCreditedAmountInTheOrderOfTheFrame() {
        show(world.foreignCardForm())

        compose.assertShownInOrder(
            "金額 *", "USD 30.00", "帳戶 *", "活存帳戶", "付款方式 *", "旅遊卡", "消費幣別 *", "USD", "分類 *", "訂閱", "匯率 *", "32.15", "1 USD = 32.15 新台幣",
            "取得匯率", "入帳金額", "NT$ 965", "週期 *", "每月", "起始日 *", "2026/12/01", "備註", "雲端儲存",
        )
        // The sentence of the model under 金額 is in no frame.
        compose.assertNotShown("單位為消費幣別 USD")
    }

    @Test
    fun theCreditedAmountIsReadOnlyAndTheDashShowsWhileTheRateIsEmpty() {
        val m = world.foreignCardForm().also { it.setRate("") }
        show(m)

        compose.assertShownInOrder("取得匯率", "入帳金額", "-", "週期 *")
        assertTrue(compose.onAllNodes(hasSetTextAction() and hasText("入帳金額")).fetchSemanticsNodes().isEmpty(), "no field takes input for 入帳金額")
    }

    // --- frame 236:314 `... 外幣消費 取得匯率中` ---

    @Test
    fun whileTheRateIsFetchedTheAccountThePaymentMethodAndTheCurrencyTakeNoTapAndTheValuesStay() {
        val m = world.foreignCardForm().also { it.setRate("") }
        show(m)
        assertTrue(opens("帳戶 *") && opens("付款方式 *") && opens("消費幣別 *"))

        compose.change { assertNotNull(m.beginFetchRate()); screen.publish(m) }

        assertFalse(opens("帳戶 *"), "the account takes no tap")
        assertFalse(opens("付款方式 *"), "the payment method takes no tap")
        assertFalse(opens("消費幣別 *"), "the consumption currency takes no tap")
        compose.assertShownInOrder("付款方式 *", "旅遊卡", "消費幣別 *", "USD", "匯率 *", "請輸入匯率", "取得匯率", "入帳金額", "-")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
        assertTrue(opens("分類 *"), "the category stays on")
    }

    // --- frame 236:478 `... 外幣消費 驗證錯誤 小數位與匯率` ---

    @Test
    fun theMessagesOfTheForeignAmountAndTheRateShowUnderTheirFieldsAndTheCreditedAmountIsADash() {
        show(world.foreignCardForm().also { it.setAmount("30.123"); it.setRate("0") })

        compose.assertShownInOrder(
            "金額 *", "金額須為大於 0 的數字，最多 2 位小數。", "帳戶 *", "分類 *", "匯率 *", "匯率須為大於 0 的數字，最多 6 位小數。", "取得匯率", "入帳金額", "-",
        )
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    // --- frame 236:643 `... 付款方式選單 展開` ---

    @Test
    fun thePaymentMethodMenuListsTheAccountDebitAndThenTheCardsByName() {
        show(world.opened().also { it.selectAccount(world.bank.id); it.setAmount("1500") })

        tapField("付款方式 *")

        assertEquals(listOf("帳戶扣款", "旅遊卡", "日常卡"), menuItems())
    }

    @Test
    fun aTapOnACardOfTheMenuDrawsTheCurrencyFieldAndATapOnTheAccountDebitTakesItAway() {
        show(world.opened().also { it.selectAccount(world.bank.id) })
        compose.assertNotShown("消費幣別 *")

        tapField("付款方式 *")
        compose.onNode(hasClickAction() and hasText("旅遊卡")).performClick()
        compose.waitForIdle()
        compose.assertShownInOrder("付款方式 *", "旅遊卡", "消費幣別 *", "新台幣", "分類 *")

        tapField("付款方式 *")
        compose.onNode(hasClickAction() and hasText("帳戶扣款")).performClick()
        compose.waitForIdle()
        compose.assertNotShown("消費幣別 *")
    }

    // --- frame 236:808 `... 消費幣別選單 展開` ---

    @Test
    fun theConsumptionCurrencyMenuListsNewTaiwanDollarAndTheTenCurrenciesInTheOrderOfTheFrame() {
        show(world.twdCardForm().also { it.selectConsumptionCurrency(Currency.USD); it.setAmount("30.00") })

        tapField("消費幣別 *")

        assertEquals(listOf("新台幣", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"), menuItems())
    }

    @Test
    fun aTapOnAForeignCurrencyDrawsTheRateRowsAndATapOnNewTaiwanDollarTakesThemAway() {
        show(world.twdCardForm())
        compose.assertNotShown("匯率 *", "入帳金額")

        tapField("消費幣別 *")
        compose.onNode(hasClickAction() and hasText("JPY")).performClick()
        compose.waitForIdle()
        compose.assertShownInOrder("消費幣別 *", "JPY", "匯率 *", "請輸入匯率", "1 JPY = ? 新台幣", "取得匯率", "入帳金額", "-")

        tapField("消費幣別 *")
        compose.onNode(hasClickAction() and hasText("新台幣") and isEnabled()).performClick()
        compose.waitForIdle()
        compose.assertNotShown("匯率 *", "取得匯率", "入帳金額")
    }

    // --- frame 236:980 `stage-4 週期紀錄 新增 儲存失敗 信用卡已封存` ---

    @Test
    fun theMessageOfACardThatWasArchivedDrawsInABoxAboveTheTypeAndThePaymentMethodIsTheAccountDebit() {
        val m = world.twdCardForm()
        screen.publish(m)
        world.archive(world.travel)
        screen.finishSave(m, m.performSave(assertNotNull(screen.beginSave(m))))
        show(m)

        compose.assertShownInOrder(
            "儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", "類型 *", "金額 *", "1,500", "帳戶 *", "活存帳戶", "付款方式 *", "帳戶扣款", "分類 *", "購物", "週期 *",
            "每月", "起始日 *", "備註",
        )
        compose.assertNotShown("消費幣別 *")
    }

    // --- frame 236:1124 `stage-4 週期紀錄 編輯 支出 信用卡已封存` ---

    @Test
    fun theEditFormOfAnArchivedCardDrawsTheCardWithTheMarkAndTheHintUnderThePaymentMethod() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_500, world.bank.id, categoryId = requireNotNull(world.shopping).id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, cardId = world.travel.id, consumptionCurrency = Currency.TWD,
            ),
        )
        world.archive(world.travel)
        show(world.opened(id))

        compose.assertShownInOrder(
            "付款方式 *", "旅遊卡（已封存）", "此規則在還原此信用卡或改選其他付款方式前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄", "消費幣別 *", "新台幣", "分類 *",
            "購物",
        )
        assertFalse(opens("收入"), "the type takes no tap")
    }

    // --- frame 236:1275 `stage-4 週期紀錄 編輯 支出 信用卡付款 外幣消費` ---

    @Test
    fun theEditFormOfAForeignCardRuleDrawsTheRateTheUnitAndTheCreditedAmount() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 3_000, world.bank.id, categoryId = world.subscription.id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, note = "雲端儲存", rate = ExchangeRate.parse("32.5"), cardId = world.travel.id, consumptionCurrency = Currency.USD,
            ),
        )
        show(world.opened(id))

        compose.assertShownInOrder(
            "金額 *", "USD 30.00", "付款方式 *", "旅遊卡", "消費幣別 *", "USD", "分類 *", "訂閱", "匯率 *", "32.50", "1 USD = 32.50 新台幣", "取得匯率", "入帳金額", "NT$ 975",
            "週期 *", "每月",
        )
    }

    // --- frames 237:2, 237:142, 237:296 ---

    @Test
    fun theTransferBetweenTwoTwdAccountsDrawsTheFeeAfterTheTargetAccount() {
        show(world.transferForm().also { it.setFee("30"); it.setNote("定期儲蓄") })

        compose.assertShownInOrder(
            "金額 *", "10,000", "轉出帳戶 *", "活存帳戶", "轉入帳戶 *", "儲蓄帳戶", "手續費", "30", "週期 *", "每月", "起始日 *", "備註", "定期儲蓄",
        )
        compose.assertNotShown("匯率 *", "取得匯率", "轉入金額 *", "選填手續費")
    }

    @Test
    fun theTransferFromTwdToUsdDrawsTheRateTheAmountInAndThenTheFee() {
        show(world.transferForm(world.bank, world.usd, "3200").also { it.setRate("32.00"); it.setFee("30") })

        compose.assertShownInOrder(
            "轉出金額 *", "3,200", "轉出帳戶 *", "活存帳戶", "轉入帳戶 *", "美元帳戶", "匯率 *", "32.00", "1 USD = 32.00 新台幣", "取得匯率", "轉入金額 *", "USD 100.00",
            "手續費", "30", "週期 *",
        )
    }

    @Test
    fun theTransferFromUsdToTwdDrawsTheFeeInUsd() {
        show(world.transferForm(world.usd, world.bank, "100.00").also { it.setRate("32.00"); it.setFee("1.50") })

        compose.assertShownInOrder(
            "轉出金額 *", "USD 100.00", "轉出帳戶 *", "美元帳戶", "轉入帳戶 *", "活存帳戶", "匯率 *", "32.00", "取得匯率", "轉入金額 *", "3,200", "手續費", "USD 1.50", "週期 *",
        )
    }

    // --- frames 237:450 and 237:599 ---

    @Test
    fun twoUsdAccountsWithAFeeAboveZeroDrawTheRateAndTheFetchButtonBeforeTheFee() {
        show(world.transferForm(world.usd, world.usdSavings, "100.00").also { it.setFee("1.50"); it.setRate("32.00") })

        compose.assertShownInOrder(
            "金額 *", "USD 100.00", "轉出帳戶 *", "美元帳戶", "轉入帳戶 *", "美元儲蓄帳戶", "匯率 *", "32.00", "1 USD = 32.00 新台幣", "取得匯率", "手續費", "USD 1.50", "週期 *",
        )
        compose.assertNotShown("轉入金額 *", "轉出金額 *")
    }

    @Test
    fun twoUsdAccountsWithAnEmptyFeeDrawNoRateAndTheFeePlaceholder() {
        show(world.transferForm(world.usd, world.usdSavings, "100.00"))

        compose.assertShownInOrder("轉入帳戶 *", "美元儲蓄帳戶", "手續費", "選填手續費", "週期 *")
        compose.assertNotShown("匯率 *", "取得匯率", "轉入金額 *")
    }

    // --- typing the fee of a pair of one foreign currency: the rate row appears above it and the fee keeps its focus ---

    @Test
    fun theFeeFieldKeepsItsFocusWhileTheFirstTypedDigitMakesTheRateRowAppearAboveIt() {
        show(world.transferForm(world.usd, world.usdSavings, "100.00"))
        compose.assertNotShown("匯率 *")
        val feeField = hasSetTextAction() and hasText("手續費")
        compose.onNode(feeField).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        compose.onNode(feeField).assertIsFocused()

        compose.onNode(feeField).performTextInput("1")
        compose.waitForIdle()

        compose.assertShownInOrder("轉入帳戶 *", "美元儲蓄帳戶", "匯率 *", "請輸入匯率", "取得匯率", "手續費", "USD 1")
        compose.onNode(hasSetTextAction() and hasText("手續費")).assertIsFocused()
    }

    // --- frames 237:739, 237:881, 237:1032, 237:1174 ---

    @Test
    fun aFeeOf12Point5OnATwdSourceDrawsTheIntegerMessageUnderTheField() {
        show(world.transferForm().also { it.setFee("12.5") })

        compose.assertShownInOrder("手續費", "12.5", "手續費須為 0 或大於 0 的整數。", "週期 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun aFeeWithThreeDecimalsOnAUsdPairDrawsTheDecimalMessage() {
        show(world.transferForm(world.usd, world.usdSavings, "100.00").also { it.setFee("1.50"); it.setRate("32.00"); it.setFee("1.234") })

        compose.assertShownInOrder("匯率 *", "32.00", "1 USD = 32.00 新台幣", "取得匯率", "手續費", "USD 1.234", "手續費須為 0 或大於 0 的數字，最多 2 位小數。", "週期 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun aFeeAbove999999999DrawsTheLimitMessageWithTheThousandsSeparator() {
        show(world.transferForm().also { it.setFee("1000000000") })

        compose.assertShownInOrder("手續費", "1,000,000,000", "手續費不可超過 999,999,999。", "週期 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun aFeeAboveZeroOnAUsdPairWithoutARateDrawsTheRequiredMessageOfTheRate() {
        val m = world.transferForm(world.usd, world.usdSavings, "100.00").also { it.setFee("1.50") }
        show(m)

        compose.onNode(hasSetTextAction() and hasText("匯率 *")).performTextReplacement("3")
        compose.onNode(hasSetTextAction() and hasText("匯率 *")).performTextReplacement("")
        compose.waitForIdle()

        compose.assertShownInOrder("匯率 *", "請輸入匯率", "請輸入匯率。", "取得匯率", "手續費", "週期 *")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    // --- frame 237:1323 `stage-4 週期紀錄 編輯 轉帳 含手續費 類型停用` ---

    @Test
    fun theEditFormOfATransferWithAFeeDrawsTheFeeAndTheTypeOff() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, world.bank.id, toAccountId = world.savings.id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, note = "定期儲蓄", fee = 30,
            ),
        )
        show(world.opened(id))

        compose.assertShownInOrder("金額 *", "10,000", "轉出帳戶 *", "活存帳戶", "轉入帳戶 *", "儲蓄帳戶", "手續費", "30", "週期 *", "每月", "起始日 *", "2026/12/01", "備註", "定期儲蓄")
        assertFalse(opens("轉帳"), "the type takes no tap")
    }

    // --- frames 277:2 and 277:102 ---

    @Test
    fun theExpenseCategoryMenuListsTheFixedCategoriesFirstThenTheOthersByCreation() {
        show(world.opened().also { it.setAmount("1200"); it.selectAccount(world.bank.id); it.selectCategory(world.home.id) })

        tapField("分類 *")

        assertEquals(listOf("手續費", "對帳調整", "家用", "餐飲", "訂閱", "交通", "娛樂", "購物"), menuItems())
    }

    @Test
    fun theIncomeCategoryMenuListsTheCardRewardAndTheAdjustmentFirstThenTheOthers() {
        show(world.opened().also { it.setType(TransactionType.INCOME); it.setAmount("1200"); it.selectAccount(world.bank.id); it.selectCategory(world.salary.id) })

        tapField("分類 *")

        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "投資"), menuItems())
    }

    // --- the dark theme ---

    @Test
    fun theDarkThemeDrawsTheSameRowsAndTextsOfTheCardFrame() {
        show(world.foreignCardForm(), dark = true)

        compose.assertShownInOrder(
            "金額 *", "USD 30.00", "帳戶 *", "活存帳戶", "付款方式 *", "旅遊卡", "消費幣別 *", "USD", "分類 *", "訂閱", "匯率 *", "32.15", "取得匯率", "入帳金額", "NT$ 965", "週期 *",
        )
    }

    @Test
    fun theDarkThemeDrawsTheIntervalAndItsMessage() {
        show(world.everyNDaysForm("366"), dark = true)

        compose.assertShownInOrder("間隔天數 *", "366", "間隔天數須為 2 到 365 的整數。")
    }

    @Test
    fun theDarkThemeDrawsTheFeeMessageOfATransfer() {
        show(world.transferForm().also { it.setFee("12.5") }, dark = true)

        compose.assertShownInOrder("手續費", "12.5", "手續費須為 0 或大於 0 的整數。")
    }

    // --- the states of the screen: loading, options loading, saving mask, discard dialog ---

    private fun showScreen(m: RecurringFormModel, dark: Boolean = false, title: String = "新增週期紀錄") {
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val v = screen.view
                    if (v == null || v.state.ruleLoading) {
                        RecurringFormLoading(onCancel = {})
                    } else {
                        RecurringFormContent(
                            m, v, screen.saveFailure,
                            onChange = { screen.edited(m) }, onFetchRate = {}, onRetry = {}, onLink = {}, onCancel = {}, onSave = {},
                            onDiscardCancel = { m.cancelDiscard(); screen.publish(m) }, onDiscardConfirm = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun spinners() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun theEditFormDrawsTheLoadingCardAndTheButtonRowWithSaveOffWhileTheRuleIsRead() {
        val id = world.savedRule(
            RecurringRuleDraft(TransactionType.INCOME, 3_000, world.bank.id, categoryId = world.salary.id, period = RecurringPeriod.MONTHLY, startDate = world.start),
        )
        val m = world.model(id).also { it.open() }
        showScreen(m)

        compose.assertShownInOrder("載入中", "取消", "儲存")
        compose.assertNotShown("類型 *", "金額 *")
        assertFalse(compose.onAllNodes(hasClickAction() and hasText("儲存") and isEnabled()).fetchSemanticsNodes().isNotEmpty(), "儲存 takes no tap")
    }

    @Test
    fun whileTheOptionsLoadTheFieldsOfACardRuleAreOffWithTheSpinnerAndSaveIsOff() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_500, world.bank.id, categoryId = world.food.id, period = RecurringPeriod.MONTHLY, startDate = world.start,
                cardId = world.travel.id, consumptionCurrency = Currency.TWD,
            ),
        )
        val m = world.model(id).also { it.open(); assertNull(it.finishRuleRead(it.readRule())) }
        showScreen(m)

        compose.assertShownInOrder("類型 *", "金額 *", "1,500", "帳戶 *", "付款方式 *", "消費幣別 *", "分類 *", "週期 *")
        assertFalse(opens("帳戶 *") || opens("付款方式 *") || opens("消費幣別 *") || opens("分類 *"), "the pick fields take no tap while the options load")
        assertTrue(spinners() >= 3, "the account, the payment method, and the category show the loading icon: ${spinners()}")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun whileTheSaveRunsTheMaskCoversTheFormWithItsSpinnerAndTheFieldsTakeNoTap() {
        val m = world.everyNDaysForm()
        showScreen(m)
        assertEquals(0, spinners())

        compose.change { assertNotNull(screen.beginSave(m)) }

        assertEquals(1, spinners(), "the saving layer draws one spinner")
        assertTrue(assertNotNull(screen.view).saving)
        assertFalse(opens("週期 *") || opens("起始日 *"), "the cycle and the start date take no tap while the form saves")
        compose.assertShownInOrder("金額 *", "1,200", "間隔天數 *", "30", "取消", "儲存")
    }

    @Test
    fun theDiscardDialogDrawsItsTitleItsSentenceAndItsTwoButtonsOverTheForm() {
        val m = world.everyNDaysForm()
        showScreen(m)

        compose.change { m.tapCancel(); screen.publish(m) }

        compose.assertShownInOrder("捨棄變更", "尚有未儲存的變更，是否確認離開？", "取消", "確認")
    }

    // --- the hint of an archived card is muted text, the hint of an archived account is the warning colour (frame 236:1124, node 236:1235) ---

    /** The number of pixels in [rect] (px, density 1) whose red is far above their blue: the warning colour `#B26A00` has a gap of 178, the muted `#5B6B67` has none. */
    private fun warmPixelsIn(bitmap: Bitmap, rect: androidx.compose.ui.geometry.Rect): Int {
        var count = 0
        for (x in rect.left.toInt() until rect.right.toInt()) {
            for (y in rect.top.toInt() until rect.bottom.toInt()) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.red(pixel) - android.graphics.Color.blue(pixel) >= 60) count++
            }
        }
        return count
    }

    @Test
    fun theHintOfAnArchivedCardIsMutedTextWhileTheHintOfAnArchivedAccountIsTheWarningColour() {
        val id = world.savedRule(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_500, world.bank.id, categoryId = requireNotNull(world.shopping).id, period = RecurringPeriod.MONTHLY,
                startDate = world.start, cardId = world.travel.id, consumptionCurrency = Currency.TWD,
            ),
        )
        world.archive(world.travel)
        world.accountRepo.save(world.accountRepo.get(world.bank.id)!!.copy(archived = true))
        show(world.opened(id))
        val bitmap = drawWindow()

        val cardHint = compose.onAllNodes(hasText("此規則在還原此信用卡", substring = true))[0].fetchSemanticsNode().boundsInRoot
        val accountHint = compose.onAllNodes(hasText("此規則在還原此帳戶", substring = true))[0].fetchSemanticsNode().boundsInRoot

        assertTrue(warmPixelsIn(bitmap, accountHint) > 0, "the hint of the archived account is drawn in the warning colour (the control of this scan)")
        assertEquals(0, warmPixelsIn(bitmap, cardHint), "the hint of the archived card is muted text")
    }

    // --- the chosen row of the framed menu (frames 235:426, 236:643) ---

    private fun assertChosenRowFill(dark: Boolean, accent: Color, surface: Color) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    FramedMenuRow("旅遊卡", chosen = true) {}
                    FramedMenuRow("日常卡", chosen = false) {}
                }
            }
        }
        compose.waitForIdle()
        val bitmap = drawWindow()
        fun middleOf(text: String) = compose.onNode(hasText(text)).fetchSemanticsNode().boundsInRoot.let { (it.top + it.bottom).toInt() / 2 }
        val expected = accent.copy(alpha = 0.14f).compositeOver(surface)
        assertEquals(surface.toArgb(), bitmap.getPixel(2, middleOf("日常卡")), "a row that is not chosen has no fill")
        val chosen = bitmap.getPixel(2, middleOf("旅遊卡"))
        for (channel in listOf(android.graphics.Color::red, android.graphics.Color::green, android.graphics.Color::blue)) {
            val want = channel(expected.toArgb())
            assertTrue(kotlin.math.abs(channel(chosen) - want) <= 1, "the chosen row is the accent colour at 14 %: expected ${expected.toArgb().toUInt().toString(16)} was ${chosen.toUInt().toString(16)}")
        }
    }

    @Test
    fun theChosenRowOfTheMenuUnderTheLightSchemeIsTheAccentAt14PercentAndTheOtherRowIsNotFilled() {
        assertChosenRowFill(dark = false, accent = Color(0xFF00796B), surface = Color(0xFFFFFFFF))
    }

    @Test
    fun theChosenRowOfTheMenuUnderTheDarkSchemeIsTheAccentAt14PercentAndTheOtherRowIsNotFilled() {
        assertChosenRowFill(dark = true, accent = Color(0xFF4FD8C4), surface = Color(0xFF18211F))
    }

    // --- the real framed menu: which row is chosen, and the open border of the field (frames 235:426, 236:643) ---

    /** The rows of the menu that is open, from the top, that carry the semantics flag `selected`: the text of each. */
    private fun chosenMenuRows(): List<String> = compose.onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction() and isSelected()).fetchSemanticsNodes()
        .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } }

    @Test
    fun theMenuOfAPickFieldMarksTheOneRowOfTheChosenValueAndNoOther() {
        show(world.foreignCardForm())

        tapField("付款方式 *")
        assertEquals(listOf("帳戶扣款", "旅遊卡", "日常卡"), menuItems())
        assertEquals(listOf("旅遊卡"), chosenMenuRows())
        compose.onAllNodes(hasAnyAncestor(isPopup()) and hasText("日常卡")).onFirst().performClick()
        compose.waitForIdle()

        tapField("付款方式 *")
        assertEquals(listOf("日常卡"), chosenMenuRows(), "the mark moves with the chosen value")
    }

    @Test
    fun theMenuOfTheCycleMarksTheChosenCycle() {
        show(world.everyNDaysForm())

        tapField("週期 *")

        assertEquals(listOf("每 N 天"), chosenMenuRows())
    }

    private fun fieldBox(label: String) = compose.onNode(hasClickAction() and hasText(label)).fetchSemanticsNode().boundsInRoot

    /**
     * The border ring of a field box, read on pixels that only the border can colour (the label and the trailing icon sit
     * inside the 16 dp padding): the first pixel of the left edge and the last pixel of the right edge at mid height, and
     * the last pixel row of the bottom edge at mid width. The phone has density 1, so 1 dp is 1 px.
     */
    private fun borderRing(bitmap: Bitmap, box: androidx.compose.ui.geometry.Rect): List<Int> {
        val left = box.left.toInt()
        val right = box.right.toInt()
        val bottom = box.bottom.toInt()
        val middleY = ((box.top + box.bottom) / 2).toInt()
        val middleX = ((box.left + box.right) / 2).toInt()
        return listOf(bitmap.getPixel(left, middleY), bitmap.getPixel(right - 1, middleY), bitmap.getPixel(middleX, bottom - 1))
    }

    @Test
    fun aPickFieldWhoseMenuIsOpenDrawsTheAccentBorderAndTheClosedFieldDrawsTheOutline() {
        show(world.foreignCardForm())
        val accent = Color(0xFF00796B).toArgb()
        val outline = Color(0xFFD5E3DF).toArgb()
        val box = fieldBox("消費幣別 *")
        assertEquals(listOf(outline, outline, outline), borderRing(drawWindow(), box), "the closed field draws the 1 dp outline colour on the left, the right and the bottom edge")

        tapField("消費幣別 *")

        assertEquals(listOf(accent, accent, accent), borderRing(drawWindow(), box), "the open field draws the 2 dp accent border on the left, the right and the bottom edge")
        compose.onAllNodes(hasAnyAncestor(isPopup()) and hasText("USD")).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(listOf(outline, outline, outline), borderRing(drawWindow(), fieldBox("消費幣別 *")), "the border returns to the outline colour when the menu closes")
    }

    // --- the fill of 入帳金額 (node 236:285): the `border` colour of the theme, no outline ---

    private fun drawWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    private fun assertCreditedFill(dark: Boolean, border: Color, background: Color) {
        show(world.foreignCardForm(), dark)
        runCatching { compose.onAllNodes(hasText("入帳金額"))[0].performScrollTo() }
        compose.waitForIdle()
        val label = compose.onAllNodes(hasText("入帳金額"))[0].fetchSemanticsNode().boundsInRoot
        val density = compose.density.density
        val bitmap = drawWindow()
        val middle = ((label.top + label.bottom) / 2).toInt()
        assertEquals(border.toArgb(), bitmap.getPixel((360 * 0.7f * density).toInt(), middle), "the fill of the field 入帳金額")
        assertEquals(background.toArgb(), bitmap.getPixel((4 * density).toInt(), middle), "the page beside the field 入帳金額")
    }

    @Test
    fun theCreditedAmountUnderTheLightSchemeIsFilledWithTheBorderColourOfStyleJson() {
        assertCreditedFill(dark = false, border = Color(0xFFD5E3DF), background = Color(0xFFF4FAF8))
    }

    @Test
    fun theCreditedAmountUnderTheDarkSchemeIsFilledWithTheBorderColourOfStyleJson() {
        assertCreditedFill(dark = true, border = Color(0xFF2C3A37), background = Color(0xFF0F1514))
    }
}

/**
 * The box of a failed save is the first row of the scrolled form; on a phone that is shorter than the form, the form scrolls to it (page document
 * 週期紀錄-新增編輯.md, 情境 點擊儲存, row 所選信用卡在儲存前已被封存: the message is shown).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecurringFormStage4ScrollTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 520, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = RecurringStage4World(extraExpense = listOf("購物"))
    private val screen = RecurringFormScreenState()

    private fun scrollOffset(): Int = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value().toInt()

    @Test
    fun aSaveThatFailsWhileTheFormIsScrolledDownScrollsToTheBoxAndShowsTheMessage() {
        val m = world.twdCardForm()
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = false) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val v = screen.view
                    if (v != null) {
                        RecurringFormContent(
                            m, v, screen.saveFailure,
                            onChange = { screen.edited(m) }, onFetchRate = {}, onRetry = {}, onLink = {}, onCancel = {}, onSave = {},
                            onDiscardCancel = {}, onDiscardConfirm = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNode(hasText("備註")).performScrollTo()
        compose.waitForIdle()
        assertTrue(scrollOffset() > 64, "the form is scrolled down by more than the height of the box (offset ${scrollOffset()})")
        val message = "儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。"
        assertTrue(compose.onAllNodes(hasText(message)).fetchSemanticsNodes().isEmpty(), "no box yet")

        world.archive(world.travel)
        compose.runOnUiThread { screen.finishSave(m, m.performSave(assertNotNull(screen.beginSave(m)))) }
        compose.waitForIdle()

        assertEquals(message, screen.saveFailure)
        assertEquals(0, scrollOffset(), "the form scrolled to its top, where the box is")
        compose.onNode(hasText(message)).assertIsDisplayed()
    }
}

/**
 * The file of the rule form takes colours, font sizes, and the font family from the TealFinance theme only (the stack rule "no screen holds a
 * literal colour, font size, or font family").
 */
class RecurringFormStage4ThemeOnlyTest {
    @Test
    fun theFileOfTheRuleFormHoldsNoLiteralColourFontSizeOrFontFamily() {
        // One line of `main` (the layout fix of the rule card) takes the width of the label from the size of the theme's `bodySmall`: it holds no literal.
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecurringScreens.kt")).filterNot { it.contains("MaterialTheme.typography.bodySmall.fontSize.toDp() } * RULE_LABEL_CHARACTERS") }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in RecurringScreens.kt:\n${found.joinToString("\n")}")
    }
}

/**
 * The whole app on each phone of the layout tests, with the services of the app over a database: the first card of the app shows as a payment
 * method at once (the screen passes the cards to the model), and no text of the stage-4 rows wraps or is cut up to the largest font scale.
 */
class RecurringFormStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("新增週期紀錄", "編輯週期紀錄", "返回", "類型 *", "支出", "收入", "轉帳", "取得匯率", "取消", "儲存")
    private val messages = setOf("*。", "此規則在*", "1 USD = *")
    private val cardFields = setOf("付款方式 *", "消費幣別 *", "間隔天數 *", "入帳金額", "手續費")

    private fun seedWithCard(): Seeded {
        lateinit var seeded: Seeded
        seed { s ->
            seeded = seedTypical(s, today)
            s.cards.create(CardDraft("旅遊卡", seeded.salary, rewardRate = RewardRate.parse("1"), rewardAccountId = seeded.salary))
        }
        return seeded
    }

    private fun openAddForm() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
        tap("新增週期紀錄")
        waitFor("金額 *")
        settleOptions()
    }

    @Test
    fun theIntervalFieldShowsWholeAndItsMessageToo() {
        seedWithCard()
        openAddForm()
        pick("週期 *", "每 N 天")
        type("間隔天數 *", "366")

        check("interval", Allowed(wraps = messages), tight + cardFields)
    }

    @Test
    fun theFirstCardOfTheAppShowsAsAPaymentMethodAndAForeignCardRuleShowsItsRowsWhole() {
        seedWithCard()
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        waitFor("付款方式 *")
        pick("付款方式 *", "旅遊卡")
        waitFor("消費幣別 *")
        pick("消費幣別 *", "USD")
        pick("分類 *", "餐飲")
        type("金額 *", "9999999.99")
        type("匯率 *", "32.123456")
        waitFor("入帳金額")

        check("foreign card rule", Allowed(wraps = messages), tight + cardFields)
    }

    @Test
    fun theMessagesOfTheCardRowsShowWhole() {
        seedWithCard()
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        pick("付款方式 *", "旅遊卡")
        pick("消費幣別 *", "USD")
        type("金額 *", "30.123")
        type("匯率 *", "0")

        check("card messages", Allowed(wraps = messages), tight + cardFields)
    }

    @Test
    fun aTransferWithAFeeShowsTheFeeAndItsMessageWhole() {
        seedWithCard()
        openAddForm()
        tap("轉帳")
        pick("轉出帳戶 *", "薪資帳戶")
        pick("轉入帳戶 *", "現金")
        type("金額 *", "999999999")
        type("手續費", "12.5")

        check("transfer fee", Allowed(wraps = messages), tight + cardFields)
    }

    @Test
    fun aTransferBetweenTwoCurrenciesShowsTheRateTheAmountInAndTheFeeWhole() {
        seedWithCard()
        openAddForm()
        tap("轉帳")
        pick("轉出帳戶 *", "薪資帳戶")
        pick("轉入帳戶 *", "美元帳戶")
        type("轉出金額 *", "999999999")
        type("匯率 *", "32.123456")
        type("手續費", "999999999")

        check("transfer with rate and fee", Allowed(wraps = messages), tight + cardFields)
    }

    @Test
    fun theEditFormOfATransferOfEvery14DaysWithAFeeOpensWithBothValuesAtOnce() {
        seed { s ->
            val seeded = seedTypical(s, today)
            s.recurring.create(
                RecurringRuleDraft(
                    TransactionType.TRANSFER, 3_000, seeded.salary, toAccountId = seeded.cash, period = RecurringPeriod.EVERY_N_DAYS, intervalDays = 14,
                    startDate = CalendarDate(today.year + 1, 1, 5), note = "零用金", fee = 25,
                ),
                today,
            )
        }
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
        tap("編輯", index = 0)
        waitFor("編輯週期紀錄")
        waitFor("金額 *")
        settleOptions()
        waitFor("間隔天數 *")

        val page = check("edit every 14 days with a fee", Allowed(wraps = messages), tight + cardFields)

        assertEquals(setOf("14", "25"), page.texts.filter { it.editable && it.text in setOf("14", "25") }.map { it.text }.toSet())
    }

    @Test
    fun theEditFormOfARuleWhoseCardIsArchivedShowsTheCardTheMarkAndTheHintWhole() {
        seed { s ->
            val seeded = seedTypical(s, today)
            val card = s.cards.create(CardDraft("旅遊卡", seeded.salary))
            s.recurring.create(
                RecurringRuleDraft(
                    TransactionType.EXPENSE, 1_500, seeded.salary, categoryId = seeded.food, period = RecurringPeriod.MONTHLY,
                    startDate = CalendarDate(today.year + 1, 1, 5), cardId = card.id, consumptionCurrency = Currency.TWD,
                ),
                today,
            )
            s.cards.archive(card.id)
        }
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
        tap("編輯", index = 0)
        waitFor("編輯週期紀錄")
        waitFor("金額 *")
        settleOptions()
        waitFor("旅遊卡（已封存）")

        check("edit archived card", Allowed(wraps = messages), tight + cardFields)
    }
}
