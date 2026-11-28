@file:OptIn(ExperimentalCoroutinesApi::class)

package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationMessages
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A record repository that can be told to fail the read of the records with their line items. */
internal class ItemsReadFailingTransactionRepository(private val inner: TransactionRepository = InMemoryTransactionRepository()) : TransactionRepository {
    var failItemsRead = false

    override fun get(id: String): Transaction? = inner.get(id)
    override fun getAll(): List<Transaction> = inner.getAll()
    override fun getAllWithItems(): List<Transaction> {
        if (failItemsRead) throw IllegalStateException("read failed")
        return inner.getAllWithItems()
    }

    override fun save(transaction: Transaction) = inner.save(transaction)
    override fun delete(id: String) = inner.delete(id)
}

/**
 * The services, a fake location source and the records that the store tests need: a record form model that has a
 * store service, accounts, a category, and helpers to make stores and records with line items.
 */
internal class RecordStoreFixture {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = ItemsReadFailingTransactionRepository()
    val storeRepo = FlakyStoreRepository()
    val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    val categories = CategoryService(categoryRepo)

    /** A clock that never moves: the service alone makes each save later than the one before. */
    val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo)
    val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    val storeService = StoreService(storeRepo, transactionRepo)
    val location = FakeLocationSource()
    val today = CalendarDate(2026, 11, 21)

    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary = categories.add(CategoryType.INCOME, "薪資")
    val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    val cash: Account = accounts.create("現金帳戶", AccountType.CASH, 1_000_000)
    val usdAccount: Account = accounts.create(
        "美元帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )

    fun store(name: String, location: GeoPoint? = null, enabled: Boolean = true): Store {
        val added = storeService.add(StoreDraft(name, location))
        return if (enabled) added else storeService.disable(added.id)
    }

    /** Saves a record of [store] with the items (name to unit price, quantity 1) through the service. */
    fun record(account: Account, date: CalendarDate, store: Store?, vararg items: Pair<String, Long>): Transaction {
        val lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) }
        val amount = if (lineItems.isEmpty()) 100 else requireNotNull(LineItems.amountOf(lineItems, 0))
        return transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id,
                rate = ExchangeRate.parse("32").takeIf { account.currency.isForeign }, lineItems = lineItems, storeId = store?.id,
            ),
        )
    }

    fun newModel(editId: String? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId, stores = storeService, location = location,
    )

    /** Opens the form and applies the three reads, as the screen does. */
    fun opened(editId: String? = null): RecordFormModel {
        val m = newModel(editId)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    /** An open add form of an expense with the account and the category chosen and the amount typed. */
    fun expenseForm(account: Account = checking, amount: String = "100"): RecordFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(food.id)
        m.setAmount(amount)
        return m
    }

    fun save(m: RecordFormModel): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }

    /** Opens the store dialog and returns the names of its rows. */
    fun pickerNames(m: RecordFormModel): List<String> {
        val picker = assertNotNull(m.openStorePicker())
        val names = picker.state.rows.map { it.name }
        picker.cancel()
        return names
    }
}

/**
 * A location source that behaves like the phone: the system permission question is raised only while the permission is
 * undecided, and the answer of the user ([answer]) decides it for the next requests.
 */
internal class SystemQuestionLocationSource(private val answer: Boolean, var position: GeoPoint? = null) : LocationSource {
    private var decided: Boolean? = null
    var systemQuestions = 0
    var permissionAsks = 0
    var positionAsks = 0

    override suspend fun permissionGranted(): Boolean {
        permissionAsks++
        if (decided == null) {
            systemQuestions++
            decided = answer
        }
        return decided == true
    }

    override suspend fun positionOrNull(): GeoPoint? {
        positionAsks++
        return position
    }
}

/** The store of a record in the record form: the field, the 選擇商店 Dialog, the save check, and the switch to a transfer. */
class RecordFormStoreTest {
    private val f = RecordStoreFixture()
    private val day = CalendarDate(2026, 11, 10)

    // ---- the field ----

    @Test
    fun theFieldShowsForAnExpenseAndAnIncomeAndNotForATransfer() {
        val m = f.opened()
        assertTrue(m.view().showsStore)
        assertTrue(m.view().showsPastItems)

        m.setType(TransactionType.INCOME)
        assertTrue(m.view().showsStore)
        assertTrue(m.view().showsPastItems)

        m.setType(TransactionType.TRANSFER)
        assertFalse(m.view().showsStore)
        assertFalse(m.view().showsPastItems)
    }

    @Test
    fun aFormWithoutAStoreServiceShowsNoStoreField() {
        val m = RecordFormModel(f.transactions, f.accounts, f.categories, f.balances, { f.today })
        m.open()
        m.finishOptionsRead(m.readOptions())

        assertFalse(m.view().showsStore)
        assertFalse(m.view().showsPastItems)
        assertNull(m.openStorePicker())
        assertNull(m.openPastItems())
        assertFalse(m.needsStoreOptionsRead)
    }

    @Test
    fun theTextsOfTheStoreFieldFollowTheSpecAndTheFigmaFrame() {
        val v = f.opened().view()

        assertEquals("商店", v.storeLabel)
        assertEquals("選填商店", v.storePlaceholder)
        assertEquals("清除商店", v.clearStoreTitle)
        assertEquals("從過去品項帶入", v.pastItemsLabel)
        assertEquals("選擇商店", StorePickerTexts.TITLE)
        assertEquals("排序", StorePickerTexts.SORT_LABEL)
        assertEquals("新增商店", StorePickerTexts.ADD)
        assertEquals("取消", StorePickerTexts.CANCEL)
        assertEquals("尚無商店，請先新增商店。", StorePickerTexts.EMPTY)
        assertEquals("從過去品項帶入", PastItemsTexts.TITLE)
        assertEquals("帶入", PastItemsTexts.BRING_IN)
        assertEquals("取消", PastItemsTexts.CANCEL)
        assertEquals("此商店尚無可帶入的品項。", PastItemsTexts.EMPTY)
        assertEquals("重試", PastItemsTexts.RETRY)
        assertEquals("請先選擇帳戶與商店", RecordStoreTexts.PAST_ITEMS_NEEDS_STORE_TITLE)
        assertEquals("儲存失敗，商店(全聯)已停用，請重新選擇。", RecordStoreTexts.storeDisabledMessage("全聯"))
    }

    @Test
    fun aNewFormHasNoStoreAndTheClearIconShowsOnlyWithAStore() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        assertNull(m.view().form.storeId)
        assertNull(m.view().storeName)
        assertFalse(m.view().showsClearStore)

        m.openStorePicker()!!.tapStore(a.id)

        assertEquals("全聯", m.view().storeName)
        assertTrue(m.view().showsClearStore)
    }

    @Test
    fun clearingTheStoreKeepsTheLineItemsAndTheOtherInput() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.setNote("備註")
        m.openStorePicker()!!.tapStore(a.id)
        m.addItem("牛奶", "92")

        assertTrue(m.tapClearStore())

        val v = m.view()
        assertNull(v.form.storeId)
        assertNull(v.storeName)
        assertFalse(v.showsClearStore)
        assertEquals(listOf("牛奶"), v.lineItems.map { it.name })
        assertEquals("92", v.amountFieldText)
        assertEquals("備註", v.form.note)
        assertEquals(f.checking.id, v.form.accountId)
    }

    @Test
    fun clearingTheStoreOfAFormWithNoStoreChangesNothing() {
        val m = f.expenseForm()

        assertFalse(m.tapClearStore())
    }

    // ---- loading and failure of the store options ----

    @Test
    fun whileTheStoreOptionsLoadTheFieldIsOffWithASpinnerAndSaveIsOff() {
        val m = f.newModel()
        m.open()
        m.finishOptionsRead(m.readOptions())
        m.selectAccount(f.checking.id)
        m.selectCategory(f.food.id)
        m.setAmount("100")

        assertTrue(m.needsStoreOptionsRead)
        val v = m.view()
        assertEquals(FieldLook.Loading, v.storeLook)
        assertFalse(v.storeEnabled)
        assertNull(v.storeError)
        assertFalse(v.canSave)
        assertNull(m.openStorePicker())
        assertNull(m.beginSave())
    }

    @Test
    fun whenTheStoreOptionsAreReadTheFieldAndSaveComeBack() {
        val m = f.expenseForm()

        assertFalse(m.needsStoreOptionsRead)
        val v = m.view()
        assertEquals(FieldLook.Normal, v.storeLook)
        assertTrue(v.storeEnabled)
        assertNull(v.storeError)
        assertTrue(v.canSave)
    }

    @Test
    fun aFailedReadOfTheStoreOptionsDisablesTheFieldAndSaveAndShowsTheMessageWithRetryUnderTheField() {
        f.store("全聯")
        f.storeRepo.failReads = true
        val m = f.expenseForm()

        val v = m.view()
        assertEquals("查詢失敗，請重新操作。", v.storeError)
        assertEquals("重試", v.storeRetryLabel)
        assertFalse(v.storeEnabled)
        assertFalse(v.canSave)
        // The other fields keep working and the page banner is for the accounts and categories only.
        assertNull(v.banner)
        assertNull(m.openStorePicker())
        assertNull(m.beginSave())
        assertFalse(m.tapClearStore())
    }

    @Test
    fun theCloseIconOfTheStoreFieldTakesNoTapWhileTheOptionsLoadOrFailed() {
        val a = f.store("全聯")
        val saved = f.record(f.checking, day, a)
        val m = f.newModel(saved.id)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())

        // The store options are still loading.
        assertEquals(a.id, m.view().form.storeId)
        assertFalse(m.tapClearStore())
        assertEquals(a.id, m.view().form.storeId)

        // The read of the store options failed.
        m.finishStoreOptionsRead(StoreOptionsRead.Failed)
        assertFalse(m.tapClearStore())
        assertEquals(a.id, m.view().form.storeId)

        // Read again, the icon works.
        assertTrue(m.tapRetryStores())
        m.finishStoreOptionsRead(m.readStoreOptions())
        assertTrue(m.tapClearStore())
        assertNull(m.view().form.storeId)
    }

    @Test
    fun theRetryReadsTheStoreOptionsAgainAndTheFieldWorksAfterASuccess() {
        val a = f.store("全聯")
        f.storeRepo.failReads = true
        val m = f.expenseForm()
        assertFalse(m.needsStoreOptionsRead)

        f.storeRepo.failReads = false
        assertTrue(m.tapRetryStores())
        assertTrue(m.needsStoreOptionsRead)
        assertEquals(FieldLook.Loading, m.view().storeLook)
        m.finishStoreOptionsRead(m.readStoreOptions())

        val v = m.view()
        assertNull(v.storeError)
        assertTrue(v.storeEnabled)
        assertTrue(v.canSave)
        assertEquals(listOf(a.name), f.pickerNames(m))
    }

    @Test
    fun aRetryThatFailsAgainShowsTheMessageAgainAndTheRetryIsOnlyForAFailedRead() {
        f.storeRepo.failReads = true
        val m = f.expenseForm()

        assertTrue(m.tapRetryStores())
        m.finishStoreOptionsRead(m.readStoreOptions())
        assertEquals("查詢失敗，請重新操作。", m.view().storeError)

        f.storeRepo.failReads = false
        assertTrue(m.tapRetryStores())
        m.finishStoreOptionsRead(m.readStoreOptions())
        assertFalse(m.tapRetryStores())
    }

    @Test
    fun aTransferNeedsNoStoreOptionsAndCanBeSavedWhileTheyFailed() {
        f.storeRepo.failReads = true
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(f.checking.id)
        m.selectToAccount(f.cash.id)
        m.setAmount("100")

        assertTrue(m.view().canSave)
        assertNull(m.view().storeError)
        assertIs<SaveOutcome.Saved>(f.save(m))
    }

    @Test
    fun theEditFormOfARecordWithAStoreShowsTheStoreNameWhileTheOptionsLoad() {
        val a = f.store("全聯")
        val saved = f.record(f.checking, day, a)
        val m = f.newModel(saved.id)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())

        val v = m.view()
        assertEquals("全聯", v.storeName)
        assertFalse(v.storeEnabled)
        assertEquals(FieldLook.Loading, v.storeLook)
        assertFalse(v.canSave)
    }

    // ---- the options of the field ----

    @Test
    fun aNewRecordListsOnlyEnabledStores() {
        f.store("全聯")
        f.store("好市多", enabled = false)
        f.store("家樂福")
        val m = f.expenseForm()

        assertEquals(listOf("全聯", "家樂福"), f.pickerNames(m))
    }

    @Test
    fun anEditedRecordKeepsItsDisabledStoreAsAnOptionAndTheFieldShowsIt() {
        val a = f.store("全聯")
        f.store("好市多")
        val saved = f.record(f.checking, day, a)
        f.storeService.disable(a.id)
        val m = f.opened(saved.id)

        assertEquals("全聯", m.view().storeName)
        assertEquals(listOf("全聯", "好市多").sorted(), f.pickerNames(m).sorted())
        assertTrue("全聯" in f.pickerNames(m))
    }

    @Test
    fun afterPickingAnotherStoreTheDisabledOriginalIsNoLongerAnOption() {
        val a = f.store("全聯")
        val b = f.store("好市多")
        val saved = f.record(f.checking, day, a)
        f.storeService.disable(a.id)
        val m = f.opened(saved.id)

        m.openStorePicker()!!.tapStore(b.id)

        assertEquals("好市多", m.view().storeName)
        assertEquals(listOf("好市多"), f.pickerNames(m))
    }

    @Test
    fun afterClearingTheStoreTheDisabledOriginalIsNoLongerAnOption() {
        val a = f.store("全聯")
        f.store("好市多")
        val saved = f.record(f.checking, day, a)
        f.storeService.disable(a.id)
        val m = f.opened(saved.id)

        assertTrue(m.tapClearStore())

        assertEquals(listOf("好市多"), f.pickerNames(m))
    }

    @Test
    fun anEnabledStoreOfTheEditedRecordIsAnOptionLikeTheOthers() {
        val a = f.store("全聯")
        f.store("好市多")
        val saved = f.record(f.checking, day, a)
        val m = f.opened(saved.id)

        assertEquals(setOf("全聯", "好市多"), f.pickerNames(m).toSet())
    }

    // ---- 選擇商店 Dialog ----

    @Test
    fun theDialogListsTheStoresInTheDefaultOrderWithNoDistance() {
        val b = f.store("B market")
        val a = f.store("a market")
        val c = f.store("C market")
        f.store("D market")
        f.record(f.checking, CalendarDate(2026, 11, 1), c)
        f.record(f.checking, CalendarDate(2026, 11, 5), b)
        f.record(f.checking, CalendarDate(2026, 11, 5), a)
        val m = f.expenseForm()

        val picker = m.openStorePicker()!!

        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        // The same last use date: by name, without case. A store that no record uses comes last.
        assertEquals(listOf("a market", "B market", "C market", "D market"), picker.state.rows.map { it.name })
        assertTrue(picker.state.rows.all { it.distanceText == null })
        assertNull(picker.state.emptyText)
        assertFalse(picker.state.loading)
        assertTrue(picker.state.sortEnabled)
        assertTrue(m.view().storePickerOpen)
    }

    @Test
    fun withNoStoreTheDialogShowsTheEmptyText() {
        val m = f.expenseForm()

        val picker = m.openStorePicker()!!

        assertTrue(picker.state.rows.isEmpty())
        assertEquals("尚無商店，請先新增商店。", picker.state.emptyText)
    }

    @Test
    fun aTapOnAStoreSelectsItAndClosesTheDialog() {
        f.store("甲店")
        val b = f.store("乙店")
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!

        assertTrue(picker.tapStore(b.id))

        assertTrue(picker.state.closed)
        assertFalse(m.view().storePickerOpen)
        assertNull(m.storePicker)
        assertEquals(b.id, m.view().form.storeId)
        assertEquals("乙店", m.view().storeName)
    }

    @Test
    fun aTapOnAnUnknownStoreDoesNothing() {
        f.store("甲店")
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!

        assertFalse(picker.tapStore("store-404"))

        assertFalse(picker.state.closed)
        assertNull(m.view().form.storeId)
    }

    @Test
    fun pickingAStoreKeepsTheLineItemsAndEveryOtherField() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.setNote("備註")
        m.addItem("牛奶", "92")

        m.openStorePicker()!!.tapStore(a.id)

        val v = m.view()
        assertEquals(listOf("牛奶"), v.lineItems.map { it.name })
        assertEquals("92", v.amountFieldText)
        assertEquals("備註", v.form.note)
        assertEquals(f.food.id, v.form.categoryId)
    }

    @Test
    fun cancelClosesTheDialogAndTheStoreStays() {
        val a = f.store("甲店")
        f.store("乙店")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)
        val picker = m.openStorePicker()!!

        assertTrue(picker.cancel())

        assertTrue(picker.state.closed)
        assertNull(m.storePicker)
        assertEquals(a.id, m.view().form.storeId)
    }

    @Test
    fun everyOpenStartsInTheDefaultOrderAgain() = runTest {
        val near = f.store("遠店", GeoPoint(25.0100, 121.5))
        f.store("近店", GeoPoint(25.0010, 121.5))
        f.record(f.checking, day, near)
        f.location.position = GeoPoint(25.0, 121.5)
        val m = f.expenseForm()
        val first = m.openStorePicker()!!
        assertTrue(first.beginSort(StoreSort.DISTANCE))
        first.completeSort()
        assertEquals(StoreSort.DISTANCE, first.state.sort)
        assertEquals(listOf("近店", "遠店"), first.state.rows.map { it.name })
        first.cancel()

        val second = m.openStorePicker()!!

        assertEquals(StoreSort.DEFAULT, second.state.sort)
        assertEquals(listOf("遠店", "近店"), second.state.rows.map { it.name })
        assertTrue(second.state.rows.all { it.distanceText == null })
    }

    // 選擇依距離

    private fun storesOfTheDistanceExample(): List<Store> = listOf(
        f.store("戊", location = null),
        f.store("丁", GeoPoint(25.0100, 121.5000)),
        f.store("丙", GeoPoint(25.0090, 121.5000)),
        f.store("乙", GeoPoint(25.0089, 121.5000)),
        f.store("甲", GeoPoint(25.0010, 121.5000)),
    )

    @Test
    fun theDistanceOrderShowsTheDistanceBesideTheNameAndNothingForAStoreWithoutALocation() = runTest {
        storesOfTheDistanceExample()
        f.location.position = GeoPoint(25.0, 121.5)
        val picker = f.expenseForm().openStorePicker()!!

        assertTrue(picker.beginSort(StoreSort.DISTANCE))
        picker.completeSort()

        assertEquals(listOf("甲", "乙", "丙", "丁", "戊"), picker.state.rows.map { it.name })
        assertEquals(listOf("111 m", "990 m", "1.0 km", "1.1 km", null), picker.state.rows.map { it.distanceText })
        assertFalse(picker.state.loading)
        assertTrue(picker.state.sortEnabled)
        assertNull(picker.state.message)
    }

    @Test
    fun whileThePositionIsRequestedTheListLoadsAndTheSortIsOff() = runTest {
        storesOfTheDistanceExample()
        f.location.position = GeoPoint(25.0, 121.5)
        f.location.positionDelay = 4_000
        val picker = f.expenseForm().openStorePicker()!!

        assertTrue(picker.beginSort(StoreSort.DISTANCE))

        assertTrue(picker.state.loading)
        assertFalse(picker.state.sortEnabled)
        // A second tap on the sort or on a store starts nothing while the position is requested.
        assertFalse(picker.beginSort(StoreSort.DEFAULT))
        assertFalse(picker.tapStore(picker.state.rows.first().id))
        assertNull(picker.tapAddStore())
        picker.completeSort()
        assertEquals(4_000L, currentTime)
        assertFalse(picker.state.loading)
        assertTrue(picker.state.sortEnabled)
    }

    @Test
    fun aDeniedPermissionKeepsTheDefaultOrderAndShowsItsMessage() = runTest {
        storesOfTheDistanceExample()
        f.location.permission = false
        val picker = f.expenseForm().openStorePicker()!!
        val before = picker.state.rows

        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertEquals(before, picker.state.rows)
        assertEquals("無法取得目前位置，請在系統設定中允許本 App 使用位置。", picker.state.message!!.text)
        assertTrue(picker.state.message!!.isError)
        assertFalse(picker.state.loading)
        assertTrue(picker.state.sortEnabled)
        assertEquals(0, f.location.positionAsks)
    }

    @Test
    fun aFormWithoutAPositionSourceShowsTheDeniedPermissionMessageInTheDistanceOrder() = runTest {
        storesOfTheDistanceExample()
        val m = RecordFormModel(f.transactions, f.accounts, f.categories, f.balances, { f.today }, stores = f.storeService)
        m.open()
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        val picker = m.openStorePicker()!!
        val before = picker.state.rows

        assertTrue(picker.beginSort(StoreSort.DISTANCE))
        picker.completeSort()

        assertEquals(LocationMessages.PERMISSION_DENIED, picker.state.message!!.text)
        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertEquals(before, picker.state.rows)
    }

    @Test
    fun aPermissionDeniedBeforeShowsTheMessageAgainWithoutASystemQuestionOrAPositionRequest() = runTest {
        val near = f.store("Near", GeoPoint(25.0010, 121.5000))
        val far = f.store("Far", GeoPoint(25.0100, 121.5000))
        val mid = f.store("Mid", GeoPoint(25.0050, 121.5000))
        f.record(f.checking, CalendarDate(2026, 11, 20), far)
        f.record(f.checking, CalendarDate(2026, 11, 10), near)
        f.record(f.checking, CalendarDate(2026, 11, 1), mid)
        val source = SystemQuestionLocationSource(answer = false, position = GeoPoint(25.0000, 121.5000))
        val m = RecordFormModel(f.transactions, f.accounts, f.categories, f.balances, { f.today }, stores = f.storeService, location = source)
        m.open()
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        val denied = "無法取得目前位置，請在系統設定中允許本 App 使用位置。"

        // Step 1: the permission is undecided, the system question is raised once, and the user denies.
        val first = m.openStorePicker()!!
        assertEquals(listOf("Far", "Near", "Mid"), first.state.rows.map { it.name })
        assertTrue(first.beginSort(StoreSort.DISTANCE))
        first.completeSort()
        assertEquals(denied, first.state.message!!.text)
        assertEquals(listOf("Far", "Near", "Mid"), first.state.rows.map { it.name })
        assertTrue(first.state.rows.all { it.distanceText == null })
        assertEquals(StoreSort.DEFAULT, first.state.sort)
        assertTrue(first.state.sortEnabled)
        assertEquals(1, source.systemQuestions)
        assertEquals(0, source.positionAsks)
        assertTrue(first.cancel())

        // Step 2: the permission was denied before; no new system question and no position request.
        val second = m.openStorePicker()!!
        assertTrue(second.beginSort(StoreSort.DISTANCE))
        second.completeSort()
        assertEquals(denied, second.state.message!!.text)
        assertEquals(listOf("Far", "Near", "Mid"), second.state.rows.map { it.name })
        assertTrue(second.state.rows.all { it.distanceText == null })
        assertEquals(StoreSort.DEFAULT, second.state.sort)
        assertTrue(second.state.sortEnabled)
        assertFalse(second.state.loading)
        assertEquals(1, source.systemQuestions)
        assertEquals(2, source.permissionAsks)
        assertEquals(0, source.positionAsks)
    }

    @Test
    fun noPositionWithinTenSecondsAfterThePermissionAnswerKeepsTheOrderAndShowsTheTryAgainMessage() = runTest {
        storesOfTheDistanceExample()
        f.location.never = true
        f.location.permissionDelay = 60_000
        val picker = f.expenseForm().openStorePicker()!!
        val before = picker.state.rows

        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        // The 60 seconds of the permission question do not count: 10 seconds more.
        assertEquals(70_000L, currentTime)
        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertEquals(before, picker.state.rows)
        assertEquals("無法取得目前位置，請稍後再試。", picker.state.message!!.text)
    }

    @Test
    fun aPositionThatComesJustBeforeTheLimitAfterALongPermissionAnswerIsAccepted() = runTest {
        storesOfTheDistanceExample()
        f.location.permissionDelay = 60_000
        f.location.positionDelay = 9_999
        f.location.position = GeoPoint(25.0, 121.5)
        val picker = f.expenseForm().openStorePicker()!!

        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertEquals(StoreSort.DISTANCE, picker.state.sort)
        assertNull(picker.state.message)
    }

    @Test
    fun aPositionThatTheFinderCannotGiveShowsTheTryAgainMessage() = runTest {
        storesOfTheDistanceExample()
        f.location.position = null
        val picker = f.expenseForm().openStorePicker()!!

        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertEquals("無法取得目前位置，請稍後再試。", picker.state.message!!.text)
    }

    @Test
    fun theSameFailureShowsAgainOnASecondTryWithANewSerial() = runTest {
        storesOfTheDistanceExample()
        f.location.permission = false
        val picker = f.expenseForm().openStorePicker()!!
        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()
        val first = picker.state.message!!

        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertEquals(first.text, picker.state.message!!.text)
        assertNotEquals(first.serial, picker.state.message!!.serial)
    }

    @Test
    fun aFailureKeepsTheDistanceOrderThatWasChosenBefore() = runTest {
        storesOfTheDistanceExample()
        f.location.position = GeoPoint(25.0, 121.5)
        val picker = f.expenseForm().openStorePicker()!!
        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()
        val rows = picker.state.rows

        f.location.permission = false
        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertEquals(StoreSort.DISTANCE, picker.state.sort)
        assertEquals(rows, picker.state.rows)
        assertNotNull(picker.state.message)
    }

    @Test
    fun choosingTheDefaultOrderAgainFromTheDistanceOrderListsTheStoresWithNoDistance() = runTest {
        storesOfTheDistanceExample()
        f.location.position = GeoPoint(25.0, 121.5)
        val picker = f.expenseForm().openStorePicker()!!
        picker.beginSort(StoreSort.DISTANCE)
        picker.completeSort()

        assertTrue(picker.beginSort(StoreSort.DEFAULT))
        picker.completeSort()

        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertTrue(picker.state.rows.all { it.distanceText == null })
        assertEquals(listOf("丁", "丙", "乙", "戊", "甲"), picker.state.rows.map { it.name })
    }

    @Test
    fun choosingTheDefaultOrderWhileItIsChosenStartsNothing() {
        f.store("甲")
        val picker = f.expenseForm().openStorePicker()!!

        assertFalse(picker.beginSort(StoreSort.DEFAULT))
    }

    @Test
    fun cancelWhilePositionIsRequestedClosesTheDialogAndALateResultChangesNothing() = runTest {
        storesOfTheDistanceExample()
        f.location.position = GeoPoint(25.0, 121.5)
        f.location.positionDelay = 5_000
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!
        val before = picker.state.rows
        picker.beginSort(StoreSort.DISTANCE)
        val running = launch { picker.completeSort() }
        runCurrent()

        assertTrue(picker.cancel())
        advanceTimeBy(6_000)
        running.join()

        assertNull(m.storePicker)
        assertTrue(picker.state.closed)
        assertNull(m.view().form.storeId)
        assertEquals(StoreSort.DEFAULT, picker.state.sort)
        assertEquals(before, picker.state.rows)
        assertNull(picker.state.message)
    }

    // 新增商店

    @Test
    fun aNewStoreFromTheAddDialogIsSelectedInTheFormAndTheOtherInputStays() {
        f.store("甲店")
        val m = f.expenseForm(amount = "")
        m.setNote("備註")
        m.addItem("牛奶", "92")
        val picker = m.openStorePicker()!!

        val add = picker.tapAddStore()!!
        add.setName("新店")
        assertTrue(picker.beginSaveNewStore())
        picker.saveNewStore()

        assertTrue(picker.state.closed)
        assertNull(m.storePicker)
        val v = m.view()
        assertEquals("新店", v.storeName)
        assertEquals(f.storeService.list().first { it.store.name == "新店" }.store.id, v.form.storeId)
        assertEquals("備註", v.form.note)
        assertEquals(listOf("牛奶"), v.lineItems.map { it.name })
        assertEquals("92", v.amountFieldText)
        assertEquals(f.checking.id, v.form.accountId)
        assertEquals(f.food.id, v.form.categoryId)
    }

    @Test
    fun theNewStoreIsAnOptionOfTheNextOpenOfTheDialog() {
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!
        picker.tapAddStore()!!.setName("新店")
        picker.beginSaveNewStore()
        picker.saveNewStore()

        m.tapClearStore()

        assertEquals(listOf("新店"), f.pickerNames(m))
    }

    @Test
    fun cancelOfTheAddDialogReturnsToTheDialogWithTheStoreAndTheInputUnchanged() {
        val a = f.store("甲店")
        val m = f.expenseForm()
        m.setNote("備註")
        m.openStorePicker()!!.tapStore(a.id)
        val picker = m.openStorePicker()!!

        val add = picker.tapAddStore()!!
        add.setName("新店")
        assertTrue(picker.state.addFormOpen)
        assertTrue(picker.cancelAddStore())

        assertFalse(picker.state.addFormOpen)
        assertFalse(picker.state.closed)
        assertEquals(picker, m.storePicker)
        assertEquals(a.id, m.view().form.storeId)
        assertEquals("備註", m.view().form.note)
        assertEquals(listOf("甲店"), picker.state.rows.map { it.name })
        assertTrue(f.storeService.list().none { it.store.name == "新店" })
    }

    @Test
    fun aFailedSaveOfTheAddDialogKeepsItOpenWithTheInputAndTheFormUnchanged() {
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!
        val add = picker.tapAddStore()!!
        add.setName("新店")
        f.storeRepo.failWrites = true

        assertTrue(picker.beginSaveNewStore())
        picker.saveNewStore()

        assertTrue(picker.state.addFormOpen)
        assertFalse(picker.state.closed)
        assertEquals("新店", add.state.name)
        assertEquals("新增失敗，請重新操作。", add.state.message!!.text)
        assertNull(m.view().form.storeId)

        f.storeRepo.failWrites = false
        assertTrue(picker.beginSaveNewStore())
        picker.saveNewStore()
        assertEquals("新店", m.view().storeName)
    }

    @Test
    fun theDialogTakesNoTapWhileTheAddDialogIsOpen() {
        val a = f.store("甲店")
        val m = f.expenseForm()
        val picker = m.openStorePicker()!!
        picker.tapAddStore()

        assertFalse(picker.tapStore(a.id))
        assertFalse(picker.cancel())
        assertFalse(picker.beginSort(StoreSort.DISTANCE))
        assertNull(picker.tapAddStore())
    }

    @Test
    fun theFormTakesNoInputWhileTheStoreDialogIsOpen() {
        f.store("甲店")
        val m = f.expenseForm()
        m.setNote("備註")
        m.openStorePicker()

        m.setNote("改")
        assertEquals("備註", m.view().form.note)
        assertNull(m.beginSave())
        assertNull(m.openStorePicker())
        assertEquals(FormCancelResult.Ignored, m.tapCancel())
    }

    // ---- the save ----

    @Test
    fun aStoreOfTheFormIsSavedWithTheRecordAndAClearedStoreIsSavedAsNone() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)

        assertEquals("新增成功，紀錄已儲存。", (f.save(m) as SaveOutcome.Saved).message)

        val saved = f.transactionRepo.getAll().single()
        assertEquals(a.id, saved.storeId)

        val edit = f.opened(saved.id)
        assertEquals("全聯", edit.view().storeName)
        edit.tapClearStore()
        assertIs<SaveOutcome.Saved>(f.save(edit))
        assertNull(f.transactionRepo.get(saved.id)!!.storeId)
    }

    @Test
    fun aStoreThatWasDisabledAfterItWasSelectedStopsTheSaveWithTheMessageAndKeepsTheInput() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "250")
        m.setNote("備註")
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)

        val request = assertNotNull(m.beginSave())
        val outcome = m.finishSave(m.performSave(request))

        assertEquals(
            SaveOutcome.Stay("儲存失敗，商店(全聯)已停用，請重新選擇。", setOf(FormField.Store)),
            outcome,
        )
        val v = m.view()
        assertNull(v.form.storeId)
        assertNull(v.storeName)
        assertEquals("儲存失敗，商店(全聯)已停用，請重新選擇。", v.banner!!.text)
        assertEquals("250", v.form.amountText)
        assertEquals("備註", v.form.note)
        assertEquals(f.checking.id, v.form.accountId)
        assertEquals(f.food.id, v.form.categoryId)
        assertFalse(v.saving)
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun afterTheStopTheUserPicksAnotherStoreAndSaves() {
        val a = f.store("全聯")
        val b = f.store("好市多")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)
        f.save(m)

        assertEquals(listOf("好市多"), f.pickerNames(m))
        m.openStorePicker()!!.tapStore(b.id)

        assertTrue(m.view().canSave)
        assertIs<SaveOutcome.Saved>(f.save(m))
        assertEquals(b.id, f.transactionRepo.getAll().single().storeId)
    }

    @Test
    fun theOriginalDisabledStoreOfAnEditedRecordSaves() {
        val a = f.store("全聯")
        val saved = f.record(f.checking, day, a)
        f.storeService.disable(a.id)
        val m = f.opened(saved.id)
        m.setNote("改備註")

        val outcome = f.save(m)

        assertEquals("儲存成功，紀錄已更新。", (outcome as SaveOutcome.Saved).message)
        assertEquals(a.id, f.transactionRepo.get(saved.id)!!.storeId)
    }

    @Test
    fun anEditedRecordThatPicksAnotherStoreWhichIsDisabledLaterStopsTheSaveAndKeepsTheRecordAsItWas() {
        val original = f.store("舊店")
        val picked = f.store("新店")
        val saved = f.record(f.checking, day, original)
        f.storeService.disable(original.id)
        val m = f.opened(saved.id)
        m.setNote("new note")
        m.openStorePicker()!!.tapStore(picked.id)
        f.storeService.disable(picked.id)

        val request = assertNotNull(m.beginSave())
        val outcome = m.finishSave(m.performSave(request))

        assertEquals(
            SaveOutcome.Stay("儲存失敗，商店(新店)已停用，請重新選擇。", setOf(FormField.Store)),
            outcome,
        )
        val v = m.view()
        assertNull(v.form.storeId)
        assertNull(v.storeName)
        assertEquals("new note", v.form.note)
        assertEquals("儲存失敗，商店(新店)已停用，請重新選擇。", v.banner!!.text)
        assertFalse(v.saving)
        val stored = f.transactionRepo.get(saved.id)!!
        assertEquals(original.id, stored.storeId)
        assertEquals("", stored.note)
    }

    @Test
    fun aStoreChosenAfterItWasEnabledAgainSavesLikeAnyEnabledStore() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)
        f.storeService.enable(a.id)

        assertIs<SaveOutcome.Saved>(f.save(m))
    }

    @Test
    fun theStoreCheckComesBeforeTheMinimumBalanceDialog() {
        val a = f.store("全聯")
        val account = f.accounts.create("有下限", AccountType.CURRENT, 1_000, minimumBalance = 900)
        val m = f.expenseForm(account, amount = "500")
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)

        val outcome = f.save(m)

        assertIs<SaveOutcome.Stay>(outcome)
        assertEquals("儲存失敗，商店(全聯)已停用，請重新選擇。", outcome.message)
    }

    @Test
    fun saveAnywayStillChecksTheDisabledStoreAndLeavesTheDialogClosedWithTheBanner() {
        val a = f.store("全聯")
        val account = f.accounts.create("有下限", AccountType.CURRENT, 1_000, minimumBalance = 900)
        val m = f.expenseForm(account, amount = "500")
        m.openStorePicker()!!.tapStore(a.id)
        assertIs<SaveOutcome.ConfirmMinimum>(f.save(m))
        f.storeService.disable(a.id)
        val request = assertNotNull(m.tapSaveAnyway())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，商店(全聯)已停用，請重新選擇。", setOf(FormField.Store)), outcome)
        assertNull(m.view().minimumDialog)
        assertNull(m.view().form.storeId)
        assertEquals("500", m.view().form.amountText)
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aDisabledCategoryIsReportedBeforeADisabledStoreAndTheStoreStaysChosen() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)
        f.categories.disable(f.food.id)

        val outcome = f.save(m) as SaveOutcome.Stay

        assertEquals("儲存失敗，分類(餐飲)已停用，請重新選擇。", outcome.message)
        assertEquals(setOf(FormField.Category), outcome.clear)
        assertEquals(a.id, m.view().form.storeId)
    }

    @Test
    fun anArchivedAccountIsReportedBeforeADisabledStoreAndTheStoreStaysChosen() {
        val a = f.store("全聯")
        val account = f.accounts.create("封存前", AccountType.CURRENT, 1_000)
        val m = f.expenseForm(account)
        m.openStorePicker()!!.tapStore(a.id)
        f.storeService.disable(a.id)
        f.accounts.archive(account.id)

        val outcome = f.save(m) as SaveOutcome.Stay

        assertEquals("儲存失敗，帳戶(封存前)已封存，請重新選擇。", outcome.message)
        assertEquals(setOf(FormField.Account), outcome.clear)
        assertEquals(a.id, m.view().form.storeId)
    }

    @Test
    fun aSaveThatPassesTheStoreCheckStillAsksAboutTheMinimumBalance() {
        val a = f.store("全聯")
        val account = f.accounts.create("有下限", AccountType.CURRENT, 1_000, minimumBalance = 900)
        val m = f.expenseForm(account, amount = "500")
        m.openStorePicker()!!.tapStore(a.id)

        assertIs<SaveOutcome.ConfirmMinimum>(f.save(m))
    }

    @Test
    fun aRecordWithAStoreAndLineItemsSavesBoth() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.openStorePicker()!!.tapStore(a.id)
        m.addItem("牛奶", "92")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(a.id, saved.storeId)
        assertEquals(listOf(LineItem("牛奶", 92, 1, 0)), saved.lineItems)
        assertEquals(92L, saved.amount)
    }

    @Test
    fun anUnchangedEditFormWithAStoreLeavesWithoutTheDiscardDialogAndAChangeOfTheStoreAsksFirst() {
        val a = f.store("全聯")
        val b = f.store("好市多")
        val saved = f.record(f.checking, day, a)
        val m = f.opened(saved.id)

        assertEquals(FormCancelResult.Leave, m.tapCancel())

        m.openStorePicker()!!.tapStore(b.id)
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    // ---- 切換為轉帳 Dialog ----

    @Test
    fun aFormWithAStoreAndNoItemsOpensTheDialogAndTheTypeStays() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)

        m.setType(TransactionType.TRANSFER)

        val v = m.view()
        assertEquals(TransactionType.EXPENSE, v.form.type)
        val dialog = assertNotNull(v.transferDialog)
        assertEquals("切換為轉帳", dialog.title)
        assertEquals("切換為轉帳後，已填的商店與明細項目將清除，無法復原。是否確認切換？", dialog.body)
        assertEquals(a.id, v.form.storeId)
    }

    @Test
    fun cancelInTheDialogKeepsTheTypeTheStoreAndEveryField() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.setNote("備註")
        m.openStorePicker()!!.tapStore(a.id)
        m.setType(TransactionType.TRANSFER)

        m.cancelSwitchToTransfer()

        val v = m.view()
        assertNull(v.transferDialog)
        assertEquals(TransactionType.EXPENSE, v.form.type)
        assertEquals(a.id, v.form.storeId)
        assertEquals("備註", v.form.note)
        assertEquals(f.checking.id, v.form.accountId)
    }

    @Test
    fun confirmInTheDialogSwitchesToATransferAndClearsTheStoreAndTheLineItems() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.setNote("備註")
        m.openStorePicker()!!.tapStore(a.id)
        m.addItem("牛奶", "92")
        m.setType(TransactionType.TRANSFER)

        m.confirmSwitchToTransfer()

        val v = m.view()
        assertEquals(TransactionType.TRANSFER, v.form.type)
        assertNull(v.form.storeId)
        assertTrue(v.form.items.isEmpty())
        assertEquals("備註", v.form.note)
        assertEquals("92", v.form.amountText)
        assertFalse(v.showsStore)
        // Back to an expense: nothing returns.
        m.setType(TransactionType.EXPENSE)
        assertNull(m.view().form.storeId)
        assertTrue(m.view().form.items.isEmpty())
    }

    @Test
    fun aFormWithNeitherAStoreNorItemsSwitchesToATransferAtOnce() {
        val m = f.expenseForm()

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
    }

    @Test
    fun aFormThatHadAStoreClearedSwitchesToATransferAtOnce() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)
        m.tapClearStore()

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
    }

    @Test
    fun switchingBetweenExpenseAndIncomeKeepsTheStore() {
        val a = f.store("全聯")
        val m = f.expenseForm()
        m.openStorePicker()!!.tapStore(a.id)

        m.setType(TransactionType.INCOME)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.INCOME, m.view().form.type)
        assertEquals(a.id, m.view().form.storeId)
        assertEquals("全聯", m.view().storeName)

        m.setType(TransactionType.EXPENSE)
        assertEquals(a.id, m.view().form.storeId)
    }

    @Test
    fun theConditionOfTheDialogIsAStoreOrItems() {
        val withStore = TransactionForm.empty(f.today).copy(storeId = "store-1")
        val withItems = TransactionForm.empty(f.today).copy(items = listOf(LineItemForm(1)))
        val neither = TransactionForm.empty(f.today)

        assertTrue(RecordFormRules.switchNeedsConfirmation(withStore, TransactionType.TRANSFER))
        assertTrue(RecordFormRules.switchNeedsConfirmation(withItems, TransactionType.TRANSFER))
        assertFalse(RecordFormRules.switchNeedsConfirmation(neither, TransactionType.TRANSFER))
        assertFalse(RecordFormRules.switchNeedsConfirmation(withStore, TransactionType.INCOME))
    }

    // ---- the button 從過去品項帶入 ----

    @Test
    fun theButtonIsOffWithoutAnAccountOrWithoutAStoreWithItsTitle() {
        val a = f.store("全聯")
        val m = f.opened()

        // No account, no store.
        assertFalse(m.view().pastItemsEnabled)
        assertEquals("請先選擇帳戶與商店", m.view().pastItemsDisabledTitle)
        assertNull(m.openPastItems())

        // A store but no account.
        m.openStorePicker()!!.tapStore(a.id)
        assertFalse(m.view().pastItemsEnabled)
        assertEquals("請先選擇帳戶與商店", m.view().pastItemsDisabledTitle)
        assertNull(m.openPastItems())

        // An account but no store.
        m.tapClearStore()
        m.selectAccount(f.checking.id)
        assertFalse(m.view().pastItemsEnabled)
        assertEquals("請先選擇帳戶與商店", m.view().pastItemsDisabledTitle)
        assertNull(m.openPastItems())

        // Both.
        m.openStorePicker()!!.tapStore(a.id)
        assertTrue(m.view().pastItemsEnabled)
        assertNull(m.view().pastItemsDisabledTitle)
        assertNotNull(m.openPastItems())
    }

    @Test
    fun theButtonIsOffAt100ItemsWithItsTitle() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.openStorePicker()!!.tapStore(a.id)
        repeat(99) { assertTrue(m.addLineItem()) }
        assertTrue(m.view().pastItemsEnabled)
        assertTrue(m.addLineItem())

        val v = m.view()
        assertFalse(v.pastItemsEnabled)
        assertEquals("最多 100 筆明細項目", v.pastItemsDisabledTitle)
        assertNull(m.openPastItems())
    }

    @Test
    fun afterTheDeleteOfOneItemAt100TheButtonIsOnAgainAndItIsOnForAnIncomeToo() {
        val a = f.store("全聯")
        val m = f.expenseForm(amount = "")
        m.openStorePicker()!!.tapStore(a.id)
        repeat(100) { assertTrue(m.addLineItem()) }
        assertFalse(m.view().pastItemsEnabled)
        assertEquals("最多 100 筆明細項目", m.view().pastItemsDisabledTitle)

        m.removeLineItem(m.view().lineItems.last().key)

        assertEquals(99, m.view().lineItems.size)
        assertTrue(m.view().pastItemsEnabled)
        assertNull(m.view().pastItemsDisabledTitle)
        assertTrue(assertNotNull(m.openPastItems()).cancel())

        // The switch to an income clears the account; the store and the 99 items stay.
        m.setType(TransactionType.INCOME)
        assertEquals(TransactionType.INCOME, m.view().form.type)
        assertFalse(m.view().pastItemsEnabled)
        assertEquals("請先選擇帳戶與商店", m.view().pastItemsDisabledTitle)
        m.selectAccount(f.checking.id)
        assertEquals(a.id, m.view().form.storeId)
        assertEquals(99, m.view().lineItems.size)
        assertTrue(m.view().pastItemsEnabled)
        assertNull(m.view().pastItemsDisabledTitle)
        assertNotNull(m.openPastItems())
    }

    @Test
    fun theButtonIsOffWhileTheStoreOptionsLoadOrFailed() {
        val a = f.store("全聯")
        val saved = f.record(f.checking, day, a)
        val m = f.newModel(saved.id)
        m.open()
        m.finishRecordRead(m.readRecord())
        m.finishOptionsRead(m.readOptions())

        // The store options are still loading.
        assertFalse(m.view().pastItemsEnabled)
        assertNull(m.openPastItems())

        // The read of the store options failed.
        m.finishStoreOptionsRead(StoreOptionsRead.Failed)
        assertFalse(m.view().pastItemsEnabled)
        assertNull(m.openPastItems())
    }

    @Test
    fun theButtonIsOnAgainWhenTheStoreOptionsAreReadAfterAFailure() {
        val a = f.store("全聯")
        val saved = f.record(f.checking, day, a)
        val m = f.newModel(saved.id)
        m.open()
        m.finishRecordRead(m.readRecord())
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(StoreOptionsRead.Failed)

        assertTrue(m.tapRetryStores())
        m.finishStoreOptionsRead(m.readStoreOptions())

        assertTrue(m.view().pastItemsEnabled)
        assertNotNull(m.openPastItems())
    }
}

/** Adds one line item with the name and the unit price, and returns its key. */
private fun RecordFormModel.addItem(name: String, price: String): Long {
    assertTrue(addLineItem())
    val key = view().lineItems.last().key
    setItemName(key, name)
    setItemUnitPrice(key, price)
    return key
}
