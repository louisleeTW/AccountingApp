package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.balance.isBelowMinimumBalance
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountListWarningTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val model = AccountListModel(accounts, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository()))
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    private fun row(name: String, showArchived: Boolean = false) = model.load(showArchived).rows.first { it.name == name }

    private fun expense(accountId: String, amount: Long, date: CalendarDate = CalendarDate(2026, 10, 3)) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, accountId = accountId, categoryId = food.id))

    private fun income(accountId: String, amount: Long, date: CalendarDate = CalendarDate(2026, 10, 3)) =
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, accountId = accountId, categoryId = salary.id))

    // The rule: balance < minimum balance.

    @Test
    fun balanceBelowTheMinimumIsBelow() {
        assertTrue(isBelowMinimumBalance(balance = 800, minimumBalance = 1_000))
    }

    @Test
    fun balanceEqualToTheMinimumIsNotBelow() {
        assertFalse(isBelowMinimumBalance(balance = 1_000, minimumBalance = 1_000))
    }

    @Test
    fun balanceAboveTheMinimumIsNotBelow() {
        assertFalse(isBelowMinimumBalance(balance = 1_001, minimumBalance = 1_000))
    }

    @Test
    fun accountWithoutMinimumIsNeverBelowEvenWithNegativeBalance() {
        assertFalse(isBelowMinimumBalance(balance = -5_000, minimumBalance = null))
    }

    @Test
    fun minimumOfZeroWarnsOnlyForNegativeBalance() {
        assertTrue(isBelowMinimumBalance(balance = -1, minimumBalance = 0))
        assertFalse(isBelowMinimumBalance(balance = 0, minimumBalance = 0))
    }

    // The warning mark in the list rows.

    @Test
    fun rowShowsWarningWhenBalance800AndMinimum1000() {
        accounts.create("活存", AccountType.CURRENT, 800, minimumBalance = 1_000)

        val row = row("活存")

        assertTrue(row.belowMinimum)
        assertEquals("餘額低於存款下限", row.warningHint)
    }

    @Test
    fun rowShowsNoWarningWhenBalanceEqualsTheMinimum() {
        accounts.create("活存", AccountType.CURRENT, 1_000, minimumBalance = 1_000)

        val row = row("活存")

        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
    }

    @Test
    fun rowShowsNoWarningForAnAccountWithoutMinimum() {
        accounts.create("活存", AccountType.CURRENT, -300)

        val row = row("活存")

        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
    }

    @Test
    fun archivedAccountBelowItsMinimumShowsTheWarningToo() {
        val account = accounts.create("舊戶", AccountType.CURRENT, 100, minimumBalance = 500)
        accounts.archive(account.id)

        val row = row("舊戶", showArchived = true)

        assertTrue(row.archived)
        assertTrue(row.belowMinimum)
        assertEquals("餘額低於存款下限", row.warningHint)
    }

    @Test
    fun warningFollowsTheBalanceAfterAnExpenseOnToday() {
        val account = accounts.create("活存", AccountType.CURRENT, 1_000, minimumBalance = 1_000)
        assertFalse(row("活存").belowMinimum)

        expense(account.id, 1)

        assertTrue(row("活存").belowMinimum)
    }

    @Test
    fun warningCountsARecordDatedAfterToday() {
        val account = accounts.create("活存", AccountType.CURRENT, 1_050, minimumBalance = 1_000)
        assertFalse(row("活存").belowMinimum)

        expense(account.id, 100, date = CalendarDate(2099, 12, 31))

        val row = row("活存")
        assertTrue(row.belowMinimum)
        assertEquals("NT$ 950", row.balanceText)
    }

    @Test
    fun warningGoesAwayAfterAFutureIncomeRaisesTheBalanceToTheMinimum() {
        val account = accounts.create("活存", AccountType.CURRENT, 800, minimumBalance = 1_000)
        assertTrue(row("活存").belowMinimum)

        income(account.id, 200, date = CalendarDate(2099, 1, 1))

        assertFalse(row("活存").belowMinimum)
    }

    @Test
    fun warningFollowsTransfersOnBothAccounts() {
        val from = accounts.create("甲", AccountType.CURRENT, 1_500, minimumBalance = 1_000)
        val to = accounts.create("乙", AccountType.CURRENT, 900, minimumBalance = 1_000)
        assertFalse(row("甲").belowMinimum)
        assertTrue(row("乙").belowMinimum)

        transactions.add(
            TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 10, 3), 600, accountId = from.id, toAccountId = to.id),
        )

        assertTrue(row("甲").belowMinimum)
        assertFalse(row("乙").belowMinimum)
    }

    @Test
    fun warningFollowsDeletingARecordAndChangingTheMinimum() {
        val account = accounts.create("活存", AccountType.CURRENT, 1_000, minimumBalance = 1_000)
        val record = expense(account.id, 10)
        assertTrue(row("活存").belowMinimum)

        transactions.delete(record.id)
        assertFalse(row("活存").belowMinimum)

        accounts.update(account.id, name = "活存", initialBalance = 1_000, minimumBalance = 1_001)
        assertTrue(row("活存").belowMinimum)
    }

    @Test
    fun changingTheListFilterKeepsTheWarningOfActiveAccounts() {
        accounts.create("活存", AccountType.CURRENT, 10, minimumBalance = 20)

        assertTrue(row("活存", showArchived = false).belowMinimum)
        assertTrue(row("活存", showArchived = true).belowMinimum)
    }

    @Test
    fun rowsCompareTheMinimumAtTheLimitsOfTheAmounts() {
        accounts.create("下限零", AccountType.CASH, -1, minimumBalance = 0)
        accounts.create("下限零平", AccountType.CASH, 0, minimumBalance = 0)
        accounts.create("上限差", AccountType.CURRENT, 999_999_998, minimumBalance = 999_999_999)
        accounts.create("上限平", AccountType.CURRENT, 999_999_999, minimumBalance = 999_999_999)
        val over = accounts.create("超額", AccountType.CURRENT, 999_999_999, minimumBalance = 999_999_999)
        income(over.id, 500_000_501)
        val under = accounts.create("超負", AccountType.CURRENT, -999_999_999, minimumBalance = 0)
        expense(under.id, 1)

        assertTrue(row("下限零").belowMinimum)
        assertFalse(row("下限零平").belowMinimum)
        assertTrue(row("上限差").belowMinimum)
        assertFalse(row("上限平").belowMinimum)
        assertEquals("NT$ 1,500,000,500", row("超額").balanceText)
        assertFalse(row("超額").belowMinimum)
        assertEquals("-NT$ 1,000,000,000", row("超負").balanceText)
        assertTrue(row("超負").belowMinimum)
    }

    @Test
    fun aTransferMovesTheWarningAndALaterDatedTransferMovesItAgain() {
        val sender = accounts.create("轉出", AccountType.CURRENT, 2_000, minimumBalance = 1_500)
        val receiver = accounts.create("轉入", AccountType.CURRENT, 400, minimumBalance = 1_000)
        assertEquals("NT$ 2,000", row("轉出").balanceText)
        assertFalse(row("轉出").belowMinimum)
        assertEquals("NT$ 400", row("轉入").balanceText)
        assertTrue(row("轉入").belowMinimum)

        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 10, 3), 600, accountId = sender.id, toAccountId = receiver.id))
        assertEquals("NT$ 1,400", row("轉出").balanceText)
        assertTrue(row("轉出").belowMinimum)
        assertEquals("NT$ 1,000", row("轉入").balanceText)
        assertFalse(row("轉入").belowMinimum)

        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2099, 12, 21), 1, accountId = sender.id, toAccountId = receiver.id))
        assertEquals("NT$ 1,399", row("轉出").balanceText)
        assertTrue(row("轉出").belowMinimum)
        assertEquals("NT$ 1,001", row("轉入").balanceText)
        assertFalse(row("轉入").belowMinimum)
    }

    // The summary line of a card: type, maturity date, and rate.

    @Test
    fun summaryOfAFixedDepositHasTypeDateAndRate() {
        accounts.create("一年期定存", AccountType.FIXED_DEPOSIT, 100_000, CalendarDate(2027, 3, 15), InterestRate.parse("1.55"))

        assertEquals("定存 · 2027/03/15、1.55%", row("一年期定存").summaryText)
    }

    @Test
    fun summaryOfAFixedDepositSkipsAMissingDateOrRate() {
        accounts.create("無日期", AccountType.FIXED_DEPOSIT, 1, interestRate = InterestRate.parse("2"))
        accounts.create("無利率", AccountType.FIXED_DEPOSIT, 1, CalendarDate(2027, 1, 2))
        accounts.create("皆無", AccountType.FIXED_DEPOSIT, 1)

        assertEquals("定存 · 2%", row("無日期").summaryText)
        assertEquals("定存 · 2027/01/02", row("無利率").summaryText)
        assertEquals("定存", row("皆無").summaryText)
    }

    @Test
    fun summaryOfOtherTypesIsTheTypeOnly() {
        accounts.create("現金", AccountType.CASH, 3_200)
        accounts.create("郵局活存", AccountType.CURRENT, 8_500)

        assertEquals("隨身現金", row("現金").summaryText)
        assertEquals("活存", row("郵局活存").summaryText)
    }

    @Test
    fun otherColumnsKeepTheirStageOneTexts() {
        accounts.create("零錢包", AccountType.CASH, -1_200, minimumBalance = 0)

        val row = row("零錢包")

        assertEquals("-NT$ 1,200", row.balanceText)
        assertEquals("隨身現金", row.typeLabel)
        assertEquals("-", row.detailText)
    }

    // The archive dialog: it closes for success and for "already archived", and stays open when the save fails.

    private class FaultyAccountRepository(private val inner: AccountRepository) : AccountRepository {
        var failSave = false
        var failRead = false
        var cancelSave = false
        override fun get(id: String): Account? {
            if (failRead) throw IllegalStateException("read failed")
            return inner.get(id)
        }
        override fun getAll(): List<Account> {
            if (failRead) throw IllegalStateException("read failed")
            return inner.getAll()
        }
        override fun save(account: Account) {
            if (cancelSave) throw CancellationException("scope cancelled")
            if (failSave) throw IllegalStateException("disk full")
            inner.save(account)
        }
    }

    // The account is found for the first read (the name lookup) and is gone for every later read.
    private class VanishingAccountRepository(private val inner: AccountRepository) : AccountRepository {
        private var reads = 0
        override fun get(id: String): Account? = if (reads++ == 0) inner.get(id) else null
        override fun getAll(): List<Account> = inner.getAll()
        override fun save(account: Account) = inner.save(account)
    }

    private fun modelWithFailingSave(): Pair<AccountListModel, FaultyAccountRepository> {
        val repo = FaultyAccountRepository(accountRepo)
        return AccountListModel(AccountService(repo, InMemoryPointsRecordRepository(), InMemoryCardRepository()), BalanceService(repo, transactionRepo, InMemoryPointsRecordRepository())) to repo
    }

    @Test
    fun archivingAnActiveAccountSucceedsAndClosesTheDialog() {
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)

        val outcome = model.archive(a.id)

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存A)已封存。"), outcome)
        assertTrue(outcome.closesArchiveDialog)
    }

    @Test
    fun archivingAnAlreadyArchivedAccountFailsAndClosesTheDialog() {
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)
        model.archive(a.id)

        val outcome = model.archive(a.id)

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(活存A)已封存。"), outcome)
        assertTrue(outcome.closesArchiveDialog)
    }

    @Test
    fun archivingAnAccountThatNoLongerExistsFailsAndClosesTheDialog() {
        val outcome = model.archive("nope")

        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶已不存在。"), outcome)
        assertTrue(outcome.closesArchiveDialog)
    }

    @Test
    fun aFailedSaveOfTheArchiveKeepsTheDialogOpenWithTheArchiveMessage() {
        val (failing, repo) = modelWithFailingSave()
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)
        repo.failSave = true

        val outcome = failing.archive(a.id)

        assertEquals(ActionOutcome.Failure("封存失敗，請重新操作。", retryable = true), outcome)
        assertFalse(outcome.closesArchiveDialog)
        assertFalse(accounts.get(a.id)!!.archived)
    }

    @Test
    fun anAccountThatVanishesDuringTheArchiveKeepsTheDialogOpenWithTheArchiveMessage() {
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)
        val repo = VanishingAccountRepository(accountRepo)
        val vanishing = AccountListModel(AccountService(repo, InMemoryPointsRecordRepository(), InMemoryCardRepository()), BalanceService(repo, transactionRepo, InMemoryPointsRecordRepository()))

        val outcome = vanishing.archive(a.id)

        assertEquals(ActionOutcome.Failure("封存失敗，請重新操作。", retryable = true), outcome)
        assertFalse(outcome.closesArchiveDialog)
    }

    @Test
    fun theArchiveCanBeRetriedAfterAFailedSave() {
        val (failing, repo) = modelWithFailingSave()
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)
        repo.failSave = true
        failing.archive(a.id)
        repo.failSave = false

        val retry = failing.archive(a.id)

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(活存A)已封存。"), retry)
        assertTrue(accounts.get(a.id)!!.archived)
    }

    @Test
    fun aFailedSaveOfTheRestoreShowsTheRestoreMessage() {
        val (failing, repo) = modelWithFailingSave()
        val a = accounts.create(name = "活存A", type = AccountType.CURRENT, initialBalance = 0)
        accounts.archive(a.id)
        repo.failSave = true

        val outcome = failing.unarchive(a.id)

        assertEquals(ActionOutcome.Failure("還原失敗，請重新操作。", retryable = true), outcome)
    }

    @Test
    fun aStateFailureLeavesTheAccountAsItWasAndTheEditCheckNamesTheArchivedAccount() {
        val old = accounts.create("舊薪轉戶", AccountType.CURRENT, 450)
        accounts.archive(old.id)
        val active = accounts.create("零錢包", AccountType.CASH, 800, minimumBalance = 1_000)

        assertEquals(ActionOutcome.Failure("編輯失敗，此帳戶(舊薪轉戶)已封存，無法編輯。"), model.checkEditable(old.id))
        model.archive(old.id)
        assertTrue(accounts.get(old.id)!!.archived)
        model.unarchive(active.id)
        assertFalse(accounts.get(active.id)!!.archived)
    }

    @Test
    fun aFailedSaveOfTheRestoreKeepsTheAccountArchivedAndTheRestoreCanBeRetried() {
        val (failing, repo) = modelWithFailingSave()
        val old = accounts.create("舊薪轉戶", AccountType.CURRENT, 450)
        accounts.archive(old.id)
        repo.failSave = true

        failing.unarchive(old.id)

        assertTrue(accounts.get(old.id)!!.archived)

        repo.failSave = false
        assertEquals(ActionOutcome.Success("還原成功，此帳戶(舊薪轉戶)已還原。"), failing.unarchive(old.id))
        assertFalse(accounts.get(old.id)!!.archived)
    }

    @Test
    fun aFailedQueryGivesTheQueryFailureMessageAndTheTableKeepsThePreviousRows() {
        val repo = FaultyAccountRepository(accountRepo)
        val failing = AccountListModel(AccountService(repo, InMemoryPointsRecordRepository(), InMemoryCardRepository()), BalanceService(repo, transactionRepo, InMemoryPointsRecordRepository()))
        accounts.create("一年期定存", AccountType.FIXED_DEPOSIT, 100_000)
        accounts.create("現金", AccountType.CASH, 3_200)
        val first = failing.load(false)
        assertEquals(listOf("一年期定存", "現金"), first.rows.map { it.name })

        repo.failRead = true
        assertFailsWith<IllegalStateException> { failing.load(false) }

        // The screen keeps the last list and shows the message: the table still holds the same rows.
        assertEquals(AccountListTable.Rows(first.rows), accountListTable(first, loading = false, loadFailed = true))

        repo.failRead = false
        assertEquals(listOf("一年期定存", "現金"), failing.load(false).rows.map { it.name })
    }

    @Test
    fun aCancelledSaveIsNotReportedAsAFailedSave() {
        val repo = FaultyAccountRepository(accountRepo)
        val cancelling = AccountListModel(AccountService(repo, InMemoryPointsRecordRepository(), InMemoryCardRepository()), BalanceService(repo, transactionRepo, InMemoryPointsRecordRepository()))
        val active = accounts.create("活存A", AccountType.CURRENT, 0)
        val old = accounts.create("活存B", AccountType.CURRENT, 0)
        accounts.archive(old.id)
        repo.cancelSave = true

        assertFailsWith<CancellationException> { cancelling.archive(active.id) }
        assertFailsWith<CancellationException> { cancelling.unarchive(old.id) }
    }

    // The table area: Loading, empty, the list, and a failed load that keeps the previous list.

    private val oneRow = AccountListState(
        listOf(AccountRow("1", "錢包", "隨身現金", "NT$ 1", "-", archived = false)),
        "NT$ 1",
    )

    @Test
    fun beforeTheFirstLoadTheTableShowsLoading() {
        assertEquals(AccountListTable.Loading, accountListTable(state = null, loading = true, loadFailed = false))
    }

    @Test
    fun withNoListAndNoLoadRunningTheTableStillShowsLoading() {
        assertEquals(AccountListTable.Loading, accountListTable(state = null, loading = false, loadFailed = false))
    }

    @Test
    fun loadedWithoutAccountsShowsTheEmptyMessage() {
        val table = accountListTable(AccountListState(emptyList(), "NT$ 0"), loading = false, loadFailed = false)

        assertEquals(AccountListTable.Empty("尚無帳戶，請先新增帳戶。"), table)
    }

    @Test
    fun loadedWithAccountsShowsTheRows() {
        assertEquals(AccountListTable.Rows(oneRow.rows), accountListTable(oneRow, loading = false, loadFailed = false))
    }

    @Test
    fun aFailedLoadKeepsThePreviousRows() {
        assertEquals(AccountListTable.Rows(oneRow.rows), accountListTable(oneRow, loading = false, loadFailed = true))
    }

    @Test
    fun aFailedFirstLoadShowsNoRowsAndNoLoading() {
        assertEquals(AccountListTable.Unavailable, accountListTable(null, loading = false, loadFailed = true))
    }

    @Test
    fun theLoadingTableWithAPreviousListStillShowsThatList() {
        assertEquals(AccountListTable.Rows(oneRow.rows), accountListTable(oneRow, loading = true, loadFailed = false))
    }
}
