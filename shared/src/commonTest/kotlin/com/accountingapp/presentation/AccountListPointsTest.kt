package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The account list of stage 4 with points accounts (specification 帳戶管理-帳戶列表, heading 資料表格), the refusal
 * message of the account form (帳戶管理-新增編輯, 情境), and the places that do not show points records.
 */
class AccountListPointsTest {
    private val day = CalendarDate(2026, 11, 28)
    private val accountRepository = InMemoryAccountRepository()
    private val recordRepository = InMemoryPointsRecordRepository()
    private val transactionRepository = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepository, pointsRecords = recordRepository)
    private val points = PointsService(recordRepository, accountRepository)
    private val balances = BalanceService(accountRepository, transactionRepository, recordRepository)
    private val model = AccountListModel(accounts, balances)

    private fun pointsAccount(name: String, unit: String = "點", initial: Long = 0) =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = unit, initialPoints = initial)

    private fun names(showArchived: Boolean) = model.load(showArchived).rows.map { it.name }

    // ---- order and the group title ----

    @Test
    fun theAccountsThatAreNotPointsAccountsComeFirstThenThePointsGroup() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        val zed = pointsAccount("Z")
        accounts.archive(zed.id)
        pointsAccount("B")

        val hidden = model.load(showArchived = false)
        val shown = model.load(showArchived = true)

        assertEquals(listOf("活存 A", "B"), hidden.rows.map { it.name })
        assertEquals("點數", hidden.pointsGroupTitle)
        assertEquals(listOf("活存 A", "B", "Z"), shown.rows.map { it.name })
        assertEquals("點數", shown.pointsGroupTitle)
    }

    @Test
    fun thePointsRowsStartAfterTheLastRowThatIsNotAPointsRow() {
        accounts.create("zeta 活存", AccountType.CURRENT, 0)
        pointsAccount("Alpha 點")

        val rows = model.load(showArchived = false).rows

        assertEquals(listOf(false, true), rows.map { it.isPoints })
        assertEquals(listOf("zeta 活存", "Alpha 點"), rows.map { it.name })
    }

    @Test
    fun withoutAPointsAccountNoPointsTitleShows() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        accounts.create("現金", AccountType.CASH, 5)

        assertNull(model.load(showArchived = false).pointsGroupTitle)
        assertNull(model.load(showArchived = true).pointsGroupTitle)
    }

    @Test
    fun anEmptyListHasNoPointsTitleAndStaysEmpty() {
        val state = model.load(showArchived = true)

        assertTrue(state.rows.isEmpty())
        assertNull(state.pointsGroupTitle)
        assertEquals(AccountListTable.Empty("尚無帳戶，請先新增帳戶。"), accountListTable(state, loading = false, loadFailed = false))
    }

    @Test
    fun anArchivedPointsAccountAloneShowsNoTitleUntilShowArchivedIsOn() {
        accounts.create("活存 A", AccountType.CURRENT, 100)
        val archived = pointsAccount("Z")
        accounts.archive(archived.id)

        assertNull(model.load(showArchived = false).pointsGroupTitle)
        assertEquals("點數", model.load(showArchived = true).pointsGroupTitle)
    }

    @Test
    fun onlyPointsAccountsGiveTheTitleAndNoOtherRow() {
        pointsAccount("B")

        val state = model.load(showArchived = false)

        assertEquals(listOf("B"), state.rows.map { it.name })
        assertEquals("點數", state.pointsGroupTitle)
    }

    @Test
    fun insideEachPartActiveAccountsComeFirstThenByNameIgnoringCase() {
        accounts.create("b現金", AccountType.CASH, 0)
        val archivedNormal = accounts.create("a活存", AccountType.CURRENT, 0)
        accounts.archive(archivedNormal.id)
        accounts.create("C定存", AccountType.CURRENT, 0)
        pointsAccount("d哩")
        val archivedPoints = pointsAccount("a點")
        accounts.archive(archivedPoints.id)
        pointsAccount("C點")
        pointsAccount("b點")

        assertEquals(
            listOf("b現金", "C定存", "a活存", "b點", "C點", "d哩", "a點"),
            names(showArchived = true),
        )
    }

    @Test
    fun theArchivedFlagOfAPointsRowIsSetAndTheOtherRowsStayActive() {
        val archived = pointsAccount("Z")
        accounts.archive(archived.id)
        pointsAccount("B")

        val rows = model.load(showArchived = true).rows

        assertEquals(listOf(false, true), rows.map { it.archived })
    }

    // ---- the row of a points account ----

    @Test
    fun aPointsRowShowsTheTypePointsAndTheBalanceWithItsUnit() {
        pointsAccount("航空哩程", unit = "哩", initial = 1_234)

        val row = model.load(showArchived = false).rows.single()

        assertEquals("點數", row.typeLabel)
        assertEquals("1,234 哩", row.balanceText)
        assertTrue(row.isPoints)
    }

    @Test
    fun aPointsRowHasNoSecondLineNoWarningAndNoMaturityOrRate() {
        pointsAccount("航空哩程", initial = 1_234)

        val row = model.load(showArchived = false).rows.single()

        assertNull(row.twdValueText)
        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
        assertEquals("-", row.detailText)
        assertEquals("點數", row.summaryText)
    }

    @Test
    fun aNegativePointsBalanceIsWrittenWithTheMinusSignBeforeTheNumber() {
        val account = pointsAccount("回饋點", initial = 0)
        recordRepository.save(
            PointsRecord(
                id = "seed", accountId = account.id, type = PointsRecordType.DECREASE, points = 5, date = day,
                note = "", origin = PointsRecordOrigin.MANUAL, savedAt = 0, createdOrder = 1,
            ),
        )

        assertEquals("-5 點", model.load(showArchived = false).rows.single().balanceText)
    }

    @Test
    fun aPointsAccountWithInitialPoints1234AndADecreaseOf34Shows1200AndLeavesTheTotalAssets() {
        accounts.create("活存 A", AccountType.CURRENT, 10_000)
        val account = pointsAccount("回饋點", initial = 1_234)
        val before = model.load(showArchived = false).totalText

        points.add(account.id, PointsRecordType.DECREASE, 34, day)
        val after = model.load(showArchived = false)

        assertEquals("1,200 點", after.rows.single { it.isPoints }.balanceText)
        assertEquals("NT$ 10,000", before)
        assertEquals(before, after.totalText)
    }

    @Test
    fun theTotalAssetsOfTheListDoNotCountAPointsAccountAtAll() {
        pointsAccount("回饋點", initial = 999_999_999)

        assertEquals("NT$ 0", model.load(showArchived = false).totalText)
    }

    @Test
    fun aRecordWithAFutureDateCountsInTheBalanceShownInTheList() {
        val account = pointsAccount("回饋點", initial = 10)
        points.add(account.id, PointsRecordType.INCREASE, 5, CalendarDate(2099, 1, 1))

        assertEquals("15 點", model.load(showArchived = false).rows.single().balanceText)
    }

    @Test
    fun theRowsThatAreNotPointsRowsKeepTheirFormatAndFlag() {
        accounts.create("活存 A", AccountType.CURRENT, 1_200)
        pointsAccount("B", initial = 3)

        val row = model.load(showArchived = false).rows.first()

        assertEquals("NT$ 1,200", row.balanceText)
        assertFalse(row.isPoints)
        assertEquals("活存", row.typeLabel)
    }

    // ---- the account form: the refusal message ----

    @Test
    fun editingTheInitialPointsFrom10To2WhenTheBalanceIs5IsRefusedWithTheFormMessageAndKeepsTheAccount() {
        val account = pointsAccount("回饋點", initial = 10)
        points.add(account.id, PointsRecordType.DECREASE, 5, day)
        val form = AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "2")

        val outcome = AccountFormModel(accounts).update(account.id, form)

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，點數餘額不可低於 0。"), outcome)
        assertEquals(10L, accounts.get(account.id)!!.initialPoints)
        assertEquals("2", form.initialPointsText)
    }

    @Test
    fun anInitialPointsEditThatKeepsOrRaisesTheBalanceIsSavedEvenWhenTheResultIsBelowZero() {
        val account = pointsAccount("回饋點", initial = 10)
        recordRepository.save(
            PointsRecord(
                id = "seed", accountId = account.id, type = PointsRecordType.DECREASE, points = 15, date = day,
                note = "", origin = PointsRecordOrigin.MANUAL, savedAt = 0, createdOrder = 1,
            ),
        )
        val formModel = AccountFormModel(accounts)

        val same = formModel.update(account.id, AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "10"))
        val higher = formModel.update(account.id, AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "12"))

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(回饋點)已更新。"), same)
        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(回饋點)已更新。"), higher)
        assertEquals(12L, accounts.get(account.id)!!.initialPoints)
    }

    @Test
    fun theRefusalMessageIsNotTheGeneralRetryMessageAndTheArchivedAndDuplicateChecksComeFirst() {
        val account = pointsAccount("回饋點", initial = 10)
        pointsAccount("另一個", initial = 0)
        points.add(account.id, PointsRecordType.DECREASE, 5, day)
        val formModel = AccountFormModel(accounts)

        val duplicate = formModel.update(account.id, AddAccountForm(name = "另一個", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "2"))
        val longUnit = formModel.update(account.id, AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "哩哩哩哩哩哩", initialPointsText = "2"))
        accounts.archive(account.id)
        val archived = formModel.update(account.id, AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "2"))

        assertEquals(AccountSaveOutcome.NameError("此帳戶名稱已存在。"), duplicate)
        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), longUnit)
        assertEquals(AccountSaveOutcome.GoBack("儲存失敗，此帳戶(回饋點)已封存，無法編輯。"), archived)
    }

    @Test
    fun theRefusalMessageIsOnlyForThePointsBalanceAndNotForAnotherFailure() {
        val message = "儲存失敗，點數餘額不可低於 0。"
        val account = pointsAccount("回饋點", initial = 10)
        val outcome = AccountFormModel(accounts).update(
            account.id,
            AddAccountForm(name = "回饋點", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "10"),
        )

        assertIs<AccountSaveOutcome.Saved>(outcome)
        assertFalse(outcome.toString().contains(message))
    }

    // ---- the places that do not show points records ----

    @Test
    fun aPointsRecordDoesNotShowInTheMonthList() {
        val account = pointsAccount("回饋點", initial = 10)
        points.add(account.id, PointsRecordType.INCREASE, 5, day)
        val monthly = MonthlyService(transactionRepository, InMemoryCategoryRepository(), accountRepository, InMemoryStoreRepository())

        val data = monthly.monthData(YearMonth(2026, 11))

        assertTrue(data.records.isEmpty())
        assertEquals(0L, data.expense.total)
        assertEquals(0L, data.income.total)
    }
}
