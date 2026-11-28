package com.accountingapp.app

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
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreRepository
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.StoreFormTexts
import com.accountingapp.presentation.StoreSort
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A record repository that can be told to fail the read of the records with their line items. */
private class RecordFormScreenItemsReadFailingRepository(private val inner: TransactionRepository = InMemoryTransactionRepository()) : TransactionRepository {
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

/** A store repository that fails every write, so that the add store dialog of the record form shows its failure message. */
private class WriteFailingStoreRepository(private val inner: StoreRepository = InMemoryStoreRepository()) : StoreRepository {
    var failWrites = false

    override fun get(id: String): Store? = inner.get(id)
    override fun getAll(): List<Store> = inner.getAll()
    override fun save(store: Store) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(store)
    }
}

/**
 * What the record form screen draws after each step that it takes (收支紀錄-新增編輯.md 表單, 明細項目, 選擇商店 Dialog,
 * 從過去品項帶入 Dialog, 切換為轉帳 Dialog). Each test runs the same steps as the screen and a real composition that reads the
 * Compose state of [RecordFormScreenState]; a step that leaves the drawn value equal draws nothing.
 */
class RecordFormScreenStateTest {
    private val position = GeoPoint(25.0, 121.5)
    private val located = object : LocationSource {
        override suspend fun permissionGranted() = true
        override suspend fun positionOrNull(): GeoPoint? = position
    }
    private val denied = object : LocationSource {
        override suspend fun permissionGranted() = false
        override suspend fun positionOrNull(): GeoPoint? = null
    }
    private val direct = object : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = RecordFormScreenItemsReadFailingRepository()
    private val storeRepo = WriteFailingStoreRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo)
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    private val storeService = StoreService(storeRepo, transactionRepo)
    private val today = CalendarDate(2026, 11, 21)

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    private val usd: Account = accounts.create(
        "美元帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )

    private fun store(name: String, at: GeoPoint? = null): Store = storeService.add(StoreDraft(name, at))

    /** Saves a record of [store] with its items (name to unit price, quantity 1) through the service. */
    private fun record(store: Store, date: CalendarDate, vararg items: Pair<String, Long>) {
        val lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) }
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, requireNotNull(LineItems.amountOf(lineItems, 0)), checking.id,
                categoryId = food.id, lineItems = lineItems, storeId = store.id,
            ),
        )
    }

    /** An open add form with the three reads applied, as the screen does, and the account and the category chosen. */
    private fun opened(source: LocationSource = located, account: Account = checking): RecordFormModel {
        val m = RecordFormModel(transactions, accounts, categories, balances, { today }, null, stores = storeService, location = source)
        m.open()
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        m.selectAccount(account.id)
        m.selectCategory(food.id)
        return m
    }

    /** An open form together with its screen state, which already shows the form. [show] gets the messages of the add store dialog. */
    private fun openedScreen(
        source: LocationSource = located,
        account: Account = checking,
        show: (String, Boolean) -> Unit = { _, _ -> },
    ): Pair<RecordFormModel, RecordFormScreenState> {
        val m = opened(source, account)
        val screen = RecordFormScreenState(show)
        screen.publish(m)
        return m to screen
    }

    // --- the line items ---

    @Test
    fun theFieldsOfAnItemDrawTheNewTextAfterEachEdit() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.lineItems?.firstOrNull()?.let { drawn += "${it.name}|${it.unitPrice}|${it.quantity}|${it.discount}" } }) { nextFrame ->
            screen.edit(m) { addLineItem() }
            nextFrame()
            screen.edit(m) { setItemName(1, "拿鐵") }
            nextFrame()
            screen.edit(m) { setItemUnitPrice(1, "85") }
            nextFrame()
            screen.edit(m) { setItemQuantity(1, "2") }
            nextFrame()
            screen.edit(m) { setItemDiscount(1, "10") }
            nextFrame()
        }

        assertEquals(listOf("||1|0", "拿鐵||1|0", "拿鐵|85|1|0", "拿鐵|85|2|0", "拿鐵|85|2|10"), drawn)
    }

    @Test
    fun theSubtotalAndTheMessageOfAnItemDrawAgainAfterAnEditThatChangesThem() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.lineItems?.firstOrNull()?.let { drawn += "${it.subtotalText}|${it.quantityError}" } }) { nextFrame ->
            screen.edit(m) { addLineItem() }
            nextFrame()
            screen.edit(m) { setItemUnitPrice(1, "50") }
            nextFrame()
            screen.edit(m) { setItemQuantity(1, "0") }
            nextFrame()
            screen.edit(m) { setItemQuantity(1, "3") }
            nextFrame()
        }

        assertEquals(listOf("-|null", "NT$ 50|null", "-|數量須為 1 到 999 的整數。", "NT$ 150|null"), drawn)
    }

    @Test
    fun twoItemsWithAReceiptDiscountDrawTheDisabledAmountUsd3000WithItsTitle() {
        val (m, screen) = openedScreen(account = usd)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { screen.view?.let { drawn += "${it.amountFieldText}|${it.amountEnabled}|${it.amountDisabledTitle}|${it.amountCurrencyCode}" } },
        ) { nextFrame ->
            screen.edit(m) { addLineItem() }
            screen.edit(m) { setItemName(1, "拿鐵") }
            screen.edit(m) { setItemUnitPrice(1, "12.50") }
            screen.edit(m) { setItemQuantity(1, "2") }
            screen.edit(m) { setItemDiscount(1, "1.00") }
            screen.edit(m) { addLineItem() }
            screen.edit(m) { setItemName(2, "可頌") }
            screen.edit(m) { setItemUnitPrice(2, "8.00") }
            screen.edit(m) { setReceiptDiscount("2.00") }
            nextFrame()
        }

        assertEquals("30.00|false|金額由明細項目計算|USD", drawn.last())
        assertEquals(listOf("USD 24.00", "USD 8.00"), screen.view!!.lineItems.map { it.subtotalText })
    }

    @Test
    fun theAddButtonAndTheTitleDrawAgainAt100ItemsAndAfterADelete() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += "${it.addLineItemEnabled}|${it.addLineItemDisabledTitle}" } }) { nextFrame ->
            repeat(100) { screen.edit(m) { addLineItem() } }
            nextFrame()
            screen.edit(m) { removeLineItem(100) }
            nextFrame()
        }

        assertEquals(listOf("true|null", "false|最多 100 筆明細項目", "true|null"), drawn)
    }

    // --- the 切換為轉帳 Dialog ---

    @Test
    fun theSwitchToTransferDrawsTheDialogAndItsCancelAndConfirmDrawTheForm() {
        val (m, screen) = openedScreen()
        screen.edit(m) { addLineItem() }
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += "${it.form.type}|${it.transferDialog?.title}|${it.lineItems.size}" } }) { nextFrame ->
            screen.edit(m) { setType(TransactionType.TRANSFER) }
            nextFrame()
            screen.edit(m) { cancelSwitchToTransfer() }
            nextFrame()
            screen.edit(m) { setType(TransactionType.TRANSFER) }
            nextFrame()
            screen.edit(m) { confirmSwitchToTransfer() }
            nextFrame()
        }

        assertEquals(
            listOf("EXPENSE|null|1", "EXPENSE|切換為轉帳|1", "EXPENSE|null|1", "EXPENSE|切換為轉帳|1", "TRANSFER|null|0"),
            drawn,
        )
    }

    // --- the store field and the 選擇商店 Dialog ---

    @Test
    fun theStorePickerDrawsItsRowsAndAChosenStoreDrawsItsNameInTheField() {
        store("全聯福利中心")
        store("星巴克 松仁門市")
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { drawn += "${screen.view?.storeName}|${screen.picker?.rows?.map { it.name }}|${screen.view?.storePickerOpen}" },
        ) { nextFrame ->
            assertTrue(screen.openStorePicker(m))
            nextFrame()
            val chosen = screen.picker!!.rows.first { it.name == "星巴克 松仁門市" }
            assertTrue(screen.tapStore(m, chosen.id))
            nextFrame()
        }

        assertEquals(
            listOf("null|null|false", "null|[全聯福利中心, 星巴克 松仁門市]|true", "星巴克 松仁門市|null|false"),
            drawn,
        )
    }

    @Test
    fun cancelInTheStorePickerClosesItAndKeepsTheStore() {
        store("全聯福利中心")
        val (m, screen) = openedScreen()

        assertTrue(screen.openStorePicker(m))
        assertTrue(screen.cancelStorePicker(m))

        assertNull(screen.picker)
        assertNull(screen.view!!.storeName)
        assertFalse(screen.view!!.storePickerOpen)
    }

    @Test
    fun theDistanceOrderDrawsTheWaitAndThenTheRowsWithTheirDistances() {
        store("乙遠店", GeoPoint(25.10, 121.5))
        store("甲近店", GeoPoint(25.001, 121.5))
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                val p = screen.picker
                if (p != null) drawn += "${pickerShownSort(p, screen.choosing)}|${p.loading}|${p.sortEnabled}|${p.rows.map { it.name }}|${p.rows.map { it.distanceText != null }}"
            },
        ) { nextFrame ->
            assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
            nextFrame()
            screen.completeSort(m)
            nextFrame()
        }

        assertEquals(
            listOf(
                "DEFAULT|false|true|[乙遠店, 甲近店]|[false, false]",
                "DISTANCE|true|false|[乙遠店, 甲近店]|[false, false]",
                "DISTANCE|false|true|[甲近店, 乙遠店]|[true, true]",
            ),
            drawn,
        )
        assertNull(screen.choosing)
    }

    @Test
    fun aDeniedPermissionDrawsTheMessageInTheSheetAndGoesBackToTheDefaultOption() {
        store("全聯福利中心", GeoPoint(25.0, 121.5))
        val (m, screen) = openedScreen(source = denied)
        screen.openStorePicker(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { screen.picker?.let { drawn += "${pickerShownSort(it, screen.choosing)}|${it.message?.text}" } },
        ) { nextFrame ->
            screen.beginSort(m, StoreSort.DISTANCE)
            nextFrame()
            screen.completeSort(m)
            nextFrame()
        }

        assertEquals(
            listOf("DEFAULT|null", "DISTANCE|null", "DEFAULT|${LocationMessages.PERMISSION_DENIED}"),
            drawn,
        )
    }

    @Test
    fun theSheetOfAFormWithoutStoresDrawsTheEmptyText() {
        val (m, screen) = openedScreen()

        screen.openStorePicker(m)

        assertEquals("尚無商店，請先新增商店。", screen.picker!!.emptyText)
        assertTrue(screen.picker!!.rows.isEmpty())
    }

    @Test
    fun theAddStoreDialogDrawsEachEditAndItsSaveSelectsTheNewStoreAndClosesBothDialogs() {
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { drawn += "${screen.addStore?.name}|${screen.addStore?.canSave}|${screen.picker != null}|${screen.view?.storeName}" },
        ) { nextFrame ->
            assertTrue(screen.openAddStore(m))
            nextFrame()
            screen.editAddStore(m) { setName("新店") }
            nextFrame()
            screen.saveNewStore(m, direct)
            nextFrame()
        }

        assertEquals(
            listOf("null|null|true|null", "|false|true|null", "新店|true|true|null", "null|null|false|新店"),
            drawn,
        )
        assertEquals(listOf("新店"), storeService.list().map { it.store.name })
    }

    @Test
    fun cancelInTheAddStoreDialogDrawsTheSheetAgain() {
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("新店") }

        assertTrue(screen.cancelAddStore(m))

        assertNull(screen.addStore)
        assertNotNull(screen.picker)
        assertEquals(emptyList(), storeService.list())
    }

    @Test
    fun theLocationOfTheAddStoreDialogDrawsTheWaitAndThenTheResult() {
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.openAddStore(m)
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.addStore?.let { drawn += "${it.locating}|${it.locationText}" } }) { nextFrame ->
            assertTrue(screen.beginLocate(m))
            nextFrame()
            screen.locate(m)
            nextFrame()
        }

        assertEquals(listOf("false|未設定", "true|未設定", "false|已設定"), drawn)
    }

    // --- the messages of the add store dialog ---

    @Test
    fun aFailedSaveOfTheAddStoreDialogShowsItsMessageOnceAndTheDialogStaysOpen() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val (m, screen) = openedScreen(show = { text, isError -> shown += text to isError })
        screen.openStorePicker(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("新店") }
        storeRepo.failWrites = true

        runBlocking { screen.saveNewStore(m, direct) }
        screen.publish(m)

        assertEquals(listOf(StoreFormTexts.ADD_FAILED to true), shown)
        assertNotNull(screen.addStore)
        assertEquals("新店", screen.addStore!!.name)
        assertEquals(emptyList(), storeService.list())
    }

    @Test
    fun theSameFailureOfASecondSaveShowsAgain() {
        val shown = mutableListOf<String>()
        val (m, screen) = openedScreen(show = { text, _ -> shown += text })
        screen.openStorePicker(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("新店") }
        storeRepo.failWrites = true

        runBlocking { screen.saveNewStore(m, direct) }
        runBlocking { screen.saveNewStore(m, direct) }

        assertEquals(listOf(StoreFormTexts.ADD_FAILED, StoreFormTexts.ADD_FAILED), shown)
    }

    @Test
    fun aSuccessfulSaveOfTheAddStoreDialogShowsNoMessage() {
        val shown = mutableListOf<String>()
        val (m, screen) = openedScreen(show = { text, _ -> shown += text })
        screen.openStorePicker(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("新店") }

        runBlocking { screen.saveNewStore(m, direct) }

        assertEquals(emptyList(), shown)
    }

    @Test
    fun aNewAddStoreDialogShowsItsFirstMessageEvenWhenItEqualsTheLastOneOfTheDialogBefore() {
        val shown = mutableListOf<String>()
        val (m, screen) = openedScreen(show = { text, _ -> shown += text })
        screen.openStorePicker(m)
        storeRepo.failWrites = true
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("甲") }
        runBlocking { screen.saveNewStore(m, direct) }
        screen.cancelAddStore(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("乙") }

        runBlocking { screen.saveNewStore(m, direct) }

        assertEquals(listOf(StoreFormTexts.ADD_FAILED, StoreFormTexts.ADD_FAILED), shown)
    }

    // --- the store field ---

    @Test
    fun theClearIconDrawsTheFieldWithoutTheStoreAndKeepsTheItems() {
        val s = store("全聯福利中心")
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.tapStore(m, s.id)
        screen.edit(m) { addLineItem() }
        val drawn = mutableListOf<String>()

        withComposition(draw = { screen.view?.let { drawn += "${it.storeName}|${it.showsClearStore}|${it.lineItems.size}" } }) { nextFrame ->
            screen.edit(m) { tapClearStore() }
            nextFrame()
        }

        assertEquals(listOf("全聯福利中心|true|1", "null|false|1"), drawn)
    }

    // --- the 從過去品項帶入 Dialog ---

    private fun withPastItems(): Pair<RecordFormModel, RecordFormScreenState> {
        val s = store("全聯福利中心")
        record(s, CalendarDate(2026, 11, 1), "鮮奶" to 89, "雞蛋" to 62)
        record(s, CalendarDate(2026, 11, 5), "吐司" to 45)
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.tapStore(m, s.id)
        return m to screen
    }

    @Test
    fun thePastItemsSheetDrawsTheWaitThenTheRowsThenTheCheckedRows() {
        val (m, screen) = withPastItems()
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                val p = screen.pastItems
                if (p != null) drawn += "${p.loading}|${p.rows.map { "${it.name}${if (it.checked) "*" else ""}" }}|${p.canBringIn}"
            },
        ) { nextFrame ->
            assertTrue(screen.openPastItems(m))
            nextFrame()
            screen.loadPastItems(m, direct)
            nextFrame()
            val rows = screen.pastItems!!.rows
            assertTrue(screen.togglePastItem(m, rows.first { it.name == "鮮奶" }.key))
            nextFrame()
        }

        assertEquals(
            listOf("true|[]|false", "false|[吐司, 雞蛋, 鮮奶]|false", "false|[吐司, 雞蛋, 鮮奶*]|true"),
            drawn,
        )
    }

    @Test
    fun bringingInTheCheckedItemsDrawsThemAfterTheCurrentItemsAndClosesTheSheet() {
        val (m, screen) = withPastItems()
        screen.edit(m) { addLineItem() }
        screen.edit(m) { setItemName(1, "現有") }
        screen.openPastItems(m)
        runBlocking { screen.loadPastItems(m, direct) }
        val rows = screen.pastItems!!.rows
        screen.togglePastItem(m, rows.first { it.name == "鮮奶" }.key)
        screen.togglePastItem(m, rows.first { it.name == "雞蛋" }.key)
        val drawn = mutableListOf<String>()

        withComposition(draw = { drawn += "${screen.view?.lineItems?.map { it.name }}|${screen.pastItems != null}" }) { nextFrame ->
            assertTrue(screen.bringInPastItems(m))
            nextFrame()
        }

        assertEquals(listOf("[現有]|true", "[現有, 雞蛋, 鮮奶]|false"), drawn)
    }

    @Test
    fun cancelInThePastItemsSheetClosesItAndBringsNothing() {
        val (m, screen) = withPastItems()
        screen.openPastItems(m)
        runBlocking { screen.loadPastItems(m, direct) }
        screen.togglePastItem(m, screen.pastItems!!.rows.first().key)

        assertTrue(screen.cancelPastItems(m))

        assertNull(screen.pastItems)
        assertEquals(emptyList(), screen.view!!.lineItems)
    }

    @Test
    fun aFailedReadDrawsTheMessageWithItsRetryAndTheRetryDrawsTheWaitAndThenTheRows() {
        val s = store("全聯福利中心")
        record(s, CalendarDate(2026, 11, 1), "鮮奶" to 89)
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.tapStore(m, s.id)
        transactionRepo.failItemsRead = true
        val drawn = mutableListOf<String>()

        withComposition(
            draw = { screen.pastItems?.let { drawn += "${it.loading}|${it.failedMessage}|${it.retryLabel}|${it.rows.size}|${it.canBringIn}" } },
        ) { nextFrame ->
            screen.openPastItems(m)
            nextFrame()
            screen.loadPastItems(m, direct)
            nextFrame()
            transactionRepo.failItemsRead = false
            assertTrue(screen.retryPastItems(m))
            nextFrame()
            screen.loadPastItems(m, direct)
            nextFrame()
        }

        assertEquals(
            listOf(
                "true|null|null|0|false",
                "false|查詢失敗，請重新操作。|重試|0|false",
                "true|null|null|0|false",
                "false|null|null|1|false",
            ),
            drawn,
        )
    }

    @Test
    fun aStoreWithNoPastItemsDrawsTheEmptyText() {
        val s = store("全聯福利中心")
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.tapStore(m, s.id)

        screen.openPastItems(m)
        runBlocking { screen.loadPastItems(m, direct) }

        assertEquals("此商店尚無可帶入的品項。", screen.pastItems!!.emptyText)
        assertFalse(screen.pastItems!!.canBringIn)
    }

    @Test
    fun theRowsAtTheLimitAreOffWithTheTitleOfTheSheet() {
        val s = store("全聯福利中心")
        record(s, CalendarDate(2026, 11, 1), "甲" to 10, "乙" to 20)
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.tapStore(m, s.id)
        repeat(99) { screen.edit(m) { addLineItem() } }
        screen.openPastItems(m)
        runBlocking { screen.loadPastItems(m, direct) }

        screen.togglePastItem(m, screen.pastItems!!.rows.first { it.name == "乙" }.key)

        val rows = screen.pastItems!!.rows
        assertEquals(listOf(true, false), rows.map { it.enabled })
        assertEquals(listOf(null, "最多 100 筆明細項目"), rows.map { it.disabledTitle })
    }

    @Test
    fun theAddStoreDialogShowsTheSaveBeforeTheWriteRunsAndNothingAfterTheDialogClosed() {
        val (m, screen) = openedScreen()
        screen.openStorePicker(m)
        screen.openAddStore(m)
        screen.editAddStore(m) { setName("新店") }
        var savingWhenTheWriteRan: Boolean? = null
        val spying = object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T {
                savingWhenTheWriteRan = screen.addStore?.saving
                return block()
            }
        }

        runBlocking { screen.saveNewStore(m, spying) }

        assertEquals(true, savingWhenTheWriteRan)
        assertNull(screen.addStore)
    }

    @Test
    fun aSecondLoadOfTheSameSheetStartsNoRead() {
        val (m, screen) = withPastItems()
        screen.openPastItems(m)
        var reads = 0
        val counting = object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T {
                reads++
                return block()
            }
        }

        runBlocking {
            screen.loadPastItems(m, counting)
            screen.loadPastItems(m, counting)
        }

        assertEquals(1, reads)
    }

    @Test
    fun theTapOnTheStoreAndOnThePastItemsDoNothingWhileTheFormTakesNoInput() {
        val (m, screen) = openedScreen()
        screen.edit(m) { addLineItem() }
        screen.edit(m) { setType(TransactionType.TRANSFER) } // the dialog opens: the form takes no input behind it

        assertFalse(screen.openStorePicker(m))
        assertFalse(screen.openPastItems(m))
        assertNull(screen.picker)
        assertNull(screen.pastItems)
    }

    @Test
    fun aStateThatDidNotChangeDrawsNothingNew() {
        val (m, screen) = openedScreen()
        val drawn = mutableListOf<String>()

        withComposition(draw = { drawn += screen.view?.form?.note.orEmpty() }) { nextFrame ->
            screen.publish(m)
            nextFrame()
        }

        assertEquals(1, drawn.size)
    }

    // --- the handlers that the sheets and the add store dialog send (the composable only passes them on) ---

    /** Gives a position only when [position] completes, and counts the requests. */
    private class GatedLocation : LocationSource {
        val position = CompletableDeferred<GeoPoint?>()
        var requests = 0

        override suspend fun permissionGranted() = true

        override suspend fun positionOrNull(): GeoPoint? {
            requests++
            return position.await()
        }
    }

    /** The actions of the form on [screen]; the coroutines of the handlers start at once, on this thread. */
    private fun sheetsOf(screen: RecordFormScreenState, runner: BlockingRunner = direct) =
        RecordFormSheetActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner, io = EmptyCoroutineContext)

    @Test
    fun theSortHandlerDrawsTheWaitAtOnceAndTheRowsWhenThePositionComesAndAnotherTapWhileItWaitsStartsNothing() {
        store("乙遠店", GeoPoint(25.10, 121.5))
        store("甲近店", GeoPoint(25.001, 121.5))
        val gated = GatedLocation()
        val (m, screen) = openedScreen(source = gated)
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)
        val handlers = sheets.pickerHandlers(m)

        handlers.onSort(StoreSort.DISTANCE)
        handlers.onSort(StoreSort.DISTANCE)

        assertEquals(StoreSort.DISTANCE, pickerShownSort(screen.picker!!, screen.choosing))
        assertTrue(screen.picker!!.loading)
        assertFalse(screen.picker!!.sortEnabled)
        assertEquals(1, gated.requests)
        gated.position.complete(GeoPoint(25.0, 121.5))
        assertNull(screen.choosing)
        assertFalse(screen.picker!!.loading)
        assertEquals(listOf("甲近店", "乙遠店"), screen.picker!!.rows.map { it.name })
    }

    @Test
    fun theSortHandlerOfADeniedPermissionDrawsTheMessageAndTheDefaultOption() {
        store("全聯福利中心", GeoPoint(25.0, 121.5))
        val (m, screen) = openedScreen(source = denied)
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)

        sheets.pickerHandlers(m).onSort(StoreSort.DISTANCE)

        assertEquals(StoreSort.DEFAULT, pickerShownSort(screen.picker!!, screen.choosing))
        assertEquals(LocationMessages.PERMISSION_DENIED, screen.picker!!.message?.text)
        assertNull(screen.choosing)
    }

    @Test
    fun thePickHandlerChoosesTheStoreAndClosesTheSheetAndTheCancelHandlerClosesItWithoutAStore() {
        val s = store("全聯福利中心")
        val (m, screen) = openedScreen()
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)
        sheets.pickerHandlers(m).onCancel()
        assertNull(screen.picker)
        assertNull(screen.view!!.storeName)

        screen.openStorePicker(m)
        sheets.pickerHandlers(m).onPick(s.id)

        assertNull(screen.picker)
        assertEquals("全聯福利中心", screen.view!!.storeName)
    }

    @Test
    fun theAddHandlerOfTheSheetOpensTheAddStoreDialogAndItsCancelHandlerShowsTheSheetAgain() {
        val (m, screen) = openedScreen()
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)

        sheets.pickerHandlers(m).onAdd()
        assertNotNull(screen.addStore)
        sheets.addStoreHandlers(m).onCancel()

        assertNull(screen.addStore)
        assertNotNull(screen.picker)
    }

    @Test
    fun theHandlersOfTheAddStoreDialogEditTheFieldsAndTheSaveHandlerSelectsTheNewStore() {
        val (m, screen) = openedScreen()
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)
        screen.openAddStore(m)
        val handlers = sheets.addStoreHandlers(m)

        handlers.onName("新店")
        handlers.onNote("近捷運")
        assertEquals("新店|近捷運", "${screen.addStore!!.name}|${screen.addStore!!.note}")
        handlers.onSave()

        assertNull(screen.addStore)
        assertNull(screen.picker)
        assertEquals("新店", screen.view!!.storeName)
        assertEquals(listOf("新店"), storeService.list().map { it.store.name })
    }

    @Test
    fun theSaveHandlerOfAFailedWriteKeepsTheDialogOpenWithItsInputAndShowsTheMessageOnce() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val (m, screen) = openedScreen(show = { text, isError -> shown += text to isError })
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)
        screen.openAddStore(m)
        val handlers = sheets.addStoreHandlers(m)
        handlers.onName("新店")
        storeRepo.failWrites = true

        handlers.onSave()

        assertEquals(listOf(StoreFormTexts.ADD_FAILED to true), shown)
        assertEquals("新店", screen.addStore!!.name)
    }

    @Test
    fun theLocateHandlerDrawsTheWaitAtOnceAndTheResultAfterItAndAClearHandlerRemovesIt() {
        val gated = GatedLocation()
        val (m, screen) = openedScreen(source = gated)
        val sheets = sheetsOf(screen)
        screen.openStorePicker(m)
        screen.openAddStore(m)
        val handlers = sheets.addStoreHandlers(m)

        handlers.onLocate()
        handlers.onLocate()

        assertTrue(screen.addStore!!.locating)
        assertEquals(1, gated.requests)
        gated.position.complete(GeoPoint(25.0, 121.5))
        assertFalse(screen.addStore!!.locating)
        assertEquals("已設定", screen.addStore!!.locationText)
        handlers.onClearLocation()
        assertEquals("未設定", screen.addStore!!.locationText)
    }

    @Test
    fun theOpenHandlerOfThePastItemsReadsTheRowsAndTheRetryHandlerReadsAgainAfterAFailure() {
        val (m, screen) = withPastItems()
        val sheets = sheetsOf(screen)
        transactionRepo.failItemsRead = true

        sheets.openPastItems(m)
        assertEquals("查詢失敗，請重新操作。", screen.pastItems!!.failedMessage)
        transactionRepo.failItemsRead = false
        sheets.pastItemsHandlers(m).onRetry()

        assertNull(screen.pastItems!!.failedMessage)
        assertEquals(listOf("吐司", "雞蛋", "鮮奶"), screen.pastItems!!.rows.map { it.name })
    }

    @Test
    fun theHandlersOfThePastItemsCheckARowBringItInAndCancelWithoutBringingAnything() {
        val (m, screen) = withPastItems()
        val sheets = sheetsOf(screen)
        sheets.openPastItems(m)
        val handlers = sheets.pastItemsHandlers(m)

        handlers.onCancel()
        assertNull(screen.pastItems)
        assertEquals(emptyList(), screen.view!!.lineItems)

        sheets.openPastItems(m)
        handlers.onToggle(screen.pastItems!!.rows.first { it.name == "鮮奶" }.key)
        assertTrue(screen.pastItems!!.canBringIn)
        handlers.onBringIn()

        assertNull(screen.pastItems)
        assertEquals(listOf("鮮奶"), screen.view!!.lineItems.map { it.name })
    }
}
