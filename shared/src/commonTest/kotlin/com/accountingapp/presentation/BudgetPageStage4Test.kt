package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardRecordWorld
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the budget page shows for the stage-4 rules (預算管理.md 計算規則, 跨功能; 預算管理-預算.md 帳戶預算, 分類預算, 情境):
 * the second calculation example of 2026/11 as texts, the fixed expense categories 手續費 and 對帳調整 as rows with 不設限,
 * no row for a points account, and the set budget dialog of a fixed category. The screen only draws these texts.
 */
class BudgetPageStage4Test {
    private val world = CardRecordWorld()
    private val budgets = BudgetService(InMemoryBudgetRepository(), world.accounts, world.categories, world.transactionRepository)
    private val nov = YearMonth(2026, 11)
    private val model = BudgetPageModel(budgets, today = { CalendarDate(2026, 11, 21) })

    init {
        world.categories.ensureFixedCategories()
    }

    private fun fixed(name: String): Category = world.categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == name }

    private fun BudgetRowItem.texts() = listOf(name, budgetText, usedText, remainingText)

    private fun buildSecondExample() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val yushan = world.card(bank, "玉山")
        budgets.setAmount(BudgetTarget.account(cash.id), nov, 5_000)
        budgets.setAmount(BudgetTarget.account(bank.id), nov, 10_000)
        budgets.setAmount(BudgetTarget.category(world.food.id), nov, 8_000)
        budgets.setAmount(BudgetTarget.category(fixed("手續費").id), nov, 100)
        budgets.setAmount(BudgetTarget.category(fixed("對帳調整").id), nov, 1_000)
        world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15),
        )
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 8), 1_800, bank.id, categoryId = world.food.id, cardId = yushan.id,
            ),
        )
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 12), 1_000, bank.id, categoryId = world.food.id, cardId = yushan.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
            ),
        )
        world.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 30), 40, cash.id, categoryId = fixed("對帳調整").id),
        )
        world.payments.add(yushan.id, CardPaymentDraft(2_115, CalendarDate(2026, 12, 5), bank.id))
    }

    // ---- the second example as the texts of the page ----

    @Test
    fun theAccountRowsOfTheSecondExampleShowTheBudgetUsedAndRemaining() {
        buildSecondExample()

        val state = model.load()

        assertEquals(
            listOf(listOf("現金", "5,000", "55", "4,945"), listOf("銀行", "10,000", "2,115", "7,885")),
            state.accounts.map { it.texts() },
        )
        assertEquals(listOf(false, false), state.accounts.map { it.overspent })
    }

    @Test
    fun theCategoryRowsOfTheSecondExampleShowTheFixedCategoriesFirstWithTheirUsedAmounts() {
        buildSecondExample()

        val state = model.load()

        assertEquals(
            listOf(
                listOf("手續費", "100", "15", "85"),
                listOf("對帳調整", "1,000", "40", "960"),
                listOf("餐飲", "8,000", "2,115", "5,885"),
            ),
            state.categories.map { it.texts() },
        )
        assertEquals(listOf(false, false, false), state.categories.map { it.overspent })
        assertNull(state.accountsEmptyText)
        assertNull(state.categoriesEmptyText)
        assertNull(state.message)
    }

    @Test
    fun theProgressOfTheFixedCategoryRowsIsTheirUsedShareOfTheBudget() {
        buildSecondExample()

        val state = model.load()

        assertEquals(15f / 100f, state.categories.first { it.name == "手續費" }.progress)
        assertEquals(40f / 1_000f, state.categories.first { it.name == "對帳調整" }.progress)
    }

    @Test
    fun thePaymentOfDecemberIsInNoRowOfDecemberAndTheFeeOfNovemberIsNotInDecember() {
        buildSecondExample()
        model.load()

        model.nextMonth()
        val december = model.load()

        assertEquals("2026/12", december.monthText)
        assertEquals(listOf("0", "0"), december.accounts.map { it.usedText })
        assertEquals(listOf("0", "0", "0"), december.categories.map { it.usedText })
    }

    // ---- 手續費 and 對帳調整 without a budget ----

    @Test
    fun theFeeAndAdjustmentRowsShowNoLimitUsedZeroAndADashWhenTheyHaveNoBudget() {
        val state = model.load()

        assertEquals(
            listOf(listOf("手續費", "不設限", "0", "-"), listOf("對帳調整", "不設限", "0", "-")),
            state.categories.take(2).map { it.texts() },
        )
        assertEquals(listOf(null, null), state.categories.take(2).map { it.progress })
        assertEquals(listOf(false, false), state.categories.take(2).map { it.overspent })
    }

    @Test
    fun aFixedCategoryWithoutBudgetShowsItsUsedAmountAndADash() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15),
        )

        val state = model.load()

        assertEquals(listOf("手續費", "不設限", "15", "-"), state.categories.first().texts())
    }

    @Test
    fun anOverspentFeeRowShowsTheWarningText() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        budgets.setAmount(BudgetTarget.category(fixed("手續費").id), nov, 10)
        world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15),
        )

        val row = model.load().categories.first()

        assertEquals(listOf("手續費", "10", "15", "超支 5"), row.texts())
        assertTrue(row.overspent)
        assertEquals(1f, row.progress)
    }

    // ---- 點數帳戶 ----

    @Test
    fun aPointsAccountIsNotARowOfThePage() {
        val cash = world.cash("現金", 0)
        world.points("點數")

        val state = model.load()

        assertEquals(listOf(cash.id), state.accounts.map { it.id })
        assertNull(state.accountsEmptyText)
    }

    @Test
    fun withOnlyAPointsAccountTheAccountTableShowsNoDataAndTheCategoryTableStillHasTheFixedRows() {
        world.points("點數")

        val state = model.load()

        assertTrue(state.accounts.isEmpty())
        assertEquals("查無資料", state.accountsEmptyText)
        assertEquals(listOf("手續費", "對帳調整", "餐飲"), state.categories.map { it.name })
        assertNull(state.categoriesEmptyText)
    }

    // ---- the first open of a new app ----

    @Test
    fun atTheFirstOpenTheAccountTableShowsNoDataAndTheCategoryTableListsTheFixedAndTheDefaultCategories() {
        val categories = CategoryService(InMemoryCategoryRepository())
        categories.seedDefaultsIfEmpty()
        categories.ensureFixedCategories()
        val accounts = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val fresh = BudgetPageModel(
            BudgetService(InMemoryBudgetRepository(), accounts, categories, InMemoryTransactionRepository()),
            today = { CalendarDate(2026, 11, 21) },
        )

        val loading = fresh.open()
        val state = fresh.load()

        assertTrue(loading.loading)
        assertFalse(state.loading)
        assertTrue(state.accounts.isEmpty())
        assertEquals("查無資料", state.accountsEmptyText)
        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他"), state.categories.map { it.name })
        assertTrue(state.categories.all { it.budgetText == "不設限" && it.usedText == "0" && it.remainingText == "-" })
        assertNull(state.categoriesEmptyText)
        assertNull(state.message)
    }

    // ---- the set budget dialog of a fixed category ----

    @Test
    fun aTapOnTheFeeRowOpensTheDialogWithTheNameTheMonthAndNoLimit() {
        val fee = fixed("手續費")
        model.load()

        val result = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(fee.id))

        assertEquals("手續費（2026/11）", result.dialog.subjectText)
        assertEquals("-", result.dialog.defaultText)
        assertEquals("", result.dialog.amountText)
        assertTrue(result.dialog.hasNoBudget)
    }

    @Test
    fun savingABudgetOfTheFeeRowClosesTheDialogAndTheReloadedRowShowsTheAmountAndTheUsedFee() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15),
        )
        val fee = fixed("手續費")
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(fee.id)).dialog

        val result = assertIs<BudgetSaveResult.Closed>(model.saveAmount(dialog, "100"))
        val reloaded = model.load()

        assertEquals(ActionOutcome.Success("設定成功，此對象(手續費)的預算已更新。"), result.outcome)
        assertEquals(listOf("手續費", "100", "15", "85"), reloaded.categories.first().texts())
        assertEquals(result.outcome, reloaded.message)
        assertNull(model.dialogState)
    }

    @Test
    fun settingTheAdjustmentRowToUnlimitedClosesTheDialogAndShowsNoLimit() {
        val adjustment = fixed("對帳調整")
        budgets.setAmount(BudgetTarget.category(adjustment.id), nov, 1_000)
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(adjustment.id)).dialog

        val result = assertIs<BudgetSaveResult.Closed>(model.saveUnlimited(dialog))
        val reloaded = model.load()

        assertEquals(ActionOutcome.Success("設定成功，此對象(對帳調整)的預算已更新。"), result.outcome)
        assertEquals(listOf("對帳調整", "不設限", "0", "-"), reloaded.categories[1].texts())
    }

    // ---- a catch-up reload asked while an action of the page runs ----

    @Test
    fun aReloadAskedWhileATapRunsIsTakenOnceAndTheDialogHoldsItUntilTheCancelReadsTheRecordOfTheCatchUp() {
        buildSecondExample()
        model.load()
        val adjustment = fixed("對帳調整")
        model.askReload()
        assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(adjustment.id))
        world.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 20), 60, world.cash("零用金", 0).id, categoryId = adjustment.id),
        )

        assertTrue(model.takeWaitingReload(), "the reload waits until the tap ends")
        assertFalse(model.takeWaitingReload(), "it is taken once")
        assertNull(model.reloadAfterCatchUp(), "the open dialog keeps its input")
        val loading = model.cancelDialog()
        val reloaded = model.load()

        assertTrue(loading?.loading == true, "the cancel loads the page again")
        assertEquals(listOf("對帳調整", "1,000", "100", "900"), reloaded.categories.first { it.name == "對帳調整" }.texts())
    }

    @Test
    fun manyReloadsAskedWhileAnActionRunsGiveOneReload() {
        model.askReload()
        model.askReload()

        assertTrue(model.takeWaitingReload())
        assertFalse(model.takeWaitingReload())
    }

    @Test
    fun noReloadWaitsWhenNoneWasAsked() {
        assertFalse(model.takeWaitingReload())
    }

    @Test
    fun theDialogOfARowWithABudgetStartsWithTheAmountInEffect() {
        val adjustment = fixed("對帳調整")
        budgets.setAmount(BudgetTarget.category(adjustment.id), nov, 1_000)
        model.load()

        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(adjustment.id)).dialog

        assertEquals("1000", dialog.amountText)
        assertEquals("1,000", dialog.defaultText)
        assertFalse(dialog.hasNoBudget)
    }
}
