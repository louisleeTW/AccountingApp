package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

private fun inMemoryDatabase(): AccountingDatabase {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
    AccountingDatabase.Schema.create(driver)
    return AccountingDatabase(driver)
}

class SqlDelightAccountRepositoryTest : AccountRepositoryContract() {
    override fun newRepository() = SqlDelightAccountRepository(inMemoryDatabase())
}

class SqlDelightCategoryRepositoryTest : CategoryRepositoryContract() {
    override fun newRepository() = SqlDelightCategoryRepository(inMemoryDatabase())
}

class SqlDelightTransactionRepositoryTest : TransactionRepositoryContract() {
    override fun newRepository() = SqlDelightTransactionRepository(inMemoryDatabase())
}

class SqlDelightPersistenceTest {
    private val file = File.createTempFile("accounting", ".db").also { it.delete() }

    @AfterTest
    fun removeFile() {
        file.delete()
    }

    private fun openDriver(): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties())

    @Test
    fun recordsAndBalancesSurviveClosingAndReopeningTheDatabaseFile() {
        val firstDriver = openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingDatabase(firstDriver)
        val accounts = AccountService(SqlDelightAccountRepository(first), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val categories = CategoryService(SqlDelightCategoryRepository(first))
        val transactions = TransactionService(
            SqlDelightTransactionRepository(first),
            SqlDelightAccountRepository(first),
            SqlDelightCategoryRepository(first),
            stores = SqlDelightStoreRepository(first),
        )
        val wallet = accounts.create("錢包", AccountType.CASH, 1_000)
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 30), 250, wallet.id, categoryId = food.id))
        firstDriver.close()

        val secondDriver = openDriver()
        val second = AccountingDatabase(secondDriver)
        val balances = BalanceService(SqlDelightAccountRepository(second), SqlDelightTransactionRepository(second), InMemoryPointsRecordRepository())

        assertEquals(listOf(wallet), SqlDelightAccountRepository(second).getAll())
        assertEquals(listOf(food), SqlDelightCategoryRepository(second).getAll())
        assertEquals(750, balances.totalAssets())
        secondDriver.close()
    }

    @Test
    fun newRecordsAfterReopeningTheDatabaseFileGetIdsThatDoNotCollideWithStoredRows() {
        // Arrange: first app start stores one row of each kind.
        val firstDriver = openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingDatabase(firstDriver)
        val firstAccounts = AccountService(SqlDelightAccountRepository(first), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val firstCategories = CategoryService(SqlDelightCategoryRepository(first))
        val firstTransactions = TransactionService(
            SqlDelightTransactionRepository(first),
            SqlDelightAccountRepository(first),
            SqlDelightCategoryRepository(first),
            stores = SqlDelightStoreRepository(first),
        )
        val wallet = firstAccounts.create("錢包", AccountType.CASH, 1_000)
        val food = firstCategories.add(CategoryType.EXPENSE, "餐飲")
        val lunch = firstTransactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 30), 250, wallet.id, categoryId = food.id),
        )
        firstDriver.close()

        // Act: second app start with new services creates new rows.
        val secondDriver = openDriver()
        val second = AccountingDatabase(secondDriver)
        val accounts = AccountService(SqlDelightAccountRepository(second), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val categories = CategoryService(SqlDelightCategoryRepository(second))
        val transactions = TransactionService(
            SqlDelightTransactionRepository(second),
            SqlDelightAccountRepository(second),
            SqlDelightCategoryRepository(second),
            stores = SqlDelightStoreRepository(second),
        )
        val bank = accounts.create("銀行", AccountType.CASH, 5_000)
        val transport = categories.add(CategoryType.EXPENSE, "交通")
        val bus = transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 31), 30, bank.id, categoryId = transport.id),
        )

        // Assert: old rows are unchanged and every new row is stored beside them.
        assertEquals(listOf(wallet, bank), SqlDelightAccountRepository(second).getAll())
        assertEquals(listOf(food, transport), SqlDelightCategoryRepository(second).getAll())
        assertEquals(listOf(lunch, bus), SqlDelightTransactionRepository(second).getAll())
        assertEquals(5_720, BalanceService(SqlDelightAccountRepository(second), SqlDelightTransactionRepository(second), InMemoryPointsRecordRepository()).totalAssets())
        secondDriver.close()
    }
}
