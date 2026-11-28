package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fee of a transfer rule on the stored database (週期紀錄.md 金額與匯率, 產生規則; 週期紀錄-新增編輯.md 欄位說明 手續費; decisions D-97, D-98):
 * the fee and the rate of a rule survive a restart, the first rule of a new database, the transfer that a restart-proof rule generates, a
 * refused save, and the upgrade of an installed stage-3 database (schema of commit 6876467) and of a database of each earlier stage-4
 * schema (versions 10 to 18) with every row and the data of the earlier subtasks kept.
 */
class RecurringFeeStorageTest {
    private val databaseFile = TempDatabaseFile("recurring-fee")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun reopenDatabase() = AccountingDatabase(databaseFile.openDriver())

    private fun reopen() = AccountingServices(reopenDatabase(), today = { today })

    private class Opened(val driver: SqlDriver, val services: AccountingServices)

    private fun openNew(): Opened {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        return Opened(driver, services)
    }

    private fun allRecords() = SqlDelightTransactionRepository(reopenDatabase()).getAll()

    private fun AccountingServices.twd(name: String, balance: Long): Account = accounts.create(name, AccountType.CURRENT, balance)

    private fun AccountingServices.usd(name: String, balance: Long): Account =
        accounts.create(name, AccountType.CURRENT, balance, currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"))

    private fun transferRule(
        from: Account,
        to: Account,
        amount: Long,
        fee: Long,
        rate: String? = null,
        amountIn: Long? = null,
        start: CalendarDate = today,
    ) = RecurringRuleDraft(
        TransactionType.TRANSFER, amount, from.id, to.id, null, RecurringPeriod.MONTHLY, start, "定期轉帳",
        rate = rate?.let(ExchangeRate::parse), amountIn = amountIn, fee = fee,
    )

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsTenVersionsAboveStage3BecauseOfTheFeeColumnOfTheRule() {
        assertEquals(STAGE3_SCHEMA_VERSION + 10L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRuleTableOfAnUpgradedFileIsThatOfANewFileAndTheFeeColumnIsTheLastOneNotNullWithTheDefault0() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "recurring_rule"), tableColumns(migrated, "recurring_rule"))
        assertEquals(listOf("fee", "INTEGER", "1", "0", "0"), tableColumns(migrated, "recurring_rule").last())
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database and a restart ----

    @Test
    fun theFirstTransferRuleOfANewDatabaseKeepsItsFeeAfterARestartAndItsTransferLowersTheSourceBy10030() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val cash = opened.services.twd("現金", 2_000)
        assertEquals(emptyList(), opened.services.recurring.list())
        assertEquals(0L, rowCount(opened.driver, "record"))

        val saved = opened.services.recurring.create(transferRule(bank, cash, 10_000, fee = 30), today)
        opened.driver.close()

        assertEquals(1, saved.generated)
        assertEquals("recurring-1", saved.rule.id)
        val reopened = reopen()
        assertEquals(30L, reopened.recurring.get("recurring-1")!!.fee)
        assertEquals(10_000L, reopened.recurring.get("recurring-1")!!.amount)
        val record = reopened.transactions.get("transaction-1")!!
        assertEquals(30L, record.fee)
        assertEquals(10_000L, record.amount)
        assertTrue(record.recurring)
        assertEquals(50_000L - 10_030L, reopened.balances.balanceOf(bank.id))
        assertEquals(2_000L + 10_000L, reopened.balances.balanceOf(cash.id))
    }

    @Test
    fun theRuleFeeOfARestartedDatabaseIsCopiedIntoTheNextTransfer() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val cash = opened.services.twd("現金", 2_000)
        opened.services.recurring.create(transferRule(bank, cash, 10_000, fee = 30), today)
        opened.driver.close()

        val reopened = reopen()
        assertEquals(CatchUpResult.Done(1), reopened.recurring.catchUp(CalendarDate(2026, 12, 28)))

        assertEquals(listOf(30L, 30L), allRecords().sortedBy { it.date }.map { it.fee })
        assertEquals(50_000L - 2 * 10_030L, reopened.balances.balanceOf(bank.id))
    }

    @Test
    fun aRuleWithoutAFeeIsStoredWithTheFee0AndTheColumnHoldsTheZero() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val cash = opened.services.twd("現金", 2_000)

        opened.services.recurring.create(transferRule(bank, cash, 1_000, fee = 0, start = CalendarDate(2026, 12, 5)), today)

        assertEquals(0L, reopen().recurring.get("recurring-1")!!.fee)
        assertEquals(1L, rowCountWhere(opened.driver, "recurring_rule", "fee = 0"))
        opened.driver.close()
    }

    @Test
    fun anExpenseRuleIsStoredWithTheFee0EvenWhenTheDraftHoldsAFee() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val food = opened.services.categories.add(CategoryType.EXPENSE, "訂閱")

        opened.services.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 100, bank.id, null, food.id, RecurringPeriod.MONTHLY, CalendarDate(2026, 12, 5), fee = 30),
            today,
        )
        opened.driver.close()

        assertEquals(0L, reopen().recurring.get("recurring-1")!!.fee)
    }

    @Test
    fun aRuleBetweenTwoUsdAccountsKeepsItsFeeInCentsAndItsRateAfterARestartAndItsTransferCopiesBoth() {
        val opened = openNew()
        val usd = opened.services.usd("美元", 100_000)
        val savings = opened.services.usd("美元儲蓄", 0)

        opened.services.recurring.create(transferRule(usd, savings, 10_000, fee = 100, rate = "31.8"), today)
        opened.driver.close()

        val reopened = reopen()
        val rule = reopened.recurring.get("recurring-1")!!
        assertEquals(100L, rule.fee)
        assertEquals(ExchangeRate.parse("31.8"), rule.rate)
        assertNull(rule.amountIn)
        val record = reopened.transactions.get("transaction-1")!!
        assertEquals(100L, record.fee)
        assertEquals(ExchangeRate.parse("31.8"), record.rate)
        assertEquals(100_000L - 10_100L, reopened.balances.balanceOf(usd.id))
    }

    @Test
    fun aRuleBetweenTwoUsdAccountsWithAFeeAndNoRateIsRefusedAndStoresNothing() {
        val opened = openNew()
        val usd = opened.services.usd("美元", 100_000)
        val savings = opened.services.usd("美元儲蓄", 0)

        val error = errorOf { opened.services.recurring.create(transferRule(usd, savings, 10_000, fee = 100), today) }

        assertEquals(DomainError.RecordRateRequired, error)
        assertEquals(0L, rowCount(opened.driver, "recurring_rule"))
        assertEquals(0L, rowCount(opened.driver, "record"))
        opened.driver.close()
    }

    @Test
    fun aFeeAboveTheLimitIsRefusedAndTheLimitItselfIsStored() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val cash = opened.services.twd("現金", 2_000)

        val error = errorOf { opened.services.recurring.create(transferRule(bank, cash, 1_000, fee = 1_000_000_000), today) }
        assertEquals(DomainError.FeeOutOfRange, error)
        assertEquals(0L, rowCount(opened.driver, "recurring_rule"))
        opened.services.recurring.create(transferRule(bank, cash, 1_000, fee = 999_999_999, start = CalendarDate(2026, 12, 5)), today)
        opened.driver.close()

        assertEquals(999_999_999L, reopen().recurring.get("recurring-1")!!.fee)
    }

    @Test
    fun anEditThatChangesTheFeeIsStoredAndSurvivesARestartAndTheEarlierTransferKeepsItsFee() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 50_000)
        val cash = opened.services.twd("現金", 2_000)
        val rule = opened.services.recurring.create(transferRule(bank, cash, 10_000, fee = 30), today).rule

        opened.services.recurring.update(rule.id, transferRule(bank, cash, 10_000, fee = 45), today)
        opened.driver.close()

        val reopened = reopen()
        assertEquals(45L, reopened.recurring.get(rule.id)!!.fee)
        assertEquals(30L, reopened.transactions.get("transaction-1")!!.fee)
        assertEquals(CatchUpResult.Done(1), reopened.recurring.catchUp(CalendarDate(2026, 12, 28)))
        assertEquals(listOf(30L, 45L), allRecords().sortedBy { it.date }.map { it.fee })
    }

    @Test
    fun anEditOfAnUsdPairThatTakesTheFeeToZeroStoresNoFeeAndNoRateAfterARestart() {
        val opened = openNew()
        val usd = opened.services.usd("美元", 100_000)
        val savings = opened.services.usd("美元儲蓄", 0)
        val rule = opened.services.recurring.create(
            transferRule(usd, savings, 10_000, fee = 100, rate = "31.8", start = CalendarDate(2026, 12, 5)), today,
        ).rule

        opened.services.recurring.update(rule.id, transferRule(usd, savings, 10_000, fee = 0, start = CalendarDate(2026, 12, 5)), today)
        opened.driver.close()

        val stored = reopen().recurring.get(rule.id)!!
        assertEquals(0L, stored.fee)
        assertNull(stored.rate)
    }

    // ---- the upgrade of an installed database ----

    /**
     * Writes into the file of schema version `STAGE3_SCHEMA_VERSION + [versionsAboveStage3]` what the app of that version stored for the
     * earlier stage-4 subtasks: the fixed categories (10), a points account (11), a points record (12), a card (13), a card expense and
     * a payment (14), a manual reward on the card expense (15), a transfer fee on a record (16), a rule of every 30 days (17), and a rule
     * paid with a card (18).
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
        if (n >= 9) {
            driver.execute(null, "UPDATE recurring_rule SET card_id = 'card-1', consumption_currency = 'USD', rate = 32500000 WHERE id = 'rule-1'", 0)
        }
    }

    /**
     * The upgraded file keeps every row of the stage-3 file and the data of the earlier subtasks of its version, its two rules have the fee
     * 0, and it takes a transfer rule with a fee that survives a restart and lowers the source by the amount and the fee.
     */
    private fun assertUpgradeKeepsTheDataAndTakesAFeeRule(versionsAboveStage3: Int?) {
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
        for (id in listOf("rule-1", "rule-2")) assertEquals(0L, services.recurring.get(id)!!.fee, id)
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
        assertEquals(ExchangeRate.ofMicros(31_000_000), services.recurring.get("rule-2")!!.rate)
        assertEquals(1_290L, services.recurring.get("rule-2")!!.amountIn)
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
        if (n >= 9) {
            val rule = services.recurring.get("rule-1")!!
            assertEquals("card-1", rule.cardId)
            assertEquals(Currency.USD, rule.consumptionCurrency)
            assertEquals(ExchangeRate.ofMicros(32_500_000), rule.rate)
        }

        services.prepareOnFirstOpen()
        val bank = services.twd("新活存", 50_000)
        val cash = services.twd("新現金", 2_000)
        val rule = services.recurring.create(transferRule(bank, cash, 10_000, fee = 30), today).rule

        val reopened = reopen()
        assertEquals(30L, reopened.recurring.get(rule.id)!!.fee)
        assertEquals(30L, allRecords().single { it.toAccountId == cash.id }.fee)
        assertEquals(50_000L - 10_030L, reopened.balances.balanceOf(bank.id))
        reopened.recurring.catchUp(CalendarDate(2026, 12, 28))
        assertEquals(50_000L - 2 * 10_030L, reopened.balances.balanceOf(bank.id))
    }

    @Test
    fun aStage3FileKeepsEveryRowAndTheTwoRulesHaveNoFeeAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(null)

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(1)

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(2)

    @Test
    fun aVersion12FileWithAPointsRecordKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(3)

    @Test
    fun aVersion13FileWithACardKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(4)

    @Test
    fun aVersion14FileWithACardExpenseAndAPaymentKeepsThemAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(5)

    @Test
    fun aVersion15FileWithAManualRewardKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(6)

    @Test
    fun aVersion16FileWithATransferFeeOfARecordKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(7)

    @Test
    fun aVersion17FileWithARuleOfEveryNDaysKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(8)

    @Test
    fun aVersion18FileWithACardRuleKeepsItAndTakesAFeeRule() = assertUpgradeKeepsTheDataAndTakesAFeeRule(9)

    @Test
    fun anUpgradedVersion18FileKeepsTheCardRuleAndItsFeeIs0ButCardRulesTakeNoFeeWhenSaved() {
        databaseFile.createFileOfStage4Version(9) { driver -> writeDataOfVersion(driver, 9) }
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 9L), today = { today })
        services.prepareOnFirstOpen()
        val bank = services.twd("新活存", 50_000)
        val reward = services.twd("新回饋", 0)
        val card = services.cards.create(CardDraft("新卡", bank.id, rewardRate = RewardRate.parse("1"), rewardAccountId = reward.id))
        val food = services.categories.add(CategoryType.EXPENSE, "訂閱")

        val saved = services.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 100, bank.id, null, food.id, RecurringPeriod.MONTHLY, CalendarDate(2026, 12, 5),
                cardId = card.id, fee = 30,
            ),
            today,
        ).rule

        assertEquals(0L, saved.fee)
        assertEquals(0L, reopen().recurring.get(saved.id)!!.fee)
    }
}
