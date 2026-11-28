package com.accountingapp.data

/** The stage-2 schema is version 4: stage 1 plus `1.sqm` (minimum balance), `2.sqm` (budget) and `3.sqm` (recurring rules). */
internal const val STAGE2_SCHEMA_VERSION = 4

/** The tables exactly as the stage-2 app created them (schema version 4). */
internal val stage2CreateStatements = listOf(
    """CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
        initial_balance INTEGER NOT NULL, maturity_date TEXT, interest_rate TEXT, archived INTEGER NOT NULL,
        currency TEXT NOT NULL, minimum_balance INTEGER)""",
    """CREATE TABLE category (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, name TEXT NOT NULL,
        enabled INTEGER NOT NULL, created_order INTEGER NOT NULL)""",
    """CREATE TABLE record (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL,
        amount INTEGER NOT NULL, account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT,
        note TEXT NOT NULL, created_order INTEGER NOT NULL, recurring INTEGER NOT NULL DEFAULT 0)""",
    """CREATE TABLE budget (kind TEXT NOT NULL, target_id TEXT NOT NULL, month TEXT NOT NULL, amount INTEGER,
        PRIMARY KEY (kind, target_id, month))""",
    """CREATE TABLE recurring_rule (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, amount INTEGER NOT NULL,
        account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT, period TEXT NOT NULL, start_date TEXT NOT NULL,
        anchor_date TEXT NOT NULL, note TEXT NOT NULL, state TEXT NOT NULL, created_order INTEGER NOT NULL,
        last_processed_due TEXT, generated INTEGER NOT NULL)""",
)

/**
 * Writes the database file as the stage-2 app left it: three accounts (one of each type, one with a minimum balance,
 * one archived), two categories, four records (expense, income and transfer; one made by a recurring rule), one
 * budget row of each kind, two recurring rules, and `user_version` 4.
 */
internal fun TempDatabaseFile.createStage2Database() {
    val driver = openDriver()
    val statements = stage2CreateStatements + listOf(
        "INSERT INTO account VALUES ('account-1', '錢包', 'CASH', 500, NULL, NULL, 0, 'TWD', 100)",
        "INSERT INTO account VALUES ('account-2', '定存', 'FIXED_DEPOSIT', 10000, '2027-03-15', '1.55', 1, 'TWD', NULL)",
        "INSERT INTO account VALUES ('account-3', '活存', 'CURRENT', 2000, NULL, NULL, 0, 'TWD', NULL)",
        "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
        "INSERT INTO category VALUES ('category-2', 'INCOME', '薪資', 1, 2)",
        "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-10-30', 120, 'account-1', NULL, 'category-1', '午餐', 1, 0)",
        "INSERT INTO record VALUES ('record-2', 'EXPENSE', '2026-11-01', 60, 'account-1', NULL, 'category-1', '房租', 2, 1)",
        "INSERT INTO record VALUES ('record-3', 'INCOME', '2026-11-05', 3000, 'account-3', NULL, 'category-2', '薪水', 3, 0)",
        "INSERT INTO record VALUES ('record-4', 'TRANSFER', '2026-11-06', 400, 'account-1', 'account-3', NULL, '轉入活存', 4, 0)",
        "INSERT INTO budget VALUES ('ACCOUNT', 'account-1', '2026-11', 3000)",
        "INSERT INTO budget VALUES ('CATEGORY', 'category-1', '2026-11', NULL)",
        """INSERT INTO recurring_rule VALUES ('rule-1', 'EXPENSE', 60, 'account-1', NULL, 'category-1', 'MONTHLY',
            '2026-11-01', '2026-11-01', '房租', 'ACTIVE', 1, '2026-11-01', 1)""",
        """INSERT INTO recurring_rule VALUES ('rule-2', 'INCOME', 3000, 'account-3', NULL, 'category-2', 'WEEKLY',
            '2026-11-02', '2026-11-02', '週薪', 'PAUSED', 2, NULL, 0)""",
        "PRAGMA user_version = $STAGE2_SCHEMA_VERSION",
    )
    statements.forEach { driver.execute(null, it, 0) }
    driver.close()
}
