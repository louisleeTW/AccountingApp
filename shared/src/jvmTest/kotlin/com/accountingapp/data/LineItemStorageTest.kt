package com.accountingapp.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The line items and the receipt discount of a record are stored: they survive a restart and an upgrade, and go with the record. */
class LineItemStorageTest {
    private val databaseFile = TempDatabaseFile("line-item")
    private val day = CalendarDate(2026, 11, 21)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun inMemoryServices(): AccountingServices {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return AccountingServices(AccountingDatabase(driver))
    }

    private fun rowCount(driver: SqlDriver, table: String): Long =
        driver.executeQuery(
            null, "SELECT COUNT(*) FROM $table",
            { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
            0,
        ).value

    @Test
    fun theCurrentSchemaIsNewerThanTheSchemaOfTheStoreSubtaskSoTheAndroidDriverUpgradesTheFile() {
        assertTrue(AccountingDatabase.Schema.version > 7)
    }

    @Test
    fun theItemsAndTheReceiptDiscountOfARecordSurviveARestartInTheOrderOfAdding() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
        )
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val items = listOf(
            LineItem("拿鐵 ☕ 大杯", 1_250, 2, 100),
            LineItem("可頌", 800, 1, 0),
            LineItem("Z 最後", 1, 999, 998),
            LineItem("A 最先加入的名稱排在後面", 90_000_000_000, 1, 0),
        )
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, requireNotNull(LineItems.amountOf(items, 1_000)), usd.id, categoryId = food.id,
                rate = ExchangeRate.parse("32.15"), lineItems = items, receiptDiscount = 1_000,
            ),
        )
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val read = restarted.transactions.get(saved.id)!!
        assertEquals(items, read.lineItems)
        assertEquals(1_000L, read.receiptDiscount)
        assertEquals(saved, read)
    }

    @Test
    fun aRecordWithoutItemsReadsBackWithNoItemsAndAReceiptDiscountOfZero() {
        val services = inMemoryServices()
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")

        val saved = services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, cash.id, categoryId = food.id))

        assertEquals(emptyList(), services.transactions.get(saved.id)!!.lineItems)
        assertEquals(0L, services.transactions.get(saved.id)!!.receiptDiscount)
    }

    @Test
    fun getAllWithItemsGivesEveryRecordItsOwnItemsInTheOrderOfAdding() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val repository = SqlDelightTransactionRepository(AccountingDatabase(driver))
        fun record(id: String, vararg names: String) = Transaction(
            id = id, type = TransactionType.EXPENSE, date = day, amount = 10, accountId = "a", categoryId = "c", createdOrder = 1,
            lineItems = names.map { LineItem(it, 10, 1, 0) }, receiptDiscount = if (names.isEmpty()) 0 else 3,
        )
        repository.save(record("r-b", "丙", "甲", "乙"))
        repository.save(record("r-a"))
        repository.save(record("r-c", "單一"))

        val all = repository.getAllWithItems()

        assertEquals(listOf("r-b", "r-a", "r-c"), all.map { it.id })
        assertEquals(listOf(listOf("丙", "甲", "乙"), emptyList(), listOf("單一")), all.map { r -> r.lineItems.map { it.name } })
        assertEquals(listOf(3L, 0L, 3L), all.map { it.receiptDiscount })
    }

    @Test
    fun savingARecordAgainReplacesItsItemsAndLeavesTheItemsOfOtherRecordsAlone() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val repository = SqlDelightTransactionRepository(AccountingDatabase(driver))
        fun record(id: String, vararg items: LineItem, receiptDiscount: Long = 0) = Transaction(
            id = id, type = TransactionType.EXPENSE, date = day, amount = 100, accountId = "a", categoryId = "c", createdOrder = 1,
            lineItems = items.toList(), receiptDiscount = receiptDiscount,
        )
        repository.save(record("r-1", LineItem("甲", 10, 1, 0), LineItem("乙", 20, 1, 0), LineItem("丙", 30, 1, 0), receiptDiscount = 4))
        repository.save(record("r-2", LineItem("其他", 50, 2, 0)))

        repository.save(record("r-1", LineItem("丁", 1, 5, 2), receiptDiscount = 9))

        assertEquals(listOf(LineItem("丁", 1, 5, 2)), repository.get("r-1")!!.lineItems)
        assertEquals(9L, repository.get("r-1")!!.receiptDiscount)
        assertEquals(listOf(LineItem("其他", 50, 2, 0)), repository.get("r-2")!!.lineItems)
        assertEquals(2L, rowCount(driver, "line_item"))
    }

    @Test
    fun anEditThatRemovesEveryItemLeavesNoRowAndTheReceiptDiscountBecomesZero() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 90, cash.id, categoryId = food.id,
                lineItems = listOf(LineItem("甲", 100, 1, 0)), receiptDiscount = 10,
            ),
        )
        first.transactions.edit(saved.id, TransactionDraft(TransactionType.EXPENSE, day, 90, cash.id, categoryId = food.id))
        assertEquals(0L, rowCount(firstDriver, "line_item"))
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        assertEquals(emptyList(), restarted.transactions.get(saved.id)!!.lineItems)
        assertEquals(0L, restarted.transactions.get(saved.id)!!.receiptDiscount)
        assertEquals(90L, restarted.transactions.get(saved.id)!!.amount)
    }

    @Test
    fun deletingARecordDeletesItsItemsAndOnlyItsItems() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        fun add(name: String) = services.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 100, cash.id, categoryId = food.id, lineItems = listOf(LineItem(name, 100, 1, 0)),
            ),
        )
        val gone = add("刪除的")
        val kept = add("保留的")
        assertEquals(2L, rowCount(driver, "line_item"))

        services.transactions.delete(gone.id)

        assertEquals(1L, rowCount(driver, "line_item"))
        assertNull(services.transactions.get(gone.id))
        assertEquals(listOf("保留的"), services.transactions.get(kept.id)!!.lineItems.map { it.name })
        driver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))
        assertEquals(listOf("保留的"), restarted.transactions.get(kept.id)!!.lineItems.map { it.name })
        assertNull(restarted.transactions.get(gone.id))
    }

    @Test
    fun deletingARecordLeavesNoItemRowBehind() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val repository = SqlDelightTransactionRepository(AccountingDatabase(driver))
        repository.save(
            Transaction(
                id = "r-1", type = TransactionType.EXPENSE, date = day, amount = 10, accountId = "a", categoryId = "c",
                createdOrder = 1, lineItems = listOf(LineItem("舊", 10, 1, 0), LineItem("舊二", 20, 1, 0)),
            ),
        )
        assertEquals(2L, rowCount(driver, "line_item"))

        repository.delete("r-1")

        assertNull(repository.get("r-1"))
        assertEquals(0L, rowCount(driver, "line_item"))
    }

    @Test
    fun aStage2DatabaseKeepsEveryRowAfterTheUpgradeAndItsRecordsHaveNoItems() {
        databaseFile.createStage2Database()

        val database = databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database)

        val records = SqlDelightTransactionRepository(database).getAllWithItems()
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4"), records.map { it.id })
        assertEquals(listOf(120L, 60L, 3_000L, 400L), records.map { it.amount })
        assertEquals(listOf("午餐", "房租", "薪水", "轉入活存"), records.map { it.note })
        assertEquals(listOf(emptyList(), emptyList(), emptyList(), emptyList()), records.map { it.lineItems })
        assertEquals(listOf(0L, 0L, 0L, 0L), records.map { it.receiptDiscount })
        assertEquals(setOf("錢包", "定存", "活存"), services.accounts.list(includeArchived = true).map { it.name }.toSet())
        assertEquals(2, services.recurring.list().size)
        assertEquals(-80L, services.balances.balanceOf("account-1"))
        assertEquals(5_320L, services.balances.totalAssets())
    }

    @Test
    fun aDatabaseOfSchemaVersionSevenKeepsEveryRowAfterTheUpgrade() {
        databaseFile.createStage2Database()
        val versionSevenDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.migrate(versionSevenDriver, STAGE2_SCHEMA_VERSION.toLong(), 7)
        versionSevenDriver.execute(null, "PRAGMA user_version = 7", 0)
        versionSevenDriver.execute(
            null,
            "INSERT INTO record VALUES ('record-5', 'EXPENSE', '2026-11-20', 75, 'account-1', NULL, 'category-1', '晚餐', 5, 0, NULL, NULL, 1764000000000, 'store-1')",
            0,
        )
        versionSevenDriver.execute(null, "INSERT INTO store VALUES ('store-1', '全聯', 25.0, 121.5, '備註', 1)", 0)
        versionSevenDriver.close()

        val database = databaseFile.upgradeFrom(7)
        val services = AccountingServices(database)

        val records = SqlDelightTransactionRepository(database).getAllWithItems()
        assertEquals(5, records.size)
        assertEquals("store-1", records.last().storeId)
        assertEquals(1_764_000_000_000L, records.last().savedAt)
        assertEquals(listOf(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()), records.map { it.lineItems })
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), records.map { it.receiptDiscount })
        assertEquals("全聯", services.stores.get("store-1")!!.name)
        assertEquals(-155L, services.balances.balanceOf("account-1"))
    }

    @Test
    fun anUpgradedStage2DatabaseCanSaveARecordWithItemsAndKeepsThemAfterARestart() {
        databaseFile.createStage2Database()
        val first = AccountingServices(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong()))
        val items = listOf(LineItem("便當", 90, 2, 10), LineItem("茶", 25, 1, 0))
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 180, "account-3", categoryId = "category-1", lineItems = items, receiptDiscount = 15,
            ),
        )

        val restartedDatabase = AccountingDatabase(databaseFile.openDriver())
        val restarted = AccountingServices(restartedDatabase)

        assertEquals(saved, restarted.transactions.get(saved.id))
        assertEquals(items, restarted.transactions.get(saved.id)!!.lineItems)
        assertEquals(15L, restarted.transactions.get(saved.id)!!.receiptDiscount)
        assertEquals(5, SqlDelightTransactionRepository(restartedDatabase).getAll().size)
        assertEquals(5_400L - 180L, restarted.balances.balanceOf("account-3"))
    }

    @Test
    fun itemNamesWithAQuoteASqlWordMarkupAndChineseTextAreStoredAndReadBackAsTypedAndHarmNoOtherRow() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        val firstItems = listOf(LineItem("Safe", 100, 1, 0))
        val first = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 100, cash.id, categoryId = food.id, lineItems = firstItems),
        )
        val names = listOf("x'); DROP TABLE line_item;--", "<b>牛奶</b>", "牛奶 coke")
        val secondItems = names.map { LineItem(it, 10, 1, 0) }

        val second = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 30, cash.id, categoryId = food.id, lineItems = secondItems),
        )

        assertEquals(names, services.transactions.get(second.id)!!.lineItems.map { it.name })
        assertEquals(firstItems, services.transactions.get(first.id)!!.lineItems)
        assertEquals(4L, rowCount(driver, "line_item"))
        val third = services.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 7, cash.id, categoryId = food.id, lineItems = listOf(LineItem("之後", 7, 1, 0)),
            ),
        )
        assertEquals(listOf("之後"), services.transactions.get(third.id)!!.lineItems.map { it.name })
        assertEquals(5L, rowCount(driver, "line_item"))
    }

    @Test
    fun aRecordOf100ItemsOfUnitPrice1000IsReadBackInTheOrderItem001ToItem100WithItsReceiptDiscountAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val items = List(100) { LineItem("Item ${(it + 1).toString().padStart(3, '0')}", 1_000, 3, 100) }
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, requireNotNull(LineItems.amountOf(items, 1_000)), cash.id, categoryId = food.id,
                lineItems = items, receiptDiscount = 1_000,
            ),
        )
        assertEquals(289_000L, saved.amount)
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val read = restarted.transactions.get(saved.id)!!
        assertEquals(100, read.lineItems.size)
        assertEquals(items.map { it.name }, read.lineItems.map { it.name })
        assertEquals(List(100) { 2_900L }, read.lineItems.map { it.subtotal })
        assertEquals(1_000L, read.receiptDiscount)
        assertEquals(289_000L, read.amount)
    }
}
