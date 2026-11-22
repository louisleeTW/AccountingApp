package com.accountingapp.app

import android.content.Context
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.CatchUpCoordinator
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

    /** Decides when the catch-up of recurring records runs; one per process, so a recreated activity asks the same one. */
    val catchUp = CatchUpCoordinator()

    /** One catch-up run for today, on the IO dispatcher. The service itself also refuses a second run at the same time. */
    suspend fun runCatchUp(): CatchUpResult = db { it.recurring.catchUp(systemToday()) }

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
