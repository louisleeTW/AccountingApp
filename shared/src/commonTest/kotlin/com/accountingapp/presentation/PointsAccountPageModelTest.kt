package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A record store whose reads and writes can be told to fail, and then to work again. */
private class PointsPageFlakyRecords(private val inner: PointsRecordRepository) : PointsRecordRepository by inner {
    var failReads = false
    var failWrites = false

    /** A read or a write that ends with a cancellation: the user left the screen while it ran. */
    var cancelReads = false
    var cancelWrites = false

    /** The next successful write ends in a store whose reads fail: the write works, the reload after it does not. */
    var failReadsAfterNextWrite = false

    override fun getOf(accountId: String): List<PointsRecord> {
        if (cancelReads) throw CancellationException("left the screen")
        if (failReads) throw IllegalStateException("read failed")
        return inner.getOf(accountId)
    }

    override fun save(record: PointsRecord) {
        if (cancelWrites) throw CancellationException("left the screen")
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(record)
        endOfWrite()
    }

    override fun delete(id: String) {
        if (cancelWrites) throw CancellationException("left the screen")
        if (failWrites) throw IllegalStateException("write failed")
        inner.delete(id)
        endOfWrite()
    }

    private fun endOfWrite() {
        if (failReadsAfterNextWrite) {
            failReadsAfterNextWrite = false
            failReads = true
        }
    }
}

/** An account store whose reads of one account can be told to fail. */
private class PointsPageFlakyAccounts(private val inner: AccountRepository) : AccountRepository by inner {
    var failGet = false

    override fun get(id: String): Account? {
        if (failGet) throw IllegalStateException("read failed")
        return inner.get(id)
    }
}

/**
 * The points account page of 帳戶管理-點數帳戶 (headings 點數帳戶, 點數紀錄 Dialog, 捨棄變更 Dialog, 刪除 Dialog) over the
 * in-memory services. The account 航空哩程 has the unit 點. [seed] writes a record straight into the store, so a test can start
 * from a balance that the service itself would not reach (-5 after a card reward was cancelled).
 */
class PointsAccountPageModelTest {
    private val today = CalendarDate(2026, 11, 28)
    private val accountStore = PointsPageFlakyAccounts(InMemoryAccountRepository())
    private val recordStore = PointsPageFlakyRecords(InMemoryPointsRecordRepository())
    private val accounts = AccountService(accountStore, recordStore, InMemoryCardRepository())
    private var now = 1_000L
    private val points = PointsService(recordStore, accountStore, clock = { now })
    private val memory = PointsPageMemory()
    private var seeded = 0

    private fun pointsAccount(initialPoints: Long = 0, name: String = "航空哩程", unit: String = "點"): Account =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = unit, initialPoints = initialPoints)

    private fun seed(
        account: Account,
        type: PointsRecordType,
        amount: Long,
        date: CalendarDate = CalendarDate(2026, 11, 1),
        note: String = "",
        origin: PointsRecordOrigin = PointsRecordOrigin.MANUAL,
        savedAt: Long = 0,
    ): PointsRecord {
        seeded += 1
        val record = PointsRecord(
            id = "seed-$seeded",
            accountId = account.id,
            type = type,
            points = amount,
            date = date,
            note = note,
            origin = origin,
            savedAt = savedAt,
            createdOrder = 100L + seeded,
        )
        recordStore.save(record)
        return record
    }

    private fun modelOf(account: Account) = PointsAccountPageModel(account.id, points, accounts, { today }, memory)

    private fun opened(account: Account): PointsAccountPageModel =
        modelOf(account).also {
            it.open()
            it.load()
        }

    /** The state of an account whose balance is -5 (a decrease of 3 and a decrease of 2, no initial points). */
    private fun negativeBalance(): Pair<Account, PointsAccountPageModel> {
        val account = pointsAccount()
        seed(account, PointsRecordType.DECREASE, 3, note = "三點")
        seed(account, PointsRecordType.DECREASE, 2, note = "兩點")
        return account to opened(account)
    }

    private fun PointsAccountPageModel.recordDialog(): PointsRecordDialogState = assertNotNull(state.recordDialog)

    /** The tap on 儲存 and the write that it starts. */
    private fun PointsAccountPageModel.saveNow(): PointsPageState {
        assertTrue(beginSave())
        return save()
    }

    private fun PointsAccountPageModel.confirmDeleteNow(): PointsPageState {
        assertTrue(beginDelete())
        return confirmDelete()
    }

    private fun storedPoints(account: Account): List<Long> = recordStore.getOf(account.id).map { it.points }

    private fun rowIdOf(model: PointsAccountPageModel, note: String): String = model.state.rows.first { it.noteText == note }.id

    // ---- 頁面操作: title and balance ----

    @Test
    fun theHeaderShowsTheAccountNameAndTheBalanceWithTheUnit() {
        val account = pointsAccount(initialPoints = 1_234)

        val model = opened(account)

        assertEquals("航空哩程", model.state.title)
        assertEquals("1,234 點", model.state.balanceText)
    }

    @Test
    fun aNegativeBalanceIsWrittenWithTheMinusBeforeTheNumber() {
        val (_, model) = negativeBalance()

        assertEquals("-5 點", model.state.balanceText)
    }

    @Test
    fun theBalanceCountsTheInitialPointsAndEveryRecordAlsoOneDatedAfterToday() {
        val account = pointsAccount(initialPoints = 100)
        seed(account, PointsRecordType.INCREASE, 50, date = CalendarDate(2027, 1, 1))
        seed(account, PointsRecordType.DECREASE, 30)

        assertEquals("120 點", opened(account).state.balanceText)
    }

    @Test
    fun anActiveAccountShowsTheButtonsAddAndReduce() {
        val model = opened(pointsAccount())

        assertTrue(model.state.showsAddAndReduce)
        assertFalse(model.state.archived)
    }

    @Test
    fun anArchivedAccountShowsNeitherAddNorReduce() {
        val account = pointsAccount()
        accounts.archive(account.id)

        val model = opened(account)

        assertFalse(model.state.showsAddAndReduce)
        assertTrue(model.state.archived)
    }

    private fun archivedAccountWithACardReward(): Account {
        val account = pointsAccount(initialPoints = 100, name = "Pts Z")
        seed(account, PointsRecordType.INCREASE, 20, note = "M1")
        seed(account, PointsRecordType.INCREASE, 5, origin = PointsRecordOrigin.CARD_REWARD, note = "R1")
        accounts.archive(account.id)
        return account
    }

    @Test
    fun anArchivedAccountShowsItsName() {
        assertEquals("Pts Z", opened(archivedAccountWithACardReward()).state.title)
    }

    @Test
    fun anArchivedAccountShowsTheBalanceWithTheCardRewardCounted() {
        assertEquals("125 點", opened(archivedAccountWithACardReward()).state.balanceText)
    }

    @Test
    fun theButtonAndColumnTextsAreThoseOfTheDocument() {
        assertEquals("返回", PointsPageTexts.BACK)
        assertEquals("增加", PointsPageTexts.ADD)
        assertEquals("減少", PointsPageTexts.REDUCE)
        assertEquals(listOf("日期", "類型", "點數", "備註", "動作"), PointsPageTexts.COLUMNS)
        assertEquals("編輯", PointsRecordAction.EDIT.label)
        assertEquals("刪除", PointsRecordAction.DELETE.label)
    }

    // ---- 資料表格 ----

    @Test
    fun twoRecordsOfTheSameDateShowTheOneSavedLaterFirst() {
        val account = pointsAccount()
        // The record that is saved later is created first, so the order of creation cannot give the same list.
        seed(account, PointsRecordType.INCREASE, 20, note = "後存", savedAt = 200)
        seed(account, PointsRecordType.INCREASE, 10, note = "先存", savedAt = 100)

        val rows = opened(account).state.rows

        assertEquals(listOf("後存", "先存"), rows.map { it.noteText })
    }

    @Test
    fun theRowsAreSortedByDateDescendingBeforeTheSaveTime() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 1, date = CalendarDate(2026, 10, 30), note = "十月", savedAt = 900)
        seed(account, PointsRecordType.INCREASE, 2, date = CalendarDate(2026, 11, 20), note = "新", savedAt = 100)
        seed(account, PointsRecordType.INCREASE, 3, date = CalendarDate(2026, 11, 10), note = "中", savedAt = 500)

        val rows = opened(account).state.rows

        assertEquals(listOf("新", "中", "十月"), rows.map { it.noteText })
    }

    @Test
    fun aRowShowsTheDateAsYyyySlashMmSlashDd() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, date = CalendarDate(2026, 3, 9))

        assertEquals("2026/03/09", opened(account).state.rows.single().dateText)
    }

    @Test
    fun anIncreaseRowShowsTheTypeIncreaseAndAPlusBeforeThePoints() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 2_000)

        val row = opened(account).state.rows.single()

        assertEquals("增加", row.typeText)
        assertEquals("+2,000 點", row.pointsText)
        assertTrue(row.isIncrease)
    }

    @Test
    fun aDecreaseRowShowsTheTypeDecreaseAndAMinusBeforeThePoints() {
        val account = pointsAccount(initialPoints = 1_000)
        seed(account, PointsRecordType.DECREASE, 300)

        val row = opened(account).state.rows.single()

        assertEquals("減少", row.typeText)
        assertEquals("-300 點", row.pointsText)
        assertFalse(row.isIncrease)
    }

    @Test
    fun aRowShowsTheNoteAndItsFullTextAsTheTooltip() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "兌換機票折抵")

        val row = opened(account).state.rows.single()

        assertEquals("兌換機票折抵", row.noteText)
        assertEquals("兌換機票折抵", row.noteTooltip)
    }

    @Test
    fun aRecordWithoutANoteShowsADashAsItsNote() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "")

        assertEquals("-", opened(account).state.rows.single().noteText)
    }

    @Test
    fun aCardRewardRecordShowsTheTypeIncreaseTheNoteCardRewardAndNoAction() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 234, origin = PointsRecordOrigin.CARD_REWARD, note = "刷卡 2026/10")

        val row = opened(account).state.rows.single()

        assertEquals("增加", row.typeText)
        assertEquals("+234 點", row.pointsText)
        assertEquals("信用卡回饋", row.noteText)
        assertEquals("信用卡回饋", row.noteTooltip)
        assertEquals(emptyList(), row.actions)
    }

    @Test
    fun aManualRecordOfAnActiveAccountShowsTheIconsEditAndDelete() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)

        assertEquals(
            listOf(PointsRecordAction.EDIT, PointsRecordAction.DELETE),
            opened(account).state.rows.single().actions,
        )
    }

    @Test
    fun anArchivedAccountShowsNoActionOnAnyRow() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        seed(account, PointsRecordType.INCREASE, 234, origin = PointsRecordOrigin.CARD_REWARD)
        accounts.archive(account.id)

        val rows = opened(account).state.rows

        assertEquals(2, rows.size)
        assertTrue(rows.all { it.actions.isEmpty() })
    }

    @Test
    fun anAccountWithoutRecordsShowsTheEmptyText() {
        val model = opened(pointsAccount())

        assertEquals("尚無點數紀錄。", model.state.emptyText)
        assertEquals(emptyList(), model.state.rows)
    }

    @Test
    fun anAccountWithARecordShowsNoEmptyText() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)

        assertNull(opened(account).state.emptyText)
    }

    // ---- 載入 ----

    @Test
    fun enteringThePageShowsLoadingUntilTheReadEnds() {
        val model = modelOf(pointsAccount())

        val entered = model.open()

        assertTrue(entered.loading)
        assertTrue(model.needsLoad)
        assertFalse(model.load().loading)
        assertFalse(model.needsLoad)
    }

    @Test
    fun enteringThePageForTheFirstTimeShowsNoRowWhileTheReadRuns() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "已存在")

        val entered = modelOf(account).open()

        assertEquals(emptyList(), entered.rows)
    }

    @Test
    fun aSuccessfulReadShowsTheBalanceAndTheListWithoutAMessage() {
        val account = pointsAccount(initialPoints = 7)
        seed(account, PointsRecordType.INCREASE, 5)

        val state = opened(account).state

        assertNull(state.message)
        assertNull(state.leave)
        assertEquals(1, state.rows.size)
        assertEquals("12 點", state.balanceText)
    }

    @Test
    fun aFailedFirstReadShowsTheQueryFailureAndNoRows() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        recordStore.failReads = true

        val model = opened(account)

        assertEquals("查詢失敗，請重新操作。", model.state.message?.text)
        assertTrue(model.state.message?.isError == true)
        assertEquals(emptyList(), model.state.rows)
        assertFalse(model.state.loading)
    }

    @Test
    fun aFailedReadOnALaterEntryKeepsTheRowsAndTheBalanceOfTheLastSuccessfulRead() {
        val account = pointsAccount(initialPoints = 7)
        seed(account, PointsRecordType.INCREASE, 5, note = "上次")
        opened(account)
        recordStore.failReads = true

        val second = opened(account)

        assertEquals("查詢失敗，請重新操作。", second.state.message?.text)
        assertEquals(listOf("上次"), second.state.rows.map { it.noteText })
        assertEquals("12 點", second.state.balanceText)
        assertEquals("航空哩程", second.state.title)
    }

    @Test
    fun aFailedReadOnALaterEntryKeepsTheEmptyTextOfAnEmptyPage() {
        val account = pointsAccount()
        opened(account)
        recordStore.failReads = true

        val second = opened(account)

        assertEquals("尚無點數紀錄。", second.state.emptyText)
        assertEquals(emptyList(), second.state.rows)
        assertEquals("查詢失敗，請重新操作。", second.state.message?.text)
    }

    @Test
    fun aFailedFirstReadOfAnEmptyPageShowsNoEmptyText() {
        val account = pointsAccount()
        recordStore.failReads = true

        val model = opened(account)

        assertNull(model.state.emptyText)
        assertEquals("查詢失敗，請重新操作。", model.state.message?.text)
    }

    @Test
    fun aCancelledReadOfTheLoadIsNotAQueryFailure() {
        val model = modelOf(pointsAccount())
        model.open()
        recordStore.cancelReads = true

        assertFailsWith<CancellationException> { model.load() }
        assertNull(model.state.message)
    }

    @Test
    fun aFailedReadShowsNoButtonsWhenNothingWasReadBefore() {
        val account = pointsAccount()
        recordStore.failReads = true

        assertFalse(opened(account).state.showsAddAndReduce)
    }

    @Test
    fun aRetryAfterAFailedReadShowsTheRows() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "好")
        recordStore.failReads = true
        val failed = opened(account)
        recordStore.failReads = false

        failed.open()
        failed.load()

        assertEquals(listOf("好"), failed.state.rows.map { it.noteText })
        assertNull(failed.state.message)
    }

    @Test
    fun theTwoQueryFailuresOfTwoEntriesAreTwoMessagesOfTheSameText() {
        val account = pointsAccount()
        recordStore.failReads = true
        val model = opened(account)
        val first = assertNotNull(model.state.message)

        model.open()
        model.load()
        val second = assertNotNull(model.state.message)

        assertEquals(first.text, second.text)
        assertTrue(second.serial > first.serial)
    }

    @Test
    fun aFailedReadOfTheAccountOnEntryIsAQueryFailureAndTheUserStaysOnThePage() {
        val account = pointsAccount()
        accountStore.failGet = true

        val model = opened(account)

        assertEquals("查詢失敗，請重新操作。", model.state.message?.text)
        assertNull(model.state.leave)
    }

    // ---- 以網址開啟本頁 ----

    @Test
    fun aMissingAccountReturnsToTheListWithTheMessageThatItIsGone() {
        val model = PointsAccountPageModel("no-such-account", points, accounts, { today }, memory)
        model.open()

        val state = model.load()

        assertEquals("查看失敗，此帳戶已不存在。", state.leave?.message)
    }

    @Test
    fun anAccountThatIsNotAPointsAccountReturnsToTheListWithTheMessageThatItIsNotOne() {
        val current = accounts.create("活存", AccountType.CURRENT, 100)
        val model = modelOf(current)
        model.open()

        val state = model.load()

        assertEquals("查看失敗，此帳戶不是點數帳戶。", state.leave?.message)
    }

    @Test
    fun everyOtherAccountTypeIsRefusedAsNotAPointsAccount() {
        for (type in listOf(AccountType.CURRENT, AccountType.FIXED_DEPOSIT, AccountType.CASH)) {
            val other = accounts.create("帳戶 $type", type, 0)
            val model = modelOf(other)
            model.open()

            assertEquals("查看失敗，此帳戶不是點數帳戶。", model.load().leave?.message)
        }
    }

    @Test
    fun anActiveOrArchivedPointsAccountShowsThePageWithoutALeave() {
        val active = pointsAccount(name = "使用中")
        val archived = pointsAccount(name = "已封存")
        accounts.archive(archived.id)

        assertNull(opened(active).state.leave)
        assertNull(opened(archived).state.leave)
    }

    // ---- 點擊增加、減少按鈕 ----

    @Test
    fun theButtonAddOpensTheRecordDialogOfTypeIncrease() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.INCREASE)

        assertEquals(PointsRecordType.INCREASE, model.recordDialog().type)
        assertEquals("增加點數", model.recordDialog().title)
        assertNull(model.recordDialog().recordId)
    }

    @Test
    fun theButtonReduceOpensTheRecordDialogOfTypeDecrease() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.DECREASE)

        assertEquals(PointsRecordType.DECREASE, model.recordDialog().type)
        assertEquals("減少點數", model.recordDialog().title)
    }

    @Test
    fun aTapOnAddOfAnArchivedAccountOpensNoDialogAndReloadsWithTheError() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "舊")
        val model = opened(account)
        accounts.archive(account.id)

        val state = model.tapAdd(PointsRecordType.INCREASE)

        assertNull(state.recordDialog)
        assertEquals("新增失敗，此帳戶(航空哩程)已封存。", state.message?.text)
        assertTrue(state.message?.isError == true)
        assertTrue(state.archived)
        assertFalse(state.showsAddAndReduce)
        assertTrue(state.rows.single().actions.isEmpty())
    }

    @Test
    fun theReduceTapOfAnArchivedAccountGivesTheSameMessage() {
        val account = pointsAccount()
        val model = opened(account)
        accounts.archive(account.id)

        assertEquals("新增失敗，此帳戶(航空哩程)已封存。", model.tapAdd(PointsRecordType.DECREASE).message?.text)
    }

    @Test
    fun aTapOnAddWhileTheReadRunsStartsNothing() {
        val model = modelOf(pointsAccount())
        model.open()

        val state = model.tapAdd(PointsRecordType.INCREASE)

        assertNull(state.recordDialog)
        assertNull(state.message)
    }

    @Test
    fun aTapOnAddOrAnIconWhileADialogIsOpenStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        model.tapAdd(PointsRecordType.INCREASE)
        val before = model.state

        model.tapAdd(PointsRecordType.DECREASE)
        model.tapEdit(rowId)
        model.tapDelete(rowId)

        assertEquals(before, model.state)
    }

    @Test
    fun aFailedReadOfTheAccountOnATapShowsTheQueryFailureAndOpensNoDialog() {
        val model = opened(pointsAccount())
        accountStore.failGet = true

        val state = model.tapAdd(PointsRecordType.INCREASE)

        assertNull(state.recordDialog)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
    }

    @Test
    fun editWithAFailedReadOfTheRecordsShowsTheQueryFailureAndOpensNoDialog() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        recordStore.failReads = true

        val state = model.tapEdit(rowId)

        assertNull(state.recordDialog)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
    }

    @Test
    fun deleteWithAFailedReadOfTheRecordsShowsTheQueryFailureAndOpensNoDialog() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        recordStore.failReads = true

        val state = model.tapDelete(rowId)

        assertNull(state.deleteDialog)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
    }

    @Test
    fun aCancelledSaveIsNotAFailure() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        assertTrue(model.beginSave())
        recordStore.cancelWrites = true

        assertFailsWith<CancellationException> { model.save() }
        assertNull(model.state.recordDialog?.message)
    }

    @Test
    fun aCancelledDeleteIsNotAFailure() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        assertTrue(model.beginDelete())
        recordStore.cancelWrites = true

        assertFailsWith<CancellationException> { model.confirmDelete() }
        assertNull(model.state.deleteDialog?.message)
    }

    // ---- 點擊 edit icon ----

    @Test
    fun editOfAnIncreaseRecordOpensTheDialogFilledWithTheValuesOfTheRecord() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 500, date = CalendarDate(2026, 11, 10), note = "活動贈點")
        val model = opened(account)

        model.tapEdit(model.state.rows.single().id)

        val dialog = model.recordDialog()
        assertEquals("編輯增加紀錄", dialog.title)
        assertEquals("500", dialog.input.pointsText)
        assertEquals(CalendarDate(2026, 11, 10), dialog.input.date)
        assertEquals("活動贈點", dialog.input.note)
        assertEquals(PointsRecordType.INCREASE, dialog.type)
    }

    @Test
    fun editOfADecreaseRecordOpensTheDialogWithTheTitleOfADecrease() {
        val account = pointsAccount(initialPoints = 1_000)
        seed(account, PointsRecordType.DECREASE, 300, note = "兌換")
        val model = opened(account)

        model.tapEdit(model.state.rows.single().id)

        assertEquals("編輯減少紀錄", model.recordDialog().title)
        assertEquals("300", model.recordDialog().input.pointsText)
        assertEquals(PointsRecordType.DECREASE, model.recordDialog().type)
    }

    @Test
    fun editOnAnArchivedAccountOpensNoDialogAndReloadsWithTheError() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        accounts.archive(account.id)

        val state = model.tapEdit(rowId)

        assertNull(state.recordDialog)
        assertEquals("編輯失敗，此帳戶(航空哩程)已封存。", state.message?.text)
        assertTrue(state.message?.isError == true)
        assertTrue(state.archived)
    }

    @Test
    fun editOfARecordThatIsGoneOpensNoDialogAndReloadsTheListWithTheError() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "將消失")
        seed(account, PointsRecordType.INCREASE, 6, note = "留下")
        val model = opened(account)
        val rowId = model.state.rows.first { it.noteText == "將消失" }.id
        recordStore.delete(gone.id)

        val state = model.tapEdit(rowId)

        assertNull(state.recordDialog)
        assertEquals("編輯失敗，此點數紀錄已不存在。", state.message?.text)
        assertEquals(listOf("留下"), state.rows.map { it.noteText })
    }

    @Test
    fun editChecksTheArchivedAccountBeforeTheMissingRecord() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        accounts.archive(account.id)
        recordStore.delete(gone.id)

        assertEquals("編輯失敗，此帳戶(航空哩程)已封存。", model.tapEdit(rowId).message?.text)
    }

    @Test
    fun editOfACardRewardRecordStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 234, origin = PointsRecordOrigin.CARD_REWARD)
        val model = opened(account)
        val before = model.state

        val state = model.tapEdit(before.rows.single().id)

        assertEquals(before, state)
    }

    // ---- 點擊 delete icon ----

    @Test
    fun deleteOfAnExistingRecordOnAnActiveAccountShowsTheDeleteDialog() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)

        val state = model.tapDelete(model.state.rows.single().id)

        assertFalse(assertNotNull(state.deleteDialog).saving)
    }

    @Test
    fun deleteOnAnArchivedAccountShowsNoDialogAndReloadsWithTheError() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        accounts.archive(account.id)

        val state = model.tapDelete(rowId)

        assertNull(state.deleteDialog)
        assertEquals("刪除失敗，此帳戶(航空哩程)已封存。", state.message?.text)
        assertTrue(state.archived)
    }

    @Test
    fun deleteOfARecordThatIsGoneShowsNoDialogAndReloadsTheListWithTheError() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "將消失")
        seed(account, PointsRecordType.INCREASE, 6, note = "留下")
        val model = opened(account)
        val rowId = model.state.rows.first { it.noteText == "將消失" }.id
        recordStore.delete(gone.id)

        val state = model.tapDelete(rowId)

        assertNull(state.deleteDialog)
        assertEquals("刪除失敗，此點數紀錄已不存在。", state.message?.text)
        assertEquals(listOf("留下"), state.rows.map { it.noteText })
    }

    @Test
    fun deleteChecksTheArchivedAccountBeforeTheMissingRecord() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        accounts.archive(account.id)
        recordStore.delete(gone.id)

        assertEquals("刪除失敗，此帳戶(航空哩程)已封存。", model.tapDelete(rowId).message?.text)
    }

    @Test
    fun deleteOfACardRewardRecordStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 234, origin = PointsRecordOrigin.CARD_REWARD)
        val model = opened(account)
        val before = model.state

        assertEquals(before, model.tapDelete(before.rows.single().id))
    }

    // ---- 點數紀錄 Dialog: fields ----

    @Test
    fun aNewRecordStartsWithEmptyPointsTodayAsTheDateAndAnEmptyNote() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.INCREASE)

        val input = model.recordDialog().input
        assertEquals("", input.pointsText)
        assertEquals(today, input.date)
        assertEquals("", input.note)
    }

    @Test
    fun theDialogKnowsTheUnitOfTheAccount() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.INCREASE)

        assertEquals("點", model.recordDialog().unit)
    }

    @Test
    fun theUnitOfTheAccountIsShownInTheBalanceAndTheRows() {
        val account = pointsAccount(initialPoints = 1_234, unit = "哩")
        seed(account, PointsRecordType.INCREASE, 5, note = "加")

        val model = opened(account)

        assertEquals("1,239 哩", model.state.balanceText)
        assertEquals("+5 哩", model.state.rows.single().pointsText)
    }

    @Test
    fun theDialogOfAnEditShowsTheUnitOfTheAccount() {
        val account = pointsAccount(unit = "哩")
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)

        model.tapEdit(model.state.rows.single().id)

        assertEquals("哩", model.recordDialog().unit)
    }

    @Test
    fun theDialogOfAnAddShowsTheUnitOfTheAccount() {
        val model = opened(pointsAccount(unit = "哩"))

        model.tapAdd(PointsRecordType.INCREASE)

        assertEquals("哩", model.recordDialog().unit)
    }

    @Test
    fun theLabelsPlaceholdersAndButtonsOfTheDialogAreThoseOfTheDocument() {
        assertEquals("點數 *", PointsPageTexts.POINTS_LABEL)
        assertEquals("請輸入點數", PointsPageTexts.POINTS_PLACEHOLDER)
        assertEquals("日期 *", PointsPageTexts.DATE_LABEL)
        assertEquals("yyyy/MM/dd", PointsPageTexts.DATE_PLACEHOLDER)
        assertEquals("備註", PointsPageTexts.NOTE_LABEL)
        assertEquals("選填備註", PointsPageTexts.NOTE_PLACEHOLDER)
        assertEquals("取消", PointsPageTexts.CANCEL)
        assertEquals("儲存", PointsPageTexts.SAVE)
    }

    @Test
    fun theDateOfTheDialogTakesAFutureDate() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        model.setDate(CalendarDate(2030, 1, 1))

        assertEquals(CalendarDate(2030, 1, 1), model.recordDialog().input.date)
        assertTrue(model.recordDialog().canSave)
    }

    @Test
    fun aRecordWithAFutureDateIsSavedWithThatDate() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.setDate(CalendarDate(2030, 1, 1))

        model.saveNow()

        assertEquals(CalendarDate(2030, 1, 1), stored(model).single().date)
    }

    private fun stored(model: PointsAccountPageModel): List<PointsRecord> = recordStore.getOf(model.accountId)

    // ---- 點數紀錄 Dialog: validation ----

    private var accountCounter = 0

    private fun pointsErrorOf(text: String): String? {
        accountCounter += 1
        val model = opened(pointsAccount(name = "點數帳戶 $accountCounter"))
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText(text)
        return model.recordDialog().pointsError
    }

    @Test
    fun pointsOverTheUpperLimitShowTheRangeMessage() {
        assertEquals("點數需介於 1 與 999,999,999 之間。", pointsErrorOf("1000000000"))
    }

    @Test
    fun pointsOfZeroShowTheRangeMessage() {
        assertEquals("點數需介於 1 與 999,999,999 之間。", pointsErrorOf("0"))
    }

    @Test
    fun aNegativeNumberShowsTheRangeMessage() {
        assertEquals("點數需介於 1 與 999,999,999 之間。", pointsErrorOf("-3"))
    }

    @Test
    fun pointsWithADecimalPartShowTheIntegerMessage() {
        assertEquals("點數需為整數。", pointsErrorOf("1.5"))
    }

    @Test
    fun textThatIsNotANumberShowsTheIntegerMessage() {
        assertEquals("點數需為整數。", pointsErrorOf("abc"))
    }

    @Test
    fun pointsAtBothLimitsShowNoMessage() {
        assertNull(pointsErrorOf("1"))
        assertNull(pointsErrorOf("999999999"))
    }

    @Test
    fun pointsWithThousandsCommasShowNoMessage() {
        assertNull(pointsErrorOf("1,234"))
    }

    @Test
    fun emptyPointsShowNoMessage() {
        assertNull(pointsErrorOf(""))
    }

    @Test
    fun aNoteOf101CharactersShowsTheLengthMessage() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)

        model.setNote("a".repeat(101))

        assertEquals("備註不可超過 100 字。", model.recordDialog().noteError)
    }

    @Test
    fun aNoteOf100CharactersShowsNoMessage() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)

        model.setNote("a".repeat(100))

        assertNull(model.recordDialog().noteError)
    }

    @Test
    fun theSaveButtonIsEnabledForANoteOfExactly100Characters() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        model.setNote("a".repeat(100))

        assertTrue(model.recordDialog().canSave)
    }

    @Test
    fun theSaveButtonIsEnabledAgainWhenTheNoteGoesFrom101To100Characters() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.setNote("a".repeat(101))
        assertFalse(model.recordDialog().canSave)

        model.setNote("a".repeat(100))

        assertEquals(SaveButtonLook.ENABLED, model.recordDialog().saveLook)
    }

    // ---- 點數紀錄 Dialog: the save button ----

    @Test
    fun theSaveButtonIsDisabledWhileThePointsAreEmptyAndShowsNoMessage() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.INCREASE)

        assertFalse(model.recordDialog().canSave)
        assertEquals(SaveButtonLook.DISABLED, model.recordDialog().saveLook)
        assertNull(model.recordDialog().pointsError)
    }

    @Test
    fun theSaveButtonIsEnabledWhenThePointsAreValid() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)

        model.setPointsText("5")

        assertTrue(model.recordDialog().canSave)
        assertEquals(SaveButtonLook.ENABLED, model.recordDialog().saveLook)
    }

    @Test
    fun theSaveButtonIsDisabledForEachPointsMessage() {
        for (text in listOf("0", "1000000000", "1.5", "x")) {
            val model = opened(pointsAccount(name = "帳戶$text"))
            model.tapAdd(PointsRecordType.INCREASE)
            model.setPointsText(text)

            assertNotNull(model.recordDialog().pointsError)
            assertFalse(model.recordDialog().canSave, text)
        }
    }

    @Test
    fun theSaveButtonIsDisabledWhileTheNoteShowsAMessage() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        model.setNote("a".repeat(101))

        assertFalse(model.recordDialog().canSave)
        assertEquals(SaveButtonLook.DISABLED, model.recordDialog().saveLook)
    }

    @Test
    fun theDisabledSaveButtonHasNoTitle() {
        val model = opened(pointsAccount())

        model.tapAdd(PointsRecordType.INCREASE)

        assertNull(model.recordDialog().saveTitle)
    }

    @Test
    fun aTapOnADisabledSaveButtonStartsNothing() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)

        assertFalse(model.beginSave())
        assertFalse(model.recordDialog().saving)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun anEditWithoutAChangeCanBeSaved() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "原")
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)

        assertTrue(model.recordDialog().canSave)
    }

    // ---- 點數紀錄 Dialog: the save ----

    @Test
    fun savingANewIncreaseClosesTheDialogReloadsTheListAndShowsTheSuccessMessage() {
        val account = pointsAccount(initialPoints = 10)
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("234")
        model.setNote("活動贈點")

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("新增成功，點數紀錄已建立。", state.message?.text)
        assertFalse(state.message!!.isError)
        assertEquals("244 點", state.balanceText)
        assertEquals(listOf("+234 點"), state.rows.map { it.pointsText })
        assertEquals("活動贈點", state.rows.single().noteText)
        assertEquals(today, stored(model).single().date)
        assertEquals(PointsRecordType.INCREASE, stored(model).single().type)
    }

    @Test
    fun savingANewDecreaseStoresADecreaseOfThePointsAndLowersTheBalance() {
        val account = pointsAccount(initialPoints = 1_000)
        val model = opened(account)
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("300")

        val state = model.saveNow()

        assertEquals("700 點", state.balanceText)
        assertEquals(listOf("-300 點"), state.rows.map { it.pointsText })
        assertEquals(PointsRecordType.DECREASE, stored(model).single().type)
    }

    @Test
    fun savingAnEditClosesTheDialogReloadsAndShowsTheUpdateMessageWithoutChangingTheType() {
        val account = pointsAccount(initialPoints = 100)
        seed(account, PointsRecordType.DECREASE, 30, note = "舊備註")
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)
        model.setPointsText("40")
        model.setNote("新備註")
        model.setDate(CalendarDate(2026, 11, 5))

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("儲存成功，點數紀錄已更新。", state.message?.text)
        assertFalse(state.message!!.isError)
        assertEquals("60 點", state.balanceText)
        val row = state.rows.single()
        assertEquals("-40 點", row.pointsText)
        assertEquals("新備註", row.noteText)
        assertEquals("2026/11/05", row.dateText)
        assertEquals("減少", row.typeText)
    }

    @Test
    fun savingADecreaseOf6OnABalanceOf5KeepsTheDialogOpenWithTheInputAndTheBalanceMessage() {
        val account = pointsAccount(initialPoints = 5)
        val model = opened(account)
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("6")
        model.setNote("兌換")
        model.setDate(CalendarDate(2026, 11, 3))

        val state = model.saveNow()

        val dialog = assertNotNull(state.recordDialog)
        assertEquals("儲存失敗，點數餘額不可低於 0。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(PointsRecordInput("6", CalendarDate(2026, 11, 3), "兌換"), dialog.input)
        assertFalse(dialog.saving)
        assertEquals(emptyList(), stored(model))
        assertEquals("5 點", state.balanceText)
    }

    // The seven rows of the example table of 帳戶管理.md#點數帳戶, balance -5 點, through the dialog.

    @Test
    fun row1AddingADecreaseOf1AtMinus5IsRefused() {
        val (account, model) = negativeBalance()
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("1")

        val state = model.saveNow()

        assertEquals("儲存失敗，點數餘額不可低於 0。", state.recordDialog?.message?.text)
        assertEquals(listOf(3L, 2L), storedPoints(account))
    }

    @Test
    fun row2AddingAnIncreaseOf3AtMinus5IsSavedAndTheBalanceIsMinus2() {
        val (_, model) = negativeBalance()
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("3")

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("新增成功，點數紀錄已建立。", state.message?.text)
        assertEquals("-2 點", state.balanceText)
    }

    @Test
    fun row3ChangingADecreaseFrom3To1AtMinus5IsSavedAndTheBalanceIsMinus3() {
        val (_, model) = negativeBalance()
        model.tapEdit(rowIdOf(model, "三點"))
        model.setPointsText("1")

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("儲存成功，點數紀錄已更新。", state.message?.text)
        assertEquals("-3 點", state.balanceText)
    }

    @Test
    fun row4ChangingOnlyTheNoteOrTheDateAtMinus5IsSavedAndTheBalanceStaysMinus5() {
        val (_, model) = negativeBalance()
        model.tapEdit(rowIdOf(model, "三點"))
        model.setNote("改備註")
        model.setDate(CalendarDate(2026, 10, 1))

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("-5 點", state.balanceText)
        assertTrue(state.rows.any { it.noteText == "改備註" && it.dateText == "2026/10/01" })
    }

    @Test
    fun row5ChangingAnIncreaseFrom10To2AtMinus5IsRefusedAndTheRecordKeeps10() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 10, note = "加十")
        seed(account, PointsRecordType.DECREASE, 15, note = "減十五")
        val model = opened(account)
        assertEquals("-5 點", model.state.balanceText)
        model.tapEdit(rowIdOf(model, "加十"))
        model.setPointsText("2")

        val state = model.saveNow()

        assertEquals("儲存失敗，點數餘額不可低於 0。", state.recordDialog?.message?.text)
        assertEquals(listOf(10L, 15L), storedPoints(account))
    }

    @Test
    fun row6DeletingAnIncreaseOf3AtMinus5IsRefused() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.DECREASE, 8, note = "減八")
        val model = opened(account)
        assertEquals("-5 點", model.state.balanceText)
        model.tapDelete(rowIdOf(model, "加三"))

        val state = model.confirmDeleteNow()

        assertEquals("刪除失敗，點數餘額不可低於 0。", state.deleteDialog?.message?.text)
        assertEquals(listOf(3L, 8L), storedPoints(account))
    }

    @Test
    fun row7DeletingADecreaseOf3AtMinus5SucceedsAndTheBalanceIsMinus2() {
        val (_, model) = negativeBalance()
        model.tapDelete(rowIdOf(model, "三點"))

        val state = model.confirmDeleteNow()

        assertNull(state.deleteDialog)
        assertEquals("刪除成功，點數紀錄已被刪除。", state.message?.text)
        assertEquals("-2 點", state.balanceText)
    }

    @Test
    fun aSaveOnAnAccountThatWasArchivedMeanwhileClosesTheDialogReloadsAndShowsTheArchivedError() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        accounts.archive(account.id)

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("儲存失敗，此帳戶(航空哩程)已封存。", state.message?.text)
        assertTrue(state.message!!.isError)
        assertTrue(state.archived)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun anEditSaveOnAnAccountThatWasArchivedMeanwhileShowsTheSameError() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)
        accounts.archive(account.id)

        assertEquals("儲存失敗，此帳戶(航空哩程)已封存。", model.saveNow().message?.text)
    }

    @Test
    fun anEditSaveOfARecordThatIsGoneClosesTheDialogReloadsAndShowsTheMissingError() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "將消失")
        seed(account, PointsRecordType.INCREASE, 6, note = "留下")
        val model = opened(account)
        model.tapEdit(rowIdOf(model, "將消失"))
        recordStore.delete(gone.id)

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("儲存失敗，此點數紀錄已不存在。", state.message?.text)
        assertTrue(state.message!!.isError)
        assertEquals(listOf("留下"), state.rows.map { it.noteText })
    }

    @Test
    fun theSaveChecksTheArchivedAccountBeforeTheMissingRecord() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)
        accounts.archive(account.id)
        recordStore.delete(gone.id)

        assertEquals("儲存失敗，此帳戶(航空哩程)已封存。", model.saveNow().message?.text)
    }

    @Test
    fun theSaveChecksTheMissingRecordBeforeTheBalance() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 10, note = "加十")
        seed(account, PointsRecordType.DECREASE, 12, note = "減十二")
        val model = opened(account)
        model.tapEdit(rowIdOf(model, "加十"))
        model.setPointsText("2")
        recordStore.delete(gone.id)

        assertEquals("儲存失敗，此點數紀錄已不存在。", model.saveNow().message?.text)
    }

    @Test
    fun theSaveChecksTheMissingRecordBeforeTheWriteFailure() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "加五")
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)
        model.setPointsText("6")
        recordStore.delete(gone.id)
        recordStore.failWrites = true

        assertEquals("儲存失敗，此點數紀錄已不存在。", model.saveNow().message?.text)
    }

    @Test
    fun theSaveChecksTheBalanceBeforeTheWrite() {
        val account = pointsAccount(initialPoints = 5)
        val model = opened(account)
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("6")
        recordStore.failWrites = true

        val state = model.saveNow()

        assertEquals("儲存失敗，點數餘額不可低於 0。", state.recordDialog?.message?.text)
    }

    @Test
    fun aFailedWriteKeepsTheDialogOpenWithTheInputAndShowsTheRetryMessage() {
        val account = pointsAccount(initialPoints = 5)
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("4")
        model.setNote("備註")
        recordStore.failWrites = true

        val state = model.saveNow()

        val dialog = assertNotNull(state.recordDialog)
        assertEquals("儲存失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(PointsRecordInput("4", today, "備註"), dialog.input)
        assertFalse(dialog.saving)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun aTapOnSaveAfterAFailedWriteSavesWhenTheWriteWorksAgain() {
        val account = pointsAccount(initialPoints = 5)
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("4")
        recordStore.failWrites = true
        model.saveNow()
        recordStore.failWrites = false

        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("新增成功，點數紀錄已建立。", state.message?.text)
        assertEquals(listOf(4L), storedPoints(account))
        assertEquals("9 點", state.balanceText)
    }

    @Test
    fun twoFailedSavesGiveTwoMessagesOfTheSameTextWithGrowingSerials() {
        val model = opened(pointsAccount(initialPoints = 5))
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("4")
        recordStore.failWrites = true
        val first = assertNotNull(model.saveNow().recordDialog?.message)

        val second = assertNotNull(model.saveNow().recordDialog?.message)

        assertEquals(first.text, second.text)
        assertTrue(second.serial > first.serial)
    }

    @Test
    fun aFailedReadAfterASuccessfulSaveShowsTheQueryFailureAndKeepsTheRows() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "舊")
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("4")
        assertTrue(model.beginSave())
        recordStore.failReadsAfterNextWrite = true

        val state = model.save()

        assertNull(state.recordDialog)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertEquals(listOf("舊"), state.rows.map { it.noteText })
    }

    // ---- the saving state and the repeated tap ----

    @Test
    fun theTapOnSaveShowsTheSavingMaskBeforeTheWriteRuns() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        assertTrue(model.beginSave())

        assertTrue(model.recordDialog().saving)
        assertEquals(SaveButtonLook.SAVING, model.recordDialog().saveLook)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun aSecondTapOnSaveWhileTheSaveRunsStartsNothing() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        assertTrue(model.beginSave())

        val secondTap = model.beginSave()
        model.save()

        assertFalse(secondTap)
        assertEquals(listOf(5L), storedPoints(account))
    }

    @Test
    fun aSecondTapOnSaveWhileTheSaveRunsShowsTheSuccessMessageOnceAndNoOtherMessage() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        val serialBefore = model.state.message?.serial ?: 0L
        assertTrue(model.beginSave())

        model.beginSave()
        model.save()
        model.save()

        assertEquals(UserMessage("新增成功，點數紀錄已建立。", false, serialBefore + 1L), model.state.message)
    }

    @Test
    fun theWriteDoesNothingWhenNoTapStartedTheSave() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        model.save()

        assertEquals(emptyList(), stored(model))
        assertNotNull(model.state.recordDialog)
    }

    @Test
    fun aTapOnSaveAfterTheSaveEndedAndTheDialogIsGoneStartsNothing() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.saveNow()

        val tapAfterTheSave = model.beginSave()
        model.save()

        assertFalse(tapAfterTheSave)
        assertEquals(listOf(5L), storedPoints(account))
    }

    @Test
    fun theInputCannotChangeWhileTheSaveRuns() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.beginSave()

        model.setPointsText("9")
        model.setNote("改")
        model.setDate(CalendarDate(2020, 1, 1))

        assertEquals(PointsRecordInput("5", today, ""), model.recordDialog().input)
    }

    @Test
    fun cancelDoesNothingWhileTheSaveRuns() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.beginSave()

        assertEquals(FormCancelResult.Ignored, model.cancelRecordDialog())
        assertNotNull(model.state.recordDialog)
    }

    @Test
    fun aTapOnAnIconOrAddWhileTheSaveRunsStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.beginSave()
        val before = model.state

        model.tapAdd(PointsRecordType.DECREASE)
        model.tapEdit(rowId)
        model.tapDelete(rowId)

        assertEquals(before, model.state)
    }

    @Test
    fun theMessageOfAFailedSaveIsClearedWhenTheNextSaveStarts() {
        val model = opened(pointsAccount(initialPoints = 5))
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("6")
        model.saveNow()
        assertNotNull(model.recordDialog().message)

        model.setPointsText("5")
        model.beginSave()

        assertNull(model.recordDialog().message)
    }

    @Test
    fun aRefusedSaveCanBeFixedAndSavedAgain() {
        val account = pointsAccount(initialPoints = 5)
        val model = opened(account)
        model.tapAdd(PointsRecordType.DECREASE)
        model.setPointsText("6")
        model.saveNow()

        model.setPointsText("5")
        val state = model.saveNow()

        assertNull(state.recordDialog)
        assertEquals("0 點", state.balanceText)
    }

    // ---- 點擊取消或關閉 Dialog and 捨棄變更 Dialog ----

    @Test
    fun cancelOfAFormWithoutAChangeClosesTheDialog() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)

        val result = model.cancelRecordDialog()

        assertEquals(FormCancelResult.Leave, result)
        assertNull(model.state.recordDialog)
    }

    @Test
    fun cancelOfAChangedPointsFieldAsksToDiscard() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")

        val result = model.cancelRecordDialog()

        assertEquals(FormCancelResult.ShowDiscardDialog, result)
        assertTrue(model.recordDialog().discardOpen)
    }

    @Test
    fun cancelOfAChangedDateAsksToDiscard() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setDate(CalendarDate(2026, 11, 1))

        assertEquals(FormCancelResult.ShowDiscardDialog, model.cancelRecordDialog())
    }

    @Test
    fun cancelOfAChangedNoteAsksToDiscard() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setNote("x")

        assertEquals(FormCancelResult.ShowDiscardDialog, model.cancelRecordDialog())
    }

    @Test
    fun cancelOfAnEditWithoutAChangeClosesTheDialog() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "原")
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)

        assertEquals(FormCancelResult.Leave, model.cancelRecordDialog())
    }

    @Test
    fun cancelOfAnEditWithAChangedValueAsksToDiscard() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "原")
        val model = opened(account)
        model.tapEdit(model.state.rows.single().id)
        model.setPointsText("6")

        assertEquals(FormCancelResult.ShowDiscardDialog, model.cancelRecordDialog())
    }

    @Test
    fun cancelAfterTheInputWasTypedAndTypedBackClosesTheDialog() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.setPointsText("")

        assertEquals(FormCancelResult.Leave, model.cancelRecordDialog())
    }

    @Test
    fun theDiscardDialogHasTheTitleTheBodyAndTheButtonsOfTheDocument() {
        assertEquals("捨棄變更", PointsPageTexts.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", PointsPageTexts.DISCARD_BODY)
        assertEquals("取消", PointsPageTexts.DISCARD_CANCEL)
        assertEquals("確認", PointsPageTexts.DISCARD_CONFIRM)
    }

    @Test
    fun cancelOfTheDiscardDialogClosesOnlyItAndKeepsTheInput() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.setNote("備註")
        model.cancelRecordDialog()

        model.cancelDiscard()

        assertFalse(model.recordDialog().discardOpen)
        assertEquals(PointsRecordInput("5", today, "備註"), model.recordDialog().input)
    }

    @Test
    fun confirmOfTheDiscardDialogClosesBothDialogsWithoutSavingAndWithoutAMessage() {
        val account = pointsAccount()
        val model = opened(account)
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.cancelRecordDialog()

        val state = model.confirmDiscard()

        assertNull(state.recordDialog)
        assertNull(state.message)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun theInputCannotChangeWhileTheDiscardDialogIsOpen() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        model.cancelRecordDialog()

        model.setPointsText("9")
        val saveStarted = model.beginSave()

        assertEquals("5", model.recordDialog().input.pointsText)
        assertFalse(saveStarted)
    }

    @Test
    fun cancelOfTheDiscardDialogWhenNoneIsOpenChangesNothing() {
        val model = opened(pointsAccount())
        model.tapAdd(PointsRecordType.INCREASE)
        model.setPointsText("5")
        val before = model.state

        model.cancelDiscard()
        model.confirmDiscard()

        assertEquals(before, model.state)
    }

    // ---- 刪除 Dialog ----

    @Test
    fun theDeleteDialogHasTheTitleTheBodyAndTheButtonsOfTheDocument() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)

        val dialog = assertNotNull(model.tapDelete(model.state.rows.single().id).deleteDialog)

        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆點數紀錄？刪除後無法復原，點數餘額將重新計算。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
    }

    @Test
    fun cancelOfTheDeleteDialogClosesItAndKeepsTheRecord() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)

        val state = model.cancelDelete()

        assertNull(state.deleteDialog)
        assertEquals(1, stored(model).size)
        assertNull(state.message)
    }

    @Test
    fun confirmOfTheDeleteDialogDeletesTheRecordClosesReloadsAndShowsTheSuccessMessage() {
        val account = pointsAccount(initialPoints = 10)
        seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.INCREASE, 4, note = "加四", savedAt = 5)
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "加三"))

        val state = model.confirmDeleteNow()

        assertNull(state.deleteDialog)
        assertEquals("刪除成功，點數紀錄已被刪除。", state.message?.text)
        assertFalse(state.message!!.isError)
        assertEquals("14 點", state.balanceText)
        assertEquals(listOf("加四"), state.rows.map { it.noteText })
    }

    @Test
    fun deletingTheLastRecordShowsTheEmptyText() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 3)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)

        assertEquals("尚無點數紀錄。", model.confirmDeleteNow().emptyText)
    }

    @Test
    fun deletingADecreaseOf8OnABalanceOfMinus5SucceedsWithTheDocumentMessageAndTheBalanceIs3() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.DECREASE, 8, note = "減八")
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "減八"))

        val allowed = model.confirmDeleteNow()

        assertEquals("刪除成功，點數紀錄已被刪除。", allowed.message?.text)
        assertEquals("3 點", allowed.balanceText)
    }

    @Test
    fun aRefusedDeleteKeepsTheDialogOpenEndsTheMaskAndKeepsTheRecord() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.DECREASE, 8, note = "減八")
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "加三"))

        val state = model.confirmDeleteNow()

        val dialog = assertNotNull(state.deleteDialog)
        assertFalse(dialog.saving)
        assertTrue(dialog.message!!.isError)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
        assertEquals(listOf(3L, 8L), storedPoints(account))
    }

    @Test
    fun aDeleteOnAnAccountThatWasArchivedMeanwhileClosesTheDialogReloadsAndShowsTheArchivedError() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        accounts.archive(account.id)

        val state = model.confirmDeleteNow()

        assertNull(state.deleteDialog)
        assertEquals("刪除失敗，此帳戶(航空哩程)已封存。", state.message?.text)
        assertTrue(state.message!!.isError)
        assertTrue(state.archived)
        assertEquals(1, stored(model).size)
    }

    @Test
    fun aDeleteOfARecordThatIsGoneClosesTheDialogReloadsAndShowsTheMissingError() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "將消失")
        seed(account, PointsRecordType.INCREASE, 6, note = "留下")
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "將消失"))
        recordStore.delete(gone.id)

        val state = model.confirmDeleteNow()

        assertNull(state.deleteDialog)
        assertEquals("刪除失敗，此點數紀錄已不存在。", state.message?.text)
        assertEquals(listOf("留下"), state.rows.map { it.noteText })
    }

    @Test
    fun theDeleteChecksTheArchivedAccountBeforeTheMissingRecord() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        accounts.archive(account.id)
        recordStore.delete(gone.id)

        assertEquals("刪除失敗，此帳戶(航空哩程)已封存。", model.confirmDeleteNow().message?.text)
    }

    @Test
    fun theDeleteChecksTheMissingRecordBeforeTheBalance() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.DECREASE, 8, note = "減八")
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "加三"))
        recordStore.delete(gone.id)

        assertEquals("刪除失敗，此點數紀錄已不存在。", model.confirmDeleteNow().message?.text)
    }

    @Test
    fun theDeleteChecksTheMissingRecordBeforeTheWriteFailure() {
        val account = pointsAccount()
        val gone = seed(account, PointsRecordType.INCREASE, 5, note = "加五")
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        recordStore.delete(gone.id)
        recordStore.failWrites = true

        assertEquals("刪除失敗，此點數紀錄已不存在。", model.confirmDeleteNow().message?.text)
    }

    @Test
    fun theDeleteChecksTheBalanceBeforeTheWrite() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 3, note = "加三")
        seed(account, PointsRecordType.DECREASE, 8, note = "減八")
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "加三"))
        recordStore.failWrites = true

        assertEquals("刪除失敗，點數餘額不可低於 0。", model.confirmDeleteNow().deleteDialog?.message?.text)
    }

    @Test
    fun aFailedWriteOfTheDeleteKeepsTheDialogOpenAndShowsTheRetryMessage() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        recordStore.failWrites = true

        val state = model.confirmDeleteNow()

        val dialog = assertNotNull(state.deleteDialog)
        assertEquals("刪除失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertFalse(dialog.saving)
        assertEquals(1, stored(model).size)
    }

    @Test
    fun aTapOnConfirmAfterAFailedWriteDeletesWhenTheWriteWorksAgain() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        recordStore.failWrites = true
        model.confirmDeleteNow()
        recordStore.failWrites = false

        val state = model.confirmDeleteNow()

        assertNull(state.deleteDialog)
        assertEquals("刪除成功，點數紀錄已被刪除。", state.message?.text)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun twoFailedDeletesGiveTwoMessagesOfTheSameTextWithGrowingSerials() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        recordStore.failWrites = true
        val first = assertNotNull(model.confirmDeleteNow().deleteDialog?.message)

        val second = assertNotNull(model.confirmDeleteNow().deleteDialog?.message)

        assertEquals(first.text, second.text)
        assertTrue(second.serial > first.serial)
    }

    @Test
    fun theTapOnConfirmShowsTheMaskAndDisablesBothButtonsBeforeTheWriteRuns() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)

        assertTrue(model.beginDelete())

        val dialog = assertNotNull(model.state.deleteDialog)
        assertTrue(dialog.saving)
        assertEquals(DialogButtonLook.BUSY, dialog.buttonLook)
        assertEquals(1, stored(model).size)
    }

    @Test
    fun aSecondTapOnConfirmWhileTheDeleteRunsStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        assertTrue(model.beginDelete())

        val secondTap = model.beginDelete()
        model.confirmDelete()

        assertFalse(secondTap)
        assertEquals(emptyList(), stored(model))
    }

    @Test
    fun aSecondTapOnConfirmWhileTheDeleteRunsShowsTheSuccessMessageAndNeverTheMissingRecordMessage() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        val serialBefore = model.state.message?.serial ?: 0L
        assertTrue(model.beginDelete())

        model.beginDelete()
        model.confirmDelete()
        model.confirmDelete()

        assertEquals(UserMessage("刪除成功，點數紀錄已被刪除。", false, serialBefore + 1L), model.state.message)
    }

    @Test
    fun cancelOfTheDeleteDialogDoesNothingWhileTheDeleteRuns() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)
        model.beginDelete()

        model.cancelDelete()

        assertNotNull(model.state.deleteDialog)
    }

    @Test
    fun theWriteOfTheDeleteDoesNothingWhenNoTapStartedIt() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        model.tapDelete(model.state.rows.single().id)

        model.confirmDelete()

        assertEquals(1, stored(model).size)
        assertNotNull(model.state.deleteDialog)
    }

    @Test
    fun aTapOnConfirmAfterTheDeleteEndedAndTheDialogIsGoneStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        seed(account, PointsRecordType.INCREASE, 6)
        val model = opened(account)
        model.tapDelete(model.state.rows.first().id)
        model.confirmDeleteNow()

        val tapAfterTheDelete = model.beginDelete()
        model.confirmDelete()

        assertFalse(tapAfterTheDelete)
        assertEquals(1, stored(model).size)
    }

    @Test
    fun aTapOnAnIconOrAddWhileTheDeleteDialogIsOpenStartsNothing() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5)
        val model = opened(account)
        val rowId = model.state.rows.single().id
        model.tapDelete(rowId)
        val before = model.state

        model.tapAdd(PointsRecordType.INCREASE)
        model.tapEdit(rowId)
        model.tapDelete(rowId)

        assertEquals(before, model.state)
    }

    @Test
    fun aFailedReadAfterASuccessfulDeleteShowsTheQueryFailureAndKeepsTheRows() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 5, note = "舊")
        seed(account, PointsRecordType.INCREASE, 6, note = "新", savedAt = 5)
        val model = opened(account)
        model.tapDelete(rowIdOf(model, "新"))
        assertTrue(model.beginDelete())
        recordStore.failReadsAfterNextWrite = true

        val state = model.confirmDelete()

        assertNull(state.deleteDialog)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertEquals(listOf("新", "舊"), state.rows.map { it.noteText })
    }
}
