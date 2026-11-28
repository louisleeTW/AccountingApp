package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * What the table area of the account list draws, in order: the cards and the title 點數 above the first points card
 * (帳戶管理-帳戶列表.md, headings 資料表格 and 窄版呈現; frames `stage-4 帳戶列表 含點數群組` 212:2 and
 * `stage-4 帳戶列表 顯示已封存 含點數群組` 212:144).
 */
class AccountListEntriesTest {
    private val accountRepository = InMemoryAccountRepository()
    private val recordRepository = InMemoryPointsRecordRepository()
    private val accounts = AccountService(accountRepository, pointsRecords = recordRepository, cards = InMemoryCardRepository())
    private val balances = BalanceService(accountRepository, InMemoryTransactionRepository(), recordRepository)
    private val model = AccountListModel(accounts, balances)

    private fun pointsAccount(name: String, unit: String = "點", initial: Long = 0) =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = unit, initialPoints = initial)

    private fun entriesOf(showArchived: Boolean): List<AccountListEntry> {
        val table = accountListTable(model.load(showArchived), loading = false, loadFailed = false)
        return assertIs<AccountListTable.Rows>(table).entries
    }

    private fun AccountListEntry.text(): String = when (this) {
        is AccountListEntry.PointsTitle -> "title:$text"
        is AccountListEntry.Card -> "card:${row.name}"
    }

    @Test
    fun theTitleStandsAboveTheFirstPointsCardAndAfterEveryOtherCard() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        pointsAccount("信用卡點數", "點", 1234)
        pointsAccount("航空哩程", "哩", 12500)

        val entries = entriesOf(showArchived = false)

        assertEquals(listOf("card:活存 A", "title:點數", "card:信用卡點數", "card:航空哩程"), entries.map { it.text() })
    }

    @Test
    fun noTitleShowsWhenNoPointsAccountShows() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        accounts.create("現金", AccountType.CASH, 5)

        val entries = entriesOf(showArchived = false)

        assertEquals(listOf("card:活存 A", "card:現金"), entries.map { it.text() })
    }

    @Test
    fun anArchivedPointsAccountAloneShowsNoTitleWhileTheArchivedSwitchIsOff() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        val old = pointsAccount("舊哩程帳戶", "哩", 3000)
        accounts.archive(old.id)

        assertEquals(listOf("card:活存 A"), entriesOf(showArchived = false).map { it.text() })
        assertEquals(listOf("card:活存 A", "title:點數", "card:舊哩程帳戶"), entriesOf(showArchived = true).map { it.text() })
    }

    @Test
    fun anArchivedPointsCardComesAfterTheActiveOnesUnderTheSameTitle() {
        pointsAccount("信用卡點數")
        val old = pointsAccount("舊哩程帳戶", "哩", 3000)
        accounts.archive(old.id)

        val entries = entriesOf(showArchived = true)

        assertEquals(listOf("title:點數", "card:信用卡點數", "card:舊哩程帳戶"), entries.map { it.text() })
    }

    @Test
    fun onlyPointsAccountsGiveTheTitleFirstAndTheCardsAfterIt() {
        pointsAccount("信用卡點數")

        assertEquals(listOf("title:點數", "card:信用卡點數"), entriesOf(showArchived = false).map { it.text() })
    }

    @Test
    fun aPointsAccountAddedLaterAppearsAfterTheNextLoadWithTheTitle() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        assertEquals(listOf("card:活存 A"), entriesOf(showArchived = false).map { it.text() })

        pointsAccount("航空哩程", "哩", 12500)

        assertEquals(listOf("card:活存 A", "title:點數", "card:航空哩程"), entriesOf(showArchived = false).map { it.text() })
    }

    @Test
    fun aFailedLoadKeepsTheEntriesOfTheLastListWithTheTitle() {
        pointsAccount("信用卡點數")
        val state = model.load(showArchived = false)

        val table = accountListTable(state, loading = false, loadFailed = true)

        assertEquals(listOf("title:點數", "card:信用卡點數"), assertIs<AccountListTable.Rows>(table).entries.map { it.text() })
    }

    @Test
    fun aListWithNoAccountShowsTheEmptyTextAndNoEntry() {
        val table = accountListTable(model.load(showArchived = false), loading = false, loadFailed = false)

        assertEquals(AccountListTable.Empty("尚無帳戶，請先新增帳戶。"), table)
    }

    @Test
    fun everyEntryOfTheListHasItsOwnKey() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        accounts.create("現金", AccountType.CASH, 5)
        pointsAccount("信用卡點數")
        pointsAccount("航空哩程", "哩", 12500)

        val keys = entriesOf(showArchived = false).map { it.key }

        assertEquals(5, keys.size)
        assertEquals(5, keys.toSet().size)
    }

    @Test
    fun aGivenTitleShowsNothingWhenNoRowIsAPointsRow() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        val rows = model.load(showArchived = false).rows

        val entries = accountListEntries(rows, "點數")

        assertEquals(listOf("card:活存 A"), entries.map { it.text() })
    }
}
