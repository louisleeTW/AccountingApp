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
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardPaymentRepositoryContract
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The SQLDelight payment repository passes the same contract as the in-memory one. */
class SqlDelightCardPaymentRepositoryTest : CardPaymentRepositoryContract() {
    override fun newRepository(): CardPaymentRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightCardPaymentRepository(AccountingDatabase(driver))
    }
}

/**
 * Card records and card payments are stored, survive a restart, and an installed database of stage 3 or of an earlier
 * stage-4 schema opens after the upgrade with every row kept (schema of commit 6876467 for stage 3; the files of schema
 * versions 10, 11, 12 and 13 for the earlier stage-4 subtasks), each old record an 帳戶扣款 record.
 */
class CardRecordStorageTest {
    private val databaseFile = TempDatabaseFile("card-record")
    private val today = CalendarDate(2026, 11, 28)
    private val day = CalendarDate(2026, 11, 25)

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

    /** A new file with the services, the first account of a current account in TWD with 10,000, and a card on it. */
    private class Opened(val driver: SqlDriver, val services: AccountingServices, val bankId: String, val cardId: String, val foodId: String, val salaryId: String)

    private fun openNew(): Opened {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver), today = { today })
        services.prepareOnFirstOpen()
        val bank = services.accounts.create("活存", AccountType.CURRENT, 10_000, minimumBalance = 9_000)
        val card = services.cards.create(CardDraft("卡A", bank.id))
        val food = services.categories.list(CategoryType.EXPENSE).first { !it.fixed }
        val salary = services.categories.list(CategoryType.INCOME).first { !it.fixed }
        return Opened(driver, services, bank.id, card.id, food.id, salary.id)
    }

    private fun reopen(): AccountingServices = AccountingServices(AccountingDatabase(databaseFile.openDriver()), today = { today })

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsFiveVersionsAboveStage3BecauseOfTheFixedCategoryThePointsColumnsThePointsRecordsTheCardsAndTheCardRecords() {
        assertEquals(STAGE3_SCHEMA_VERSION + 5L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theRecordTableAndTheCardPaymentTableOfAnUpgradedFileAreThoseOfANewFile() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "record"), tableColumns(migrated, "record"))
        assertEquals(tableColumns(created, "card_payment"), tableColumns(migrated, "card_payment"))
        assertEquals(listOf("card_id", "consumption_currency", "twd_amount"), tableColumns(migrated, "record").map { it[0] }.takeLast(3))
        assertEquals(
            listOf("id", "card_id", "amount", "date", "account_id", "note", "created_order", "saved_at"),
            tableColumns(migrated, "card_payment").map { it[0] },
        )
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database ----

    @Test
    fun theFirstOpenOfANewDatabaseHasNoPaymentAndNoCardRecordAndTheFirstOfEachCanBeSaved() {
        val opened = openNew()
        val services = opened.services
        assertEquals(0L, rowCount(opened.driver, "card_payment"))
        assertEquals(0L, rowCount(opened.driver, "record"))

        val record = services.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, day, 1_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId),
        )
        val payment = services.cardPayments.add(opened.cardId, CardPaymentDraft(400, day, opened.bankId))

        assertEquals("transaction-1", record.id)
        assertEquals("payment-1", payment.id)
        assertEquals(record, services.transactions.get(record.id))
        assertEquals(payment, services.cardPayments.get(payment.id))
        opened.driver.close()
    }

    // ---- the acceptance examples on the stored database ----

    @Test
    fun aCardExpenseOf1000OnTheAccountOf10000LeavesTheBalanceAndGivesTheCardAnUnpaidAmountOf1000() {
        val opened = openNew()
        val services = opened.services

        services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 1_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId))

        assertEquals(10_000, services.balances.balanceOf(opened.bankId))
        assertEquals(1_000, services.cardUnpaid.of(opened.cardId, today).unpaid)
        opened.driver.close()
    }

    @Test
    fun aUsdCardExpenseOf2000CentsAt32_15KeepsTheCreditedAmount643InTheStoredDatabase() {
        val opened = openNew()
        val services = opened.services

        val record = services.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 2_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.15"), twdAmount = 643,
            ),
        )

        assertEquals(643L, services.transactions.get(record.id)!!.creditedTwd)
        assertEquals(643, services.cardUnpaid.of(opened.cardId, today).unpaid)
        assertEquals(10_000, services.balances.balanceOf(opened.bankId))
        opened.driver.close()
    }

    @Test
    fun aCardRecordWithTheRate10000IsRefusedAndTheRate9999_999999IsAcceptedInTheStoredDatabase() {
        val opened = openNew()
        val services = opened.services
        fun draft(rate: ExchangeRate) = TransactionDraft(
            TransactionType.EXPENSE, day, 1, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId,
            consumptionCurrency = Currency.USD, rate = rate, twdAmount = 100,
        )

        assertEquals(DomainError.ExchangeRateTooLarge, errorOf { services.transactions.add(draft(ExchangeRate.ofMicros(10_000_000_000))) })
        val accepted = services.transactions.add(draft(ExchangeRate.parse("9999.999999")))

        assertEquals(ExchangeRate.parse("9999.999999"), services.transactions.get(accepted.id)!!.rate)
        opened.driver.close()
    }

    @Test
    fun aPaymentOf2000FromTheAccountLowersItsBalanceAndTheUnpaidAmountAndReportsTheBreachOfItsMinimumBalance() {
        val opened = openNew()
        val services = opened.services
        services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 3_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId))

        val breaches = services.balances.minimumBalanceBreachesOfPayment(null, opened.bankId, 2_000)
        services.cardPayments.add(opened.cardId, CardPaymentDraft(2_000, day, opened.bankId))

        assertEquals(listOf(opened.bankId to 8_000L), breaches.map { it.account.id to it.balanceAfter })
        assertEquals(8_000, services.balances.balanceOf(opened.bankId))
        assertEquals(1_000, services.cardUnpaid.of(opened.cardId, today).unpaid)
        opened.driver.close()
    }

    // ---- a restart ----

    @Test
    fun cardRecordsOfEveryKindSurviveARestartWithEveryValue() {
        val opened = openNew()
        val first = opened.services
        val items = listOf(LineItem("牛奶", 1_250, 2, 100), LineItem("雞蛋", 800, 1, 0))
        val twd = first.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 1_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId, note = "午餐"))
        val usd = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 3_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.15"), twdAmount = 965, lineItems = items, receiptDiscount = 200,
            ),
        )
        val refund = first.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, day, 1_000, opened.bankId, categoryId = opened.salaryId, cardId = opened.cardId,
                consumptionCurrency = Currency.JPY, rate = ExchangeRate.parse("0.21"), twdAmount = 210,
            ),
        )
        val plain = first.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 40, opened.bankId, categoryId = opened.foodId))
        opened.driver.close()

        val second = reopen()

        assertEquals(twd, second.transactions.get(twd.id))
        assertEquals(usd, second.transactions.get(usd.id))
        assertEquals(refund, second.transactions.get(refund.id))
        assertEquals(plain, second.transactions.get(plain.id))
        val storedUsd = second.transactions.get(usd.id)!!
        assertEquals(opened.cardId, storedUsd.cardId)
        assertEquals(Currency.USD, storedUsd.consumptionCurrency)
        assertEquals(965L, storedUsd.twdAmount)
        assertEquals(items, storedUsd.lineItems)
        assertEquals(Currency.TWD, second.transactions.get(twd.id)!!.consumptionCurrency)
        assertNull(second.transactions.get(twd.id)!!.twdAmount)
        assertNull(second.transactions.get(plain.id)!!.cardId)
        assertEquals(1_000 + 965 - 210, second.cardUnpaid.of(opened.cardId, today).unpaid)
        assertEquals(9_960, second.balances.balanceOf(opened.bankId))
    }

    @Test
    fun anEditOfACardRecordIsStoredAndChangingTheCardRecordToAnAccountDebitIsStoredToo() {
        val opened = openNew()
        val first = opened.services
        val record = first.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 2_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.15"), twdAmount = 643,
            ),
        )
        first.transactions.edit(
            record.id,
            TransactionDraft(
                TransactionType.EXPENSE, day, 2_000, opened.bankId, categoryId = opened.foodId, cardId = opened.cardId,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("32.5"), twdAmount = 650,
            ),
        )
        val edited = reopen().transactions.get(record.id)!!
        assertEquals(650L, edited.creditedTwd)
        assertEquals(ExchangeRate.parse("32.5"), edited.rate)

        first.transactions.edit(record.id, TransactionDraft(TransactionType.EXPENSE, day, 650, opened.bankId, categoryId = opened.foodId))
        val second = reopen()

        val account = second.transactions.get(record.id)!!
        assertNull(account.cardId)
        assertEquals(Currency.TWD, account.consumptionCurrency)
        assertNull(account.twdAmount)
        assertNull(account.rate)
        assertEquals(9_350, second.balances.balanceOf(opened.bankId))
        assertEquals(0, second.cardUnpaid.of(opened.cardId, today).unpaid)
        opened.driver.close()
    }

    @Test
    fun aPaymentSurvivesARestartAndItsBalanceTheUnpaidAmountAndTheNextIdFollow() {
        val opened = openNew()
        val first = opened.services
        val cash = first.accounts.create("現金", AccountType.CASH, 500)
        val payment = first.cardPayments.add(opened.cardId, CardPaymentDraft(2_000, day, opened.bankId, "11 月"))
        first.cardPayments.add(opened.cardId, CardPaymentDraft(100, CalendarDate(2099, 1, 1), cash.id))
        opened.driver.close()

        val second = reopen()

        assertEquals(payment, second.cardPayments.get(payment.id))
        val other = second.cardPayments.get("payment-2")!!
        assertEquals(listOf(opened.cardId, 100L, CalendarDate(2099, 1, 1), cash.id, "", 2L), listOf(other.cardId, other.amount, other.date, other.accountId, other.note, other.createdOrder))
        assertEquals(listOf("payment-1", "payment-2"), second.cardPayments.list(opened.cardId).map { it.id })
        assertEquals(8_000, second.balances.balanceOf(opened.bankId))
        assertEquals(400, second.balances.balanceOf(cash.id))
        assertEquals(-2_100, second.cardUnpaid.of(opened.cardId, today).unpaid)
        assertEquals("payment-3", second.cardPayments.add(opened.cardId, CardPaymentDraft(1, day, opened.bankId)).id)
    }

    @Test
    fun anEditAndADeleteOfAPaymentAreStored() {
        val opened = openNew()
        val first = opened.services
        val payment = first.cardPayments.add(opened.cardId, CardPaymentDraft(2_000, day, opened.bankId))
        val gone = first.cardPayments.add(opened.cardId, CardPaymentDraft(300, day, opened.bankId))
        first.cardPayments.edit(payment.id, CardPaymentDraft(1_500, day, opened.bankId, "改"))
        first.cardPayments.delete(gone.id)
        opened.driver.close()

        val second = reopen()

        assertEquals(listOf(payment.id), second.cardPayments.list(opened.cardId).map { it.id })
        assertEquals(1_500L, second.cardPayments.get(payment.id)!!.amount)
        assertEquals("改", second.cardPayments.get(payment.id)!!.note)
        assertEquals(8_500, second.balances.balanceOf(opened.bankId))
    }

    // ---- the upgrade of an installed database ----

    private fun assertStage3RowsKept(services: AccountingServices, database: AccountingDatabase) {
        val stage3Accounts = services.accounts.list(includeArchived = true).filter { it.id in listOf("account-1", "account-2", "account-3") }.sortedBy { it.id }
        assertEquals(listOf("錢包", "美元", "定存"), stage3Accounts.map { it.name })
        assertEquals(listOf(500L, 5_000L, 10_000L), stage3Accounts.map { it.initialBalance })
        val categories = SqlDelightCategoryRepository(database).getAll().associateBy { it.id }
        assertEquals(listOf("餐飲", "薪資", "交通"), listOf("category-1", "category-2", "category-5").map { categories.getValue(it).name })
        assertTrue(listOf("category-3", "category-4").all { it in categories })
        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4", "record-5"), records.map { it.id })
        assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), records.map { it.amount })
        assertEquals(listOf("便當", "飲料"), services.transactions.get("record-1")!!.lineItems.map { it.name })
        assertEquals("全聯", services.stores.get("store-1")!!.name)
        assertEquals(mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)), SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.account("account-1")))
        assertEquals(mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(500)), SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.category("category-3")))
        assertEquals(listOf("rule-2", "rule-1"), services.recurring.list().map { it.id })
        assertEquals(RecurringState.PAUSED, services.recurring.get("rule-2")!!.state)
    }

    private fun assertStage3RecordsAreAccountDebitRecords(services: AccountingServices) {
        for (id in listOf("record-1", "record-2", "record-3", "record-4", "record-5")) {
            val record = services.transactions.get(id)!!
            assertNull(record.cardId, id)
            assertEquals(Currency.TWD, record.consumptionCurrency, id)
            assertNull(record.twdAmount, id)
            assertNull(record.creditedTwd, id)
        }
        // 500 - 300 - 30 + 3,000 - 400; 5,000 + 1,290 (the amount in of the transfer) - 1,000; the archived deposit has no record.
        assertEquals(2_770, services.balances.balanceOf("account-1"))
        assertEquals(5_290, services.balances.balanceOf("account-2"))
        assertEquals(10_000, services.balances.balanceOf("account-3"))
        // 1,000 cents of USD at the rate 31.00 of the record.
        assertEquals(310L, services.balances.twdValueOf(services.transactions.get("record-5")!!))
        assertEquals(300L, services.balances.twdValueOf(services.transactions.get("record-1")!!))
    }

    @Test
    fun aStage3FileKeepsEveryRowAndEveryOldRecordIsAnAccountDebitRecordWithItsAmountAndBalanceEffectAfterTheUpgrade() {
        databaseFile.createStage3Database()

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database, today = { today })

        assertStage3RowsKept(services, database)
        assertStage3RecordsAreAccountDebitRecords(services)
        assertTrue(services.cardPayments.list("card-1").isEmpty())
    }

    @Test
    fun aStage3ExpenseCanBecomeACardExpenseAfterTheUpgradeAndItsBalanceEffectGoes() {
        databaseFile.createStage3Database()
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 0)
        val card = services.cards.create(CardDraft("玉山", bound.id))
        val original = services.transactions.get("record-1")!!

        services.transactions.edit(
            "record-1",
            TransactionDraft(
                TransactionType.EXPENSE, original.date, original.amount, bound.id, categoryId = original.categoryId,
                note = original.note, storeId = original.storeId, lineItems = original.lineItems, receiptDiscount = original.receiptDiscount,
                cardId = card.id,
            ),
        )
        val reopened = reopen()

        assertEquals(card.id, reopened.transactions.get("record-1")!!.cardId)
        assertEquals(3_070, reopened.balances.balanceOf("account-1"))
        assertEquals(0, reopened.balances.balanceOf(bound.id))
        assertEquals(300, reopened.cardUnpaid.of(card.id, today).unpaid)
    }

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesACardRecordAndAPayment() {
        databaseFile.createFileOfStage4Version(1) { driver ->
            AccountingServices(AccountingDatabase(driver), today = { today }).categories.ensureFixedCategories()
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 1L)
        val services = AccountingServices(database, today = { today })

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        assertStage3RowsKept(services, database)
        assertStage3RecordsAreAccountDebitRecords(services)
        takeACardRecordAndAPayment(services)
    }

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTakesACardRecordAndAPayment() {
        databaseFile.createFileOfStage4Version(2) { driver -> driver.execute(null, POINTS_ACCOUNT_ROW, 0) }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 2L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_200L, services.accounts.get("account-4")!!.initialPoints)
        assertStage3RowsKept(services, database)
        assertStage3RecordsAreAccountDebitRecords(services)
        takeACardRecordAndAPayment(services)
    }

    @Test
    fun aVersion12FileWithPointsRecordsKeepsThemAndTakesACardRecordAndAPayment() {
        databaseFile.createFileOfStage4Version(3) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO points_record VALUES ('points-record-1', 'account-4', 'DECREASE', 200, '2026-11-20', '兌換', 'MANUAL', 1764000000000, 1)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 3L)
        val services = AccountingServices(database, today = { today })

        assertEquals(1_000L, services.points.balanceOf("account-4"))
        assertStage3RowsKept(services, database)
        assertStage3RecordsAreAccountDebitRecords(services)
        takeACardRecordAndAPayment(services)
    }

    @Test
    fun aVersion13FileWithACardKeepsItAndTheCardGetsARecordAndAPayment() {
        databaseFile.createFileOfStage4Version(4) { driver ->
            driver.execute(null, POINTS_ACCOUNT_ROW, 0)
            driver.execute(null, "INSERT INTO account VALUES ('account-5', '活存 A', 'CURRENT', 0, NULL, NULL, 0, 'TWD', NULL, NULL, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO card VALUES ('card-1', '玉山', 'account-5', 5, 20, 150, 'account-4', 2000, 0)", 0)
        }

        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION + 4L)
        val services = AccountingServices(database, today = { today })

        assertEquals("玉山", services.cards.get("card-1")!!.name)
        assertEquals(150, services.cards.get("card-1")!!.rewardRate!!.hundredths)
        assertEquals(2_000, services.cardUnpaid.of("card-1", today).unpaid)
        assertStage3RowsKept(services, database)
        assertStage3RecordsAreAccountDebitRecords(services)

        services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 500, "account-5", categoryId = "category-1", cardId = "card-1"))
        services.cardPayments.add("card-1", CardPaymentDraft(700, day, "account-5"))

        val reopened = reopen()
        assertEquals(1_800, reopened.cardUnpaid.of("card-1", today).unpaid)
        assertEquals(-700, reopened.balances.balanceOf("account-5"))
    }

    /** The upgraded file takes a card, a card record on it, and a payment, and the three are read back after a restart. */
    private fun takeACardRecordAndAPayment(services: AccountingServices) {
        val bound = services.accounts.create("活存 A", AccountType.CURRENT, 5_000)
        val card = services.cards.create(CardDraft("玉山", bound.id))
        val record = services.transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 800, bound.id, categoryId = "category-1", cardId = card.id))
        val payment = services.cardPayments.add(card.id, CardPaymentDraft(300, day, bound.id))

        val reopened = reopen()

        assertEquals(record, reopened.transactions.get(record.id))
        assertEquals(payment, reopened.cardPayments.get(payment.id))
        assertEquals(500, reopened.cardUnpaid.of(card.id, today).unpaid)
        assertEquals(4_700, reopened.balances.balanceOf(bound.id))
    }
}

/**
 * Writes the file as the app of schema version `STAGE3_SCHEMA_VERSION + versionsAboveStage3` left it: the stage-3 file,
 * migrated by that many versions, with `user_version` set, and [block] writes what that app stored.
 */
private fun TempDatabaseFile.createFileOfStage4Version(versionsAboveStage3: Int, block: (SqlDriver) -> Unit = {}) {
    createStage3Database()
    val driver = openDriver()
    AccountingDatabase.Schema.migrate(driver, STAGE3_SCHEMA_VERSION.toLong(), STAGE3_SCHEMA_VERSION + versionsAboveStage3.toLong())
    driver.execute(null, "PRAGMA user_version = ${STAGE3_SCHEMA_VERSION + versionsAboveStage3}", 0)
    block(driver)
    driver.close()
}

private const val POINTS_ACCOUNT_ROW =
    "INSERT INTO account VALUES ('account-4', '航空哩程', 'POINTS', 0, NULL, NULL, 0, 'TWD', NULL, NULL, '哩', 1200)"
