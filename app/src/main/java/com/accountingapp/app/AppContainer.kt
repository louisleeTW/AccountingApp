package com.accountingapp.app

import android.content.Context
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.presentation.RecurringListMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Opens the database once, on the IO dispatcher at the first call, and runs all database work there. */
class AppContainer(private val context: Context) {
    private val mutex = Mutex()
    private var services: AccountingServices? = null

    /**
     * The last recurring rule list that a query read, for the whole run of the app: the container lives as long as
     * the process (see [AccountingApplication] and [RecurringListMemory]).
     */
    val recurringListMemory = RecurringListMemory()

    suspend fun <T> db(block: (AccountingServices) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val s = services ?: AccountingServices(openAccountingDatabase(context)).also {
                it.categories.seedDefaultsIfEmpty()
                services = it
            }
            block(s)
        }
    }
}
