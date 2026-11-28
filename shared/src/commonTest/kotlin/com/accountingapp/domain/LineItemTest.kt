package com.accountingapp.domain

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The line items and the receipt discount of an expense or income record: the amounts, the rules of the service, and what is stored. */
class LineItemTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val day = CalendarDate(2026, 11, 21)
    private val twd: Account = accounts.create("活存", AccountType.CURRENT, 10_000)
    private val usd: Account = accounts.create(
        "美元", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"),
    )
    private val rate = ExchangeRate.parse("32.15")

    private fun item(name: String = "麵包", price: Long = 100, quantity: Int = 1, discount: Long = 0) =
        LineItem(name, price, quantity, discount)

    private fun twdExpense(items: List<LineItem>, receiptDiscount: Long = 0, amount: Long? = null) = TransactionDraft(
        TransactionType.EXPENSE, day, amount ?: requireNotNull(LineItems.amountOf(items, receiptDiscount)), twd.id,
        categoryId = food.id, lineItems = items, receiptDiscount = receiptDiscount,
    )

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    // 計算範例 (second table, first row)

    @Test
    fun theExampleGivesSubtotals2400And800AndAnAmountOfUsd3000() {
        val items = listOf(item("拿鐵", price = 1_250, quantity = 2, discount = 100), item("可頌", price = 800, quantity = 1))

        assertEquals(listOf<Long?>(2_400, 800), items.map { it.subtotal })
        assertEquals(3_000L, LineItems.amountOf(items, receiptDiscount = 200))
    }

    @Test
    fun theExampleRecordIsSavedWithItsItemsAndHasATwdValueOfNt965() {
        val items = listOf(item("拿鐵", price = 1_250, quantity = 2, discount = 100), item("可頌", price = 800, quantity = 1))

        val saved = transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day, 3_000, usd.id, categoryId = food.id, rate = rate,
                lineItems = items, receiptDiscount = 200,
            ),
        )

        assertEquals(3_000L, saved.amount)
        assertEquals(items, saved.lineItems)
        assertEquals(200L, saved.receiptDiscount)
        assertEquals(965L, balances.twdValueOf(saved))
        assertEquals(50_000L - 3_000L, balances.balanceOf(usd.id))
    }

    // The amounts

    @Test
    fun aSubtotalIsUnitPriceTimesQuantityMinusTheDiscount() {
        assertEquals(1_497L, item(price = 500, quantity = 3, discount = 3).subtotal)
        assertEquals(0L, item(price = 500, quantity = 3, discount = 1_500).subtotal)
        assertEquals(999_000L, item(price = 1_000, quantity = 999).subtotal)
    }

    @Test
    fun aSubtotalWhoseProductDoesNotFitIn64BitsIsNull() {
        assertNull(item(price = Long.MAX_VALUE, quantity = 2).subtotal)
        assertNull(item(price = Long.MAX_VALUE / 2 + 1, quantity = 2).subtotal)
        assertEquals(Long.MAX_VALUE - 1, item(price = Long.MAX_VALUE / 2, quantity = 2).subtotal)
    }

    @Test
    fun theAmountIsTheSumOfTheSubtotalsMinusTheReceiptDiscount() {
        val items = listOf(item(price = 100, quantity = 2, discount = 20), item(price = 50))

        assertEquals(230L, LineItems.amountOf(items, 0))
        assertEquals(200L, LineItems.amountOf(items, 30))
        assertEquals(-20L, LineItems.amountOf(items, 250))
    }

    @Test
    fun theAmountIsNullWhenAProductOrTheSumDoesNotFitIn64Bits() {
        val big = item(price = Long.MAX_VALUE / 2, quantity = 1)

        assertNull(LineItems.amountOf(listOf(item(price = Long.MAX_VALUE, quantity = 2)), 0))
        assertNull(LineItems.amountOf(listOf(big, big, big), 0))
        assertEquals(Long.MAX_VALUE - 1, LineItems.amountOf(listOf(big, big), 0))
    }

    @Test
    fun aSumOfExactlyTheLargestNumberFitsAndOneMoreIsNull() {
        assertEquals(Long.MAX_VALUE, LineItems.amountOf(listOf(item(price = Long.MAX_VALUE - 1), item(price = 1)), 0))
        assertNull(LineItems.amountOf(listOf(item(price = Long.MAX_VALUE), item(price = 1)), 0))
    }

    @Test
    fun aSubtotalBelowZeroIsAddedToTheSumAndIsNotTakenForAnOverflow() {
        // A discount above the product is refused by the service, but the type holds it; the sum must still be exact.
        val items = listOf(item(price = 100, discount = 150), item(price = 100))

        assertEquals(50L, LineItems.amountOf(items, 0))
    }

    @Test
    fun aSumOfExactlyTheSmallestNumberFitsAndOneLessIsNull() {
        // Each of these items has the subtotal -Long.MAX_VALUE; two of them wrap to 2 in 64 bits.
        val low = item(price = 0, discount = Long.MAX_VALUE)

        assertEquals(Long.MIN_VALUE, LineItems.amountOf(listOf(low, item(price = 0, discount = 1)), 0))
        assertNull(LineItems.amountOf(listOf(low, item(price = 0, discount = 2)), 0))
        assertNull(LineItems.amountOf(listOf(low, low), 0))
    }

    @Test
    fun aReceiptDiscountThatTakesTheAmountOutOf64BitsGivesNullAndTheExactEdgesFit() {
        val low = item(price = 0, discount = Long.MAX_VALUE)

        assertEquals(Long.MAX_VALUE, LineItems.amountOf(listOf(item(price = Long.MAX_VALUE - 1)), receiptDiscount = -1))
        assertNull(LineItems.amountOf(listOf(item(price = Long.MAX_VALUE - 1)), receiptDiscount = -2))
        assertNull(LineItems.amountOf(listOf(item(price = 1)), receiptDiscount = Long.MIN_VALUE))
        assertEquals(Long.MIN_VALUE, LineItems.amountOf(listOf(low), receiptDiscount = 1))
        assertNull(LineItems.amountOf(listOf(low), receiptDiscount = 2))
        // -Long.MAX_VALUE - Long.MAX_VALUE wraps to 2 in 64 bits, which is inside the range of an amount.
        assertNull(LineItems.amountOf(listOf(low), receiptDiscount = Long.MAX_VALUE))
    }

    @Test
    fun aSubtotalWhoseResultDoesNotFitBecauseOfANegativeDiscountIsNullAndTheExactEdgeFits() {
        assertEquals(Long.MAX_VALUE, item(price = 100, discount = -(Long.MAX_VALUE - 100)).subtotal)
        assertNull(item(price = 100, discount = -(Long.MAX_VALUE - 99)).subtotal)
        assertNull(item(price = 100, discount = Long.MIN_VALUE).subtotal)
    }

    @Test
    fun aPositiveUnitPriceAndAPositiveDiscountGiveTheExactDifference() {
        assertEquals(60L, item(price = 100, discount = 40).subtotal)
        assertEquals(0L, item(price = Long.MAX_VALUE, discount = Long.MAX_VALUE).subtotal)
        assertEquals(Long.MAX_VALUE - 1, item(price = Long.MAX_VALUE, discount = 1).subtotal)
    }

    @Test
    fun aPositiveUnitPriceAndANegativeDiscountAreNullOnlyWhenTheSumIsAboveTheLargestNumber() {
        assertEquals(150L, item(price = 100, discount = -50).subtotal)
        assertEquals(Long.MAX_VALUE, item(price = 100, discount = -(Long.MAX_VALUE - 100)).subtotal)
        assertNull(item(price = 100, discount = -(Long.MAX_VALUE - 99)).subtotal)
        assertNull(item(price = Long.MAX_VALUE, discount = -1).subtotal)
    }

    @Test
    fun aNegativeUnitPriceAndAPositiveDiscountAreNullOnlyWhenTheResultIsBelowTheSmallestNumber() {
        assertEquals(-140L, item(price = -100, discount = 40).subtotal)
        // -100 - (Long.MAX_VALUE - 99) is exactly Long.MIN_VALUE; one more wraps to Long.MAX_VALUE.
        assertEquals(Long.MIN_VALUE, item(price = -100, discount = Long.MAX_VALUE - 99).subtotal)
        assertNull(item(price = -100, discount = Long.MAX_VALUE - 98).subtotal)
        assertNull(item(price = -9_000_000_000_000_000_000, discount = 9_000_000_000_000_000_000).subtotal)
        assertNull(item(price = Long.MIN_VALUE, discount = 1).subtotal)
    }

    @Test
    fun aNegativeUnitPriceAndANegativeDiscountGiveTheExactDifference() {
        assertEquals(-50L, item(price = -100, discount = -50).subtotal)
        assertEquals(0L, item(price = Long.MIN_VALUE, discount = Long.MIN_VALUE).subtotal)
        assertEquals(Long.MIN_VALUE + 1, item(price = Long.MIN_VALUE, discount = -1).subtotal)
    }

    @Test
    fun aUnitPriceOrADiscountOfZeroGivesTheOtherOneWithItsSignOrNullWhenItsNegationDoesNotFit() {
        assertEquals(0L, item(price = 0, discount = 0).subtotal)
        assertEquals(100L, item(price = 100, discount = 0).subtotal)
        assertEquals(-100L, item(price = -100, discount = 0).subtotal)
        assertEquals(-Long.MAX_VALUE, item(price = 0, discount = Long.MAX_VALUE).subtotal)
        assertEquals(Long.MAX_VALUE, item(price = 0, discount = -Long.MAX_VALUE).subtotal)
        assertNull(item(price = 0, discount = Long.MIN_VALUE).subtotal)
    }

    @Test
    fun aNegativeUnitPriceTimesAQuantityIsNullWhenTheProductIsBelowTheSmallestNumberAndExactAtTheEdge() {
        // 2 x -4_611_686_018_427_387_904 is exactly Long.MIN_VALUE; one less wraps to Long.MAX_VALUE.
        assertEquals(Long.MIN_VALUE, LineItems.productOf(Long.MIN_VALUE / 2, 2))
        assertNull(LineItems.productOf(Long.MIN_VALUE / 2 - 1, 2))
        assertEquals(-9_223_372_036_854_775_806L, LineItems.productOf(Long.MIN_VALUE / 3, 3))
        assertNull(LineItems.productOf(Long.MIN_VALUE / 3 - 1, 3))
        assertNull(item(price = -5_000_000_000_000_000_000, quantity = 2).subtotal)
        assertEquals(-999_000L, item(price = -1_000, quantity = 999).subtotal)
    }

    @Test
    fun aQuantityOfZeroGivesAProductAndASubtotalOfZeroAndNoCrash() {
        assertEquals(0L, LineItems.productOf(100, 0))
        assertEquals(0L, item(price = 100, quantity = 0).subtotal)
        assertEquals(0L, LineItems.productOf(0, 5))
    }

    // Stored values and the rules of the service

    @Test
    fun aRecordWithItemsReadsBackWithTheItemsInTheOrderOfAddingAndTheReceiptDiscount() {
        val items = listOf(item("丙"), item("甲", price = 30), item("乙", price = 20, quantity = 5, discount = 10))

        val saved = twdExpense(items, receiptDiscount = 15).let(transactions::add)

        assertEquals(listOf("丙", "甲", "乙"), transactions.get(saved.id)!!.lineItems.map { it.name })
        assertEquals(15L, transactions.get(saved.id)!!.receiptDiscount)
        assertEquals(100L + 30L + 90L - 15L, saved.amount)
    }

    @Test
    fun aRecordWithoutItemsHasNoItemsAndNoReceiptDiscount() {
        val saved = transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 120, twd.id, categoryId = food.id))

        assertEquals(emptyList(), saved.lineItems)
        assertEquals(0L, saved.receiptDiscount)
    }

    @Test
    fun anIncomeCanHaveItemsToo() {
        val items = listOf(item("稿費", price = 3_000, quantity = 2))
        val draft = TransactionDraft(
            TransactionType.INCOME, day, 6_000, twd.id, categoryId = salary.id, lineItems = items,
        )

        assertEquals(items, transactions.add(draft).lineItems)
    }

    @Test
    fun theSpacesAroundTheNameOfAnItemAreRemovedOnSave() {
        val saved = transactions.add(twdExpense(listOf(item("  牛奶 \t"))))

        assertEquals(listOf("牛奶"), saved.lineItems.map { it.name })
        assertEquals(listOf("牛奶"), transactions.get(saved.id)!!.lineItems.map { it.name })
    }

    @Test
    fun aNameThatIsOnlySpacesIsRefusedAsEmpty() {
        assertEquals(DomainError.LineItemNameRequired, errorOf { transactions.add(twdExpense(listOf(item("   ")))) })
        assertEquals(DomainError.LineItemNameRequired, errorOf { transactions.add(twdExpense(listOf(item("")))) })
    }

    @Test
    fun aNameOf50CharactersPassesAndOf51IsRefusedAfterTheSpacesAreRemoved() {
        val fifty = "a".repeat(50)

        assertEquals(fifty, transactions.add(twdExpense(listOf(item(" $fifty ")))).lineItems.single().name)
        assertEquals(DomainError.LineItemNameTooLong, errorOf { transactions.add(twdExpense(listOf(item(fifty + "a")))) })
    }

    @Test
    fun aUnitPriceBelowOneSmallestUnitIsRefused() {
        assertEquals(DomainError.LineItemPriceOutOfRange, errorOf { transactions.add(twdExpense(listOf(item(price = 0)), amount = 1)) })
        assertEquals(DomainError.LineItemPriceOutOfRange, errorOf { transactions.add(twdExpense(listOf(item(price = -5)), amount = 1)) })
        assertEquals(1L, transactions.add(twdExpense(listOf(item(price = 1)))).amount)
    }

    @Test
    fun aQuantityFrom1To999PassesAndAnyOtherIsRefused() {
        assertEquals(999L, transactions.add(twdExpense(listOf(item(price = 1, quantity = 999)))).amount)
        assertEquals(1L, transactions.add(twdExpense(listOf(item(price = 1, quantity = 1)))).amount)
        assertEquals(
            DomainError.LineItemQuantityOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(quantity = 0)), amount = 1)) },
        )
        assertEquals(
            DomainError.LineItemQuantityOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(quantity = 1_000)), amount = 1)) },
        )
        assertEquals(
            DomainError.LineItemQuantityOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(quantity = -1)), amount = 1)) },
        )
    }

    @Test
    fun aDiscountOfZeroUpToUnitPriceTimesQuantityPassesAndAnyOtherIsRefused() {
        assertEquals(1L, transactions.add(twdExpense(listOf(item(price = 50, quantity = 2, discount = 99)))).amount)
        assertEquals(0L, LineItems.amountOf(listOf(item(price = 50, quantity = 2, discount = 100)), 0))
        assertEquals(
            DomainError.LineItemDiscountOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(price = 50, quantity = 2, discount = 101)), amount = 1)) },
        )
        assertEquals(
            DomainError.LineItemDiscountOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(price = 50, quantity = 2, discount = -1)), amount = 1)) },
        )
    }

    @Test
    fun aDiscountOfExactlyTheProductMakesTheSubtotalZeroAndTheOtherItemsCarryTheAmount() {
        val items = listOf(item("A", price = 50, quantity = 2, discount = 100), item("B", price = 70))

        val saved = transactions.add(twdExpense(items))

        assertEquals(70L, saved.amount)
    }

    @Test
    fun theReceiptDiscountCannotBeNegative() {
        assertEquals(
            DomainError.ReceiptDiscountOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item()), receiptDiscount = -1, amount = 101)) },
        )
    }

    @Test
    fun theAmountMustBeAtLeastOneSmallestUnitSoAReceiptDiscountThatTakesItToZeroIsRefused() {
        assertEquals(1L, transactions.add(twdExpense(listOf(item(price = 100)), receiptDiscount = 99)).amount)
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(twdExpense(listOf(item(price = 100)), receiptDiscount = 100, amount = 0)) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(twdExpense(listOf(item(price = 100)), receiptDiscount = 101, amount = -1)) })
    }

    @Test
    fun aUsdAmountOfOneCentPassesAndZeroIsRefused() {
        fun usdDraft(receiptDiscount: Long, amount: Long) = TransactionDraft(
            TransactionType.EXPENSE, day, amount, usd.id, categoryId = food.id, rate = rate,
            lineItems = listOf(item(price = 500)), receiptDiscount = receiptDiscount,
        )

        assertEquals(1L, transactions.add(usdDraft(receiptDiscount = 499, amount = 1)).amount)
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(usdDraft(receiptDiscount = 500, amount = 0)) })
    }

    @Test
    fun anAmountEqualToTheUpperLimitPassesAndOneUnitMoreIsRefused() {
        val limit = AmountLimits.maxInput(Currency.TWD)

        assertEquals(limit, transactions.add(twdExpense(listOf(item(price = limit)))).amount)
        assertEquals(
            limit - 1,
            transactions.add(twdExpense(listOf(item(price = limit)), receiptDiscount = 1)).amount,
        )
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { transactions.add(twdExpense(listOf(item(price = limit + 1)))) },
        )
    }

    @Test
    fun aUsdAmountEqualToTheUpperLimitPassesAndOneCentMoreIsRefused() {
        val limit = AmountLimits.maxInput(Currency.USD)

        fun usdDraft(price: Long) = TransactionDraft(
            TransactionType.EXPENSE, day, price, usd.id, categoryId = food.id, rate = rate,
            lineItems = listOf(item(price = price)),
        )

        assertEquals(limit, transactions.add(usdDraft(limit)).amount)
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(usdDraft(limit + 1)) })
    }

    @Test
    fun theUnitPriceHasNoLimitOfItsOwnAsLongAsTheAmountFits() {
        val price = AmountLimits.maxInput(Currency.TWD) + 5_000_000

        val saved = transactions.add(
            twdExpense(listOf(item(price = price, discount = 5_000_000)), amount = price - 5_000_000),
        )

        assertEquals(price, saved.lineItems.single().unitPrice)
    }

    @Test
    fun aProductThatDoesNotFitIn64BitsIsRefusedAsAnAmountOutOfRange() {
        val draft = twdExpense(listOf(item(price = Long.MAX_VALUE, quantity = 2)), amount = 1)

        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(draft) })
    }

    // The unit price x 3 is 2^64 + 2: a product that wrapped around would be 2, inside the range of an amount.
    private val wrapsToTwo = 6_148_914_691_236_517_206L

    @Test
    fun aProductThatWrapsAroundToASmallPositiveNumberIsStillRefused() {
        val wrapping = item(price = wrapsToTwo, quantity = 3)

        assertNull(wrapping.subtotal)
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(twdExpense(listOf(wrapping), amount = 2)) })
    }

    @Test
    fun aSumThatWrapsAroundToASmallPositiveNumberIsStillRefused() {
        val third = item(price = wrapsToTwo, quantity = 1)

        assertNull(LineItems.amountOf(listOf(third, third, third), 0))
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(twdExpense(listOf(third, third, third), amount = 2)) })
    }

    @Test
    fun anAmountThatIsNotTheCalculatedOneIsRefused() {
        assertEquals(
            DomainError.LineItemsAmountMismatch,
            errorOf { transactions.add(twdExpense(listOf(item(price = 100)), receiptDiscount = 10, amount = 100)) },
        )
        assertEquals(
            DomainError.LineItemsAmountMismatch,
            errorOf { transactions.add(twdExpense(listOf(item(price = 100)), amount = 99)) },
        )
    }

    @Test
    fun aReceiptDiscountWithoutItemsIsRefused() {
        val draft = TransactionDraft(TransactionType.EXPENSE, day, 100, twd.id, categoryId = food.id, receiptDiscount = 5)

        assertEquals(DomainError.ReceiptDiscountWithoutItems, errorOf { transactions.add(draft) })
    }

    @Test
    fun aTransferHasNoItemsAndNoReceiptDiscount() {
        val other = accounts.create("現金", AccountType.CASH, 0)
        val transfer = TransactionDraft(TransactionType.TRANSFER, day, 100, twd.id, toAccountId = other.id)

        assertEquals(100L, transactions.add(transfer).amount)
        assertEquals(DomainError.LineItemsNotAllowed, errorOf { transactions.add(transfer.copy(lineItems = listOf(item()))) })
        assertEquals(DomainError.LineItemsNotAllowed, errorOf { transactions.add(transfer.copy(receiptDiscount = 1)) })
    }

    @Test
    fun aRecordHasAtMost100Items() {
        val hundred = List(100) { item(name = "品項 $it", price = 1) }

        assertEquals(100, transactions.add(twdExpense(hundred)).lineItems.size)
        assertEquals(
            DomainError.TooManyLineItems,
            errorOf { transactions.add(twdExpense(hundred + item(price = 1), amount = 101)) },
        )
    }

    @Test
    fun aRefusedRecordIsNotSaved() {
        errorOf { transactions.add(twdExpense(listOf(item(name = " ")))) }

        assertEquals(emptyList(), transactionRepo.getAll())
    }

    // Edit and delete

    @Test
    fun anEditReplacesTheItemsAndTheReceiptDiscountAndTheAmountFollows() {
        val saved = transactions.add(twdExpense(listOf(item("甲", 100), item("乙", 50)), receiptDiscount = 10))

        val edited = transactions.edit(saved.id, twdExpense(listOf(item("丙", 30, quantity = 4)), receiptDiscount = 20))

        assertEquals(listOf("丙"), transactions.get(saved.id)!!.lineItems.map { it.name })
        assertEquals(100L, edited.amount)
        assertEquals(20L, transactions.get(saved.id)!!.receiptDiscount)
        assertEquals(10_000L - 100L, balances.balanceOf(twd.id))
    }

    @Test
    fun anEditThatRemovesAllItemsKeepsTheAmountAsATypedAmountAndClearsTheReceiptDiscount() {
        val saved = transactions.add(twdExpense(listOf(item("甲", 100)), receiptDiscount = 10))

        val edited = transactions.edit(
            saved.id, TransactionDraft(TransactionType.EXPENSE, day, 90, twd.id, categoryId = food.id),
        )

        assertEquals(emptyList(), edited.lineItems)
        assertEquals(0L, edited.receiptDiscount)
        assertEquals(90L, edited.amount)
    }

    @Test
    fun anEditOfARecordWithoutItemsCanAddItems() {
        val saved = transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, twd.id, categoryId = food.id))

        val edited = transactions.edit(saved.id, twdExpense(listOf(item("甲", 40), item("乙", 70))))

        assertEquals(110L, edited.amount)
        assertEquals(2, transactions.get(saved.id)!!.lineItems.size)
    }

    @Test
    fun anEditIsRefusedForTheSameReasonsAsAnAdd() {
        val saved = transactions.add(twdExpense(listOf(item("甲", 100))))

        assertEquals(
            DomainError.LineItemNameRequired,
            errorOf { transactions.edit(saved.id, twdExpense(listOf(item(" ")))) },
        )
        assertEquals(listOf("甲"), transactions.get(saved.id)!!.lineItems.map { it.name })
    }

    @Test
    fun deletingARecordWithItemsRemovesTheRecord() {
        val saved = transactions.add(twdExpense(listOf(item("甲", 100))))

        transactions.delete(saved.id)

        assertNull(transactions.get(saved.id))
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun theItemsOfARecordThatARecurringRuleMadeAreEmpty() {
        val drafts = listOf(TransactionDraft(TransactionType.EXPENSE, day, 60, twd.id, categoryId = food.id))

        val prepared = transactions.prepareRecurring(drafts).single()

        assertEquals(emptyList(), prepared.lineItems)
        assertEquals(0L, prepared.receiptDiscount)
    }
}
