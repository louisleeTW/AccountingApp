package com.accountingapp.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.accountingapp.data.db.AccountingDatabase

/** Opens the app database file. The driver creates the schema when the file is new. */
fun openAccountingDatabase(context: Context, fileName: String = "accounting.db"): AccountingDatabase =
    AccountingDatabase(AndroidSqliteDriver(AccountingDatabase.Schema, context.applicationContext, fileName))
