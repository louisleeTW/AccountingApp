package com.accountingapp.domain.balance

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.money.TwdSum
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
 * Balance = initial balance + income and transfers in - expenses and transfers out - transfer fees - card payments, in the
 * currency of the account. A transfer takes its amount out and its fee of the source account and puts its amount in (or, for
 * one currency, the same amount) into the target account; the fee does not reach the target. A payment of a card lowers its deduct account by its amount. An expense or an
 * income with a card (刷卡支出, 刷退) changes no balance. All records and payments count, also those with a future date.
 * There is no upper limit.
 * A TWD value or a total that does not fit in a 64-bit integer fails with [DomainError.TwdValueOutOfRange].
 *
 * The balance of a points account is its initial points plus its records ([PointsBalance]), a whole number of points
 * with no TWD value (the value is 0). A points account is not in the total assets.
 */
class BalanceService(
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val pointsRecords: PointsRecordRepository,
    /** The payments of the cards. The services of the app always give it; the empty default is for tests that have no card. */
    private val payments: CardPaymentRepository = InMemoryCardPaymentRepository(),
) {
    fun balanceOf(accountId: String): Long {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return balanceOf(account, transactions.getAll(), payments.getAll())
    }

    /** The balance and the TWD value of one account. */
    fun accountBalanceOf(accountId: String): AccountBalance {
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        return accountBalance(account, transactions.getAll(), payments.getAll())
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
     * The TWD value of an expense or income: the credited amount (入帳金額) of a card record, else the amount for a TWD
     * account, else amount x rate rounded half up. Null for a transfer, which is not a value of the reports.
     */
    fun twdValueOf(transaction: Transaction): Long? {
        if (transaction.type == TransactionType.TRANSFER) return null
        val account = accounts.get(transaction.accountId) ?: fail(DomainError.AccountNotFound)
        return transaction.twdValue(account.currency)
    }

    /**
     * The TWD value of the fee of a transfer (the fee for a TWD source, else the fee times the rate of the transfer, rounded half up);
     * 0 for a record without a fee, an expense, and an income. The month totals and the budgets read it.
     */
    fun feeTwdValueOf(transaction: Transaction): Long {
        val account = accounts.get(transaction.accountId) ?: fail(DomainError.AccountNotFound)
        return transaction.feeTwdValue(account.currency)
    }

    /** Total assets: the TWD balances plus the TWD values of the foreign accounts that are not archived. */
    fun totalAssets(): Long = overview().totalAssets

    fun overview(): AssetOverview {
        val all = transactions.getAll()
        val paid = payments.getAll()
        val active = accounts.getAll().filter { !it.archived }.sortedBy { it.name.lowercase() }
        val shown = active.filter { !it.isPoints }.map { accountBalance(it, all, paid) }
        val points = active.filter { it.isPoints }.map { accountBalance(it, all, paid) }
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
        val paid = payments.getAll()
        val touched = listOfNotNull(replacing, replacement).flatMap { listOfNotNull(it.accountId, it.toAccountId) }.distinct()
        return touched
            .mapNotNull { accounts.get(it) }
            .mapNotNull { account ->
                val change = effectOn(account.id, replacement) - (replacing?.let { effectOn(account.id, it) } ?: 0)
                val after = balanceOf(account, all, paid) + change
                MinimumBalanceBreach(account, after).takeIf { change < 0 && isBelowMinimumBalance(after, account.minimumBalance) }
            }
            .sortedWith(compareBy({ it.account.name.lowercase() }, { it.account.id }))
    }

    /**
     * The deduct account that saving a payment of [amount] from [accountId], in place of [replacing] (null for a new
     * payment), takes below its minimum balance: the balance of the account falls with this save, and the balance after
     * it is lower than the minimum. At most one account is listed, because only the new deduct account falls. A delete
     * has no check, because it raises the balance.
     */
    fun minimumBalanceBreachesOfPayment(replacing: CardPayment?, accountId: String, amount: Long): List<MinimumBalanceBreach> {
        val account = accounts.get(accountId) ?: return emptyList()
        val change = -amount + (replacing?.takeIf { it.accountId == accountId }?.amount ?: 0)
        val after = balanceOf(account, transactions.getAll(), payments.getAll()) + change
        return listOfNotNull(MinimumBalanceBreach(account, after).takeIf { change < 0 && isBelowMinimumBalance(after, account.minimumBalance) })
    }

    private fun balanceOf(account: Account, all: List<Transaction>, paid: List<CardPayment>): Long =
        if (account.isPoints) PointsBalance.of(account.initialPoints, pointsRecords.getOf(account.id))
        else account.initialBalance + all.sumOf { effectOn(account.id, it) } - paid.filter { it.accountId == account.id }.sumOf { it.amount }

    private fun accountBalance(account: Account, all: List<Transaction>, paid: List<CardPayment>): AccountBalance {
        val balance = balanceOf(account, all, paid)
        if (account.isPoints) return AccountBalance(account, balance, twdValue = 0)
        return AccountBalance(account, balance, TwdConversion.toTwd(balance, account.currency, latestRate(account, all)))
    }

    private fun latestRate(account: Account, all: List<Transaction>): ExchangeRate? {
        if (account.currency == Currency.TWD) return null
        // The rate of a card record belongs to its consumption currency, not to its account.
        val latest = all
            .filter { it.cardId == null && it.rate != null && (it.accountId == account.id || it.toAccountId == account.id) }
            .maxWithOrNull(compareBy<Transaction>({ it.date }, { it.savedAt }, { it.createdOrder }))
        return latest?.rate ?: account.initialRate ?: fail(DomainError.InitialRateRequired)
    }

    /**
     * The change that [t] makes to the balance of the account [accountId], in the currency of that account. A record with
     * a card changes no balance. The payments are not here; see [balanceOf].
     */
    private fun effectOn(accountId: String, t: Transaction): Long = if (t.cardId != null) 0 else when (t.type) {
        TransactionType.INCOME -> if (t.accountId == accountId) t.amount else 0
        TransactionType.EXPENSE -> if (t.accountId == accountId) -t.amount else 0
        TransactionType.TRANSFER -> when (accountId) {
            t.accountId -> -(t.amount + t.fee)
            t.toAccountId -> t.amountIn ?: t.amount
            else -> 0
        }
    }
}
