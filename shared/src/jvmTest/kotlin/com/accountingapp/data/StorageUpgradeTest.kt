package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionType
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A database that the stage-1 app created has schema version 1. The Android driver calls `Schema.migrate` when the
 * file is older than the code; these tests do the same call on the JVM driver. Every later change of the stored
 * data adds a `.sqm` file and a test of the same kind here.
 */
class StorageUpgradeTest {
    private val file = File.createTempFile("stage1", ".db").also { it.delete() }

    @AfterTest
    fun removeFile() {
        file.delete()
    }

    private fun openDriver(): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties())

    /** The three tables exactly as the stage-1 app created them, with data, and `user_version` 1. */
    private fun createStage1Database() {
        val driver = openDriver()
        listOf(
            """CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
                initial_balance INTEGER NOT NULL, maturity_date TEXT, interest_rate TEXT, archived INTEGER NOT NULL,
                currency TEXT NOT NULL)""",
            """CREATE TABLE category (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, name TEXT NOT NULL,
                enabled INTEGER NOT NULL, created_order INTEGER NOT NULL)""",
            """CREATE TABLE record (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL,
                amount INTEGER NOT NULL, account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT,
                note TEXT NOT NULL, created_order INTEGER NOT NULL)""",
            "INSERT INTO account VALUES ('account-1', '錢包', 'CASH', 500, NULL, NULL, 0, 'TWD')",
            "INSERT INTO account VALUES ('account-2', '定存', 'FIXED_DEPOSIT', 10000, '2027-03-15', '1.55', 1, 'TWD')",
            "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
            "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-10-30', 120, 'account-1', NULL, 'category-1', '午餐', 1)",
            "PRAGMA user_version = 1",
        ).forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    private fun upgrade(): AccountingDatabase {
        val driver = openDriver()
        AccountingDatabase.Schema.migrate(driver, 1, AccountingDatabase.Schema.version)
        return AccountingDatabase(driver)
    }

    @Test
    fun currentSchemaIsNewerThanStage1SoTheAndroidDriverUpgradesAnInstalledFile() {
        assertEquals(true, AccountingDatabase.Schema.version > 1L)
    }

    @Test
    fun stage1DatabaseKeepsItsAccountsCategoriesAndRecordsAfterTheUpgrade() {
        createStage1Database()

        val database = upgrade()
        val services = AccountingServices(database)

        val accounts = services.accounts.list(includeArchived = true)
        assertEquals(listOf("錢包", "定存"), accounts.map { it.name })
        assertEquals(listOf(500L, 10_000L), accounts.map { it.initialBalance })
        assertEquals(AccountType.FIXED_DEPOSIT, accounts[1].type)
        assertEquals(CalendarDate(2027, 3, 15), accounts[1].maturityDate)
        assertEquals("1.55", accounts[1].interestRate.toString())
        assertEquals(true, accounts[1].archived)
        assertEquals(listOf("餐飲"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        val record = SqlDelightTransactionRepository(database).getAll().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(120L, record.amount)
        assertEquals("午餐", record.note)
    }

    @Test
    fun accountsFromStage1HaveNoMinimumBalanceAndCanGetOne() {
        createStage1Database()
        val services = AccountingServices(upgrade())

        assertNull(services.accounts.get("account-1")!!.minimumBalance)
        services.accounts.update("account-1", "錢包", 500, minimumBalance = 1_000)

        assertEquals(1_000L, services.accounts.get("account-1")!!.minimumBalance)
        assertEquals(380L, services.balances.balanceOf("account-1"))
    }
}
