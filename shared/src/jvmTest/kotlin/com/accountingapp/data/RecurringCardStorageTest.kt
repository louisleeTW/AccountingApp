package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The card payment of a recurring rule on the stored database (週期紀錄.md 金額與匯率, 產生規則, 帳戶或分類無法使用): the card, the consumption
 * currency, and the rate of a rule survive a restart; the first rule of a new database; the generated card expense with its reward;
 * a run that saves all records and rewards or none; and the upgrade of an installed stage-3 database (schema of commit 6876467) and of
 * a database of each earlier stage-4 schema (versions 10 to 17) with every row and the data of the earlier subtasks kept.
 */
class RecurringCardStorageTest {
    private val databaseFile = TempDatabaseFile("recurring-card")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun reopenDatabase() = AccountingDatabase(databaseFile.openDriver())

    private fun reopen() = AccountingServices(reopenDatabase(), today = { today })

    /** A new file with the services, a bank account, a reward account, a card of 1 % on the bank, and the category 餐飲. */
    private class Opened(
        val driver: SqlDriver,
        val services: AccountingServices,
        val bankId: String,
        val rewardId: String,
        val cardId: String,
        val foodId: String,
    )

    private fun openNew(rate: String? = "1"): Opened {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("活存", AccountType.CURRENT, 10_000)
        val reward = services.accounts.create("回饋活存", AccountType.CURRENT, 0)
        val card = services.cards.create(
            CardDraft("玉山", bank.id, rewardRate = rate?.let(RewardRate::parse), rewardAccountId = reward.id.takeIf { rate != null }),
        )
        val food = services.categories.add(CategoryType.EXPENSE, "訂閱")
        return Opened(driver, services, bank.id, reward.id, card.id, food.id)
    }

    private fun Opened.cardRule(
        start: CalendarDate = today,
        amount: Long = 1_000,
        currency: Currency = Currency.USD,
        rate: String? = "32.5",
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
    ) = RecurringRuleDraft(
        TransactionType.EXPENSE, amount, bankId, null, foodId, period, start, "雲端儲存",
        rate = rate?.let(ExchangeRate::parse), cardId = cardId, consumptionCurrency = currency,
    )

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsNineVersionsAboveStage3BecauseOfTheCardAndTheConsumptionCurrencyOfTheRule() {
        assertEquals(STAGE3_SCHEMA_VERSION + 9L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRuleTableOfAnUpgradedFileIsThatOfANewFileAndTheCardColumnsAreTheLastTwoWithoutADefault() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "recurring_rule"), tableColumns(migrated, "recurring_rule"))
        assertEquals(
            listOf(listOf("card_id", "TEXT", "0", "", "0"), listOf("consumption_currency", "TEXT", "0", "", "0")),
            tableColumns(migrated, "recurring_rule").takeLast(2),
        )
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database and a restart ----

    @Test
    fun theFirstCardRuleOfANewDatabaseKeepsItsCardCurrencyAndRateAfterARestartAndItsRecordsAndRewardsFollow() {
        val opened = openNew()
        assertEquals(emptyList(), opened.services.recurring.list())
        assertEquals(0L, rowCount(opened.driver, "record"))

        val saved = opened.services.recurring.create(opened.cardRule(), today)
        opened.driver.close()

        assertEquals(1, saved.generated)
        val reopened = reopen()
        val rule = reopened.recurring.get(saved.rule.id)!!
        assertEquals(opened.cardId, rule.cardId)
        assertEquals(Currency.USD, rule.consumptionCurrency)
        assertEquals(ExchangeRate.parse("32.5"), rule.rate)
        assertEquals(1_000L, rule.amount)
        assertEquals(opened.bankId, rule.accountId)
        val first = reopened.transactions.listOfCard(opened.cardId).single()
        assertEquals(325L, first.twdAmount)
        assertEquals(3L, first.reward)
        assertEquals(opened.bankId, first.accountId)
        assertTrue(first.recurring)
        assertEquals(CatchUpResult.Done(1), reopened.recurring.catchUp(CalendarDate(2026, 12, 28)))
        val records = reopened.transactions.listOfCard(opened.cardId)
        assertEquals(listOf(today, CalendarDate(2026, 12, 28)), records.map { it.date })
        val rewards = SqlDelightTransactionRepository(reopenDatabase()).getAll().filter { it.rewardForId != null }
        assertEquals(listOf(3L, 3L), rewards.map { it.amount })
        assertEquals(setOf(opened.rewardId), rewards.map { it.accountId }.toSet())
        assertEquals(650L, reopened.cardUnpaid.of(opened.cardId, today).unpaid)
    }

    @Test
    fun aRuleWithoutACardIsStoredWithNoCardAndNewTaiwanDollarsAndSurvivesARestart() {
        val opened = openNew()
        val rule = opened.services.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 120, opened.bankId, null, opened.foodId, RecurringPeriod.MONTHLY, today, "房租"), today,
        ).rule
        opened.driver.close()

        val stored = reopen().recurring.get(rule.id)!!

        assertNull(stored.cardId)
        assertEquals(Currency.TWD, stored.consumptionCurrency)
        assertNull(stored.rate)
    }

    @Test
    fun aCardRuleInNewTaiwanDollarsKeepsItsCardAndNoRateAfterARestart() {
        val opened = openNew()
        val rule = opened.services.recurring.create(opened.cardRule(amount = 1_200, currency = Currency.TWD, rate = null), today).rule
        opened.driver.close()

        val stored = reopen().recurring.get(rule.id)!!

        assertEquals(opened.cardId, stored.cardId)
        assertEquals(Currency.TWD, stored.consumptionCurrency)
        assertNull(stored.rate)
        assertEquals(1_200L, stored.amount)
    }

    @Test
    fun anEditThatChangesTheCardCurrencyAndRateIsStoredAndSurvivesARestart() {
        val opened = openNew()
        val rule = opened.services.recurring.create(opened.cardRule(start = CalendarDate(2026, 12, 5)), today).rule

        opened.services.recurring.update(
            rule.id, opened.cardRule(start = CalendarDate(2026, 12, 5), amount = 3_000, currency = Currency.JPY, rate = "0.215"), today,
        )
        opened.driver.close()

        val stored = reopen().recurring.get(rule.id)!!
        assertEquals(opened.cardId, stored.cardId)
        assertEquals(Currency.JPY, stored.consumptionCurrency)
        assertEquals(3_000L, stored.amount)
        assertEquals(ExchangeRate.parse("0.215"), stored.rate)
    }

    @Test
    fun anEditBackToTheAccountDebitStoresNoCardAndSurvivesARestart() {
        val opened = openNew()
        val rule = opened.services.recurring.create(opened.cardRule(start = CalendarDate(2026, 12, 5)), today).rule

        opened.services.recurring.update(
            rule.id,
            RecurringRuleDraft(TransactionType.EXPENSE, 500, opened.bankId, null, opened.foodId, RecurringPeriod.MONTHLY, CalendarDate(2026, 12, 5)),
            today,
        )
        opened.driver.close()

        val stored = reopen().recurring.get(rule.id)!!
        assertNull(stored.cardId)
        assertEquals(Currency.TWD, stored.consumptionCurrency)
        assertNull(stored.rate)
    }

    @Test
    fun aPointsRewardOfAGeneratedCardExpenseIsStoredAsAPointsRecordOfThePointsAccount() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("活存", AccountType.CURRENT, 10_000)
        val points = services.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val card = services.cards.create(CardDraft("哩程卡", bank.id, rewardRate = RewardRate.parse("2"), rewardAccountId = points.id))
        val food = services.categories.add(CategoryType.EXPENSE, "訂閱")
        val rule = RecurringRuleDraft(
            TransactionType.EXPENSE, 1_000, bank.id, null, food.id, RecurringPeriod.MONTHLY, today,
            rate = ExchangeRate.parse("32.5"), cardId = card.id, consumptionCurrency = Currency.USD,
        )

        services.recurring.create(rule, today)
        driver.close()

        val reopened = reopen()
        assertEquals(7L, reopened.points.balanceOf(points.id))
        val record = reopened.transactions.listOfCard(card.id).single()
        assertEquals(7L, record.reward)
    }

    // ---- the archived card and its restore, over a restart ----

    @Test
    fun theDueDatesOfTheTimeThatTheCardWasArchivedAreSkippedByTheRestoreAndTheSkipSurvivesARestart() {
        val opened = openNew()
        val rule = opened.services.recurring.create(opened.cardRule(), today).rule
        opened.services.cards.archive(opened.cardId)
        opened.driver.close()

        var clock = CalendarDate(2027, 2, 28)
        val archived = AccountingServices(reopenDatabase(), today = { clock })
        assertEquals(CatchUpResult.Done(0), archived.recurring.catchUp(clock))
        assertEquals(1, archived.transactions.listOfCard(opened.cardId).size)
        archived.cards.unarchive(opened.cardId)

        val restored = AccountingServices(reopenDatabase(), today = { clock })
        assertEquals(CalendarDate(2027, 1, 28), restored.recurring.get(rule.id)!!.lastProcessedDue)
        clock = CalendarDate(2027, 2, 27)
        assertEquals(CatchUpResult.Done(0), restored.recurring.catchUp(clock))
        clock = CalendarDate(2027, 2, 28)
        assertEquals(CatchUpResult.Done(1), restored.recurring.catchUp(clock))
        assertEquals(listOf(today, CalendarDate(2027, 2, 28)), restored.transactions.listOfCard(opened.cardId).map { it.date })
    }

    // ---- one run saves every record with its reward, or none ----

    private fun SqlDriver.refuseRewardInserts(table: String) {
        execute(
            null,
            "CREATE TRIGGER refuse_reward BEFORE INSERT ON $table WHEN NEW.reward_for_id IS NOT NULL " +
                "BEGIN SELECT RAISE(ABORT, 'the reward cannot be written'); END",
            0,
        )
    }

    @Test
    fun aRunWhoseRewardCannotBeWrittenSavesNoCardExpenseAndNoRuleChange() {
        val opened = openNew()
        val rule = opened.services.recurring.create(opened.cardRule(), today).rule
        val before = opened.services.recurring.get(rule.id)!!
        val recordsBefore = rowCount(opened.driver, "record")
        opened.driver.refuseRewardInserts("record")

        val result = opened.services.recurring.catchUp(CalendarDate(2027, 2, 28))

        assertEquals(CatchUpResult.Failed, result)
        assertEquals(recordsBefore, rowCount(opened.driver, "record"))
        assertEquals(before, opened.services.recurring.get(rule.id))
        assertEquals(1, opened.services.transactions.listOfCard(opened.cardId).size)
    }

    @Test
    fun aSaveOfARuleThatStartsTodayWhoseRewardCannotBeWrittenSavesNeitherTheRuleNorTheRecord() {
        val opened = openNew()
        opened.driver.refuseRewardInserts("record")

        assertFailsWith<Exception> { opened.services.recurring.create(opened.cardRule(), today) }

        assertEquals(emptyList(), opened.services.recurring.list())
        assertEquals(0L, rowCount(opened.driver, "record"))
    }

    @Test
    fun aRunWhosePointsRewardCannotBeWrittenSavesNoCardExpense() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("活存", AccountType.CURRENT, 10_000)
        val points = services.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val card = services.cards.create(CardDraft("哩程卡", bank.id, rewardRate = RewardRate.parse("2"), rewardAccountId = points.id))
        val food = services.categories.add(CategoryType.EXPENSE, "訂閱")
        driver.refuseRewardInserts("points_record")
        val draft = RecurringRuleDraft(
            TransactionType.EXPENSE, 1_000, bank.id, null, food.id, RecurringPeriod.MONTHLY, today,
            rate = ExchangeRate.parse("32.5"), cardId = card.id, consumptionCurrency = Currency.USD,
        )

        assertFailsWith<Exception> { services.recurring.create(draft, today) }

        assertEquals(emptyList(), services.recurring.list())
        assertEquals(0L, rowCount(driver, "record"))
        assertEquals(0L, rowCount(driver, "points_record"))
    }

    // ---- the upgrade of an installed database ----

    /**
     * Writes into the file of schema version `STAGE3_SCHEMA_VERSION + [versionsAboveStage3]` what the app of that version stored for the
     * earlier stage-4 subtasks: the fixed categories (10), a points account (11), a points record (12), a card (13), a card expense and
     * a payment (14), a manual reward on the card expense (15), a transfer fee (16), and a rule of every 30 days (17).
     */
    private fun writeDataOfVersion(driver: SqlDriver, versionsAboveStage3: Int) {
        val n = versionsAboveStage3
        if (n >= 1) ensureFixedCategoriesOnOldFile(driver, today)
        if (n >= 2) driver.execute(null, POINTS_ACCOUNT_ROW, 0)
        if (n >= 3) {
            driver.execute(
                null,
                "INSERT INTO points_record (id, account_id, type, points, date, note, origin, saved_at, created_order) " +
                    "VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)",
                0,
            )
        }
        if (n >= 4) {
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, NULL, 2000, 0)", 0)
        }
        if (n == 5) {
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD')",
                0,
            )
        }
        if (n >= 6) {
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency, reward, reward_manual) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD', 8, 1)",
                0,
            )
        }
        if (n >= 5) driver.execute(null, "INSERT INTO card_payment VALUES ('payment-1', 'card-1', 700, '2026-11-15', 'account-5', '', 1, 1764000600000)", 0)
        if (n >= 7) {
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, to_account_id, note, created_order, saved_at, fee) " +
                    "VALUES ('record-7', 'TRANSFER', '2026-11-20', 1000, 'account-1', 'account-5', '轉', 7, 1764000700000, 15)",
                0,
            )
        }
        if (n >= 8) driver.execute(null, "UPDATE recurring_rule SET period = 'EVERY_N_DAYS', interval_days = 30 WHERE id = 'rule-2'", 0)
    }

    /**
     * The upgraded file keeps every row of the stage-3 file and the data of the earlier subtasks of its version, its two rules have no
     * card and the currency TWD, and it takes a card rule with its reward that survives a restart.
     */
    private fun assertUpgradeKeepsTheDataAndTakesACardRule(versionsAboveStage3: Int?) {
        val n = versionsAboveStage3 ?: 0
        val database = if (versionsAboveStage3 == null) {
            databaseFile.createStage3Database()
            databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        } else {
            databaseFile.createFileOfStage4Version(n) { driver -> writeDataOfVersion(driver, n) }
            databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + n.toLong())
        }
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database, onlyStage3Records = n >= 5, onlyStage3Accounts = n >= 4)
        for (id in listOf("rule-1", "rule-2")) {
            val rule = services.recurring.get(id)!!
            assertNull(rule.cardId, id)
            assertEquals(Currency.TWD, rule.consumptionCurrency, id)
        }
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
        if (n >= 2) assertEquals(1_200L - if (n >= 3) 200 else 0, services.points.balanceOf("account-4"))
        if (n >= 4) assertEquals("玉山", services.cards.get("card-1")!!.name)
        if (n >= 5) assertEquals(700L, services.cardPayments.get("payment-1")!!.amount)
        if (n >= 6) {
            val record = services.transactions.get("record-6")!!
            assertEquals(8L, record.reward)
            assertTrue(record.rewardManual)
        }
        if (n >= 7) assertEquals(15L, services.transactions.get("record-7")!!.fee)
        if (n >= 8) assertEquals(30, services.recurring.get("rule-2")!!.intervalDays)

        // The app does this at every open (the fixed category 信用卡回饋 is where a cash reward is posted).
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("新活存", AccountType.CURRENT, 10_000)
        val reward = services.accounts.create("新回饋活存", AccountType.CURRENT, 0)
        val card = services.cards.create(CardDraft("新卡", bank.id, rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id))
        val food = services.categories.add(CategoryType.EXPENSE, "新訂閱")
        val rule = services.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, bank.id, null, food.id, RecurringPeriod.MONTHLY, today,
                rate = ExchangeRate.parse("32.5"), cardId = card.id, consumptionCurrency = Currency.USD,
            ),
            today,
        ).rule

        val reopened = reopen()
        val stored = reopened.recurring.get(rule.id)!!
        assertEquals(card.id, stored.cardId)
        assertEquals(Currency.USD, stored.consumptionCurrency)
        assertEquals(ExchangeRate.parse("32.5"), stored.rate)
        assertEquals(listOf(325L), reopened.transactions.listOfCard(card.id).map { it.twdAmount })
        assertEquals(listOf(3L), reopened.transactions.listOfCard(card.id).map { it.reward })
        reopened.recurring.catchUp(CalendarDate(2026, 12, 28))
        assertEquals(listOf(today, CalendarDate(2026, 12, 28)), reopened.transactions.listOfCard(card.id).map { it.date })
    }

    @Test
    fun aStage3FileKeepsEveryRowAndTheTwoRulesHaveNoCardAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(null)

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(1)

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(2)

    @Test
    fun aVersion12FileWithAPointsRecordKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(3)

    @Test
    fun aVersion13FileWithACardKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(4)

    @Test
    fun aVersion14FileWithACardExpenseAndAPaymentKeepsThemAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(5)

    @Test
    fun aVersion15FileWithAManualRewardKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(6)

    @Test
    fun aVersion16FileWithATransferFeeKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(7)

    @Test
    fun aVersion17FileWithARuleOfEveryNDaysKeepsItAndTakesACardRule() = assertUpgradeKeepsTheDataAndTakesACardRule(8)
}
