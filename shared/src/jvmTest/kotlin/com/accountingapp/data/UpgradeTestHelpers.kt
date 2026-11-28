package com.accountingapp.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.accountingapp.data.db.AccountingDatabase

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

internal const val POINTS_ACCOUNT_ROW =
    "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)"
