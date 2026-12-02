package com.accountingapp.presentation

import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The account and category options of the record form in stage 4 (收支紀錄.md 可選的帳戶與分類, 收支分類.md 固定分類,
 * 帳戶管理.md 點數帳戶): a points account is not offered, and the fixed categories come first.
 */
class RecordFormOptionsStage4Test {
    private val f = CardFormFixture()

    private fun base() = TransactionFormModel(f.transactions, f.accounts, f.categories, f.balances)

    // ---- 點數帳戶 ----

    @Test
    fun theAccountOptionsOfAnExpenseDoNotHoldAPointsAccount() {
        f.current("活存")
        f.cash("現金")
        f.points("點數")
        val m = f.opened()

        assertEquals(listOf("活存", "現金"), m.view().accountOptions.map { it.label })
    }

    @Test
    fun theAccountOptionsOfAnIncomeAndOfATransferDoNotHoldAPointsAccount() {
        val checking = f.current("活存")
        f.cash("現金")
        f.points("點數")
        val m = f.opened()

        m.setType(TransactionType.INCOME)
        assertEquals(listOf("活存", "現金"), m.view().accountOptions.map { it.label })

        m.setType(TransactionType.TRANSFER)
        assertEquals(listOf("活存", "現金"), m.view().accountOptions.map { it.label })
        m.selectAccount(checking.id)
        assertEquals(listOf("現金"), m.view().toAccountOptions.map { it.label })
    }

    @Test
    fun aPointsAccountCannotBeChosenWithTheSelectCall() {
        val points = f.points("點數")
        f.current("活存")
        val m = f.opened()

        m.selectAccount(points.id)

        assertNull(m.view().form.accountId)
    }

    @Test
    fun aPointsAccountOfThePointsAccountsListIsNotAnOptionOfTheStageOneLogicEither() {
        val checking = f.current("活存")
        f.cash("現金")
        f.points("點數")
        val form = TransactionFormModel(f.transactions, f.accounts, f.categories, f.balances)

        assertEquals(listOf("活存", "現金"), form.accountOptions().map { it.name })
        assertEquals(listOf("現金"), form.toAccountOptions(TransactionForm.empty(f.today).copy(accountId = checking.id)).map { it.name })
    }

    @Test
    fun onlyAPointsAccountCountsAsNoAccountAndShowsTheHintAndTheLink() {
        f.points("點數")
        val m = f.opened()

        val view = m.view()

        assertEquals("尚無可用帳戶，請先新增帳戶。", view.noAccountsHint)
        assertEquals(FieldLook.Dimmed, view.accountLook)
        assertTrue(view.accountOptions.isEmpty())
        assertFalse(view.canSave)
        assertEquals(FormLink.ToAddAccount, m.tapAddAccountLink())
    }

    @Test
    fun aTransferWithOneActiveAccountAndAPointsAccountShowsTheHintToo() {
        f.current("活存")
        f.points("點數")
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)

        assertEquals("尚無可用帳戶，請先新增帳戶。", m.view().noAccountsHint)
        assertFalse(m.view().canSave)
    }

    @Test
    fun anActiveAccountBesideAPointsAccountShowsNoHintForAnExpense() {
        f.current("活存")
        f.points("點數")

        assertNull(f.opened().view().noAccountsHint)
    }

    @Test
    fun theAccountOptionsOfAnEditAreTheSameAndAnArchivedAccountOfTheRecordStays() {
        val checking = f.current("活存")
        val cash = f.cash("現金")
        f.points("點數")
        val record = f.add(
            TransactionDraft(TransactionType.EXPENSE, f.today, 100, cash.id, categoryId = f.food.id),
        )
        f.accountRepo.save(f.accountRepo.get(cash.id)!!.copy(archived = true))
        val m = f.opened(record.id)

        assertEquals(listOf("活存", "現金"), m.view().accountOptions.map { it.label })
        m.selectAccount(checking.id)
        assertEquals(listOf("活存"), m.view().accountOptions.map { it.label })
    }

    // ---- 分類選項 ----

    @Test
    fun theExpenseCategoryOptionsStartWithTheFixedCategoriesInTheOrderOfTheDocumentThenTheOthersByCreation() {
        f.categories.add(CategoryType.EXPENSE, "交通")
        f.categories.ensureFixedCategories()
        f.categories.add(CategoryType.EXPENSE, "購物")
        val m = f.opened()

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通", "購物"), m.view().categoryOptions.map { it.label })
    }

    @Test
    fun theIncomeCategoryOptionsStartWithTheFixedCategoriesInTheOrderOfTheDocumentThenTheOthersByCreation() {
        f.categories.add(CategoryType.INCOME, "獎金")
        f.categories.ensureFixedCategories()
        f.categories.add(CategoryType.INCOME, "利息")
        val m = f.opened()
        m.setType(TransactionType.INCOME)

        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "獎金", "利息"), m.view().categoryOptions.map { it.label })
    }

    @Test
    fun anExistingCategoryOfAFixedNameBecomesTheFixedOneAndStaysInTheFixedPlace() {
        // A category of a fixed name that an earlier version of the app saved: it becomes the fixed category and keeps its creation order.
        f.categoryRepo.save(Category("category-old-fee", CategoryType.EXPENSE, "手續費", createdOrder = 3))
        f.categories.add(CategoryType.EXPENSE, "交通")
        f.categories.ensureFixedCategories()
        val m = f.opened()

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), m.view().categoryOptions.map { it.label })
    }

    @Test
    fun anOldCategoryOfTheLaterFixedNameStillComesAfterTheEarlierFixedCategory() {
        // 對帳調整 was saved before 手續費 exists, so its creation order is lower; the fixed order still puts 手續費 first.
        f.categoryRepo.save(Category("category-old-adj", CategoryType.EXPENSE, "對帳調整", createdOrder = 3))
        f.categories.ensureFixedCategories()
        val m = f.opened()

        assertEquals(listOf("手續費", "對帳調整", "餐飲"), m.view().categoryOptions.map { it.label })
    }

    @Test
    fun theStageOneLogicListsTheFixedCategoriesFirstToo() {
        f.categories.add(CategoryType.EXPENSE, "交通")
        f.categories.ensureFixedCategories()

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), base().categoryOptions(TransactionType.EXPENSE).map { it.name })
        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資"), base().categoryOptions(TransactionType.INCOME).map { it.name })
    }

    @Test
    fun aDisabledCategoryOfTheEditedRecordStaysAtItsPlaceByCreationOrderAndTheFixedOnesStayFirst() {
        val old = f.categories.add(CategoryType.EXPENSE, "舊分類")
        f.categories.add(CategoryType.EXPENSE, "交通")
        f.categories.ensureFixedCategories()
        val record = f.add(
            TransactionDraft(TransactionType.EXPENSE, f.today, 100, f.current().id, categoryId = old.id),
        )
        f.categories.disable(old.id)
        val m = f.opened(record.id)

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "舊分類", "交通"), m.view().categoryOptions.map { it.label })
        m.selectCategory(f.food.id)
        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), m.view().categoryOptions.map { it.label })
    }

    // ---- 固定分類是手動紀錄的選項 ----

    @Test
    fun aManualExpenseCanUseTheFixedCategoryFeeAndTheFixedCategoryReconciliationAdjustment() {
        f.categories.ensureFixedCategories()
        val checking = f.current()
        listOf("手續費", "對帳調整").forEach { name ->
            val m = f.opened()
            m.selectAccount(checking.id)
            m.setAmount("30")
            m.selectCategory(m.view().categoryOptions.first { it.label == name }.id)

            assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m), name)
        }
        assertEquals(
            listOf("手續費", "對帳調整"),
            f.transactionRepo.getAll().map { f.categories.get(requireNotNull(it.categoryId))!!.name },
        )
    }

    @Test
    fun aManualIncomeCanUseTheFixedCategoryCardRewardAndTheFixedCategoryReconciliationAdjustment() {
        f.categories.ensureFixedCategories()
        val checking = f.current()
        listOf("信用卡回饋", "對帳調整").forEach { name ->
            val m = f.opened()
            m.setType(TransactionType.INCOME)
            m.selectAccount(checking.id)
            m.setAmount("30")
            m.selectCategory(m.view().categoryOptions.first { it.label == name }.id)

            assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m), name)
        }
        assertEquals(
            listOf("信用卡回饋", "對帳調整"),
            f.transactionRepo.getAll().map { f.categories.get(requireNotNull(it.categoryId))!!.name },
        )
    }

    @Test
    fun theFixedCategoryOfTheOtherTypeIsNotAnOption() {
        f.categories.ensureFixedCategories()
        val m = f.opened()

        assertTrue(m.view().categoryOptions.none { it.label == "信用卡回饋" })
        m.setType(TransactionType.INCOME)
        assertTrue(m.view().categoryOptions.none { it.label == "手續費" })
        val feeId = f.categoryRepo.getAll().first { it.name == "手續費" }.id
        m.selectCategory(feeId)
        assertNull(m.view().form.categoryId)
    }

    @Test
    fun aCardExpenseCanUseAFixedCategoryToo() {
        f.categories.ensureFixedCategories()
        val checking = f.current()
        val card = f.card(checking)
        val m = f.cardExpenseForm(card, checking)
        m.setAmount("30")
        m.selectCategory(m.view().categoryOptions.first { it.label == "手續費" }.id)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))
        assertEquals(card.id, assertNotNull(f.transactionRepo.getAll().singleOrNull()).cardId)
    }
}
