package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/** A transaction repository whose read can be told to fail, as when the database cannot be read. */
internal class FailingTransactions(private val inner: TransactionRepository) : TransactionRepository by inner {
    var fail = false

    /** Runs once at the start of the next read, as when the user taps while the read runs. */
    var onRead: (() -> Unit)? = null

    override fun getAllWithItems(): List<Transaction> {
        onRead?.also { onRead = null }?.invoke()
        check(!fail) { "read failed" }
        return inner.getAllWithItems()
    }
}

/**
 * What the month list draws after each step that the screen takes (月度檢視-月份清單 情境: 載入與切換月份, 查詢失敗). Each test runs the
 * steps of the screen on [MonthlyScreenState] and a real composition that reads its Compose state; a step that leaves the drawn
 * value equal draws nothing. This is how the redraw of the month list is proven without a device.
 */
class MonthlyScreenStateTest {
    private val today = CalendarDate(2026, 11, 21)
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = FailingTransactions(InMemoryTransactionRepository())
    private val storeRepo = InMemoryStoreRepository()
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = storeRepo)
    private val food = CategoryService(categoryRepo).add(CategoryType.EXPENSE, "餐飲")
    private val cash: Account = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository()).create("隨身現金", AccountType.CASH, 0)
    private val yen: Account = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository()).create(
        "日本旅遊現金", AccountType.CASH, 0, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.2155"),
    )

    private val model = MonthlyPageModel(
        MonthlyViewModel(MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo)),
        today = { today },
    )
    private val screen = MonthlyScreenState(model)

    private fun spend(year: Int, month: Int, day: Int, amount: Long, account: Account = cash, rate: String? = null) = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, CalendarDate(year, month, day), amount, account.id, categoryId = food.id, rate = rate?.let(ExchangeRate::parse),
        ),
    )

    /** One line of what the page draws: the month of the switcher, the kind of the area, and the number of record cards. */
    private fun drawn(state: MonthlyScreenState = screen): String {
        val page = state.page
        val area = when (val body = monthBody(page)) {
            MonthBody.Loading -> "loading"
            MonthBody.QueryFailed -> "nothing"
            is MonthBody.Empty -> "empty:${body.text}"
            is MonthBody.Content -> "content:${body.state.records.size}"
        }
        return "${page.monthText}|$area|${page.message?.message ?: "-"}"
    }

    /** The two steps of the screen for one action: the action returns the loading state, and the read ends it. */
    private fun readAndPublish() = screen.publish(screen.read())

    @Test
    fun enteringThePageDrawsLoadingForTheCurrentMonthThenItsRecords() {
        spend(2026, 11, 3, 120)
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            nextFrame()
            readAndPublish()
            nextFrame()
        }

        assertEquals(listOf("2026/11|loading|-", "2026/11|content:1|-"), seen)
    }

    @Test
    fun aMonthWithoutRecordsDrawsTheNoDataTextInTheArea() {
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            readAndPublish()
            nextFrame()
        }

        assertEquals("2026/11|empty:本月無資料|-", seen.last())
    }

    @Test
    fun aSwitchDrawsLoadingForTheNewMonthThenItsRecords() {
        spend(2026, 11, 3, 120)
        spend(2026, 10, 12, 1_000, yen, rate = "0.2155")
        spend(2026, 10, 15, 80)
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            readAndPublish()
            nextFrame()
            screen.previous()
            nextFrame()
            readAndPublish()
            nextFrame()
            screen.next()
            nextFrame()
            readAndPublish()
            nextFrame()
        }

        assertEquals(
            listOf(
                "2026/11|loading|-", "2026/11|content:1|-",
                "2026/10|loading|-", "2026/10|content:2|-",
                "2026/11|loading|-", "2026/11|content:1|-",
            ),
            seen,
        )
    }

    @Test
    fun aFailedQueryAfterAGoodOneKeepsTheEarlierRecordsAndTheEarlierMonthWithTheMessage() {
        spend(2026, 11, 3, 120)
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            readAndPublish()
            nextFrame()
            screen.previous()
            nextFrame()
            transactionRepo.fail = true
            readAndPublish()
            nextFrame()
        }

        assertEquals("2026/10|loading|-", seen[seen.size - 2])
        assertEquals("2026/11|content:1|查詢失敗，請重新操作。", seen.last())
    }

    @Test
    fun theFirstQueryThatFailsDrawsNothingUnderTheSwitcherAndStaysOnTheCurrentMonth() {
        transactionRepo.fail = true
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            nextFrame()
            readAndPublish()
            nextFrame()
        }

        assertEquals(listOf("2026/11|loading|-", "2026/11|nothing|查詢失敗，請重新操作。"), seen)
    }

    @Test
    fun aQueryThatWorksAfterAFirstFailureDrawsTheRecords() {
        spend(2026, 11, 3, 120)
        transactionRepo.fail = true
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            readAndPublish()
            nextFrame()
            transactionRepo.fail = false
            screen.reload()
            readAndPublish()
            nextFrame()
        }

        assertEquals("2026/11|content:1|-", seen.last())
    }

    @Test
    fun theReloadAfterTheRecordEditReadsTheMonthThatWasSelected() {
        spend(2026, 10, 15, 80)
        screen.begin(MonthEntry.Open)
        readAndPublish()
        screen.previous()
        readAndPublish()
        spend(2026, 10, 16, 90)
        // The screen leaves and a new MonthlyScreenState takes the kept model back (MonthlyPageKeeper).
        val back = MonthlyScreenState(model)

        back.begin(MonthEntry.Reload)

        assertEquals("2026/10|loading|-", drawn(back))
        back.publish(back.read())
        assertEquals("2026/10|content:2|-", drawn(back))
    }

    @Test
    fun enteringAgainAfterAVisitDrawsLoadingForTheCurrentMonthWithoutTheEarlierRows() {
        spend(2026, 10, 15, 80)
        screen.begin(MonthEntry.Open)
        readAndPublish()
        screen.previous()
        readAndPublish()
        val again = MonthlyScreenState(model)
        assertEquals("2026/10|content:1|-", drawn(again))

        again.begin(MonthEntry.Open)

        assertEquals("2026/11|loading|-", drawn(again))
        assertEquals(null, again.page.content)
    }

    @Test
    fun enteringAgainAfterAFirstFailureDrawsLoadingThenTheRecords() {
        spend(2026, 11, 3, 120)
        transactionRepo.fail = true
        screen.begin(MonthEntry.Open)
        readAndPublish()
        transactionRepo.fail = false
        val again = MonthlyScreenState(model)

        again.begin(MonthEntry.Open)

        assertEquals("2026/11|loading|-", drawn(again))
        again.publish(again.read())
        assertEquals("2026/11|content:1|-", drawn(again))
    }

    @Test
    fun aReadThatEndsAfterANewerSwitchStartedDoesNotReplaceTheNewerState() {
        spend(2026, 11, 3, 120)
        screen.begin(MonthEntry.Open)
        // The user taps 上個月 while the read of 2026/11 runs.
        transactionRepo.onRead = { screen.previous() }

        screen.publish(screen.read())

        assertEquals("2026/10|loading|-", drawn())
        readAndPublish()
        assertEquals("2026/10|empty:本月無資料|-", drawn())
    }

    // ---- the end of a read (the code that the screen runs after each step) ----

    private class Shown {
        val messages = mutableListOf<Pair<String, Boolean>>()
        val onMessage: (String, Boolean) -> Unit = { text, error -> messages += text to error }
    }

    @Test
    fun theEndOfAReadPublishesTheResultAndShowsItsMessageOnce() {
        spend(2026, 11, 3, 120)
        screen.begin(MonthEntry.Open)
        val shown = Shown()

        runBlocking { screen.finish({ screen.read() }, shown.onMessage) }

        assertEquals("2026/11|content:1|-", drawn())
        assertEquals(emptyList(), shown.messages)
    }

    @Test
    fun aQueryFailureOfTheModelShowsItsMessageAsAnError() {
        transactionRepo.fail = true
        screen.begin(MonthEntry.Open)
        val shown = Shown()

        runBlocking { screen.finish({ screen.read() }, shown.onMessage) }

        assertEquals("2026/11|nothing|查詢失敗，請重新操作。", drawn())
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown.messages)
    }

    @Test
    fun anErrorOutsideTheModelStopsTheLoadingAndShowsTheQueryFailureMessage() {
        screen.begin(MonthEntry.Open)
        val shown = Shown()

        runBlocking { screen.finish({ throw IllegalStateException("database cannot open") }, shown.onMessage) }

        assertEquals("2026/11|nothing|查詢失敗，請重新操作。", drawn())
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown.messages)
    }

    @Test
    fun aCancelledReadShowsNoFailureMessageAndKeepsTheLoadingState() {
        screen.begin(MonthEntry.Open)
        val shown = Shown()

        assertFailsWith<CancellationException> {
            runBlocking { screen.finish({ throw CancellationException("left the page") }, shown.onMessage) }
        }

        assertEquals("2026/11|loading|-", drawn())
        assertEquals(emptyList(), shown.messages)
    }

    @Test
    fun aStoppedLoadAfterAnErrorOutsideTheModelDrawsNothingAndTheQueryFailureMessage() {
        screen.begin(MonthEntry.Open)

        screen.stopWithQueryFailure()

        assertEquals("2026/11|nothing|查詢失敗，請重新操作。", drawn())
    }

    @Test
    fun theMessageOfAResultShowsOnceEvenWhenTwoReadsEndWithTheSameState() {
        transactionRepo.fail = true
        screen.begin(MonthEntry.Open)
        val end = screen.read()

        assertEquals("查詢失敗，請重新操作。", screen.takeMessage(end)?.message)
        // A second read that ends with the same state (no query was waiting) returns the model state again.
        assertEquals(null, screen.takeMessage(screen.read()))
    }

    @Test
    fun aResultWithoutAMessageGivesNoMessageAndANewFailureGivesItAgain() {
        spend(2026, 11, 3, 120)
        screen.begin(MonthEntry.Open)
        assertEquals(null, screen.takeMessage(screen.read()))

        transactionRepo.fail = true
        screen.reload()
        assertEquals("查詢失敗，請重新操作。", screen.takeMessage(screen.read())?.message)
        screen.reload()
        assertEquals("查詢失敗，請重新操作。", screen.takeMessage(screen.read())?.message)
    }

    @Test
    fun theMonthOfTheSwitcherIsTheMonthOfTheLastSwitch() {
        screen.begin(MonthEntry.Open)
        screen.previous()
        screen.previous()
        screen.next()

        assertEquals(YearMonth(2026, 10), screen.page.month)
    }
}
