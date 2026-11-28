package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The 從過去品項帶入 Dialog: the list of a store, the checks, 帶入, and the example of 收支紀錄.md 計算範例. */
class PastItemsModelTest {
    private val f = RecordStoreFixture()
    private val shop: Store = f.store("全聯")

    private val day10 = CalendarDate(2026, 11, 10)
    private val day15 = CalendarDate(2026, 11, 15)
    private val day18 = CalendarDate(2026, 11, 18)
    private val day20 = CalendarDate(2026, 11, 20)

    /** Records A to E of the table, saved in this order. */
    private fun theExample(): Map<String, Transaction> = mapOf(
        "A" to f.record(f.checking, day10, shop, "牛奶" to 85, "coke" to 30, "雞蛋" to 60),
        "B" to f.record(f.cash, day15, shop, "Coke" to 35),
        "C" to f.record(f.cash, day18, shop, "牛奶" to 90),
        "D" to f.record(f.checking, day18, shop, "牛奶" to 92),
        "E" to f.record(f.usdAccount, day20, shop, "牛奶" to 300),
    )

    private fun editPrice(record: Transaction, name: String, price: Long) {
        val now = f.transactions.get(record.id)!!
        val items = now.lineItems.map { if (it.name == name) it.copy(unitPrice = price) else it }
        f.transactions.edit(
            now.id,
            TransactionDraft(
                TransactionType.EXPENSE, now.date, items.sumOf { it.unitPrice * it.quantity - it.discount }, now.accountId,
                categoryId = now.categoryId, lineItems = items, storeId = now.storeId,
            ),
        )
    }

    /** An open add form with the checking account (NT$) and the store of the example chosen. */
    private fun form(account: Account = f.checking): RecordFormModel {
        val m = f.expenseForm(account, amount = "")
        if (account.currency.isForeign) m.setRate("32")
        m.openStorePicker()!!.tapStore(shop.id)
        return m
    }

    /** Opens the dialog and reads its items, as the screen does. */
    private fun opened(m: RecordFormModel): PastItemsModel {
        val dialog = assertNotNull(m.openPastItems())
        dialog.load()
        return dialog
    }

    private fun PastItemsModel.names() = state.rows.map { it.name }

    // ---- the example (收支紀錄.md 計算範例) ----

    @Test
    fun theExampleListsMilk92Coke35AndEggs60InThisOrder() {
        theExample()

        val dialog = opened(form())

        assertEquals(listOf("牛奶", "Coke", "雞蛋"), dialog.names())
        assertEquals(listOf("NT$ 92", "NT$ 35", "NT$ 60"), dialog.state.rows.map { it.priceText })
        assertTrue(dialog.state.rows.none { it.checked })
    }

    @Test
    fun bringingInMilkAndCokeGivesTwoItemsAndAnAmountOf127() {
        theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)
        dialog.toggle(dialog.state.rows[1].key)

        assertTrue(dialog.bringIn())

        val v = m.view()
        assertEquals(listOf("牛奶", "Coke"), v.lineItems.map { it.name })
        assertEquals(listOf("92", "35"), v.lineItems.map { it.unitPrice })
        assertEquals(listOf("1", "1"), v.lineItems.map { it.quantity })
        assertEquals(listOf("0", "0"), v.lineItems.map { it.discount })
        assertEquals("127", v.amountFieldText)
        assertTrue(v.showsReceiptDiscount)
        assertEquals("0", v.receiptDiscountText)
        assertFalse(v.amountEnabled)
        assertTrue(v.canSave)
        assertFalse(v.pastItemsOpen)
        assertNull(m.pastItems)
    }

    @Test
    fun afterThePriceOfDChangesTo95TheAddedItemKeeps92AndTheListShows95() {
        val records = theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)
        dialog.bringIn()

        editPrice(records.getValue("D"), "牛奶", 95)

        assertEquals(listOf("92"), m.view().lineItems.map { it.unitPrice })
        assertEquals("92", m.view().amountFieldText)
        val again = opened(m)
        assertEquals("NT$ 95", again.state.rows.first { it.name == "牛奶" }.priceText)
    }

    @Test
    fun afterCChangesTo91AndIsSavedTheListShows91() {
        val records = theExample()
        editPrice(records.getValue("D"), "牛奶", 95)
        editPrice(records.getValue("C"), "牛奶", 91)

        val dialog = opened(form())

        assertEquals("NT$ 91", dialog.state.rows.first { it.name == "牛奶" }.priceText)
    }

    @Test
    fun recordEInUsdNeverCountsForATwdAccountAndAUsdFormListsOnlyIt() {
        theExample()

        val twd = opened(form())
        assertEquals(listOf("牛奶", "Coke", "雞蛋"), twd.names())
        assertFalse(twd.state.rows.any { it.priceText.contains("USD") })

        val usd = opened(form(f.usdAccount))
        assertEquals(listOf("牛奶"), usd.names())
        assertEquals(listOf("USD 3.00"), usd.state.rows.map { it.priceText })
    }

    @Test
    fun aUsdItemIsBroughtInWithItsDecimals() {
        theExample()
        val m = form(f.usdAccount)
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows.single().key)

        dialog.bringIn()

        assertEquals(listOf("3.00"), m.view().lineItems.map { it.unitPrice })
        assertEquals("3.00", m.view().amountFieldText)
    }

    // ---- what the list holds ----

    @Test
    fun theListIsReadWithTheLineItemsOfTheRecords() {
        f.record(f.checking, day10, shop, "牛奶" to 85)

        // The plain read of the records has no items; the list still shows the item.
        assertTrue(f.transactionRepo.getAll().all { it.lineItems.isEmpty() })
        assertEquals(listOf("牛奶"), opened(form()).names())
    }

    @Test
    fun anOlderDatedRecordThatWasSavedLastNeverWinsAndTheListIsByDateThenName() {
        val cafe = f.store("Cafe")
        val nov8 = CalendarDate(2026, 11, 8)
        // Saved in this order; R1 has the oldest date of the Latte records and the latest save time of all.
        f.record(f.checking, nov8, cafe, "LATTE" to 120) // R2
        f.record(f.checking, nov8, cafe, "latte" to 130, "Latte" to 140) // R3, saved after R2
        f.record(f.checking, nov8, cafe, "Bagel" to 50) // R4
        f.record(f.checking, nov8, cafe, "Apple" to 60) // R5
        f.record(f.checking, CalendarDate(2026, 10, 20), cafe, "Cookie" to 30) // R6
        f.record(f.checking, CalendarDate(2026, 10, 1), cafe, "Almond" to 20) // R7
        f.record(f.checking, CalendarDate(2026, 11, 1), cafe, "Latte " to 100) // R1, saved last of all
        val m = f.expenseForm(f.checking, amount = "")
        m.openStorePicker()!!.tapStore(cafe.id)

        val dialog = opened(m)

        assertEquals(listOf("Apple", "Bagel", "Latte", "Cookie", "Almond"), dialog.names())
        assertEquals(listOf("NT$ 60", "NT$ 50", "NT$ 140", "NT$ 30", "NT$ 20"), dialog.state.rows.map { it.priceText })
    }

    @Test
    fun theListIsBuiltAgainAtEveryOpen() {
        val records = theExample()
        val m = form()
        val first = opened(m)
        assertEquals("NT$ 92", first.state.rows.first { it.name == "牛奶" }.priceText)
        first.cancel()

        editPrice(records.getValue("D"), "牛奶", 95)
        f.record(f.checking, day20, shop, "吐司" to 45)
        val second = opened(m)

        assertEquals(listOf("吐司", "牛奶", "Coke", "雞蛋"), second.names())
        assertEquals("NT$ 95", second.state.rows.first { it.name == "牛奶" }.priceText)
    }

    @Test
    fun theItemsOfTheFormThatAreNotSavedYetDoNotCount() {
        f.record(f.checking, day10, shop, "牛奶" to 85)
        val m = form()
        assertTrue(m.addLineItem())
        val key = m.view().lineItems.single().key
        m.setItemName(key, "尚未儲存")
        m.setItemUnitPrice(key, "10")

        assertEquals(listOf("牛奶"), opened(m).names())
    }

    @Test
    fun anEditedRecordCountsWithItsSavedContentAndNotWithTheChangesOfTheForm() {
        val records = theExample()
        val m = f.opened(records.getValue("D").id)
        val key = m.view().lineItems.single().key
        m.setItemUnitPrice(key, "100")
        m.setItemName(key, "改名")

        val dialog = opened(m)

        assertEquals(listOf("牛奶", "Coke", "雞蛋"), dialog.names())
        assertEquals("NT$ 92", dialog.state.rows.first { it.name == "牛奶" }.priceText)
    }

    @Test
    fun aRecordOfAFutureDateCounts() {
        f.record(f.checking, day10, shop, "牛奶" to 85)
        f.record(f.checking, CalendarDate(2099, 1, 1), shop, "牛奶" to 99)

        val dialog = opened(form())

        assertEquals("NT$ 99", dialog.state.rows.single().priceText)
    }

    // ---- 進入 Dialog ----

    @Test
    fun whileTheItemsAreReadTheListLoadsAndBringInIsOff() {
        theExample()
        val dialog = assertNotNull(form().openPastItems())

        assertTrue(dialog.needsLoad)
        assertTrue(dialog.state.loading)
        assertFalse(dialog.state.canBringIn)
        assertNull(dialog.state.failedMessage)
        assertNull(dialog.state.emptyText)
        assertTrue(dialog.state.rows.isEmpty())
        assertFalse(dialog.bringIn())

        dialog.load()

        assertFalse(dialog.needsLoad)
        assertFalse(dialog.state.loading)
    }

    @Test
    fun aFailedReadShowsTheMessageWithRetryAndBringInIsOff() {
        theExample()
        f.transactionRepo.failItemsRead = true
        val dialog = assertNotNull(form().openPastItems())

        dialog.load()

        assertFalse(dialog.state.loading)
        assertEquals("查詢失敗，請重新操作。", dialog.state.failedMessage)
        assertEquals("重試", dialog.state.retryLabel)
        assertFalse(dialog.state.canBringIn)
        assertTrue(dialog.state.rows.isEmpty())
        assertNull(dialog.state.emptyText)
    }

    @Test
    fun theRetryReadsAgainAndAFailureThatRepeatsShowsTheMessageAgain() {
        theExample()
        f.transactionRepo.failItemsRead = true
        val dialog = assertNotNull(form().openPastItems())
        dialog.load()

        assertTrue(dialog.tapRetry())
        assertTrue(dialog.state.loading)
        assertTrue(dialog.needsLoad)
        dialog.load()
        assertEquals("查詢失敗，請重新操作。", dialog.state.failedMessage)

        f.transactionRepo.failItemsRead = false
        assertTrue(dialog.tapRetry())
        dialog.load()

        assertNull(dialog.state.failedMessage)
        assertNull(dialog.state.retryLabel)
        assertEquals(listOf("牛奶", "Coke", "雞蛋"), dialog.names())
    }

    @Test
    fun theRetryIsOnlyForAFailedRead() {
        theExample()
        val dialog = opened(form())

        assertFalse(dialog.tapRetry())
    }

    @Test
    fun aStoreWithNoPastItemsShowsTheEmptyTextAndBringInIsOff() {
        val dialog = opened(form())

        assertEquals("此商店尚無可帶入的品項。", dialog.state.emptyText)
        assertTrue(dialog.state.rows.isEmpty())
        assertFalse(dialog.state.canBringIn)
        assertNull(dialog.state.failedMessage)
    }

    @Test
    fun aStoreWhoseRecordsHaveNoItemsOrAreInAnotherCurrencyShowsTheEmptyText() {
        f.record(f.checking, day10, shop)
        f.record(f.usdAccount, day15, shop, "牛奶" to 300)

        assertEquals("此商店尚無可帶入的品項。", opened(form()).state.emptyText)
    }

    // ---- the checks ----

    @Test
    fun nothingIsCheckedAtFirstAndBringInIsOffUntilAnItemIsChecked() {
        theExample()
        val dialog = opened(form())
        assertFalse(dialog.state.canBringIn)
        assertEquals(0, dialog.state.checkedCount)

        assertTrue(dialog.toggle(dialog.state.rows[1].key))

        assertTrue(dialog.state.rows[1].checked)
        assertEquals(1, dialog.state.checkedCount)
        assertTrue(dialog.state.canBringIn)

        assertTrue(dialog.toggle(dialog.state.rows[1].key))

        assertFalse(dialog.state.canBringIn)
        assertEquals(0, dialog.state.checkedCount)
    }

    @Test
    fun toggleNeedsAnItemOfTheList() {
        theExample()
        val dialog = assertNotNull(form().openPastItems())
        // Before the read the list is empty, so no key is an item of it.
        assertFalse(dialog.toggle("牛奶"))
        dialog.load()

        assertFalse(dialog.toggle("不存在"))
        assertTrue(dialog.state.rows.none { it.checked })
    }

    @Test
    fun atMost100MinusTheCurrentItemsCanBeCheckedAndTheRestAreOffWithTheTitle() {
        theExample()
        val m = form()
        repeat(98) { assertTrue(m.addLineItem()) }
        val dialog = opened(m)

        assertTrue(dialog.toggle(dialog.state.rows[0].key))
        assertTrue(dialog.state.rows.all { it.enabled })
        assertTrue(dialog.toggle(dialog.state.rows[1].key))

        // Two are checked, which is 100 minus 98: the unchecked one is off.
        val rows = dialog.state.rows
        assertEquals(listOf(true, true, false), rows.map { it.checked })
        assertEquals(listOf(true, true, false), rows.map { it.enabled })
        assertEquals(listOf(null, null, "最多 100 筆明細項目"), rows.map { it.disabledTitle })
        assertFalse(dialog.toggle(rows[2].key))
        assertFalse(dialog.state.rows[2].checked)

        // Unchecking one gives the room back.
        assertTrue(dialog.toggle(rows[0].key))
        assertTrue(dialog.state.rows.all { it.enabled })
        assertTrue(dialog.state.rows.all { it.disabledTitle == null })
        assertTrue(dialog.toggle(rows[2].key))
    }

    @Test
    fun withOneItemOfRoomOnlyOneItemCanBeChecked() {
        theExample()
        val m = form()
        repeat(99) { assertTrue(m.addLineItem()) }
        val dialog = opened(m)

        assertTrue(dialog.toggle(dialog.state.rows[0].key))

        assertFalse(dialog.toggle(dialog.state.rows[1].key))
        assertEquals(listOf(true, false, false), dialog.state.rows.map { it.enabled })
    }

    @Test
    fun theLimitFollowsTheItemsOfTheFormAtTheOpen() {
        theExample()
        val m = form()
        repeat(97) { assertTrue(m.addLineItem()) }

        val dialog = opened(m)

        assertEquals(3, dialog.state.rows.size)
        dialog.state.rows.forEach { assertTrue(dialog.toggle(it.key)) }
        assertEquals(3, dialog.state.checkedCount)
    }

    // ---- 點擊帶入 ----

    @Test
    fun theCheckedItemsAreAddedInListOrderAndNotInTheOrderOfTheChecks() {
        theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[2].key)
        dialog.toggle(dialog.state.rows[0].key)

        dialog.bringIn()

        assertEquals(listOf("牛奶", "雞蛋"), m.view().lineItems.map { it.name })
        assertEquals("152", m.view().amountFieldText)
    }

    @Test
    fun theItemsComeAfterTheCurrentItemsAndAnItemWithTheSameNameIsAddedAsUsual() {
        theExample()
        val m = form()
        assertTrue(m.addLineItem())
        val key = m.view().lineItems.single().key
        m.setItemName(key, "牛奶")
        m.setItemUnitPrice(key, "80")
        m.setItemQuantity(key, "2")
        m.setItemDiscount(key, "10")
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows.first { it.name == "牛奶" }.key)

        dialog.bringIn()

        val items = m.view().lineItems
        assertEquals(listOf("牛奶", "牛奶"), items.map { it.name })
        assertEquals(listOf("80", "92"), items.map { it.unitPrice })
        assertEquals(listOf("2", "1"), items.map { it.quantity })
        assertEquals(listOf("10", "0"), items.map { it.discount })
        assertEquals(2, items.map { it.key }.toSet().size)
        // 80 x 2 - 10 = 150, plus 92.
        assertEquals("242", m.view().amountFieldText)
    }

    @Test
    fun theBroughtInItemsAreIndependentCopiesOfTheForm() {
        val records = theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)
        dialog.bringIn()
        val key = m.view().lineItems.single().key

        m.setItemName(key, "改過的名稱")
        m.setItemUnitPrice(key, "1")

        val stored = f.transactions.get(records.getValue("D").id)!!
        assertEquals(listOf(LineItem("牛奶", 92, 1, 0)), stored.lineItems)
        assertEquals("NT$ 92", opened(m).state.rows.first { it.name == "牛奶" }.priceText)
    }

    @Test
    fun theBroughtInItemsAreSavedWithTheRecord() {
        theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)
        dialog.toggle(dialog.state.rows[1].key)
        dialog.bringIn()
        m.selectCategory(f.food.id)

        f.save(m)

        val saved = f.transactionRepo.getAllWithItems().last()
        assertEquals(listOf(LineItem("牛奶", 92, 1, 0), LineItem("Coke", 35, 1, 0)), saved.lineItems)
        assertEquals(127L, saved.amount)
        assertEquals(shop.id, saved.storeId)
    }

    @Test
    fun bringingInReplacesNothingOfTheOtherInput() {
        theExample()
        val m = form()
        m.setNote("備註")
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)

        dialog.bringIn()

        assertEquals("備註", m.view().form.note)
        assertEquals(shop.id, m.view().form.storeId)
        assertEquals(f.checking.id, m.view().form.accountId)
    }

    @Test
    fun cancelClosesTheDialogAndAddsNothing() {
        theExample()
        val m = form()
        val dialog = opened(m)
        dialog.toggle(dialog.state.rows[0].key)

        assertTrue(dialog.cancel())

        assertTrue(dialog.state.closed)
        assertNull(m.pastItems)
        assertFalse(m.view().pastItemsOpen)
        assertTrue(m.view().lineItems.isEmpty())
    }

    @Test
    fun aClosedDialogTakesNoMoreTaps() {
        theExample()
        val dialog = opened(form())
        dialog.toggle(dialog.state.rows[0].key)
        dialog.bringIn()

        assertFalse(dialog.bringIn())
        assertFalse(dialog.cancel())
        assertFalse(dialog.toggle(dialog.state.rows[1].key))
    }

    @Test
    fun theFormTakesNoInputWhileTheDialogIsOpen() {
        theExample()
        val m = form()
        m.setAmount("100")
        m.setNote("備註")
        assertTrue(m.view().canSave)
        opened(m)

        assertTrue(m.view().pastItemsOpen)
        m.setNote("改")
        assertEquals("備註", m.view().form.note)
        assertFalse(m.addLineItem())
        assertNull(m.beginSave())
        assertNull(m.openPastItems())
        assertNull(m.openStorePicker())
        assertFalse(m.tapClearStore())
    }

    @Test
    fun theReadFailureOfTheStoreOfAnEditedRecordFailsTheRecordRead() {
        val saved = f.record(f.checking, day10, shop, "牛奶" to 85)
        f.storeRepo.failReads = true
        val m = f.newModel(saved.id)
        m.open()

        assertEquals(RecordRead.Failed, m.readRecord())
    }
}
