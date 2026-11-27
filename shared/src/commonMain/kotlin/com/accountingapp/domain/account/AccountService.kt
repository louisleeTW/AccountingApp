package com.accountingapp.domain.account

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate

class AccountService(
    private val repository: AccountRepository,
    private val newId: () -> String = SequentialIds("account") { repository.getAll().map { it.id } },
    /** Called with the account id after a restore is checked and before it is saved. A failure stops the restore. */
    private val beforeUnarchive: (accountId: String) -> Unit = {},
) {
    fun get(id: String): Account? = repository.get(id)

    /** Active accounts first, then archived; each group by name ascending. */
    fun list(includeArchived: Boolean = false): List<Account> =
        repository.getAll()
            .filter { includeArchived || !it.archived }
            .sortedWith(compareBy<Account> { it.archived }.thenBy { it.name.lowercase() })

    /**
     * [initialBalance] and [minimumBalance] are in the smallest unit of [currency]. A foreign account needs an
     * [initialRate]; a TWD account saves none.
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
    ): Account {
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

    /**
     * Changes an active account. The type and the currency cannot change. A null [minimumBalance] clears the minimum
     * balance. A foreign account needs an [initialRate]; a TWD account saves none.
     */
    fun update(
        id: String,
        name: String,
        initialBalance: Long,
        maturityDate: CalendarDate? = null,
        interestRate: InterestRate? = null,
        minimumBalance: Long? = null,
        initialRate: ExchangeRate? = null,
    ): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (current.archived) fail(DomainError.AccountArchived)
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

    fun archive(id: String): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (current.archived) fail(DomainError.AccountArchived)
        return current.copy(archived = true).also(repository::save)
    }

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
