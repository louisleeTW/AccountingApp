package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.InMemoryRecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.RecurringField
import com.accountingapp.presentation.RecurringFormModel
import com.accountingapp.presentation.RecurringFormView
import com.accountingapp.presentation.SaveButtonLook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * What the rule form screen draws after each step that it takes (週期紀錄-新增編輯.md 欄位說明, 情境「點擊取得匯率」). Each test runs
 * the same steps as the screen and a real composition that reads the Compose state of [RecurringFormScreenState]; a step that
 * leaves the drawn value equal draws nothing. This is how the redraw of the form after an edit is proven without a device.
 */
class RecurringFormScreenStateTest {
    private val today = CalendarDate(2026, 11, 21)
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val recurring = RecurringService(InMemoryRecurringRuleRepository(transactionRepo), transactions, accountRepo, categoryRepo)
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    private val usd: Account = accounts.create(
        "美元帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )
    private val jpy: Account = accounts.create(
        "日圓帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.215"),
    )

    private var fetchAnswer: suspend () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }

    /** An open add form with both reads applied, as the screen does, with its screen state showing the form. */
    private fun openedScreen(): Pair<RecurringFormModel, RecurringFormScreenState> {
        val m = RecurringFormModel(
            recurring, accounts, categories, { today }, null,
            fetchRate = { _, _, _ -> fetchAnswer() },
        )
        m.open()
        m.finishOptionsRead(m.readOptions())
        val screen = RecurringFormScreenState()
        screen.publish(m)
        return m to screen
    }

    private fun RecurringFormView.line() =
        "${form.amountText}|$amountPrefix|${form.rateText}|${errors[RecurringField.Amount]}|${errors[RecurringField.Rate]}"

    // ---- the redraw after an edit ----

    @Test
    fun theAmountTheCodeAndTheRateDrawTheNewValueAfterEachEdit() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += it.line() } }) { nextFrame ->
            screen.edit(m) { selectAccount(usd.id) }
            nextFrame()
            screen.edit(m) { setAmount("30") }
            nextFrame()
            screen.edit(m) { setRate("32.15") }
            nextFrame()
            screen.edit(m) { setAmount("30.123") }
            nextFrame()
            screen.edit(m) { setRate("0") }
            nextFrame()
            screen.edit(m) { selectAccount(jpy.id) }
            nextFrame()
        }

        assertEquals(
            listOf(
                "|null||null|null",
                "|USD||null|null",
                "30|USD||null|null",
                "30|USD|32.15|null|null",
                "30.123|USD|32.15|金額須為大於 0 的數字，最多 2 位小數。|null",
                "30.123|USD|0|金額須為大於 0 的數字，最多 2 位小數。|匯率須為大於 0 的數字，最多 6 位小數。",
                "30.123|JPY||金額須為大於 0 的整數。|null",
            ),
            drawn,
        )
    }

    @Test
    fun aStepThatLeavesTheViewEqualDrawsNothingNew() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += it.line() } }) { nextFrame ->
            screen.edit(m) { setAmount("30") }
            nextFrame()
            screen.edit(m) { setAmount("30") }
            nextFrame()
            screen.publish(m)
            nextFrame()
        }

        assertEquals(listOf("|null||null|null", "30|null||null|null"), drawn)
    }

    @Test
    fun theTransferFieldsDrawTheAmountInAndTheRateUnitAfterTheAccountsAreChosen() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                screen.view?.let {
                    drawn += "${it.amountLabel}|${it.form.amountText}|${it.amountPrefix}|${it.amountInPrefix}|${it.rateUnitText}|${it.form.amountInText}"
                }
            },
        ) { nextFrame ->
            screen.edit(m) { setType(TransactionType.TRANSFER) }
            screen.edit(m) { selectAccount(checking.id) }
            screen.edit(m) { selectToAccount(usd.id) }
            nextFrame()
            screen.edit(m) { setAmount("3215") }
            nextFrame()
            screen.edit(m) { setRate("32.15") }
            nextFrame()
        }

        assertEquals(
            listOf(
                "金額 *||null|null|null|",
                "轉出金額 *||null|USD|1 USD = ? 新台幣|",
                "轉出金額 *|3215|null|USD|1 USD = ? 新台幣|",
                "轉出金額 *|3215|null|USD|1 USD = 32.15 新台幣|100.00",
            ),
            drawn,
        )
    }

    // ---- 取得匯率 ----

    @Test
    fun aFetchDrawsTheLoadingStateAtItsStartAndTheRateAtItsEnd() {
        val (m, screen) = openedScreen()
        screen.edit(m) { selectAccount(usd.id) }
        screen.edit(m) { setRate("31") }
        screen.edit(m) { selectCategory(food.id) }
        screen.edit(m) { setAmount("30") }
        screen.edit(m) { selectPeriod(RecurringPeriod.MONTHLY) }
        screen.edit(m) { selectStartDate(today) }
        val answer = CompletableDeferred<RateFetchResult>()
        fetchAnswer = { answer.await() }
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { screen.view?.let { drawn += "${it.fetchingRate}|${it.fetchRateEnabled}|${it.accountFieldEnabled}|${it.saveButton}|${it.form.rateText}|${it.fetchError}" } },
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
                "false|true|true|ENABLED|31|null",
                "true|false|false|DISABLED|31|null",
                "false|true|true|ENABLED|32.15|null",
            ),
            drawn,
        )
    }

    @Test
    fun aFailedFetchDrawsItsMessageAboveTheFormAndKeepsTheRate() {
        val (m, screen) = openedScreen()
        screen.edit(m) { selectAccount(usd.id) }
        screen.edit(m) { setRate("31") }
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += "${it.fetchingRate}|${it.form.rateText}|${it.fetchError}" } }) { nextFrame ->
            nextFrame()
            fetchAnswer = { RateFetchResult.NoNetwork }
            screen.fetchRate(m)
            nextFrame()
            fetchAnswer = { RateFetchResult.ServiceFailure }
            screen.fetchRate(m)
            nextFrame()
            fetchAnswer = { RateFetchResult.NoRateForDate }
            screen.fetchRate(m)
            nextFrame()
            screen.edit(m) { setRate("30") }
            nextFrame()
        }

        assertEquals(
            listOf(
                "false|31|null",
                "false|31|取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。",
                "false|31|取得匯率失敗，請稍後重試，或手動輸入匯率。",
                "false|31|查無 USD 於 2026/11/21 的匯率，請手動輸入匯率。",
                "false|30|null",
            ),
            drawn,
        )
    }

    @Test
    fun aFetchOfATransferDrawsTheAmountInOfTheFetchedRate() {
        val (m, screen) = openedScreen()
        screen.edit(m) { setType(TransactionType.TRANSFER) }
        screen.edit(m) { selectAccount(checking.id) }
        screen.edit(m) { selectToAccount(usd.id) }
        screen.edit(m) { setAmount("3200") }
        fetchAnswer = { RateFetchResult.Success(ExchangeRate.parse("32")) }

        val started = runBlocking { screen.fetchRate(m) }

        assertTrue(started)
        assertEquals("32.00", screen.view!!.form.rateText)
        assertEquals("100.00", screen.view!!.form.amountInText)
        assertFalse(screen.view!!.fetchingRate)
    }

    @Test
    fun aFetchStartsNothingWhenNoRateFieldShowsOrAFetchRuns() {
        val (m, screen) = openedScreen()
        screen.edit(m) { selectAccount(checking.id) }
        val before = screen.view

        assertFalse(runBlocking { screen.fetchRate(m) })
        assertEquals(before, screen.view)

        screen.edit(m) { selectAccount(usd.id) }
        val answer = CompletableDeferred<RateFetchResult>()
        fetchAnswer = { answer.await() }
        var second: Boolean? = null
        runBlocking {
            coroutineScope {
                val first = launch { screen.fetchRate(m) }
                yield()
                second = withTimeoutOrNull(1_000) { screen.fetchRate(m) }
                answer.complete(RateFetchResult.ServiceFailure)
                first.join()
            }
        }

        assertEquals(false, second)
    }

    // ---- the rows of the view ----

    @Test
    fun theRowsFollowTheViewOfTheFormAsItChanges() {
        val (m, screen) = openedScreen()
        fun rows() = recurringFormRows(assertNotNull(screen.view))

        assertEquals(
            listOf(RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.Category,
                RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note),
            rows(),
        )

        screen.edit(m) { selectAccount(usd.id) }
        assertEquals(
            listOf(RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.Category,
                RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.Period, RecurringFormRow.StartDate,
                RecurringFormRow.Note),
            rows(),
        )

        screen.edit(m) { setType(TransactionType.TRANSFER) }
        screen.edit(m) { selectAccount(checking.id) }
        screen.edit(m) { selectToAccount(usd.id) }
        assertEquals(
            listOf(RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount,
                RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.AmountIn, RecurringFormRow.Fee,
                RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note),
            rows(),
        )
    }

    @Test
    fun aFailedFetchAddsTheErrorRowAtTheTop() {
        val (m, screen) = openedScreen()
        screen.edit(m) { selectAccount(usd.id) }
        fetchAnswer = { RateFetchResult.NoNetwork }

        runBlocking { screen.fetchRate(m) }

        assertEquals(RecurringFormRow.FetchError, recurringFormRows(assertNotNull(screen.view)).first())
    }

    @Test
    fun saveStaysOffUntilTheRateIsFetchedAndComesBackAfterIt() {
        val (m, screen) = openedScreen()
        screen.edit(m) { selectAccount(usd.id) }
        screen.edit(m) { selectCategory(food.id) }
        screen.edit(m) { setAmount("30") }
        screen.edit(m) { selectPeriod(RecurringPeriod.MONTHLY) }
        screen.edit(m) { selectStartDate(today) }
        assertEquals(SaveButtonLook.DISABLED, screen.view!!.saveButton)

        runBlocking { screen.fetchRate(m) }

        assertEquals(SaveButtonLook.ENABLED, screen.view!!.saveButton)
    }
}
