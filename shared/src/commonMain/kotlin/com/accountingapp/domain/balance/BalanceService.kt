package com.accountingapp.domain.balance

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsBalance
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/**
 * [balance] is in the smallest unit of the currency of [account]. [twdValue] is the balance in whole TWD: the balance
 * itself for a TWD account, else the balance times the latest rate of the account, rounded half away from zero.
 */
data class AccountBalance(val account: Account, val balance: Long, val twdValue: Long)

/**
 * The below-minimum rule: balance < minimum balance. An account without a minimum balance is never below.
 * The balance is the account balance of [BalanceService], so records dated after today count.
 */
fun isBelowMinimumBalance(balance: Long, minimumBalance: Long?): Boolean = minimumBalance != null && balance < minimumBalance

/** An account whose balance a save lowers below its minimum balance. [balanceAfter] is the balance once the save is done. */
data class MinimumBalanceBreach(val account: Account, val balanceAfter: Long)

/**
 * The home overview: the shown (not archived) accounts that are not points accounts and the total assets in TWD.
 * The active points accounts are apart in [pointsAccounts] (balance in points, no TWD value); they are not in the total.
 */
data class AssetOverview(
    val accounts: List<AccountBalance>,
    val totalAssets: Long,
    val pointsAccounts: List<AccountBalance> = emptyList(),
)

/**
 * Balance = initial balance + income and transfers in - expenses and transfers out, in the currency of the account.
 * A transfer takes its amount out of the source account and puts its amount in (or, for one currency, the same amount)
 * into the target account. All records count, also records with a future date. There is no upper limit.
 * A TWD value or a total that does not fit in a 64-bit integer fails with [DomainError.TwdValueOutOfRange].
 *
 * The balance of a points account is its initial points plus its records ([PointsBalance]), a whole number of points
 * with no TWD value (the value is 0). A points account is not in the total assets.
 */
class BalanceService(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val pointsRecords: PointsRecordRepository = InMemoryPointsRecordRepository(),
) {
    fun balanceOf(accountId: String): Long {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return balanceOf(account, transactions.getAll())
    }

    /** The balance and the TWD value of one account. */
    fun accountBalanceOf(accountId: String): AccountBalance {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return accountBalance(account, transactions.getAll())
    }

    /**
     * The latest rate of a foreign account: the rate of its record with a rate that has the latest date, then the latest
     * save time. Records dated after today count, and so does a transfer between a TWD account and the account. With
     * no such record it is the initial rate of the account. Null for a TWD account.
     */
    fun latestRateOf(accountId: String): ExchangeRate? {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return latestRate(account, transactions.getAll())
    }

    /**
     * The TWD value of an expense or income: the amount for a TWD account, else amount x rate rounded half up.
     * Null for a transfer, which is not a value of the reports.
     */
    fun twdValueOf(transaction: Transaction): Long? {
        if (transaction.type == TransactionType.TRANSFER) return null
        val account = accounts.get(transaction.accountId) ?: fail(DomainError.AccountNotFound)
        return TwdConversion.toTwd(transaction.amount, account.currency, transaction.rate)
    }

    /** Total assets: the TWD balances plus the TWD values of the foreign accounts that are not archived. */
    fun totalAssets(): Long = overview().totalAssets

    fun overview(): AssetOverview {
        val all = transactions.getAll()
        val active = accounts.getAll().filter { !it.archived }.sortedBy { it.name.lowercase() }
        val shown = active.filter { !it.isPoints }.map { accountBalance(it, all) }
        val points = active.filter { it.isPoints }.map { accountBalance(it, all) }
        return AssetOverview(shown, shown.fold(0L) { total, item -> TwdSum.add(total, item.twdValue) }, points)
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
        if (account.isPoints) PointsBalance.of(account.initialPoints, pointsRecords.getOf(account.id))
        else account.initialBalance + all.sumOf { effectOn(account.id, it) }

    private fun accountBalance(account: Account, all: List<Transaction>): AccountBalance {
        val balance = balanceOf(account, all)
        if (account.isPoints) return AccountBalance(account, balance, twdValue = 0)
        return AccountBalance(account, balance, TwdConversion.toTwd(balance, account.currency, latestRate(account, all)))
    }

    private fun latestRate(account: Account, all: List<Transaction>): ExchangeRate? {
        if (account.currency == Currency.TWD) return null
        val latest = all
            .filter { it.rate != null && (it.accountId == account.id || it.toAccountId == account.id) }
            .maxWithOrNull(compareBy<Transaction>({ it.date }, { it.savedAt }, { it.createdOrder }))
        return latest?.rate ?: account.initialRate ?: fail(DomainError.InitialRateRequired)
    }

    /** The change that [t] makes to the balance of the account [accountId], in the currency of that account. */
    private fun effectOn(accountId: String, t: Transaction): Long = when (t.type) {
        TransactionType.INCOME -> if (t.accountId == accountId) t.amount else 0
        TransactionType.EXPENSE -> if (t.accountId == accountId) -t.amount else 0
        TransactionType.TRANSFER -> when (accountId) {
            t.accountId -> -t.amount
            t.toAccountId -> t.amountIn ?: t.amount
            else -> 0
        }
    }
}
