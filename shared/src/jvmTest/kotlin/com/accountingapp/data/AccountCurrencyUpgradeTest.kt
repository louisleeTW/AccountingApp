package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

        val accounts = services.accounts.list(includeArchived = true).associateBy { it.id }
        assertEquals(setOf("account-1", "account-2", "account-3"), accounts.keys)
        val wallet = accounts.getValue("account-1")
        assertEquals("錢包", wallet.name)
        assertEquals(AccountType.CASH, wallet.type)
        assertEquals(500L, wallet.initialBalance)
        assertEquals(100L, wallet.minimumBalance)
        assertFalse(wallet.archived)
        assertNull(wallet.maturityDate)
        assertNull(wallet.interestRate)
        val fixed = accounts.getValue("account-2")
        assertEquals("定存", fixed.name)
        assertEquals(AccountType.FIXED_DEPOSIT, fixed.type)
        assertEquals(10_000L, fixed.initialBalance)
        assertNull(fixed.minimumBalance)
        assertTrue(fixed.archived)
        assertEquals(CalendarDate(2027, 3, 15), fixed.maturityDate)
        assertEquals("1.55", fixed.interestRate.toString())
        val current = accounts.getValue("account-3")
        assertEquals("活存", current.name)
        assertEquals(AccountType.CURRENT, current.type)
        assertEquals(2_000L, current.initialBalance)
        assertNull(current.minimumBalance)
        assertFalse(current.archived)

        val records = SqlDelightTransactionRepository(database).getAll().associateBy { it.id }
        assertEquals(setOf("record-1", "record-2", "record-3", "record-4"), records.keys)
        assertEquals(
            Transaction(
                "record-1", TransactionType.EXPENSE, CalendarDate(2026, 10, 30), 120, "account-1",
                categoryId = "category-1", note = "午餐", createdOrder = 1, recurring = false,
            ),
            records.getValue("record-1"),
        )
        assertEquals(
            Transaction(
                "record-2", TransactionType.EXPENSE, CalendarDate(2026, 11, 1), 60, "account-1",
                categoryId = "category-1", note = "房租", createdOrder = 2, recurring = true,
            ),
            records.getValue("record-2"),
        )
        assertEquals(
            Transaction(
                "record-3", TransactionType.INCOME, CalendarDate(2026, 11, 5), 3_000, "account-3",
                categoryId = "category-2", note = "薪水", createdOrder = 3, recurring = false,
            ),
            records.getValue("record-3"),
        )
        assertEquals(
            Transaction(
                "record-4", TransactionType.TRANSFER, CalendarDate(2026, 11, 6), 400, "account-1",
                toAccountId = "account-3", note = "轉入活存", createdOrder = 4, recurring = false,
            ),
            records.getValue("record-4"),
        )

        val budgets = SqlDelightBudgetRepository(database)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)),
            budgets.settingsOf(BudgetTarget(BudgetKind.ACCOUNT, "account-1")),
        )
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Unlimited),
            budgets.settingsOf(BudgetTarget(BudgetKind.CATEGORY, "category-1")),
        )

        val rules = SqlDelightRecurringRuleRepository(database).getAll().associateBy { it.id }
        assertEquals(setOf("rule-1", "rule-2"), rules.keys)
        assertEquals(
            RecurringRule(
                "rule-1", TransactionType.EXPENSE, 60, "account-1", categoryId = "category-1",
                period = RecurringPeriod.MONTHLY, startDate = CalendarDate(2026, 11, 1), note = "房租",
                state = RecurringState.ACTIVE, createdOrder = 1, anchorDate = CalendarDate(2026, 11, 1),
                lastProcessedDue = CalendarDate(2026, 11, 1), generated = true,
            ),
            rules.getValue("rule-1"),
        )
        assertEquals(
            RecurringRule(
                "rule-2", TransactionType.INCOME, 3_000, "account-3", categoryId = "category-2",
                period = RecurringPeriod.WEEKLY, startDate = CalendarDate(2026, 11, 2), note = "週薪",
                state = RecurringState.PAUSED, createdOrder = 2, anchorDate = CalendarDate(2026, 11, 2),
                lastProcessedDue = null, generated = false,
            ),
            rules.getValue("rule-2"),
        )
        assertEquals(-80L, services.balances.balanceOf("account-1"))
        assertEquals(5_400L, services.balances.balanceOf("account-3"))
    }

    @Test
    fun accountsOfAStage2DatabaseBecomeTwdAccountsWithoutAnInitialRate() {
        databaseFile.createStage2Database()

        val accounts = AccountingServices(upgradeStage2()).accounts.list(includeArchived = true)

        assertEquals(3, accounts.size)
        assertTrue(accounts.all { it.currency == Currency.TWD })
        assertTrue(accounts.all { it.initialRate == null })
        assertEquals(AccountType.FIXED_DEPOSIT, accounts.single { it.id == "account-2" }.type)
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
        assertEquals(4, restarted.accounts.list(includeArchived = true).size)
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

    @Test
    fun aUsdBalanceOfTheLargestInputIsStoredExactlyAndReadsBackAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val created = AccountingServices(AccountingDatabase(firstDriver)).accounts.create(
            "Big USD", AccountType.CURRENT, 99_999_999_999, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )
        firstDriver.close()

        val read = AccountingServices(AccountingDatabase(databaseFile.openDriver())).accounts.get(created.id)!!

        assertEquals(99_999_999_999L, read.initialBalance)
        assertEquals("USD 999,999,999.99", MoneyFormat.format(read.initialBalance, read.currency))
    }

    @Test
    fun everyAccountTypeKeepsAForeignCurrencyItsRateAndItsFixedDepositFieldsAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val accounts = AccountingServices(AccountingDatabase(firstDriver)).accounts
        accounts.create(
            "Cur EUR", AccountType.CURRENT, 1_050, currency = Currency.EUR, initialRate = ExchangeRate.parse("34.5"),
        )
        accounts.create(
            "Fix JPY", AccountType.FIXED_DEPOSIT, 100_000, CalendarDate(2027, 12, 31), InterestRate.parse("1.5"),
            currency = Currency.JPY, initialRate = ExchangeRate.parse("0.215"),
        )
        accounts.create(
            "Cash KRW", AccountType.CASH, 50_000, currency = Currency.KRW, initialRate = ExchangeRate.parse("0.0235"),
        )
        firstDriver.close()

        val read = AccountingServices(AccountingDatabase(databaseFile.openDriver())).accounts
            .list(includeArchived = true).associateBy { it.name }

        val eur = read.getValue("Cur EUR")
        assertEquals(listOf(AccountType.CURRENT, Currency.EUR, 1_050L), listOf(eur.type, eur.currency, eur.initialBalance))
        assertEquals(ExchangeRate.parse("34.5"), eur.initialRate)
        val jpy = read.getValue("Fix JPY")
        assertEquals(listOf(AccountType.FIXED_DEPOSIT, Currency.JPY, 100_000L), listOf(jpy.type, jpy.currency, jpy.initialBalance))
        assertEquals(ExchangeRate.parse("0.215"), jpy.initialRate)
        assertEquals(CalendarDate(2027, 12, 31), jpy.maturityDate)
        assertEquals("1.5", jpy.interestRate.toString())
        val krw = read.getValue("Cash KRW")
        assertEquals(listOf(AccountType.CASH, Currency.KRW, 50_000L), listOf(krw.type, krw.currency, krw.initialBalance))
        assertEquals(ExchangeRate.parse("0.0235"), krw.initialRate)
    }
}
