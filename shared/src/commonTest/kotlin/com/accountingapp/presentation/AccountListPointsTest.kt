package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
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
    private val accounts = AccountService(accountRepository, pointsRecords = recordRepository, cards = InMemoryCardRepository())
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
    fun theOrderOfSeveralActiveAccountsOfEachPartIsByNameWhenArchivedAccountsAreHidden() {
        accounts.create("Acc C", AccountType.CURRENT, 0)
        accounts.create("Acc A", AccountType.CURRENT, 0)
        accounts.archive(accounts.create("Acc B", AccountType.CURRENT, 0).id)
        pointsAccount("Pts D")
        pointsAccount("Pts C")
        accounts.archive(pointsAccount("Pts A").id)

        val hidden = model.load(showArchived = false)
        val shown = model.load(showArchived = true)

        assertEquals(listOf("Acc A", "Acc C", "Pts C", "Pts D"), hidden.rows.map { it.name })
        assertEquals(listOf(false, false, true, true), hidden.rows.map { it.isPoints })
        assertEquals("點數", hidden.pointsGroupTitle)
        assertEquals(listOf("Acc A", "Acc C", "Acc B", "Pts C", "Pts D", "Pts A"), shown.rows.map { it.name })
        assertEquals(listOf(false, false, false, true, true, true), shown.rows.map { it.isPoints })
        assertEquals(listOf(false, false, true, false, false, true), shown.rows.map { it.archived })
        assertEquals("點數", shown.pointsGroupTitle)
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
    fun theRowsOfThreePointsAccountsShowTheUnitTheMinusSignAndNoSecondLineNoWarningNoMaturityNoRate() {
        pointsAccount("P1", unit = "點", initial = 1_234)
        val negative = pointsAccount("P2", unit = "哩", initial = 3)
        pointsAccount("P3", unit = "點", initial = 0)
        recordRepository.save(
            PointsRecord(
                id = "seed", accountId = negative.id, type = PointsRecordType.DECREASE, points = 8, date = day,
                note = "", origin = PointsRecordOrigin.MANUAL, savedAt = 0, createdOrder = 1,
            ),
        )

        val loaded = model.load(showArchived = false).rows
        val rows = loaded.associateBy { it.name }

        assertEquals(listOf("P1", "P2", "P3"), loaded.map { it.name })
        assertEquals("1,234 點", rows.getValue("P1").balanceText)
        assertEquals("-5 哩", rows.getValue("P2").balanceText)
        assertEquals("0 點", rows.getValue("P3").balanceText)
        for (row in rows.values) {
            assertEquals("點數", row.typeLabel)
            assertNull(row.twdValueText)
            assertFalse(row.belowMinimum)
            assertNull(row.warningHint)
            assertEquals("-", row.detailText)
            assertEquals("點數", row.summaryText)
            assertTrue(row.isPoints)
        }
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
    fun theTotalAssetsTextIsTheSameBeforeThePointsAccountExistsAfterItIsAddedAndAfterTheDecrease() {
        accounts.create("Main", AccountType.CURRENT, 10_000)
        val beforeState = model.load(showArchived = false)

        val account = pointsAccount("Pts", initial = 1_234)
        val added = model.load(showArchived = false)
        points.add(account.id, PointsRecordType.DECREASE, 34, day)
        val decreased = model.load(showArchived = false)
        val row = decreased.rows.single { it.name == "Pts" }

        assertEquals("NT$ 10,000", beforeState.totalText)
        assertEquals(listOf("Main"), beforeState.rows.map { it.name })
        assertNull(beforeState.pointsGroupTitle)
        assertEquals("1,234 點", added.rows.single { it.name == "Pts" }.balanceText)
        assertEquals("NT$ 10,000", added.totalText)
        assertEquals("1,200 點", decreased.rows.single { it.name == "Pts" }.balanceText)
        assertEquals("NT$ 10,000", decreased.totalText)
        assertNull(row.twdValueText)
        assertFalse(row.balanceText.contains("約 NT$"))
        assertFalse(row.summaryText.contains("約 NT$"))
    }

    @Test
    fun aBalanceOfAbout3000MillionShowsInFullInTheListAfterTwoIncreasesOf999999999() {
        val account = pointsAccount("Pts", initial = 999_999_999)

        points.add(account.id, PointsRecordType.INCREASE, 999_999_999, day)
        val first = model.load(showArchived = false).rows.single().balanceText
        points.add(account.id, PointsRecordType.INCREASE, 999_999_999, day)
        val second = model.load(showArchived = false).rows.single().balanceText

        assertEquals("1,999,999,998 點", first)
        assertEquals("2,999,999,997 點", second)
        assertEquals(2_999_999_997L, points.balanceOf(account.id))
    }

    @Test
    fun anArchivedPointsRowShowsItsBalanceTextAndTheArchivedFlagAndStaysOutOfTheDefaultList() {
        val account = pointsAccount("Pts", initial = 100)
        points.add(account.id, PointsRecordType.INCREASE, 20, day)
        points.add(account.id, PointsRecordType.DECREASE, 10, day)

        accounts.archive(account.id)
        val archivedRow = model.load(showArchived = true).rows.single()
        val hiddenRows = model.load(showArchived = false).rows

        assertEquals(100L, accounts.get(account.id)!!.initialPoints)
        assertEquals(2, points.list(account.id).size)
        assertEquals(110L, points.balanceOf(account.id))
        assertEquals("110 點", archivedRow.balanceText)
        assertTrue(archivedRow.archived)
        assertTrue(hiddenRows.isEmpty())
    }

    @Test
    fun theRestoreOfAnArchivedPointsAccountAllowsRecordAddEditAndDeleteAgain() {
        val account = pointsAccount("Pts", initial = 100)
        val increase = points.add(account.id, PointsRecordType.INCREASE, 20, day)
        points.add(account.id, PointsRecordType.DECREASE, 10, day)
        accounts.archive(account.id)

        accounts.unarchive(account.id)
        val added = points.add(account.id, PointsRecordType.INCREASE, 5, day)
        val afterAdd = points.balanceOf(account.id)
        points.update(account.id, added.id, 7, day)
        val afterUpdate = points.balanceOf(account.id)
        points.delete(account.id, added.id)
        val afterDelete = points.balanceOf(account.id)
        val rowAfter = model.load(showArchived = false).rows.single()

        assertEquals(115L, afterAdd)
        assertEquals(117L, afterUpdate)
        assertEquals(110L, afterDelete)
        assertEquals("110 點", rowAfter.balanceText)
        assertEquals(listOf(increase.id), points.list(account.id).filter { it.type == PointsRecordType.INCREASE }.map { it.id })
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
    fun anEditThatBreaksTheDuplicateNameAndTheBalanceRuleAnswersWithTheFirstFailedCheckOfTheScenarioTable() {
        accounts.create("Other", AccountType.CURRENT, 0)
        val account = pointsAccount("Pts", initial = 10)
        points.add(account.id, PointsRecordType.DECREASE, 5, day)
        val formModel = AccountFormModel(accounts)
        val input = AddAccountForm(name = "other", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "2")

        accounts.archive(account.id)
        val archived = formModel.update(account.id, input)
        accounts.unarchive(account.id)
        val duplicate = formModel.update(account.id, input)
        val balance = formModel.update(account.id, AddAccountForm(name = "Pts2", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "2"))

        assertEquals(AccountSaveOutcome.GoBack("儲存失敗，此帳戶(Pts)已封存，無法編輯。"), archived)
        assertEquals(AccountSaveOutcome.NameError("此帳戶名稱已存在。"), duplicate)
        assertEquals(AccountSaveOutcome.Failed("儲存失敗，點數餘額不可低於 0。"), balance)
        assertEquals("other", input.name)
        assertEquals("2", input.initialPointsText)
        assertEquals("Pts", accounts.get(account.id)!!.name)
        assertEquals(10L, accounts.get(account.id)!!.initialPoints)
        assertEquals(5L, points.balanceOf(account.id))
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
