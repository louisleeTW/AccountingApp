package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/**
 * The messages of the required fields that the frames `stage-3 新增紀錄 轉帳 驗證錯誤 未填` (80:542) draw: 金額, 匯率 and 轉入金額 show
 * their message when they are empty after the user typed in them, never on a form that nobody edited, and never for a field that the
 * form cleared itself. Also: every edit gives the screen a view that differs from the one before, which is what the redraw needs.
 */
class RecordFormRequiredMessageTest {
    private val f = RecordFormFixture()

    // ---- 金額 ----

    @Test
    fun theAmountMessageHasTheFullStopOfTheFrame() {
        val m = f.expenseForm(f.twd("活存"))

        assertEquals("請輸入金額。", f.base.validate(m.view().form).amount)
    }

    @Test
    fun anAmountThatNobodyTypedInShowsNoMessageBeforeAndAfterTheAccountIsChosen() {
        val account = f.twd("活存")
        val m = f.opened()
        assertNull(m.view().amountError)

        m.selectAccount(account.id)

        assertEquals(account.id, m.view().form.accountId)
        assertNull(m.view().amountError)
    }

    @Test
    fun anAmountThatIsEmptyAfterTheUserTypedInItShowsTheRequiredMessage() {
        val m = f.expenseForm(f.twd("活存"))
        m.setAmount("30")
        assertNull(m.view().amountError)

        m.setAmount("")

        assertEquals("請輸入金額。", m.view().amountError)
    }

    @Test
    fun theAmountMessageKeepsShowingWhenTheTypeIsSwitchedBecauseTheAmountStays() {
        val m = f.expenseForm(f.twd("活存"))
        m.setAmount("30")
        m.setAmount("")

        m.setType(TransactionType.INCOME)

        assertEquals("請輸入金額。", m.view().amountError)
    }

    // ---- 匯率 ----

    @Test
    fun aRateThatNobodyTypedInShowsNoMessage() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30")

        assertNull(m.view().rateError)
    }

    @Test
    fun aRateThatIsEmptyAfterTheUserTypedInItShowsTheRequiredMessage() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30")
        m.setRate("32.15")

        m.setRate("")

        assertEquals("請輸入匯率。", m.view().rateError)
    }

    @Test
    fun aRateThatTheFormClearedItselfShowsNoMessage() {
        val usd = f.usd("美元")
        val jpy = f.jpy("日圓")
        val m = f.expenseForm(usd)
        m.setRate("32.15")

        m.selectAccount(jpy.id)

        assertEquals("", m.view().form.rateText)
        assertNull(m.view().rateError)
    }

    @Test
    fun aRateThatTheTypeSwitchClearedShowsNoMessageWhenTheRateFieldComesBack() {
        val usd = f.usd("美元")
        val m = f.expenseForm(usd)
        m.setRate("32.15")

        m.setType(TransactionType.INCOME)
        m.selectAccount(usd.id)

        assertNull(m.view().rateError)
    }

    @Test
    fun aRateThatTheUserEmptiedAndTheFetchFilledShowsNoMessageAndNoStaleOne() {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("32.15")
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError)

        f.fetch(m)

        assertEquals("32.15", m.view().form.rateText)
        assertNull(m.view().rateError)
    }

    // ---- the transfer frame 未填 ----

    @Test
    fun aTransferWhoseThreeAmountFieldsWereEmptiedShowsAllThreeMessagesAsTheFrameDoes() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")
        assertEquals("100.00", m.view().form.amountInText)

        m.setAmount("")
        m.setRate("")
        m.setAmountIn("")

        val view = m.view()
        assertEquals("請輸入金額。", view.amountError)
        assertEquals("請輸入匯率。", view.rateError)
        assertEquals("請輸入轉入金額。", view.amountInError)
        assertNull(view.toAccountError)
    }

    @Test
    fun anAmountInThatNobodyTypedInShowsNoMessageEvenWhenTheFormCalculatedAndThenClearedIt() {
        val twd = f.twd("活存")
        val usd = f.usd("美元")
        val other = f.jpy("日圓")
        val m = f.transferForm(twd, usd)
        m.setAmount("3215")
        m.setRate("32.15")
        assertEquals("100.00", m.view().form.amountInText)

        // Another foreign target clears the rate and the amount in; the user typed in neither of them after that.
        m.selectToAccount(other.id)

        assertEquals("", m.view().form.amountInText)
        assertNull(m.view().amountInError)
        assertNull(m.view().rateError)
    }

    @Test
    fun anAmountInThatTheUserTypedAndTheFormClearedShowsNoMessage() {
        val usd = f.usd("美元")
        val other = f.jpy("日圓")
        val m = f.transferForm(f.twd("活存"), usd)
        m.setAmountIn("99.5")

        m.selectToAccount(other.id)

        assertEquals("", m.view().form.amountInText)
        assertNull(m.view().amountInError)
    }

    @Test
    fun anAmountInThatIsEmptyAfterTheUserTypedInItShowsTheMessageAndAnAmountInOfTheFormDoesNot() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        assertNull(m.view().amountInError)

        m.setAmountIn("99.5")
        m.setAmountIn("")

        assertEquals("請輸入轉入金額。", m.view().amountInError)
    }

    // ---- the redraw ----

    @Test
    fun everyEditGivesAViewThatDiffersFromTheOneBeforeAndAnUnchangedModelGivesAnEqualOne() {
        val m = f.expenseForm(f.usd("美元"))
        assertEquals(m.view(), m.view())

        val edits = listOf<() -> Unit>(
            { m.setAmount("30") },
            { m.setRate("32.15") },
            { m.setNote("午餐") },
            { m.setDate(CalendarDate(2026, 11, 20)) },
            { m.setRate("") },
        )
        edits.forEach { edit ->
            val before = m.view()
            edit()
            assertNotEquals(before, m.view())
        }
    }

    @Test
    fun aFetchChangesTheViewAtItsStartAndAtItsEnd() = runTest {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30")
        val idle = m.view()

        val request = m.beginFetchRate()!!
        val fetching = m.view()
        m.finishFetchRate(request, m.performFetchRate(request))
        val done = m.view()

        assertNotEquals(idle, fetching)
        assertNotEquals(fetching, done)
        assertEquals(true, fetching.fetchingRate)
        assertEquals("NT$ 965", done.twdValueText)
    }
}
