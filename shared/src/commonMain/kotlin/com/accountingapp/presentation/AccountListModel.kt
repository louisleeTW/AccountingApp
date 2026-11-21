package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.balance.isBelowMinimumBalance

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

    /** [retryable] is true for a failed save: the user can try the same action again. */
    data class Failure(val message: String, val retryable: Boolean = false) : ActionOutcome()

    /** The archive dialog closes for success and for a state failure; it stays open after a failed save. */
    val closesArchiveDialog: Boolean get() = !(this is Failure && retryable)
}

data class AccountRow(
    val id: String,
    val name: String,
    val typeLabel: String,
    val balanceText: String,
    /** Maturity date and rate of a fixed deposit, or `-`. */
    val detailText: String,
    val archived: Boolean,
    /** Type, maturity date and rate in one line, for the card: `定存 · 2027/03/15 · 利率 1.55%`. */
    val summaryText: String = typeLabel,
    /** The balance is below the minimum balance. Archived accounts show it too. */
    val belowMinimum: Boolean = false,
) {
    /** Hint text of the warning mark; null when the mark is not shown. */
    val warningHint: String? get() = if (belowMinimum) BELOW_MINIMUM_HINT else null

    companion object {
        const val BELOW_MINIMUM_HINT = "餘額低於存款下限"
    }
}

data class AccountListState(val rows: List<AccountRow>, val totalText: String)

/** What the table area of the account list shows. */
sealed class AccountListTable {
    data object Loading : AccountListTable()
    data class Empty(val message: String) : AccountListTable()
    data class Rows(val rows: List<AccountRow>) : AccountListTable()

    /** The first load failed, so there is no list to keep; the error message is shown instead. */
    data object Unavailable : AccountListTable()
}

/**
 * Picks the table area. A previous list stays on screen while a load runs or after a load failed.
 * [state] is the last successfully loaded list, or null when there is none.
 */
fun accountListTable(state: AccountListState?, loading: Boolean, loadFailed: Boolean): AccountListTable = when {
    state != null -> if (state.rows.isEmpty()) AccountListTable.Empty("尚無帳戶，請先新增帳戶。") else AccountListTable.Rows(state.rows)
    loading -> AccountListTable.Loading
    loadFailed -> AccountListTable.Unavailable
    else -> AccountListTable.Loading
}

/** Screen logic of the account list: rows with balances, archive, restore, and the edit check. */
class AccountListModel(private val accounts: AccountService, private val balances: BalanceService) {
    fun load(showArchived: Boolean): AccountListState {
        val rows = accounts.list(includeArchived = showArchived).map {
            val detail = listOfNotNull(
                it.maturityDate?.let(::formatDate),
                it.interestRate?.let { rate -> "$rate%" },
            ).joinToString("、").ifEmpty { "-" }
            val typeLabel = when (it.type) {
                AccountType.CURRENT -> "活存"
                AccountType.FIXED_DEPOSIT -> "定存"
                AccountType.CASH -> "隨身現金"
            }
            val balance = balances.balanceOf(it.id)
            AccountRow(
                id = it.id,
                name = it.name,
                typeLabel = typeLabel,
                balanceText = MoneyFormat.twd(balance),
                detailText = detail,
                archived = it.archived,
                summaryText = listOfNotNull(
                    typeLabel,
                    it.maturityDate?.let(::formatDate),
                    it.interestRate?.let { rate -> "利率 $rate%" },
                ).joinToString(" · "),
                belowMinimum = isBelowMinimumBalance(balance, it.minimumBalance),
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
                ActionOutcome.Failure("${verb}失敗，請重新操作。", retryable = true)
            }
        } catch (e: Exception) {
            ActionOutcome.Failure("${verb}失敗，請重新操作。", retryable = true)
        }
    }
}
