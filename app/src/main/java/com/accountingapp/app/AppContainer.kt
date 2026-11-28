package com.accountingapp.app

import android.content.Context
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.data.rate.HttpRateTransport
import com.accountingapp.domain.rate.RateFetcher
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.systemToday
import com.accountingapp.presentation.CatchUpCoordinator
import com.accountingapp.presentation.PointsPageMemory
import com.accountingapp.presentation.RecurringListMemory
import com.accountingapp.presentation.StoreListMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    /** The last store list that a query read, for the whole run of the app (the page shows it when a later query fails). */
    val storeListMemory = StoreListMemory()

    /** The last successful read of each points account page, for the whole run of the app (a failed read on a later visit shows its rows). */
    val pointsPageMemory = PointsPageMemory()

    /** Keeps the month list model while the edit of a record is open, so the return reads the month that was selected. */
    internal val monthlyPageKeeper = MonthlyPageKeeper()

    /** 取得匯率 for the record form and the recurring rule form (收支紀錄, 週期紀錄); one per process. */
    val rateFetcher = RateFetcher(HttpRateTransport())

    /** Decides when the catch-up of recurring records runs; one per process, so a recreated activity asks the same one. */
    val catchUp = CatchUpCoordinator()

    /**
     * Owns every catch-up run. It lives as long as the process, not as long as an activity or a composition, so a
     * rotation or a system theme change during a run does not cancel it. The screen observes [catchUp] instead.
     */
    private val catchUpScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Starts the catch-up of today in [catchUpScope] unless a run goes on. Call it on the main thread. */
    fun startCatchUp() {
        catchUp.start(catchUpScope) { runCatchUp() }
    }

    /** One catch-up run for today, on the IO dispatcher. The service itself also refuses a second run at the same time. */
    suspend fun runCatchUp(): CatchUpResult = db { it.recurring.catchUp(systemToday()) }

    suspend fun <T> db(block: (AccountingServices) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val s = services ?: AccountingServices(openAccountingDatabase(context)).also {
                it.prepareOnFirstOpen()
                services = it
            }
            block(s)
        }
    }
}
