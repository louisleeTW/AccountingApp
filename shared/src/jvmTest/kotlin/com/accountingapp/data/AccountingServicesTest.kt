package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.account.AccountType
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountingServicesTest {
    @Test
    fun servicesBuiltFromOneDatabaseShareItsStoredAccounts() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val database = AccountingDatabase(driver)

        AccountingServices(database).accounts.create("錢包", AccountType.CASH, 700)
        val reopened = AccountingServices(database)

        assertEquals(listOf("錢包"), reopened.accounts.list().map { it.name })
        assertEquals(700, reopened.balances.totalAssets())
    }
}
