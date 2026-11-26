package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rate and the amount in of a recurring rule are stored: they survive a restart, and an installed file keeps its rules. */
class RecurringCurrencyStorageTest {
    private val databaseFile = TempDatabaseFile("recurring-currency")
    private val start = CalendarDate(2027, 3, 1)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun inMemoryRepository(): SqlDelightRecurringRuleRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightRecurringRuleRepository(AccountingDatabase(driver))
    }

    private fun rule(id: String, rate: ExchangeRate?, amountIn: Long?, type: TransactionType = TransactionType.EXPENSE) = RecurringRule(
        id = id, type = type, amount = 1_250, accountId = "a", toAccountId = "b".takeIf { type == TransactionType.TRANSFER },
        categoryId = "c".takeIf { type != TransactionType.TRANSFER }, period = RecurringPeriod.MONTHLY, startDate = start,
        note = "n", createdOrder = 1, anchorDate = start, rate = rate, amountIn = amountIn,
    )

    /** The file as the build of the line item subtask left it (schema version 8): the stage-3 tables without the rule values. */
    private fun createVersion8Database() {
        val driver = databaseFile.openDriver()
        val statements = stage2CreateStatements + listOf(
            "ALTER TABLE account ADD COLUMN initial_rate INTEGER",
            "ALTER TABLE record ADD COLUMN rate INTEGER",
            "ALTER TABLE record ADD COLUMN amount_in INTEGER",
            "ALTER TABLE record ADD COLUMN saved_at INTEGER NOT NULL DEFAULT 0",
            """CREATE TABLE store (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, latitude REAL, longitude REAL,
                note TEXT NOT NULL, enabled INTEGER NOT NULL)""",
            "ALTER TABLE record ADD COLUMN store_id TEXT",
            "ALTER TABLE record ADD COLUMN receipt_discount INTEGER NOT NULL DEFAULT 0",
            """CREATE TABLE line_item (record_id TEXT NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL,
                unit_price INTEGER NOT NULL, quantity INTEGER NOT NULL, discount INTEGER NOT NULL,
                PRIMARY KEY (record_id, position))""",
            "INSERT INTO account (id, name, type, initial_balance, archived, currency, initial_rate) VALUES ('account-1', '活存', 'CURRENT', 10000, 0, 'TWD', NULL)",
            "INSERT INTO account (id, name, type, initial_balance, archived, currency, initial_rate) VALUES ('account-2', '美元', 'CURRENT', 5000, 0, 'USD', 31000000)",
            "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
            """INSERT INTO recurring_rule VALUES ('rule-1', 'EXPENSE', 60, 'account-1', NULL, 'category-1', 'MONTHLY',
                '2027-03-01', '2027-03-01', '房租', 'ACTIVE', 1, NULL, 0)""",
            """INSERT INTO recurring_rule VALUES ('rule-2', 'TRANSFER', 400, 'account-1', 'account-2', NULL, 'WEEKLY',
                '2027-03-02', '2027-03-02', '', 'PAUSED', 2, NULL, 0)""",
            "PRAGMA user_version = 8",
        )
        statements.forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    @Test
    fun theCurrentSchemaIsNewerThanTheSchemaOfTheLineItemSubtaskSoTheAndroidDriverUpgradesTheFile() {
        assertTrue(AccountingDatabase.Schema.version > 8)
    }

    @Test
    fun theRateAndTheAmountInOfARuleAreReadBackFromTheDatabase() {
        val repository = inMemoryRepository()
        val usdExpense = rule("r-1", rate("31.5"), null)
        val transfer = rule("r-2", rate("32.311558"), 9_950, TransactionType.TRANSFER)
        val twd = rule("r-3", null, null)

        listOf(usdExpense, transfer, twd).forEach(repository::save)

        assertEquals(usdExpense, repository.get("r-1"))
        assertEquals(31_500_000L, repository.get("r-1")!!.rate!!.micros)
        assertEquals(transfer, repository.get("r-2"))
        assertEquals(9_950L, repository.get("r-2")!!.amountIn)
        assertEquals(twd, repository.get("r-3"))
        assertNull(repository.get("r-3")!!.rate)
        assertNull(repository.get("r-3")!!.amountIn)
    }

    @Test
    fun savingARuleAgainReplacesItsRateAndAmountInAndAClearedValueIsNull() {
        val repository = inMemoryRepository()
        repository.save(rule("r-1", rate("32"), 10_000, TransactionType.TRANSFER))

        repository.save(rule("r-1", rate("33.25"), 10_500, TransactionType.TRANSFER))
        assertEquals(Pair(rate("33.25"), 10_500L), repository.get("r-1")!!.let { it.rate to it.amountIn })

        repository.save(rule("r-1", null, null, TransactionType.TRANSFER))
        assertEquals(Pair(null, null), repository.get("r-1")!!.let { it.rate to it.amountIn })
        assertEquals(1, repository.getAll().size)
    }

    @Test
    fun theRulesWithTheirRateAndAmountInSurviveClosingAndReopeningTheDatabaseFile() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { start })
        val bank = first.accounts.create("活存", AccountType.CURRENT, 100_000)
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = rate("31"),
        )
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val expense = first.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_250, usd.id, null, food.id, RecurringPeriod.DAILY, start, "午餐", rate = rate("31.5"),
            ),
            start,
        ).rule
        val transfer = first.recurring.create(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 3_200, bank.id, usd.id, null, RecurringPeriod.WEEKLY, start,
                rate = rate("32"), amountIn = 10_000,
            ),
            start,
        ).rule
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { start })

        assertEquals(expense, second.recurring.get(expense.id))
        assertEquals(transfer, second.recurring.get(transfer.id))
        assertEquals(Pair(rate("31.5"), null), second.recurring.get(expense.id)!!.let { it.rate to it.amountIn })
        assertEquals(Triple(3_200L, rate("32"), 10_000L), second.recurring.get(transfer.id)!!.let { Triple(it.amount, it.rate, it.amountIn) })
    }

    @Test
    fun everyKindOfRuleKeepsItsValuesAndItsTwoLineNoteAndItsRecordKeepsThemAfterReopeningTheDatabaseFile() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { start })
        val bank = first.accounts.create("活存", AccountType.CURRENT, 100_000)
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = rate("31"),
        )
        val yen = first.accounts.create(
            "日圓", AccountType.CURRENT, 5_000_000, currency = Currency.JPY, initialRate = rate("0.2"),
        )
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val twoLines = "Line 1\nLine 2"
        val drafts = listOf(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_250, usd.id, null, food.id, RecurringPeriod.MONTHLY, start, twoLines, rate = rate("31.5"),
            ),
            RecurringRuleDraft(
                TransactionType.EXPENSE, 12_000, yen.id, null, food.id, RecurringPeriod.MONTHLY, start, "Yen", rate = rate("0.215"),
            ),
            RecurringRuleDraft(TransactionType.EXPENSE, 1_200, bank.id, null, food.id, RecurringPeriod.MONTHLY, start, "Rent"),
            RecurringRuleDraft(
                TransactionType.TRANSFER, 3_200, bank.id, usd.id, null, RecurringPeriod.MONTHLY, start, "To dollar",
                rate = rate("32"), amountIn = 10_000,
            ),
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, usd.id, bank.id, null, RecurringPeriod.MONTHLY, start, "To checking",
                rate = rate("32.15"), amountIn = 3_215,
            ),
        )
        val saved = drafts.map { first.recurring.create(it, start).rule }
        firstDriver.close()

        val reopened = AccountingDatabase(databaseFile.openDriver())
        val second = AccountingServices(reopened)

        saved.forEach { assertEquals(it, second.recurring.get(it.id)) }
        val rules = saved.map { second.recurring.get(it.id)!! }
        assertEquals(
            listOf(
                listOf(1_250L, rate("31.5"), null),
                listOf(12_000L, rate("0.215"), null),
                listOf(1_200L, null, null),
                listOf(3_200L, rate("32"), 10_000L),
                listOf(10_000L, rate("32.15"), 3_215L),
            ),
            rules.map { listOf(it.amount, it.rate, it.amountIn) },
        )
        assertEquals(listOf(twoLines, "Yen", "Rent", "To dollar", "To checking"), rules.map { it.note })
        assertEquals(
            listOf(usd.id to null, yen.id to null, bank.id to null, bank.id to usd.id, usd.id to bank.id),
            rules.map { it.accountId to it.toAccountId },
        )
        val records = SqlDelightTransactionRepository(reopened).getAll().sortedBy { it.createdOrder }
        assertEquals(5, records.size)
        assertEquals(
            listOf(
                listOf(1_250L, rate("31.5"), null),
                listOf(12_000L, rate("0.215"), null),
                listOf(1_200L, null, null),
                listOf(3_200L, rate("32"), 10_000L),
                listOf(10_000L, rate("32.15"), 3_215L),
            ),
            records.map { listOf(it.amount, it.rate, it.amountIn) },
        )
        assertEquals(listOf(twoLines, "Yen", "Rent", "To dollar", "To checking"), records.map { it.note })
        assertTrue(records.all { it.recurring })
    }

    @Test
    fun theRecordsOfARuleCopyItsRateAndAmountInAndKeepThemAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { start })
        val bank = first.accounts.create("活存", AccountType.CURRENT, 100_000)
        val usd = first.accounts.create(
            "美元", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate("31"),
        )
        first.recurring.create(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 3_200, bank.id, usd.id, null, RecurringPeriod.DAILY, start,
                rate = rate("32"), amountIn = 10_000,
            ),
            start,
        )
        first.recurring.catchUp(start.let { CalendarDate(it.year, it.month, it.day + 1) })
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val records = SqlDelightTransactionRepository(AccountingDatabase(databaseFile.openDriver())).getAll()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals(Triple(3_200L, rate("32"), 10_000L), Triple(it.amount, it.rate, it.amountIn))
            assertTrue(it.recurring)
        }
        assertEquals(100_000L - 3_200L * 2, second.balances.balanceOf(bank.id))
        assertEquals(10_000L * 2, second.balances.balanceOf(usd.id))
    }

    @Test
    fun stage2RulesKeepEveryValueAfterTheUpgradeAsTwdRulesWithNoRateAndNoAmountIn() {
        databaseFile.createStage2Database()

        val rules = SqlDelightRecurringRuleRepository(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong())).getAll()

        assertEquals(
            listOf(
                RecurringRule(
                    "rule-1", TransactionType.EXPENSE, 60, "account-1", categoryId = "category-1",
                    period = RecurringPeriod.MONTHLY, startDate = CalendarDate(2026, 11, 1), note = "房租",
                    state = RecurringState.ACTIVE, createdOrder = 1, anchorDate = CalendarDate(2026, 11, 1),
                    lastProcessedDue = CalendarDate(2026, 11, 1), generated = true, rate = null, amountIn = null,
                ),
                RecurringRule(
                    "rule-2", TransactionType.INCOME, 3_000, "account-3", categoryId = "category-2",
                    period = RecurringPeriod.WEEKLY, startDate = CalendarDate(2026, 11, 2), note = "週薪",
                    state = RecurringState.PAUSED, createdOrder = 2, anchorDate = CalendarDate(2026, 11, 2),
                    lastProcessedDue = null, generated = false, rate = null, amountIn = null,
                ),
            ),
            rules,
        )
    }

    @Test
    fun theRulesOfAStage2FileStillGenerateTheirRecordsAfterTheUpgrade() {
        databaseFile.createStage2Database()
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong()))

        val result = services.recurring.catchUp(CalendarDate(2026, 11, 16))

        // rule-1 (monthly from 11/01, processed up to 11/01): nothing new. rule-2 is paused.
        assertEquals(CatchUpResult.Done(0), result)
        services.recurring.resume("rule-2", CalendarDate(2026, 11, 16))
        val resumed = services.recurring.catchUp(CalendarDate(2026, 11, 23))
        assertEquals(CatchUpResult.Done(2), resumed)
        val generated = SqlDelightTransactionRepository(AccountingDatabase(databaseFile.openDriver())).getAll()
            .filter { it.recurring && it.note == "週薪" }
        assertEquals(listOf(CalendarDate(2026, 11, 16), CalendarDate(2026, 11, 23)), generated.map { it.date })
        generated.forEach {
            assertEquals(3_000L, it.amount)
            assertNull(it.rate)
            assertNull(it.amountIn)
        }
    }

    @Test
    fun aVersion8FileKeepsItsRulesAfterTheUpgradeAsRulesWithNoRateAndNoAmountIn() {
        createVersion8Database()

        val database = databaseFile.upgradeFrom(8)
        val rules = SqlDelightRecurringRuleRepository(database).getAll().associateBy { it.id }

        assertEquals(setOf("rule-1", "rule-2"), rules.keys)
        assertEquals(listOf(60L, 400L), listOf(rules.getValue("rule-1").amount, rules.getValue("rule-2").amount))
        assertEquals("account-2", rules.getValue("rule-2").toAccountId)
        assertEquals(RecurringState.PAUSED, rules.getValue("rule-2").state)
        assertTrue(rules.values.all { it.rate == null && it.amountIn == null })
    }

    @Test
    fun anUpgradedFileCanSaveAForeignRuleAndKeepsItAfterARestart() {
        createVersion8Database()
        val first = AccountingServices(databaseFile.upgradeFrom(8), today = { start })
        val saved = first.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_250, "account-2", null, "category-1", RecurringPeriod.MONTHLY,
                CalendarDate(2027, 4, 1), rate = rate("31.5"),
            ),
            start,
        ).rule

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        assertEquals(saved, restarted.recurring.get(saved.id))
        assertEquals(rate("31.5"), restarted.recurring.get(saved.id)!!.rate)
        assertEquals(3, restarted.recurring.list().size)
        assertEquals(listOf(null, null), restarted.recurring.get("rule-1")!!.let { listOf(it.rate, it.amountIn) })
    }
}
