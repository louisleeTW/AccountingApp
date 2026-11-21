package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringRuleRepositoryContract
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun day(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)

class SqlDelightRecurringRuleRepositoryTest : RecurringRuleRepositoryContract() {
    override fun newRepository(): Pair<RecurringRuleRepository, TransactionRepository> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val database = AccountingDatabase(driver)
        return SqlDelightRecurringRuleRepository(database) to SqlDelightTransactionRepository(database)
    }
}

/** Rules, their processed due dates and the recurring mark are stored: they survive a restart and an upgrade. */
class RecurringStorageTest {
    private val databaseFile = TempDatabaseFile("recurring")

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun openDriver(): SqlDriver = databaseFile.openDriver()

    private fun storedRecords(driver: SqlDriver) = SqlDelightTransactionRepository(AccountingDatabase(driver)).getAll()

    private fun expense(accountId: String, categoryId: String, start: CalendarDate, period: RecurringPeriod = RecurringPeriod.DAILY) =
        RecurringRuleDraft(TransactionType.EXPENSE, 120, accountId, null, categoryId, period, start, "午餐")

    @Test
    fun rulesProcessedDueDatesAndRecurringMarkSurviveClosingAndReopeningTheDatabaseFile() {
        val firstDriver = openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { day(2027, 3, 1) })
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val rule = first.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), day(2027, 3, 1)).rule
        first.recurring.catchUp(day(2027, 3, 3))
        val dayTwo = storedRecords(firstDriver).single { it.date == day(2027, 3, 2) }
        first.transactions.delete(dayTwo.id)
        first.recurring.pause(rule.id)
        firstDriver.close()

        val secondDriver = openDriver()
        val second = AccountingServices(AccountingDatabase(secondDriver), today = { day(2027, 3, 8) })

        val stored = second.recurring.get(rule.id)!!
        assertEquals(RecurringState.PAUSED, stored.state)
        assertEquals(day(2027, 3, 3), stored.lastProcessedDue)
        assertTrue(stored.generated)
        assertEquals(120L, stored.amount)
        assertEquals("午餐", stored.note)
        val records = storedRecords(secondDriver)
        assertEquals(listOf(day(2027, 3, 1), day(2027, 3, 3)), records.map { it.date })
        assertTrue(records.all { it.recurring })
        assertNull(second.transactions.get(dayTwo.id))
        second.recurring.resume(rule.id, day(2027, 3, 8))
        assertEquals(CatchUpResult.Done(1), second.recurring.catchUp(day(2027, 3, 8)))
        assertNull(second.transactions.get(dayTwo.id))
        secondDriver.close()
    }

    @Test
    fun deletedRuleStaysDeletedAfterARestartAndItsRecordsKeepTheMark() {
        val firstDriver = openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val rule = first.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), day(2027, 3, 1)).rule
        first.recurring.catchUp(day(2027, 3, 2))
        first.recurring.delete(rule.id)
        firstDriver.close()

        val secondDriver = openDriver()
        val second = AccountingServices(AccountingDatabase(secondDriver))

        assertTrue(second.recurring.list().isEmpty())
        assertEquals(CatchUpResult.Done(0), second.recurring.catchUp(day(2027, 3, 9)))
        assertEquals(2, storedRecords(secondDriver).count { it.recurring })
        secondDriver.close()
    }

    @Test
    fun failedWriteInTheMiddleOfARunSavesNoRecordAndTheNextRunGeneratesThem() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        val rule = services.recurring.create(
            expense(cash.id, food.id, day(2027, 3, 1)).copy(amount = 777), day(2027, 2, 20),
        ).rule
        driver.execute(null, "CREATE TRIGGER fail_record BEFORE INSERT ON record WHEN NEW.date = '2027-03-03' BEGIN SELECT RAISE(ABORT, 'disk full'); END", 0)
        val records = SqlDelightTransactionRepository(AccountingDatabase(driver))

        assertEquals(CatchUpResult.Failed, services.recurring.catchUp(day(2027, 3, 4)))

        assertEquals(0, records.getAll().size)
        assertNull(services.recurring.get(rule.id)!!.lastProcessedDue)
        assertFalse(services.recurring.get(rule.id)!!.generated)
        driver.execute(null, "DROP TRIGGER fail_record", 0)
        assertEquals(CatchUpResult.Done(4), services.recurring.catchUp(day(2027, 3, 4)))
        assertEquals(4, records.getAll().size)
        driver.close()
    }

    @Test
    fun failedWriteOfTheImmediateRecordDoesNotCreateTheRule() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        driver.execute(null, "CREATE TRIGGER fail_record BEFORE INSERT ON record BEGIN SELECT RAISE(ABORT, 'disk full'); END", 0)

        assertFailsWith<Exception> {
            services.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), day(2027, 3, 1))
        }

        assertTrue(services.recurring.list().isEmpty())
        driver.close()
    }

    @Test
    fun restoringAnArchivedAccountThroughTheServicesSkipsTheDatesOfTheArchivedPeriod() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        var today = day(2027, 3, 1)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        services.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), today)
        services.accounts.archive(cash.id)
        today = day(2027, 3, 5)

        services.accounts.unarchive(cash.id)
        services.recurring.catchUp(day(2027, 3, 6))

        val dates = storedRecords(driver).map { it.date }
        assertEquals(listOf(day(2027, 3, 1), day(2027, 3, 5), day(2027, 3, 6)), dates)
        driver.close()
    }

    @Test
    fun enablingADisabledCategoryThroughTheServicesSkipsTheDatesOfTheDisabledPeriod() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        var today = day(2027, 3, 1)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        services.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), today)
        services.categories.disable(food.id)
        today = day(2027, 3, 4)

        services.categories.enable(food.id)
        services.recurring.catchUp(day(2027, 3, 4))

        val dates = storedRecords(driver).map { it.date }
        assertEquals(listOf(day(2027, 3, 1), day(2027, 3, 4)), dates)
        driver.close()
    }

    @Test
    fun twoCatchUpRequestsAtTheSameTimeGiveOneRun() {
        val driver = openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        services.recurring.create(expense(cash.id, food.id, day(2027, 3, 1)), day(2027, 2, 20))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)

        val results = (1..2).map {
            pool.submit<CatchUpResult> {
                start.await()
                services.recurring.catchUp(day(2028, 3, 1))
            }
        }
        start.countDown()
        val outcomes = results.map { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()

        val generated = outcomes.filterIsInstance<CatchUpResult.Done>().sumOf { it.generated }
        assertEquals(367, storedRecords(driver).size)
        assertEquals(367, generated)
        assertTrue(outcomes.all { it is CatchUpResult.Done || it == CatchUpResult.AlreadyRunning })
        driver.close()
    }

    private fun createDatabaseOfSchemaVersion(version: Int) {
        val driver = openDriver()
        val statements = stage1CreateStatements.toMutableList()
        if (version >= 2) statements += "ALTER TABLE account ADD COLUMN minimum_balance INTEGER"
        if (version >= 3) {
            statements += "CREATE TABLE budget (kind TEXT NOT NULL, target_id TEXT NOT NULL, month TEXT NOT NULL, amount INTEGER, PRIMARY KEY (kind, target_id, month))"
        }
        statements += listOf(
            "INSERT INTO account (id, name, type, initial_balance, archived, currency) VALUES ('account-1', '錢包', 'CASH', 500, 0, 'TWD')",
            "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
            "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-10-30', 120, 'account-1', NULL, 'category-1', '午餐', 1)",
            "PRAGMA user_version = $version",
        )
        statements.forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    private fun assertUpgradeKeepsDataAndAllowsRules(version: Long) {
        createDatabaseOfSchemaVersion(version.toInt())

        val database = databaseFile.upgradeFrom(version)
        val services = AccountingServices(database)
        val oldRecord = services.transactions.get("record-1")!!

        assertFalse(oldRecord.recurring)
        assertEquals(listOf("錢包"), services.accounts.list().map { it.name })
        assertEquals(380L, services.balances.balanceOf("account-1"))
        val result = services.recurring.create(expense("account-1", "category-1", day(2027, 3, 1)), day(2027, 3, 1))
        assertEquals(1, result.generated)
        assertEquals(CatchUpResult.Done(1), services.recurring.catchUp(day(2027, 3, 2)))
        assertEquals(listOf(false, true, true), SqlDelightTransactionRepository(database).getAll().map { it.recurring })
    }

    @Test
    fun stage1DatabaseUpgradesToHaveRulesAndKeepsItsData() = assertUpgradeKeepsDataAndAllowsRules(1)

    @Test
    fun minimumBalanceDatabaseUpgradesToHaveRulesAndKeepsItsData() = assertUpgradeKeepsDataAndAllowsRules(2)

    @Test
    fun budgetDatabaseUpgradesToHaveRulesAndKeepsItsData() = assertUpgradeKeepsDataAndAllowsRules(3)

    @Test
    fun currentSchemaIsNewerThanTheBudgetSchema() {
        assertTrue(AccountingDatabase.Schema.version > 3L)
    }
}
