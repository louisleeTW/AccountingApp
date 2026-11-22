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

/** An account whose balance a save lowers below its minimum balance. [balanceAfter] is the balance once the save is done. */
data class MinimumBalanceBreach(val account: Account, val balanceAfter: Long)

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

    /**
     * The accounts that saving [replacement] in place of [replacing] (null for a new record) takes below their minimum
     * balance: the balance of the account falls with this save, and the balance after it is lower than the minimum.
     * An account whose balance stays or rises is never listed, also when it is already below its minimum.
     * The list is sorted by account name.
     */
    fun minimumBalanceBreaches(replacing: Transaction?, replacement: Transaction): List<MinimumBalanceBreach> {
        val all = transactions.getAll()
        val touched = listOfNotNull(replacing, replacement).flatMap { listOfNotNull(it.accountId, it.toAccountId) }.distinct()
        return touched
            .mapNotNull { accounts.get(it) }
            .mapNotNull { account ->
                val change = effectOn(account.id, replacement) - (replacing?.let { effectOn(account.id, it) } ?: 0)
                val after = balanceOf(account, all) + change
                MinimumBalanceBreach(account, after).takeIf { change < 0 && isBelowMinimumBalance(after, account.minimumBalance) }
            }
            .sortedWith(compareBy({ it.account.name.lowercase() }, { it.account.id }))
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
