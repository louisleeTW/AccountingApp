package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.Currency
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.RecurringState
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account currency and the initial rate are stored: they survive a restart, and a stage-2 file keeps its data. */
class AccountCurrencyUpgradeTest {
    private val databaseFile = TempDatabaseFile("account-currency")

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun upgradeStage2(): AccountingDatabase = databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong())

    @Test
    fun theCurrentSchemaIsNewerThanStage2SoTheAndroidDriverUpgradesAnInstalledFile() {
        assertTrue(AccountingDatabase.Schema.version > STAGE2_SCHEMA_VERSION)
    }

    @Test
    fun stage2DatabaseKeepsEveryAccountRecordBudgetAndRecurringRuleAfterTheUpgrade() {
        databaseFile.createStage2Database()

        val database = upgradeStage2()
        val services = AccountingServices(database)

        val accounts = services.accounts.list(includeArchived = true)
        assertEquals(listOf("錢包", "定存"), accounts.map { it.name })
        assertEquals(listOf(500L, 10_000L), accounts.map { it.initialBalance })
        assertEquals(listOf<Long?>(100L, null), accounts.map { it.minimumBalance })
        assertEquals(listOf(false, true), accounts.map { it.archived })
        assertEquals("1.55", accounts[1].interestRate.toString())
        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(listOf("record-1", "record-2"), records.map { it.id })
        assertEquals(listOf(120L, 60L), records.map { it.amount })
        assertEquals(listOf(false, true), records.map { it.recurring })
        val budgets = SqlDelightBudgetRepository(database)
        assertEquals(1, budgets.settingsOf(BudgetTarget(BudgetKind.ACCOUNT, "account-1")).size)
        assertEquals(
            BudgetSetting.Unlimited,
            budgets.settingsOf(BudgetTarget(BudgetKind.CATEGORY, "category-1")).values.single(),
        )
        val rule = SqlDelightRecurringRuleRepository(database).getAll().single()
        assertEquals("rule-1", rule.id)
        assertEquals(RecurringState.ACTIVE, rule.state)
        assertEquals(320L, services.balances.balanceOf("account-1"))
    }

    @Test
    fun accountsOfAStage2DatabaseBecomeTwdAccountsWithoutAnInitialRate() {
        databaseFile.createStage2Database()

        val accounts = AccountingServices(upgradeStage2()).accounts.list(includeArchived = true)

        assertEquals(listOf(Currency.TWD, Currency.TWD), accounts.map { it.currency })
        assertEquals(listOf(null, null), accounts.map { it.initialRate })
        assertEquals(AccountType.FIXED_DEPOSIT, accounts[1].type)
    }

    @Test
    fun anUpgradedStage2DatabaseCanSaveAForeignAccountAndKeepsItAfterARestart() {
        databaseFile.createStage2Database()
        val first = AccountingServices(upgradeStage2())
        val created = first.accounts.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val read = restarted.accounts.get(created.id)!!
        assertEquals(Currency.USD, read.currency)
        assertEquals(10_000L, read.initialBalance)
        assertEquals(ExchangeRate.parse("31"), read.initialRate)
        assertEquals("31.00", read.initialRate.toString())
        assertEquals(3, restarted.accounts.list(includeArchived = true).size)
    }

    @Test
    fun aNewDatabaseKeepsAForeignAccountWithBalanceMinimumAndRateAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val created = AccountingServices(AccountingDatabase(firstDriver)).accounts.create(
            "日圓", AccountType.CASH, -12_000, minimumBalance = 500,
            currency = Currency.JPY, initialRate = ExchangeRate.parse("0.2150"),
        )
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val read = restarted.accounts.get(created.id)!!
        assertEquals(created, read)
        assertEquals(Currency.JPY, read.currency)
        assertEquals(-12_000L, read.initialBalance)
        assertEquals(500L, read.minimumBalance)
        assertEquals(215_000L, read.initialRate!!.micros)
    }

    @Test
    fun aTwdAccountStoresNoRate() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))

        val created = services.accounts.create("錢包", AccountType.CASH, 0)

        assertNull(services.accounts.get(created.id)!!.initialRate)
    }
}
