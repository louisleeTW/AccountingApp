package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 從過去品項帶入 counts only the records whose record currency equals the current record currency of the form: the
 * consumption currency of a card record, else the currency of the account (收支紀錄-從過去品項帶入.md 欄位說明).
 */
class PastItemsCardCurrencyTest {
    private val f = CardFormFixture()
    private val checking: Account = f.current("活存", balance = 1_000_000)
    private val usdAccount: Account = f.usdAccount("美元帳戶", balanceMinor = 1_000_000)
    private val card: Card = f.card(checking, "卡A")
    private val store: Store = f.store("全聯")
    private val d1 = CalendarDate(2026, 11, 10)
    private val d2 = CalendarDate(2026, 11, 12)
    private val d3 = CalendarDate(2026, 11, 14)
    private val d4 = CalendarDate(2026, 11, 16)

    private fun record(
        account: Account,
        date: CalendarDate,
        name: String,
        price: Long,
        cardId: String? = null,
        currency: Currency = Currency.TWD,
    ) {
        val items = listOf(LineItem(name, price, 1, 0))
        val foreignRate = ExchangeRate.parse("32")
        val rate = foreignRate.takeIf { (cardId != null && currency.isForeign) || (cardId == null && account.currency.isForeign) }
        val twdAmount = (price * 32 / currency.minorPerUnit).takeIf { cardId != null && currency.isForeign }
        f.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, requireNotNull(LineItems.amountOf(items, 0)), account.id, categoryId = f.food.id,
                rate = rate, lineItems = items, storeId = store.id, cardId = cardId, consumptionCurrency = currency, twdAmount = twdAmount,
            ),
        )
    }

    /** Four records of one store: a TWD debit, a TWD card record, a USD card record, and a record of a USD account. */
    private fun fourRecords() {
        record(checking, d1, "牛奶", 85)
        record(checking, d2, "Coke", 35, cardId = card.id)
        record(checking, d3, "Milk", 300, cardId = card.id, currency = Currency.USD)
        record(usdAccount, d4, "Bread", 200)
    }

    private fun formAtTheStore(account: Account): RecordFormModel {
        val m = f.expenseForm(account)
        assertTrue(assertNotNull(m.openStorePicker()).tapStore(store.id))
        return m
    }

    private fun pastItemRows(m: RecordFormModel): List<Pair<String, String>> {
        val dialog = assertNotNull(m.openPastItems())
        dialog.load()
        val rows = dialog.state.rows.map { it.name to it.priceText }
        dialog.cancel()
        return rows
    }

    @Test
    fun anAccountDebitFormInTwdCountsTheRecordsInTwdOfDebitAndOfCardAndNoForeignRecord() {
        fourRecords()
        val m = formAtTheStore(checking)

        assertEquals(listOf("Coke" to "NT\$ 35", "牛奶" to "NT\$ 85"), pastItemRows(m))
    }

    @Test
    fun aCardFormInTwdCountsTheSameRecordsAsTheAccountDebitForm() {
        fourRecords()
        val m = formAtTheStore(checking)
        m.selectPaymentMethod(card.id)

        assertEquals(listOf("Coke" to "NT\$ 35", "牛奶" to "NT\$ 85"), pastItemRows(m))
    }

    @Test
    fun aCardFormInUsdCountsTheUsdCardRecordsAndTheRecordsOfAUsdAccountAndShowsUsdPrices() {
        fourRecords()
        val m = formAtTheStore(checking)
        m.selectPaymentMethod(card.id)
        m.selectConsumptionCurrency(Currency.USD)

        assertEquals(listOf("Bread" to "USD 2.00", "Milk" to "USD 3.00"), pastItemRows(m))
    }

    @Test
    fun aFormOfAUsdAccountCountsTheUsdCardRecordOfAnotherAccountToo() {
        fourRecords()
        val m = formAtTheStore(usdAccount)

        assertEquals(listOf("Bread" to "USD 2.00", "Milk" to "USD 3.00"), pastItemRows(m))
    }

    @Test
    fun aCardFormInAConsumptionCurrencyWithoutRecordsHasNoItemToBringIn() {
        fourRecords()
        val m = formAtTheStore(checking)
        m.selectPaymentMethod(card.id)
        m.selectConsumptionCurrency(Currency.JPY)

        assertEquals(emptyList(), pastItemRows(m))
        val dialog = assertNotNull(m.openPastItems())
        dialog.load()
        assertEquals(PastItemsTexts.EMPTY, dialog.state.emptyText)
    }

    @Test
    fun theListIsBuiltAgainAtEachOpenAfterTheConsumptionCurrencyChanged() {
        fourRecords()
        val m = formAtTheStore(checking)
        m.selectPaymentMethod(card.id)
        val inTwd = pastItemRows(m)

        m.selectConsumptionCurrency(Currency.USD)
        val inUsd = pastItemRows(m)
        m.selectConsumptionCurrency(Currency.TWD)

        assertEquals(listOf("Coke" to "NT\$ 35", "牛奶" to "NT\$ 85"), inTwd)
        assertEquals(listOf("Bread" to "USD 2.00", "Milk" to "USD 3.00"), inUsd)
        assertEquals(inTwd, pastItemRows(m))
    }

    @Test
    fun aBroughtInItemOfAUsdCardFormHasTheUsdUnitPriceAndTheAmountFollowsInUsd() {
        fourRecords()
        val m = formAtTheStore(checking)
        m.selectPaymentMethod(card.id)
        m.selectConsumptionCurrency(Currency.USD)
        m.setRate("32")
        val dialog = assertNotNull(m.openPastItems())
        dialog.load()
        assertTrue(dialog.toggle(dialog.state.rows.first { it.name == "Milk" }.key))
        assertTrue(dialog.bringIn())

        val view = m.view()

        assertEquals(listOf("Milk"), view.lineItems.map { it.name })
        assertEquals("3.00", view.lineItems.single().unitPrice)
        assertEquals("3.00", view.amountFieldText)
        assertEquals("96", view.form.creditedText)
    }

    @Test
    fun theServiceCountsACardRecordByItsConsumptionCurrencyAndNotByTheCurrencyOfItsAccount() {
        fourRecords()

        assertEquals(listOf("Bread", "Milk"), f.transactions.pastItems(store.id, Currency.USD).map { it.name })
        assertEquals(listOf("Coke", "牛奶"), f.transactions.pastItems(store.id, Currency.TWD).map { it.name })
    }
}
