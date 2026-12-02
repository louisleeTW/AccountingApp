package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AccountsScreenControllerTest {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "test-io") }
    private val io = executor.asCoroutineDispatcher()

    /** Records the thread of each database access. Coroutine debug mode adds " @coroutine#n"; it is removed. */
    private val threads = Collections.synchronizedList(mutableListOf<String>())
    private var opens = 0

    private val repository = object : AccountRepository {
        private val inner = InMemoryAccountRepository()
        override fun get(id: String): Account? = record { inner.get(id) }
        override fun getAll(): List<Account> = record { inner.getAll() }
        override fun save(account: Account) = record { inner.save(account) }
    }

    private fun <T> record(block: () -> T): T {
        threads += Thread.currentThread().name.substringBefore(" @")
        return block()
    }

    private val controller = AccountsScreenController(io) {
        threads += Thread.currentThread().name.substringBefore(" @")
        opens++
        AccountsScreenModel(AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository()))
    }

    @AfterTest
    fun shutDown() {
        io.close()
    }

    @Test
    fun databaseIsOpenedReadAndWrittenOnTheIoDispatcherOnly() = runBlocking {
        val result = controller.add("錢包", AccountType.CASH, "500")
        val accounts = controller.accounts()

        assertIs<AddAccountResult.Saved>(result)
        assertEquals(listOf("錢包"), accounts.map { it.name })
        assertTrue(threads.isNotEmpty())
        assertEquals(setOf("test-io"), threads.toSet())
        assertTrue(Thread.currentThread().name != "test-io")
    }

    @Test
    fun databaseIsOpenedOnceForManyCalls() = runBlocking {
        controller.accounts()
        controller.add("錢包", AccountType.CASH, "0")
        controller.accounts()

        assertEquals(1, opens)
    }

    @Test
    fun fixedDepositFieldsArePassedToTheModel() = runBlocking {
        val result = controller.add("定存", AccountType.FIXED_DEPOSIT, "0", maturityDate = null, interestRateText = "1.234")

        assertEquals(AddAccountResult.Invalid(AddAccountError.RateTooManyDecimals), result)
    }
}
