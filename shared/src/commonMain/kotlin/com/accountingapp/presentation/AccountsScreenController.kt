package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Runs all database work of the account screens on [io] (on Android: `Dispatchers.IO`), so the main thread never
 * waits for the database. [open] opens the database and makes the model; it runs once, on [io], at the first call.
 */
class AccountsScreenController(
    private val io: CoroutineDispatcher,
    private val open: () -> AccountsScreenModel,
) {
    private val mutex = Mutex()
    private var model: AccountsScreenModel? = null

    suspend fun accounts(): List<AccountListItem> = onIo { it.accounts() }

    suspend fun add(
        name: String,
        type: AccountType,
        balanceText: String,
        maturityDate: CalendarDate? = null,
        interestRateText: String = "",
    ): AddAccountResult = onIo { it.add(name, type, balanceText, maturityDate, interestRateText) }

    private suspend fun <T> onIo(block: (AccountsScreenModel) -> T): T = withContext(io) {
        mutex.withLock { block(model ?: open().also { model = it }) }
    }
}
