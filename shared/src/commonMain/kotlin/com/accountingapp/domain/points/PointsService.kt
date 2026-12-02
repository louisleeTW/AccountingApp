package com.accountingapp.domain.points

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.fail
import kotlin.time.Clock

/**
 * The manual records of a points account: add, edit and delete, and the balance.
 *
 * Every call takes the account. The checks run from the top, and the first that matches stops the call: the account
 * is missing, the account is not a points account, the account is archived, the record is missing (a record of
 * another account counts as missing), the record is not manual, the points (1 to 999,999,999), the note (at most 100
 * characters), and last the balance rule ([PointsBalance.refuses]). The type of a record cannot change. The card
 * rewards of a card are written by the repository of the card feature, never by this service.
 *
 * [clock] gives the save time in milliseconds; each save gets a time later than every stored one, also when the clock
 * stands still or goes back.
 */
class PointsService(
    private val records: PointsRecordRepository,
    private val accounts: AccountRepository,
    private val newId: () -> String = { nextPointsRecordId(records) },
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    fun balanceOf(accountId: String): Long {
        val account = pointsAccount(accountId)
        return PointsBalance.of(account.initialPoints, records.getOf(accountId))
    }

    /** All records of the account (also the card rewards): date descending, then save time descending. */
    fun list(accountId: String): List<PointsRecord> {
        pointsAccount(accountId)
        return records.getOf(accountId)
            .sortedWith(compareByDescending<PointsRecord> { it.date }.thenByDescending { it.savedAt }.thenByDescending { it.createdOrder })
    }

    fun add(accountId: String, type: PointsRecordType, points: Long, date: CalendarDate, note: String = ""): PointsRecord {
        val account = activePointsAccount(accountId)
        checkFields(points, note)
        val all = records.getOf(accountId)
        val record = PointsRecord(
            id = newId(),
            accountId = accountId,
            type = type,
            points = points,
            date = date,
            note = note,
            origin = PointsRecordOrigin.MANUAL,
            savedAt = nextSavedAt(),
            createdOrder = nextPointsRecordOrder(records),
        )
        checkBalance(account, all, all + record)
        records.save(record)
        return record
    }

    /** Changes the points, the date and the note of a manual record. The type never changes. */
    fun update(accountId: String, recordId: String, points: Long, date: CalendarDate, note: String = ""): PointsRecord {
        val account = activePointsAccount(accountId)
        val original = manualRecord(accountId, recordId)
        checkFields(points, note)
        val changed = original.copy(points = points, date = date, note = note, savedAt = nextSavedAt())
        val all = records.getOf(accountId)
        checkBalance(account, all, all.map { if (it.id == recordId) changed else it })
        records.save(changed)
        return changed
    }

    fun delete(accountId: String, recordId: String) {
        val account = activePointsAccount(accountId)
        manualRecord(accountId, recordId)
        val all = records.getOf(accountId)
        checkBalance(account, all, all.filter { it.id != recordId })
        records.delete(recordId)
    }

    private fun pointsAccount(accountId: String): Account {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        if (!account.isPoints) fail(DomainError.PointsAccountRequired)
        return account
    }

    private fun activePointsAccount(accountId: String): Account {
        val account = pointsAccount(accountId)
        if (account.archived) fail(DomainError.AccountArchived)
        return account
    }

    private fun manualRecord(accountId: String, recordId: String): PointsRecord {
        val record = records.get(recordId)?.takeIf { it.accountId == accountId } ?: fail(DomainError.PointsRecordNotFound)
        if (record.origin != PointsRecordOrigin.MANUAL) fail(DomainError.PointsRecordNotManual)
        return record
    }

    private fun checkFields(points: Long, note: String) {
        if (points !in 1..Amounts.MAX_INPUT) fail(DomainError.PointsOutOfRange)
        if (note.length > MAX_NOTE_LENGTH) fail(DomainError.NoteTooLong)
    }

    private fun checkBalance(account: Account, before: List<PointsRecord>, after: List<PointsRecord>) {
        if (PointsBalance.refuses(PointsBalance.of(account.initialPoints, before), PointsBalance.of(account.initialPoints, after))) {
            fail(DomainError.PointsBalanceBelowZero)
        }
    }

    private fun nextSavedAt(): Long = nextPointsRecordSavedAt(records, clock)

    private companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}

/**
 * The next id of a points record: `points-record-` and the highest stored number plus one. It reads the repository on each
 * call, so the service of the manual records and the posting of the card rewards never give the same id, whichever of them
 * saved last.
 */
internal fun nextPointsRecordId(records: PointsRecordRepository): String {
    val prefix = "points-record-"
    val highest = records.getAll()
        .mapNotNull { record -> if (record.id.startsWith(prefix)) record.id.removePrefix(prefix).toLongOrNull() else null }
        .maxOrNull() ?: 0L
    return "$prefix${highest + 1}"
}

/** The next creation order of a points record: the highest stored order plus one. */
internal fun nextPointsRecordOrder(records: PointsRecordRepository): Long = (records.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1

/** The next save time of a points record: the clock, or one more than the latest stored save time when the clock has not moved. */
internal fun nextPointsRecordSavedAt(records: PointsRecordRepository, clock: () -> Long): Long =
    maxOf(clock(), (records.getAll().maxOfOrNull { it.savedAt } ?: 0) + 1)
