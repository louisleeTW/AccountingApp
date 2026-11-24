package com.accountingapp.domain.account

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.fail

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

    fun create(
        name: String,
        type: AccountType,
        initialBalance: Long,
        maturityDate: CalendarDate? = null,
        interestRate: InterestRate? = null,
        minimumBalance: Long? = null,
    ): Account {
        val account = Account(
            id = newId(),
            name = uniqueName(name, exceptId = null),
            type = type,
            initialBalance = checkedBalance(initialBalance),
            maturityDate = maturityDate.takeIf { type == AccountType.FIXED_DEPOSIT },
            interestRate = interestRate.takeIf { type == AccountType.FIXED_DEPOSIT },
            minimumBalance = checkedMinimumBalance(minimumBalance),
        )
        repository.save(account)
        return account
    }

    /** Changes an active account. The type cannot change. A null [minimumBalance] clears the minimum balance. */
    fun update(
        id: String,
        name: String,
        initialBalance: Long,
        maturityDate: CalendarDate? = null,
        interestRate: InterestRate? = null,
        minimumBalance: Long? = null,
    ): Account {
        val current = repository.get(id) ?: fail(DomainError.AccountNotFound)
        if (current.archived) fail(DomainError.AccountArchived)
        val isFixed = current.type == AccountType.FIXED_DEPOSIT
        val updated = current.copy(
            name = uniqueName(name, exceptId = id),
            initialBalance = checkedBalance(initialBalance),
            maturityDate = maturityDate.takeIf { isFixed },
            interestRate = interestRate.takeIf { isFixed },
            minimumBalance = checkedMinimumBalance(minimumBalance),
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

    private fun checkedMinimumBalance(value: Long?): Long? {
        if (value != null && value !in 0..Amounts.MAX_INPUT) fail(DomainError.MinimumBalanceOutOfRange)
        return value
    }

    private fun checkedBalance(value: Long): Long {
        if (value !in -Amounts.MAX_INPUT..Amounts.MAX_INPUT) fail(DomainError.AmountOutOfRange)
        return value
    }
}
