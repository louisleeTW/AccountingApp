package com.accountingapp.app

import androidx.compose.runtime.mutableStateOf
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.app.theme.tealFinancePointsColor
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
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.PointsAccountPageModel
import com.accountingapp.presentation.PointsPageMemory
import com.accountingapp.presentation.PointsRecordAction
import com.accountingapp.presentation.SaveButtonLook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A record store whose writes and reads can be told to fail, and then to work again. */
private class FlakyPointsRecords(private val inner: PointsRecordRepository) : PointsRecordRepository by inner {
    var failWrites = false
    var failReads = false

    override fun getOf(accountId: String): List<PointsRecord> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getOf(accountId)
    }

    override fun save(record: PointsRecord) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(record)
    }

    override fun delete(id: String) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.delete(id)
    }
}

/** An account store that can be told to find no account any more: the account was removed while the page was open. */
private class HidableAccounts(private val inner: AccountRepository) : AccountRepository by inner {
    var hidden = false

    override fun get(id: String): Account? = if (hidden) null else inner.get(id)
}

/**
 * What the points account page draws and what its buttons, icons and dialogs do (帳戶管理-點數帳戶.md, headings 點數帳戶,
 * 點數紀錄 Dialog, 捨棄變更 Dialog, 刪除 Dialog, 窄版呈現; frames 214:103 to 215:1786, 212:301, 212:396). The rules themselves are asserted
 * in `PointsAccountPageModelTest` of `:shared`; here the screen takes them as they are and decides what to draw. A handler of
 * [PointsScreenActions] is the code that a tap on the screen runs, so a test that calls it runs the same steps.
 */
class PointsAccountScreenTest {
    private val today = CalendarDate(2026, 11, 28)
    private val accountStore = HidableAccounts(InMemoryAccountRepository())
    private val recordStore = FlakyPointsRecords(InMemoryPointsRecordRepository())
    private val accounts = AccountService(accountStore, recordStore, InMemoryCardRepository())
    private var now = 1_000L
    private val points = PointsService(recordStore, accountStore, clock = { now })
    private var seeded = 0

    private open class InlineRunner : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    /** Holds each call before its block runs while [gate] is not complete; the test reads the wait state meanwhile. */
    private class GatedRunner : InlineRunner() {
        var gate: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun <T> run(block: () -> T): T {
            calls++
            gate?.await()
            return block()
        }
    }

    private class Harness(
        val actions: PointsScreenActions,
        val screen: PointsScreenState,
        val shown: MutableList<Pair<String, Boolean>>,
        val leaves: MutableList<String>,
        val job: Job,
    ) {
        val pageState get() = screen.page
        val dialog get() = assertNotNull(pageState.recordDialog)
    }

    private fun pointsAccount(name: String = "信用卡點數", unit: String = "點", initial: Long = 0): Account =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = unit, initialPoints = initial)

    private fun seed(
        account: Account,
        type: PointsRecordType,
        amount: Long,
        date: CalendarDate,
        note: String = "",
        origin: PointsRecordOrigin = PointsRecordOrigin.MANUAL,
    ): PointsRecord {
        seeded += 1
        val record = PointsRecord("seed-$seeded", account.id, type, amount, date, note, origin, savedAt = seeded.toLong(), createdOrder = seeded.toLong())
        recordStore.save(record)
        return record
    }

    /** The records of frame 載入成功 (node 214:103): a reward of 234, a decrease of 300, then 500 and 2,000; the balance is 2,434. */
    private fun frameAccount(): Account {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 234, CalendarDate(2026, 11, 20), "信用卡回饋", PointsRecordOrigin.CARD_REWARD)
        seed(account, PointsRecordType.DECREASE, 300, CalendarDate(2026, 11, 18), "兌換機票折抵")
        seed(account, PointsRecordType.INCREASE, 500, CalendarDate(2026, 11, 10), "活動贈點")
        seed(account, PointsRecordType.INCREASE, 2000, CalendarDate(2026, 10, 30), "生日禮")
        return account
    }

    private fun harness(
        account: Account,
        runner: BlockingRunner = InlineRunner(),
        memory: PointsPageMemory = PointsPageMemory(),
    ): Harness {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val leaves = mutableListOf<String>()
        val screen = PointsScreenState(POINTS_PAGE_ENTERING, { text, isError -> shown += text to isError }) { leaves += it }
        val job = Job()
        val actions = PointsScreenActions(screen, CoroutineScope(job + Dispatchers.Unconfined), runner)
        runBlocking { actions.enter { PointsAccountPageModel(account.id, points, accounts, { today }, memory) } }
        return Harness(actions, screen, shown, leaves, job)
    }

    /** An entry that waits at the gate of its runner for the read: the screen is in the loading state until the gate is complete. */
    private class GatedEntry(val screen: PointsScreenState, val entering: Job, val runner: GatedRunner, val shown: List<Pair<String, Boolean>>) {
        fun open() {
            runner.gate!!.complete(Unit)
            runBlocking { entering.join() }
        }
    }

    private fun gatedEntry(account: Account, memory: PointsPageMemory = PointsPageMemory()): GatedEntry {
        val runner = GatedRunner().also { it.gate = CompletableDeferred() }
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = PointsScreenState(POINTS_PAGE_ENTERING, { text, isError -> shown += text to isError }) {}
        val actions = PointsScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
        val entering = CoroutineScope(Job() + Dispatchers.Unconfined).launch {
            actions.enter { PointsAccountPageModel(account.id, points, accounts, { today }, memory) }
        }
        return GatedEntry(screen, entering, runner, shown)
    }

    private fun recordOf(account: Account, note: String): PointsRecord = recordStore.getOf(account.id).first { it.note == note }

    private fun Harness.typePoints(text: String) = actions.setPointsText(text)

    // --- the page (frames 214:103, 214:236, 214:339, 214:440, 214:514, 214:591) ---

    @Test
    fun aLoadedPageDrawsTheBalanceCardTheRecordCardsAndBothButtons() {
        val harness = harness(frameAccount())

        val parts = pointsPageParts(harness.pageState)

        assertEquals("信用卡點數", parts.title)
        assertEquals("2,434 點", parts.balanceText)
        assertEquals(PointsTable.Rows, parts.table)
        assertTrue(parts.showsButtons)
        assertEquals("目前餘額", parts.balanceLabel)
        assertEquals(
            listOf("2026/11/20 · 增加", "2026/11/18 · 減少", "2026/11/10 · 增加", "2026/10/30 · 增加"),
            harness.pageState.rows.map { pointsCardContent(it).title },
        )
    }

    @Test
    fun aRecordCardDrawsTheTitleThePointsInItsColourAndTheNote() {
        val harness = harness(frameAccount())

        val cards = harness.pageState.rows.map { pointsCardContent(it) }

        assertEquals(
            listOf("+234 點", "-300 點", "+500 點", "+2,000 點"),
            cards.map { it.points },
        )
        assertEquals(listOf(true, false, true, true), cards.map { it.isIncrease })
        assertEquals(listOf("信用卡回饋", "兌換機票折抵", "活動贈點", "生日禮"), cards.map { it.note })
        assertEquals(cards.map { it.note }, cards.map { it.noteTooltip })
    }

    @Test
    fun theCardOfACardRewardShowsNoIconAndTheOtherCardsShowEditAndDelete() {
        val harness = harness(frameAccount())

        val actions = harness.pageState.rows.map { pointsCardContent(it).actions }

        assertEquals(
            listOf(emptyList(), listOf(PointsRecordAction.EDIT, PointsRecordAction.DELETE), listOf(PointsRecordAction.EDIT, PointsRecordAction.DELETE), listOf(PointsRecordAction.EDIT, PointsRecordAction.DELETE)),
            actions,
        )
    }

    @Test
    fun anIncreaseIsDrawnInTheSuccessColourAndADecreaseInTheDangerColourInBothThemes() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(extra.success, tealFinancePointsColor(true, scheme, extra))
            assertEquals(scheme.error, tealFinancePointsColor(false, scheme, extra))
        }
    }

    @Test
    fun aNegativeBalanceDrawsTheMinusInTheBalanceCard() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 95, CalendarDate(2026, 11, 20), "信用卡回饋", PointsRecordOrigin.CARD_REWARD)
        seed(account, PointsRecordType.DECREASE, 100, CalendarDate(2026, 11, 12), "兌換折抵")

        val harness = harness(account)

        assertEquals("-5 點", pointsPageParts(harness.pageState).balanceText)
    }

    @Test
    fun anArchivedAccountDrawsNoButtonsAndNoIconOnAnyCard() {
        val account = frameAccount()
        accounts.archive(account.id)

        val harness = harness(account)

        assertFalse(pointsPageParts(harness.pageState).showsButtons)
        assertEquals(PointsTable.Rows, pointsPageParts(harness.pageState).table)
        assertTrue(harness.pageState.rows.all { pointsCardContent(it).actions.isEmpty() })
    }

    @Test
    fun anAccountWithoutRecordsDrawsTheEmptyCardAndKeepsTheButtons() {
        val account = pointsAccount()

        val parts = pointsPageParts(harness(account).pageState)

        assertEquals(PointsTable.Empty, parts.table)
        assertEquals("尚無點數紀錄。", parts.emptyText)
        assertEquals("0 點", parts.balanceText)
        assertTrue(parts.showsButtons)
    }

    @Test
    fun theEntryDrawsTheLoadingCardUntilTheReadEndsAndKeepsTheBalanceOfTheLastRead() {
        val account = frameAccount()
        val memory = PointsPageMemory()
        harness(account, memory = memory)
        val entry = gatedEntry(account, memory)

        val whileLoading = pointsPageParts(entry.screen.page)
        entry.open()
        val afterLoading = pointsPageParts(entry.screen.page)

        assertEquals(PointsTable.Loading, whileLoading.table)
        assertEquals("2,434 點", whileLoading.balanceText)
        assertTrue(whileLoading.showsButtons)
        assertEquals(PointsTable.Rows, afterLoading.table)
    }

    @Test
    fun theFirstEntryDrawsNoBalanceCardAndNoButtonsWhileItLoads() {
        val account = frameAccount()
        val entry = gatedEntry(account)

        val parts = pointsPageParts(entry.screen.page)
        entry.open()

        assertEquals(PointsTable.Loading, parts.table)
        assertNull(parts.balanceText)
        assertFalse(parts.showsButtons)
        assertEquals("", parts.title)
    }

    @Test
    fun aFailedReadOnALaterEntryKeepsTheRowsAndShowsTheQueryFailureOnce() {
        val account = frameAccount()
        val memory = PointsPageMemory()
        harness(account, memory = memory)
        recordStore.failReads = true

        val harness = harness(account, memory = memory)

        assertEquals(4, harness.pageState.rows.size)
        assertEquals("2,434 點", pointsPageParts(harness.pageState).balanceText)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), harness.shown)
    }

    @Test
    fun aFailedFirstReadDrawsNoBalanceCardNoButtonsAndNoRows() {
        val account = frameAccount()
        recordStore.failReads = true

        val harness = harness(account)
        val parts = pointsPageParts(harness.pageState)

        assertEquals(PointsTable.Blank, parts.table)
        assertNull(parts.balanceText)
        assertFalse(parts.showsButtons)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), harness.shown)
    }

    @Test
    fun anEntryThatCannotOpenTheDatabaseEndsTheLoadingAndShowsTheFailure() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = PointsScreenState(POINTS_PAGE_ENTERING, { text, isError -> shown += text to isError }) {}
        val actions = PointsScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), InlineRunner())

        runBlocking { actions.enter { error("no database") } }

        assertFalse(screen.page.loading)
        assertEquals(PointsTable.Blank, pointsPageParts(screen.page).table)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown)
    }

    @Test
    fun aSecondEntryOfTheSameScreenReadsAgainWithTheModelItHas() {
        val account = pointsAccount()
        val harness = harness(account)
        points.add(account.id, PointsRecordType.INCREASE, 50, today, "新紀錄")

        runBlocking { harness.actions.enter { error("the model exists already") } }

        assertEquals(listOf("新紀錄"), harness.pageState.rows.map { it.noteText })
    }

    // --- the page opened by a link (frames 212:301, 212:396) ---

    @Test
    fun anAccountThatIsGoneLeavesTheScreenWithTheMessageForTheList() {
        val account = pointsAccount()
        accountStore.hidden = true

        val harness = harness(account)

        assertEquals(listOf("查看失敗，此帳戶已不存在。"), harness.leaves)
    }

    @Test
    fun anAccountThatIsNotAPointsAccountLeavesTheScreenWithTheMessageForTheList() {
        val account = accounts.create("玉山活存", AccountType.CURRENT, 100)

        val harness = harness(account)

        assertEquals(listOf("查看失敗，此帳戶不是點數帳戶。"), harness.leaves)
    }

    @Test
    fun aPageThatLeftIsLeftOnlyOnce() {
        val account = pointsAccount()
        val harness = harness(account)
        accountStore.hidden = true

        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.screen.showPage(harness.pageState)
        harness.actions.openAdd(PointsRecordType.INCREASE)

        assertEquals(listOf("查看失敗，此帳戶已不存在。"), harness.leaves)
    }

    @Test
    fun anActiveOrArchivedPointsAccountLeavesNothing() {
        val active = pointsAccount("A")
        val archived = pointsAccount("B").also { accounts.archive(it.id) }

        assertEquals(emptyList(), harness(active).leaves)
        assertEquals(emptyList(), harness(archived).leaves)
    }

    // --- the button 增加 and 減少, and the dialog (frames 215:2, 215:93) ---

    @Test
    fun theButtonAddOpensTheDialogOfAnIncreaseWithEmptyPointsAndTodayAndAnEmptyNote() {
        val harness = harness(frameAccount())

        harness.actions.openAdd(PointsRecordType.INCREASE)

        assertEquals("增加點數", harness.dialog.title)
        assertEquals("", harness.dialog.input.pointsText)
        assertEquals(today, harness.dialog.input.date)
        assertEquals("", harness.dialog.input.note)
        assertEquals(SaveButtonLook.DISABLED, harness.dialog.saveLook)
    }

    @Test
    fun theButtonReduceOpensTheDialogOfADecrease() {
        val harness = harness(frameAccount())

        harness.actions.openAdd(PointsRecordType.DECREASE)

        assertEquals("減少點數", harness.dialog.title)
    }

    @Test
    fun theEditIconOfADecreaseOpensTheDialogFilledWithTheRecord() {
        val account = frameAccount()
        val record = recordOf(account, "兌換機票折抵")
        val harness = harness(account)

        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)

        assertEquals("編輯減少紀錄", harness.dialog.title)
        assertEquals("300", harness.dialog.input.pointsText)
        assertEquals(CalendarDate(2026, 11, 18), harness.dialog.input.date)
        assertEquals("兌換機票折抵", harness.dialog.input.note)
        assertEquals(SaveButtonLook.ENABLED, harness.dialog.saveLook)
    }

    @Test
    fun theEditIconOfAnIncreaseOpensTheDialogWithTheTitleOfAnIncrease() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)

        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)

        assertEquals("編輯增加紀錄", harness.dialog.title)
    }

    @Test
    fun theDeleteIconOpensTheDeleteDialog() {
        val account = frameAccount()
        val record = recordOf(account, "生日禮")
        val harness = harness(account)

        harness.actions.onRowAction(PointsRecordAction.DELETE, record.id)

        val dialog = assertNotNull(harness.pageState.deleteDialog)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆點數紀錄？刪除後無法復原，點數餘額將重新計算。", dialog.body)
        assertNull(harness.pageState.recordDialog)
    }

    @Test
    fun aTapOnAddWhileADialogIsOpenStartsNothing() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("12")

        harness.actions.openAdd(PointsRecordType.DECREASE)

        assertEquals("增加點數", harness.dialog.title)
        assertEquals("12", harness.dialog.input.pointsText)
    }

    @Test
    fun aSecondTapOnAddWhileTheFirstTapReadsStartsNoSecondRead() {
        val runner = GatedRunner()
        val harness = harness(frameAccount(), runner)
        val readsAfterEntry = runner.calls
        runner.gate = CompletableDeferred()

        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.actions.openAdd(PointsRecordType.DECREASE)
        runner.gate!!.complete(Unit)

        assertEquals(1, runner.calls - readsAfterEntry)
        assertEquals("增加點數", harness.dialog.title)
    }

    @Test
    fun aTapOnAddAfterTheTapBeforeItEndedOpensTheDialogAgain() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.actions.cancelRecordDialog()

        harness.actions.openAdd(PointsRecordType.DECREASE)

        assertEquals("減少點數", harness.dialog.title)
    }

    // --- an error or a cancel in a handler ---

    @Test
    fun aCancelledEntryShowsNoMessage() {
        val entry = gatedEntry(frameAccount())

        entry.entering.cancel()
        runBlocking { entry.entering.join() }

        assertEquals(emptyList(), entry.shown)
    }

    @Test
    fun aCancelledTapShowsNoMessage() {
        val runner = GatedRunner()
        val harness = harness(frameAccount(), runner)
        runner.gate = CompletableDeferred()
        harness.actions.openAdd(PointsRecordType.INCREASE)

        harness.job.cancel()
        runBlocking { harness.job.children.forEach { it.join() } }

        assertEquals(emptyList(), harness.shown)
        assertNull(harness.pageState.recordDialog)
    }

    @Test
    fun aCancelledSaveShowsNoMessage() {
        val runner = GatedRunner()
        val harness = harness(frameAccount(), runner)
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("50")
        runner.gate = CompletableDeferred()
        harness.actions.saveRecord()

        harness.job.cancel()
        runBlocking { harness.job.children.forEach { it.join() } }

        assertEquals(emptyList(), harness.shown)
    }

    @Test
    fun aTapWhoseCallThrowsShowsTheQueryFailureOnceKeepsThePageAndALaterTapWorks() {
        var fail = false
        val harness = harness(frameAccount(), object : InlineRunner() {
            override suspend fun <T> run(block: () -> T): T = if (fail) error("the database failed") else block()
        })
        val rowsBefore = harness.pageState.rows

        fail = true
        harness.actions.openAdd(PointsRecordType.INCREASE)
        fail = false
        harness.actions.openAdd(PointsRecordType.INCREASE)

        assertEquals(listOf("查詢失敗，請重新操作。" to true), harness.shown)
        assertEquals("增加點數", harness.dialog.title)
        assertEquals(rowsBefore, harness.pageState.rows)
    }

    // --- the taps that find a changed page (frames 214:726, 214:859, 214:992, 214:1112, 214:1245) ---

    @Test
    fun aTapOnAddOfAnAccountThatWasArchivedMeanwhileReloadsAndShowsTheArchivedError() {
        val account = frameAccount()
        val harness = harness(account)
        accounts.archive(account.id)

        harness.actions.openAdd(PointsRecordType.INCREASE)

        assertNull(harness.pageState.recordDialog)
        assertEquals(listOf("新增失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
        assertFalse(pointsPageParts(harness.pageState).showsButtons)
    }

    @Test
    fun aTapOnEditOfAnArchivedAccountReloadsAndShowsTheArchivedError() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        accounts.archive(account.id)

        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)

        assertEquals(listOf("編輯失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
        assertTrue(harness.pageState.rows.all { it.actions.isEmpty() })
    }

    @Test
    fun aTapOnEditOfARecordThatIsGoneReloadsTheRowsAndShowsTheMissingError() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        recordStore.delete(record.id)

        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)

        assertEquals(listOf("編輯失敗，此點數紀錄已不存在。" to true), harness.shown)
        assertEquals(3, harness.pageState.rows.size)
    }

    @Test
    fun aTapOnDeleteOfAnArchivedAccountReloadsAndShowsTheArchivedError() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        accounts.archive(account.id)

        harness.actions.onRowAction(PointsRecordAction.DELETE, record.id)

        assertNull(harness.pageState.deleteDialog)
        assertEquals(listOf("刪除失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
    }

    @Test
    fun aTapOnDeleteOfARecordThatIsGoneReloadsTheRowsAndShowsTheMissingError() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        recordStore.delete(record.id)

        harness.actions.onRowAction(PointsRecordAction.DELETE, record.id)

        assertNull(harness.pageState.deleteDialog)
        assertEquals(listOf("刪除失敗，此點數紀錄已不存在。" to true), harness.shown)
        assertEquals(3, harness.pageState.rows.size)
    }

    @Test
    fun anArchivedAccountAndAMissingRecordShowTheArchivedMessage() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        accounts.archive(account.id)
        recordStore.delete(record.id)

        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)

        assertEquals(listOf("編輯失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
    }

    // --- the fields and their messages (frames 215:360, 215:455) ---

    @Test
    fun pointsOverTheLimitAndANoteOver100CharactersShowBothMessagesAndSwitchSaveOff() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)

        harness.typePoints("1000000000")
        harness.actions.setNote("備".repeat(101))

        assertEquals("點數需介於 1 與 999,999,999 之間。", harness.dialog.pointsError)
        assertEquals("備註不可超過 100 字。", harness.dialog.noteError)
        assertEquals(SaveButtonLook.DISABLED, harness.dialog.saveLook)
    }

    @Test
    fun pointsWithADecimalShowTheIntegerMessageAndSwitchSaveOff() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)

        harness.typePoints("12.5")

        assertEquals("點數需為整數。", harness.dialog.pointsError)
        assertNull(harness.dialog.noteError)
        assertEquals(SaveButtonLook.DISABLED, harness.dialog.saveLook)
    }

    @Test
    fun theDateOfTheDialogTakesTheDateThatTheUserPicks() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)

        harness.actions.setDate(CalendarDate(2026, 12, 31))

        assertEquals(CalendarDate(2026, 12, 31), harness.dialog.input.date)
    }

    @Test
    fun aFilledDialogEnablesSave() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.DECREASE)

        harness.typePoints("300")

        assertEquals(SaveButtonLook.ENABLED, harness.dialog.saveLook)
    }

    // --- the save (frames 215:548, 215:641, 215:732, 215:921, 215:1054, 215:1174, 215:1309) ---

    @Test
    fun savingANewIncreaseClosesTheDialogReloadsTheRowsAndShowsTheSuccessMessage() {
        val account = frameAccount()
        val harness = harness(account)
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("300")
        harness.actions.setNote("活動贈點")

        harness.actions.saveRecord()

        assertNull(harness.pageState.recordDialog)
        assertEquals("2,734 點", pointsPageParts(harness.pageState).balanceText)
        assertEquals("2026/11/28 · 增加", pointsCardContent(harness.pageState.rows.first()).title)
        assertEquals(listOf("新增成功，點數紀錄已建立。" to false), harness.shown)
    }

    @Test
    fun savingAnEditClosesTheDialogReloadsTheRowsAndShowsTheUpdateMessage() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)
        harness.typePoints("600")

        harness.actions.saveRecord()

        assertNull(harness.pageState.recordDialog)
        assertEquals("2,534 點", pointsPageParts(harness.pageState).balanceText)
        assertEquals(listOf("儲存成功，點數紀錄已更新。" to false), harness.shown)
    }

    @Test
    fun aDecreaseThatTakesTheBalanceBelowZeroKeepsTheDialogWithItsInputAndShowsTheMessage() {
        val account = frameAccount()
        val harness = harness(account)
        harness.actions.openAdd(PointsRecordType.DECREASE)
        harness.typePoints("3000")
        harness.actions.setNote("兌換機票折抵")

        harness.actions.saveRecord()

        assertEquals("3000", harness.dialog.input.pointsText)
        assertEquals("兌換機票折抵", harness.dialog.input.note)
        assertFalse(harness.dialog.saving)
        assertEquals(listOf("儲存失敗，點數餘額不可低於 0。" to true), harness.shown)
        assertEquals("2,434 點", pointsPageParts(harness.pageState).balanceText)
    }

    @Test
    fun aFailedWriteKeepsTheDialogWithItsInputAndALaterTapSavesAgain() {
        val account = frameAccount()
        val harness = harness(account)
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("50")
        recordStore.failWrites = true

        harness.actions.saveRecord()
        recordStore.failWrites = false
        harness.actions.saveRecord()

        assertEquals(listOf("儲存失敗，請重新操作。" to true, "新增成功，點數紀錄已建立。" to false), harness.shown)
        assertNull(harness.pageState.recordDialog)
    }

    @Test
    fun twoFailedSavesShowTheSameMessageTwice() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("50")
        recordStore.failWrites = true

        harness.actions.saveRecord()
        harness.actions.saveRecord()

        assertEquals(listOf("儲存失敗，請重新操作。" to true, "儲存失敗，請重新操作。" to true), harness.shown)
    }

    @Test
    fun aSaveOnAnAccountThatWasArchivedMeanwhileClosesTheDialogAndShowsTheArchivedError() {
        val account = frameAccount()
        val harness = harness(account)
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("50")
        accounts.archive(account.id)

        harness.actions.saveRecord()

        assertNull(harness.pageState.recordDialog)
        assertEquals(listOf("儲存失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
        assertFalse(pointsPageParts(harness.pageState).showsButtons)
    }

    @Test
    fun anEditSaveOfARecordThatIsGoneClosesTheDialogAndShowsTheMissingError() {
        val account = frameAccount()
        val record = recordOf(account, "活動贈點")
        val harness = harness(account)
        harness.actions.onRowAction(PointsRecordAction.EDIT, record.id)
        harness.typePoints("600")
        recordStore.delete(record.id)

        harness.actions.saveRecord()

        assertNull(harness.pageState.recordDialog)
        assertEquals(listOf("儲存失敗，此點數紀錄已不存在。" to true), harness.shown)
        assertEquals(3, harness.pageState.rows.size)
    }

    @Test
    fun theTapOnSaveDrawsTheMaskBeforeTheWriteRunsAndASecondTapStartsNothing() {
        val account = frameAccount()
        val runner = GatedRunner()
        val harness = harness(account, runner)
        harness.actions.openAdd(PointsRecordType.INCREASE)
        harness.typePoints("50")
        runner.gate = CompletableDeferred()

        val callsBefore = runner.calls
        harness.actions.saveRecord()
        val whileSaving = harness.dialog
        harness.actions.saveRecord()
        val writesStarted = runner.calls - callsBefore
        runner.gate!!.complete(Unit)

        assertEquals(1, writesStarted)
        assertTrue(whileSaving.saving)
        assertEquals(SaveButtonLook.SAVING, whileSaving.saveLook)
        assertFalse(whileSaving.canCancel)
        assertEquals(listOf("新增成功，點數紀錄已建立。" to false), harness.shown)
        assertEquals(1, recordStore.getOf(account.id).count { it.note == "" && it.points == 50L })
    }

    // --- the discard dialog (frame 215:823) ---

    @Test
    fun cancelOfADialogWithoutAChangeClosesIt() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.INCREASE)

        harness.actions.cancelRecordDialog()

        assertNull(harness.pageState.recordDialog)
    }

    @Test
    fun cancelOfAChangedDialogOpensTheDiscardDialogAboveIt() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.DECREASE)
        harness.typePoints("300")

        harness.actions.cancelRecordDialog()

        assertTrue(harness.dialog.discardOpen)
        assertEquals("300", harness.dialog.input.pointsText)
    }

    @Test
    fun cancelOfTheDiscardDialogStaysInTheRecordDialogWithItsInput() {
        val harness = harness(frameAccount())
        harness.actions.openAdd(PointsRecordType.DECREASE)
        harness.typePoints("300")
        harness.actions.cancelRecordDialog()

        harness.actions.cancelDiscard()

        assertFalse(harness.dialog.discardOpen)
        assertEquals("300", harness.dialog.input.pointsText)
    }

    @Test
    fun confirmOfTheDiscardDialogClosesBothDialogsWithoutSavingAndWithoutAMessage() {
        val account = frameAccount()
        val harness = harness(account)
        harness.actions.openAdd(PointsRecordType.DECREASE)
        harness.typePoints("300")
        harness.actions.cancelRecordDialog()

        harness.actions.confirmDiscard()

        assertNull(harness.pageState.recordDialog)
        assertEquals(emptyList(), harness.shown)
        assertEquals(4, recordStore.getOf(account.id).size)
    }

    // --- the delete dialog (frames 215:1564, 215:1636, 215:1712, 215:1786, 215:1444) ---

    private fun deleting(account: Account, note: String, runner: BlockingRunner = InlineRunner()): Harness {
        val record = recordOf(account, note)
        return harness(account, runner).also { it.actions.onRowAction(PointsRecordAction.DELETE, record.id) }
    }

    @Test
    fun cancelOfTheDeleteDialogClosesItAndKeepsTheRecord() {
        val account = frameAccount()
        val harness = deleting(account, "生日禮")

        harness.actions.cancelDelete()

        assertNull(harness.pageState.deleteDialog)
        assertEquals(4, recordStore.getOf(account.id).size)
    }

    @Test
    fun confirmOfTheDeleteDialogDeletesTheRecordReloadsAndShowsTheSuccessMessage() {
        val account = frameAccount()
        val harness = deleting(account, "生日禮")

        harness.actions.confirmDelete()

        assertNull(harness.pageState.deleteDialog)
        assertEquals("434 點", pointsPageParts(harness.pageState).balanceText)
        assertEquals(3, harness.pageState.rows.size)
        assertEquals(listOf("刪除成功，點數紀錄已被刪除。" to false), harness.shown)
    }

    @Test
    fun aDeleteThatTakesTheBalanceBelowZeroKeepsTheDialogOpenAndShowsTheMessage() {
        val account = pointsAccount()
        seed(account, PointsRecordType.INCREASE, 100, CalendarDate(2026, 11, 1), "增加一百")
        seed(account, PointsRecordType.DECREASE, 60, CalendarDate(2026, 11, 2), "減少六十")
        val harness = deleting(account, "增加一百")

        harness.actions.confirmDelete()

        val dialog = assertNotNull(harness.pageState.deleteDialog)
        assertFalse(dialog.saving)
        assertEquals(listOf("刪除失敗，點數餘額不可低於 0。" to true), harness.shown)
        assertEquals(2, recordStore.getOf(account.id).size)
    }

    @Test
    fun aFailedDeleteKeepsTheDialogOpenAndALaterTapDeletesAgain() {
        val account = frameAccount()
        val harness = deleting(account, "生日禮")
        recordStore.failWrites = true

        harness.actions.confirmDelete()
        recordStore.failWrites = false
        harness.actions.confirmDelete()

        assertEquals(listOf("刪除失敗，請重新操作。" to true, "刪除成功，點數紀錄已被刪除。" to false), harness.shown)
        assertNull(harness.pageState.deleteDialog)
    }

    @Test
    fun aDeleteOnAnAccountThatWasArchivedMeanwhileClosesTheDialogAndShowsTheArchivedError() {
        val account = frameAccount()
        val harness = deleting(account, "生日禮")
        accounts.archive(account.id)

        harness.actions.confirmDelete()

        assertNull(harness.pageState.deleteDialog)
        assertEquals(listOf("刪除失敗，此帳戶(信用卡點數)已封存。" to true), harness.shown)
    }

    @Test
    fun aDeleteOfARecordThatIsGoneClosesTheDialogAndShowsTheMissingError() {
        val account = frameAccount()
        val record = recordOf(account, "生日禮")
        val harness = deleting(account, "生日禮")
        recordStore.delete(record.id)

        harness.actions.confirmDelete()

        assertNull(harness.pageState.deleteDialog)
        assertEquals(listOf("刪除失敗，此點數紀錄已不存在。" to true), harness.shown)
    }

    @Test
    fun theTapOnConfirmDrawsTheMaskAndTheBusyButtonsBeforeTheWriteRunsAndASecondTapStartsNothing() {
        val account = frameAccount()
        val runner = GatedRunner()
        val harness = deleting(account, "生日禮", runner)
        runner.gate = CompletableDeferred()

        val callsBefore = runner.calls
        harness.actions.confirmDelete()
        val whileDeleting = assertNotNull(harness.pageState.deleteDialog)
        harness.actions.confirmDelete()
        val writesStarted = runner.calls - callsBefore
        harness.actions.cancelDelete()
        runner.gate!!.complete(Unit)

        assertEquals(1, writesStarted)
        assertTrue(whileDeleting.saving)
        assertEquals(DialogButtonLook.BUSY, whileDeleting.buttonLook)
        assertEquals(listOf("刪除成功，點數紀錄已被刪除。" to false), harness.shown)
        assertEquals(3, recordStore.getOf(account.id).size)
    }

    // --- the redraw of the screen after an edit ---

    @Test
    fun theDialogDrawsAgainAfterEachEditOfAFieldAndThePageDrawsTheNewRowsAfterASave() {
        val account = frameAccount()
        val harness = harness(account)
        val drawn = mutableListOf<Triple<String?, String?, Int>>()

        withComposition(draw = {
            val state = harness.screen.page
            drawn += Triple(state.recordDialog?.input?.pointsText, state.balanceText, state.rows.size)
        }) { nextFrame ->
            harness.actions.openAdd(PointsRecordType.INCREASE)
            nextFrame()
            harness.typePoints("5")
            nextFrame()
            harness.typePoints("50")
            nextFrame()
            harness.actions.saveRecord()
            nextFrame()

            assertEquals(
                listOf<Triple<String?, String?, Int>>(
                    Triple(null, "2,434 點", 4),
                    Triple("", "2,434 點", 4),
                    Triple("5", "2,434 點", 4),
                    Triple("50", "2,434 點", 4),
                    Triple(null, "2,484 點", 5),
                ),
                drawn,
            )
        }
    }

    @Test
    fun aReloadThatLeavesTheStateEqualDrawsNothingNew() {
        val harness = harness(frameAccount())
        var draws = 0

        withComposition(draw = { harness.screen.page; draws++ }) { nextFrame ->
            val before = draws

            harness.screen.showPage(harness.screen.page.copy())
            nextFrame()

            assertEquals(before, draws)
        }
    }

    // --- the account list (frames 212:2, 212:144; 資料表格, column 名稱) ---

    private fun row(isPoints: Boolean, archived: Boolean) = AccountRow(
        id = "a", name = "帳戶", typeLabel = if (isPoints) "點數" else "活存", balanceText = "NT$ 1", detailText = "-", archived = archived, isPoints = isPoints,
    )

    @Test
    fun aPointsRowOfTheAccountListOpensThePointsAccountPageWhetherActiveOrArchived() {
        assertTrue(accountCardOpensPointsPage(row(isPoints = true, archived = false)))
        assertTrue(accountCardOpensPointsPage(row(isPoints = true, archived = true)))
    }

    @Test
    fun aRowOfAnotherTypeOpensNoPage() {
        assertFalse(accountCardOpensPointsPage(row(isPoints = false, archived = false)))
        assertFalse(accountCardOpensPointsPage(row(isPoints = false, archived = true)))
    }
}
