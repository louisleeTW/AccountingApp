package com.accountingapp.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardRepositoryContract
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.card.errorOf
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.CardFormModel
import com.accountingapp.presentation.CardSaveOutcome
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The SQLDelight card repository passes the same contract as the in-memory one. */
class SqlDelightCardRepositoryTest : CardRepositoryContract() {
    override fun newRepository(): CardRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightCardRepository(AccountingDatabase(driver))
    }
}

/**
 * Cards are stored, survive a restart, and an installed database of stage 3 or of an earlier stage-4 schema opens after
 * the upgrade with every row kept (schema of commit 6876467 for stage 3; the files of schema versions 10, 11 and 12 for
 * the earlier stage-4 subtasks).
 */
class CardStorageTest {
    private val databaseFile = TempDatabaseFile("card")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun tableColumns(driver: SqlDriver, table: String): List<List<String>> =
        driver.executeQuery(
            null, "PRAGMA table_info($table)",
            { cursor ->
                val rows = mutableListOf<List<String>>()
                while (cursor.next().value) {
                    // name, type, notnull, default value, primary key
                    rows += listOf(cursor.getString(1)!!, cursor.getString(2)!!, cursor.getLong(3)!!.toString(), cursor.getString(4).orEmpty(), cursor.getLong(5)!!.toString())
                }
                QueryResult.Value(rows)
            },
            0,
        ).value

    private fun rowCount(driver: SqlDriver, table: String): Long =
        driver.executeQuery(
            null, "SELECT COUNT(*) FROM $table",
            { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
            0,
        ).value

    @Test
    fun theCurrentSchemaIsFourVersionsAboveStage3BecauseOfTheFixedCategoryThePointsColumnsThePointsRecordsAndTheCards() {
        assertEquals(STAGE3_SCHEMA_VERSION + 4L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theCardTableOfAnUpgradedFileIsTheCardTableOfANewFile() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "card"), tableColumns(migrated, "card"))
        assertEquals(
            listOf("id", "name", "bound_account_id", "closing_day", "due_day", "reward_rate", "reward_account_id", "initial_unpaid", "archived"),
            tableColumns(migrated, "card").map { it[0] },
        )
        migrated.close()
        created.close()
    }

    @Test
    fun theFirstOpenOfANewDatabaseHasNoCardAndAFirstCardCanBeSaved() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        assertTrue(services.cards.list(includeArchived = true).isEmpty())
        assertEquals(0L, rowCount(driver, "card"))
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)

        val card = services.cards.create(CardDraft("玉山", bound.id))

        assertEquals("card-1", card.id)
        assertEquals(card, services.cards.get("card-1"))
        driver.close()
    }

    @Test
    fun aCardWithEveryFieldSavedByTheFormSurvivesARestartWithItsValues() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val bound = first.accounts.create("活存 A", AccountType.CURRENT, 0)
        val reward = first.accounts.create("點數 B", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        val form = CardFormModel(first.cards, first.accounts)
        form.open()
        form.finishOptionsRead(form.readOptions())
        form.setName("玉山")
        form.selectBoundAccount(bound.id)
        form.setClosingDay("31")
        form.setRewardRate("1.5")
        form.selectRewardAccount(reward.id)
        form.setInitialUnpaid("2000")
        val request = assertNotNull(form.beginSave())
        val outcome = form.finishSave(form.performSave(request))
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(CardSaveOutcome.Saved("新增成功，信用卡(玉山)已建立。"), outcome)
        val card = second.cards.list().single()
        assertEquals(
            Card(
                id = card.id,
                name = "玉山",
                boundAccountId = bound.id,
                closingDay = 31,
                dueDay = null,
                rewardRate = RewardRate.parse("1.5"),
                rewardAccountId = reward.id,
                initialUnpaid = 2_000,
                archived = false,
            ),
            card,
        )
        assertEquals(150, card.rewardRate!!.hundredths)
        assertEquals("點數 B", second.accounts.get(card.rewardAccountId!!)!!.name)
    }

    @Test
    fun theEditedValuesAndTheArchivedStateOfACardSurviveARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val bound = first.accounts.create("活存 A", AccountType.CURRENT, 0)
        val other = first.accounts.create("活存 C", AccountType.CURRENT, 0)
        val keep = first.cards.create(CardDraft("卡A", bound.id, closingDay = 5, dueDay = 20))
        val gone = first.cards.create(CardDraft("卡B", bound.id))
        first.cards.update(keep.id, CardDraft("卡A2", other.id, closingDay = 6, dueDay = 21, initialUnpaid = 77))
        first.cards.archive(gone.id)
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(
            Card(keep.id, "卡A2", other.id, 6, 21, null, null, 77, false),
            second.cards.get(keep.id),
        )
        assertEquals(true, second.cards.get(gone.id)!!.archived)
        assertEquals(listOf("卡A2"), second.cards.list().map { it.name })
        assertEquals(listOf("卡A2", "卡B"), second.cards.list(includeArchived = true).map { it.name })
    }

    @Test
    fun theIdOfANewCardContinuesAfterTheStoredOnesAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val bound = first.accounts.create("活存 A", AccountType.CURRENT, 0)
        first.cards.create(CardDraft("卡A", bound.id))
        first.cards.create(CardDraft("卡B", bound.id))
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals("card-3", second.cards.create(CardDraft("卡C", bound.id)).id)
    }

    @Test
    fun theArchiveBlockOfAnAccountWorksOnTheStoredCardsAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver), today = { today })
        val bound = first.accounts.create("活存 A", AccountType.CURRENT, 0)
        val reward = first.accounts.create("點數 B", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val card = first.cards.create(CardDraft("玉山", bound.id, rewardRate = RewardRate.parse("1.5"), rewardAccountId = reward.id))
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })
        val list = AccountListModel(second.accounts, second.balances)

        assertEquals(DomainError.AccountUsedByCard, errorOf { second.accounts.archive(bound.id) })
        assertEquals(DomainError.AccountUsedByCard, errorOf { second.accounts.archive(reward.id) })
        assertEquals(
            ActionOutcome.Failure("封存失敗，此帳戶(活存 A)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。"),
            list.archive(bound.id),
        )
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(現金)已封存。"), list.archive(cash.id))
        second.cards.archive(card.id)
        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存 A)已封存。"), list.archive(bound.id))
        assertEquals(DomainError.CardBoundAccountArchived, errorOf { second.cards.unarchive(card.id) })
    }

    @Test
    fun aCardWhoseRewardAccountIsArchivedIsNotRestoredInTheStoredDatabase() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)
        val reward = services.accounts.create("點數 B", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        val card = services.cards.create(CardDraft("玉山", bound.id, rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id))
        services.cards.archive(card.id)
        services.accounts.archive(reward.id)

        assertEquals(DomainError.CardRewardAccountArchived, errorOf { services.cards.unarchive(card.id) })
        assertEquals(true, services.cards.get(card.id)!!.archived)
        services.accounts.unarchive(reward.id)
        assertEquals(false, services.cards.unarchive(card.id).archived)
        driver.close()
    }

    // ---- the upgrade of an installed database ----

    private fun assertStage3RowsKept(services: AccountingServices, database: AccountingDatabase) {
        val stage3Accounts = services.accounts.list(includeArchived = true).filter { it.type != AccountType.POINTS }.sortedBy { it.id }
        assertEquals(listOf("錢包", "美元", "定存"), stage3Accounts.map { it.name })
        assertEquals(listOf(500L, 5_000L, 10_000L), stage3Accounts.map { it.initialBalance })
        assertEquals(listOf(AccountType.CASH, AccountType.CURRENT, AccountType.FIXED_DEPOSIT), stage3Accounts.map { it.type })
        // The fixed categories of a later schema rename or add categories, so only the ids and the names that stay are fixed here.
        val categories = SqlDelightCategoryRepository(database).getAll().associateBy { it.id }
        assertEquals(listOf("餐飲", "薪資", "交通"), listOf("category-1", "category-2", "category-5").map { categories.getValue(it).name })
        assertTrue(listOf("category-3", "category-4").all { it in categories })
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
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
    }

    @Test
    fun aStage3FileKeepsEveryRowAfterTheUpgradeAndGetsAnEmptyCardTable() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertEquals(
            listOf("餐飲", "薪資", " 手續費 ", "手續費", "交通"),
            SqlDelightCategoryRepository(database).getAll().sortedBy { it.id }.map { it.name },
        )
        assertTrue(services.cards.list(includeArchived = true).isEmpty())
        assertTrue(SqlDelightCardRepository(database).getAll().isEmpty())
    }

    @Test
    fun aCardCanBeAddedToAnUpgradedStage3FileAndSurvivesARestartWithTheStage3RowsAround() {
        databaseFile.createStage3Database()
        val upgraded = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })
        val cash = upgraded.accounts.get("account-1")!!
        val deposit = upgraded.accounts.get("account-3")!!
        val bound = upgraded.accounts.create("活存 A", AccountType.CURRENT, 0)
        val card = upgraded.cards.create(
            CardDraft("玉山", bound.id, closingDay = 31, rewardRate = RewardRate.parse("0.5"), rewardAccountId = cash.id, initialUnpaid = 2_000),
        )
        assertEquals(DomainError.AccountUsedByCard, errorOf { upgraded.accounts.archive(cash.id) })
        assertEquals(true, deposit.archived)

        val reopened = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

        assertEquals(card, reopened.cards.get(card.id))
        assertEquals(500L, reopened.accounts.get("account-1")!!.initialBalance)
        assertEquals(5, SqlDelightTransactionRepository(AccountingDatabase(databaseFile.openDriver())).getAll().size)
    }

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesACard() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the fixed-category subtask left it: schema version 10, the fixed categories ensured.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 1L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 1}", 0)
        AccountingServices(AccountingDatabase(driver), today = { today }).categories.ensureFixedCategories()
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        assertEquals(listOf(true, true, false, false), services.categories.list(CategoryType.EXPENSE).map { it.fixed })
        assertStage3RowsKept(services, database)
        assertTrue(services.cards.list(includeArchived = true).isEmpty())
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)
        assertEquals("玉山", services.cards.create(CardDraft("玉山", bound.id)).name)
    }

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTheAccountCanBeTheRewardAccountOfACard() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the points-account-form subtask left it: schema version 11, a points account stored.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 2L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 2}", 0)
        driver.execute(null, "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)", 0)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        val points = services.accounts.get("account-4")!!
        assertEquals("哩", points.pointsUnit)
        assertEquals(1_200L, points.initialPoints)
        assertStage3RowsKept(services, database)
        assertTrue(services.cards.list(includeArchived = true).isEmpty())
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)
        val card = services.cards.create(CardDraft("玉山", bound.id, rewardRate = RewardRate.parse("1"), rewardAccountId = points.id))
        assertEquals(DomainError.AccountUsedByCard, errorOf { services.accounts.archive(points.id) })
        assertEquals(points.id, services.cards.get(card.id)!!.rewardAccountId)
    }

    @Test
    fun aVersion12FileWithPointsRecordsKeepsThemAndTakesACardAndTheBalanceIsKept() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        // The file as the app of the points-records subtask left it: schema version 12, a points account and a record.
        AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + 3L)
        driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + 3}", 0)
        driver.execute(null, "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)", 0)
        driver.execute(null, "INSERT INTO points_record VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)", 0)
        driver.close()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 3L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_000L, services.points.balanceOf("account-4"))
        assertEquals(1, SqlDelightPointsRecordRepository(database).getAll().size)
        assertStage3RowsKept(services, database)
        assertTrue(services.cards.list(includeArchived = true).isEmpty())
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)
        val card = services.cards.create(CardDraft("玉山", bound.id, rewardRate = RewardRate.parse("1"), rewardAccountId = "account-4"))
        services.points.add("account-4", PointsRecordType.INCREASE, 100, today)
        assertEquals(1_100L, services.points.balanceOf("account-4"))
        assertNull(services.cards.get(card.id)!!.closingDay)
    }
}
