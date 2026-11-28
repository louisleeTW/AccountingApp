package com.accountingapp.domain.account

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.PointsBalance
import com.accountingapp.domain.points.PointsRecordRepository

class AccountService(
    private val repository: AccountRepository,
    /** The records of the points accounts: an edit of the initial points checks the balance rule against them. */
    private val pointsRecords: PointsRecordRepository,
    private val newId: () -> String = SequentialIds("account") { repository.getAll().map { it.id } },
    /** Called with the account id after a restore is checked and before it is saved. A failure stops the restore. */
    private val beforeUnarchive: (accountId: String) -> Unit = {},
    /** The cards: an account that a card which is not archived uses cannot be archived. */
    private val cards: CardRepository = InMemoryCardRepository(),
) {
    fun get(id: String): Account? = repository.get(id)

    /** Active accounts first, then archived; each group by name ascending. */
    fun list(includeArchived: Boolean = false): List<Account> =
        repository.getAll()
            .filter { includeArchived || !it.archived }
            .sortedWith(compareBy<Account> { it.archived }.thenBy { it.name.lowercase() })

    /**
     * [initialBalance] and [minimumBalance] are in the smallest unit of [currency]. A foreign account needs an
     * [initialRate]; a TWD account saves none. A points account takes only the name, [pointsUnit] (required) and
     * [initialPoints] (default 0): every other value is dropped, and a type that is not points drops the two points
     * values. The checks run in the order name, unit, initial points.
     */
    fun create(
        name: String,
        type: AccountType,
        initialBalance: Long,
        maturityDate: CalendarDate? = null,
        interestRate: InterestRate? = null,
        minimumBalance: Long? = null,
        currency: Currency = Currency.TWD,
        initialRate: ExchangeRate? = null,
        pointsUnit: String? = null,
        initialPoints: Long? = null,
    ): Account {
        if (type == AccountType.POINTS) return createPoints(name, pointsUnit, initialPoints)
        val account = Account(
            id = newId(),
            name = uniqueName(name, exceptId = null),
            type = type,
            initialBalance = checkedBalance(initialBalance, currency),
            maturityDate = maturityDate.takeIf { type == AccountType.FIXED_DEPOSIT },
            interestRate = interestRate.takeIf { type == AccountType.FIXED_DEPOSIT },
            currency = currency,
            minimumBalance = checkedMinimumBalance(minimumBalance, currency),
            initialRate = checkedRate(initialRate, currency),
        )
        repository.save(account)
        return account
    }

    private fun createPoints(name: String, pointsUnit: String?, initialPoints: Long?): Account {
        val account = Account(
            id = newId(),
            name = uniqueName(name, exceptId = null),
            type = AccountType.POINTS,
            initialBalance = 0,
            pointsUnit = checkedPointsUnit(pointsUnit),
            initialPoints = checkedInitialPoints(initialPoints),
        )
        repository.save(account)
        return account
    }

    /**
     * Changes an active account. The type and the currency cannot change. A null [minimumBalance] clears the minimum
     * balance. A foreign account needs an [initialRate]; a TWD account saves none. A points account changes only the
     * name, [pointsUnit] and [initialPoints]; any other account ignores the two points values. The checks of a points
     * account run in the order name, unit, initial points, then the balance rule (a lower initial points that makes the
     * balance lower than before and below 0 fails with [DomainError.PointsBalanceBelowZero]).
     */
    fun update(
        id: String,
        name: String,
        initialBalance: Long,
        maturityDate: CalendarDate? = null,
        interestRate: InterestRate? = null,
        minimumBalance: Long? = null,
        initialRate: ExchangeRate? = null,
        pointsUnit: String? = null,
        initialPoints: Long? = null,
    ): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (current.archived) fail(DomainError.AccountArchived)
        if (current.isPoints) {
            val changed = current.copy(
                name = uniqueName(name, exceptId = id),
                pointsUnit = checkedPointsUnit(pointsUnit),
                initialPoints = checkedInitialPoints(initialPoints),
            )
            checkPointsBalance(current, changed)
            repository.save(changed)
            return changed
        }
        val isFixed = current.type == AccountType.FIXED_DEPOSIT
        val updated = current.copy(
            name = uniqueName(name, exceptId = id),
            initialBalance = checkedBalance(initialBalance, current.currency),
            maturityDate = maturityDate.takeIf { isFixed },
            interestRate = interestRate.takeIf { isFixed },
            minimumBalance = checkedMinimumBalance(minimumBalance, current.currency),
            initialRate = checkedRate(initialRate, current.currency),
        )
        repository.save(updated)
        return updated
    }

    /** The checks run in this order: the account exists, it is not archived, no card that is not archived uses it. */
    fun archive(id: String): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (current.archived) fail(DomainError.AccountArchived)
        if (isUsedByActiveCard(id)) fail(DomainError.AccountUsedByCard)
        return current.copy(archived = true).also(repository::save)
    }

    /** True when the account is the bound account or the reward account of a card that is not archived. */
    fun isUsedByActiveCard(id: String): Boolean =
        cards.getAll().any { !it.archived && (it.boundAccountId == id || it.rewardAccountId == id) }

    fun unarchive(id: String): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (!current.archived) fail(DomainError.AccountNotArchived)
        beforeUnarchive(id)
        return current.copy(archived = false).also(repository::save)
    }

    private fun uniqueName(raw: String, exceptId: String?): String {
        val name = Names.normalize(raw)
        if (repository.getAll().any { it.id != exceptId && Names.sameName(it.name, name) }) {
            fail(DomainError.DuplicateName)
        }
        return name
    }

    private fun checkedPointsUnit(raw: String?): String {
        val unit = raw.orEmpty().trim()
        if (unit.isEmpty()) fail(DomainError.PointsUnitRequired)
        if (unit.length > PointsLimits.UNIT_MAX_LENGTH) fail(DomainError.PointsUnitTooLong)
        return unit
    }

    private fun checkedInitialPoints(points: Long?): Long {
        val value = points ?: 0L
        if (value !in 0..Amounts.MAX_INPUT) fail(DomainError.InitialPointsOutOfRange)
        return value
    }

    /** The balance rule of the initial points: the new balance must not be lower than before and below 0. */
    private fun checkPointsBalance(before: Account, after: Account) {
        val records = pointsRecords.getOf(before.id)
        if (PointsBalance.refuses(PointsBalance.of(before.initialPoints, records), PointsBalance.of(after.initialPoints, records))) {
            fail(DomainError.PointsBalanceBelowZero)
        }
    }

    private fun checkedMinimumBalance(value: Long?, currency: Currency): Long? {
        if (value != null && value !in 0..AmountLimits.maxInput(currency)) fail(DomainError.MinimumBalanceOutOfRange)
        return value
    }

    private fun checkedBalance(value: Long, currency: Currency): Long {
        val max = AmountLimits.maxInput(currency)
        if (value !in -max..max) fail(DomainError.AmountOutOfRange)
        return value
    }

    private fun checkedRate(rate: ExchangeRate?, currency: Currency): ExchangeRate? {
        if (!currency.isForeign) return null
        return (rate ?: fail(DomainError.InitialRateRequired)).requireWithinLimit()
    }
}

/** The limits of the unit of a points account. The initial points use the limit of one typed amount. */
internal object PointsLimits {
    const val UNIT_MAX_LENGTH = 5
}
