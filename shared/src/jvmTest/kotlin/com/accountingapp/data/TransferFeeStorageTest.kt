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
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.transaction.toTransaction
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fee of a transfer on the stored database: the first transfer of a new database, the examples of the specification, a
 * restart, a refused save, and the upgrade of an installed stage-3 database or of a database of an earlier stage-4 schema
 * (schema of commit 6876467 for stage 3; the files of schema versions 10 to 15 for the earlier stage-4 subtasks) with every
 * row kept.
 */
class TransferFeeStorageTest {
    private val databaseFile = TempDatabaseFile("transfer-fee")
    private val today = CalendarDate(2026, 11, 28)
    private val day = CalendarDate(2026, 11, 25)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private class Opened(val driver: SqlDriver, val database: AccountingDatabase, val services: AccountingServices)

    private fun openNew(): Opened {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val database = AccountingDatabase(driver)
        val services = AccountingServices(database, today = { today })
        services.prepareOnFirstOpen()
        return Opened(driver, database, services)
    }

    private fun reopen(): AccountingServices = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

    private fun AccountingServices.twd(name: String, balance: Long, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    private fun AccountingServices.usd(name: String, balance: Long, initialRate: String = "31.00"): Account =
        accounts.create(name, AccountType.CURRENT, balance, currency = Currency.USD, initialRate = ExchangeRate.parse(initialRate))

    private fun transfer(
        from: String,
        to: String,
        amount: Long,
        fee: Long = 0,
        rate: String? = null,
        amountIn: Long? = null,
    ) = TransactionDraft(
        TransactionType.TRANSFER, day, amount, from, toAccountId = to, rate = rate?.let(ExchangeRate::parse), amountIn = amountIn, fee = fee,
    )

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsSevenVersionsAboveStage3BecauseOfTheFeeColumnOfTheRecord() {
        assertEquals(STAGE3_SCHEMA_VERSION + 7L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRecordTableOfAnUpgradedFileIsThatOfANewFileAndTheFeeColumnIsTheLastOneWithTheDefault0() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "record"), tableColumns(migrated, "record"))
        assertEquals(listOf("fee", "INTEGER", "1", "0", "0"), tableColumns(migrated, "record").last())
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database ----

    @Test
    fun theFirstTransferOfANewDatabaseKeepsItsFeeAndSurvivesARestart() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val cash = services.twd("現金", 2_000)
        assertEquals(0L, rowCount(opened.driver, "record"))

        val saved = services.transactions.add(transfer(bank.id, cash.id, 1_000, fee = 15))

        assertEquals("transaction-1", saved.id)
        assertEquals(15L, saved.fee)
        val reopened = reopen()
        assertEquals(15L, reopened.transactions.get("transaction-1")!!.fee)
        assertEquals(8_985L, reopened.balances.balanceOf(bank.id))
        assertEquals(3_000L, reopened.balances.balanceOf(cash.id))
        assertEquals(1L, rowCount(opened.driver, "record"))
        opened.driver.close()
    }

    @Test
    fun aTransferWithoutAFeeIsStoredWithTheFee0() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val cash = services.twd("現金", 2_000)

        services.transactions.add(transfer(bank.id, cash.id, 1_000))

        assertEquals(0L, reopen().transactions.get("transaction-1")!!.fee)
        assertEquals(1L, rowCountWhere(opened.driver, "record", "fee = 0"))
        opened.driver.close()
    }

    // ---- the examples of the acceptance criteria on the stored database ----

    @Test
    fun aTransferOfUsd100At3215WithTheFeeUsd1LeavesTheUsdAccountAt399AndGivesTheFeeTheTwdValue32AfterARestart() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 8_985)
        val usd = services.usd("美元", 50_000)

        services.transactions.add(transfer(usd.id, bank.id, 10_000, fee = 100, rate = "32.15", amountIn = 3_215))

        val reopened = reopen()
        val record = reopened.transactions.get("transaction-1")!!
        assertEquals(100L, record.fee)
        assertEquals(39_900L, reopened.balances.balanceOf(usd.id))
        assertEquals(12_200L, reopened.balances.balanceOf(bank.id))
        assertEquals(32L, record.feeTwdValue(Currency.USD))
        assertEquals(32L, reopened.balances.feeTwdValueOf(record))
        opened.driver.close()
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeAndNoRateIsRefusedAndStoresNothing() {
        val opened = openNew()
        val services = opened.services
        val usd = services.usd("美元", 50_000)
        val usd2 = services.usd("美元二", 0)

        val error = errorOf { services.transactions.add(transfer(usd.id, usd2.id, 10_000, fee = 100)) }

        assertEquals(DomainError.RecordRateRequired, error)
        assertEquals(0L, rowCount(opened.driver, "record"))
        assertEquals(50_000L, reopen().balances.balanceOf(usd.id))
        opened.driver.close()
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeAndTheRate3180SavesAndTheRateIsTheLatestRateOfBothAccountsAfterARestart() {
        val opened = openNew()
        val services = opened.services
        val usd = services.usd("美元", 50_000, "31.00")
        val usd2 = services.usd("美元二", 10_000, "29.00")

        services.transactions.add(transfer(usd.id, usd2.id, 10_000, fee = 100, rate = "31.80"))

        val reopened = reopen()
        val record = reopened.transactions.get("transaction-1")!!
        assertEquals(ExchangeRate.parse("31.80"), record.rate)
        assertNull(record.amountIn)
        assertEquals(ExchangeRate.parse("31.80"), reopened.balances.latestRateOf(usd.id))
        assertEquals(ExchangeRate.parse("31.80"), reopened.balances.latestRateOf(usd2.id))
        assertEquals(12_688L, reopened.balances.accountBalanceOf(usd.id).twdValue)
        opened.driver.close()
    }

    @Test
    fun aTransferOfNt1990WithTheFee15FromAnAccountOf3000WithTheMinimum1000ReportsABreachWithTheBalanceAfter995OnTheStoredDatabase() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 3_000, minimum = 1_000)
        val cash = services.twd("現金", 0)
        val draft = transfer(bank.id, cash.id, 1_990, fee = 15)

        val breaches = services.balances.minimumBalanceBreaches(null, draft.toTransaction(id = "preview", createdOrder = 0))

        assertEquals(995L, breaches.single().balanceAfter)
        assertEquals(emptyList(), services.balances.minimumBalanceBreaches(null, transfer(bank.id, cash.id, 1_990).toTransaction(id = "preview", createdOrder = 0)))
        opened.driver.close()
    }

    // ---- an edit, a delete, and a refusal on the stored database ----

    @Test
    fun anEditOfTheFeeIsStoredAndAnEditThatClearsItStoresTheFee0() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val cash = services.twd("現金", 2_000)
        val saved = services.transactions.add(transfer(bank.id, cash.id, 1_000, fee = 15))

        services.transactions.edit(saved.id, transfer(bank.id, cash.id, 1_000, fee = 40))
        assertEquals(40L, reopen().transactions.get(saved.id)!!.fee)
        assertEquals(8_960L, reopen().balances.balanceOf(bank.id))

        reopen().transactions.edit(saved.id, transfer(bank.id, cash.id, 1_000))
        assertEquals(0L, reopen().transactions.get(saved.id)!!.fee)
        assertEquals(9_000L, reopen().balances.balanceOf(bank.id))
        opened.driver.close()
    }

    @Test
    fun aRefusedEditKeepsTheStoredFeeAndADeleteGivesBackTheAmountAndTheFee() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val cash = services.twd("現金", 2_000)
        val saved = services.transactions.add(transfer(bank.id, cash.id, 1_000, fee = 15))

        val error = errorOf { services.transactions.edit(saved.id, transfer(bank.id, cash.id, 1_000, fee = 1_000_000_000)) }

        assertEquals(DomainError.FeeOutOfRange, error)
        assertEquals(15L, reopen().transactions.get(saved.id)!!.fee)
        reopen().transactions.delete(saved.id)
        assertEquals(10_000L, reopen().balances.balanceOf(bank.id))
        assertEquals(0L, rowCount(opened.driver, "record"))
        opened.driver.close()
    }

    @Test
    fun aFeeOnAnExpenseIsRefusedAndStoresNothing() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val food = services.categories.list(CategoryType.EXPENSE).first { !it.fixed }

        val error = errorOf {
            services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, bank.id, categoryId = food.id, fee = 5))
        }

        assertEquals(DomainError.FeeNotAllowed, error)
        assertEquals(0L, rowCount(opened.driver, "record"))
        opened.driver.close()
    }

    @Test
    fun aTransferWithAFeeAndACardExpenseAreStoredTogetherEachWithItsOwnValues() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val cash = services.twd("現金", 0)
        val card = services.cards.create(CardDraft("現金卡", bank.id, rewardRate = RewardRate.parse("1.5"), rewardAccountId = bank.id))
        val food = services.categories.list(CategoryType.EXPENSE).first { !it.fixed }

        services.transactions.add(transfer(bank.id, cash.id, 1_000, fee = 15))
        val purchase = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 1_000, bank.id, categoryId = food.id, cardId = card.id),
        )

        val reopened = reopen()
        assertEquals(15L, reopened.transactions.get("transaction-1")!!.fee)
        assertEquals(0L, reopened.transactions.get(purchase.id)!!.fee)
        assertEquals(15L, reopened.transactions.get(purchase.id)!!.reward)
        opened.driver.close()
    }

    // ---- the upgrade of an installed database ----

    private fun assertEveryOldRecordHasNoFee(services: AccountingServices) {
        for (id in listOf("record-1", "record-2", "record-3", "record-4", "record-5")) {
            assertEquals(0L, services.transactions.get(id)!!.fee, id)
        }
        assertEquals(TransactionType.TRANSFER, services.transactions.get("record-4")!!.type)
        assertEquals(2_770L, services.balances.balanceOf("account-1"))
        assertEquals(5_290L, services.balances.balanceOf("account-2"))
    }

    /** The upgraded file takes a transfer with a fee out of a stage-3 account, and the fee is read back after a restart. */
    private fun takeATransferWithAFee(services: AccountingServices) {
        val target = services.twd("現金 B", 0)

        val twdTransfer = services.transactions.add(transfer("account-1", target.id, 1_000, fee = 15))
        val usdTransfer = services.transactions.add(transfer("account-2", "account-1", 1_000, fee = 100, rate = "32.00", amountIn = 320))

        val reopened = reopen()
        assertEquals(15L, reopened.transactions.get(twdTransfer.id)!!.fee)
        assertEquals(100L, reopened.transactions.get(usdTransfer.id)!!.fee)
        assertEquals(2_770L - 1_000L - 15L + 320L, reopened.balances.balanceOf("account-1"))
        assertEquals(5_290L - 1_000L - 100L, reopened.balances.balanceOf("account-2"))
        assertEquals(1_000L, reopened.balances.balanceOf(target.id))
        assertEquals(32L, reopened.balances.feeTwdValueOf(reopened.transactions.get(usdTransfer.id)!!))
    }

    @Test
    fun aStage3FileKeepsEveryRowWithNoFeeAfterTheUpgradeAndTakesATransferWithAFee() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataWithNoFeeAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(1) { driver ->
            AccountingServices(AccountingDatabase(driver), today = { today }).categories.ensureFixedCategories()
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(2) { driver -> driver.execute(null, POINTS_ACCOUNT_ROW, 0) }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_200L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion12FileWithAPointsRecordKeepsItAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(3) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO points_record VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 3L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_000L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion13FileWithACardKeepsItAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(4) { driver ->
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, NULL, 2000, 0)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 4L)
        val services = AccountingServices(database, today = { today })

        assertEquals("玉山", services.cards.get("card-1")!!.name)
        assertStage3RowsKept(services, database, onlyStage3Accounts = true)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion14FileWithACardRecordAndAPaymentKeepsThemWithNoFeeAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(5) { driver ->
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, NULL, 2000, 0)", 0)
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

        val card = services.transactions.get("record-6")!!
        assertEquals("card-1", card.cardId)
        assertEquals(0L, card.fee)
        assertEquals(700L, services.cardPayments.get("payment-1")!!.amount)
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }

    @Test
    fun aVersion15FileWithACardExpenseAndItsRewardKeepsThemWithNoFeeAndTakesATransferWithAFee() {
        databaseFile.createFileOfStage4Version(6) { driver ->
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, 'account-1', 2000, 0)", 0)
            driver.execute(
                null,
                "INSERT INTO record (id, type, date, amount, account_id, category_id, note, created_order, saved_at, card_id, consumption_currency, reward, reward_manual) " +
                    "VALUES ('record-6', 'EXPENSE', '2026-11-12', 500, 'account-5', 'category-1', '刷卡', 6, 1764000500000, 'card-1', 'TWD', 8, 1)",
                0,
            )
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 6L)
        val services = AccountingServices(database, today = { today })

        val card = services.transactions.get("record-6")!!
        assertEquals(8L, card.reward)
        assertTrue(card.rewardManual)
        assertEquals(0L, card.fee)
        assertStage3RowsKept(services, database, onlyStage3Records = true, onlyStage3Accounts = true)
        assertEveryOldRecordHasNoFee(services)
        takeATransferWithAFee(services)
    }
}

/** The number of rows of [table] that satisfy [condition] (written by the test, never by a user). */
private fun rowCountWhere(driver: SqlDriver, table: String, condition: String): Long =
    driver.executeQuery(
        null, "SELECT COUNT(*) FROM $table WHERE $condition",
        { cursor -> app.cash.sqldelight.db.QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        0,
    ).value
