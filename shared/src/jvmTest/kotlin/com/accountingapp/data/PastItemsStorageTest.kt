package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The store of a record and the past items of a store, with the SQLDelight repositories of the app. */
class PastItemsStorageTest {
    private val services: AccountingServices = run {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        AccountingServices(AccountingDatabase(driver))
    }
    private val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
    private val checking = services.accounts.create("活存", AccountType.CURRENT, 100_000)
    private val usd = services.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )
    private val shop = services.stores.add(StoreDraft("全聯"))

    private fun spend(accountId: String, date: CalendarDate, vararg items: Pair<String, Long>, storeId: String? = shop.id) =
        services.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, items.sumOf { it.second }, accountId, categoryId = food.id,
                rate = ExchangeRate.parse("32").takeIf { accountId == usd.id },
                lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) }, storeId = storeId,
            ),
        )

    @Test
    fun theItemsOfTheStoredRecordsAreTheSourceOfThePastItems() {
        spend(checking.id, CalendarDate(2026, 11, 10), "牛奶" to 85, "coke" to 30, "雞蛋" to 60)
        spend(checking.id, CalendarDate(2026, 11, 15), "Coke" to 35)
        spend(checking.id, CalendarDate(2026, 11, 18), "牛奶" to 92)
        spend(usd.id, CalendarDate(2026, 11, 20), "牛奶" to 300)

        val list = services.transactions.pastItems(shop.id, Currency.TWD)

        assertEquals(listOf("牛奶", "Coke", "雞蛋"), list.map { it.name })
        assertEquals(listOf(92L, 35L, 60L), list.map { it.unitPrice })
        assertEquals(listOf(300L), services.transactions.pastItems(shop.id, Currency.USD).map { it.unitPrice })
    }

    @Test
    fun aLaterSaveOfARecordOnTheSameDayDecidesTheLatestPrice() {
        val earlier = spend(checking.id, CalendarDate(2026, 11, 18), "牛奶" to 90)
        spend(checking.id, CalendarDate(2026, 11, 18), "牛奶" to 92)
        assertEquals(92L, services.transactions.pastItems(shop.id, Currency.TWD).single().unitPrice)

        services.transactions.edit(
            earlier.id,
            TransactionDraft(
                TransactionType.EXPENSE, earlier.date, 91, checking.id, categoryId = food.id,
                lineItems = listOf(LineItem("牛奶", 91, 1, 0)), storeId = shop.id,
            ),
        )

        assertEquals(91L, services.transactions.pastItems(shop.id, Currency.TWD).single().unitPrice)
    }

    @Test
    fun theStoreOfARecordIsStoredKeptOnEditAndRefusedWhenDisabledOrForATransfer() {
        val saved = spend(checking.id, CalendarDate(2026, 11, 18), "牛奶" to 90)
        assertEquals(shop.id, services.transactions.get(saved.id)!!.storeId)
        services.stores.disable(shop.id)

        val draft = TransactionDraft(
            TransactionType.EXPENSE, saved.date, 90, checking.id, categoryId = food.id,
            lineItems = listOf(LineItem("牛奶", 90, 1, 0)), storeId = shop.id, note = "改",
        )
        services.transactions.edit(saved.id, draft)
        assertEquals(shop.id, services.transactions.get(saved.id)!!.storeId)
        assertEquals(
            DomainError.RecordStoreDisabled,
            assertFailsWith<DomainException> { services.transactions.add(draft) }.error,
        )
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        assertEquals(
            DomainError.StoreNotAllowed,
            assertFailsWith<DomainException> {
                services.transactions.add(
                    TransactionDraft(TransactionType.TRANSFER, saved.date, 1, checking.id, toAccountId = cash.id, storeId = shop.id),
                )
            }.error,
        )
        assertTrue(services.transactions.pastItems(shop.id, Currency.TWD).isNotEmpty())
    }
}
