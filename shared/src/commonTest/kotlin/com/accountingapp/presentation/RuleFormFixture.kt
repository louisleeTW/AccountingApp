package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.test.runTest
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The services of the rule form on in-memory storage, three foreign accounts, and a fake rate source. */
internal class RuleFormFixture {
    val fx = RecurringFixture()
    val usd: Account = fx.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
    )
    val usdSavings: Account = fx.accounts.create(
        "美元儲蓄", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
    )
    val jpy: Account = fx.accounts.create(
        "日圓", AccountType.CURRENT, 500_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.215"),
    )
    val start = CalendarDate(2027, 3, 1)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(rate("32.15")) }
    val fetchCalls = mutableListOf<Triple<Currency, CalendarDate, CalendarDate>>()

    fun rate(text: String) = ExchangeRate.parse(text)

    fun model(editId: String? = null) = RecurringFormModel(
        fx.recurring, fx.accounts, fx.categories, today = { fx.today }, editId = editId,
        fetchRate = { currency, date, asOf ->
            fetchCalls += Triple(currency, date, asOf)
            fetchAnswer()
        },
    )

    /** Enters the form and applies both reads, as the screen does. */
    fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** An open add form of an expense on [account] with the other required fields filled; the amount is [amount]. */
    fun expenseOn(account: Account, amount: String = "30"): RecurringFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(fx.food.id)
        m.setAmount(amount)
        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.selectStartDate(start)
        return m
    }

    /** An open add form of a transfer with both accounts chosen and the other required fields filled. */
    fun transferForm(from: Account, to: Account, amount: String = "3200"): RecurringFormModel {
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(from.id)
        m.selectToAccount(to.id)
        m.setAmount(amount)
        m.selectPeriod(RecurringPeriod.WEEKLY)
        m.selectStartDate(start)
        return m
    }

    /** One tap on 取得匯率 from the start to the result. */
    fun fetch(m: RecurringFormModel) = runTest {
        val request = assertNotNull(m.beginFetchRate())
        m.finishFetchRate(request, m.performFetchRate(request))
    }

    fun save(m: RecurringFormModel): RecurringSaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }

    fun storedRule(): RecurringRule = fx.recurring.list().single()
}
