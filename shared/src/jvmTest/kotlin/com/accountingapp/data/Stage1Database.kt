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

    fun delete() {
        file.delete()
    }
}
