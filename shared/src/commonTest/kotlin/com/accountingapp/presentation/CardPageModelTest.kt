package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A card store whose reads and writes can be told to fail, and then to work again. */
private class FlakyCardRepository(private val inner: CardRepository = InMemoryCardRepository()) : CardRepository {
    var failReads = false
    var failSaves = false
    var cancelReads = false

    /** The store has lost the card: [get] finds none, as a card that was removed behind the page would be. */
    var lost = false

    override fun get(id: String): Card? {
        readGate()
        return if (lost) null else inner.get(id)
    }

    override fun getAll(): List<Card> {
        readGate()
        return inner.getAll()
    }

    override fun save(card: Card) {
        if (failSaves) throw IllegalStateException("write failed")
        inner.save(card)
    }

    private fun readGate() {
        if (cancelReads) throw CancellationException("left the screen")
        if (failReads) throw IllegalStateException("read failed")
    }
}

private class ReadFailingTransactionRepository(private val inner: TransactionRepository) : TransactionRepository by inner {
    var failReads = false

    override fun getAll(): List<Transaction> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }
}

/** A category store that counts its reads. */
private class CountingCategoryRepository(private val inner: CategoryRepository = InMemoryCategoryRepository()) : CategoryRepository by inner {
    var reads = 0

    override fun get(id: String): Category? {
        reads++
        return inner.get(id)
    }

    override fun getAll(): List<Category> {
        reads++
        return inner.getAll()
    }
}

private class FlakyPaymentRepository(private val inner: CardPaymentRepository) : CardPaymentRepository by inner {
    var failReads = false

    override fun getOf(cardId: String): List<CardPayment> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getOf(cardId)
    }

    override fun getAll(): List<CardPayment> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }
}

/**
 * The services of the card page over in-memory repositories that can be told to fail. The clock of the services never
 * moves, so each save must get a later save time from the service alone. [archiveCard] and [archiveAccount] write
 * straight into the repository, so a test can reach the state of a page that is out of date.
 */
private class PageWorld {
    var today = CalendarDate(2026, 11, 25)

    val accountRepository = InMemoryAccountRepository()
    val cardRepository = FlakyCardRepository()
    val transactionRepository = ReadFailingTransactionRepository(InMemoryTransactionRepository())
    val paymentRepository = FlakyPaymentRepository(InMemoryCardPaymentRepository())
    val categoryRepository = CountingCategoryRepository()

    val accounts = AccountService(accountRepository, InMemoryPointsRecordRepository(), cardRepository)
    val cards = CardService(cardRepository, accountRepository)
    val categories = CategoryService(categoryRepository)
    val transactions = TransactionService(
        transactionRepository, accountRepository, categoryRepository, clock = { 5_000L }, stores = InMemoryStoreRepository(),
        cards = cardRepository, payments = paymentRepository,
    )
    val payments = CardPaymentService(
        paymentRepository, cardRepository, accountRepository, clock = { 5_000L }, records = transactionRepository,
    )
    val unpaid = CardUnpaidService(cardRepository, transactionRepository, paymentRepository)

    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val traffic: Category = categories.add(CategoryType.EXPENSE, "交通")
    val refunds: Category = categories.add(CategoryType.INCOME, "退款")

    val bound: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 0)

    fun page(card: Card) = CardPageModel(card.id, cards, accounts, unpaid, payments, transactions, categories) { today }

    /** A page that is entered and loaded. */
    fun loaded(card: Card): CardPageModel = page(card).also {
        it.open()
        it.load()
    }

    fun card(
        name: String = "卡A",
        bound: Account = this.bound,
        closingDay: Int? = 5,
        dueDay: Int? = 20,
        initialUnpaid: Long = 2_000,
        rewardRate: String? = null,
        rewardAccount: Account? = null,
    ): Card = cards.create(
        CardDraft(
            name = name,
            boundAccountId = bound.id,
            closingDay = closingDay,
            dueDay = dueDay,
            rewardRate = rewardRate?.let(RewardRate::parse),
            rewardAccountId = rewardAccount?.id,
            initialUnpaid = initialUnpaid,
        ),
    )

    fun expense(
        card: Card,
        amount: Long,
        date: CalendarDate,
        category: Category = food,
        note: String = "",
        currency: Currency = Currency.TWD,
        rate: String? = null,
        twdAmount: Long? = null,
    ): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, date, amount, bound.id, categoryId = category.id, note = note, cardId = card.id,
            consumptionCurrency = currency, rate = rate?.let(ExchangeRate::parse), twdAmount = twdAmount,
        ),
    )

    fun refund(
        card: Card,
        amount: Long,
        date: CalendarDate,
        note: String = "",
        currency: Currency = Currency.TWD,
        rate: String? = null,
        twdAmount: Long? = null,
    ): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.INCOME, date, amount, bound.id, categoryId = refunds.id, note = note, cardId = card.id,
            consumptionCurrency = currency, rate = rate?.let(ExchangeRate::parse), twdAmount = twdAmount,
        ),
    )

    /** A card expense that is written straight into the store, as one from another screen would be: the card may be archived. */
    fun recordBehindTheBack(card: Card, amount: Long, date: CalendarDate) {
        transactionRepository.save(
            Transaction(
                id = "behind-$amount", type = TransactionType.EXPENSE, date = date, amount = amount, accountId = bound.id,
                categoryId = food.id, createdOrder = 1_000 + amount, cardId = card.id,
            ),
        )
    }

    fun pay(card: Card, amount: Long, date: CalendarDate, note: String = ""): CardPayment =
        payments.add(card.id, CardPaymentDraft(amount, date, bound.id, note))

    fun archiveCard(card: Card) {
        cardRepository.save(cardRepository.get(card.id)!!.copy(archived = true))
    }

    fun restoreCard(card: Card) {
        cardRepository.save(cardRepository.get(card.id)!!.copy(archived = false))
    }

    fun archiveAccount(account: Account) {
        accountRepository.save(accountRepository.get(account.id)!!.copy(archived = true))
    }

    /** 卡A of 信用卡.md 計算範例 after its last row (today 2026/11/25, closing day 5, due day 20, initial unpaid 2,000). */
    fun cardAWithAllRows(): Card {
        val card = card()
        expense(card, 3_000, CalendarDate(2026, 10, 20))
        expense(card, 1_000, CalendarDate(2026, 11, 2), category = traffic)
        refund(card, 500, CalendarDate(2026, 11, 3))
        expense(card, 4_000, CalendarDate(2026, 11, 10))
        pay(card, 2_000, CalendarDate(2026, 11, 15))
        pay(card, 3_500, CalendarDate(2026, 11, 20))
        return card
    }
}

/**
 * The card page logic (信用卡-信用卡頁.md: 頁面操作, 純資料, 資料表格, 情境, 封存 Dialog; 信用卡.md 使用流程 steps 2 and 6;
 * decisions D-77, D-79, D-81). Each rule of the headings has its own test; the name says the rule.
 */
class CardPageModelTest {
    private val world = PageWorld()

    // ---- 載入 ----

    @Test
    fun enteringThePageShowsLoadingUntilTheLoadEnds() {
        val card = world.cardAWithAllRows()
        val page = world.page(card)

        val entered = page.open()
        val waiting = page.needsLoad
        val loaded = page.load()

        assertTrue(entered.loading)
        assertFalse(entered.hasContent)
        assertNull(entered.header)
        assertTrue(waiting)
        assertFalse(page.needsLoad)
        assertFalse(loaded.loading)
        assertTrue(loaded.hasContent)
        assertEquals("卡A", loaded.header?.name)
        assertNull(loaded.leave)
    }

    @Test
    fun theStateBeforeTheFirstOpenIsLoadingWithAReadWaiting() {
        val page = world.page(world.cardAWithAllRows())

        assertTrue(page.state.loading)
        assertFalse(page.state.hasContent)
        assertNull(page.state.header)
    }

    @Test
    fun aLoadWithoutAReadWaitingDoesNothing() {
        val page = world.loaded(world.cardAWithAllRows())
        world.cardRepository.failReads = true

        val state = page.load()

        assertTrue(state.hasContent)
        assertNull(state.leave)
        assertNull(state.message)
    }

    @Test
    fun aFailedReadOfTheCardLeavesThePageWithTheQueryFailure() {
        val card = world.cardAWithAllRows()
        val page = world.page(card)
        world.cardRepository.failReads = true

        page.open()
        val state = page.load()

        assertEquals("查詢失敗，請重新操作。", state.leave?.message)
        assertFalse(state.loading)
        assertFalse(state.hasContent)
    }

    @Test
    fun aFailedReadOfTheRecordsLeavesThePageWithTheQueryFailure() {
        val card = world.cardAWithAllRows()
        val page = world.page(card)
        world.transactionRepository.failReads = true

        page.open()
        val state = page.load()

        assertEquals("查詢失敗，請重新操作。", state.leave?.message)
    }

    @Test
    fun aFailedReadOfThePaymentsLeavesThePageWithTheQueryFailure() {
        val card = world.cardAWithAllRows()
        val page = world.page(card)
        world.paymentRepository.failReads = true

        page.open()
        val state = page.load()

        assertEquals("查詢失敗，請重新操作。", state.leave?.message)
    }

    @Test
    fun theCardCanBeOpenedAgainAfterAFailedRead() {
        val card = world.cardAWithAllRows()
        world.cardRepository.failReads = true
        val failed = world.page(card).also {
            it.open()
            it.load()
        }
        world.cardRepository.failReads = false

        val again = world.page(card).also {
            it.open()
            it.load()
        }

        assertEquals("查詢失敗，請重新操作。", failed.state.leave?.message)
        assertNull(again.state.leave)
        assertEquals("卡A", again.state.header?.name)
    }

    @Test
    fun aCancelledLoadIsNoFailureAndIsThrownAgain() {
        val page = world.page(world.cardAWithAllRows())
        world.cardRepository.cancelReads = true
        page.open()

        assertFailsWith<CancellationException> { page.load() }
    }

    // ---- 純資料 ----

    @Test
    fun cardAAfterItsLastRowShowsTheFourValuesOfTheExample() {
        val state = world.loaded(world.cardAWithAllRows()).state

        val header = assertNotNullHeader(state)
        assertEquals("未繳金額", header.amounts.unpaidLabel)
        assertEquals("NT$ 4,000", header.amounts.unpaidText)
        assertEquals("NT$ 0", header.amounts.currentDueText)
        assertEquals("NT$ 4,000", header.amounts.notYetBilledText)
        assertEquals("2026/12/20", header.nextDueText)
    }

    @Test
    fun theHeaderShowsTheNameAndTheBoundAccountNameWithoutATagForAnActiveCard() {
        val header = assertNotNullHeader(world.loaded(world.cardAWithAllRows()).state)

        assertEquals("卡A", header.name)
        assertEquals("玉山銀行活存帳戶", header.boundAccountName)
        assertNull(header.archivedTag)
        assertFalse(header.archived)
    }

    @Test
    fun anArchivedCardShowsTheTagArchived() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("已封存", header.archivedTag)
        assertTrue(header.archived)
    }

    @Test
    fun anUnpaidAmountOfZeroOrMoreHasTheLabelUnpaid() {
        val zero = world.card(name = "零", closingDay = null, dueDay = null, initialUnpaid = 0)
        val positive = world.card(name = "正", closingDay = null, dueDay = null, initialUnpaid = 1_234)

        val zeroHeader = assertNotNullHeader(world.loaded(zero).state)
        val positiveHeader = assertNotNullHeader(world.loaded(positive).state)

        assertEquals("未繳金額", zeroHeader.amounts.unpaidLabel)
        assertEquals("NT$ 0", zeroHeader.amounts.unpaidText)
        assertEquals("未繳金額", positiveHeader.amounts.unpaidLabel)
        assertEquals("NT$ 1,234", positiveHeader.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountBelowZeroHasTheLabelOverpaidAndThePositiveAmount() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 0)
        world.expense(card, 1_000, CalendarDate(2026, 11, 1))
        world.pay(card, 1_000, CalendarDate(2026, 11, 2))
        world.refund(card, 200, CalendarDate(2026, 11, 3))

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("溢繳", header.amounts.unpaidLabel)
        assertEquals("NT$ 200", header.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfExactlyMinusOneHasTheLabelOverpaidAndTheAmountOne() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 0)
        world.expense(card, 1_000, CalendarDate(2026, 11, 1))
        world.pay(card, 1_000, CalendarDate(2026, 11, 2))
        world.refund(card, 1, CalendarDate(2026, 11, 3))

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("溢繳", header.amounts.unpaidLabel)
        assertEquals("NT$ 1", header.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfExactlyOneHasTheLabelUnpaidAndTheAmountOne() {
        val card = world.card(name = "一", closingDay = null, dueDay = null, initialUnpaid = 1)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("未繳金額", header.amounts.unpaidLabel)
        assertEquals("NT$ 1", header.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfOneMillionOrMoreKeepsTheThousandsSeparator() {
        val card = world.card(name = "大", closingDay = null, dueDay = null, initialUnpaid = 1_234_567)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("NT$ 1,234,567", header.amounts.unpaidText)
    }

    @Test
    fun aCardWithoutAClosingDayShowsNeitherCurrentDueNorNotYetBilledNorTheNextDueDate() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 500)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("NT$ 500", header.amounts.unpaidText)
        assertNull(header.amounts.currentDueText)
        assertNull(header.amounts.notYetBilledText)
        assertNull(header.nextDueText)
    }

    @Test
    fun aCardWithAClosingDayButNoDueDayShowsADashAsTheNextDueDate() {
        val card = world.card(closingDay = 5, dueDay = null, initialUnpaid = 2_000)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("NT$ 2,000", header.amounts.currentDueText)
        assertEquals("NT$ 0", header.amounts.notYetBilledText)
        assertEquals("-", header.nextDueText)
    }

    @Test
    fun aNegativeNotYetBilledAmountIsWrittenWithTheMinusSignBeforeNtDollar() {
        val card = world.card(name = "卡C", closingDay = 5, dueDay = null, initialUnpaid = 0)
        world.expense(card, 3_200, CalendarDate(2026, 10, 18))
        world.refund(card, 1_200, CalendarDate(2026, 11, 12))

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals("NT$ 2,000", header.amounts.unpaidText)
        assertEquals("NT$ 3,200", header.amounts.currentDueText)
        assertEquals("-NT$ 1,200", header.amounts.notYetBilledText)
        assertEquals("-", header.nextDueText)
    }

    @Test
    fun theNextDueDateFollowsTheDateOfToday() {
        val card = world.card(closingDay = 5, dueDay = 20)
        world.today = CalendarDate(2026, 12, 20)
        val onTheDueDay = assertNotNullHeader(world.loaded(card).state)
        world.today = CalendarDate(2026, 12, 21)
        val afterTheDueDay = assertNotNullHeader(world.loaded(card).state)

        assertEquals("2026/12/20", onTheDueDay.nextDueText)
        assertEquals("2027/01/20", afterTheDueDay.nextDueText)
    }

    @Test
    fun theLabelsOfTheHeaderAreTheFieldNamesOfTheDocument() {
        assertEquals("名稱", CardPageTexts.NAME_LABEL)
        assertEquals("綁定帳戶", CardPageTexts.BOUND_ACCOUNT_LABEL)
        assertEquals("未繳金額", CardPageTexts.UNPAID_LABEL)
        assertEquals("溢繳", CardPageTexts.OVERPAID_LABEL)
        assertEquals("本期應繳", CardPageTexts.CURRENT_DUE_LABEL)
        assertEquals("未出帳", CardPageTexts.NOT_YET_BILLED_LABEL)
        assertEquals("下次繳款截止日", CardPageTexts.NEXT_DUE_LABEL)
        assertEquals("已封存", CardPageTexts.ARCHIVED_TAG)
    }

    // ---- 頁面操作 ----

    @Test
    fun anActiveCardShowsPayEditAndArchiveInThatOrder() {
        val header = assertNotNullHeader(world.loaded(world.cardAWithAllRows()).state)

        assertEquals(listOf(CardPageAction.PAY, CardPageAction.EDIT, CardPageAction.ARCHIVE), header.actions)
        assertEquals(listOf("繳款", "編輯", "封存"), header.actions.map { it.label })
        assertEquals(listOf(false, true, true), header.actions.map { it.isIcon })
    }

    @Test
    fun anArchivedCardShowsOnlyUnarchive() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)

        val header = assertNotNullHeader(world.loaded(card).state)

        assertEquals(listOf(CardPageAction.UNARCHIVE), header.actions)
        assertEquals("還原", CardPageAction.UNARCHIVE.label)
        assertTrue(CardPageAction.UNARCHIVE.isIcon)
    }

    @Test
    fun theBackIconHasTheTitleBack() {
        assertEquals("返回", CardPageTexts.BACK_TITLE)
    }

    // ---- 資料表格 ----

    @Test
    fun theTableOfCardAHasTheSixRowsOfTheDocumentInTheDesignOrder() {
        val state = world.loaded(world.cardAWithAllRows()).state

        val cells = state.rows.map {
            listOf(it.serialText, it.dateText, it.typeText, it.categoryText, it.amountText, it.noteText)
        }

        assertEquals(
            listOf(
                listOf("1", "2026/11/20", "繳款", "-", "NT$ 3,500", "-"),
                listOf("2", "2026/11/15", "繳款", "-", "NT$ 2,000", "-"),
                listOf("3", "2026/11/10", "消費", "餐飲", "NT$ 4,000", "-"),
                listOf("4", "2026/11/03", "刷退", "退款", "NT$ 500", "-"),
                listOf("5", "2026/11/02", "消費", "交通", "NT$ 1,000", "-"),
                listOf("6", "2026/10/20", "消費", "餐飲", "NT$ 3,000", "-"),
            ),
            cells,
        )
        assertNull(state.emptyText)
    }

    @Test
    fun theColumnsAreHashDateTypeCategoryAmountNote() {
        assertEquals(listOf("#", "日期", "類型", "分類", "金額", "備註"), CardPageTexts.COLUMNS)
    }

    @Test
    fun theTypesAreExpenseRefundAndPayment() {
        val card = world.card()
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.refund(card, 50, CalendarDate(2026, 11, 2))
        world.pay(card, 30, CalendarDate(2026, 11, 3))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("繳款", "刷退", "消費"), rows.map { it.typeText })
        assertEquals(listOf(CardRecordKind.PAYMENT, CardRecordKind.REFUND, CardRecordKind.EXPENSE), rows.map { it.kind })
        assertEquals("消費", CardPageTexts.EXPENSE)
        assertEquals("刷退", CardPageTexts.REFUND)
        assertEquals("繳款", CardPageTexts.PAYMENT)
    }

    @Test
    fun theSummaryLineOfARecordCardNamesTheCategoryAndTheNote() {
        assertEquals("分類 餐飲 · 備註 和朋友聚餐", CardPageTexts.summary("餐飲", "和朋友聚餐"))
        assertEquals("分類 - · 備註 -", CardPageTexts.summary(CardPageTexts.NO_VALUE, CardPageTexts.NO_VALUE))
    }

    @Test
    fun theSerialNumberStartsAtOneInTheSortedOrder() {
        val card = world.card()
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.expense(card, 200, CalendarDate(2026, 11, 3))
        world.expense(card, 300, CalendarDate(2026, 11, 2))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("1", "2", "3"), rows.map { it.serialText })
        assertEquals(listOf("NT$ 200", "NT$ 300", "NT$ 100"), rows.map { it.amountText })
    }

    @Test
    fun recordsOfTheSameDateComeInDescendingOrderOfCreation() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.expense(card, 111, date)
        world.expense(card, 222, date)
        world.expense(card, 333, date)

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 333", "NT$ 222", "NT$ 111"), rows.map { it.amountText })
    }

    @Test
    fun anEditDoesNotMoveARecordOfTheSameDateBecauseTheOrderOfCreationDecides() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        val first = world.expense(card, 111, date)
        world.expense(card, 222, date)
        // The edit gives the first record the latest save time; its order of creation stays the smallest.
        world.transactions.edit(
            first.id,
            TransactionDraft(
                TransactionType.EXPENSE, date, 111, world.bound.id, categoryId = world.food.id, note = "改過", cardId = card.id,
            ),
        )

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 222", "NT$ 111"), rows.map { it.amountText })
    }

    @Test
    fun anEditDoesNotMoveAPaymentOfTheSameDateBecauseTheOrderOfCreationDecides() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        val first = world.pay(card, 11, date)
        world.pay(card, 22, date)
        world.payments.edit(first.id, CardPaymentDraft(11, date, world.bound.id, "改過"))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 22", "NT$ 11"), rows.map { it.amountText })
    }

    @Test
    fun paymentsOfTheSameDateComeInDescendingOrderOfCreation() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.pay(card, 11, date)
        world.pay(card, 22, date)
        world.pay(card, 33, date)

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 33", "NT$ 22", "NT$ 11"), rows.map { it.amountText })
    }

    @Test
    fun theDateDecidesBeforeTheOrderOfCreationAcrossTheThreeTypes() {
        val card = world.card()
        // The record that was created first has the latest date, so it is on top.
        world.expense(card, 1_000, CalendarDate(2026, 11, 20))
        world.pay(card, 200, CalendarDate(2026, 11, 5))
        world.refund(card, 300, CalendarDate(2026, 11, 10))
        world.expense(card, 400, CalendarDate(2026, 11, 1))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 1,000", "NT$ 300", "NT$ 200", "NT$ 400"), rows.map { it.amountText })
    }

    @Test
    fun aRecordAndAPaymentOfTheSameDateComeInDescendingOrderOfAdding() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.expense(card, 1_000, date)
        world.expense(card, 2_000, date)
        world.pay(card, 70, date)
        world.expense(card, 3_000, date)

        val amounts = world.loaded(card).state.rows.map { it.amountText }

        // One add order runs over the records and the payments: the payment (3rd) is above the records added before it.
        assertEquals(listOf("NT$ 3,000", "NT$ 70", "NT$ 2,000", "NT$ 1,000"), amounts)
    }

    @Test
    fun aRecordAddedAfterAPaymentOfTheSameDateComesAboveThePaymentAndAPaymentAddedAfterARecordComesAboveTheRecord() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.pay(card, 70, date)
        world.expense(card, 1_000, date)
        world.refund(card, 300, date)
        world.pay(card, 80, date)

        val amounts = world.loaded(card).state.rows.map { it.amountText }

        assertEquals(listOf("NT$ 80", "NT$ 300", "NT$ 1,000", "NT$ 70"), amounts)
    }

    @Test
    fun anEditDoesNotMoveARecordOrAPaymentAcrossTheOtherKind() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        val record = world.expense(card, 1_000, date)
        val payment = world.pay(card, 70, date)
        world.transactions.edit(
            record.id,
            TransactionDraft(TransactionType.EXPENSE, date, 1_000, world.bound.id, categoryId = world.food.id, note = "改過", cardId = card.id),
        )
        world.payments.edit(payment.id, CardPaymentDraft(75, date, world.bound.id, "改過"))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf(CardRecordKind.PAYMENT, CardRecordKind.EXPENSE), rows.map { it.kind })
    }

    @Test
    fun whenTheOrdersOfAddingAreEqualAsInDataFromBeforeTheLaterSaveComesFirstAcrossTheTypes() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.paymentRepository.save(CardPayment("old-payment", card.id, 70, date, world.bound.id, "", createdOrder = 1, savedAt = 100))
        world.transactionRepository.save(
            Transaction(
                id = "old-record", type = TransactionType.EXPENSE, date = date, amount = 1_000, accountId = world.bound.id,
                categoryId = world.food.id, createdOrder = 1, savedAt = 200, cardId = card.id,
            ),
        )

        val rows = world.loaded(card).state.rows

        assertEquals(listOf(CardRecordKind.EXPENSE, CardRecordKind.PAYMENT), rows.map { it.kind })
    }

    @Test
    fun whenEverythingIsEqualAPaymentComesBeforeARecord() {
        val card = world.card()
        val date = CalendarDate(2026, 11, 10)
        world.paymentRepository.save(CardPayment("old-payment", card.id, 70, date, world.bound.id, "", createdOrder = 1, savedAt = 100))
        world.transactionRepository.save(
            Transaction(
                id = "old-record", type = TransactionType.EXPENSE, date = date, amount = 1_000, accountId = world.bound.id,
                categoryId = world.food.id, createdOrder = 1, savedAt = 100, cardId = card.id,
            ),
        )

        val rows = world.loaded(card).state.rows

        assertEquals(listOf(CardRecordKind.PAYMENT, CardRecordKind.EXPENSE), rows.map { it.kind })
    }

    @Test
    fun theCategoryNamesAreReadTheSameNumberOfTimesWhateverTheNumberOfRecords() {
        val card = world.card()
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.categoryRepository.reads = 0
        world.loaded(card)
        val readsForOneRecord = world.categoryRepository.reads

        for (amount in 1..5L) world.expense(card, amount, CalendarDate(2026, 11, 2), category = world.traffic)
        world.categoryRepository.reads = 0
        val rows = world.loaded(card).state.rows

        assertEquals(6, rows.size)
        assertEquals(listOf("交通", "交通", "交通", "交通", "交通", "餐飲"), rows.map { it.categoryText })
        assertTrue(readsForOneRecord >= 1)
        assertEquals(readsForOneRecord, world.categoryRepository.reads)
    }

    @Test
    fun theTableHoldsEveryMonthAndRecordsDatedAfterToday() {
        val card = world.card()
        world.expense(card, 1, CalendarDate(2025, 1, 15))
        world.expense(card, 2, CalendarDate(2026, 11, 25))
        world.expense(card, 3, CalendarDate(2027, 3, 1))
        world.pay(card, 4, CalendarDate(2026, 12, 31))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("2027/03/01", "2026/12/31", "2026/11/25", "2025/01/15"), rows.map { it.dateText })
    }

    @Test
    fun onlyTheRecordsAndPaymentsOfThisCardShow() {
        val card = world.card(name = "卡A")
        val other = world.card(name = "卡B")
        world.expense(card, 1_001, CalendarDate(2026, 11, 1))
        world.pay(card, 1_002, CalendarDate(2026, 11, 2))
        world.expense(other, 2_001, CalendarDate(2026, 11, 3))
        world.refund(other, 2_002, CalendarDate(2026, 11, 4))
        world.pay(other, 2_003, CalendarDate(2026, 11, 5))
        // A record of the account itself, not paid with a card.
        world.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 6), 3_001, world.bound.id, categoryId = world.food.id),
        )

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("NT$ 1,002", "NT$ 1,001"), rows.map { it.amountText })
    }

    @Test
    fun aRefundShowsAPositiveAmount() {
        val card = world.card()
        world.refund(card, 500, CalendarDate(2026, 11, 3))

        val row = world.loaded(card).state.rows.single()

        assertEquals("NT$ 500", row.amountText)
        assertNull(row.secondAmountText)
    }

    @Test
    fun aCardExpenseInTwdShowsOneLineOfAmount() {
        val card = world.card()
        world.expense(card, 2_570, CalendarDate(2026, 10, 18), category = world.traffic)

        val row = world.loaded(card).state.rows.single()

        assertEquals("NT$ 2,570", row.amountText)
        assertNull(row.secondAmountText)
    }

    @Test
    fun aForeignCardExpenseShowsTheForeignAmountFirstAndTheCreditedAmountSecond() {
        val card = world.card()
        world.expense(
            card, amount = 2_000, date = CalendarDate(2026, 10, 20), currency = Currency.USD, rate = "31.5", twdAmount = 630,
        )

        val row = world.loaded(card).state.rows.single()

        assertEquals("USD 20.00", row.amountText)
        assertEquals("NT$ 630", row.secondAmountText)
    }

    @Test
    fun aForeignCardRefundShowsTheForeignAmountFirstAndTheCreditedAmountSecond() {
        val card = world.card()
        world.refund(card, amount = 1_000, date = CalendarDate(2026, 10, 21), currency = Currency.USD, rate = "31.5", twdAmount = 315)

        val row = world.loaded(card).state.rows.single()

        assertEquals("USD 10.00", row.amountText)
        assertEquals("NT$ 315", row.secondAmountText)
    }

    @Test
    fun aForeignCardExpenseInAWholeNumberCurrencyShowsNoDecimals() {
        val card = world.card()
        world.expense(
            card, amount = 12_000, date = CalendarDate(2026, 10, 20), currency = Currency.JPY, rate = "0.21", twdAmount = 2_520,
        )

        val row = world.loaded(card).state.rows.single()

        assertEquals("JPY 12,000", row.amountText)
        assertEquals("NT$ 2,520", row.secondAmountText)
    }

    @Test
    fun theCategoryAndTheNoteShowTheirTextAndTheFullTextAsTooltip() {
        val card = world.card()
        world.expense(card, 100, CalendarDate(2026, 11, 1), category = world.traffic, note = "高鐵 台北到高雄 來回")

        val row = world.loaded(card).state.rows.single()

        assertEquals("交通", row.categoryText)
        assertEquals("交通", row.categoryTooltip)
        assertEquals("高鐵 台北到高雄 來回", row.noteText)
        assertEquals("高鐵 台北到高雄 來回", row.noteTooltip)
    }

    @Test
    fun aPaymentShowsADashAsItsCategoryAndItsNoteAsGiven() {
        val card = world.card()
        world.pay(card, 100, CalendarDate(2026, 11, 1), note = "十一月卡費")

        val row = world.loaded(card).state.rows.single()

        assertEquals("-", row.categoryText)
        assertEquals("十一月卡費", row.noteText)
    }

    @Test
    fun aRecordWithoutANoteShowsADash() {
        val card = world.card()
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.pay(card, 100, CalendarDate(2026, 11, 2))

        val rows = world.loaded(card).state.rows

        assertEquals(listOf("-", "-"), rows.map { it.noteText })
        assertEquals(listOf("-", "-"), rows.map { it.noteTooltip })
    }

    @Test
    fun withoutAnyRecordTheTableShowsTheEmptyText() {
        val card = world.card(closingDay = null, dueDay = null, initialUnpaid = 0)

        val state = world.loaded(card).state

        assertTrue(state.rows.isEmpty())
        assertEquals("尚無紀錄。", state.emptyText)
        assertEquals("尚無紀錄。", CardPageTexts.EMPTY)
    }

    @Test
    fun anArchivedCardKeepsItsRecordsAndPaymentsInTheTable() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)

        val rows = world.loaded(card).state.rows

        assertEquals(6, rows.size)
        assertEquals(listOf("繳款", "繳款", "消費", "刷退", "消費", "消費"), rows.map { it.typeText })
    }

    @Test
    fun aRecordRowAndAPaymentRowHaveDistinctKeys() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        val payment = world.pay(card, 100, CalendarDate(2026, 11, 1))

        val rows = world.loaded(card).state.rows

        assertEquals(2, rows.map { it.key }.toSet().size)
        assertEquals(setOf(record.id, payment.id), rows.map { it.id }.toSet())
    }

    // ---- 點擊紀錄列 ----

    @Test
    fun aTapOnAnExpenseRowOpensTheEditPageOfThatRecord() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        val page = world.loaded(card)

        val target = page.tapRow(page.state.rows.single().key)

        assertEquals(CardPageNavigation.Record(record.id), target)
    }

    @Test
    fun aTapOnARefundRowOpensTheEditPageOfThatRecord() {
        val card = world.card()
        val record = world.refund(card, 100, CalendarDate(2026, 11, 1))
        val page = world.loaded(card)

        val target = page.tapRow(page.state.rows.single().key)

        assertEquals(CardPageNavigation.Record(record.id), target)
    }

    @Test
    fun aTapOnAPaymentRowOpensTheEditPageOfThatPayment() {
        val card = world.card()
        val payment = world.pay(card, 100, CalendarDate(2026, 11, 1))
        val page = world.loaded(card)

        val target = page.tapRow(page.state.rows.single().key)

        assertEquals(CardPageNavigation.Payment(payment.id), target)
    }

    @Test
    fun aTapOnARowOfAnArchivedCardStillOpensTheRecordAndThePayment() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        val payment = world.pay(card, 100, CalendarDate(2026, 11, 2))
        world.archiveCard(card)
        val page = world.loaded(card)

        val targets = page.state.rows.map { page.tapRow(it.key) }

        assertEquals(listOf(CardPageNavigation.Payment(payment.id), CardPageNavigation.Record(record.id)), targets)
    }

    @Test
    fun aTapOnARowThatTheTableDoesNotHoldStaysOnThePageAndReloadsIt() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        val page = world.loaded(card)
        world.transactions.delete(record.id)

        val target = page.tapRow("record-none")

        assertNull(target)
        assertTrue(page.state.rows.isEmpty())
        assertEquals("尚無紀錄。", page.state.emptyText)
        assertNull(page.state.leave)
    }

    @Test
    fun aTapOnARowThatWasDeletedBehindThePageStillOpensTheFormThatHandlesTheMissingRecord() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        val page = world.loaded(card)
        world.transactions.delete(record.id)

        val target = page.tapRow(page.state.rows.single().key)

        assertEquals(CardPageNavigation.Record(record.id), target)
    }

    @Test
    fun afterAFailedOpenOfARowThePageReloadsAndShowsTheCurrentRows() {
        val card = world.card()
        val record = world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.pay(card, 50, CalendarDate(2026, 11, 2))
        val page = world.loaded(card)
        world.transactions.delete(record.id)

        val state = page.reloadAfterFailedOpen()

        assertEquals(listOf("繳款"), state.rows.map { it.typeText })
        assertFalse(state.loading)
        assertNull(state.leave)
    }

    @Test
    fun aFailedReloadAfterAFailedOpenLeavesThePageWithTheQueryFailure() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        world.transactionRepository.failReads = true

        val state = page.reloadAfterFailedOpen()

        assertEquals("查詢失敗，請重新操作。", state.leave?.message)
    }

    @Test
    fun aTapOnARowStartsNothingWhileThePageLoads() {
        val card = world.cardAWithAllRows()
        val page = world.page(card)
        page.open()

        assertFalse(page.acceptsTaps)
        assertNull(page.tapRow("record-whatever"))
        assertNull(page.tapPay())
        assertNull(page.tapEdit())
        assertNull(page.tapArchive())
        assertNull(page.state.archiveDialog)
    }

    // ---- 點擊繳款 ----

    @Test
    fun aTapOnPayOfAnActiveCardOpensTheNewPaymentPage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)

        val target = page.tapPay()

        assertEquals(CardPageNavigation.NewPayment, target)
        assertNull(page.state.message)
    }

    @Test
    fun aTapOnPayOfACardThatIsArchivedNowStaysReloadsAndShowsTheMessage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        world.archiveCard(card)

        val target = page.tapPay()

        assertNull(target)
        assertEquals("繳款失敗，此信用卡(卡A)已封存，無法繳款。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        // The reload shows the archived card: the tag and the action unarchive.
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
        assertEquals("已封存", page.state.header?.archivedTag)
    }

    @Test
    fun aFailedReadOnATapOnPayShowsTheQueryFailureAndStaysOnThePage() {
        val page = world.loaded(world.cardAWithAllRows())
        world.cardRepository.failReads = true

        val target = page.tapPay()

        assertNull(target)
        assertEquals("查詢失敗，請重新操作。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertNull(page.state.leave)
    }

    // ---- 點擊 edit icon ----

    @Test
    fun aTapOnEditOfAnActiveCardOpensTheEditPage() {
        val page = world.loaded(world.cardAWithAllRows())

        val target = page.tapEdit()

        assertEquals(CardPageNavigation.EditCard, target)
        assertNull(page.state.message)
    }

    @Test
    fun aTapOnEditOfACardThatIsArchivedNowStaysReloadsAndShowsTheMessage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        world.archiveCard(card)

        val target = page.tapEdit()

        assertNull(target)
        assertEquals("編輯失敗，此信用卡(卡A)已封存，無法編輯。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
    }

    @Test
    fun aFailedReadOnATapOnEditShowsTheQueryFailureAndStaysOnThePage() {
        val page = world.loaded(world.cardAWithAllRows())
        world.cardRepository.failReads = true

        val target = page.tapEdit()

        assertNull(target)
        assertEquals("查詢失敗，請重新操作。", page.state.message?.text)
    }

    // ---- 點擊 archive icon ----

    @Test
    fun aTapOnArchiveOfAnActiveCardOpensTheArchiveDialog() {
        val page = world.loaded(world.cardAWithAllRows())

        val target = page.tapArchive()

        assertNull(target)
        val dialog = page.state.archiveDialog
        assertEquals("卡A", dialog?.cardName)
        assertFalse(dialog?.saving == true)
        assertNull(dialog?.message)
        assertNull(page.state.message)
    }

    @Test
    fun aTapOnArchiveOfACardThatIsArchivedNowStaysReloadsAndShowsTheMessage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        world.archiveCard(card)

        page.tapArchive()

        assertNull(page.state.archiveDialog)
        assertEquals("封存失敗，此信用卡(卡A)已封存。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
    }

    @Test
    fun aFailedReadOnATapOnArchiveShowsTheQueryFailureAndOpensNoDialog() {
        val page = world.loaded(world.cardAWithAllRows())
        world.cardRepository.failReads = true

        page.tapArchive()

        assertNull(page.state.archiveDialog)
        assertEquals("查詢失敗，請重新操作。", page.state.message?.text)
    }

    // ---- 封存 Dialog ----

    @Test
    fun theArchiveDialogHasTheTitleTheBodyWithTheCardNameAndTheTwoButtons() {
        val page = world.loaded(world.cardAWithAllRows())
        page.tapArchive()

        val dialog = page.state.archiveDialog!!

        assertEquals("封存", dialog.title)
        assertEquals("是否確認封存此信用卡(卡A)？封存後不可編輯與繳款，也不能再用於新增紀錄，既有紀錄會保留。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
    }

    @Test
    fun cancelClosesTheArchiveDialogAndTheCardStaysActive() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()

        page.cancelArchive()

        assertNull(page.state.archiveDialog)
        assertFalse(world.cards.get(card.id)!!.archived)
        assertNull(page.state.message)
    }

    @Test
    fun whileTheArchiveDialogIsOpenNoOtherTapStartsAnything() {
        val page = world.loaded(world.cardAWithAllRows())
        page.tapArchive()

        assertFalse(page.acceptsTaps)
        assertNull(page.tapPay())
        assertNull(page.tapEdit())
        assertNull(page.tapRow(page.state.rows.first().key))
        page.tapArchive()
        assertFalse(page.beginRestore())
        assertEquals("卡A", page.state.archiveDialog?.cardName)
    }

    @Test
    fun aConfirmedArchiveClosesTheDialogArchivesTheCardAndReloadsThePage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()

        assertTrue(page.beginArchive())
        page.confirmArchive()

        assertNull(page.state.archiveDialog)
        assertTrue(world.cards.get(card.id)!!.archived)
        assertEquals("封存成功，此信用卡(卡A)已封存。", page.state.message?.text)
        assertFalse(page.state.message?.isError == true)
        assertEquals("已封存", page.state.header?.archivedTag)
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
        assertEquals(6, page.state.rows.size)
    }

    @Test
    fun theArchiveReloadsThePageSoARecordAddedBehindItShows() {
        val card = world.card()
        val page = world.loaded(card)
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        page.tapArchive()

        page.beginArchive()
        page.confirmArchive()

        assertEquals(1, page.state.rows.size)
    }

    @Test
    fun scenarioArchiveRow1TheCardIsArchivedAlreadyClosesTheDialogReloadsAndShowsTheError() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        world.archiveCard(card)

        page.beginArchive()
        page.confirmArchive()

        assertNull(page.state.archiveDialog)
        assertEquals("封存失敗，此信用卡(卡A)已封存。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
    }

    @Test
    fun scenarioArchiveRow2AFailedWriteKeepsTheDialogOpenAndEndsTheMask() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        world.cardRepository.failSaves = true

        page.beginArchive()
        page.confirmArchive()

        val dialog = page.state.archiveDialog!!
        assertFalse(dialog.saving)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
        assertEquals("封存失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message?.isError == true)
        assertFalse(world.cards.get(card.id)!!.archived)
    }

    @Test
    fun aFailedWriteOfTheArchiveCanBeTriedAgainAndThenSucceeds() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        world.cardRepository.failSaves = true
        page.beginArchive()
        page.confirmArchive()
        world.cardRepository.failSaves = false

        assertTrue(page.beginArchive())
        page.confirmArchive()

        assertNull(page.state.archiveDialog)
        assertTrue(world.cards.get(card.id)!!.archived)
        assertEquals("封存成功，此信用卡(卡A)已封存。", page.state.message?.text)
    }

    @Test
    fun scenarioArchiveRow3AnActiveCardIsArchivedWithTheSuccessMessage() {
        val card = world.card(name = "玉山 Pi")
        val page = world.loaded(card)
        page.tapArchive()

        page.beginArchive()
        page.confirmArchive()

        assertEquals("封存成功，此信用卡(玉山 Pi)已封存。", page.state.message?.text)
    }

    @Test
    fun aCardThatTheStoreHasLostGivesTheWriteFailureAndKeepsTheDialogOpen() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        world.cardRepository.lost = true

        page.beginArchive()
        page.confirmArchive()

        val dialog = page.state.archiveDialog!!
        assertFalse(dialog.saving)
        assertEquals("封存失敗，請重新操作。", dialog.message?.text)
    }

    @Test
    fun aCardThatTheStoreHasLostGivesTheRestoreFailureAndEndsTheMask() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        world.cardRepository.lost = true

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertEquals("還原失敗，請重新操作。", page.state.message?.text)
    }

    @Test
    fun aTapOnPayOfACardThatTheStoreHasLostLeavesThePageWithTheQueryFailure() {
        val page = world.loaded(world.cardAWithAllRows())
        world.cardRepository.lost = true

        val target = page.tapPay()

        assertNull(target)
        assertEquals("查詢失敗，請重新操作。", page.state.leave?.message)
    }

    @Test
    fun theArchivedCardCheckComesBeforeTheWriteSoAFailingStoreStillGivesTheArchivedMessage() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        world.archiveCard(card)
        world.cardRepository.failSaves = true

        page.beginArchive()
        page.confirmArchive()

        assertNull(page.state.archiveDialog)
        assertEquals("封存失敗，此信用卡(卡A)已封存。", page.state.message?.text)
    }

    @Test
    fun whileTheArchiveWriteRunsTheMaskCoversTheDialogAndTheButtonsTakeNoTap() {
        val page = world.loaded(world.cardAWithAllRows())
        page.tapArchive()

        val started = page.beginArchive()

        assertTrue(started)
        val dialog = page.state.archiveDialog!!
        assertTrue(dialog.saving)
        assertEquals(DialogButtonLook.BUSY, dialog.buttonLook)
        assertFalse(dialog.buttonLook.takesTap)
    }

    @Test
    fun aSecondTapOnConfirmWhileTheArchiveRunsStartsNothing() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        page.beginArchive()

        val second = page.beginArchive()
        page.cancelArchive()

        assertFalse(second)
        assertTrue(page.state.archiveDialog?.saving == true)
        assertFalse(world.cards.get(card.id)!!.archived)
    }

    @Test
    fun aConfirmWithoutABeginWritesNothing() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()

        page.confirmArchive()

        assertFalse(world.cards.get(card.id)!!.archived)
        assertEquals("卡A", page.state.archiveDialog?.cardName)
    }

    @Test
    fun beginArchiveWithoutAnOpenDialogStartsNothing() {
        val page = world.loaded(world.cardAWithAllRows())

        assertFalse(page.beginArchive())
    }

    @Test
    fun aCancelledWriteOfTheArchiveIsNoFailureAndIsThrownAgain() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        page.tapArchive()
        page.beginArchive()
        world.cardRepository.cancelReads = true

        assertFailsWith<CancellationException> { page.confirmArchive() }
    }

    @Test
    fun theSameMessageTextShowsAgainWithANewSerialNumber() {
        val card = world.cardAWithAllRows()
        val page = world.loaded(card)
        world.archiveCard(card)
        page.tapPay()
        val first = page.state.message
        page.tapPay()
        val second = page.state.message

        assertEquals(first?.text, second?.text)
        assertNotEquals(first?.serial, second?.serial)
    }

    // ---- 點擊 unarchive icon ----

    @Test
    fun theRestoreStartsOnlyOnAnArchivedCard() {
        val active = world.loaded(world.cardAWithAllRows())

        assertFalse(active.beginRestore())
        assertFalse(active.state.restoring)
    }

    @Test
    fun whileTheRestoreRunsTheMaskCoversThePageAndNoTapStartsAnything() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)

        val started = page.beginRestore()

        assertTrue(started)
        assertTrue(page.state.restoring)
        assertFalse(page.acceptsTaps)
        assertNull(page.tapRow(page.state.rows.first().key))
        assertNull(page.tapPay())
        assertNull(page.tapEdit())
        assertNull(page.tapArchive())
        assertNull(page.state.archiveDialog)
        assertFalse(page.beginRestore())
        assertTrue(page.state.restoring)
    }

    @Test
    fun aRestoreWithoutABeginWritesNothing() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)

        page.restore()

        assertTrue(world.cards.get(card.id)!!.archived)
        assertNull(page.state.message)
    }

    @Test
    fun scenarioRestoreRow5AnArchivedCardWithActiveAccountsIsRestoredAndThePageReloads() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertFalse(world.cards.get(card.id)!!.archived)
        assertEquals("還原成功，此信用卡(卡A)已還原。", page.state.message?.text)
        assertFalse(page.state.message?.isError == true)
        assertNull(page.state.header?.archivedTag)
        assertEquals(listOf(CardPageAction.PAY, CardPageAction.EDIT, CardPageAction.ARCHIVE), page.state.header?.actions)
    }

    @Test
    fun scenarioRestoreRow1TheCardIsActiveAlreadyEndsTheMaskReloadsAndShowsTheError() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        world.restoreCard(card)
        world.expense(card, 100, CalendarDate(2026, 11, 1))

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertEquals("還原失敗，此信用卡(卡A)已是使用中。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        // The reload shows the active card and the record that came in behind the page.
        assertEquals(listOf(CardPageAction.PAY, CardPageAction.EDIT, CardPageAction.ARCHIVE), page.state.header?.actions)
        assertEquals(7, page.state.rows.size)
    }

    @Test
    fun scenarioRestoreRow2TheBoundAccountIsArchivedEndsTheMaskStaysWithoutReloadAndNamesTheAccount() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        world.archiveAccount(world.bound)
        world.recordBehindTheBack(card, 100, CalendarDate(2026, 11, 1))

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertEquals("還原失敗，此信用卡的綁定帳戶(玉山銀行活存帳戶)已封存，請先還原該帳戶。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertTrue(world.cards.get(card.id)!!.archived)
        assertEquals(listOf(CardPageAction.UNARCHIVE), page.state.header?.actions)
        // No reload: the record that came in behind the page does not show.
        assertEquals(6, page.state.rows.size)
    }

    @Test
    fun scenarioRestoreRow3TheRewardAccountIsArchivedEndsTheMaskStaysWithoutReloadAndNamesTheAccount() {
        val rewardAccount = world.accounts.create("回饋戶", AccountType.CURRENT, 0)
        // A card expense with a reward posts the reward as an income record of the fixed category 回饋.
        world.categories.ensureFixedCategories()
        val card = world.card(rewardRate = "1.5", rewardAccount = rewardAccount)
        world.expense(card, 100, CalendarDate(2026, 11, 1))
        world.archiveCard(card)
        val page = world.loaded(card)
        world.archiveAccount(rewardAccount)
        world.recordBehindTheBack(card, 200, CalendarDate(2026, 11, 2))

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertEquals("還原失敗，此信用卡的回饋帳戶(回饋戶)已封存，請先還原該帳戶。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertTrue(world.cards.get(card.id)!!.archived)
        assertEquals(1, page.state.rows.size)
    }

    @Test
    fun scenarioRestoreRow4AFailedWriteEndsTheMaskStaysAndCanBeTriedAgain() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        world.cardRepository.failSaves = true
        world.recordBehindTheBack(card, 100, CalendarDate(2026, 11, 1))

        page.beginRestore()
        page.restore()

        assertFalse(page.state.restoring)
        assertEquals("還原失敗，請重新操作。", page.state.message?.text)
        assertTrue(page.state.message?.isError == true)
        assertTrue(world.cards.get(card.id)!!.archived)
        // No reload (row 4 does not say 重新載入): the record that came in behind the page does not show.
        assertEquals(6, page.state.rows.size)
        world.cardRepository.failSaves = false

        assertTrue(page.beginRestore())
        page.restore()

        assertEquals("還原成功，此信用卡(卡A)已還原。", page.state.message?.text)
        assertFalse(world.cards.get(card.id)!!.archived)
    }

    @Test
    fun theRestoreChecksTheActiveCardFirstThenTheBoundAccountThenTheRewardAccount() {
        val rewardAccount = world.accounts.create("回饋戶", AccountType.CURRENT, 0)
        val card = world.card(rewardRate = "1.5", rewardAccount = rewardAccount)
        world.archiveCard(card)
        val page = world.loaded(card)
        world.archiveAccount(world.bound)
        world.archiveAccount(rewardAccount)

        page.beginRestore()
        page.restore()
        val bothArchived = page.state.message?.text

        world.restoreCard(card)
        page.beginRestore()
        page.restore()
        val activeAndAccountsArchived = page.state.message?.text

        assertEquals("還原失敗，此信用卡的綁定帳戶(玉山銀行活存帳戶)已封存，請先還原該帳戶。", bothArchived)
        assertEquals("還原失敗，此信用卡(卡A)已是使用中。", activeAndAccountsArchived)
    }

    @Test
    fun aCancelledWriteOfTheRestoreIsNoFailureAndIsThrownAgain() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        page.beginRestore()
        world.cardRepository.cancelReads = true

        assertFailsWith<CancellationException> { page.restore() }
    }

    @Test
    fun afterTheRestoreFailedTheMessageSerialGrowsOnEachNewMessage() {
        val card = world.cardAWithAllRows()
        world.archiveCard(card)
        val page = world.loaded(card)
        world.cardRepository.failSaves = true
        page.beginRestore()
        page.restore()
        val first = page.state.message
        page.beginRestore()
        page.restore()
        val second = page.state.message

        assertEquals(first?.text, second?.text)
        assertTrue(second!!.serial > first!!.serial)
    }

    // ---- helper ----

    private fun assertNotNullHeader(state: CardPageState): CardPageHeader =
        requireNotNull(state.header) { "the page shows no header" }
}
