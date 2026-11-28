package com.accountingapp.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.recurring.RecurringState
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The test helpers that the upgrade tests of several files share. */
internal fun tableColumns(driver: SqlDriver, table: String): List<List<String>> =
    driver.executeQuery(
        null, "PRAGMA table_info($table)",
        { cursor ->
            val rows = mutableListOf<List<String>>()
            while (cursor.next().value) {
                // name, type, notnull, default value, primary key
                rows += listOf(cursor.getString(1)!!, cursor.getString(2)!!, cursor.getLong(3)!!.toString(), cursor.getString(4).orEmpty(), cursor.getLong(5)!!.toString())
            }
            QueryResult.Value(rows)
        },
        0,
    ).value

internal fun rowCount(driver: SqlDriver, table: String): Long =
    driver.executeQuery(
        null, "SELECT COUNT(*) FROM $table",
        { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        0,
    ).value

/** The number of rows of [table] that satisfy [condition] (written by the test, never by a user). */
internal fun rowCountWhere(driver: SqlDriver, table: String, condition: String): Long =
    driver.executeQuery(
        null, "SELECT COUNT(*) FROM $table WHERE $condition",
        { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        0,
    ).value

/**
 * Writes the file as the app of schema version `STAGE3_SCHEMA_VERSION + versionsAboveStage3` left it: the stage-3 file,
 * migrated by that many versions, with `user_version` set, and [block] writes what that app stored.
 */
internal fun TempDatabaseFile.createFileOfStage4Version(versionsAboveStage3: Int, block: (SqlDriver) -> Unit = {}) {
    createStage3Database()
    val driver = openDriver()
    AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + versionsAboveStage3.toLong())
    driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + versionsAboveStage3}", 0)
    block(driver)
    driver.close()
}

/**
 * Runs `ensureFixedCategories` on a file of schema version 10 to 18, as the app of that schema did. The services of the current
 * schema read the columns of the recurring rule that a later version added (the interval of 每 N 天, the card, the consumption
 * currency, and the fee of a transfer rule), which such a file has not, so each column that is missing exists only for the call.
 */
internal fun ensureFixedCategoriesOnOldFile(driver: SqlDriver, today: CalendarDate) {
    val present = tableColumns(driver, "recurring_rule").map { it[0] }.toSet()
    val missing = listOf(
        "interval_days" to "INTEGER", "card_id" to "TEXT", "consumption_currency" to "TEXT", "fee" to "INTEGER NOT NULL DEFAULT 0",
    ).filter { it.first !in present }
    missing.forEach { (name, type) -> driver.execute(null, "ALTER TABLE recurring_rule ADD COLUMN $name $type", 0) }
    AccountingServices(AccountingDatabase(driver), today = { today }).categories.ensureFixedCategories()
    missing.forEach { (name, _) -> driver.execute(null, "ALTER TABLE recurring_rule DROP COLUMN $name", 0) }
}

internal const val POINTS_ACCOUNT_ROW =
    "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)"

/**
 * Asserts that the rows of the stage-3 file are still there after an upgrade: its three accounts, its categories (the fixed
 * categories of a later schema rename or add categories, so only the ids and the names that stay are asserted), its five
 * records with their line items, its store, its two budgets, and its two recurring rules. With [onlyStage3Records] the file may
 * hold other records, and only the five of stage 3 are compared. The accounts are compared as the non-points accounts of the
 * file, so another account fails the check; with [onlyStage3Accounts] the file may hold other accounts, and only the
 * three of stage 3 are compared.
 */
internal fun assertStage3RowsKept(services: AccountingServices, database: AccountingDatabase, onlyStage3Records: Boolean = false, onlyStage3Accounts: Boolean = false) {
    val stage3AccountIds = listOf("account-1", "account-2", "account-3")
    val stage3Accounts = services.accounts.list(includeArchived = true)
        .filter { if (onlyStage3Accounts) it.id in stage3AccountIds else it.type != AccountType.POINTS }
        .sortedBy { it.id }
    assertEquals(listOf("錢包", "美元", "定存"), stage3Accounts.map { it.name })
    assertEquals(listOf(500L, 5_000L, 10_000L), stage3Accounts.map { it.initialBalance })
    assertEquals(listOf(AccountType.CASH, AccountType.CURRENT, AccountType.FIXED_DEPOSIT), stage3Accounts.map { it.type })
    val categories = SqlDelightCategoryRepository(database).getAll().associateBy { it.id }
    assertEquals(listOf("餐飲", "薪資", "交通"), listOf("category-1", "category-2", "category-5").map { categories.getValue(it).name })
    assertTrue(listOf("category-3", "category-4").all { it in categories })
    val stage3RecordIds = listOf("record-1", "record-2", "record-3", "record-4", "record-5")
    val records = SqlDelightTransactionRepository(database).getAll().filter { !onlyStage3Records || it.id in stage3RecordIds }
    assertEquals(stage3RecordIds, records.map { it.id })
    assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), records.map { it.amount })
    assertEquals(listOf("便當", "飲料"), services.transactions.get("record-1")!!.lineItems.map { it.name })
    assertEquals("全聯", services.stores.get("store-1")!!.name)
    assertEquals(mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)), SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.account("account-1")))
    assertEquals(mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(500)), SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.category("category-3")))
    assertEquals(listOf("rule-2", "rule-1"), services.recurring.list().map { it.id })
    assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
}
