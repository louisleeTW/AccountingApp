package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import java.io.File
import java.util.Properties

/** The three tables exactly as the stage-1 app created them (schema version 1). */
internal val stage1CreateStatements = listOf(
    """CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
        initial_balance INTEGER NOT NULL, maturity_date TEXT, interest_rate TEXT, archived INTEGER NOT NULL,
        currency TEXT NOT NULL)""",
    """CREATE TABLE category (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, name TEXT NOT NULL,
        enabled INTEGER NOT NULL, created_order INTEGER NOT NULL)""",
    """CREATE TABLE record (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL,
        amount INTEGER NOT NULL, account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT,
        note TEXT NOT NULL, created_order INTEGER NOT NULL)""",
)

/** A database file in the temp folder, for the tests that close and reopen the file or upgrade an older one. */
internal class TempDatabaseFile(prefix: String) {
    private val file = File.createTempFile(prefix, ".db").also { it.delete() }

    fun openDriver(): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties())

    /** Opens the file and runs `Schema.migrate` from [version] to the current schema, as the Android driver does. */
    fun upgradeFrom(version: Long): AccountingDatabase {
        val driver = openDriver()
        AccountingDatabase.Schema.migrate(driver, version, AccountingDatabase.Schema.version)
        return AccountingDatabase(driver)
    }

    /**
     * Writes the database file as the app of schema [version] (1, 2 or 3) left it: its tables, one account, one
     * category and one record, and `user_version`. A later schema version adds one `if` here.
     */
    fun createOfSchemaVersion(version: Int) {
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

    fun delete() {
        file.delete()
    }
}
