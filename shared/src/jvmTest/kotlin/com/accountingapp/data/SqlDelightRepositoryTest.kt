package com.accountingapp.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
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
        val accounts = AccountService(SqlDelightAccountRepository(first))
        val categories = CategoryService(SqlDelightCategoryRepository(first))
        val transactions = TransactionService(
            SqlDelightTransactionRepository(first),
            SqlDelightAccountRepository(first),
            SqlDelightCategoryRepository(first),
        )
        val wallet = accounts.create("錢包", AccountType.CASH, 1_000)
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 30), 250, wallet.id, categoryId = food.id))
        firstDriver.close()

        val secondDriver = openDriver()
        val second = AccountingDatabase(secondDriver)
        val balances = BalanceService(SqlDelightAccountRepository(second), SqlDelightTransactionRepository(second))

        assertEquals(listOf(wallet), SqlDelightAccountRepository(second).getAll())
        assertEquals(listOf(food), SqlDelightCategoryRepository(second).getAll())
        assertEquals(750, balances.totalAssets())
        secondDriver.close()
    }
}
