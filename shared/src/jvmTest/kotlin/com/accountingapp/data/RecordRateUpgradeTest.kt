package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rate, the amount in and the save time of a record are stored; an installed stage-2 or stage-3 file keeps its records. */
class RecordRateUpgradeTest {
    private val databaseFile = TempDatabaseFile("record-rate")

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    /** The file as the build of the first stage-3 subtask left it: the stage-2 tables, the account rate column, version 5. */
    private fun createAccountRateDatabase() {
        val driver = databaseFile.openDriver()
        val statements = stage2CreateStatements + listOf(
            "ALTER TABLE account ADD COLUMN initial_rate INTEGER",
            "INSERT INTO account VALUES ('account-1', '活存', 'CURRENT', 10000, NULL, NULL, 0, 'TWD', NULL, NULL)",
            "INSERT INTO account VALUES ('account-2', '美元', 'CURRENT', 5000, NULL, NULL, 0, 'USD', 1000, 31000000)",
            "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
            "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-11-01', 250, 'account-1', NULL, 'category-1', '午餐', 1, 0)",
            "INSERT INTO record VALUES ('record-2', 'TRANSFER', '2026-11-02', 400, 'account-1', 'account-2', NULL, '', 2, 0)",
            "PRAGMA user_version = 5",
        )
        statements.forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    @Test
    fun theCurrentSchemaIsNewerThanTheAccountRateSchemaSoTheAndroidDriverUpgradesTheFile() {
        assertTrue(AccountingDatabase.Schema.version > 5)
    }

    @Test
    fun stage2RecordsKeepEveryValueAndGetNoRateNoAmountInAndSaveTimeZero() {
        databaseFile.createStage2Database()

        val database = databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong())
        val records = SqlDelightTransactionRepository(database).getAll()

        assertEquals(listOf("record-1", "record-2", "record-3", "record-4"), records.map { it.id })
        assertEquals(listOf(120L, 60L, 3_000L, 400L), records.map { it.amount })
        assertEquals(listOf("午餐", "房租", "薪水", "轉入活存"), records.map { it.note })
        assertEquals(listOf(true, true, true, true), records.map { it.rate == null && it.amountIn == null })
        assertEquals(listOf(0L, 0L, 0L, 0L), records.map { it.savedAt })
        assertEquals(listOf(false, true, false, false), records.map { it.recurring })
        assertEquals("account-3", records.last().toAccountId)
    }

    @Test
    fun stage2BalancesAndTotalAssetsAreTheSameAfterTheUpgrade() {
        databaseFile.createStage2Database()

        val services = AccountingServices(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong()))

        assertEquals(-80L, services.balances.balanceOf("account-1"))
        assertEquals(5_400L, services.balances.balanceOf("account-3"))
        assertEquals(5_320L, services.balances.totalAssets())
    }

    @Test
    fun aFileWithTheAccountRateColumnKeepsItsRecordsAndItsForeignAccountAfterTheUpgrade() {
        createAccountRateDatabase()

        val database = databaseFile.upgradeFrom(5)
        val services = AccountingServices(database)

        val records = SqlDelightTransactionRepository(database).getAll().associateBy { it.id }
        assertEquals(250L, records.getValue("record-1").amount)
        assertEquals(400L, records.getValue("record-2").amount)
        assertNull(records.getValue("record-2").rate)
        assertNull(records.getValue("record-2").amountIn)
        assertEquals(Currency.USD, services.accounts.get("account-2")!!.currency)
        assertEquals(ExchangeRate.parse("31"), services.balances.latestRateOf("account-2"))
    }

    @Test
    fun aRecordWithARateAnAmountInAndASaveTimeIsStillThereAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val bank = first.accounts.create("活存", AccountType.CURRENT, 10_000)
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val spend = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 3_000, usd.id, categoryId = food.id,
                rate = ExchangeRate.parse("32.15"),
            ),
        )
        val moved = first.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, CalendarDate(2026, 11, 11), 3_215, bank.id, toAccountId = usd.id,
                rate = ExchangeRate.parse("32.311558"), amountIn = 9_950,
            ),
        )
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val readSpend = restarted.transactions.get(spend.id)!!
        assertEquals(spend, readSpend)
        assertEquals(32_150_000L, readSpend.rate!!.micros)
        assertTrue(readSpend.savedAt > 0L)
        val readMoved = restarted.transactions.get(moved.id)!!
        assertEquals(moved, readMoved)
        assertEquals(32_311_558L, readMoved.rate!!.micros)
        assertEquals(9_950L, readMoved.amountIn)
        assertTrue(readMoved.savedAt > readSpend.savedAt)
        assertEquals(6_785L, restarted.balances.balanceOf(bank.id))
        assertEquals(6_950L, restarted.balances.balanceOf(usd.id))
        assertEquals(ExchangeRate.parse("32.311558"), restarted.balances.latestRateOf(usd.id))
    }

    @Test
    fun anUpgradedStage2FileCanSaveAForeignRecordAndKeepsItAfterARestart() {
        databaseFile.createStage2Database()
        val first = AccountingServices(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong()))
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, CalendarDate(2026, 11, 20), 500, usd.id, categoryId = "category-2",
                rate = ExchangeRate.parse("30.5"),
            ),
        )

        val restartedDatabase = AccountingDatabase(databaseFile.openDriver())
        val restarted = AccountingServices(restartedDatabase)

        assertEquals(saved, restarted.transactions.get(saved.id))
        assertEquals(5, SqlDelightTransactionRepository(restartedDatabase).getAll().size)
        assertEquals(10_500L, restarted.balances.balanceOf(usd.id))
    }

    @Test
    fun theLargestAmountAndRateThatFitAreStoredExactlyAndReadBackAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("1"),
        )
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val saved = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 99_999_999_999, usd.id, categoryId = food.id,
                rate = ExchangeRate.parse("9999.999999"),
            ),
        )
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val read: Transaction = restarted.transactions.get(saved.id)!!
        assertEquals(99_999_999_999L, read.amount)
        assertEquals(9_999_999_999L, read.rate!!.micros)
        // USD 999,999,999.99 x 9,999.999999 = 9,999,999,998,900.00000001
        assertEquals(9_999_999_998_900L, restarted.balances.twdValueOf(read))
    }
}
