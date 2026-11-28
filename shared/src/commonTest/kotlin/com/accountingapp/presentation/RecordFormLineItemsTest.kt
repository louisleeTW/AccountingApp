package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The line items and the receipt discount of the record form: the item fields and their messages, the calculated
 * amount, adding and deleting, the change of the account, the switch to a transfer, and the save.
 */
class RecordFormLineItemsTest {
    private val f = RecordFormFixture()

    private val twd: Account = f.twd("活存", 10_000)
    private val usd: Account = f.usd("美元", 50_000)

    /** An open add form of an expense of [account] (USD gets the rate 32.15), with no item yet. */
    private fun form(account: Account = twd): RecordFormModel {
        val m = f.expenseForm(account)
        if (account.currency.isForeign) m.setRate("32.15")
        return m
    }

    /** Adds one item and fills the fields that are not null. Returns its key. */
    private fun RecordFormModel.item(
        name: String? = null,
        price: String? = null,
        quantity: String? = null,
        discount: String? = null,
    ): Long {
        assertTrue(addLineItem())
        val key = view().lineItems.last().key
        name?.let { setItemName(key, it) }
        price?.let { setItemUnitPrice(key, it) }
        quantity?.let { setItemQuantity(key, it) }
        discount?.let { setItemDiscount(key, it) }
        return key
    }

    private fun RecordFormModel.items() = view().lineItems

    // 計算範例 (second table, first row)

    @Test
    fun theExampleGivesSubtotalsUsd2400AndUsd800AnAmountOfUsd3000AndATwdValueOfNt965() {
        val m = form(usd)

        m.item("拿鐵", "12.50", "2", "1.00")
        m.item("可頌", "8.00")
        m.setReceiptDiscount("2.00")

        val view = m.view()
        assertEquals(listOf("USD 24.00", "USD 8.00"), view.lineItems.map { it.subtotalText })
        assertEquals("30.00", view.amountFieldText)
        assertEquals("NT$ 965", view.twdValueText)
        assertNull(view.amountError)
        assertTrue(view.canSave)
    }

    @Test
    fun theExampleIsSavedWithItsItemsTheReceiptDiscountAndTheCalculatedAmount() {
        val m = form(usd)
        m.item("拿鐵", "12.50", "2", "1.00")
        m.item("可頌", "8.00")
        m.setReceiptDiscount("2.00")

        val outcome = f.save(m)

        assertIs<SaveOutcome.Saved>(outcome)
        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(3_000L, saved.amount)
        assertEquals(
            listOf(LineItem("拿鐵", 1_250, 2, 100), LineItem("可頌", 800, 1, 0)),
            saved.lineItems,
        )
        assertEquals(200L, saved.receiptDiscount)
        assertEquals(32_150_000L, saved.rate!!.micros)
        assertEquals(965L, f.balances.twdValueOf(saved))
    }

    // Adding an item

    @Test
    fun theFirstItemShowsTheReceiptDiscountWithZeroAndStartsTheAmountAtADashThatTheUserCannotType() {
        val m = form()
        m.setAmount("500")
        assertFalse(m.view().showsReceiptDiscount)
        assertTrue(m.view().amountEnabled)
        assertNull(m.view().amountDisabledTitle)

        assertTrue(m.addLineItem())

        val view = m.view()
        assertTrue(view.showsReceiptDiscount)
        assertEquals("0", view.receiptDiscountText)
        assertEquals("-", view.amountFieldText)
        assertFalse(view.amountEnabled)
        assertEquals("金額由明細項目計算", view.amountDisabledTitle)
        assertNull(view.amountError)
        assertFalse(view.canSave)
    }

    @Test
    fun aNewItemHasQuantity1DiscountZeroNoSubtotalAndNoMessage() {
        val m = form()

        m.item()

        val item = m.items().single()
        assertEquals("", item.name)
        assertEquals("", item.unitPrice)
        assertEquals("1", item.quantity)
        assertEquals("0", item.discount)
        assertEquals("-", item.subtotalText)
        assertEquals(listOf<String?>(null, null, null, null), listOf(item.nameError, item.unitPriceError, item.quantityError, item.discountError))
    }

    @Test
    fun itemsStayInTheOrderOfAddingAndKeepTheirKeysWhenAnotherIsDeleted() {
        val m = form()
        val a = m.item("甲", "10")
        val b = m.item("乙", "20")
        val c = m.item("丙", "30")

        m.removeLineItem(a)

        assertEquals(listOf("乙", "丙"), m.items().map { it.name })
        assertEquals(listOf(b, c), m.items().map { it.key })
        m.item("丁", "40")
        assertEquals(listOf("乙", "丙", "丁"), m.items().map { it.name })
        assertEquals(3, m.items().map { it.key }.toSet().size)
    }

    // 點擊刪除明細項目

    @Test
    fun deletingAnItemWhileOthersRemainRecalculatesTheAmountWithNoDialog() {
        val m = form()
        val a = m.item("甲", "100", "2")
        m.item("乙", "50")
        assertEquals("250", m.view().amountFieldText)

        m.removeLineItem(a)

        assertEquals("50", m.view().amountFieldText)
        assertEquals(listOf("乙"), m.items().map { it.name })
        assertFalse(m.view().amountEnabled)
        assertTrue(m.view().showsReceiptDiscount)
        assertFalse(m.view().discardDialogOpen)
    }

    @Test
    fun deletingTheLastItemHidesAndClearsTheReceiptDiscountAndKeepsTheLastCalculatedAmountToType() {
        val m = form()
        val key = m.item("甲", "100", "2", "20")
        m.setReceiptDiscount("30")
        assertEquals("150", m.view().amountFieldText)

        m.removeLineItem(key)

        val view = m.view()
        assertEquals(emptyList(), view.lineItems)
        assertFalse(view.showsReceiptDiscount)
        assertEquals("0", view.receiptDiscountText)
        assertTrue(view.amountEnabled)
        assertNull(view.amountDisabledTitle)
        assertEquals("150", view.amountFieldText)
        m.setAmount("175")
        assertEquals("175", m.view().amountFieldText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theReceiptDiscountComesBackWithZeroWhenAnItemIsAddedAfterTheLastWasDeleted() {
        val m = form()
        val key = m.item("甲", "100")
        m.setReceiptDiscount("30")
        m.removeLineItem(key)

        m.item()

        assertEquals("0", m.view().receiptDiscountText)
    }

    @Test
    fun deletingTheLastItemOfAFormThatNeverCalculatedKeepsTheAmountThatWasTyped() {
        val m = form()
        m.setAmount("500")
        val key = m.item()

        m.removeLineItem(key)

        assertEquals("500", m.view().amountFieldText)
    }

    @Test
    fun deletingAnItemThatIsNotThereChangesNothing() {
        val m = form()
        m.item("甲", "100")
        val before = m.view().form

        m.removeLineItem(9_999)

        assertEquals(before, m.view().form)
    }

    @Test
    fun theAmountCannotBeTypedWhileItemsExist() {
        val m = form()
        m.item("甲", "100")

        m.setAmount("999")

        assertEquals("100", m.view().amountFieldText)
        assertEquals("100", m.view().form.amountText)
    }

    // 100 items

    @Test
    fun theAddButtonIsOnBelow100ItemsAndOffAt100WithItsTitleAndThe101stCannotBeAdded() {
        val m = form()
        repeat(99) { m.item("品項 $it", "1") }
        assertTrue(m.view().addLineItemEnabled)
        assertNull(m.view().addLineItemDisabledTitle)

        m.item("品項 99", "1")

        assertEquals(100, m.items().size)
        assertFalse(m.view().addLineItemEnabled)
        assertEquals("最多 100 筆明細項目", m.view().addLineItemDisabledTitle)
        assertFalse(m.addLineItem())
        assertEquals(100, m.items().size)
        assertEquals("100", m.view().amountFieldText)
    }

    @Test
    fun deletingAnItemAt100ItemsTurnsTheAddButtonOnAgain() {
        val m = form()
        val first = m.item("品項 0", "1")
        repeat(99) { m.item("品項 ${it + 1}", "1") }
        assertFalse(m.view().addLineItemEnabled)

        m.removeLineItem(first)

        assertTrue(m.view().addLineItemEnabled)
        assertNull(m.view().addLineItemDisabledTitle)
        assertTrue(m.addLineItem())
    }

    // The fields of an item, for a TWD account

    @Test
    fun aMissingNameShowsItsMessageOnceTheFieldWasEditedAndAnySpacesOnlyNameIsMissing() {
        val m = form()
        val key = m.item()
        assertNull(m.items().single().nameError)

        m.setItemName(key, "  ")

        assertEquals("請輸入品項名稱。", m.items().single().nameError)
        m.setItemName(key, " 牛奶 ")
        assertNull(m.items().single().nameError)
    }

    @Test
    fun aNameOf50CharactersPassesAndOf51ShowsTheLimitMessageTheSpacesAroundItNotCounted() {
        val m = form()
        val key = m.item(price = "10")

        m.setItemName(key, " " + "a".repeat(50) + " ")
        assertNull(m.items().single().nameError)
        assertTrue(m.view().canSave)

        m.setItemName(key, "a".repeat(51))
        assertEquals("品項名稱不可超過 50 字。", m.items().single().nameError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theUnitPriceMessagesOfATwdAccount() {
        val m = form()
        val key = m.item("甲")
        assertNull(m.items().single().unitPriceError)

        m.setItemUnitPrice(key, "")
        assertEquals("請輸入單價。", m.items().single().unitPriceError)
        listOf("0", "-5", "1.5", "abc", "1.0", "0.5", ".").forEach {
            m.setItemUnitPrice(key, it)
            assertEquals("單價須為大於 0 的整數。", m.items().single().unitPriceError, "price $it")
        }
        listOf("1", "12,000", " 7 ", "999999999999").forEach {
            m.setItemUnitPrice(key, it)
            assertNull(m.items().single().unitPriceError, "price $it")
        }
    }

    @Test
    fun theQuantityMessageForEveryInvalidQuantityAndNoMessageFor1To999() {
        val m = form()
        val key = m.item("甲", "10")

        listOf("", "0", "1000", "-1", "1.5", "abc", "1.0", "99999999999999999999").forEach {
            m.setItemQuantity(key, it)
            assertEquals("數量須為 1 到 999 的整數。", m.items().single().quantityError, "quantity '$it'")
            assertFalse(m.view().canSave, "quantity '$it'")
        }
        listOf("1", "999", " 5 ", "007").forEach {
            m.setItemQuantity(key, it)
            assertNull(m.items().single().quantityError, "quantity '$it'")
        }
    }

    @Test
    fun theDiscountMessagesOfATwdAccountAndAnEmptyDiscountCountsAsZero() {
        val m = form()
        val key = m.item("甲", "100", "2")

        listOf("-1", "1.5", "abc", "0.5").forEach {
            m.setItemDiscount(key, it)
            assertEquals("折扣須為 0 或大於 0 的整數。", m.items().single().discountError, "discount $it")
        }
        m.setItemDiscount(key, "201")
        assertEquals("折扣不可大於單價乘以數量。", m.items().single().discountError)
        listOf("0", "200", "", "1,00").forEach {
            m.setItemDiscount(key, it)
            assertNull(m.items().single().discountError, "discount '$it'")
        }
        m.setItemDiscount(key, "")
        assertEquals("200", m.view().amountFieldText)
        assertEquals("NT$ 200", m.items().single().subtotalText)
    }

    @Test
    fun aDiscountOfExactlyUnitPriceTimesQuantityPassesWithSubtotalZero() {
        val m = form()
        m.item("甲", "100", "2", "200")
        m.item("乙", "30")

        assertNull(m.items()[0].discountError)
        assertEquals("NT$ 0", m.items()[0].subtotalText)
        assertEquals("30", m.view().amountFieldText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theDiscountIsNotComparedUntilTheUnitPriceAndTheQuantityAreValid() {
        val m = form()
        val key = m.item("甲", discount = "50")

        assertNull(m.items().single().discountError)
        m.setItemUnitPrice(key, "40")
        assertEquals("折扣不可大於單價乘以數量。", m.items().single().discountError)
        m.setItemQuantity(key, "")
        assertNull(m.items().single().discountError)
        m.setItemQuantity(key, "2")
        assertNull(m.items().single().discountError)
        m.setItemQuantity(key, "1")
        assertEquals("折扣不可大於單價乘以數量。", m.items().single().discountError)
    }

    @Test
    fun aDiscountThatIsTooLargeAfterTheQuantityDropsShowsTheMessageAndTheSubtotalIsADash() {
        val m = form()
        val key = m.item("甲", "100", "2", "150")
        assertEquals("NT$ 50", m.items().single().subtotalText)

        m.setItemQuantity(key, "1")

        assertEquals("折扣不可大於單價乘以數量。", m.items().single().discountError)
        assertEquals("-", m.items().single().subtotalText)
        assertEquals("-", m.view().amountFieldText)
    }

    @Test
    fun theReceiptDiscountMessagesOfATwdAccountAndAnEmptyOneCountsAsZero() {
        val m = form()
        m.item("甲", "100")

        listOf("-1", "1.5", "abc").forEach {
            m.setReceiptDiscount(it)
            assertEquals("整單折扣須為 0 或大於 0 的整數。", m.view().receiptDiscountError, "receipt discount $it")
            assertFalse(m.view().canSave)
            assertEquals("-", m.view().amountFieldText)
        }
        listOf("0", "30", "", "99").forEach {
            m.setReceiptDiscount(it)
            assertNull(m.view().receiptDiscountError, "receipt discount '$it'")
        }
        m.setReceiptDiscount("")
        assertEquals("100", m.view().amountFieldText)
    }

    @Test
    fun anItemFieldThatIsNotValidKeepsTheSaveButtonOffAndTheAmountADashWithoutAnAmountMessage() {
        val m = form()
        m.item("甲", "100")
        m.item("乙", "")

        assertEquals("-", m.view().amountFieldText)
        assertNull(m.view().amountError)
        assertFalse(m.view().canSave)
        assertEquals("NT$ 100", m.items()[0].subtotalText)
        assertEquals("-", m.items()[1].subtotalText)
    }

    // The fields of an item, for a USD account

    @Test
    fun theUnitPriceMessagesOfAUsdAccount() {
        val m = form(usd)
        val key = m.item("甲")

        m.setItemUnitPrice(key, "")
        assertEquals("請輸入單價。", m.items().single().unitPriceError)
        listOf("0", "0.00", "-1", "12.345", "abc", "-0.01").forEach {
            m.setItemUnitPrice(key, it)
            assertEquals("單價須為大於 0 的數字，最多 2 位小數。", m.items().single().unitPriceError, "price $it")
        }
        listOf("0.01", "12.5", "12.50", "1,234.56", "7").forEach {
            m.setItemUnitPrice(key, it)
            assertNull(m.items().single().unitPriceError, "price $it")
        }
    }

    @Test
    fun theDiscountMessagesOfAUsdAccount() {
        val m = form(usd)
        val key = m.item("甲", "10.00", "2")

        listOf("-0.01", "1.234", "abc").forEach {
            m.setItemDiscount(key, it)
            assertEquals("折扣須為 0 或大於 0 的數字，最多 2 位小數。", m.items().single().discountError, "discount $it")
        }
        m.setItemDiscount(key, "20.01")
        assertEquals("折扣不可大於單價乘以數量。", m.items().single().discountError)
        listOf("0", "0.00", "20.00", "1.5").forEach {
            m.setItemDiscount(key, it)
            assertNull(m.items().single().discountError, "discount $it")
        }
    }

    @Test
    fun theReceiptDiscountMessagesOfAUsdAccount() {
        val m = form(usd)
        m.item("甲", "10.00")

        listOf("-0.01", "2.001", "abc").forEach {
            m.setReceiptDiscount(it)
            assertEquals("整單折扣須為 0 或大於 0 的數字，最多 2 位小數。", m.view().receiptDiscountError, "receipt discount $it")
        }
        listOf("0", "2", "2.50", "9.99").forEach {
            m.setReceiptDiscount(it)
            assertNull(m.view().receiptDiscountError, "receipt discount $it")
        }
    }

    @Test
    fun aJpyAccountTakesWholeNumbersForEveryItemAmount() {
        val jpy = f.jpy("日圓")
        val m = form(jpy)
        m.setRate("0.215")
        val key = m.item("甲", "1.5", discount = "0.5")

        assertEquals("單價須為大於 0 的整數。", m.items().single().unitPriceError)
        assertEquals("折扣須為 0 或大於 0 的整數。", m.items().single().discountError)
        m.setReceiptDiscount("0.5")
        assertEquals("整單折扣須為 0 或大於 0 的整數。", m.view().receiptDiscountError)
        m.setItemUnitPrice(key, "300")
        m.setItemDiscount(key, "0")
        m.setReceiptDiscount("0")
        assertEquals("JPY 300", m.items().single().subtotalText)
        assertEquals("300", m.view().amountFieldText)
    }

    // The messages of the amount

    @Test
    fun anAmountBelowTheSmallestUnitShowsItsMessageForTwdAndUsd() {
        val twdForm = form()
        twdForm.item("甲", "100")
        twdForm.setReceiptDiscount("100")
        assertEquals("0", twdForm.view().amountFieldText)
        assertEquals("金額須至少為 1，請調整明細項目或整單折扣。", twdForm.view().amountError)
        assertFalse(twdForm.view().canSave)
        twdForm.setReceiptDiscount("250")
        assertEquals("-150", twdForm.view().amountFieldText)
        assertEquals("金額須至少為 1，請調整明細項目或整單折扣。", twdForm.view().amountError)
        twdForm.setReceiptDiscount("99")
        assertNull(twdForm.view().amountError)
        assertTrue(twdForm.view().canSave)

        val usdForm = form(usd)
        usdForm.item("甲", "5.00")
        usdForm.setReceiptDiscount("5.00")
        assertEquals("0.00", usdForm.view().amountFieldText)
        assertEquals("金額須至少為 0.01，請調整明細項目或整單折扣。", usdForm.view().amountError)
        assertFalse(usdForm.view().canSave)
        usdForm.setReceiptDiscount("4.99")
        assertNull(usdForm.view().amountError)
        assertEquals("0.01", usdForm.view().amountFieldText)
        assertTrue(usdForm.view().canSave)
    }

    @Test
    fun anAmountAboveTheUpperLimitShowsTheLimitMessageAndAnAmountEqualToItPassesForTwd() {
        val m = form()
        val key = m.item("甲", "999999999")
        assertNull(m.view().amountError)
        assertEquals("999999999", m.view().amountFieldText)
        assertTrue(m.view().canSave)

        m.setItemUnitPrice(key, "1000000000")

        assertEquals("1000000000", m.view().amountFieldText)
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        assertFalse(m.view().canSave)
        m.setReceiptDiscount("1")
        assertNull(m.view().amountError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun anAmountAboveTheUpperLimitShowsTheLimitMessageAndAnAmountEqualToItPassesForUsd() {
        val m = form(usd)
        val key = m.item("甲", "9999999.99", "100")
        assertEquals("999999999.00", m.view().amountFieldText)
        assertNull(m.view().amountError)

        m.setItemDiscount(key, "0")
        m.setItemUnitPrice(key, "10000000.00")
        assertEquals("金額不可超過 999,999,999.99。", m.view().amountError)
        m.setItemQuantity(key, "1")
        m.setItemUnitPrice(key, "999999999.99")
        assertEquals("999999999.99", m.view().amountFieldText)
        assertNull(m.view().amountError)
        assertTrue(m.view().canSave)
        m.setItemUnitPrice(key, "1000000000.00")
        assertEquals("金額不可超過 999,999,999.99。", m.view().amountError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theSumOfSeveralItemsIsComparedWithTheLimitNotEachItem() {
        val m = form()
        m.item("甲", "600000000")
        m.item("乙", "400000000")

        assertEquals("1000000000", m.view().amountFieldText)
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
    }

    @Test
    fun aCalculationThatDoesNotFitIn64BitsShowsTheLimitMessageWithADashAndSaveStaysOff() {
        val m = form()
        m.item("甲", "9000000000000000000", "999")

        assertEquals("-", m.view().amountFieldText)
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        assertFalse(m.view().canSave)
        assertEquals("-", m.items().single().subtotalText)
        assertEquals("-", m.view().twdValueText)
    }

    @Test
    fun aProductThatWrapsAroundToASmallPositiveNumberShowsTheLimitMessageNotASmallAmount() {
        val m = form()

        m.item("甲", "6148914691236517206", "3")

        assertEquals("-", m.view().amountFieldText)
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        assertEquals("-", m.items().single().subtotalText)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aSumThatWrapsAroundToASmallPositiveNumberShowsTheLimitMessageNotASmallAmount() {
        val m = form()

        repeat(3) { m.item("品項 $it", "6148914691236517206") }

        assertEquals("-", m.view().amountFieldText)
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        assertFalse(m.view().canSave)
        assertEquals(listOf("NT$ 6,148,914,691,236,517,206"), m.items().take(1).map { it.subtotalText })
    }

    @Test
    fun aUnitPriceThatDoesNotFitIn64BitsShowsTheFormatMessage() {
        val m = form()
        m.item("甲", "99999999999999999999")

        assertEquals("單價須為大於 0 的整數。", m.items().single().unitPriceError)
        assertFalse(m.view().canSave)
    }

    // 變更帳戶

    @Test
    fun aChangeOfTheAccountDoesNotConvertTheEnteredNumbersAndShowsTheDecimalMessageOfTheNewCurrency() {
        val m = form(usd)
        m.item("拿鐵", "12.50", "2", "1.00")
        m.setReceiptDiscount("2.00")
        assertEquals("22.00", m.view().amountFieldText)

        m.selectAccount(twd.id)

        val view = m.view()
        assertEquals("12.50", view.lineItems.single().unitPrice)
        assertEquals("1.00", view.lineItems.single().discount)
        assertEquals("2.00", view.receiptDiscountText)
        assertEquals("單價須為大於 0 的整數。", view.lineItems.single().unitPriceError)
        assertEquals("折扣須為 0 或大於 0 的整數。", view.lineItems.single().discountError)
        assertEquals("整單折扣須為 0 或大於 0 的整數。", view.receiptDiscountError)
        assertEquals("-", view.amountFieldText)
        assertFalse(view.canSave)
    }

    @Test
    fun aChangeBackToAnAccountThatTakesTheDecimalsCalculatesTheAmountAgain() {
        val m = form(usd)
        m.item("拿鐵", "12.50", "2", "1.00")
        m.selectAccount(twd.id)
        assertEquals("-", m.view().amountFieldText)

        m.selectAccount(usd.id)
        m.setRate("32.15")

        assertNull(m.view().lineItems.single().unitPriceError)
        assertEquals("24.00", m.view().amountFieldText)
    }

    @Test
    fun aChangeFromTwdToUsdKeepsWholeNumbersAsTheyAreAndCalculatesInCents() {
        val m = form()
        m.item("甲", "100", "2", "20")
        m.setReceiptDiscount("30")
        assertEquals("150", m.view().amountFieldText)

        m.selectAccount(usd.id)

        assertEquals("100", m.items().single().unitPrice)
        assertEquals("150.00", m.view().amountFieldText)
        assertEquals("USD 180.00", m.items().single().subtotalText)
    }

    @Test
    fun beforeAnAccountIsChosenTheDecimalPlacesAreNotCheckedAndTheAmountIsADashWithNoMessage() {
        val m = f.opened()
        m.selectCategory(f.food.id)

        m.item("甲", "12.50", discount = "1.234")
        m.setReceiptDiscount("0.001")

        val view = m.view()
        assertNull(view.lineItems.single().unitPriceError)
        assertNull(view.lineItems.single().discountError)
        assertNull(view.receiptDiscountError)
        assertEquals("-", view.amountFieldText)
        assertNull(view.amountError)
        assertEquals("-", view.lineItems.single().subtotalText)
        assertFalse(view.canSave)
    }

    @Test
    fun beforeAnAccountIsChosenAnUnitPriceThatIsNotAPositiveNumberShowsItsMessage() {
        val m = f.opened()
        val key = m.item("甲")

        listOf("0", "-1", "abc").forEach {
            m.setItemUnitPrice(key, it)
            assertEquals("單價須為大於 0 的整數。", m.items().single().unitPriceError, "price $it")
        }
        m.setItemUnitPrice(key, "12.5")
        assertNull(m.items().single().unitPriceError)
        m.setItemDiscount(key, "-1")
        assertEquals("折扣須為 0 或大於 0 的整數。", m.items().single().discountError)
    }

    // The messages of empty fields

    @Test
    fun theMessageOfAnEmptyFieldShowsOnlyAfterThatFieldWasEditedButAMessageOfATypedValueAlwaysShows() {
        val m = form()
        val key = m.item()
        assertEquals(listOf<String?>(null, null, null, null), m.items().single().let { listOf(it.nameError, it.unitPriceError, it.quantityError, it.discountError) })

        m.setItemQuantity(key, "")
        assertEquals("數量須為 1 到 999 的整數。", m.items().single().quantityError)
        assertNull(m.items().single().nameError)
        assertNull(m.items().single().unitPriceError)
        m.setItemUnitPrice(key, "")
        assertEquals("請輸入單價。", m.items().single().unitPriceError)
        m.setItemName(key, "")
        assertEquals("請輸入品項名稱。", m.items().single().nameError)
    }

    @Test
    fun theMessageOfOneItemDoesNotShowOnAnotherItem() {
        val m = form()
        val a = m.item()
        val b = m.item()

        m.setItemName(a, "")

        assertEquals("請輸入品項名稱。", m.items()[0].nameError)
        assertNull(m.items()[1].nameError)
        m.removeLineItem(a)
        assertNull(m.items().single().nameError)
        assertEquals(b, m.items().single().key)
    }

    @Test
    fun aNewItemThatTakesTheKeyOfADeletedTouchedItemShowsNoMessageOfAnEmptyField() {
        val m = form()
        val key = m.item()
        m.setItemName(key, "")
        assertEquals("請輸入品項名稱。", m.items().single().nameError)

        m.removeLineItem(key)
        val newKey = m.item()

        assertEquals(key, newKey)
        assertNull(m.items().single().nameError)
    }

    @Test
    fun aNewItemAfterTheSwitchToATransferAndBackShowsNoMessageOfAnEmptyField() {
        val m = form()
        val key = m.item()
        m.setItemName(key, "")
        m.setType(TransactionType.TRANSFER)
        m.confirmSwitchToTransfer()
        m.setType(TransactionType.EXPENSE)

        val newKey = m.item()

        assertEquals(key, newKey)
        assertNull(m.items().single().nameError)
    }

    @Test
    fun aChangeOfAnItemThatIsNotThereTouchesNothingSoALaterItemShowsNoMessageOfAnEmptyField() {
        val m = form()
        m.item()
        m.setItemName(2, "")

        val newKey = m.item()

        assertEquals(2L, newKey)
        assertNull(m.items().last().nameError)
    }

    @Test
    fun deletingAnItemThatIsNotThereKeepsTheBannerAboveTheForm() {
        val m = form(usd)
        m.item("甲", "10.00")
        f.fetchAnswer = { RateFetchResult.NoNetwork }
        f.fetch(m)
        val banner = assertNotNull(m.view().banner)

        m.removeLineItem(9_999)

        assertEquals(banner, m.view().banner)
    }

    // 切換類型

    @Test
    fun switchingBetweenExpenseAndIncomeKeepsTheItemsAndTheReceiptDiscount() {
        val m = form()
        m.item("甲", "100", "2")
        m.setReceiptDiscount("30")

        m.setType(TransactionType.INCOME)

        val view = m.view()
        assertEquals(TransactionType.INCOME, view.form.type)
        assertNull(view.transferDialog)
        assertEquals(listOf("甲"), view.lineItems.map { it.name })
        assertEquals("30", view.receiptDiscountText)
        assertTrue(view.showsLineItems)
        assertFalse(view.amountEnabled)
        m.selectAccount(twd.id)
        assertEquals("170", m.view().amountFieldText)
        m.setType(TransactionType.EXPENSE)
        assertEquals(listOf("甲"), m.items().map { it.name })
    }

    @Test
    fun switchingToATransferWithItemsOpensTheDialogAndTheTypeStays() {
        val m = form()
        m.item("甲", "100")

        m.setType(TransactionType.TRANSFER)

        val view = m.view()
        assertEquals(TransactionType.EXPENSE, view.form.type)
        val dialog = assertNotNull(view.transferDialog)
        assertEquals("切換為轉帳", dialog.title)
        assertEquals("切換為轉帳後，已填的商店與明細項目將清除，無法復原。是否確認切換？", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertEquals(listOf("甲"), view.lineItems.map { it.name })
    }

    @Test
    fun cancelInTheTransferDialogClosesItAndKeepsTheTypeAndEveryField() {
        val m = form()
        m.item("甲", "100", "2")
        m.setReceiptDiscount("30")
        m.setNote("早餐")
        val before = m.view().form
        m.setType(TransactionType.TRANSFER)

        m.cancelSwitchToTransfer()

        val view = m.view()
        assertNull(view.transferDialog)
        assertEquals(before, view.form)
        assertEquals("170", view.amountFieldText)
        assertFalse(view.amountEnabled)
    }

    @Test
    fun confirmInTheTransferDialogSwitchesTheTypeClearsTheItemsAndKeepsTheLastAmountAndTheOtherRules() {
        val m = form()
        val note = "早餐"
        m.item("甲", "100", "2")
        m.setReceiptDiscount("30")
        m.setNote(note)
        m.setType(TransactionType.TRANSFER)

        m.confirmSwitchToTransfer()

        val view = m.view()
        assertNull(view.transferDialog)
        assertEquals(TransactionType.TRANSFER, view.form.type)
        assertEquals(emptyList(), view.lineItems)
        assertEquals(emptyList(), view.form.items)
        assertFalse(view.showsLineItems)
        assertFalse(view.showsReceiptDiscount)
        assertEquals("0", view.receiptDiscountText)
        assertTrue(view.amountEnabled)
        assertEquals("170", view.amountFieldText)
        assertEquals(note, view.form.note)
        assertNull(view.form.accountId)
        assertNull(view.form.categoryId)
        assertFalse(m.addLineItem())
        m.setType(TransactionType.EXPENSE)
        assertEquals(emptyList(), m.view().form.items)
        assertEquals(emptyList(), m.items())
        assertFalse(m.view().showsReceiptDiscount)
        assertEquals("170", m.view().amountFieldText)
        assertTrue(m.view().amountEnabled)
    }

    @Test
    fun switchingToATransferWithNoItemsSwitchesAtOnceWithNoDialog() {
        val m = form()
        m.setAmount("500")

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
        assertEquals("500", m.view().amountFieldText)
    }

    @Test
    fun aFormWhoseItemsWereAllDeletedSwitchesToATransferWithNoDialog() {
        val m = form()
        val key = m.item("甲", "100")
        m.removeLineItem(key)

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
        assertEquals("100", m.view().amountFieldText)
    }

    @Test
    fun whileTheTransferDialogIsOpenTheFormTakesNoInputAndTheDiscardDialogAndSaveDoNotOpen() {
        val m = form()
        m.item("甲", "100")
        m.setType(TransactionType.TRANSFER)

        assertFalse(m.addLineItem())
        m.setItemName(m.items().single().key, "乙")
        m.setNote("x")
        assertEquals(FormCancelResult.Ignored, m.tapCancel())
        assertNull(m.beginSave())

        assertEquals("甲", m.items().single().name)
        assertEquals("", m.view().form.note)
        assertFalse(m.view().discardDialogOpen)
    }

    @Test
    fun confirmOrCancelWithNoDialogOpenChangesNothing() {
        val m = form()
        m.item("甲", "100")
        val before = m.view().form

        m.confirmSwitchToTransfer()
        m.cancelSwitchToTransfer()

        assertEquals(before, m.view().form)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
    }

    @Test
    fun aTransferShowsNoItemFieldsAndTakesNoItem() {
        val m = f.transferForm(twd, f.twd("現金"))

        assertFalse(m.view().showsLineItems)
        assertFalse(m.addLineItem())
        assertEquals(emptyList(), m.items())
    }

    @Test
    fun theReceiptDiscountOfAFormWithNoItemIsIgnored() {
        val m = form()
        val before = m.view().form

        m.setReceiptDiscount("30")

        assertEquals(before, m.view().form)
        assertEquals("0", m.view().receiptDiscountText)
        assertFalse(m.view().showsReceiptDiscount)
    }

    @Test
    fun switchingAnIncomeWithItemsToATransferOpensTheDialogAndTheTypeStays() {
        val m = form()
        m.setType(TransactionType.INCOME)
        m.selectAccount(twd.id)
        m.item("甲", "100")

        m.setType(TransactionType.TRANSFER)

        assertNotNull(m.view().transferDialog)
        assertEquals(TransactionType.INCOME, m.view().form.type)
    }

    @Test
    fun theTypeCannotSwitchToATransferWhileTheFormSaves() {
        val m = form()
        m.item("甲", "100")
        assertNotNull(m.beginSave())

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
        assertEquals(listOf("甲"), m.items().map { it.name })
    }

    @Test
    fun theTypeCannotSwitchToATransferWhileTheDiscardDialogIsOpen() {
        val m = form()
        m.item("甲", "100")
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
    }

    @Test
    fun confirmingTheSwitchToATransferClearsTheFetchMessageAboveTheForm() {
        val m = form(usd)
        m.item("甲", "10.00")
        f.fetchAnswer = { RateFetchResult.NoNetwork }
        f.fetch(m)
        assertNotNull(m.view().banner)
        m.setType(TransactionType.TRANSFER)

        m.confirmSwitchToTransfer()

        assertNull(m.view().banner)
    }

    @Test
    fun confirmingTheSwitchToATransferClearsTheSaveMessageAboveTheForm() {
        val m = form()
        m.item("甲", "100")
        assertNotNull(m.beginSave())
        m.finishSave(SaveOutcome.Stay("儲存失敗，請重新操作。"))
        assertEquals(RecordBanner("儲存失敗，請重新操作。", null), m.view().banner)
        m.setType(TransactionType.TRANSFER)

        m.confirmSwitchToTransfer()

        assertNull(m.view().banner)
    }

    // Edit

    @Test
    fun anEditOfARecordWithItemsShowsItsItemsTheReceiptDiscountAndTheCalculatedAmount() {
        val saved = f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 3_000, usd.id, categoryId = f.food.id, rate = f.rate("32.15"),
                lineItems = listOf(LineItem("拿鐵", 1_250, 2, 100), LineItem("可頌", 800, 1, 0)), receiptDiscount = 200,
            ),
        )

        val view = f.opened(saved.id).view()

        assertEquals(listOf("拿鐵", "可頌"), view.lineItems.map { it.name })
        assertEquals(listOf("12.50", "8.00"), view.lineItems.map { it.unitPrice })
        assertEquals(listOf("2", "1"), view.lineItems.map { it.quantity })
        assertEquals(listOf("1.00", "0.00"), view.lineItems.map { it.discount })
        assertEquals(listOf("USD 24.00", "USD 8.00"), view.lineItems.map { it.subtotalText })
        assertEquals("2.00", view.receiptDiscountText)
        assertTrue(view.showsReceiptDiscount)
        assertEquals("30.00", view.amountFieldText)
        assertFalse(view.amountEnabled)
        assertEquals("NT$ 965", view.twdValueText)
        assertTrue(view.canSave)
        assertEquals(FormCancelResult.Leave, f.opened(saved.id).tapCancel())
    }

    @Test
    fun anEditThatChangesAnItemSavesTheNewItemsAndAmountAndUpdatesTheSaveTime() {
        val saved = f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 150, twd.id, categoryId = f.food.id,
                lineItems = listOf(LineItem("甲", 100, 2, 20)), receiptDiscount = 30,
            ),
        )
        val m = f.opened(saved.id)
        val key = m.items().single().key

        m.setItemQuantity(key, "3")
        m.setReceiptDiscount("0")
        assertEquals("280", m.view().amountFieldText)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val edited = f.transactionRepo.get(saved.id)!!
        assertEquals(280L, edited.amount)
        assertEquals(listOf(LineItem("甲", 100, 3, 20)), edited.lineItems)
        assertEquals(0L, edited.receiptDiscount)
        assertTrue(edited.savedAt > saved.savedAt)
    }

    @Test
    fun anEditThatDeletesEveryItemSavesTheLastCalculatedAmountWithNoItemsAndNoReceiptDiscount() {
        val saved = f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 150, twd.id, categoryId = f.food.id,
                lineItems = listOf(LineItem("甲", 100, 2, 20)), receiptDiscount = 30,
            ),
        )
        val m = f.opened(saved.id)

        m.removeLineItem(m.items().single().key)
        assertEquals("150", m.view().amountFieldText)
        assertTrue(m.view().amountEnabled)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val edited = f.transactionRepo.get(saved.id)!!
        assertEquals(150L, edited.amount)
        assertEquals(emptyList(), edited.lineItems)
        assertEquals(0L, edited.receiptDiscount)
    }

    @Test
    fun anEditOfARecordWithoutItemsCanAddItemsAndSavesTheCalculatedAmount() {
        val saved = f.transactions.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, twd.id, categoryId = f.food.id))
        val m = f.opened(saved.id)

        m.item("甲", "40")
        m.item("乙", "70")
        assertIs<SaveOutcome.Saved>(f.save(m))

        val edited = f.transactionRepo.get(saved.id)!!
        assertEquals(110L, edited.amount)
        assertEquals(listOf("甲", "乙"), edited.lineItems.map { it.name })
    }

    @Test
    fun anEditOfAUsdRecordWithNoItemsStartsTheReceiptDiscountAtZeroWhenTheFirstItemIsAdded() {
        val saved = f.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, f.today, 1_000, usd.id, categoryId = f.food.id, rate = f.rate("32.15")),
        )
        val m = f.opened(saved.id)

        m.item("甲", "10.00")

        assertEquals("0", m.view().receiptDiscountText)
    }

    @Test
    fun theTypeOfAnEditStaysAndAnEditOfAnExpenseWithItemsNeverOpensTheTransferDialog() {
        val saved = f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, f.today, 100, twd.id, categoryId = f.food.id,
                lineItems = listOf(LineItem("甲", 100, 1, 0)),
            ),
        )
        val m = f.opened(saved.id)

        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().transferDialog)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
    }

    // Save

    @Test
    fun aSavedRecordTrimsTheNamesKeepsTheOrderAndStoresTheReceiptDiscount() {
        val m = form()
        m.item("  丙 ", "30")
        m.item("甲", "100", "2", "20")
        m.setReceiptDiscount("5")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(listOf("丙", "甲"), saved.lineItems.map { it.name })
        assertEquals(30L + 180L - 5L, saved.amount)
        assertEquals(5L, saved.receiptDiscount)
    }

    @Test
    fun aFormWithAnItemFieldThatIsNotValidCannotBeSaved() {
        val m = form()
        m.item("甲", "")

        assertFalse(m.view().canSave)
        assertNull(m.beginSave())
        assertEquals(emptyList(), f.transactionRepo.getAll())
    }

    @Test
    fun aFormWithoutItemsSavesTheTypedAmountAsBefore() {
        val m = form()
        m.setAmount("120")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(120L, saved.amount)
        assertEquals(emptyList(), saved.lineItems)
        assertEquals(0L, saved.receiptDiscount)
    }

    @Test
    fun theTwdValueOfAForeignRecordFollowsTheCalculatedAmountAndShowsADashWhileTheItemsAreNotValid() {
        val m = form(usd)
        val key = m.item("甲")
        assertEquals("-", m.view().twdValueText)

        m.setItemUnitPrice(key, "10.00")
        assertEquals("NT$ 322", m.view().twdValueText)
        m.setItemQuantity(key, "3")
        assertEquals("NT$ 965", m.view().twdValueText)
        m.setItemQuantity(key, "0")
        assertEquals("-", m.view().twdValueText)
    }

    // Changes and locks

    @Test
    fun addingAnItemMakesTheFormChangedAndDeletingItAgainMakesItUnchanged() {
        val m = f.opened()
        val key = m.item()
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        m.cancelDiscard()

        m.removeLineItem(key)

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun theItemsTakeNoInputWhileTheFormSaves() {
        val m = form()
        m.item("甲", "100")
        assertNotNull(m.beginSave())

        assertFalse(m.addLineItem())
        m.setItemName(m.items().single().key, "乙")
        m.removeLineItem(m.items().single().key)
        m.setReceiptDiscount("5")

        assertEquals(listOf("甲"), m.items().map { it.name })
        assertEquals("0", m.view().receiptDiscountText)
    }

    // The texts

    @Test
    fun everyLabelPlaceholderAndTitleOfTheItemFieldsIsTheTextOfTheSpecification() {
        val m = form()
        m.item()

        val view = m.view()
        assertEquals("新增明細項目", view.addLineItemLabel)
        assertEquals("整單折扣", view.receiptDiscountLabel)
        assertEquals("請輸入整單折扣", view.receiptDiscountPlaceholder)
        assertEquals("品項名稱 *", LineItemTexts.NAME_LABEL)
        assertEquals("請輸入品項名稱", LineItemTexts.NAME_PLACEHOLDER)
        assertEquals("單價 *", LineItemTexts.UNIT_PRICE_LABEL)
        assertEquals("請輸入單價", LineItemTexts.UNIT_PRICE_PLACEHOLDER)
        assertEquals("數量 *", LineItemTexts.QUANTITY_LABEL)
        assertEquals("請輸入數量", LineItemTexts.QUANTITY_PLACEHOLDER)
        assertEquals("折扣", LineItemTexts.DISCOUNT_LABEL)
        assertEquals("選填折扣", LineItemTexts.DISCOUNT_PLACEHOLDER)
        assertEquals("小計", LineItemTexts.SUBTOTAL_LABEL)
        assertEquals("刪除明細項目", LineItemTexts.DELETE_ITEM_TITLE)
        assertEquals("最多 100 筆明細項目", LineItemTexts.MAX_ITEMS_TITLE)
        assertEquals("金額由明細項目計算", LineItemTexts.AMOUNT_DISABLED_TITLE)
        assertEquals("切換為轉帳", RecordFormModel.TRANSFER_DIALOG_TITLE)
        assertEquals("切換為轉帳後，已填的商店與明細項目將清除，無法復原。是否確認切換？", RecordFormModel.TRANSFER_DIALOG_BODY)
        assertEquals("取消", RecordFormModel.TRANSFER_DIALOG_CANCEL_LABEL)
        assertEquals("確認", RecordFormModel.TRANSFER_DIALOG_CONFIRM_LABEL)
    }

    @Test
    fun theTitleOfAnItemIsTheWordsLineItemFollowedByItsPosition() {
        assertEquals("明細項目 1", LineItemTexts.itemTitle(1))
        assertEquals("明細項目 2", LineItemTexts.itemTitle(2))
        assertEquals("明細項目 100", LineItemTexts.itemTitle(100))
    }

    @Test
    fun theItemCurrencyCodeIsTheCodeOfTheAccountAndNullBeforeOneIsChosen() {
        val usdForm = form(usd)
        usdForm.item("甲", "1")
        assertEquals(Currency.USD.name, usdForm.view().lineItemCurrencyCode)

        val none = f.opened()
        none.item("甲", "1")
        assertNull(none.view().lineItemCurrencyCode)
    }

    // The values of the QA cases: one assertion for each rule of the case set

    @Test
    fun aUsdCalculationThatDoesNotFitIn64BitsShowsTheLimitMessageOfTheDollarWithADashAndSaveStaysOff() {
        val m = form(usd)

        m.item("甲", "900000000000000.00", "999")

        val view = m.view()
        assertEquals("-", view.amountFieldText)
        assertEquals("金額不可超過 999,999,999.99。", view.amountError)
        assertFalse(view.canSave)
        assertEquals("-", m.items().single().subtotalText)
        assertEquals("-", view.twdValueText)
        assertNull(m.beginSave())
    }

    @Test
    fun anItemThatIsNotCompleteOrValidShowsDashesAndKeepsSaveOffUntilEveryFieldIsValid() {
        val m = form(usd)

        val key = m.item("Milk")
        assertEquals(listOf("-", "-", "-", false), listOf(m.items().single().subtotalText, m.view().amountFieldText, m.view().twdValueText, m.view().canSave))

        m.setItemUnitPrice(key, "3.50")
        m.setItemQuantity(key, "2")
        assertEquals("USD 7.00", m.items().single().subtotalText)
        assertEquals("7.00", m.view().amountFieldText)
        assertEquals("NT$ 225", m.view().twdValueText)
        assertTrue(m.view().canSave)

        m.setItemName(key, "")
        assertEquals("USD 7.00", m.items().single().subtotalText)
        assertEquals("-", m.view().amountFieldText)
        assertEquals("-", m.view().twdValueText)
        assertFalse(m.view().canSave)

        m.setItemName(key, "Milk")
        m.setItemQuantity(key, "1000")
        assertEquals("-", m.items().single().subtotalText)
        assertEquals("-", m.view().amountFieldText)
        assertEquals("-", m.view().twdValueText)
        assertFalse(m.view().canSave)

        m.setItemQuantity(key, "2")
        m.item()
        assertEquals("USD 7.00", m.items().first().subtotalText)
        assertEquals("-", m.view().amountFieldText)
        assertEquals("-", m.view().twdValueText)
        assertFalse(m.view().canSave)
    }

    @Test
    fun anItemWhoseNameIsTooLongKeepsItsSubtotalWhileTheAmountAndSaveWait() {
        val m = form()

        m.item("字".repeat(51), "100", "2")

        assertEquals("NT$ 200", m.items().single().subtotalText)
        assertEquals("-", m.view().amountFieldText)
        assertFalse(m.view().canSave)
    }

    @Test
    fun severalItemsWithDiscountsAndAReceiptDiscountGiveTheTwdSubtotalsAndAmountOfTheExample() {
        val m = form()

        m.item("Item A", "85", "2", "10")
        m.item("Item B", "30", "1", "0")
        m.setReceiptDiscount("20")

        assertEquals(listOf("NT$ 160", "NT$ 30"), m.items().map { it.subtotalText })
        assertEquals("170", m.view().amountFieldText)
        assertNull(m.view().amountError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun severalUsdItemsWithDecimalsGiveExactSubtotalsAmountAndTwdValueWithNoFloatingPointError() {
        val m = form(usd)

        m.item("Item A", "0.10", "3", "0.05")
        m.item("Item B", "19.99", "7", "0.00")
        m.item("Item C", "0.01", "999", "0.99")
        m.setReceiptDiscount("0.18")

        val view = m.view()
        assertEquals(listOf("USD 0.25", "USD 139.93", "USD 9.00"), view.lineItems.map { it.subtotalText })
        assertEquals("149.00", view.amountFieldText)
        assertEquals("NT$ 4,790", view.twdValueText)
        assertNull(view.amountError)
        assertTrue(view.canSave)
        assertIs<SaveOutcome.Saved>(f.save(m))
        assertEquals(14_900L, f.transactionRepo.getAllWithItems().single().amount)
    }

    @Test
    fun anEditOfTheItemsOfAUsdRecordSavesTheNewAmountTheNewTwdValueAndMovesTheBalanceByTheNewAmount() {
        val m = form(usd)
        m.item("拿鐵", "12.50", "2", "1.00")
        m.item("可頌", "8.00")
        m.setReceiptDiscount("2.00")
        assertIs<SaveOutcome.Saved>(f.save(m))
        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(3_000L, saved.amount)
        assertEquals(965L, f.balances.twdValueOf(saved))
        assertEquals(47_000L, f.balances.balanceOf(usd.id))
        assertEquals(10_000L, f.balances.balanceOf(twd.id))

        val edit = f.opened(saved.id)
        edit.setItemQuantity(edit.items().first().key, "3")
        assertEquals("42.50", edit.view().amountFieldText)
        assertEquals("NT$ 1,366", edit.view().twdValueText)
        assertIs<SaveOutcome.Saved>(f.save(edit))

        val edited = f.transactionRepo.getAllWithItems().single()
        assertEquals(4_250L, edited.amount)
        assertEquals(listOf(LineItem("拿鐵", 1_250, 3, 100), LineItem("可頌", 800, 1, 0)), edited.lineItems)
        assertEquals(200L, edited.receiptDiscount)
        assertEquals(1_366L, f.balances.twdValueOf(edited))
        assertEquals(45_750L, f.balances.balanceOf(usd.id))
        assertEquals(10_000L, f.balances.balanceOf(twd.id))
    }

    @Test
    fun aRecordOf100ItemsHasTheSubtotal2900EachTheAmount289000AndIsSavedInTheOrderOfAdding() {
        val m = form()
        val names = List(100) { "Item ${(it + 1).toString().padStart(3, '0')}" }
        names.forEach { m.item(it, "1000", "3", "100") }
        m.setReceiptDiscount("1000")

        assertEquals(List(100) { "NT$ 2,900" }, m.items().map { it.subtotalText })
        assertEquals("289000", m.view().amountFieldText)
        assertNull(m.view().amountError)
        assertTrue(m.view().canSave)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(289_000L, saved.amount)
        assertEquals(names, saved.lineItems.map { it.name })
        assertEquals(List(100) { 2_900L }, saved.lineItems.map { it.subtotal })
        assertEquals(1_000L, saved.receiptDiscount)
    }

    /** Two items, `  Milk  ` 85 x 2 less 10 and `Egg` 60 x 1, and a receipt discount of 20, entered into the form: the amount is 160 + 60 - 20 = 200. */
    private fun RecordFormModel.enterMilkAndEggWithReceiptDiscount20() {
        item("  Milk  ", "85", "2", "10")
        item("Egg", "60", "1", "0")
        setReceiptDiscount("20")
    }

    @Test
    fun aSavedExpenseHoldsTheTwoItemsWithTheTrimmedFirstNameTheReceiptDiscount20AndTheAmount200() {
        val m = form()

        m.enterMilkAndEggWithReceiptDiscount20()
        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(TransactionType.EXPENSE, saved.type)
        assertEquals(listOf(LineItem("Milk", 85, 2, 10), LineItem("Egg", 60, 1, 0)), saved.lineItems)
        assertEquals(20L, saved.receiptDiscount)
        assertEquals(200L, saved.amount)
    }

    @Test
    fun aSavedIncomeHoldsTheTwoItemsWithTheTrimmedFirstNameTheReceiptDiscount20AndTheAmount200() {
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(twd.id)
        m.selectCategory(f.salary.id)

        m.enterMilkAndEggWithReceiptDiscount20()
        assertEquals("200", m.view().amountFieldText)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val saved = f.transactionRepo.getAllWithItems().single()
        assertEquals(TransactionType.INCOME, saved.type)
        assertEquals(listOf(LineItem("Milk", 85, 2, 10), LineItem("Egg", 60, 1, 0)), saved.lineItems)
        assertEquals(20L, saved.receiptDiscount)
        assertEquals(200L, saved.amount)
    }
}
