package com.accountingapp.domain.balance

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

data class AccountBalance(val account: Account, val balance: Long)

/**
 * The below-minimum rule: balance < minimum balance. An account without a minimum balance is never below.
 * The balance is the account balance of [BalanceService], so records dated after today count.
 */
fun isBelowMinimumBalance(balance: Long, minimumBalance: Long?): Boolean = minimumBalance != null && balance < minimumBalance

/** The home overview: the shown (not archived) accounts and the sum of their balances. */
data class AssetOverview(val accounts: List<AccountBalance>, val totalAssets: Long)

/**
 * Balance = initial balance + income and transfers in - expenses and transfers out.
 * All records count, also records with a future date. There is no upper limit.
 */
class BalanceService(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
) {
    fun balanceOf(accountId: String): Long {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return balanceOf(account, transactions.getAll())
    }

    /** Sum of the balances of all accounts that are not archived. */
    fun totalAssets(): Long = overview().totalAssets

    fun overview(): AssetOverview {
        val all = transactions.getAll()
        val shown = accounts.getAll()
            .filter { !it.archived }
            .sortedBy { it.name.lowercase() }
            .map { AccountBalance(it, balanceOf(it, all)) }
        return AssetOverview(shown, shown.sumOf { it.balance })
    }

    private fun balanceOf(account: Account, all: List<Transaction>): Long =
        account.initialBalance + all.sumOf { effectOn(account.id, it) }

    private fun effectOn(accountId: String, t: Transaction): Long = when (t.type) {
        TransactionType.INCOME -> if (t.accountId == accountId) t.amount else 0
        TransactionType.EXPENSE -> if (t.accountId == accountId) -t.amount else 0
        TransactionType.TRANSFER -> when (accountId) {
            t.accountId -> -t.amount
            t.toAccountId -> t.amount
            else -> 0
        }
    }
}
