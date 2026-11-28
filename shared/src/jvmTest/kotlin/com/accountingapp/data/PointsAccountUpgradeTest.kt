package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.presentation.AccountFormModel
import com.accountingapp.presentation.AccountSaveOutcome
import com.accountingapp.presentation.AddAccountForm
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A points account is stored with its unit and its initial points and survives a restart, and an installed stage-3
 * database (schema of commit 6876467) or a database with the fixed categories of stage 4 opens after the upgrade with
 * every row kept.
 */
class PointsAccountUpgradeTest {
    private val databaseFile = TempDatabaseFile("points-account")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun pointsForm() = AddAccountForm(name = "航空哩程", type = AccountType.POINTS, pointsUnit = "哩", initialPointsText = "1200")

    @Test
    fun theCurrentSchemaIsElevenVersionsAboveStage3BecauseOfTheFixedCategoryThePointsColumnsThePointsRecordsTheCardsTheCardRecordsTheRewardsAndTheTransferFeeAndTheRecurringIntervalAndTheCardAndTheConsumptionCurrencyOfTheRecurringRuleAndTheFeeOfTheRecurringRuleAndTheReconciliationTable() {
        assertEquals(STAGE3_SCHEMA_VERSION + 11L, AccountingDatabase.Schema.version)
    }

    @Test
    fun aPointsAccountWithItsUnitAndInitialPointsSurvivesARestartOfTheStorage() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val outcome = AccountFormModel(first.accounts).create(pointsForm())
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(航空哩程)已建立。"), outcome)
        val account = second.accounts.list().single()
        assertEquals("航空哩程", account.name)
        assertEquals(AccountType.POINTS, account.type)
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
        assertNull(account.minimumBalance)
        assertNull(account.initialRate)
        assertNull(account.maturityDate)
        assertNull(account.interestRate)
        assertEquals(0L, account.initialBalance)
        assertFalse(account.archived)
    }

    @Test
    fun theUnitAndTheInitialPointsOfAPointsAccountCanChangeAndSurviveARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val created = first.accounts.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)
        first.accounts.update(created.id, "信用卡點數", 0, pointsUnit = "分", initialPoints = 50)
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val account = second.accounts.get(created.id)!!
        assertEquals("分", account.pointsUnit)
        assertEquals(50L, account.initialPoints)
    }

    @Test
    fun anArchivedPointsAccountKeepsItsUnitAndInitialPointsAcrossARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val created = first.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 1_200)
        first.accounts.archive(created.id)
        firstDriver.close()

        val account = AccountingServices(AccountingDatabase(databaseFile.openDriver())).accounts.get(created.id)!!

        assertTrue(account.archived)
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
    }

    @Test
    fun anAccountOfAnotherTypeStoresNoUnitAndNoInitialPoints() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))
        val cash = services.accounts.create("現金", AccountType.CASH, 500, minimumBalance = 100)

        val stored = services.accounts.get(cash.id)!!

        assertNull(stored.pointsUnit)
        assertNull(stored.initialPoints)
        assertEquals(500L, stored.initialBalance)
        assertEquals(100L, stored.minimumBalance)
        driver.close()
    }

    @Test
    fun aStage3FileKeepsEveryAccountCategoryRecordLineItemStoreBudgetAndRuleAfterTheUpgrade() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        val accounts = services.accounts.list(includeArchived = true).sortedBy { it.id }
        assertEquals(listOf("錢包", "美元", "定存"), accounts.map { it.name })
        assertEquals(listOf(AccountType.CASH, AccountType.CURRENT, AccountType.FIXED_DEPOSIT), accounts.map { it.type })
        assertEquals(listOf(500L, 5_000L, 10_000L), accounts.map { it.initialBalance })
        assertEquals(listOf(Currency.TWD, Currency.USD, Currency.TWD), accounts.map { it.currency })
        assertEquals(listOf(100L, 1_000L, null), accounts.map { it.minimumBalance })
        assertEquals(31_000_000L, accounts[1].initialRate!!.micros)
        assertEquals(CalendarDate(2027, 3, 15), accounts[2].maturityDate)
        assertEquals("1.55", accounts[2].interestRate.toString())
        assertEquals(listOf(false, false, true), accounts.map { it.archived })
        assertEquals(listOf(null, null, null), accounts.map { it.pointsUnit })
        assertEquals(listOf(null, null, null), accounts.map { it.initialPoints })
        val categories = SqlDelightCategoryRepository(database).getAll().sortedBy { it.id }
        assertEquals(listOf("餐飲", "薪資", " 手續費 ", "手續費", "交通"), categories.map { it.name })
        assertEquals(listOf(true, true, false, true, false), categories.map { it.enabled })
        assertEquals(listOf(false, false, false, false, false), categories.map { it.fixed })
        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4", "record-5"), records.map { it.id })
        assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), records.map { it.amount })
        assertEquals(listOf("午餐", "轉帳手續費", "薪水", "換美元", "美元消費"), records.map { it.note })
        assertEquals(1_290L, records[3].amountIn)
        assertEquals(31_000_000L, records[4].rate!!.micros)
        assertEquals("store-1", records[0].storeId)
        assertEquals(20L, records[0].receiptDiscount)
        assertEquals(listOf("便當", "飲料"), services.transactions.get("record-1")!!.lineItems.map { it.name })
        assertEquals("全聯", services.stores.get("store-1")!!.name)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.account("account-1")),
        )
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(500)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.category("category-3")),
        )
        assertEquals(listOf("rule-2", "rule-1"), services.recurring.list().map { it.id })
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
        assertEquals(RecurringState.ACTIVE, services.recurring.get("rule-1")!!.state)
    }

    @Test
    fun aPointsAccountCanBeAddedToAnUpgradedStage3FileAndSurvivesARestart() {
        databaseFile.createStage3Database()
        val upgraded = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })
        val outcome = AccountFormModel(upgraded.accounts).create(pointsForm())

        val reopened = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertIs<AccountSaveOutcome.Saved>(outcome)
        val account = reopened.accounts.list().single { it.type == AccountType.POINTS }
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
        assertEquals(4, reopened.accounts.list(includeArchived = true).size)
        assertEquals(500L, reopened.accounts.get("account-1")!!.initialBalance)
    }

    @Test
    fun aStage4FileWithTheFixedCategoriesKeepsThemAndEveryStage3RowAfterTheUpgradeToThePointsSchema() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the fixed-category subtask left it: schema version 10, the fixed categories ensured.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 1L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 1}", 0)
        ensureFixedCategoriesOnOldFile(driver, today)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        val expense = services.categories.list(CategoryType.EXPENSE)
        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), expense.map { it.name })
        assertEquals(
            Category("category-3", CategoryType.EXPENSE, "手續費", enabled = true, createdOrder = 3, fixed = true),
            expense.first(),
        )
        assertEquals(listOf(true, true, false, false), expense.map { it.fixed })
        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "手續費"), services.categories.list(CategoryType.INCOME).map { it.name })
        assertEquals(listOf("錢包", "美元", "定存"), services.accounts.list(includeArchived = true).sortedBy { it.id }.map { it.name })
        assertEquals(5, SqlDelightTransactionRepository(database).getAll().size)
        assertEquals("category-3", services.transactions.get("record-2")!!.categoryId)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(500)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.category("category-3")),
        )
        assertEquals("category-3", services.recurring.get("rule-1")!!.categoryId)
        assertTrue(services.accounts.list(includeArchived = true).none { it.pointsUnit != null || it.initialPoints != null })
    }
}
