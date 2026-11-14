package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.balance.BalanceService

/** Amount text of the app: `NT$ 1,200`, and `-NT$ 1,200` for a negative amount. */
object MoneyFormat {
    fun twd(amount: Long): String {
        val digits = kotlin.math.abs(amount).toString().reversed().chunked(3).joinToString(",").reversed()
        return if (amount < 0) "-NT$ $digits" else "NT$ $digits"
    }
}

/** The result of one user action: a message to show as success or as error. */
sealed class ActionOutcome {
    data class Success(val message: String) : ActionOutcome()
    data class Failure(val message: String) : ActionOutcome()
}

data class AccountRow(
    val id: String,
    val name: String,
    val typeLabel: String,
    val balanceText: String,
    /** Maturity date and rate of a fixed deposit, or `-`. */
    val detailText: String,
    val archived: Boolean,
)

data class AccountListState(val rows: List<AccountRow>, val totalText: String)

/** Screen logic of the account list: rows with balances, archive, restore, and the edit check. */
class AccountListModel(private val accounts: AccountService, private val balances: BalanceService) {
    fun load(showArchived: Boolean): AccountListState {
        val rows = accounts.list(includeArchived = showArchived).map {
            val detail = listOfNotNull(
                it.maturityDate?.let(::formatDate),
                it.interestRate?.let { rate -> "$rate%" },
            ).joinToString("、").ifEmpty { "-" }
            AccountRow(
                id = it.id,
                name = it.name,
                typeLabel = when (it.type) {
                    AccountType.CURRENT -> "活存"
                    AccountType.FIXED_DEPOSIT -> "定存"
                    AccountType.CASH -> "隨身現金"
                },
                balanceText = MoneyFormat.twd(balances.balanceOf(it.id)),
                detailText = detail,
                archived = it.archived,
            )
        }
        return AccountListState(rows, MoneyFormat.twd(balances.totalAssets()))
    }

    fun archive(id: String): ActionOutcome = run(id, "封存", "封存成功，此帳戶(%s)已封存。", "封存失敗，此帳戶(%s)已封存。") {
        accounts.archive(id)
    }

    fun unarchive(id: String): ActionOutcome =
        run(id, "還原", "還原成功，此帳戶(%s)已還原。", "還原失敗，此帳戶(%s)已是使用中。") { accounts.unarchive(id) }

    fun checkEditable(id: String): ActionOutcome {
        val account = accounts.get(id) ?: return ActionOutcome.Failure("編輯失敗，此帳戶已不存在。")
        return if (account.archived) ActionOutcome.Failure("編輯失敗，此帳戶(${account.name})已封存，無法編輯。")
        else ActionOutcome.Success("")
    }

    private fun run(id: String, verb: String, ok: String, stateError: String, action: () -> Unit): ActionOutcome {
        val name = accounts.get(id)?.name ?: return ActionOutcome.Failure("${verb}失敗，此帳戶已不存在。")
        return try {
            action()
            ActionOutcome.Success(ok.replace("%s", name))
        } catch (e: DomainException) {
            if (e.error == DomainError.AccountArchived || e.error == DomainError.AccountNotArchived) {
                ActionOutcome.Failure(stateError.replace("%s", name))
            } else {
                ActionOutcome.Failure("${verb}失敗，請重新操作。")
            }
        }
    }
}
