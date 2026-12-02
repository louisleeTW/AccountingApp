package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The shared upgrade assertion must fail on a row it is meant to find: a test of the helper itself. */
class UpgradeTestHelpersTest {
    private val databaseFile = TempDatabaseFile("helpers")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun cleanUp() {
        databaseFile.delete()
    }

    private fun upgradedStage3FileWithAnExtraAccount(): Pair<AccountingServices, AccountingDatabase> {
        databaseFile.createStage3Database()
        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })
        services.accounts.create("活存 A", AccountType.CURRENT, 0)
        return services to database
    }

    @Test
    fun theExactAccountCheckFailsWhenTheFileHoldsAnotherNonPointsAccount() {
        val (services, database) = upgradedStage3FileWithAnExtraAccount()

        assertFailsWith<AssertionError> { assertStage3RowsKept(services, database) }
    }

    @Test
    fun theStage3AccountsOnlyCheckIgnoresAnotherAccountAndKeepsTheOtherAssertions() {
        val (services, database) = upgradedStage3FileWithAnExtraAccount()

        assertStage3RowsKept(services, database, onlyStage3Accounts = true)
        services.accounts.update("account-1", "錢包", 501)
        assertFailsWith<AssertionError> { assertStage3RowsKept(services, database, onlyStage3Accounts = true) }
    }
}
