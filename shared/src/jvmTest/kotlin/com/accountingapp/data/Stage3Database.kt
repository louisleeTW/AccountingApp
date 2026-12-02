package com.accountingapp.data

/** The stage-3 schema is version 9: the stage-2 schema (version 4) plus `4.sqm` to `8.sqm`. Commit 6876467 holds it. */
internal const val STAGE3_SCHEMA_VERSION = 9

/** The tables exactly as the stage-3 app created them (schema version 9, the schema of commit 6876467). */
internal val stage3CreateStatements = listOf(
    """CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
        initial_balance INTEGER NOT NULL, maturity_date TEXT, interest_rate TEXT, archived INTEGER NOT NULL,
        currency TEXT NOT NULL, minimum_balance INTEGER, initial_rate INTEGER)""",
    """CREATE TABLE category (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, name TEXT NOT NULL,
        enabled INTEGER NOT NULL, created_order INTEGER NOT NULL)""",
    """CREATE TABLE record (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL,
        amount INTEGER NOT NULL, account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT,
        note TEXT NOT NULL, created_order INTEGER NOT NULL, recurring INTEGER NOT NULL DEFAULT 0, rate INTEGER,
        amount_in INTEGER, saved_at INTEGER NOT NULL DEFAULT 0, store_id TEXT,
        receipt_discount INTEGER NOT NULL DEFAULT 0)""",
    """CREATE TABLE line_item (record_id TEXT NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL,
        unit_price INTEGER NOT NULL, quantity INTEGER NOT NULL, discount INTEGER NOT NULL,
        PRIMARY KEY (record_id, position))""",
    """CREATE TABLE store (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, latitude REAL, longitude REAL,
        note TEXT NOT NULL, enabled INTEGER NOT NULL)""",
    """CREATE TABLE budget (kind TEXT NOT NULL, target_id TEXT NOT NULL, month TEXT NOT NULL, amount INTEGER,
        PRIMARY KEY (kind, target_id, month))""",
    """CREATE TABLE recurring_rule (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, amount INTEGER NOT NULL,
        account_id TEXT NOT NULL, to_account_id TEXT, category_id TEXT, period TEXT NOT NULL, start_date TEXT NOT NULL,
        anchor_date TEXT NOT NULL, note TEXT NOT NULL, state TEXT NOT NULL, created_order INTEGER NOT NULL,
        last_processed_due TEXT, generated INTEGER NOT NULL, rate INTEGER, amount_in INTEGER)""",
)

/**
 * Writes the database file as the stage-3 app left it (schema version 9): three accounts (a cash account, a USD
 * account with an initial rate, an archived fixed deposit), five categories (a disabled expense category named
 * ` 手續費 ` with spaces, which has a record, a budget and a recurring rule; an enabled income category named
 * `手續費`), five records (one with a store and line items, one with a rate and an amount in), two line items,
 * one store, two budget rows, and two recurring rules. Every later upgrade test starts from this file.
 */
internal fun TempDatabaseFile.createStage3Database() {
    val driver = openDriver()
    val statements = stage3CreateStatements + listOf(
        "INSERT INTO account VALUES ('account-1', '錢包', 'CASH', 500, NULL, NULL, 0, 'TWD', 100, NULL)",
        "INSERT INTO account VALUES ('account-2', '美元', 'CURRENT', 5000, NULL, NULL, 0, 'USD', 1000, 31000000)",
        "INSERT INTO account VALUES ('account-3', '定存', 'FIXED_DEPOSIT', 10000, '2027-03-15', '1.55', 1, 'TWD', NULL, NULL)",
        "INSERT INTO category VALUES ('category-1', 'EXPENSE', '餐飲', 1, 1)",
        "INSERT INTO category VALUES ('category-2', 'INCOME', '薪資', 1, 2)",
        "INSERT INTO category VALUES ('category-3', 'EXPENSE', ' 手續費 ', 0, 3)",
        "INSERT INTO category VALUES ('category-4', 'INCOME', '手續費', 1, 4)",
        "INSERT INTO category VALUES ('category-5', 'EXPENSE', '交通', 0, 5)",
        "INSERT INTO store VALUES ('store-1', '全聯', 25.0, 121.5, '備註', 1)",
        "INSERT INTO record VALUES ('record-1', 'EXPENSE', '2026-11-01', 300, 'account-1', NULL, 'category-1', '午餐', 1, 0, NULL, NULL, 1764000000000, 'store-1', 20)",
        "INSERT INTO record VALUES ('record-2', 'EXPENSE', '2026-11-02', 30, 'account-1', NULL, 'category-3', '轉帳手續費', 2, 0, NULL, NULL, 1764000100000, NULL, 0)",
        "INSERT INTO record VALUES ('record-3', 'INCOME', '2026-11-05', 3000, 'account-1', NULL, 'category-2', '薪水', 3, 0, NULL, NULL, 1764000200000, NULL, 0)",
        "INSERT INTO record VALUES ('record-4', 'TRANSFER', '2026-11-06', 400, 'account-1', 'account-2', NULL, '換美元', 4, 0, NULL, 1290, 1764000300000, NULL, 0)",
        "INSERT INTO record VALUES ('record-5', 'EXPENSE', '2026-11-07', 1000, 'account-2', NULL, 'category-5', '美元消費', 5, 1, 31000000, NULL, 1764000400000, NULL, 0)",
        "INSERT INTO line_item VALUES ('record-1', 0, '便當', 135, 2, 0)",
        "INSERT INTO line_item VALUES ('record-1', 1, '飲料', 50, 1, 0)",
        "INSERT INTO budget VALUES ('ACCOUNT', 'account-1', '2026-11', 3000)",
        "INSERT INTO budget VALUES ('CATEGORY', 'category-3', '2026-11', 500)",
        """INSERT INTO recurring_rule VALUES ('rule-1', 'EXPENSE', 30, 'account-1', NULL, 'category-3', 'MONTHLY',
            '2026-09-02', '2026-09-02', '月費', 'ACTIVE', 1, '2026-09-02', 1, NULL, NULL)""",
        """INSERT INTO recurring_rule VALUES ('rule-2', 'TRANSFER', 400, 'account-1', 'account-2', NULL, 'MONTHLY',
            '2026-11-06', '2026-11-06', '定期換匯', 'PAUSED', 2, NULL, 0, 31000000, 1290)""",
        "PRAGMA user_version = $STAGE3_SCHEMA_VERSION",
    )
    statements.forEach { driver.execute(null, it, 0) }
    driver.close()
}
