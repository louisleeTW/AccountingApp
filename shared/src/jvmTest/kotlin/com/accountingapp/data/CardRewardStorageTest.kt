package com.accountingapp.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reward of a card expense and its posting on the stored database: the first reward of a new database, the examples of
 * the specification, a restart, the unit of writes, and the upgrade of an installed stage-3 database or of a database of an
 * earlier stage-4 schema (schema of commit 6876467 for stage 3; the files of schema versions 10 to 14 for the earlier
 * stage-4 subtasks) with every row kept.
 */
class CardRewardStorageTest {
    private val databaseFile = TempDatabaseFile("card-reward")
    private val today = CalendarDate(2026, 11, 28)
    private val day = CalendarDate(2026, 11, 25)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    /** A new file with the services after the first open, a bound account, two reward accounts, and two cards. */
    private class Opened(
        val driver: SqlDriver,
        val database: AccountingDatabase,
        val services: AccountingServices,
        val bankId: String,
        val rewardId: String,
        val pointsId: String,
        val cashCardId: String,
        val pointsCardId: String,
        val foodId: String,
    )

    private fun openNew(): Opened {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val database = AccountingDatabase(driver)
        val services = AccountingServices(database, today = { today })
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("活存", AccountType.CURRENT, 10_000)
        val reward = services.accounts.create("回饋活存", AccountType.CURRENT, 1_000, minimumBalance = 900)
        val points = services.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val cashCard = services.cards.create(CardDraft("現金卡", bank.id, rewardRate = RewardRate.parse("1.5"), rewardAccountId = reward.id))
        val pointsCard = services.cards.create(CardDraft("哩程卡", bank.id, rewardRate = RewardRate.parse("2"), rewardAccountId = points.id))
        val food = services.categories.list(CategoryType.EXPENSE).first { !it.fixed }
        return Opened(driver, database, services, bank.id, reward.id, points.id, cashCard.id, pointsCard.id, food.id)
    }

    private fun reopen(): AccountingServices = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

    private fun Opened.draft(cardId: String?, amount: Long, reward: Long? = null, manual: Boolean = false, categoryId: String = foodId) =
        TransactionDraft(
            TransactionType.EXPENSE, day, amount, bankId, categoryId = categoryId, cardId = cardId, reward = reward, rewardManual = manual,
        )

    private fun AccountingServices.monthlyRecords() = monthly.transactionsIn(YearMonth(2026, 11))

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsSevenVersionsAboveStage3BecauseOfTheRewardColumnsOfTheRecordAndThePointsRecordAndTheTransferFee() {
        assertEquals(STAGE3_SCHEMA_VERSION + 7L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRecordTableAndThePointsRecordTableOfAnUpgradedFileAreThoseOfANewFile() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "record"), tableColumns(migrated, "record"))
        assertEquals(tableColumns(created, "points_record"), tableColumns(migrated, "points_record"))
        assertEquals(listOf("reward", "reward_manual", "reward_for_id", "fee"), tableColumns(migrated, "record").map { it[0] }.takeLast(4))
        assertEquals(listOf("reward_for_id"), tableColumns(migrated, "points_record").map { it[0] }.takeLast(1))
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database ----

    @Test
    fun theFirstCardExpenseOfANewDatabasePostsItsFirstCashRewardAndItsFirstPointsReward() {
        val opened = openNew()
        val services = opened.services
        assertEquals(0L, rowCount(opened.driver, "record"))
        assertEquals(0L, rowCount(opened.driver, "points_record"))

        val cash = services.transactions.add(opened.draft(opened.cashCardId, 1_234))
        val points = services.transactions.add(opened.draft(opened.pointsCardId, 1_000))

        assertEquals("transaction-1", cash.id)
        assertEquals(19L, cash.reward)
        val cashReward = services.transactions.get("transaction-2")!!
        assertEquals(cash.id, cashReward.rewardForId)
        assertEquals(19L, cashReward.amount)
        assertEquals(opened.rewardId, cashReward.accountId)
        assertEquals("transaction-3", points.id)
        assertEquals(20L, points.reward)
        val pointsReward = services.points.list(opened.pointsId).single()
        assertEquals("points-record-1", pointsReward.id)
        assertEquals(points.id, pointsReward.rewardForId)
        assertEquals(PointsRecordOrigin.CARD_REWARD, pointsReward.origin)
        assertEquals(20L, services.points.balanceOf(opened.pointsId))
        opened.driver.close()
    }

    @Test
    fun theFixedCategoryOfTheCashRewardExistsAfterTheFirstOpenAndTheRewardUsesIt() {
        val opened = openNew()

        val purchase = opened.services.transactions.add(opened.draft(opened.cashCardId, 1_000))

        val rewardCategory = opened.services.categories.list(CategoryType.INCOME).single { it.fixed && it.name == "信用卡回饋" }
        assertEquals(rewardCategory.id, opened.services.transactions.get("transaction-2")!!.categoryId)
        assertEquals(purchase.id, opened.services.transactions.get("transaction-2")!!.rewardForId)
        opened.driver.close()
    }

    // ---- the acceptance examples on the stored database ----

    @Test
    fun aCardExpenseOf1234AtTheRate1_5PercentPostsTheCashIncomeOf19AndChangingItToAccountDebitDeletesIt() {
        val opened = openNew()
        val services = opened.services
        val purchase = services.transactions.add(opened.draft(opened.cashCardId, 1_234))
        assertEquals(1_019L, services.balances.balanceOf(opened.rewardId))

        services.transactions.edit(purchase.id, opened.draft(null, 1_234))

        assertEquals(0L, rowCountWhere(opened.driver, "record", "reward_for_id IS NOT NULL"))
        assertEquals(1_000L, services.balances.balanceOf(opened.rewardId))
        assertEquals(8_766L, services.balances.balanceOf(opened.bankId))
        opened.driver.close()
    }

    @Test
    fun aChangeToCardBWithAPointsRewardPostsTheFormValueAsAnIncreaseOnThePointsAccountOfCardB() {
        val opened = openNew()
        val services = opened.services
        val purchase = services.transactions.add(opened.draft(opened.cashCardId, 1_000))

        services.transactions.edit(purchase.id, opened.draft(opened.pointsCardId, 1_000, reward = 33, manual = true))
        val reopened = reopen()

        assertEquals(0L, rowCountWhere(opened.driver, "record", "reward_for_id IS NOT NULL"))
        val posted = reopened.points.list(opened.pointsId).single()
        assertEquals(33L, posted.points)
        assertEquals(PointsRecordType.INCREASE, posted.type)
        assertEquals(PointsRecordOrigin.CARD_REWARD, posted.origin)
        assertEquals(purchase.id, posted.rewardForId)
        assertEquals(33L, reopened.transactions.get(purchase.id)!!.reward)
        assertTrue(reopened.transactions.get(purchase.id)!!.rewardManual)
        opened.driver.close()
    }

    @Test
    fun aChangeOfTheRewardOfAPurchaseWhosePointsAccountIsArchivedChangesTheRewardRecordAndThePointsBalanceInTheStoredDatabase() {
        val opened = openNew()
        val services = opened.services
        val purchase = services.transactions.add(opened.draft(opened.pointsCardId, 1_000))
        services.cards.archive(opened.pointsCardId)
        services.accounts.archive(opened.pointsId)

        services.transactions.edit(purchase.id, opened.draft(opened.pointsCardId, 1_000, reward = 25, manual = true))
        val reopened = reopen()

        assertEquals(25L, reopened.points.list(opened.pointsId).single().points)
        assertEquals(25L, reopened.points.balanceOf(opened.pointsId))
        reopened.transactions.delete(purchase.id)
        assertEquals(0L, reopen().points.balanceOf(opened.pointsId))
        assertTrue(reopen().points.list(opened.pointsId).isEmpty())
        opened.driver.close()
    }

    @Test
    fun anEditAndADeleteOfAStoredPostedCashRewardAloneAreRefusedAndTheRowsStay() {
        val opened = openNew()
        val services = opened.services
        val purchase = services.transactions.add(opened.draft(opened.cashCardId, 1_000))
        val posted = services.transactions.get("transaction-2")!!

        val edit = errorOf {
            services.transactions.edit(posted.id, TransactionDraft(TransactionType.INCOME, day, 99, opened.rewardId, categoryId = posted.categoryId))
        }
        val delete = errorOf { services.transactions.delete(posted.id) }

        assertEquals(DomainError.RewardRecordLocked, edit)
        assertEquals(DomainError.RewardRecordLocked, delete)
        assertEquals(posted, reopen().transactions.get(posted.id))
        assertEquals(purchase.id, reopen().transactions.get(posted.id)!!.rewardForId)
        opened.driver.close()
    }

    @Test
    fun anEditAndADeleteOfAStoredPostedPointsRewardAloneAreRefusedAndTheRowStays() {
        val opened = openNew()
        val services = opened.services
        services.transactions.add(opened.draft(opened.pointsCardId, 1_000))
        val posted = services.points.list(opened.pointsId).single()

        val edit = errorOf { services.points.update(opened.pointsId, posted.id, 99, day) }
        val delete = errorOf { services.points.delete(opened.pointsId, posted.id) }

        assertEquals(DomainError.PointsRecordNotManual, edit)
        assertEquals(DomainError.PointsRecordNotManual, delete)
        assertEquals(posted, reopen().points.list(opened.pointsId).single())
        opened.driver.close()
    }

    @Test
    fun aDeleteOfAStoredPurchaseDeletesItsCashRewardAndItsPointsReward() {
        val opened = openNew()
        val services = opened.services
        val cash = services.transactions.add(opened.draft(opened.cashCardId, 1_000))
        val points = services.transactions.add(opened.draft(opened.pointsCardId, 1_000))

        services.transactions.delete(cash.id)
        services.transactions.delete(points.id)

        assertEquals(0L, rowCount(opened.driver, "record"))
        assertEquals(0L, rowCount(opened.driver, "points_record"))
        assertEquals(1_000L, services.balances.balanceOf(opened.rewardId))
        opened.driver.close()
    }

    // ---- the values are stored, and the next ids follow after a restart ----

    @Test
    fun theRewardTheManualMarkAndTheLinksOfAPurchaseAndItsPostedRewardsSurviveARestart() {
        val opened = openNew()
        val services = opened.services
        val calculated = services.transactions.add(opened.draft(opened.cashCardId, 1_000))
        val manual = services.transactions.add(opened.draft(opened.pointsCardId, 1_000, reward = 7, manual = true))
        val zero = services.transactions.add(opened.draft(opened.cashCardId, 1_000, reward = 0, manual = true))
        val plain = services.transactions.add(opened.draft(null, 1_000))
        opened.driver.close()

        val reopened = reopen()

        assertEquals(calculated, reopened.transactions.get(calculated.id))
        assertEquals(15L, reopened.transactions.get(calculated.id)!!.reward)
        assertFalse(reopened.transactions.get(calculated.id)!!.rewardManual)
        assertEquals(7L, reopened.transactions.get(manual.id)!!.reward)
        assertTrue(reopened.transactions.get(manual.id)!!.rewardManual)
        assertEquals(0L, reopened.transactions.get(zero.id)!!.reward)
        assertTrue(reopened.transactions.get(zero.id)!!.rewardManual)
        assertEquals(plain, reopened.transactions.get(plain.id))
        assertNull(reopened.transactions.get(plain.id)!!.rewardForId)
        assertEquals(calculated.id, reopened.transactions.get("transaction-2")!!.rewardForId)
        assertEquals(manual.id, reopened.points.list(opened.pointsId).single().rewardForId)
    }

    @Test
    fun anEditAndADeleteAfterARestartChangeAndDeleteThePostedRewardsAndLeaveNoRowWithoutItsPurchase() {
        val opened = openNew()
        val plainCard = opened.services.cards.create(CardDraft("無回饋卡", opened.bankId))
        val e1 = opened.services.transactions.add(opened.draft(opened.cashCardId, 1_234))
        val e2 = opened.services.transactions.add(opened.draft(opened.pointsCardId, 630, reward = 8, manual = true))
        val e3 = opened.services.transactions.add(opened.draft(plainCard.id, 1_000))
        opened.driver.close()

        val first = reopen()
        assertEquals(19L, first.transactions.get(e1.id)!!.reward)
        assertFalse(first.transactions.get(e1.id)!!.rewardManual)
        assertEquals(8L, first.transactions.get(e2.id)!!.reward)
        assertTrue(first.transactions.get(e2.id)!!.rewardManual)
        assertEquals(0L, first.transactions.get(e3.id)!!.reward)
        assertFalse(first.transactions.get(e3.id)!!.rewardManual)
        assertEquals(1_019L, first.balances.balanceOf(opened.rewardId))
        assertEquals(8L, first.points.balanceOf(opened.pointsId))

        val edited = first.transactions.edit(e1.id, opened.draft(opened.cashCardId, 1_234, reward = 22, manual = true))
        first.transactions.delete(e2.id)
        val second = reopen()
        val driver = databaseFile.openDriver()

        assertEquals(edited, second.transactions.get(e1.id))
        assertEquals(22L, second.transactions.get(e1.id)!!.reward)
        assertTrue(second.transactions.get(e1.id)!!.rewardManual)
        assertNull(second.transactions.get(e2.id))
        assertEquals(1L, rowCountWhere(driver, "record", "reward_for_id IS NOT NULL"))
        assertEquals(1L, rowCountWhere(driver, "record", "reward_for_id = '${e1.id}' AND amount = 22"))
        assertEquals(1_022L, second.balances.balanceOf(opened.rewardId))
        assertTrue(second.points.list(opened.pointsId).isEmpty())
        assertEquals(0L, second.points.balanceOf(opened.pointsId))
        assertEquals(0L, rowCount(driver, "points_record"))
        assertEquals(0L, rowCountWhere(driver, "record", "reward_for_id IS NOT NULL AND reward_for_id NOT IN (SELECT id FROM record)"))
        assertEquals(3L, rowCount(driver, "record"))
        driver.close()
    }

    @Test
    fun theNextIdsOfRecordsAndPointsRecordsFollowThePostedRewardsAfterARestart() {
        val opened = openNew()
        opened.services.transactions.add(opened.draft(opened.cashCardId, 1_000))
        opened.services.transactions.add(opened.draft(opened.pointsCardId, 1_000))
        opened.driver.close()

        val reopened = reopen()
        val next = reopened.transactions.add(opened.draft(opened.pointsCardId, 2_000))
        val manual = reopened.points.add(opened.pointsId, PointsRecordType.INCREASE, 5, day)

        assertEquals("transaction-4", next.id)
        assertEquals("points-record-2", reopened.points.list(opened.pointsId).first { it.rewardForId == next.id }.id)
        assertEquals("points-record-3", manual.id)
        assertEquals(65L, reopened.points.balanceOf(opened.pointsId))
    }

    // ---- one unit of writes ----

    /** The database refuses each new or changed points record, as a full disk would. */
    private fun SqlDriver.refusePointsRecordWrites() {
        execute(null, "CREATE TRIGGER refuse_points_insert BEFORE INSERT ON points_record BEGIN SELECT RAISE(ABORT, 'The disk is full.'); END", 0)
        execute(null, "CREATE TRIGGER refuse_points_update BEFORE UPDATE ON points_record BEGIN SELECT RAISE(ABORT, 'The disk is full.'); END", 0)
    }

    @Test
    fun aSaveWhoseRewardCannotBeStoredLeavesNoPurchaseInTheDatabase() {
        val opened = openNew()
        opened.driver.refusePointsRecordWrites()

        assertFailsWith<Exception> { opened.services.transactions.add(opened.draft(opened.pointsCardId, 1_000)) }

        assertEquals(0L, rowCount(opened.driver, "record"))
        assertEquals(0L, rowCount(opened.driver, "points_record"))
        opened.driver.close()
    }

    @Test
    fun anEditWhoseRewardCannotBeStoredKeepsThePurchaseAndItsRewardAsTheyWere() {
        val opened = openNew()
        val purchase = opened.services.transactions.add(opened.draft(opened.pointsCardId, 1_000))
        opened.driver.refusePointsRecordWrites()

        assertFailsWith<Exception> { opened.services.transactions.edit(purchase.id, opened.draft(opened.pointsCardId, 3_000)) }

        assertEquals(purchase, opened.services.transactions.get(purchase.id))
        assertEquals(20L, opened.services.points.list(opened.pointsId).single().points)
        opened.driver.close()
    }

    @Test
    fun aDeleteWhoseRecordCannotBeDeletedKeepsThePurchaseAndItsReward() {
        val opened = openNew()
        val purchase = opened.services.transactions.add(opened.draft(opened.pointsCardId, 1_000))
        // The reward is deleted first and succeeds; the delete of the record fails, so only the rollback keeps the reward.
        opened.driver.execute(null, "CREATE TRIGGER refuse_record_delete BEFORE DELETE ON record BEGIN SELECT RAISE(ABORT, 'The disk is full.'); END", 0)

        assertFailsWith<Exception> { opened.services.transactions.delete(purchase.id) }

        assertEquals(purchase, opened.services.transactions.get(purchase.id))
        assertEquals(20L, opened.services.points.list(opened.pointsId).single().points)
        opened.driver.close()
    }

    @Test
    fun aCashRewardThatCannotBeStoredLeavesNoPurchaseEither() {
        val opened = openNew()
        opened.driver.execute(
            null, "CREATE TRIGGER refuse_cash_reward BEFORE INSERT ON record WHEN NEW.reward_for_id IS NOT NULL BEGIN SELECT RAISE(ABORT, 'The disk is full.'); END", 0,
        )

        assertFailsWith<Exception> { opened.services.transactions.add(opened.draft(opened.cashCardId, 1_000)) }

        assertEquals(0L, rowCount(opened.driver, "record"))
        opened.driver.close()
    }

    // ---- the upgrade of an installed database ----

    private fun assertEveryOldRecordHasNoReward(services: AccountingServices) {
        for (id in listOf("record-1", "record-2", "record-3", "record-4", "record-5")) {
            val record = services.transactions.get(id)!!
            assertEquals(0L, record.reward, id)
            assertFalse(record.rewardManual, id)
            assertNull(record.rewardForId, id)
            assertFalse(record.isPostedReward, id)
        }
        assertEquals(2_770, services.balances.balanceOf("account-1"))
        assertEquals(5_290, services.balances.balanceOf("account-2"))
    }

    /** The upgraded file takes a card with a rate on a stage-3 account, a card expense, and the posted reward, read back after a restart. */
    private fun takeACashRewardOnAStage3Account(services: AccountingServices) {
        services.categories.ensureFixedCategories()
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 5_000)
        val card = services.cards.create(CardDraft("玉山", bound.id, rewardRate = RewardRate.parse("1.5"), rewardAccountId = "account-1"))
        val purchase = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 1_000, bound.id, categoryId = "category-1", cardId = card.id),
        )

        val reopened = reopen()

        assertEquals(15L, reopened.transactions.get(purchase.id)!!.reward)
        val posted = reopened.monthlyRecords().single { it.rewardForId == purchase.id }
        assertEquals("account-1", posted.accountId)
        assertEquals(15L, posted.amount)
        assertEquals(2_785L, reopened.balances.balanceOf("account-1"))
        assertEquals(5_000L, reopened.balances.balanceOf(bound.id))
    }

    @Test
    fun aStage3FileKeepsEveryRowWithNoRewardAfterTheUpgradeAndTakesACashReward() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database, onlyStage3Records = true)
        assertEveryOldRecordHasNoReward(services)
        takeACashRewardOnAStage3Account(services)
    }

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesACashReward() {
        databaseFile.createFileOfStage4Version(1) { driver ->
            AccountingServices(AccountingDatabase(driver), today = { today }).categories.ensureFixedCategories()
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        assertStage3RowsKept(services, database, onlyStage3Records = true)
        assertEveryOldRecordHasNoReward(services)
        takeACashRewardOnAStage3Account(services)
    }

    @Test
    fun aVersion12FileWithAManualPointsRecordKeepsItAsAManualRecordWithoutALinkAndTheNextPostedRewardFollowsIt() {
        databaseFile.createFileOfStage4Version(3) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO points_record VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 3L)
        val services = AccountingServices(database, today = { today })

        val old = services.points.list("account-4").single()
        assertEquals(PointsRecordOrigin.MANUAL, old.origin)
        assertNull(old.rewardForId)
        assertEquals(1_000L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database, onlyStage3Records = true)
        assertEveryOldRecordHasNoReward(services)

        services.categories.ensureFixedCategories()
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 5_000)
        val card = services.cards.create(CardDraft("哩程卡", bound.id, rewardRate = RewardRate.parse("2"), rewardAccountId = "account-4"))
        val purchase = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 1_000, bound.id, categoryId = "category-1", cardId = card.id),
        )

        val reopened = reopen()
        val posted = reopened.points.list("account-4").first { it.rewardForId == purchase.id }
        assertEquals("points-record-2", posted.id)
        assertEquals(20L, posted.points)
        assertEquals(1_020L, reopened.points.balanceOf("account-4"))
        assertNull(reopened.points.list("account-4").first { it.id == "points-record-1" }.rewardForId)
    }

    @Test
    fun aVersion14FileWithACardRecordAndAPaymentKeepsThemWithNoRewardAndTheCardRecordTakesAPointsReward() {
        databaseFile.createFileOfStage4Version(5) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, 'account-4', 2000, 0)", 0)
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD')",
                0,
            )
            driver.execute(null, "INSERT INTO card_payment VALUES ('payment-1', 'card-1', 700, '2026-11-15', 'account-5', '', 1, 1764000600000)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 5L)
        val services = AccountingServices(database, today = { today })

        val record = services.transactions.get("record-6")!!
        assertEquals("card-1", record.cardId)
        assertEquals(500L, record.amount)
        assertEquals(0L, record.reward)
        assertFalse(record.rewardManual)
        assertNull(record.rewardForId)
        assertEquals(700L, services.cardPayments.get("payment-1")!!.amount)
        assertEquals(1_800L, services.cardUnpaid.of("card-1", today).unpaid)
        assertEquals(150, services.cards.get("card-1")!!.rewardRate!!.hundredths)
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertEveryOldRecordHasNoReward(services)

        services.categories.ensureFixedCategories()
        val draft = TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 12), 500, "account-5", categoryId = "category-1", cardId = "card-1")
        // An edit that carries no reward value shows the saved reward (0 here): it posts nothing.
        assertEquals(0L, services.transactions.edit("record-6", draft).reward)
        assertTrue(services.points.list("account-4").isEmpty())
        // The form gives the value that 重新計算 shows (500 x 1.5% = 8); the card record takes it as a points reward.
        val edited = services.transactions.edit("record-6", draft.copy(reward = 8))

        assertEquals(8L, edited.reward)
        val reopened = reopen()
        val posted = reopened.points.list("account-4").single()
        assertEquals("record-6", posted.rewardForId)
        assertEquals(8L, posted.points)
        assertEquals(CalendarDate(2026, 11, 12), posted.date)
        assertEquals(1_208L, reopened.points.balanceOf("account-4"))
        assertEquals(1_800L, reopened.cardUnpaid.of("card-1", today).unpaid)
    }
}

/** The number of rows of [table] that satisfy [condition] (written by the test, never by a user). */
private fun rowCountWhere(driver: SqlDriver, table: String, condition: String): Long =
    driver.executeQuery(
        null, "SELECT COUNT(*) FROM $table WHERE $condition",
        { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        0,
    ).value
