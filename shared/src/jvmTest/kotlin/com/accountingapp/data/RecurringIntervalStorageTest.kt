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
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The interval of the cycle 每 N 天 on the stored database: the first rule of a new database, a restart, the stage-3 rules that
 * keep their cycle, and the upgrade of an installed stage-3 database or of a database of an earlier stage-4 schema (schema of
 * commit 6876467 for stage 3; the files of schema versions 10 to 16 for the earlier stage-4 subtasks) with every row kept.
 */
class RecurringIntervalStorageTest {
    private val databaseFile = TempDatabaseFile("recurring-interval")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun reopenDatabase() = AccountingDatabase(databaseFile.openDriver())

    private fun reopen() = AccountingServices(reopenDatabase(), today = { today })

    private fun everyNDays(accountId: String, categoryId: String, days: Int, start: CalendarDate = today) =
        RecurringRuleDraft(
            TransactionType.EXPENSE, 120, accountId, null, categoryId, RecurringPeriod.EVERY_N_DAYS, start, "雲端儲存", intervalDays = days,
        )

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsElevenVersionsAboveStage3AndHoldsTheIntervalColumnOfTheRule() {
        assertEquals(STAGE3_SCHEMA_VERSION + 11L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRuleTableOfAnUpgradedFileIsThatOfANewFileAndTheIntervalColumnIsWithoutADefault() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "recurring_rule"), tableColumns(migrated, "recurring_rule"))
        // The two columns of the card payment (schema version 18) and the fee column (schema version 19) follow it.
        assertEquals(listOf("interval_days", "INTEGER", "0", "", "0"), tableColumns(migrated, "recurring_rule").dropLast(3).last())
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database and a restart ----

    @Test
    fun theFirstRuleOfANewDatabaseKeepsItsIntervalAndTheDueDatesFollowItAfterARestart() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "訂閱")
        assertEquals(emptyList(), services.recurring.list())

        val rule = services.recurring.create(everyNDays(cash.id, food.id, 30), today).rule
        driver.close()

        val reopened = reopen()
        val stored = reopened.recurring.get(rule.id)!!
        assertEquals(RecurringPeriod.EVERY_N_DAYS, stored.period)
        assertEquals(30, stored.intervalDays)
        assertEquals(CatchUpResult.Done(1), reopened.recurring.catchUp(CalendarDate(2026, 12, 28)))
        assertEquals(CatchUpResult.Done(0), reopened.recurring.catchUp(CalendarDate(2027, 1, 26)))
        assertEquals(CatchUpResult.Done(1), reopened.recurring.catchUp(CalendarDate(2027, 1, 27)))
        val dates = SqlDelightTransactionRepository(reopenDatabase()).getAll().map { it.date }
        assertEquals(listOf(today, CalendarDate(2026, 12, 28), CalendarDate(2027, 1, 27)), dates)
    }

    @Test
    fun aRuleOfAnotherCycleIsStoredWithoutAnInterval() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")

        val rule = services.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 120, cash.id, null, food.id, RecurringPeriod.MONTHLY, today, "房租"), today,
        ).rule
        driver.close()

        assertNull(reopen().recurring.get(rule.id)!!.intervalDays)
    }

    @Test
    fun anEditThatChangesTheIntervalIsStoredAndSurvivesARestart() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        val cash = services.accounts.create("現金", AccountType.CASH, 0)
        val food = services.categories.add(CategoryType.EXPENSE, "餐飲")
        val rule = services.recurring.create(everyNDays(cash.id, food.id, 30), today).rule

        services.recurring.update(rule.id, everyNDays(cash.id, food.id, 10), today)
        driver.close()

        val stored = reopen().recurring.get(rule.id)!!
        assertEquals(10, stored.intervalDays)
        assertEquals(today, stored.anchorDate)
        assertEquals(today, stored.lastProcessedDue)
    }

    // ---- the upgrade of an installed database ----

    /** The upgraded file keeps the cycle of the rules of the old file, and takes a rule of every 30 days that survives a restart. */
    private fun assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(
        services: AccountingServices,
        firstRuleLastProcessed: CalendarDate = CalendarDate(2026, 9, 2),
        monthlyRuleRecords: Int = 0,
    ) {
        val first = services.recurring.get("rule-1")!!
        val second = services.recurring.get("rule-2")!!
        assertEquals(RecurringPeriod.MONTHLY, first.period)
        assertEquals(RecurringPeriod.MONTHLY, second.period)
        assertNull(first.intervalDays)
        assertNull(second.intervalDays)
        assertEquals(RecurringState.ACTIVE, first.state)
        assertEquals(RecurringState.PAUSED, second.state)
        assertEquals(firstRuleLastProcessed, first.lastProcessedDue)

        val rule = services.recurring.create(everyNDays("account-1", "category-1", 30), today).rule

        val reopened = reopen()
        val stored = reopened.recurring.get(rule.id)!!
        assertEquals(RecurringPeriod.EVERY_N_DAYS, stored.period)
        assertEquals(30, stored.intervalDays)
        assertEquals(RecurringPeriod.MONTHLY, reopened.recurring.get("rule-1")!!.period)
        // rule-2 is paused, so it generates nothing. rule-1 has a disabled category, so it generates nothing either, unless
        // the file made that category the fixed category 手續費 (enabled): that enabling skipped 10/02 and 11/02, so 12/02 follows.
        assertEquals(CatchUpResult.Done(1 + monthlyRuleRecords), reopened.recurring.catchUp(CalendarDate(2026, 12, 28)))
    }

    @Test
    fun aStage3FileKeepsEveryRowAndTheCycleOfItsRulesAfterTheUpgradeAndTakesARuleOfEveryNDays() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(1) { driver ->
            ensureFixedCategoriesOnOldFile(driver, today)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services, firstRuleLastProcessed = CalendarDate(2026, 11, 2), monthlyRuleRecords = 1)
    }

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(2) { driver -> driver.execute(null, POINTS_ACCOUNT_ROW, 0) }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_200L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    @Test
    fun aVersion12FileWithAPointsRecordKeepsItAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(3) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO points_record VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 3L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_000L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    private fun insertCardOfAccount5(driver: SqlDriver, rewardAccount: String?) {
        driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
        driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, ${rewardAccount?.let { "'$it'" }}, 2000, 0)", 0)
    }

    @Test
    fun aVersion13FileWithACardKeepsItAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(4) { driver -> insertCardOfAccount5(driver, null) }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 4L)
        val services = AccountingServices(database, today = { today })

        assertEquals("玉山", services.cards.get("card-1")!!.name)
        assertStage3RowsKept(services, database, onlyStage3Accounts = true)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    @Test
    fun aVersion14FileWithACardRecordAndAPaymentKeepsThemAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(5) { driver ->
            insertCardOfAccount5(driver, null)
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD')",
                0,
            )
            driver.execute(null, "INSERT INTO card_payment VALUES ('payment-1', 'card-1', 700, '2026-11-15', 'account-5', '', 1, 1764000600000)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 5L)
        val services = AccountingServices(database, today = { today })

        assertEquals("card-1", services.transactions.get("record-6")!!.cardId)
        assertEquals(700L, services.cardPayments.get("payment-1")!!.amount)
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    @Test
    fun aVersion15FileWithACardExpenseAndItsRewardKeepsThemAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(6) { driver ->
            insertCardOfAccount5(driver, "account-1")
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency, reward, reward_manual) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD', 8, 1)",
                0,
            )
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 6L)
        val services = AccountingServices(database, today = { today })

        val card = services.transactions.get("record-6")!!
        assertEquals(8L, card.reward)
        assertTrue(card.rewardManual)
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }

    @Test
    fun aVersion16FileWithATransferFeeKeepsItAndTheCycleOfItsRules() {
        databaseFile.createFileOfStage4Version(7) { driver ->
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, to_account_id, note, created_order, saved_at, fee) " +
                    "VALUES ('record-6', 'TRANSFER', '2026-11-20', 1000, 'account-1', 'account-5', '轉', 6, 1764000500000, 15)",
                0,
            )
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 7L)
        val services = AccountingServices(database, today = { today })

        assertEquals(15L, services.transactions.get("record-6")!!.fee)
        assertEquals(1_000L, services.balances.balanceOf("account-5"))
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertTheRulesKeepTheirCycleAndTakeARuleOfEveryNDays(services)
    }
}
