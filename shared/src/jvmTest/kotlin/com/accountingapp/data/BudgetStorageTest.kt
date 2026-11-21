package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetRepositoryContract
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SqlDelightBudgetRepositoryTest : BudgetRepositoryContract() {
    override fun newRepository(): SqlDelightBudgetRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightBudgetRepository(AccountingDatabase(driver))
    }
}

/** Budgets are stored in the database file: they survive a restart and the upgrade of an installed database. */
class BudgetStorageTest {
    private val file = File.createTempFile("budget", ".db").also { it.delete() }

    @AfterTest
    fun removeFile() {
        file.delete()
    }

    private fun openDriver(): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties())

    @Test
    fun budgetsAndTheirEffectiveAmountsSurviveClosingAndReopeningTheDatabaseFile() {
        val firstDriver = openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        first.budgets.setAmount(BudgetTarget.account(cash.id), YearMonth(2026, 9), 5_000)
        first.budgets.setUnlimited(BudgetTarget.account(cash.id), YearMonth(2027, 1))
        first.budgets.setAmount(BudgetTarget.category(food.id), YearMonth(2026, 11), 8_000)
        firstDriver.close()

        val secondDriver = openDriver()
        val second = AccountingServices(AccountingDatabase(secondDriver))

        assertEquals(5_000L, second.budgets.effectiveBudget(BudgetTarget.account(cash.id), YearMonth(2026, 10)))
        assertNull(second.budgets.effectiveBudget(BudgetTarget.account(cash.id), YearMonth(2027, 2)))
        assertEquals(8_000L, second.budgets.effectiveBudget(BudgetTarget.category(food.id), YearMonth(2026, 12)))
        assertEquals(
            mapOf(YearMonth(2026, 9) to BudgetSetting.Amount(5_000), YearMonth(2027, 1) to BudgetSetting.Unlimited),
            SqlDelightBudgetRepository(AccountingDatabase(secondDriver)).settingsOf(BudgetTarget.account(cash.id)),
        )
        secondDriver.close()
    }

    @Test
    fun budgetRowsAreBuiltFromStoredRecordsAndSettings() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 3), 1_200, cash.id, categoryId = food.id),
        )
        services.budgets.setAmount(BudgetTarget.account(cash.id), YearMonth(2026, 11), 1_000)

        val row = services.budgets.accountRows(YearMonth(2026, 11)).single()

        assertEquals(1_200L, row.used)
        assertEquals(-200L, row.remaining)
        driver.close()
    }

    private fun createDatabaseOfSchemaVersion(version: Int) {
        val driver = openDriver()
        val statements = mutableListOf(
            """CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
                initial_balance INTEGER NOT NULL, maturity_date TEXT, interest_rate TEXT, archived INTEGER NOT NULL,
                currency TEXT NOT NULL)""",
            """CREATE TABLE category (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, name TEXT NOT NULL,
                enabled INTEGER NOT NULL, created_order INTEGER NOT NULL)""",
            """CREATE TABLE record (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL,
                amount INTEGER NOT NULL, account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT,
                note TEXT NOT NULL, created_order INTEGER NOT NULL)""",
        )
        if (version >= 2) statements += "ALTER TABLE account ADD COLUMN minimum_balance INTEGER"
        statements += listOf(
            "INSERT INTO account (id, name, type, initial_balance, archived, currency) VALUES ('account-1', '錢包', 'CASH', 500, 0, 'TWD')",
            "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
            "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-10-30', 120, 'account-1', NULL, 'category-1', '午餐', 1)",
            "PRAGMA user_version = $version",
        )
        statements.forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    private fun upgradeFrom(version: Long): AccountingDatabase {
        val driver = openDriver()
        AccountingDatabase.Schema.migrate(driver, version, AccountingDatabase.Schema.version)
        return AccountingDatabase(driver)
    }

    @Test
    fun stage1DatabaseUpgradesToHaveBudgetsAndKeepsItsData() {
        createDatabaseOfSchemaVersion(1)

        val services = AccountingServices(upgradeFrom(1))
        services.budgets.setAmount(BudgetTarget.account("account-1"), YearMonth(2026, 10), 400)

        assertEquals(listOf("錢包"), services.accounts.list().map { it.name })
        val row = services.budgets.accountRows(YearMonth(2026, 10)).single()
        assertEquals(400L, row.budget)
        assertEquals(120L, row.used)
    }

    @Test
    fun databaseWithMinimumBalanceButWithoutBudgetsUpgradesAndKeepsItsData() {
        createDatabaseOfSchemaVersion(2)

        val services = AccountingServices(upgradeFrom(2))
        services.accounts.update("account-1", "錢包", 500, minimumBalance = 100)
        services.budgets.setUnlimited(BudgetTarget.category("category-1"), YearMonth(2026, 10))

        assertEquals(100L, services.accounts.get("account-1")!!.minimumBalance)
        assertEquals(1, services.budgets.categoryRows(YearMonth(2026, 10)).size)
        assertEquals(380L, services.balances.balanceOf("account-1"))
    }

    @Test
    fun currentSchemaIsNewerThanTheMinimumBalanceSchema() {
        assertEquals(true, AccountingDatabase.Schema.version > 2L)
    }
}
