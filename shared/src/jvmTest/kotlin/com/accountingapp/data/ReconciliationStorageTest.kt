package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationRepositoryContract
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.recurring.dueDates
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun inMemoryReconciliationDatabase(): AccountingDatabase {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
    AccountingDatabase.Schema.create(driver)
    return AccountingDatabase(driver)
}

/** The SQLDelight store of the reconciliation statuses passes the contract of every [ReconciliationRepository]. */
class SqlDelightReconciliationRepositoryTest : ReconciliationRepositoryContract() {
    override fun newRepository(): ReconciliationRepository = SqlDelightReconciliationRepository(inMemoryReconciliationDatabase())
}

/**
 * The reconciliation on the stored database (每月對帳.md 狀態, 比對金額, 調整紀錄, 紀錄變更與對帳狀態; 週期紀錄.md 產生規則): the statuses survive a
 * restart, the first open of a new database, the adjustment and the generation of records that succeed or fail as a whole, and the upgrade of
 * an installed stage-3 database (schema of commit 6876467) and of a database of each earlier stage-4 schema (versions 10 to 19) with
 * every row and the data of the earlier subtasks kept.
 */
class ReconciliationStorageTest {
    private val databaseFile = TempDatabaseFile("reconciliation")
    private val today = CalendarDate(2026, 11, 28)
    private val october = YearMonth(2026, 10)
    private val november = YearMonth(2026, 11)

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

    private fun AccountingServices.twd(name: String, balance: Long): Account = accounts.create(name, AccountType.CURRENT, balance)

    private fun AccountingServices.card(bound: Account, name: String, closingDay: Int?, initialUnpaid: Long = 0): Card =
        cards.create(CardDraft(name, bound.id, closingDay = closingDay, initialUnpaid = initialUnpaid))

    private fun AccountingServices.expenseCategoryId() = categories.list(CategoryType.EXPENSE).first { !it.fixed }.id

    private fun AccountingServices.incomeCategoryId() = categories.list(CategoryType.INCOME).first { !it.fixed }.id

    private fun AccountingServices.income(account: Account, amount: Long, date: CalendarDate) =
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, account.id, categoryId = incomeCategoryId()))

    private fun AccountingServices.expense(account: Account, amount: Long, date: CalendarDate) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = expenseCategoryId()))

    private fun AccountingServices.cardExpense(card: Card, amount: Long, date: CalendarDate) = transactions.add(
        TransactionDraft(TransactionType.EXPENSE, date, amount, card.boundAccountId, categoryId = expenseCategoryId(), cardId = card.id),
    )

    private fun AccountingServices.cardRefund(card: Card, amount: Long, date: CalendarDate) = transactions.add(
        TransactionDraft(TransactionType.INCOME, date, amount, card.boundAccountId, categoryId = incomeCategoryId(), cardId = card.id),
    )

    private fun AccountingServices.statusOf(target: ReconciliationTarget, month: YearMonth) = reconciliation.rowOf(target, month).status

    private fun recordCount(driver: SqlDriver) = rowCount(driver, "record")

    // ---- the schema ----

    @Test
    fun theCurrentSchemaIsElevenVersionsAboveStage3BecauseOfTheReconciliationTable() {
        assertEquals(STAGE3_SCHEMA_VERSION + 11L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theReconciliationTableOfAnUpgradedFileIsThatOfANewFileWithItsKeyAndColumns() {
        val created = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(created)
        databaseFile.createStage3Database()
        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        val migrated = databaseFile.openDriver()

        assertEquals(tableColumns(created, "reconciliation"), tableColumns(migrated, "reconciliation"))
        assertEquals(
            listOf(
                listOf("kind", "TEXT", "1", "", "1"),
                listOf("target_id", "TEXT", "1", "", "2"),
                listOf("month", "TEXT", "1", "", "3"),
                listOf("actual_amount", "INTEGER", "1", "", "0"),
                listOf("status", "TEXT", "1", "", "0"),
                listOf("reconcile_date", "TEXT", "0", "", "0"),
            ),
            tableColumns(migrated, "reconciliation"),
        )
        assertEquals(0L, rowCount(migrated, "reconciliation"))
        migrated.close()
        created.close()
    }

    // ---- the first open of a new database and a restart ----

    @Test
    fun aNewDatabaseHasNoStatusAndTheFirstActualAmountSurvivesARestart() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        assertEquals(0L, rowCount(opened.driver, "reconciliation"))
        assertEquals(ReconciliationStatus.UNRECONCILED, opened.services.statusOf(ReconciliationTarget.OfAccount(bank.id), october))

        opened.services.reconciliation.saveActual(ReconciliationTarget.OfAccount(bank.id), october, 9_000, today)
        opened.driver.close()

        val row = reopen().reconciliation.rowOf(ReconciliationTarget.OfAccount(bank.id), october)
        assertEquals(9_000L, row.actualAmount)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.reconcileDate)
        assertEquals(-1_000L, row.difference)
    }

    @Test
    fun aReconciledMonthKeepsItsActualAmountItsStatusAndItsDateAfterARestart() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val card = opened.services.card(bank, "卡A", closingDay = null, initialUnpaid = 1_000)
        opened.services.reconciliation.saveActual(ReconciliationTarget.OfAccount(bank.id), october, 10_000, today)
        opened.services.reconciliation.saveActual(ReconciliationTarget.OfCard(card.id), october, 1_000, today)
        opened.driver.close()

        val rows = reopen().reconciliation.rows(october)

        assertEquals(listOf(ReconciliationStatus.RECONCILED, ReconciliationStatus.RECONCILED), rows.map { it.status })
        assertEquals(listOf(10_000L, 1_000L), rows.map { it.actualAmount })
        assertEquals(listOf(today, today), rows.map { it.reconcileDate })
    }

    @Test
    fun aCancelKeepsTheActualAmountAndTheDateAfterARestart() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        opened.services.reconciliation.saveActual(ReconciliationTarget.OfAccount(bank.id), october, 10_000, today)
        opened.services.reconciliation.cancel(ReconciliationTarget.OfAccount(bank.id), october)
        opened.driver.close()

        val row = reopen().reconciliation.rows(october).single()

        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(10_000L, row.actualAmount)
        assertEquals(today, row.reconcileDate)
    }

    @Test
    fun theExampleOfTheSpecificationRunsOnTheStoredDatabaseAndSurvivesARestart() {
        val opened = openNew()
        val services = opened.services
        val bank = services.twd("活存", 10_000)
        val yushan = services.card(bank, "玉山卡", closingDay = 15)
        val cathay = services.card(bank, "國泰卡", closingDay = null, initialUnpaid = 1_000)
        services.income(bank, 3_000, CalendarDate(2026, 9, 20))
        val record2 = services.expense(bank, 500, CalendarDate(2026, 10, 5))
        services.cardExpense(yushan, 2_000, CalendarDate(2026, 9, 20))
        services.cardExpense(yushan, 1_200, CalendarDate(2026, 10, 12))
        services.cardExpense(yushan, 400, CalendarDate(2026, 10, 16))
        services.cardPayments.add(yushan.id, CardPaymentDraft(800, CalendarDate(2026, 10, 20), bank.id))
        services.cardExpense(cathay, 500, CalendarDate(2026, 10, 8))
        services.cardRefund(cathay, 200, CalendarDate(2026, 10, 25))
        services.expense(bank, 300, CalendarDate(2026, 11, 2))
        val service = services.reconciliation
        val account = ReconciliationTarget.OfAccount(bank.id)
        val yushanTarget = ReconciliationTarget.OfCard(yushan.id)
        val cathayTarget = ReconciliationTarget.OfCard(cathay.id)
        assertEquals(listOf(11_700L, 1_300L, 3_200L), service.rows(october).map { it.bookAmount })

        service.saveActual(account, october, 11_600, today)
        service.createAdjustment(account, october, -100, today)
        service.saveActual(yushanTarget, october, 3_300, today)
        service.createAdjustment(yushanTarget, october, 100, today)
        service.saveActual(cathayTarget, october, 1_300, today)
        opened.driver.close()

        val restarted = reopen()
        val rows = restarted.reconciliation.rows(october)
        assertEquals(listOf(ReconciliationStatus.RECONCILED), rows.map { it.status }.distinct())
        assertEquals(listOf(11_600L, 1_300L, 3_300L), rows.map { it.bookAmount })
        assertEquals(listOf(0L, 0L, 0L), rows.map { it.difference })
        assertEquals(listOf(today, today, today), rows.map { it.reconcileDate })
        assertEquals(2, SqlDelightTransactionRepository(reopenDatabase()).getAll().count { it.categoryId in adjustmentCategoryIds(restarted) })
        restarted.transactions.edit(record2.id, TransactionDraft(TransactionType.EXPENSE, record2.date, 600, bank.id, categoryId = record2.categoryId))
        assertEquals(ReconciliationStatus.UNRECONCILED, reopen().statusOf(account, october))
        assertEquals(ReconciliationStatus.RECONCILED, reopen().statusOf(yushanTarget, october))
        assertEquals(ReconciliationStatus.RECONCILED, reopen().statusOf(cathayTarget, october))
        val after = reopen().reconciliation.rowOf(account, october)
        assertEquals(11_600L, after.actualAmount)
        assertEquals(today, after.reconcileDate)
        assertEquals(11_500L, after.bookAmount)
    }

    private fun adjustmentCategoryIds(services: AccountingServices) =
        services.categories.list(CategoryType.EXPENSE).plus(services.categories.list(CategoryType.INCOME))
            .filter { it.fixed && it.name == "對帳調整" }.map { it.id }.toSet()

    @Test
    fun aRecordChangeAfterARestartReturnsTheMonthToNotReconciledAndTheStatusIsStored() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 10_000, today)
        opened.driver.close()

        val restarted = reopen()
        restarted.income(bank, 100, CalendarDate(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, reopen().statusOf(target, october))
        assertEquals(10_000L, reopen().reconciliation.rowOf(target, october).actualAmount)
    }

    @Test
    fun aForeignAccountIsAdjustedInItsOwnCurrencyWithItsLatestRateOnTheStoredDatabase() {
        val opened = openNew()
        val dollars = opened.services.accounts.create(
            "美元", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"),
        )
        val target = ReconciliationTarget.OfAccount(dollars.id)
        opened.services.reconciliation.saveActual(target, october, 49_000, today)

        val created = opened.services.reconciliation.createAdjustment(target, october, -1_000, today)
        opened.driver.close()

        val stored = reopen().transactions.get(created.id)!!
        assertEquals(TransactionType.EXPENSE, stored.type)
        assertEquals(1_000L, stored.amount)
        assertEquals(ExchangeRate.parse("31.5"), stored.rate)
        assertEquals(CalendarDate(2026, 10, 31), stored.date)
        assertEquals(ReconciliationStatus.RECONCILED, reopen().statusOf(target, october))
    }

    @Test
    fun anOtherChangeLikeTheInitialBalanceChangesNoStoredStatus() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 10_000, today)

        opened.services.accounts.update(bank.id, "活存", initialBalance = 12_000)
        opened.driver.close()

        assertEquals(ReconciliationStatus.RECONCILED, reopen().statusOf(target, october))
    }

    // ---- 同時成功或同時不發生 on the database transaction ----

    @Test
    fun aFailedWriteOfTheStatusLeavesNoAdjustmentRecordAndKeepsTheMonthNotReconciled() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 9_000, today)
        opened.driver.execute(
            null, "CREATE TRIGGER fail_reconciled BEFORE INSERT ON reconciliation WHEN NEW.status = 'RECONCILED' BEGIN SELECT RAISE(ABORT, 'write failed'); END", 0,
        )

        assertFailsWith<Exception> { opened.services.reconciliation.createAdjustment(target, october, -1_000, today) }

        assertEquals(0L, recordCount(opened.driver))
        assertEquals(ReconciliationStatus.UNRECONCILED, opened.services.statusOf(target, october))
        assertEquals(9_000L, opened.services.reconciliation.rowOf(target, october).actualAmount)
        assertEquals(10_000L, opened.services.balances.balanceOf(bank.id))
        opened.driver.execute(null, "DROP TRIGGER fail_reconciled", 0)

        opened.services.reconciliation.createAdjustment(target, october, -1_000, today)
        assertEquals(1L, recordCount(opened.driver))
        assertEquals(ReconciliationStatus.RECONCILED, opened.services.statusOf(target, october))
        opened.driver.close()
    }

    @Test
    fun aFailedWriteOfTheStatusOfARecordChangeLeavesNoNewRecord() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 10_000, today)
        opened.driver.execute(
            null, "CREATE TRIGGER fail_unreconciled BEFORE INSERT ON reconciliation WHEN NEW.status = 'UNRECONCILED' BEGIN SELECT RAISE(ABORT, 'write failed'); END", 0,
        )

        assertFailsWith<Exception> { opened.services.income(bank, 100, CalendarDate(2026, 10, 10)) }

        assertEquals(0L, recordCount(opened.driver))
        assertEquals(ReconciliationStatus.RECONCILED, opened.services.statusOf(target, october))
        opened.driver.close()
    }

    @Test
    fun aFailedWriteOfTheStatusOfAPaymentLeavesNoPayment() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val card = opened.services.card(bank, "卡A", closingDay = null)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 10_000, today)
        opened.driver.execute(
            null, "CREATE TRIGGER fail_unreconciled BEFORE INSERT ON reconciliation WHEN NEW.status = 'UNRECONCILED' BEGIN SELECT RAISE(ABORT, 'write failed'); END", 0,
        )

        assertFailsWith<Exception> { opened.services.cardPayments.add(card.id, CardPaymentDraft(500, CalendarDate(2026, 10, 10), bank.id)) }

        assertEquals(0L, rowCount(opened.driver, "card_payment"))
        assertEquals(ReconciliationStatus.RECONCILED, opened.services.statusOf(target, october))
        opened.driver.close()
    }

    @Test
    fun aRecurringRecordGeneratedInAReconciledMonthReturnsItToNotReconciledOnTheStoredDatabase() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 200, bank.id, null, opened.services.expenseCategoryId(), RecurringPeriod.MONTHLY, CalendarDate(2026, 10, 10), "月費"),
            CalendarDate(2026, 9, 30),
        )
        opened.services.reconciliation.saveActual(target, october, 10_000, today)

        assertEquals(CatchUpResult.Done(2), opened.services.recurring.catchUp(today))
        opened.driver.close()

        assertEquals(ReconciliationStatus.UNRECONCILED, reopen().statusOf(target, october))
        assertEquals(2L, rowCount(databaseFile.openDriver(), "record"))
    }

    @Test
    fun aFailedGenerationLeavesNoRecordAndKeepsTheStatusAndTheNextRunGeneratesThem() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 200, bank.id, null, opened.services.expenseCategoryId(), RecurringPeriod.MONTHLY, CalendarDate(2026, 10, 10), "月費"),
            CalendarDate(2026, 9, 30),
        )
        opened.services.reconciliation.saveActual(target, october, 10_000, today)
        opened.driver.execute(
            null, "CREATE TRIGGER fail_unreconciled BEFORE INSERT ON reconciliation WHEN NEW.status = 'UNRECONCILED' BEGIN SELECT RAISE(ABORT, 'write failed'); END", 0,
        )

        assertEquals(CatchUpResult.Failed, opened.services.recurring.catchUp(today))

        assertEquals(0L, recordCount(opened.driver))
        assertEquals(ReconciliationStatus.RECONCILED, opened.services.statusOf(target, october))
        assertNull(opened.services.recurring.get("recurring-1")!!.lastProcessedDue)
        opened.driver.execute(null, "DROP TRIGGER fail_unreconciled", 0)

        assertEquals(CatchUpResult.Done(2), opened.services.recurring.catchUp(today))
        assertEquals(ReconciliationStatus.UNRECONCILED, opened.services.statusOf(target, october))
        opened.driver.close()
    }

    @Test
    fun aCardAdjustmentOnTheStoredDatabaseHasNoRewardAndTheRowsFollow() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val card = opened.services.card(bank, "卡A", closingDay = 15)
        val target = ReconciliationTarget.OfCard(card.id)
        opened.services.cardExpense(card, 1_000, CalendarDate(2026, 10, 12))
        opened.services.reconciliation.saveActual(target, october, 1_300, today)

        val created = opened.services.reconciliation.createAdjustment(target, october, 300, today)
        opened.driver.close()

        val stored = reopen().transactions.get(created.id)!!
        assertEquals(card.id, stored.cardId)
        assertEquals(0L, stored.reward)
        assertEquals(CalendarDate(2026, 10, 15), stored.date)
        assertEquals(1_300L, reopen().reconciliation.rowOf(target, october).bookAmount)
    }

    @Test
    fun aSecondAdjustmentWithTheSameDialogDifferenceIsRefusedOnTheStoredDatabaseAndAddsNoRecord() {
        val opened = openNew()
        val bank = opened.services.twd("活存", 10_000)
        val target = ReconciliationTarget.OfAccount(bank.id)
        opened.services.reconciliation.saveActual(target, october, 9_000, today)
        opened.services.reconciliation.createAdjustment(target, october, -1_000, today)

        assertEquals(DomainError.ReconciliationDifferenceChanged, errorOf { opened.services.reconciliation.createAdjustment(target, october, -1_000, today) })
        assertEquals(1L, recordCount(opened.driver))
        opened.driver.close()
    }

    // ---- the upgrade of an installed database ----

    /**
     * Writes into the file of schema version `STAGE3_SCHEMA_VERSION + [versionsAboveStage3]` what the app of that version stored for the
     * earlier stage-4 subtasks: the fixed categories (10), a points account (11), a points record (12), a card (13), a card expense and
     * a payment (14), a manual reward on the card expense (15), a transfer fee on a record (16), a rule of every 30 days (17), a rule
     * paid with a card (18), and the fee column of the rules (19).
     */
    private fun writeDataOfVersion(driver: SqlDriver, versionsAboveStage3: Int) {
        val n = versionsAboveStage3
        writeEarlierStage4Data(driver, n, today)
        if (n >= 9) {
            driver.execute(null, "UPDATE recurring_rule SET card_id = 'card-1', consumption_currency = 'USD', rate = 32500000 WHERE id = 'rule-1'", 0)
        }
    }

    /**
     * The upgraded file keeps every row of the stage-3 file and the data of the earlier subtasks of its version, has no status, and takes the
     * first reconciliation: the book amounts follow the stored balances, an actual amount makes a month reconciled and survives a restart,
     * and a record of that month returns it to not reconciled.
     */
    private fun assertUpgradeKeepsTheDataAndReconciles(versionsAboveStage3: Int?) {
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
        if (n >= 2) assertEquals(1_200L - if (n >= 3) 200 else 0, services.points.balanceOf("account-4"))
        if (n >= 4) assertEquals("玉山", services.cards.get("card-1")!!.name)
        if (n >= 5) assertEquals(700L, services.cardPayments.get("payment-1")!!.amount)
        if (n >= 6) {
            assertEquals(8L, services.transactions.get("record-6")!!.reward)
            assertTrue(services.transactions.get("record-6")!!.rewardManual)
        }
        if (n >= 7) assertEquals(15L, services.transactions.get("record-7")!!.fee)
        if (n >= 8) assertEquals(30, services.recurring.get("rule-2")!!.intervalDays)
        if (n >= 9) assertEquals("card-1", services.recurring.get("rule-1")!!.cardId)
        if (n >= 10) assertEquals(0L, services.recurring.get("rule-1")!!.fee)
        services.prepareOnFirstOpen()

        val wallet = ReconciliationTarget.OfAccount("account-1")
        val usd = ReconciliationTarget.OfAccount("account-2")
        val rowsOfNovember = services.reconciliation.rows(november)
        assertEquals(listOf(ReconciliationStatus.UNRECONCILED), rowsOfNovember.map { it.status }.distinct())
        assertEquals(listOf<Long?>(null), rowsOfNovember.map { it.actualAmount }.distinct())
        assertEquals(services.balances.balanceOf("account-1"), rowsOfNovember.single { it.target == wallet }.bookAmount)
        assertEquals(services.balances.balanceOf("account-2"), rowsOfNovember.single { it.target == usd }.bookAmount)
        assertEquals(Currency.USD, rowsOfNovember.single { it.target == usd }.currency)
        if (n >= 4) {
            val card = ReconciliationTarget.OfCard("card-1")
            assertEquals(2_000L, rowsOfNovember.single { it.target == card }.bookAmount)
            if (n >= 5) assertEquals(services.cardUnpaid.of("card-1", today).unpaid, services.reconciliation.rowOf(card, YearMonth(2026, 12)).bookAmount)
        }

        // The wallet has no record before 2026/11, so its book amount on 2026/10/31 is its initial balance.
        services.reconciliation.saveActual(wallet, october, 500, today)
        val restarted = AccountingServices(reopenDatabase(), today = { today })
        assertEquals(ReconciliationStatus.RECONCILED, restarted.reconciliation.rowOf(wallet, october).status)
        assertEquals(today, restarted.reconciliation.rowOf(wallet, october).reconcileDate)
        restarted.transactions.add(
            TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 10, 20), 50, "account-1", categoryId = "category-2"),
        )
        assertEquals(ReconciliationStatus.UNRECONCILED, AccountingServices(reopenDatabase(), today = { today }).reconciliation.rowOf(wallet, october).status)
    }

    @Test
    fun aStage3FileKeepsEveryRowHasNoStatusAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(null)

    @Test
    fun aVersion10FileOfTheFixedCategorySubtaskKeepsItsDataAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(1)

    @Test
    fun aVersion11FileWithAPointsAccountKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(2)

    @Test
    fun aVersion12FileWithAPointsRecordKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(3)

    @Test
    fun aVersion13FileWithACardKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(4)

    @Test
    fun aVersion14FileWithACardExpenseAndAPaymentKeepsThemAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(5)

    @Test
    fun aVersion15FileWithAManualRewardKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(6)

    @Test
    fun aVersion16FileWithATransferFeeOfARecordKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(7)

    @Test
    fun aVersion17FileWithARuleOfEveryNDaysKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(8)

    @Test
    fun aVersion18FileWithACardRuleKeepsItAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(9)

    @Test
    fun aVersion19FileWithTheFeeColumnOfTheRulesKeepsItsDataAndTakesTheFirstReconciliation() = assertUpgradeKeepsTheDataAndReconciles(10)

    // ---- the recurring rules of a stage-3 file ----

    /**
     * The stage-3 file of the helper holds two rules of the cycle 每月. The file of this test holds one rule of each cycle of stage 3 (每日,
     * 每週, 每月, 每年), so that each cycle, start date, anchor date, and last processed due date is read back after the upgrade.
     */
    private fun createStage3DatabaseWithTheFourCycles() {
        databaseFile.createStage3Database()
        val driver = databaseFile.openDriver()
        listOf(
            """INSERT INTO recurring_rule VALUES ('rule-3', 'EXPENSE', 50, 'account-1', NULL, 'category-1', 'DAILY',
                '2026-10-01', '2026-10-01', '每日', 'ACTIVE', 3, '2026-11-20', 1, NULL, NULL)""",
            """INSERT INTO recurring_rule VALUES ('rule-4', 'INCOME', 700, 'account-1', NULL, 'category-2', 'WEEKLY',
                '2026-10-05', '2026-10-05', '每週', 'ACTIVE', 4, '2026-11-16', 1, NULL, NULL)""",
            """INSERT INTO recurring_rule VALUES ('rule-5', 'EXPENSE', 1200, 'account-1', NULL, 'category-1', 'YEARLY',
                '2025-12-25', '2025-12-25', '每年', 'PAUSED', 5, NULL, 0, NULL, NULL)""",
        ).forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    private val stage3Tables = listOf("account", "category", "record", "line_item", "store", "budget", "recurring_rule")

    private fun rowCountsOf(tables: List<String>): List<Long> {
        val driver = databaseFile.openDriver()
        val counts = tables.map { rowCount(driver, it) }
        driver.close()
        return counts
    }

    @Test
    fun theCountsOfEveryTableOfAStage3FileWithTheFourCyclesAreTheSameAfterTheUpgrade() {
        createStage3DatabaseWithTheFourCycles()
        val before = rowCountsOf(stage3Tables)
        assertEquals(listOf(3L, 5L, 5L, 2L, 1L, 2L, 5L), before)

        databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())

        assertEquals(before, rowCountsOf(stage3Tables))
    }

    @Test
    fun everyRuleOfAStage3FileKeepsItsCycleItsStartDateItsAnchorDateAndItsLastProcessedDueDateAfterTheUpgrade() {
        createStage3DatabaseWithTheFourCycles()
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })

        fun date(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)
        val rules = services.recurring.list().associateBy { it.id }
        assertEquals(listOf("rule-1", "rule-2", "rule-3", "rule-4", "rule-5"), rules.keys.sorted())
        assertEquals(
            mapOf(
                "rule-1" to RecurringPeriod.MONTHLY, "rule-2" to RecurringPeriod.MONTHLY, "rule-3" to RecurringPeriod.DAILY,
                "rule-4" to RecurringPeriod.WEEKLY, "rule-5" to RecurringPeriod.YEARLY,
            ),
            rules.mapValues { it.value.period },
        )
        assertEquals(
            mapOf(
                "rule-1" to date(2026, 9, 2), "rule-2" to date(2026, 11, 6), "rule-3" to date(2026, 10, 1),
                "rule-4" to date(2026, 10, 5), "rule-5" to date(2025, 12, 25),
            ),
            rules.mapValues { it.value.startDate },
        )
        assertEquals(rules.mapValues { it.value.startDate }, rules.mapValues { it.value.anchorDate })
        assertEquals(
            mapOf(
                "rule-1" to date(2026, 9, 2), "rule-2" to null, "rule-3" to date(2026, 11, 20), "rule-4" to date(2026, 11, 16), "rule-5" to null,
            ),
            rules.mapValues { it.value.lastProcessedDue },
        )
        assertEquals(
            mapOf("rule-1" to true, "rule-2" to false, "rule-3" to true, "rule-4" to true, "rule-5" to false),
            rules.mapValues { it.value.generated },
        )
    }

    @Test
    fun theNextDueDateOfEveryRuleOfAStage3FileFollowsItsCycleFromItsAnchorAfterTheUpgrade() {
        createStage3DatabaseWithTheFourCycles()
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })

        val nextDue = services.recurring.list().associate { rule ->
            val processed = rule.lastProcessedDue
            rule.id to rule.period.dueDates(rule.anchorDate).first { processed == null || it > processed }
        }

        assertEquals(
            mapOf(
                "rule-1" to CalendarDate(2026, 10, 2), "rule-2" to CalendarDate(2026, 11, 6), "rule-3" to CalendarDate(2026, 11, 21),
                "rule-4" to CalendarDate(2026, 11, 23), "rule-5" to CalendarDate(2025, 12, 25),
            ),
            nextDue,
        )
    }

    @Test
    fun theTypeStateAmountAndAccountsOfEveryRuleOfAStage3FileAreKeptAfterTheUpgrade() {
        createStage3DatabaseWithTheFourCycles()
        val services = AccountingServices(databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong()), today = { today })

        val rules = services.recurring.list().associateBy { it.id }

        assertEquals(
            mapOf(
                "rule-1" to listOf(TransactionType.EXPENSE, 30L, RecurringState.ACTIVE, "月費"),
                "rule-2" to listOf(TransactionType.TRANSFER, 400L, RecurringState.PAUSED, "定期換匯"),
                "rule-3" to listOf(TransactionType.EXPENSE, 50L, RecurringState.ACTIVE, "每日"),
                "rule-4" to listOf(TransactionType.INCOME, 700L, RecurringState.ACTIVE, "每週"),
                "rule-5" to listOf(TransactionType.EXPENSE, 1_200L, RecurringState.PAUSED, "每年"),
            ),
            rules.mapValues { listOf(it.value.type, it.value.amount, it.value.state, it.value.note) },
        )
        assertEquals(listOf("account-1", "account-1", "account-1", "account-1", "account-1"), rules.toSortedMap().values.map { it.accountId })
        assertEquals("account-2", rules.getValue("rule-2").toAccountId)
        assertEquals(1_290L, rules.getValue("rule-2").amountIn)
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), rules.toSortedMap().values.map { it.fee })
        assertEquals(listOf(null, null, null, null, null), rules.toSortedMap().values.map { it.intervalDays })
    }

    @Test
    fun aStatusKeyIsReadBackOnTheStoredDatabaseWithTheKindOfTheObject() {
        val opened = openNew()
        val repository = SqlDelightReconciliationRepository(AccountingDatabase(opened.driver))
        val entry = ReconciliationEntry(ReconciliationKey(ReconciliationTarget.OfCard("card-1"), october), 5, ReconciliationStatus.RECONCILED, today)

        repository.save(entry)

        assertEquals(entry, repository.get(entry.key))
        assertEquals(1L, rowCountWhere(opened.driver, "reconciliation", "kind = 'CARD' AND target_id = 'card-1' AND month = '2026-10'"))
        opened.driver.close()
    }
}
