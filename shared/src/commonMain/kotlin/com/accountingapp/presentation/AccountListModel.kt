package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.balance.isBelowMinimumBalance
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.points.PointsFormat
import com.accountingapp.domain.systemToday

/** Amount text of the app: `NT$ 1,200`, and `-NT$ 1,200` for a negative amount. */
object TwdFormat {
    fun twd(amount: Long): String = MoneyFormat.format(amount, Currency.TWD)

    /** The TWD value of a foreign account: `約 NT$ 3,100`, and `約 -NT$ 1,200` for a negative value. */
    fun approximately(amount: Long): String = "約 ${twd(amount)}"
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
    /** The balance in the currency of the account: `NT$ 1,200`, `-USD 1,200.00`, `JPY 12,000`. */
    val balanceText: String,
    /** Maturity date and rate of a fixed deposit, or `-`. */
    val detailText: String,
    val archived: Boolean,
    /** Type, maturity date and rate in one line, for the card: `定存 · 2027/03/15、1.55%`. */
    val summaryText: String = typeLabel,
    /** The balance is below the minimum balance. Archived accounts show it too. */
    val belowMinimum: Boolean = false,
    /** The second line of a foreign account: `約 NT$ 3,100`. Null for a TWD account, which shows no second line. */
    val twdValueText: String? = null,
    /** A points account: it shows in the group 點數, with a points balance and no second line, warning, date or rate. */
    val isPoints: Boolean = false,
    /** The cards bound to the account, active ones first, each group by name. Empty for a points account and for an account without a card. */
    val cards: List<AccountCardRow> = emptyList(),
) {
    /** Hint text of the warning mark; null when the mark is not shown. */
    val warningHint: String? get() = if (belowMinimum) BELOW_MINIMUM_HINT else null

    companion object {
        const val BELOW_MINIMUM_HINT = "餘額低於存款下限"
    }
}

/**
 * One card under its account (帳戶管理-帳戶列表.md 信用卡列). A tap on it opens the card page of [id]. [archivedTag] is set only for
 * an archived card. [amounts] has the same values as the card page.
 */
data class AccountCardRow(
    val id: String,
    val name: String,
    val archived: Boolean,
    val archivedTag: String?,
    val amounts: CardAmountLines,
) {
    /** The key of the row in a lazy list: unique among the keys of the rows and of the entries of the table. */
    val key: String get() = "credit-card-$id"
}

/**
 * The card rows of the account list: the cards of each account with their amounts on the date of [today]. An archived card is
 * listed only when the archived items show.
 */
class AccountCardRows(
    private val cards: CardService,
    private val unpaid: CardUnpaidService,
    private val today: () -> CalendarDate = ::systemToday,
) {
    /** The card rows by the id of the bound account; active cards first, then archived ones, each group by name ignoring case. */
    fun byAccount(showArchived: Boolean): Map<String, List<AccountCardRow>> {
        val shown = cards.list(includeArchived = showArchived)
        if (shown.isEmpty()) return emptyMap()
        val amountsOf = unpaid.all(today()).associateBy { it.card.id }
        return shown.groupBy({ it.boundAccountId }) { card ->
            AccountCardRow(
                id = card.id,
                name = card.name,
                archived = card.archived,
                archivedTag = ARCHIVED_TAG.takeIf { card.archived },
                amounts = cardAmountLines(requireNotNull(amountsOf[card.id]) { "every stored card has amounts" }),
            )
        }
    }

    companion object {
        const val ARCHIVED_TAG = CardPageTexts.ARCHIVED_TAG
    }
}

/**
 * [pointsGroupTitle] is the title 點數 of the group of the points rows, which come after every other row. It is null
 * when no points row shows. [totalAssets] is the number behind [totalText] (whole TWD); the home page takes the net assets from it.
 */
data class AccountListState(
    val rows: List<AccountRow>,
    val totalText: String,
    val pointsGroupTitle: String? = null,
    val totalAssets: Long = 0,
) {
    companion object {
        const val POINTS_GROUP_TITLE = "點數"
    }
}

/** What the table area of the account list shows. */
sealed class AccountListTable {
    data object Loading : AccountListTable()
    data class Empty(val message: String) : AccountListTable()
    /** [pointsGroupTitle] is the title above the first points row; null when no points row shows. */
    data class Rows(val rows: List<AccountRow>, val pointsGroupTitle: String? = null) : AccountListTable() {
        /** What the table draws, in order: the cards, and the title 點數 before the first points card when there is one. */
        val entries: List<AccountListEntry> get() = accountListEntries(rows, pointsGroupTitle)
    }

    /** The first load failed, so there is no list to keep; the error message is shown instead. */
    data object Unavailable : AccountListTable()
}

/** One drawn entry of the table area: a card, or the title of the group of the points cards. */
sealed class AccountListEntry {
    /** The key of the entry in a lazy list: unique among the entries. */
    abstract val key: String

    data class PointsTitle(val text: String) : AccountListEntry() {
        override val key: String get() = "points-group-title"
    }

    data class Card(val row: AccountRow) : AccountListEntry() {
        override val key: String get() = "account-${row.id}"
    }
}

/**
 * The entries of the table: one card for each row, and [pointsGroupTitle] before the first points row. No points row, no
 * title, even when a title is given. The credit cards of an account are in [AccountRow.cards]; the screen draws them under
 * the card of the account.
 */
fun accountListEntries(rows: List<AccountRow>, pointsGroupTitle: String?): List<AccountListEntry> {
    val firstPoints = rows.indexOfFirst { it.isPoints }
    return rows.flatMapIndexed { index, row ->
        if (index == firstPoints && pointsGroupTitle != null) {
            listOf(AccountListEntry.PointsTitle(pointsGroupTitle), AccountListEntry.Card(row))
        } else {
            listOf(AccountListEntry.Card(row))
        }
    }
}

/**
 * Picks the table area. A previous list stays on screen while a load runs or after a load failed.
 * [state] is the last successfully loaded list, or null when there is none.
 */
fun accountListTable(state: AccountListState?, loading: Boolean, loadFailed: Boolean): AccountListTable = when {
    state != null ->
        if (state.rows.isEmpty()) AccountListTable.Empty("尚無帳戶，請先新增帳戶。") else AccountListTable.Rows(state.rows, state.pointsGroupTitle)
    loading -> AccountListTable.Loading
    loadFailed -> AccountListTable.Unavailable
    else -> AccountListTable.Loading
}

/**
 * Screen logic of the account list: rows with balances, archive, restore, and the edit check. With [cardRows] each account
 * that is not a points account lists the cards bound to it; without it no account lists a card.
 */
class AccountListModel(
    private val accounts: AccountService,
    private val balances: BalanceService,
    private val cardRows: AccountCardRows? = null,
) {
    fun load(showArchived: Boolean): AccountListState {
        val (pointsAccounts, otherAccounts) = accounts.list(includeArchived = showArchived).partition { it.isPoints }
        val cardsByAccount = cardRows?.byAccount(showArchived).orEmpty()
        val rows = (otherAccounts + pointsAccounts).map {
            if (it.isPoints) return@map pointsRow(it)
            val dateAndRate = listOfNotNull(
                it.maturityDate?.let(::formatDate),
                it.interestRate?.let { rate -> "$rate%" },
            ).joinToString("、")
            val typeLabel = accountTypeLabel(it.type)
            val shown = balances.accountBalanceOf(it.id)
            val balance = shown.balance
            AccountRow(
                id = it.id,
                name = it.name,
                typeLabel = typeLabel,
                balanceText = MoneyFormat.format(balance, it.currency),
                detailText = dateAndRate.ifEmpty { "-" },
                archived = it.archived,
                summaryText = listOfNotNull(typeLabel, dateAndRate.ifEmpty { null }).joinToString(" · "),
                belowMinimum = isBelowMinimumBalance(balance, it.minimumBalance),
                twdValueText = if (it.currency.isForeign) TwdFormat.approximately(shown.twdValue) else null,
                cards = cardsByAccount[it.id].orEmpty(),
            )
        }
        val title = AccountListState.POINTS_GROUP_TITLE.takeIf { pointsAccounts.isNotEmpty() }
        val totalAssets = balances.totalAssets()
        return AccountListState(rows, TwdFormat.twd(totalAssets), title, totalAssets)
    }

    /** Type 點數 and the balance `1,234 點` (`-5 點`); no second line, no warning, no maturity date, no rate. */
    private fun pointsRow(account: Account): AccountRow {
        val typeLabel = accountTypeLabel(account.type)
        return AccountRow(
            id = account.id,
            name = account.name,
            typeLabel = typeLabel,
            balanceText = PointsFormat.balance(balances.balanceOf(account.id), account.pointsUnit.orEmpty()),
            detailText = "-",
            archived = account.archived,
            summaryText = typeLabel,
            isPoints = true,
        )
    }

    /**
     * The confirm of the archive dialog. The scenarios run from the top: the account is archived already, an active card
     * uses it ([CARD_BLOCK_MESSAGE]), a failed write (the dialog stays open), then the archive. Both state failures close
     * the dialog.
     */
    fun archive(id: String): ActionOutcome =
        run(id, "封存", "封存成功，此帳戶(%s)已封存。", "封存失敗，此帳戶(%s)已封存。", CARD_BLOCK_MESSAGE) {
            accounts.archive(id)
        }

    /**
     * The tap on the archive icon. [ActionOutcome.Success] means the archive dialog opens; a failure is the message to
     * show on the list (which reloads): the account is archived already, or an active card uses it. Nothing is written.
     */
    fun checkArchivable(id: String): ActionOutcome {
        val account = accounts.get(id) ?: return ActionOutcome.Failure("封存失敗，此帳戶已不存在。")
        return when {
            account.archived -> ActionOutcome.Failure("封存失敗，此帳戶(${account.name})已封存。")
            accounts.isUsedByActiveCard(id) -> ActionOutcome.Failure(CARD_BLOCK_MESSAGE.replace("%s", account.name))
            else -> ActionOutcome.Success("")
        }
    }

    fun unarchive(id: String): ActionOutcome =
        run(id, "還原", "還原成功，此帳戶(%s)已還原。", "還原失敗，此帳戶(%s)已是使用中。") { accounts.unarchive(id) }

    fun checkEditable(id: String): ActionOutcome {
        val account = accounts.get(id) ?: return ActionOutcome.Failure("編輯失敗，此帳戶已不存在。")
        return if (account.archived) ActionOutcome.Failure("編輯失敗，此帳戶(${account.name})已封存，無法編輯。")
        else ActionOutcome.Success("")
    }

    private fun run(
        id: String,
        verb: String,
        ok: String,
        stateError: String,
        blockedError: String? = null,
        action: () -> Unit,
    ): ActionOutcome {
        val name = accounts.get(id)?.name ?: return ActionOutcome.Failure("${verb}失敗，此帳戶已不存在。")
        return try {
            action()
            ActionOutcome.Success(ok.replace("%s", name))
        } catch (e: Exception) {
            rethrowCancellation(e)
            val stateFailure = e is DomainException &&
                (e.error == DomainError.AccountArchived || e.error == DomainError.AccountNotArchived)
            val blockedMessage = blockedError.takeIf { e is DomainException && e.error == DomainError.AccountUsedByCard }
            when {
                stateFailure -> ActionOutcome.Failure(stateError.replace("%s", name))
                blockedMessage != null -> ActionOutcome.Failure(blockedMessage.replace("%s", name))
                else -> ActionOutcome.Failure("${verb}失敗，請重新操作。", retryable = true)
            }
        }
    }

    companion object {
        /** The button that leads to the new card page (頁面操作 新增信用卡). */
        const val ADD_CARD_LABEL = "新增信用卡"

        /** The archive of an account that a card which is not archived uses (帳戶管理-帳戶列表.md, 情境). */
        const val CARD_BLOCK_MESSAGE =
            "封存失敗，此帳戶(%s)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。"
    }
}
