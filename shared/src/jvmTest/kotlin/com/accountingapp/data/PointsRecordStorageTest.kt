package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsRecordRepositoryContract
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.presentation.AccountListModel
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The SQLDelight repository passes the same contract as the in-memory one. */
class SqlDelightPointsRecordRepositoryTest : PointsRecordRepositoryContract() {
    override fun newRepository(): PointsRecordRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightPointsRecordRepository(AccountingDatabase(driver))
    }
}

/**
 * Points records are stored, survive a restart, and an installed database of stage 3 or of an earlier stage-4 schema
 * opens after the upgrade with every row kept (schema of commit 6876467 for stage 3).
 */
class PointsRecordStorageTest {
    private val databaseFile = TempDatabaseFile("points-record")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    @Test
    fun theCurrentSchemaIsElevenVersionsAboveStage3BecauseOfTheFixedCategoryThePointsColumnsThePointsRecordsTheCardsTheCardRecordsTheRewardsAndTheTransferFeeAndTheRecurringIntervalAndTheCardAndTheConsumptionCurrencyOfTheRecurringRuleAndTheFeeOfTheRecurringRuleAndTheReconciliationTable() {
        assertEquals(STAGE3_SCHEMA_VERSION + 11L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theFirstOpenOfANewDatabaseHasNoPointsRecordAndAPointsAccountShowsItsInitialPoints() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()

        val account = services.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 1_200)

        assertTrue(services.points.list(account.id).isEmpty())
        assertEquals(1_200L, services.points.balanceOf(account.id))
        assertEquals("1,200 哩", AccountListModel(services.accounts, services.balances).load(false).rows.single().balanceText)
        driver.close()
    }

    @Test
    fun theRecordsOfAPointsAccountSurviveARestartWithTheirOriginAndTheBalance() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val account = first.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 1_234)
        val increase = first.points.add(account.id, PointsRecordType.INCREASE, 100, CalendarDate(2026, 11, 20), "加碼")
        val decrease = first.points.add(account.id, PointsRecordType.DECREASE, 34, CalendarDate(2099, 1, 1))
        SqlDelightPointsRecordRepository(AccountingDatabase(firstDriver)).save(
            PointsRecord("reward-1", account.id, PointsRecordType.INCREASE, 10, CalendarDate(2026, 11, 25), "信用卡回饋", PointsRecordOrigin.CARD_REWARD, 5, 99),
        )
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(1_310L, second.points.balanceOf(account.id))
        assertEquals(listOf(decrease.id, "reward-1", increase.id), second.points.list(account.id).map { it.id })
        assertEquals(increase, second.points.list(account.id).last())
        assertEquals(PointsRecordOrigin.CARD_REWARD, second.points.list(account.id)[1].origin)
        assertEquals(1_310L, second.balances.balanceOf(account.id))
    }

    @Test
    fun anEditAndADeleteOfAManualRecordArePersisted() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val account = first.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 100)
        val keep = first.points.add(account.id, PointsRecordType.INCREASE, 10, today, "舊")
        val drop = first.points.add(account.id, PointsRecordType.DECREASE, 30, today)
        first.points.update(account.id, keep.id, 20, CalendarDate(2026, 12, 1), "新")
        first.points.delete(account.id, drop.id)
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        val stored = second.points.list(account.id).single()
        assertEquals(20L, stored.points)
        assertEquals("新", stored.note)
        assertEquals(CalendarDate(2026, 12, 1), stored.date)
        assertEquals(PointsRecordType.INCREASE, stored.type)
        assertEquals(120L, second.points.balanceOf(account.id))
    }

    @Test
    fun theBalanceRuleWorksOnTheStoredRecordsAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val account = first.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 10)
        first.points.add(account.id, PointsRecordType.DECREASE, 5, today)
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(
            DomainError.PointsBalanceBelowZero,
            assertFailsWith<DomainException> { second.points.add(account.id, PointsRecordType.DECREASE, 6, today) }.error,
        )
        assertEquals(
            DomainError.PointsBalanceBelowZero,
            assertFailsWith<DomainException> { second.accounts.update(account.id, "航空哩程", 0, pointsUnit = "哩", initialPoints = 2) }.error,
        )
        second.points.add(account.id, PointsRecordType.DECREASE, 5, today)
        assertEquals(0L, second.points.balanceOf(account.id))
    }

    @Test
    fun aPointsAccountDoesNotChangeTheTotalAssetsOfTheStoredDatabase() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.accounts.create("錢包", AccountType.CASH, 700)
        val account = services.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 1_234)

        services.points.add(account.id, PointsRecordType.DECREASE, 34, today)

        assertEquals(700L, services.balances.totalAssets())
        assertEquals(1_200L, services.balances.balanceOf(account.id))
        driver.close()
    }

    @Test
    fun aStage3FileKeepsEveryRowAfterTheUpgradeAndGetsAnEmptyPointsRecordTable() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertEquals(listOf("錢包", "美元", "定存"), services.accounts.list(includeArchived = true).sortedBy { it.id }.map { it.name })
        assertEquals(listOf(500L, 5_000L, 10_000L), services.accounts.list(includeArchived = true).sortedBy { it.id }.map { it.initialBalance })
        assertEquals(listOf(AccountType.CASH, AccountType.CURRENT, AccountType.FIXED_DEPOSIT), services.accounts.list(includeArchived = true).sortedBy { it.id }.map { it.type })
        assertEquals(listOf("餐飲", "薪資", " 手續費 ", "手續費", "交通"), SqlDelightCategoryRepository(database).getAll().sortedBy { it.id }.map { it.name })
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4", "record-5"), SqlDelightTransactionRepository(database).getAll().map { it.id })
        assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), SqlDelightTransactionRepository(database).getAll().map { it.amount })
        assertEquals(listOf("便當", "飲料"), services.transactions.get("record-1")!!.lineItems.map { it.name })
        assertEquals("全聯", services.stores.get("store-1")!!.name)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.account("account-1")),
        )
        assertEquals(listOf("rule-2", "rule-1"), services.recurring.list().map { it.id })
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
        assertTrue(SqlDelightPointsRecordRepository(database).getAll().isEmpty())
    }

    @Test
    fun aPointsAccountAndItsRecordsCanBeAddedToAnUpgradedStage3FileAndSurviveARestart() {
        databaseFile.createStage3Database()
        val upgraded = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })
        val account = upgraded.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 1_200)
        upgraded.points.add(account.id, PointsRecordType.DECREASE, 200, today)

        val reopened = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(1_000L, reopened.points.balanceOf(account.id))
        assertEquals(500L, reopened.accounts.get("account-1")!!.initialBalance)
        assertEquals(5, SqlDelightTransactionRepository(AccountingDatabase(databaseFile.openDriver())).getAll().size)
    }

    @Test
    fun aStage4FileOfTheFixedCategoriesSchemaKeepsItsDataAfterTheUpgrade() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the fixed-category subtask left it: schema version 10, the fixed categories ensured.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 1L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 1}", 0)
        ensureFixedCategoriesOnOldFile(driver, today)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        assertEquals(listOf(true, true, false, false), services.categories.list(CategoryType.EXPENSE).map { it.fixed })
        assertEquals(3, services.accounts.list(includeArchived = true).size)
        assertEquals(5, SqlDelightTransactionRepository(database).getAll().size)
        assertTrue(SqlDelightPointsRecordRepository(database).getAll().isEmpty())
    }

    @Test
    fun aStage4FileWithAPointsAccountKeepsItAfterTheUpgradeAndTakesRecordsAtOnce() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the points-account-form subtask left it: schema version 11, a points account stored.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 2L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 2}", 0)
        driver.execute(null, "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)", 0)
        driver.execute(null, "INSERT INTO account VALUES ('account-5', '封存點', 'POINTS', 0, NULL, NULL, 1, 'TWD', NULL, NULL, '點', 7)", 0)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        val points = services.accounts.list(includeArchived = true).filter { it.type == AccountType.POINTS }.sortedBy { it.id }
        assertEquals(listOf("航空哩程", "封存點"), points.map { it.name })
        assertEquals(listOf("哩", "點"), points.map { it.pointsUnit })
        assertEquals(listOf(1_200L, 7L), points.map { it.initialPoints })
        assertEquals(listOf(false, true), points.map { it.archived })
        assertEquals(1_200L, services.points.balanceOf("account-4"))
        assertEquals(7L, services.points.balanceOf("account-5"))
        assertEquals(3, services.accounts.list(includeArchived = true).count { it.type != AccountType.POINTS })
        assertEquals(5, SqlDelightTransactionRepository(database).getAll().size)
        services.points.add("account-4", PointsRecordType.DECREASE, 200, today)
        assertEquals(1_000L, services.points.balanceOf("account-4"))
    }

    @Test
    fun aVersion11FileKeepsThePointsAccountTheFixedCategoriesAndEveryStage3RowAndTakesAFirstRecordInOneUpgrade() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the points-account-form subtask left it: version 11, the fixed categories ensured, a points account.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 1L)
        ensureFixedCategoriesOnOldFile(driver, today)
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION + 1L, STAGE3_SCHEMA_VERSION + 2L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 2}", 0)
        driver.execute(null, "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)", 0)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        assertEquals(20L, AccountingDatabase.Schema.version)
        val account = services.accounts.get("account-4")!!
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
        assertEquals(1_200L, services.points.balanceOf("account-4"))
        val expenseNames = services.categories.list(CategoryType.EXPENSE).map { it.name }
        val incomeNames = services.categories.list(CategoryType.INCOME).map { it.name }
        assertTrue(expenseNames.containsAll(listOf("手續費", "對帳調整")))
        assertTrue(incomeNames.contains("信用卡回饋"))
        assertEquals(listOf(true, true), services.categories.list(CategoryType.EXPENSE).filter { it.name in listOf("手續費", "對帳調整") }.map { it.fixed })
        assertEquals(
            listOf(true, true),
            services.categories.list(CategoryType.INCOME).filter { it.name in listOf("信用卡回饋", "對帳調整") }.map { it.fixed },
        )
        val stage3Accounts = services.accounts.list(includeArchived = true).filter { it.type != AccountType.POINTS }.sortedBy { it.id }
        assertEquals(listOf("錢包", "美元", "定存"), stage3Accounts.map { it.name })
        assertEquals(listOf(500L, 5_000L, 10_000L), stage3Accounts.map { it.initialBalance })
        assertEquals(listOf(AccountType.CASH, AccountType.CURRENT, AccountType.FIXED_DEPOSIT), stage3Accounts.map { it.type })
        assertEquals(5, SqlDelightTransactionRepository(database).getAll().size)
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4", "record-5"), SqlDelightTransactionRepository(database).getAll().map { it.id })
        assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), SqlDelightTransactionRepository(database).getAll().map { it.amount })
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
        assertTrue(SqlDelightPointsRecordRepository(database).getAll().isEmpty())
        assertTrue(services.points.list("account-4").isEmpty())
        services.points.add("account-4", PointsRecordType.INCREASE, 300, today)
        assertEquals(1_500L, services.points.balanceOf("account-4"))
        assertEquals(1, SqlDelightPointsRecordRepository(database).getAll().size)
    }
}
