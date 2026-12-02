package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

/** The month service of the app reads the stored cards and the stored payments (月度檢視-月份清單: 紀錄清單). */
class MonthlyWiringStorageTest {
    @Test
    fun theMonthServiceOfTheAppSeesTheStoredCardOfACardRecordAndTheStoredPayment() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver)) { CalendarDate(2026, 10, 28) }
        services.prepareOnFirstOpen()
        val account = services.accounts.create("活存甲", AccountType.CURRENT, 10_000)
        val dinner = services.categories.add(CategoryType.EXPENSE, "餐飲測試")
        val card = services.cards.create(CardDraft("信用卡丁", account.id))
        services.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 10, 5), 800, account.id, categoryId = dinner.id, cardId = card.id,
            ),
        )
        val payment = services.cardPayments.add(card.id, CardPaymentDraft(500, CalendarDate(2026, 10, 20), account.id, "月繳"))

        val data = services.monthly.monthData(YearMonth(2026, 10))

        assertEquals(listOf(payment.id), data.payments.map { it.payment.id })
        assertEquals("信用卡丁", data.payments.single().card.name)
        assertEquals("信用卡丁", data.records.single().card?.name)
        driver.close()
    }
}
