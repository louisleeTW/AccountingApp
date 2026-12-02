package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The stage-4 month list (月度檢視.md 用途, 跨功能, 後續階段; 月度檢視-月份清單.md 篩選, 分類月度合計 with 計算範例二, 紀錄清單, 情境):
 * card expenses, refunds, transfer fees, cash rewards, and adjustments in the category totals; the payment rows and the new row
 * texts; the tap rules; and the state of the switch 清單 / 圖表. The records of 計算範例二 are added by the real services.
 */
class MonthlyStage4Test {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val storeRepo = InMemoryStoreRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val cardRepo = InMemoryCardRepository()
    private val paymentRepo = InMemoryCardPaymentRepository()
    private val pointsRepo = InMemoryPointsRecordRepository()
    private val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    private val categories = CategoryService(categoryRepo).also { it.ensureFixedCategories() }
    private val cards = CardService(cardRepo, accountRepo)
    private val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, stores = storeRepo, cards = cardRepo, payments = paymentRepo, pointsRecords = pointsRepo,
    )
    private val payments = CardPaymentService(paymentRepo, cardRepo, accountRepo, records = transactionRepo)
    private val points = PointsService(pointsRepo, accountRepo)
    private val service = MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo, cards = cardRepo, payments = paymentRepo)
    private val monthly = MonthlyViewModel(service)

    private val october = YearMonth(2026, 10)
    private val november = YearMonth(2026, 11)

    private val checking: Account = accounts.create("活存甲", AccountType.CURRENT, 10_000)
    private val cash: Account = accounts.create("現金乙", AccountType.CASH, 2_000)
    private val usd: Account = accounts.create("美元丙", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = rate("31.00"))
    private val usd2: Account = accounts.create("美元己", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate("31.00"))
    private val pointsAccount: Account = accounts.create("點數戊", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
    private val dinner: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    private val shopping: Category = categories.add(CategoryType.EXPENSE, "購物")
    private val traffic: Category = categories.add(CategoryType.EXPENSE, "交通")
    private val salary: Category = categories.add(CategoryType.INCOME, "薪資")
    private val other: Category = categories.add(CategoryType.INCOME, "其他")
    private val feeCategory: Category = fixed(CategoryType.EXPENSE, "手續費")
    private val rewardCategory: Category = fixed(CategoryType.INCOME, "信用卡回饋")
    private val adjustmentExpense: Category = fixed(CategoryType.EXPENSE, "對帳調整")
    private val adjustmentIncome: Category = fixed(CategoryType.INCOME, "對帳調整")
    private val card: Card = cards.create(
        CardDraft("信用卡丁", checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = checking.id),
    )

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun fixed(type: CategoryType, name: String): Category = categoryRepo.getAll().first { it.fixed && it.type == type && it.name == name }

    private fun date(month: YearMonth, day: Int) = CalendarDate(month.year, month.month, day)

    private fun transfer(
        month: YearMonth,
        day: Int,
        amount: Long,
        from: Account,
        to: Account,
        fee: Long = 0,
        rateText: String? = null,
    ): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.TRANSFER, date(month, day), amount, from.id, toAccountId = to.id, fee = fee, rate = rateText?.let(::rate),
        ),
    )

    private fun accountRecord(type: TransactionType, month: YearMonth, day: Int, amount: Long, account: Account, category: Category, rateText: String? = null) =
        transactions.add(
            TransactionDraft(type, date(month, day), amount, account.id, categoryId = category.id, rate = rateText?.let(::rate)),
        )

    private fun cardExpense(
        month: YearMonth,
        day: Int,
        amount: Long,
        category: Category,
        currency: Currency = Currency.TWD,
        rateText: String? = null,
        twdAmount: Long? = null,
        on: Card = card,
    ) = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, date(month, day), amount, checking.id, categoryId = category.id, cardId = on.id,
            consumptionCurrency = currency, rate = rateText?.let(::rate), twdAmount = twdAmount,
        ),
    )

    private fun refund(month: YearMonth, day: Int, amount: Long, category: Category) = transactions.add(
        TransactionDraft(TransactionType.INCOME, date(month, day), amount, checking.id, categoryId = category.id, cardId = card.id),
    )

    private fun pay(month: YearMonth, day: Int, amount: Long, note: String = "", on: Card = card, from: Account = checking) =
        payments.add(on.id, CardPaymentDraft(amount, date(month, day), from.id, note))

    /** The records of 計算範例二 that a test taps or looks up by id; the records C, E (the cash rewards) and K (points) are posted by the services. */
    private class ExampleTwo(
        val a: Transaction,
        val b: Transaction,
        val d: Transaction,
        val f: Transaction,
        val g: Transaction,
        val h: Transaction,
        val i: CardPayment,
        val j: Transaction,
    )

    /** The records A to L of 計算範例二, in an order that is not the order of the dates. */
    private fun addExampleTwo(): ExampleTwo {
        val a = accountRecord(TransactionType.INCOME, october, 25, 50_000, checking, salary) // A
        val b = cardExpense(october, 5, 800, dinner) // B, with its reward C of 8
        val d = cardExpense(october, 10, 10_000, shopping, Currency.JPY, "0.2155", twdAmount = 2_155) // D, with its reward E of 22
        val f = refund(october, 12, 300, other) // F
        val g = accountRecord(TransactionType.EXPENSE, october, 12, 2_000, usd, traffic, "31.50") // G
        val h = transfer(october, 20, 3_000, checking, cash, fee = 15) // H
        val i = pay(october, 20, 2_000) // I
        val j = accountRecord(TransactionType.EXPENSE, october, 31, 40, cash, adjustmentExpense) // J
        points.add(pointsAccount.id, PointsRecordType.INCREASE, 500, date(october, 15)) // K
        accountRecord(TransactionType.EXPENSE, november, 3, 1_000, usd, traffic, "32.00") // L
        return ExampleTwo(a, b, d, f, g, h, i, j)
    }

    /** The service over the same data, but with a category repository that lacks the fixed category 手續費. */
    private fun serviceWithoutTheCategoryFee(): MonthlyService {
        val withoutFee = InMemoryCategoryRepository()
        categoryRepo.getAll().filter { it.id != feeCategory.id }.forEach(withoutFee::save)
        return MonthlyService(transactionRepo, withoutFee, accountRepo, storeRepo, cards = cardRepo, payments = paymentRepo)
    }

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun MonthlyState.expenseRows() = expense.map { it.label to it.amountText }

    private fun MonthlyState.incomeRows() = income.map { it.label to it.amountText }

    private fun MonthlyState.row(id: String): RecordItem = records.single { it.id == id }

    /** The end of the newest started load of [view]: the normal end that a screen reports. */
    private fun MonthlyViewSwitch.settle(view: MonthlyView, month: YearMonth) = settle(view, month, ticketOf(view))

    /** The ticket of the newest load of [view], as the screen reads it from the state when it starts that load. */
    private fun MonthlyViewSwitch.ticketOf(view: MonthlyView): Int = state.loads.getValue(view)

    private class CountingCategories(private val inner: CategoryRepository) : CategoryRepository by inner {
        var reads = 0

        override fun getAll(): List<Category> {
            reads++
            return inner.getAll()
        }
    }

    private class CountingCards(private val inner: CardRepository) : CardRepository by inner {
        var reads = 0

        override fun getAll(): List<Card> {
            reads++
            return inner.getAll()
        }
    }

    // ---- 分類月度合計: 計算範例二 ----

    @Test
    fun calculationExampleTwoGivesTheExpenseRowsAndTheTotal3640() {
        addExampleTwo()

        val state = monthly.load(october)

        assertEquals(
            listOf("購物" to "2,155", "餐飲" to "800", "交通" to "630", "對帳調整" to "40", "手續費" to "15", "合計" to "3,640"),
            state.expenseRows(),
        )
    }

    @Test
    fun calculationExampleTwoGivesTheIncomeRowsAndTheTotal50330() {
        addExampleTwo()

        val state = monthly.load(october)

        assertEquals(
            listOf("薪資" to "50,000", "其他" to "300", "信用卡回饋" to "30", "合計" to "50,330"),
            state.incomeRows(),
        )
    }

    @Test
    fun theRecordOfNovemberDoesNotCountInTheTotalsOfOctober() {
        addExampleTwo()

        val octoberState = monthly.load(october)
        val novemberState = monthly.load(november)

        assertEquals("630", octoberState.expense.single { it.label == "交通" }.amountText)
        assertEquals(listOf("交通" to "320", "合計" to "320"), novemberState.expenseRows())
    }

    @Test
    fun theServiceTotalsOfTheMonthAgreeWithTheMonthData() {
        addExampleTwo()

        val expense = service.categoryTotals(october, CategoryType.EXPENSE)
        val income = service.categoryTotals(october, CategoryType.INCOME)

        assertEquals(listOf("購物" to 2_155L, "餐飲" to 800L, "交通" to 630L, "對帳調整" to 40L, "手續費" to 15L), expense.rows.map { it.category.name to it.amount })
        assertEquals(3_640L, expense.total)
        assertEquals(listOf("薪資" to 50_000L, "其他" to 300L, "信用卡回饋" to 30L), income.rows.map { it.category.name to it.amount })
        assertEquals(50_330L, income.total)
        assertEquals(service.monthData(october).expense, expense)
        assertEquals(service.monthData(october).income, income)
    }

    // ---- 計算規則: card expenses and refunds ----

    @Test
    fun aCardExpenseCountsByItsCreditedAmountOnTheDateOfThePurchase() {
        cardExpense(october, 31, 10_000, shopping, Currency.JPY, "0.2155", twdAmount = 2_155)
        cardExpense(november, 1, 500, shopping)

        assertEquals(listOf("購物" to "2,155", "合計" to "2,155"), monthly.load(october).expenseRows())
        assertEquals(listOf("購物" to "500", "合計" to "500"), monthly.load(november).expenseRows())
    }

    @Test
    fun aForeignCardExpenseCountsByTheCreditedAmountAndNotByAnotherRate() {
        val saved = cardExpense(october, 10, 10_000, shopping, Currency.JPY, "0.2155", twdAmount = 2_155)
        // The credited amount is the value of the record, whatever the stored rate gives: 10,000 x 0.2155 would be 2,155.
        transactionRepo.save(saved.copy(twdAmount = 2_000))

        assertEquals(2_000L, service.categoryTotals(october, CategoryType.EXPENSE).total)
    }

    @Test
    fun aCardExpenseOnAForeignAccountCountsByItsCreditedAmountNotByTheRateOfTheAccount() {
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date(october, 10), 800, usd.id, categoryId = dinner.id, cardId = card.id,
                consumptionCurrency = Currency.TWD,
            ),
        )

        assertEquals(listOf("餐飲" to "800", "合計" to "800"), monthly.load(october).expenseRows())
    }

    @Test
    fun aRefundIsAnIncomeOfItsCategoryOnItsDate() {
        refund(october, 12, 300, other)
        refund(november, 1, 90, other)

        assertEquals(listOf("其他" to "300", "合計" to "300"), monthly.load(october).incomeRows())
        assertTrue(monthly.load(october).expense.isEmpty())
        assertEquals(listOf("其他" to "90", "合計" to "90"), monthly.load(november).incomeRows())
    }

    @Test
    fun aPaymentCountsInNoCategoryTotal() {
        cardExpense(october, 5, 800, dinner)
        val before = monthly.load(october)

        pay(october, 20, 500)

        val after = monthly.load(october)
        assertEquals(before.expense, after.expense)
        assertEquals(before.income, after.income)
        assertEquals(listOf("餐飲" to "800", "合計" to "800"), after.expenseRows())
    }

    // ---- 計算規則: transfer fee ----

    @Test
    fun aTransferFeeInTwdIsAnExpenseOfTheCategoryFeeOnTheTransferDate() {
        transfer(october, 31, 3_000, checking, cash, fee = 15)
        transfer(november, 1, 1_000, checking, cash, fee = 7)

        assertEquals(listOf("手續費" to "15", "合計" to "15"), monthly.load(october).expenseRows())
        assertEquals(listOf("手續費" to "7", "合計" to "7"), monthly.load(november).expenseRows())
        assertTrue(monthly.load(october).income.isEmpty())
    }

    @Test
    fun aTransferFeeInAForeignCurrencyCountsByItsTwdValueRoundedHalfUp() {
        transfer(october, 12, 5_000, usd, usd2, fee = 150, rateText = "31.00")

        // 1.50 x 31.00 = 46.5, which rounds half up to 47.
        assertEquals(listOf("手續費" to "47", "合計" to "47"), monthly.load(october).expenseRows())
    }

    @Test
    fun aTransferWithoutAFeeHasNoRowInTheCategoryTotalsAndTheAmountOfATransferNeverCounts() {
        transfer(october, 20, 3_000, checking, cash)

        val state = monthly.load(october)

        assertTrue(state.expense.isEmpty())
        assertTrue(state.income.isEmpty())
    }

    @Test
    fun theFeeAddsToTheExpenseRowsOfTheCategoryFeeAndSortsByAmountThenName() {
        accountRecord(TransactionType.EXPENSE, october, 3, 15, cash, dinner)
        accountRecord(TransactionType.EXPENSE, october, 4, 15, cash, traffic)
        transfer(october, 20, 3_000, checking, cash, fee = 15)
        accountRecord(TransactionType.EXPENSE, october, 5, 20, cash, shopping)

        // Three categories have 15: the name ascending decides (交通, 手續費, 餐飲 in code point order), not the order of adding.
        assertEquals(
            listOf("購物" to "20", "交通" to "15", "手續費" to "15", "餐飲" to "15", "合計" to "65"),
            monthly.load(october).expenseRows(),
        )
    }

    @Test
    fun aMissingFixedCategoryFeeFailsTheReadInsteadOfDroppingTheFee() {
        transfer(october, 20, 3_000, checking, cash, fee = 15)
        val withoutFee = serviceWithoutTheCategoryFee()

        assertEquals(DomainError.FixedCategoryMissing, errorOf { withoutFee.monthData(october) })
        assertEquals(DomainError.FixedCategoryMissing, errorOf { withoutFee.categoryTotals(october, CategoryType.EXPENSE) })
    }

    @Test
    fun aMonthWithoutAFeeNeedsNoFixedCategoryFee() {
        accountRecord(TransactionType.EXPENSE, october, 3, 15, cash, traffic)

        assertEquals(listOf("交通" to "15", "合計" to "15"), MonthlyViewModel(serviceWithoutTheCategoryFee()).load(october).expenseRows())
    }

    // ---- 計算規則: rewards and adjustments ----

    @Test
    fun aCashRewardIsAnIncomeOfTheCategoryCardRewardInTheMonthOfThePurchase() {
        cardExpense(october, 31, 800, dinner)
        cardExpense(november, 1, 1_000, dinner)

        assertEquals(listOf("信用卡回饋" to "8", "合計" to "8"), monthly.load(october).incomeRows())
        assertEquals(listOf("信用卡回饋" to "10", "合計" to "10"), monthly.load(november).incomeRows())
    }

    @Test
    fun aPointsRewardCountsNowhereAndHasNoRow() {
        val pointsCard = cards.create(CardDraft("點數卡", checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = pointsAccount.id))
        cardExpense(october, 5, 1_200, dinner, on = pointsCard)

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "1,200", "合計" to "1,200"), state.expenseRows())
        assertTrue(state.income.isEmpty())
        assertEquals(listOf("支出"), state.records.map { it.typeLabel })
        assertEquals(1, pointsRepo.getAll().size)
    }

    @Test
    fun anAdjustmentCountsByItsTypeInTheCategoryAdjustment() {
        accountRecord(TransactionType.EXPENSE, october, 31, 40, cash, adjustmentExpense)
        accountRecord(TransactionType.INCOME, october, 30, 70, cash, adjustmentIncome)

        val state = monthly.load(october)

        assertEquals(listOf("對帳調整" to "40", "合計" to "40"), state.expenseRows())
        assertEquals(listOf("對帳調整" to "70", "合計" to "70"), state.incomeRows())
    }

    // ---- 紀錄清單: which rows ----

    @Test
    fun theListOfOctoberHoldsThePaymentIAndNotThePointsRecordK() {
        addExampleTwo()

        val records = monthly.load(october).records

        assertEquals(10, records.size)
        assertEquals(1, records.count { it.typeLabel == "繳款" })
        assertEquals(listOf(paymentRepo.getAll().single().id), records.filter { it.rowKind == MonthRowKind.PAYMENT }.map { it.id })
        assertEquals(1, pointsRepo.getAll().size)
        assertTrue(records.none { it.accountText == "點數戊" || it.typeLabel == "點數增加" })
    }

    @Test
    fun theRowsOfOctoberAreInTheOrderOfTheFrame() {
        addExampleTwo()

        val rows = monthly.load(october).records

        assertEquals(
            listOf(
                "對帳調整" to "10/31", "薪資" to "10/25", "活存甲 → 信用卡丁" to "10/20", "活存甲 → 現金乙" to "10/20", "交通" to "10/12",
                "其他" to "10/12", "信用卡回饋" to "10/10", "購物" to "10/10", "信用卡回饋" to "10/05", "餐飲" to "10/05",
            ),
            rows.map { (if (it.type == TransactionType.TRANSFER) it.accountText else it.categoryText) to it.dateText.removePrefix("2026/") },
        )
    }

    @Test
    fun aPaymentAndARecordOfOneDateAreOrderedByTheCreatedOrderAndThePaymentAddedLaterShowsFirst() {
        val first = transfer(october, 20, 3_000, checking, cash)
        val payment = pay(october, 20, 2_000)

        val rows = monthly.load(october).records

        assertEquals(listOf(payment.id, first.id), rows.map { it.id })
    }

    @Test
    fun aPaymentAndARecordOfOneDateAndOneCreatedOrderAndOneSaveTimeShowThePaymentFirst() {
        val record = accountRecord(TransactionType.EXPENSE, october, 20, 10, cash, dinner)
        val payment = pay(october, 20, 2_000)
        transactionRepo.save(record.copy(createdOrder = 7, savedAt = 9))
        paymentRepo.save(payment.copy(createdOrder = 7, savedAt = 9))

        assertEquals(listOf(payment.id, record.id), monthly.load(october).records.map { it.id })
    }

    @Test
    fun aRecordSavedLaterShowsBeforeAPaymentOfOneDateAndOneCreatedOrder() {
        val record = accountRecord(TransactionType.EXPENSE, october, 20, 10, cash, dinner)
        val payment = pay(october, 20, 2_000)
        transactionRepo.save(record.copy(createdOrder = 7, savedAt = 9))
        paymentRepo.save(payment.copy(createdOrder = 7, savedAt = 5))

        assertEquals(listOf(record.id, payment.id), monthly.load(october).records.map { it.id })
    }

    @Test
    fun aPaymentOfAnotherMonthIsNotInTheList() {
        pay(november, 1, 500)
        pay(october, 31, 600)

        assertEquals(listOf("NT$ 600"), monthly.load(october).records.map { it.amountText })
        assertEquals(listOf("NT$ 500"), monthly.load(november).records.map { it.amountText })
    }

    @Test
    fun aMonthWithOnlyAPaymentShowsTheRowAndNoDataInBothCategoryTables() {
        pay(october, 20, 2_000)

        val state = monthly.load(october)

        assertEquals(1, state.records.size)
        assertFalse(state.isEmpty)
        assertEquals("本月無資料", state.expenseEmptyText)
        assertEquals("本月無資料", state.incomeEmptyText)
    }

    @Test
    fun aMonthWithNoRecordAndNoPaymentIsEmpty() {
        assertTrue(monthly.load(october).isEmpty)
    }

    // ---- 紀錄清單: the new row texts ----

    @Test
    fun aPaymentRowShowsTheTypeThePaymentAccountAndTheCardTheAmountAndTheNote() {
        val payment = pay(october, 20, 2_000, note = "十月帳單")

        val row = monthly.load(october).row(payment.id)

        assertEquals("2026/10/20", row.dateText)
        assertEquals("繳款", row.typeLabel)
        assertEquals("-", row.categoryText)
        assertEquals("活存甲 → 信用卡丁", row.accountText)
        assertEquals("-", row.storeText)
        assertEquals("-", row.itemCountText)
        assertEquals(0, row.itemCount)
        assertEquals("NT$ 2,000", row.amountText)
        assertNull(row.secondAmountText)
        assertNull(row.feeText)
        assertEquals("十月帳單", row.noteText)
        assertEquals(MonthRowKind.PAYMENT, row.rowKind)
        assertFalse(row.isCashReward)
    }

    @Test
    fun aPaymentWithoutANoteShowsADash() {
        val payment = pay(october, 20, 2_000)

        assertEquals("-", monthly.load(october).row(payment.id).noteText)
    }

    @Test
    fun aPaymentOfAnArchivedCardAndFromAnArchivedAccountStillShowsTheNames() {
        val otherAccount = accounts.create("備用活存", AccountType.CURRENT, 5_000)
        val payment = pay(october, 20, 2_000, from = otherAccount)
        cardRepo.save(card.copy(archived = true))
        accountRepo.save(otherAccount.copy(archived = true))

        assertEquals("備用活存 → 信用卡丁", monthly.load(october).row(payment.id).accountText)
    }

    @Test
    fun aCardRecordShowsTheNameOfTheCardInPlaceOfTheAccount() {
        val expense = cardExpense(october, 5, 800, dinner)
        val refund = refund(october, 12, 300, other)

        val state = monthly.load(october)

        assertEquals("信用卡丁", state.row(expense.id).accountText)
        assertEquals("信用卡丁", state.row(refund.id).accountText)
        assertEquals("支出", state.row(expense.id).typeLabel)
        assertEquals("收入", state.row(refund.id).typeLabel)
    }

    @Test
    fun aCardRecordOfAnArchivedCardStillShowsTheNameOfTheCard() {
        val expense = cardExpense(october, 5, 800, dinner)
        cardRepo.save(card.copy(archived = true))

        assertEquals("信用卡丁", monthly.load(october).row(expense.id).accountText)
    }

    @Test
    fun aRecordWithoutACardShowsTheNameOfTheAccount() {
        val record = accountRecord(TransactionType.EXPENSE, october, 5, 80, cash, dinner)

        assertEquals("現金乙", monthly.load(october).row(record.id).accountText)
    }

    @Test
    fun aTwdCardRecordShowsOneAmountLine() {
        val expense = cardExpense(october, 5, 800, dinner)

        val row = monthly.load(october).row(expense.id)

        assertEquals("NT$ 800", row.amountText)
        assertNull(row.secondAmountText)
    }

    @Test
    fun aForeignCardRecordShowsTheForeignAmountAndThenTheCreditedAmount() {
        val expense = cardExpense(october, 10, 10_000, shopping, Currency.JPY, "0.2155", twdAmount = 2_155)

        val row = monthly.load(october).row(expense.id)

        assertEquals("JPY 10,000", row.amountText)
        assertEquals("NT$ 2,155", row.secondAmountText)
    }

    @Test
    fun aForeignCardRecordInADecimalCurrencyShowsTwoDecimals() {
        val expense = cardExpense(october, 11, 2_050, traffic, Currency.USD, "31.50", twdAmount = 646)

        val row = monthly.load(october).row(expense.id)

        assertEquals("USD 20.50", row.amountText)
        assertEquals("NT$ 646", row.secondAmountText)
    }

    @Test
    fun aRecordOfAForeignAccountKeepsItsForeignAmountAndTheTwdValue() {
        val record = accountRecord(TransactionType.EXPENSE, october, 12, 2_000, usd, traffic, "31.50")

        val row = monthly.load(october).row(record.id)

        assertEquals("USD 20.00", row.amountText)
        assertEquals("NT$ 630", row.secondAmountText)
    }

    @Test
    fun aTransferWithAFeeInTwdHasTheLineFeeAfterTheAmount() {
        val record = transfer(october, 20, 3_000, checking, cash, fee = 15)

        val row = monthly.load(october).row(record.id)

        assertEquals("NT$ 3,000", row.amountText)
        assertNull(row.secondAmountText)
        assertEquals("手續費 NT$ 15", row.feeText)
    }

    @Test
    fun aTransferWithAFeeInAForeignCurrencyHasTheLineFeeInTheCurrencyOfTheSourceAccount() {
        val record = transfer(october, 20, 5_000, usd, usd2, fee = 150, rateText = "31.00")

        val row = monthly.load(october).row(record.id)

        assertEquals("USD 50.00", row.amountText)
        assertEquals("手續費 USD 1.50", row.feeText)
    }

    @Test
    fun aTransferWithoutAFeeHasNoFeeLine() {
        val record = transfer(october, 20, 3_000, checking, cash)

        assertNull(monthly.load(october).row(record.id).feeText)
    }

    @Test
    fun aRecordThatIsNotATransferHasNoFeeLine() {
        val record = accountRecord(TransactionType.EXPENSE, october, 5, 80, cash, dinner)

        assertNull(monthly.load(october).row(record.id).feeText)
    }

    @Test
    fun theTextOfTheFeeLineIsTheWordFeeAndTheAmount() {
        assertEquals("手續費", MonthlyScreenTexts.FEE_LABEL)
    }

    @Test
    fun theCashRewardRowIsMarkedAndShowsTheRewardAccountAndTheCategory() {
        cardExpense(october, 5, 800, dinner)

        val reward = monthly.load(october).records.single { it.categoryText == "信用卡回饋" }

        assertTrue(reward.isCashReward)
        assertEquals("收入", reward.typeLabel)
        assertEquals("活存甲", reward.accountText)
        assertEquals("NT$ 8", reward.amountText)
        assertEquals(MonthRowKind.RECORD, reward.rowKind)
    }

    @Test
    fun anOrdinaryRecordAndACardExpenseAreNotMarkedAsACashReward() {
        val ordinary = accountRecord(TransactionType.INCOME, october, 25, 50_000, checking, salary)
        val expense = cardExpense(october, 5, 800, dinner)

        val state = monthly.load(october)

        assertFalse(state.row(ordinary.id).isCashReward)
        assertFalse(state.row(expense.id).isCashReward)
        assertEquals(MonthRowKind.RECORD, state.row(expense.id).rowKind)
    }

    @Test
    fun theOldRowTextsStayTheSame() {
        val record = accountRecord(TransactionType.EXPENSE, october, 5, 80, cash, dinner)
        val moved = transfer(october, 6, 3_000, checking, cash)

        val state = monthly.load(october)

        assertEquals(listOf("2026/10/05", "支出", "餐飲", "現金乙", "-", "-", "NT$ 80", "-"), state.row(record.id).let {
            listOf(it.dateText, it.typeLabel, it.categoryText, it.accountText, it.storeText, it.itemCountText, it.amountText, it.noteText)
        })
        assertEquals("活存甲 → 現金乙", state.row(moved.id).accountText)
        assertEquals("-", state.row(moved.id).categoryText)
    }

    // ---- 情境: tap ----

    private fun pageModel(today: CalendarDate = CalendarDate(2026, 10, 28)) = MonthlyPageModel(monthly) { today }.also {
        it.open()
        it.load()
    }

    @Test
    fun aTapOnARecordRowOpensTheRecordAndReturnsToTheSameMonth() {
        val record = accountRecord(TransactionType.EXPENSE, october, 5, 80, cash, dinner)
        val page = pageModel()

        val tap = page.tap(page.state.content!!.row(record.id))

        assertEquals(MonthTap.OpenRecord(record.id, october), tap)
    }

    @Test
    fun aTapOnAPaymentRowOpensThePaymentEditAndReturnsToTheSameMonth() {
        val payment = pay(october, 20, 2_000)
        val page = pageModel()
        page.previousMonth()
        page.load()
        page.nextMonth()
        page.load()

        val tap = page.tap(page.state.content!!.row(payment.id))

        assertEquals(MonthTap.OpenPayment(payment.id, october), tap)
    }

    @Test
    fun aTapOnAPaymentRowOfAnOtherSelectedMonthReturnsToThatMonth() {
        val payment = pay(november, 3, 2_000)
        val page = pageModel()
        page.nextMonth()
        page.load()

        val tap = page.tap(page.state.content!!.row(payment.id))

        assertEquals(MonthTap.OpenPayment(payment.id, november), tap)
    }

    @Test
    fun aTapOnTheCashRewardRowGivesTheMessageAndOpensNothing() {
        addExampleTwo()
        val page = pageModel()
        val before = page.state

        val tap = page.tap(page.state.content!!.records.first { it.categoryText == "信用卡回饋" && it.amountText == "NT$ 8" })

        assertEquals(
            MonthTap.Message(UserMessage("此筆為信用卡回饋，請至消費紀錄修改。", isError = false, serial = 1)),
            tap,
        )
        assertEquals(before, page.state)
    }

    @Test
    fun theTextOfTheCashRewardMessageIsTheTextOfTheSpecification() {
        assertEquals("此筆為信用卡回饋，請至消費紀錄修改。", MonthlyScreenTexts.CARD_REWARD_TAP_MESSAGE)
    }

    @Test
    fun aSecondTapOnTheCashRewardRowShowsTheSameMessageAgainWithANewSerial() {
        cardExpense(october, 5, 800, dinner)
        val page = pageModel()
        val reward = page.state.content!!.records.single { it.isCashReward }

        val first = page.tap(reward) as MonthTap.Message
        val second = page.tap(reward) as MonthTap.Message

        assertEquals(first.message.text, second.message.text)
        assertEquals(listOf(1L, 2L), listOf(first.message.serial, second.message.serial))
    }

    @Test
    fun aTapWhileTheMonthIsLoadingStartsNothing() {
        val record = accountRecord(TransactionType.EXPENSE, october, 5, 80, cash, dinner)
        val page = pageModel()
        val row = page.state.content!!.row(record.id)

        page.nextMonth()

        assertEquals(MonthTap.Ignored, page.tap(row))
    }

    @Test
    fun aTapOnAPaymentRowOfACardThatIsArchivedStillOpensThePaymentEdit() {
        val payment = pay(october, 20, 2_000)
        cardRepo.save(card.copy(archived = true))
        val page = pageModel()

        assertEquals(MonthTap.OpenPayment(payment.id, october), page.tap(page.state.content!!.row(payment.id)))
    }

    // ---- 篩選: the switch 清單 / 圖表 ----

    private val deviceToday = CalendarDate(2026, 10, 28)

    @Test
    fun theSwitchHasTheOptionsListAndChartsInThatOrder() {
        assertEquals(listOf("清單", "圖表"), MonthlyView.entries.map { it.label })
    }

    @Test
    fun theSwitchStartsAtTheListAndTheCurrentMonthOfTheDeviceDateWithTheListLoading() {
        val switch = MonthlyViewSwitch { deviceToday }

        val state = switch.open()

        assertEquals(MonthlyView.LIST, state.view)
        assertEquals(october, state.month)
        assertEquals("2026/10", state.monthText)
        assertEquals(setOf(MonthlyView.LIST), state.loading)
        assertTrue(state.isLoading)
    }

    @Test
    fun aNewSwitchHasTheSameStartAsOpen() {
        val state = MonthlyViewSwitch { deviceToday }.state

        assertEquals(MonthlyView.LIST, state.view)
        assertEquals(october, state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loading)
    }

    @Test
    fun openingAgainGoesBackToTheListAndTheCurrentMonth() {
        var today = deviceToday
        val switch = MonthlyViewSwitch { today }
        switch.open()
        switch.select(MonthlyView.CHARTS)
        switch.previousMonth()
        today = CalendarDate(2026, 12, 1)

        val state = switch.open()

        assertEquals(MonthlyView.LIST, state.view)
        assertEquals(YearMonth(2026, 12), state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loading)
    }

    @Test
    fun switchingTheViewKeepsTheMonthAndTheNewViewStartsLoading() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.previousMonth()
        switch.settle(MonthlyView.LIST, YearMonth(2026, 9))

        val toCharts = switch.select(MonthlyView.CHARTS)

        assertEquals(MonthlyView.CHARTS, toCharts.view)
        assertEquals(YearMonth(2026, 9), toCharts.month)
        assertEquals(setOf(MonthlyView.CHARTS), toCharts.loading)
        switch.settle(MonthlyView.CHARTS, YearMonth(2026, 9))

        val back = switch.select(MonthlyView.LIST)

        assertEquals(MonthlyView.LIST, back.view)
        assertEquals(YearMonth(2026, 9), back.month)
        assertEquals(setOf(MonthlyView.LIST), back.loading)
    }

    @Test
    fun selectingTheViewThatIsShownDoesNotReload() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.settle(MonthlyView.LIST, october)

        val state = switch.select(MonthlyView.LIST)

        assertTrue(state.loading.isEmpty())
        assertFalse(state.isLoading)
    }

    @Test
    fun aMonthSwitchReloadsOnlyTheViewThatIsShown() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.settle(MonthlyView.LIST, october)
        switch.select(MonthlyView.CHARTS)
        switch.settle(MonthlyView.CHARTS, october)

        val previous = switch.previousMonth()

        assertEquals(YearMonth(2026, 9), previous.month)
        assertEquals(setOf(MonthlyView.CHARTS), previous.loading)
        switch.settle(MonthlyView.CHARTS, YearMonth(2026, 9))

        val next = switch.nextMonth()

        assertEquals(october, next.month)
        assertEquals(setOf(MonthlyView.CHARTS), next.loading)
    }

    @Test
    fun aMonthSwitchOnTheListReloadsOnlyTheList() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.settle(MonthlyView.LIST, october)

        val state = switch.nextMonth()

        assertEquals(november, state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loading)
    }

    @Test
    fun theMonthCanBeSwitchedToAFutureMonthAndAMonthWithoutRecords() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()

        repeat(30) { switch.nextMonth() }

        assertEquals(YearMonth(2029, 4), switch.state.month)
    }

    @Test
    fun aFailedQueryGivesTheSwitcherBackTheLastLoadedMonthAndEndsTheLoading() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.settle(MonthlyView.LIST, october)
        switch.nextMonth()

        val state = switch.settle(MonthlyView.LIST, october)

        assertEquals(october, state.month)
        assertTrue(state.loading.isEmpty())
    }

    @Test
    fun aQueryThatEndsForAViewThatIsNotShownAnymoreEndsItsLoadingAndKeepsTheMonthOfTheShownView() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.open()
        switch.select(MonthlyView.CHARTS)

        val state = switch.settle(MonthlyView.LIST, YearMonth(2020, 1))

        assertEquals(MonthlyView.CHARTS, state.view)
        assertEquals(october, state.month)
        assertEquals(setOf(MonthlyView.CHARTS), state.loading)
    }

    // ---- layer 2, round 1 ----

    @Test
    fun aTransferWithAFeeFromATwdAccountToAForeignAccountHasTheLineFeeInTwd() {
        val record = transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, date(october, 20), 3_100, checking.id, toAccountId = usd.id,
                rate = rate("31.00"), amountIn = 10_000, fee = 15,
            ),
        )

        val state = monthly.load(october)

        assertEquals("手續費 NT$ 15", state.row(record.id).feeText)
        assertEquals(listOf("手續費" to "15", "合計" to "15"), state.expenseRows())
    }

    @Test
    fun aPaymentOfAnUnknownCardFailsTheRead() {
        val payment = pay(october, 5, 100)
        paymentRepo.save(payment.copy(cardId = "ghost"))

        assertEquals(DomainError.CardNotFound, errorOf { service.monthData(october) })
    }

    @Test
    fun aPaymentFromAnUnknownAccountFailsTheRead() {
        val payment = pay(october, 5, 100)
        paymentRepo.save(payment.copy(accountId = "ghost"))

        assertEquals(DomainError.AccountNotFound, errorOf { service.monthData(october) })
    }

    @Test
    fun aCardRecordOfAnUnknownCardFailsTheReadLikeAPaymentOfAnUnknownCard() {
        val expense = cardExpense(october, 5, 800, dinner)
        transactionRepo.save(transactionRepo.getAll().single { it.id == expense.id }.copy(cardId = "ghost"))

        assertEquals(DomainError.CardNotFound, errorOf { service.monthData(october) })
    }

    @Test
    fun aMonthWithAFeeAndAPaymentReadsEachTableOnce() {
        transfer(october, 20, 3_000, checking, cash, fee = 15)
        cardExpense(october, 5, 800, dinner)
        pay(october, 20, 2_000)
        val countedCategories = CountingCategories(categoryRepo)
        val countedCards = CountingCards(cardRepo)
        val counted = MonthlyService(transactionRepo, countedCategories, accountRepo, storeRepo, cards = countedCards, payments = paymentRepo)

        val data = counted.monthData(october)

        assertEquals(1, data.payments.size)
        assertEquals(1, countedCategories.reads)
        assertEquals(1, countedCards.reads)
    }

    @Test
    fun theCategoryTotalsOfAMonthWithAFeeReadTheCategoriesOnce() {
        transfer(october, 20, 3_000, checking, cash, fee = 15)
        val countedCategories = CountingCategories(categoryRepo)
        val counted = MonthlyService(transactionRepo, countedCategories, accountRepo, storeRepo, cards = cardRepo, payments = paymentRepo)

        val totals = counted.categoryTotals(october, CategoryType.EXPENSE)

        assertEquals(15, totals.total)
        assertEquals(1, countedCategories.reads)
    }

    @Test
    fun aTapOnACashRewardRowOrAPaymentRowWhileTheMonthIsLoadingStartsNothing() {
        cardExpense(october, 5, 800, dinner)
        val payment = pay(october, 20, 2_000)
        val page = pageModel()
        val reward = page.state.content!!.records.single { it.isCashReward }
        val paymentRow = page.state.content!!.row(payment.id)

        page.nextMonth()

        assertEquals(MonthTap.Ignored, page.tap(reward))
        assertEquals(MonthTap.Ignored, page.tap(paymentRow))
    }

    @Test
    fun theEndOfAnOlderLoadChangesNothingWhileANewerMonthLoads() {
        val switch = MonthlyViewSwitch { deviceToday }
        val first = switch.ticketOf(MonthlyView.LIST)
        switch.nextMonth()

        val afterOld = switch.settle(MonthlyView.LIST, october, first)

        assertEquals(november, afterOld.month)
        assertEquals(setOf(MonthlyView.LIST), afterOld.loading)
        val afterNewest = switch.settle(MonthlyView.LIST, november, switch.ticketOf(MonthlyView.LIST))
        assertEquals(november, afterNewest.month)
        assertTrue(afterNewest.loading.isEmpty())
    }

    @Test
    fun theEndOfALoadThatAnOtherMonthSwitchReplacedChangesNothingEvenAfterTheNewestEnded() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.nextMonth()
        val second = switch.ticketOf(MonthlyView.LIST)
        switch.nextMonth()
        val third = switch.ticketOf(MonthlyView.LIST)

        switch.settle(MonthlyView.LIST, YearMonth(2026, 12), third)
        val late = switch.settle(MonthlyView.LIST, november, second)

        assertEquals(YearMonth(2026, 12), late.month)
        assertTrue(late.loading.isEmpty())
    }

    @Test
    fun theEndOfALoadThatTheViewSwitchReplacedChangesNothing() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.select(MonthlyView.CHARTS)
        val charts = switch.ticketOf(MonthlyView.CHARTS)
        switch.select(MonthlyView.LIST)
        switch.select(MonthlyView.CHARTS)

        val late = switch.settle(MonthlyView.CHARTS, october, charts)

        assertEquals(setOf(MonthlyView.LIST, MonthlyView.CHARTS), late.loading)
    }

    @Test
    fun theEndOfALoadOfAnEarlierVisitChangesNothingAfterTheNewEntry() {
        val switch = MonthlyViewSwitch { deviceToday }
        val before = switch.ticketOf(MonthlyView.LIST)
        switch.open()

        val late = switch.settle(MonthlyView.LIST, YearMonth(2020, 1), before)

        assertEquals(october, late.month)
        assertEquals(setOf(MonthlyView.LIST), late.loading)
    }

    // ---- layer 2, round 2: the state machine of the view switch ----
    // States: (view, month, loads: view -> ticket of its newest load). Events: E1 open, E2 select the shown view, E3 select the other
    // view, E4 month switch, E5 end of the newest load (success or failed query), E6 end of a stale or already ended load.

    @Test
    fun e1OpenFromAnyStateGivesTheListTheCurrentMonthAndOneNewLoadOfTheList() {
        val switch = MonthlyViewSwitch { deviceToday }
        val first = switch.state
        switch.select(MonthlyView.CHARTS)
        switch.previousMonth()

        val state = switch.open()

        assertEquals(MonthlyView.LIST, state.view)
        assertEquals(october, state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loads.keys)
        assertTrue(state != first)
    }

    @Test
    fun e1OpenMakesTheRunningLoadsOfBothViewsStale() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.ticketOf(MonthlyView.LIST)
        switch.select(MonthlyView.CHARTS)
        val charts = switch.ticketOf(MonthlyView.CHARTS)
        val opened = switch.open()

        val afterList = switch.settle(MonthlyView.LIST, YearMonth(2020, 1), list)
        val afterCharts = switch.settle(MonthlyView.CHARTS, YearMonth(2020, 1), charts)

        assertEquals(opened, afterList)
        assertEquals(opened, afterCharts)
        assertTrue(afterCharts.isLoading)
    }

    @Test
    fun e2SelectTheShownViewWhileItLoadsChangesNothing() {
        val switch = MonthlyViewSwitch { deviceToday }
        val before = switch.state

        val state = switch.select(MonthlyView.LIST)

        assertEquals(before, state)
    }

    @Test
    fun e3SelectTheOtherViewWhileNothingLoadsKeepsTheMonthAndLoadsOnlyThatView() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.settle(MonthlyView.LIST, october)

        val state = switch.select(MonthlyView.CHARTS)

        assertEquals(MonthlyView.CHARTS, state.view)
        assertEquals(october, state.month)
        assertEquals(setOf(MonthlyView.CHARTS), state.loads.keys)
        assertTrue(state.isLoading)
    }

    @Test
    fun e3SelectTheOtherViewWhileTheShownViewLoadsKeepsThatLoadValid() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.ticketOf(MonthlyView.LIST)

        val toCharts = switch.select(MonthlyView.CHARTS)

        assertEquals(list, toCharts.loads[MonthlyView.LIST])
        assertEquals(setOf(MonthlyView.LIST, MonthlyView.CHARTS), toCharts.loads.keys)
    }

    @Test
    fun e3SelectBackToAViewThatStillLoadsStartsANewLoadThatTheStateShows() {
        val switch = MonthlyViewSwitch { deviceToday }
        val first = switch.ticketOf(MonthlyView.LIST)
        val afterCharts = switch.select(MonthlyView.CHARTS)

        val afterList = switch.select(MonthlyView.LIST)

        assertTrue(afterList.loads.getValue(MonthlyView.LIST) != first)
        assertTrue(afterList != afterCharts.copy(view = MonthlyView.LIST))
        val afterOld = switch.settle(MonthlyView.LIST, october, first)
        assertTrue(afterOld.isLoading)
        val afterNew = switch.settle(MonthlyView.LIST, october, afterList.loads.getValue(MonthlyView.LIST))
        assertFalse(afterNew.isLoading)
    }

    @Test
    fun e4MonthSwitchWhileNothingLoadsLoadsOnlyTheShownView() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.settle(MonthlyView.LIST, october)

        val state = switch.previousMonth()

        assertEquals(YearMonth(2026, 9), state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loads.keys)
    }

    @Test
    fun e4MonthRoundTripWhileTheShownViewLoadsGivesADifferentStateAndANewLoad() {
        val switch = MonthlyViewSwitch { deviceToday }
        val atEntry = switch.state
        val first = switch.ticketOf(MonthlyView.LIST)

        switch.previousMonth()
        val back = switch.nextMonth()

        assertEquals(atEntry.month, back.month)
        assertTrue(back != atEntry)
        assertTrue(switch.settle(MonthlyView.LIST, october, first).isLoading)
        assertFalse(switch.settle(MonthlyView.LIST, october, back.loads.getValue(MonthlyView.LIST)).isLoading)
    }

    @Test
    fun e4MonthSwitchKeepsTheRunningLoadOfTheHiddenView() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.ticketOf(MonthlyView.LIST)
        switch.select(MonthlyView.CHARTS)

        val state = switch.previousMonth()

        assertEquals(list, state.loads[MonthlyView.LIST])
        val afterList = switch.settle(MonthlyView.LIST, october, list)
        assertEquals(YearMonth(2026, 9), afterList.month)
        assertEquals(setOf(MonthlyView.CHARTS), afterList.loads.keys)
    }

    @Test
    fun e5EndOfTheNewestLoadOfTheShownViewTakesItsMonthAndEndsTheLoading() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.nextMonth()

        val state = switch.settle(MonthlyView.LIST, november, switch.ticketOf(MonthlyView.LIST))

        assertEquals(november, state.month)
        assertTrue(state.loads.isEmpty())
    }

    @Test
    fun e5EndOfTheNewestLoadOfTheShownViewAfterAFailedQueryTakesTheLastLoadedMonth() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.settle(MonthlyView.LIST, october)
        switch.nextMonth()

        val state = switch.settle(MonthlyView.LIST, october, switch.ticketOf(MonthlyView.LIST))

        assertEquals(october, state.month)
        assertFalse(state.isLoading)
    }

    @Test
    fun e5EndOfTheNewestLoadOfTheHiddenViewEndsOnlyItsLoadingAndKeepsTheMonth() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.ticketOf(MonthlyView.LIST)
        switch.select(MonthlyView.CHARTS)

        val state = switch.settle(MonthlyView.LIST, YearMonth(2020, 1), list)

        assertEquals(MonthlyView.CHARTS, state.view)
        assertEquals(october, state.month)
        assertEquals(setOf(MonthlyView.CHARTS), state.loads.keys)
    }

    @Test
    fun e6ASecondEndOfALoadThatEndedAlreadyChangesNothing() {
        val switch = MonthlyViewSwitch { deviceToday }
        val first = switch.ticketOf(MonthlyView.LIST)
        val ended = switch.settle(MonthlyView.LIST, october, first)

        val again = switch.settle(MonthlyView.LIST, YearMonth(2026, 9), first)

        assertEquals(ended, again)
        assertEquals(october, again.month)
    }

    @Test
    fun e6AnEndWithTheTicketOfTheOtherViewChangesNothing() {
        val switch = MonthlyViewSwitch { deviceToday }
        val before = switch.select(MonthlyView.CHARTS)

        val state = switch.settle(MonthlyView.LIST, YearMonth(2020, 1), switch.ticketOf(MonthlyView.CHARTS))

        assertEquals(before, state)
    }

    @Test
    fun twoLoadsOfTheShownViewThatEndOldestFirstShowTheNewestMonth() {
        val switch = MonthlyViewSwitch { deviceToday }
        val second = switch.nextMonth().loads.getValue(MonthlyView.LIST)
        val third = switch.nextMonth().loads.getValue(MonthlyView.LIST)

        val afterOld = switch.settle(MonthlyView.LIST, november, second)
        val afterNew = switch.settle(MonthlyView.LIST, YearMonth(2026, 12), third)

        assertEquals(YearMonth(2026, 12), afterOld.month)
        assertTrue(afterOld.isLoading)
        assertEquals(YearMonth(2026, 12), afterNew.month)
        assertFalse(afterNew.isLoading)
    }

    @Test
    fun twoLoadsOfTheShownViewThatEndNewestFirstShowTheNewestMonth() {
        val switch = MonthlyViewSwitch { deviceToday }
        val second = switch.nextMonth().loads.getValue(MonthlyView.LIST)
        val third = switch.nextMonth().loads.getValue(MonthlyView.LIST)

        val afterNew = switch.settle(MonthlyView.LIST, YearMonth(2026, 12), third)
        val afterOld = switch.settle(MonthlyView.LIST, november, second)

        assertEquals(afterNew, afterOld)
        assertEquals(YearMonth(2026, 12), afterOld.month)
        assertFalse(afterOld.isLoading)
    }

    @Test
    fun aViewSwitchDuringALoadThenBothEndsGiveTheSwitchedViewWithTheSameMonthAndNoLoading() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.ticketOf(MonthlyView.LIST)
        val charts = switch.select(MonthlyView.CHARTS).loads.getValue(MonthlyView.CHARTS)

        val afterList = switch.settle(MonthlyView.LIST, october, list)
        val afterCharts = switch.settle(MonthlyView.CHARTS, october, charts)

        assertTrue(afterList.isLoading)
        assertEquals(MonthlyView.CHARTS, afterCharts.view)
        assertEquals(october, afterCharts.month)
        assertTrue(afterCharts.loads.isEmpty())
    }

    @Test
    fun eachCallThatStartsALoadGivesAStateThatDiffersFromTheStateBefore() {
        val switch = MonthlyViewSwitch { deviceToday }
        val calls = listOf<() -> MonthlyViewSwitchState>(
            { switch.select(MonthlyView.CHARTS) },
            { switch.select(MonthlyView.LIST) },
            { switch.previousMonth() },
            { switch.nextMonth() },
            { switch.select(MonthlyView.CHARTS) },
            { switch.previousMonth() },
            { switch.nextMonth() },
            { switch.open() },
        )

        calls.forEachIndexed { index, call ->
            val before = switch.state
            val after = call()
            assertTrue(after != before, "call $index")
        }
    }

    // ---- QA round 1: rules that no test asserted ----

    /** The lines of the amount column of a row, in the order of the frame: the amount lines, then the fee line. */
    private fun RecordItem.lines(): List<String> = listOfNotNull(amountText, secondAmountText, feeText)

    private fun transferToTwd(month: YearMonth, day: Int, amount: Long, amountIn: Long, rateText: String, fee: Long): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.TRANSFER, date(month, day), amount, usd.id, toAccountId = checking.id,
            rate = rate(rateText), amountIn = amountIn, fee = fee,
        ),
    )

    private fun cardRecordOn(account: Account, amount: Long, category: Category, currency: Currency, rateText: String? = null, twdAmount: Long? = null) =
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date(october, 10), amount, account.id, categoryId = category.id, cardId = card.id,
                consumptionCurrency = currency, rate = rateText?.let(::rate), twdAmount = twdAmount,
            ),
        )

    @Test
    fun theRowsOfTheLastDayAndOfTheFirstDayOfTheNextMonthStayInTheirOwnMonth() {
        cardExpense(october, 31, 800, dinner) // reward 8 on 2026/10/31
        transfer(october, 31, 3_000, checking, cash, fee = 15)
        pay(october, 31, 2_000)
        accountRecord(TransactionType.EXPENSE, october, 31, 40, cash, adjustmentExpense)
        cardExpense(november, 1, 70, dinner) // reward 1 on 2026/11/01
        transfer(november, 1, 1_000, checking, cash, fee = 10)
        pay(november, 1, 500)

        val octoberState = monthly.load(october)
        val novemberState = monthly.load(november)

        assertEquals(listOf("餐飲" to "800", "對帳調整" to "40", "手續費" to "15", "合計" to "855"), octoberState.expenseRows())
        assertEquals(listOf("信用卡回饋" to "8", "合計" to "8"), octoberState.incomeRows())
        assertEquals(listOf("餐飲" to "70", "手續費" to "10", "合計" to "80"), novemberState.expenseRows())
        assertEquals(listOf("信用卡回饋" to "1", "合計" to "1"), novemberState.incomeRows())
        assertEquals(5, octoberState.records.size)
        assertEquals(setOf("2026/10/31"), octoberState.records.map { it.dateText }.toSet())
        assertEquals(setOf("NT$ 2,000"), octoberState.records.filter { it.rowKind == MonthRowKind.PAYMENT }.map { it.amountText }.toSet())
        assertEquals(4, novemberState.records.size)
        assertEquals(setOf("2026/11/01"), novemberState.records.map { it.dateText }.toSet())
        assertEquals(setOf("NT$ 500"), novemberState.records.filter { it.rowKind == MonthRowKind.PAYMENT }.map { it.amountText }.toSet())
    }

    @Test
    fun theRowsOfTheLastDayOfTheYearAndOfTheFirstDayOfTheNextYearStayInTheirOwnMonth() {
        val december = YearMonth(2026, 12)
        val january = YearMonth(2027, 1)
        cardExpense(december, 31, 300, dinner) // reward 3
        transfer(december, 31, 3_000, checking, cash, fee = 15)
        pay(december, 31, 2_000)
        cardExpense(january, 1, 100, dinner) // reward 1
        transfer(january, 1, 1_000, checking, cash, fee = 10)
        pay(january, 1, 500)

        val decemberState = monthly.load(december)
        val januaryState = monthly.load(january)

        assertEquals(listOf("餐飲" to "300", "手續費" to "15", "合計" to "315"), decemberState.expenseRows())
        assertEquals(listOf("信用卡回饋" to "3", "合計" to "3"), decemberState.incomeRows())
        assertEquals(listOf("餐飲" to "100", "手續費" to "10", "合計" to "110"), januaryState.expenseRows())
        assertEquals(listOf("信用卡回饋" to "1", "合計" to "1"), januaryState.incomeRows())
        assertEquals(4, decemberState.records.size)
        assertEquals(setOf("2026/12/31"), decemberState.records.map { it.dateText }.toSet())
        assertEquals(4, januaryState.records.size)
        assertEquals(setOf("2027/01/01"), januaryState.records.map { it.dateText }.toSet())
        assertEquals("2026/12", decemberState.monthText)
        assertEquals("2027/01", januaryState.monthText)
    }

    @Test
    fun aTransferWithTheFeeZeroHasOnlyItsAmountLinesAndTheMonthHasNoRowFeeAndNoDataInTheExpenseTable() {
        val twd = transfer(october, 20, 3_000, checking, cash)
        val foreign = transferToTwd(october, 21, 10_000, 3_100, "31.00", fee = 0)

        val state = monthly.load(october)

        assertEquals(listOf("NT$ 3,000"), state.row(twd.id).lines())
        assertEquals(listOf("USD 100.00", "NT$ 3,100"), state.row(foreign.id).lines())
        assertNull(state.row(foreign.id).feeText)
        assertTrue(state.expense.isEmpty())
        assertEquals("本月無資料", state.expenseEmptyText)
        assertTrue(state.income.isEmpty())
    }

    @Test
    fun theLinesOfATransferWithAFeeAreTheAmountLinesAndThenTheFeeLine() {
        val ex = addExampleTwo()
        val usdToTwd = transferToTwd(october, 22, 10_000, 3_152, "31.52", fee = 150)

        val state = monthly.load(october)

        assertEquals(listOf("NT$ 3,000", "手續費 NT$ 15"), state.row(ex.h.id).lines())
        assertEquals(listOf("USD 100.00", "NT$ 3,152", "手續費 USD 1.50"), state.row(usdToTwd.id).lines())
    }

    @Test
    fun theRowsOfTheCardRecordsOfExampleTwoShowTheTypeTheCardAndTheAmountLines() {
        val ex = addExampleTwo()

        val state = monthly.load(october)

        assertEquals(listOf("支出", "信用卡丁", "NT$ 800"), state.row(ex.b.id).let { listOf(it.typeLabel, it.accountText) + it.lines() })
        assertEquals(listOf("支出", "信用卡丁", "JPY 10,000", "NT$ 2,155"), state.row(ex.d.id).let { listOf(it.typeLabel, it.accountText) + it.lines() })
        assertEquals(listOf("收入", "信用卡丁", "NT$ 300"), state.row(ex.f.id).let { listOf(it.typeLabel, it.accountText) + it.lines() })
    }

    @Test
    fun aCardRecordWithThreeLineItemsShowsTheItemCountAndCountsOnceInItsCategory() {
        val record = transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date(october, 6), 600, checking.id, categoryId = dinner.id, cardId = card.id,
                lineItems = listOf(LineItem("甲", 100, 1, 0), LineItem("乙", 200, 1, 0), LineItem("丙", 300, 1, 0)),
            ),
        )

        val state = monthly.load(october)

        assertEquals("3", state.row(record.id).itemCountText)
        assertEquals(3, state.row(record.id).itemCount)
        assertEquals("NT$ 600", state.row(record.id).amountText)
        assertEquals(listOf("餐飲" to "600", "合計" to "600"), state.expenseRows())
    }

    @Test
    fun theCardRecordsOfAForeignAccountShowTheirConsumptionCurrencyAndCountByTheirCreditedAmount() {
        val jpy = cardRecordOn(usd, 10_000, shopping, Currency.JPY, "0.2155", 2_155)
        val twd = cardRecordOn(usd, 800, dinner, Currency.TWD)

        val state = monthly.load(october)

        assertEquals(listOf("購物" to "2,155", "餐飲" to "800", "合計" to "2,955"), state.expenseRows())
        assertEquals(listOf("信用卡丁", "JPY 10,000", "NT$ 2,155"), state.row(jpy.id).let { listOf(it.accountText) + it.lines() })
        assertEquals(listOf("信用卡丁", "NT$ 800"), state.row(twd.id).let { listOf(it.accountText) + it.lines() })
    }

    @Test
    fun twoTransferFeesOfOneMonthAddUpInOneRowFee() {
        transfer(october, 20, 3_000, checking, cash, fee = 15)
        transferToTwd(october, 22, 10_000, 3_100, "31.00", fee = 150)
        transfer(november, 2, 1_000, checking, cash, fee = 10)

        val state = monthly.load(october)

        // 15 + 1.50 x 31.00 = 46.5 rounded half up to 47; the amounts of the transfers and the fee of 2026/11/02 are not in the month.
        assertEquals(listOf("手續費" to "62", "合計" to "62"), state.expenseRows())
        assertTrue(state.income.isEmpty())
        assertEquals(listOf("手續費" to "10", "合計" to "10"), monthly.load(november).expenseRows())
    }

    @Test
    fun adjustmentsOfATwdAccountAForeignAccountAndACardCountInTheirOwnTableAndOneOfTheNextMonthDoesNot() {
        accountRecord(TransactionType.EXPENSE, october, 31, 40, cash, adjustmentExpense)
        accountRecord(TransactionType.INCOME, october, 31, 25, cash, adjustmentIncome)
        accountRecord(TransactionType.EXPENSE, october, 28, 200, usd, adjustmentExpense, "31.50") // USD 2.00 x 31.50 = 63
        transactions.add(
            TransactionDraft(TransactionType.EXPENSE, date(october, 31), 15, checking.id, categoryId = adjustmentExpense.id, cardId = card.id),
        )
        accountRecord(TransactionType.EXPENSE, november, 30, 99, cash, adjustmentExpense)

        val state = monthly.load(october)

        assertEquals(listOf("對帳調整" to "118", "合計" to "118"), state.expenseRows())
        assertEquals(listOf("對帳調整" to "25", "合計" to "25"), state.incomeRows())
        val adjustmentRows = state.records.filter { it.categoryText == "對帳調整" }
        assertEquals(4, adjustmentRows.size)
        assertEquals(3, adjustmentRows.count { it.typeLabel == "支出" })
        assertEquals(1, adjustmentRows.count { it.typeLabel == "收入" })
        assertEquals(listOf("對帳調整" to "99", "合計" to "99"), monthly.load(november).expenseRows())
    }

    @Test
    fun aChangedRewardChangesTheCashRewardOfTheMonthAndADeletedPurchaseTakesItsRewardRowOut() {
        val ex = addExampleTwo()
        val rewardOfB = transactionRepo.getAll().single { it.rewardForId == ex.b.id }

        transactions.edit(
            ex.b.id,
            TransactionDraft(
                TransactionType.EXPENSE, date(october, 5), 800, checking.id, categoryId = dinner.id, cardId = card.id,
                reward = 10, rewardManual = true,
            ),
        )

        assertEquals(listOf("薪資" to "50,000", "其他" to "300", "信用卡回饋" to "32", "合計" to "50,332"), monthly.load(october).incomeRows())

        transactions.delete(ex.b.id)

        val state = monthly.load(october)
        assertEquals(listOf("薪資" to "50,000", "其他" to "300", "信用卡回饋" to "22", "合計" to "50,322"), state.incomeRows())
        assertTrue(state.records.none { it.id == ex.b.id || it.id == rewardOfB.id })
        assertEquals(listOf("NT$ 22"), state.records.filter { it.isCashReward }.map { it.amountText })
        assertEquals(listOf("購物" to "2,155", "交通" to "630", "對帳調整" to "40", "手續費" to "15", "合計" to "2,840"), state.expenseRows())
    }

    @Test
    fun aCardExpenseWithTheRewardZeroHasNoRewardRowAndAddsNothingToTheCashReward() {
        addExampleTwo()

        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date(october, 8), 500, checking.id, categoryId = dinner.id, cardId = card.id,
                reward = 0, rewardManual = true,
            ),
        )

        val state = monthly.load(october)
        assertEquals(listOf("薪資" to "50,000", "其他" to "300", "信用卡回饋" to "30", "合計" to "50,330"), state.incomeRows())
        assertEquals(11, state.records.size)
        assertEquals(listOf("NT$ 22", "NT$ 8"), state.records.filter { it.isCashReward }.map { it.amountText })
        assertEquals("1,300", state.expense.single { it.label == "餐飲" }.amountText)
    }

    @Test
    fun aTapOnEachKindOfRecordRowOpensItsEditAndReturnsToTheMonthThatTheUserSelected() {
        val ex = addExampleTwo()
        val page = pageModel(today = CalendarDate(2026, 11, 29))
        page.previousMonth()
        page.load()
        val content = page.state.content!!

        assertEquals(october, page.state.month)
        assertEquals(MonthTap.OpenPayment(ex.i.id, october), page.tap(content.row(ex.i.id)))
        listOf(ex.g, ex.a, ex.h, ex.b, ex.f).forEach { record ->
            assertEquals(MonthTap.OpenRecord(record.id, october), page.tap(content.row(record.id)))
        }
    }

    @Test
    fun aTapOnEachCashRewardRowGivesTheMessageAndOpensNothingWhileASalaryAndACardPurchaseOpenTheirEdit() {
        val ex = addExampleTwo()
        val page = pageModel()
        val content = page.state.content!!
        val before = page.state
        val message = UserMessage("此筆為信用卡回饋，請至消費紀錄修改。", isError = false, serial = 0)

        val rewardRows = content.records.filter { it.isCashReward }
        val taps = rewardRows.map { page.tap(it) }

        assertEquals(listOf("NT$ 22", "NT$ 8"), rewardRows.map { it.amountText })
        assertEquals(listOf(1L, 2L), taps.map { (it as MonthTap.Message).message.serial })
        assertEquals(listOf(message.text, message.text), taps.map { (it as MonthTap.Message).message.text })
        assertEquals(before, page.state)
        assertEquals(MonthTap.OpenRecord(ex.a.id, october), page.tap(content.row(ex.a.id)))
        assertEquals(MonthTap.OpenRecord(ex.b.id, october), page.tap(content.row(ex.b.id)))
    }
}
