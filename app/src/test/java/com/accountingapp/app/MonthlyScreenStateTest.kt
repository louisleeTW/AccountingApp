package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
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

/** A transaction repository whose read can be told to fail, as when the database cannot be read. */
private class FailingTransactions(private val inner: TransactionRepository) : TransactionRepository by inner {
    var fail = false

    override fun getAllWithItems(): List<Transaction> {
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
    private val cash: Account = AccountService(accountRepo).create("隨身現金", AccountType.CASH, 0)
    private val yen: Account = AccountService(accountRepo).create(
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
    private fun drawn(): String {
        val page = screen.page
        val area = when (val body = monthBody(page)) {
            MonthBody.Loading -> "loading"
            MonthBody.Nothing -> "nothing"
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
        val seen = mutableListOf<String>()

        withComposition({ seen += drawn() }) { nextFrame ->
            screen.begin(MonthEntry.Open)
            readAndPublish()
            screen.previous()
            readAndPublish()
            nextFrame()
            spend(2026, 10, 16, 90)
            // The screen leaves and a new MonthlyScreenState takes the kept model back (MonthlyPageKeeper).
            val back = MonthlyScreenState(model)
            back.begin(MonthEntry.Reload)
            assertEquals("2026/10", back.page.monthText)
            back.publish(back.read())
            assertEquals(2, assertIs<MonthBody.Content>(monthBody(back.page)).state.records.size)
        }
    }

    @Test
    fun aReadThatEndsAfterANewerSwitchStartedDoesNotReplaceTheNewerState() {
        spend(2026, 11, 3, 120)
        screen.begin(MonthEntry.Open)
        val first = screen.read()
        screen.previous()

        // The read of the earlier query ends after the switch: its result is the loading state of the newer query.
        assertEquals("2026/10", screen.page.monthText)
        assertEquals(MonthBody.Loading, monthBody(screen.page))
        assertEquals("2026/11", first.monthText)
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
    fun theMonthOfTheSwitcherIsTheMonthTheModelHolds() {
        assertEquals(YearMonth(2026, 11), screen.page.month)
    }
}
