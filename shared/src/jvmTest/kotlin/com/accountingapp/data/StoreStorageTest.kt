package com.accountingapp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreRepositoryContract
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightStoreRepositoryTest : StoreRepositoryContract() {
    override fun newRepository(): SqlDelightStoreRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AccountingDatabase.Schema.create(driver)
        return SqlDelightStoreRepository(AccountingDatabase(driver))
    }
}

/** Stores, their locations, notes and states, and the store of a record are stored: they survive a restart and an upgrade. */
class StoreStorageTest {
    private val databaseFile = TempDatabaseFile("store")

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    @Test
    fun theCurrentSchemaIsNewerThanTheSchemaOfTheStageThreeSubtasksBeforeStores() {
        assertTrue(AccountingDatabase.Schema.version > 6)
    }

    @Test
    fun storesLocationsNotesStatesAndTheStoreOfARecordSurviveARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val point = GeoPoint(25.0330123456789, 121.5654321098765)
        val market = first.stores.add(StoreDraft("  全聯 信義店 ", point, "營業到 22:00"))
        val closed = first.stores.add(StoreDraft("舊店", null, ""))
        first.stores.disable(closed.id)
        val saved = first.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 18), 100, cash.id, categoryId = food.id),
        )
        SqlDelightTransactionRepository(AccountingDatabase(firstDriver)).save(saved.copy(storeId = market.id))
        firstDriver.close()

        val restartedDriver = databaseFile.openDriver()
        val restarted = AccountingServices(AccountingDatabase(restartedDriver))

        val readMarket = restarted.stores.get(market.id)!!
        assertEquals("全聯 信義店", readMarket.name)
        assertEquals(point, readMarket.location)
        assertEquals("營業到 22:00", readMarket.note)
        assertTrue(readMarket.enabled)
        val readClosed = restarted.stores.get(closed.id)!!
        assertNull(readClosed.location)
        assertEquals("", readClosed.note)
        assertFalse(readClosed.enabled)
        assertEquals(market.id, restarted.transactions.get(saved.id)!!.storeId)
        assertEquals(CalendarDate(2026, 11, 18), restarted.stores.lastUseDate(market.id))
        assertEquals(listOf(market.id, closed.id), restarted.stores.list().map { it.store.id })
        restartedDriver.close()
    }

    @Test
    fun aRenamedStoreShowsItsNewNameForTheStoreOfARecordAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val database = AccountingDatabase(firstDriver)
        val first = AccountingServices(database)
        val store = first.stores.add(StoreDraft("全聯", null, ""))
        val records = SqlDelightTransactionRepository(database)
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val saved = first.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 18), 100, cash.id, categoryId = food.id),
        )
        records.save(saved.copy(storeId = store.id))
        first.stores.update(store.id, StoreDraft("全聯福利中心", GeoPoint(25.0, 121.5), ""))
        firstDriver.close()

        val restarted = AccountingServices(AccountingDatabase(databaseFile.openDriver()))

        val storeOfRecord = restarted.stores.get(restarted.transactions.get(saved.id)!!.storeId!!)!!
        assertEquals("全聯福利中心", storeOfRecord.name)
    }

    @Test
    fun aRecordThatChangesItsStoreLosesItOrIsDeletedIsReadBackThatWayAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val database = AccountingDatabase(firstDriver)
        val first = AccountingServices(database)
        val records = SqlDelightTransactionRepository(database)
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val a = first.stores.add(StoreDraft("Store A", null, ""))
        val b = first.stores.add(StoreDraft("Store B", null, ""))
        fun saveRecord(date: CalendarDate) = first.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, date, 100, cash.id, categoryId = food.id),
        )
        val latest = saveRecord(CalendarDate(2026, 11, 18))
        val early = saveRecord(CalendarDate(2026, 11, 5))
        val other = saveRecord(CalendarDate(2026, 11, 12))
        val none = saveRecord(CalendarDate(2026, 11, 20))
        records.save(latest.copy(storeId = a.id))
        records.save(early.copy(storeId = a.id))
        records.save(other.copy(storeId = b.id))
        records.save(none.copy(storeId = null))

        first.transactions.delete(latest.id)
        records.save(records.get(early.id)!!.copy(storeId = b.id))
        records.save(records.get(none.id)!!.copy(storeId = a.id))
        records.save(records.get(none.id)!!.copy(storeId = null))
        firstDriver.close()

        val restartedDriver = databaseFile.openDriver()
        val restarted = AccountingServices(AccountingDatabase(restartedDriver))

        assertNull(restarted.transactions.get(latest.id))
        assertEquals(b.id, restarted.transactions.get(early.id)!!.storeId)
        assertEquals(b.id, restarted.transactions.get(other.id)!!.storeId)
        assertNull(restarted.transactions.get(none.id)!!.storeId)
        assertNull(restarted.stores.lastUseDate(a.id))
        assertEquals(CalendarDate(2026, 11, 12), restarted.stores.lastUseDate(b.id))
        assertEquals(listOf(b.id, a.id), restarted.stores.list().map { it.store.id })
        restartedDriver.close()
    }

    @Test
    fun aDisabledStoreKeepsItsLocationNoteAndRecordsAfterARestart() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val database = AccountingDatabase(firstDriver)
        val first = AccountingServices(database)
        val point = GeoPoint(25.033964, 121.564468)
        val store = first.stores.add(StoreDraft("Store A", point, "Near the station"))
        val cash = first.accounts.create("現金", AccountType.CASH, 0)
        val food = first.categories.add(CategoryType.EXPENSE, "餐飲")
        val record = first.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 18), 100, cash.id, categoryId = food.id),
        )
        SqlDelightTransactionRepository(database).save(record.copy(storeId = store.id))
        first.stores.disable(store.id)
        firstDriver.close()

        val secondDriver = databaseFile.openDriver()
        val second = AccountingServices(AccountingDatabase(secondDriver))
        assertEquals(store.copy(enabled = false), second.stores.get(store.id))
        assertEquals(store.id, second.transactions.get(record.id)!!.storeId)
        assertEquals(CalendarDate(2026, 11, 18), second.stores.lastUseDate(store.id))
        second.stores.enable(store.id)
        secondDriver.close()

        val thirdDriver = databaseFile.openDriver()
        val third = AccountingServices(AccountingDatabase(thirdDriver))
        assertEquals(store, third.stores.get(store.id))
        assertEquals(listOf(store.id), third.stores.list().map { it.store.id })
        thirdDriver.close()
    }

    @Test
    fun aStage2DatabaseKeepsEveryRowAfterTheUpgradeAndItsRecordsHaveNoStore() {
        databaseFile.createStage2Database()

        val database = databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong())
        val services = AccountingServices(database)

        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4"), records.map { it.id })
        assertEquals(listOf(120L, 60L, 3_000L, 400L), records.map { it.amount })
        assertEquals(listOf("午餐", "房租", "薪水", "轉入活存"), records.map { it.note })
        assertEquals(listOf<String?>(null, null, null, null), records.map { it.storeId })
        assertEquals(setOf("錢包", "定存", "活存"), services.accounts.list(includeArchived = true).map { it.name }.toSet())
        assertEquals(2, services.categories.list(CategoryType.EXPENSE).size + services.categories.list(CategoryType.INCOME).size)
        assertEquals(2, services.recurring.list().size)
        assertEquals(emptyList(), services.stores.list())
    }

    @Test
    fun anUpgradedStage2DatabaseCanAddAStoreAndKeepsItAfterARestart() {
        databaseFile.createStage2Database()
        val first = AccountingServices(databaseFile.upgradeFrom(STAGE2_SCHEMA_VERSION.toLong()))
        val store = first.stores.add(StoreDraft("全聯", GeoPoint(25.0, 121.5), "備註"))

        val restartedDatabase = AccountingDatabase(databaseFile.openDriver())
        val restarted = AccountingServices(restartedDatabase)

        assertEquals(store, restarted.stores.get(store.id))
        assertEquals(4, SqlDelightTransactionRepository(restartedDatabase).getAll().size)
    }

    @Test
    fun aDatabaseOfSchemaVersionSixKeepsEveryRowAfterTheUpgrade() {
        databaseFile.createStage2Database()
        val versionSixDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.migrate(versionSixDriver, STAGE2_SCHEMA_VERSION.toLong(), 6)
        versionSixDriver.execute(null, "PRAGMA user_version = 6", 0)
        versionSixDriver.execute(
            null,
            "INSERT INTO record VALUES ('record-5', 'EXPENSE', '2026-11-20', 75, 'account-1', NULL, 'category-1', '晚餐', 5, 0, NULL, NULL, 1764000000000)",
            0,
        )
        versionSixDriver.close()

        val database = databaseFile.upgradeFrom(6)
        val services = AccountingServices(database)

        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(5, records.size)
        assertEquals(1_764_000_000_000L, records.last().savedAt)
        assertEquals(listOf<String?>(null, null, null, null, null), records.map { it.storeId })
        assertEquals(emptyList(), services.stores.list())
        assertEquals(-155L, services.balances.balanceOf("account-1"))
    }
}
