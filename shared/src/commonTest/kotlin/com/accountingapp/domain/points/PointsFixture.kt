package com.accountingapp.domain.points

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.assertFailsWith

/**
 * One points account (unit 點) with [initialPoints], and the services over in-memory repositories. [seed] writes a
 * record straight into the repository, so a test can start from a balance that the service itself would not reach
 * (for example -5 after a card reward was cancelled).
 */
class PointsFixture(initialPoints: Long = 0) {
    val accountRepository = InMemoryAccountRepository()
    val recordRepository = InMemoryPointsRecordRepository()
    val transactionRepository = InMemoryTransactionRepository()
    var now = 1_000L
    val accounts = AccountService(accountRepository, pointsRecords = recordRepository)
    val points = PointsService(recordRepository, accountRepository, clock = { now })
    val balances = BalanceService(accountRepository, transactionRepository, recordRepository)
    val account: Account = accounts.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = initialPoints)

    private var seeded = 0

    fun seed(
        type: PointsRecordType,
        points: Long,
        origin: PointsRecordOrigin = PointsRecordOrigin.MANUAL,
        date: CalendarDate = CalendarDate(2026, 11, 1),
        note: String = "",
        savedAt: Long = 0,
        accountId: String = account.id,
    ): PointsRecord {
        seeded += 1
        val record = PointsRecord(
            id = "seed-$seeded",
            accountId = accountId,
            type = type,
            points = points,
            date = date,
            note = note,
            origin = origin,
            savedAt = savedAt,
            createdOrder = 1_000L + seeded,
        )
        recordRepository.save(record)
        return record
    }

    fun balance(): Long = points.balanceOf(account.id)
}

fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error
