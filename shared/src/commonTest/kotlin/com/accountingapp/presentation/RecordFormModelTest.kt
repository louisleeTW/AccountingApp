package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A transaction store whose writes fail on request. */
private class FlakyTransactions(private val inner: TransactionRepository) : TransactionRepository by inner {
    var writeFailure: Exception? = null
    var getFailure: Exception? = null

    override fun get(id: String): Transaction? {
        getFailure?.let { throw it }
        return inner.get(id)
    }

    override fun save(transaction: Transaction) {
        writeFailure?.let { throw it }
        inner.save(transaction)
    }

    override fun delete(id: String) {
        writeFailure?.let { throw it }
        inner.delete(id)
    }
}

/** An account store whose list read fails on request. */
private class FlakyRecordAccounts(private val inner: AccountRepository) : AccountRepository by inner {
    var getAllFailure: Exception? = null

    override fun getAll(): List<Account> {
        getAllFailure?.let { throw it }
        return inner.getAll()
    }
}

/** The screen logic of the stage-2 record form: entry states, fields, links, the dialogs, and the save and delete flows. */
class RecordFormModelTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val storedTransactions = InMemoryTransactionRepository()
    private val flakyTransactions = FlakyTransactions(storedTransactions)
    private val flakyAccounts = FlakyRecordAccounts(accountRepo)
    private val accounts = AccountService(flakyAccounts, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(flakyTransactions, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, storedTransactions, InMemoryPointsRecordRepository())
    private val today = CalendarDate(2026, 11, 21)

    private fun newModel(editId: String? = null) =
        RecordFormModel(transactions, accounts, categories, balances, { today }, editId)

    /** Opens the form and applies both reads, as the screen does. */
    private fun opened(editId: String? = null): RecordFormModel {
        val m = newModel(editId)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    private fun addAccount(name: String, initialBalance: Long = 0, minimumBalance: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, initialBalance, minimumBalance = minimumBalance)

    private fun addExpenseCategory(name: String = "餐飲"): Category = categories.add(CategoryType.EXPENSE, name)

    private fun fillExpense(m: RecordFormModel, account: Account, category: Category, amount: String = "100") {
        m.setAmount(amount)
        m.selectAccount(account.id)
        m.selectCategory(category.id)
    }

    // Entry

    @Test
    fun theAddFormIsAnEmptyExpenseDatedTodayWithTheAddTitleAndNoDeleteButton() {
        val view = opened().view()

        assertEquals("新增收支紀錄", view.title)
        assertEquals(TransactionType.EXPENSE, view.form.type)
        assertEquals(today, view.form.date)
        assertEquals("", view.form.amountText)
        assertFalse(view.showsDelete)
        assertFalse(view.recurringMark)
        assertTrue(view.typeEnabled)
        assertNull(view.typeDisabledTitle)
    }

    @Test
    fun theLabelsAndPlaceholdersAreThoseOfTheSpecification() {
        val view = opened().view()

        assertEquals("類型 *", view.typeLabel)
        assertEquals("日期 *", view.dateLabel)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("請輸入金額", view.amountPlaceholder)
        assertEquals("帳戶 *", view.accountLabel)
        assertEquals("請選擇帳戶", view.accountPlaceholder)
        assertEquals("分類 *", view.categoryLabel)
        assertEquals("請選擇分類", view.categoryPlaceholder)
        assertEquals("備註", view.noteLabel)
        assertEquals("選填備註", view.notePlaceholder)
    }

    @Test
    fun theTransferFormLabelsTheFromAndToAccounts() {
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        val view = m.view()

        assertEquals("轉出帳戶 *", view.accountLabel)
        assertEquals("請選擇轉出帳戶", view.accountPlaceholder)
        assertEquals("轉入帳戶 *", view.toAccountLabel)
        assertEquals("請選擇轉入帳戶", view.toAccountPlaceholder)
        assertTrue(view.showsToAccount)
        assertFalse(view.showsCategory)
    }

    @Test
    fun anEditOpensWithTheValuesOfTheRecordTheEditTitleTheDeleteButtonAndTheTypeOff() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 24), 500, bank.id, categoryId = food.id, note = "午餐"))

        val view = opened(record.id).view()

        assertEquals("編輯收支紀錄", view.title)
        assertEquals("500", view.form.amountText)
        assertEquals(CalendarDate(2026, 10, 24), view.form.date)
        assertEquals(bank.id, view.form.accountId)
        assertEquals(food.id, view.form.categoryId)
        assertEquals("午餐", view.form.note)
        assertTrue(view.showsDelete)
        assertFalse(view.typeEnabled)
        assertEquals("建立後不可更改類型", view.typeDisabledTitle)
    }

    @Test
    fun aTransferEditOpensWithBothAccounts() {
        val from = addAccount("A帳戶")
        val to = addAccount("B帳戶")
        val record = transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 5, from.id, to.id))

        val form = opened(record.id).view().form

        assertEquals(TransactionType.TRANSFER, form.type)
        assertEquals(from.id, form.accountId)
        assertEquals(to.id, form.toAccountId)
    }

    @Test
    fun theTypeCannotBeChangedInAnEdit() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = opened(record.id)

        m.setType(TransactionType.INCOME)

        assertEquals(TransactionType.EXPENSE, m.view().form.type)
    }

    @Test
    fun aRecordThatIsGoneOnEntryGoesBackWithTheEditFailedError() {
        val m = newModel("nope")
        m.open()

        assertEquals("編輯失敗，此紀錄已不存在。", m.finishRecordRead(m.readRecord()))
    }

    @Test
    fun aFailedReadOfTheRecordShowsTheQueryFailedBannerWithRetryAndRetryReadsAgain() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = newModel(record.id)
        m.open()
        assertNull(m.finishRecordRead(RecordRead.Failed))

        val failed = m.view()
        assertEquals(RecordBanner("查詢失敗，請重新操作。", "重試"), failed.banner)

        assertTrue(m.tapRetry())
        assertTrue(m.needsRecordRead)
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        assertNull(m.view().banner)
        assertEquals("5", m.view().form.amountText)
    }

    @Test
    fun aThrowingReadOfTheRecordIsAFailedRead() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = newModel(record.id)
        m.open()
        flakyTransactions.getFailure = IllegalStateException("disk")

        assertEquals(RecordRead.Failed, m.readRecord())
    }

    @Test
    fun aCancelledReadOfTheRecordIsNoFailure() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = newModel(record.id)
        m.open()
        flakyTransactions.getFailure = CancellationException("left the screen")

        assertFailsWith<CancellationException> { m.readRecord() }
    }

    @Test
    fun aThrowingReadOfTheOptionsIsAFailedRead() {
        val m = newModel()
        m.open()
        flakyAccounts.getAllFailure = IllegalStateException("disk")

        assertEquals(RecordOptionsRead.Failed, m.readOptions())
    }

    @Test
    fun aCancelledReadOfTheOptionsIsNoFailure() {
        val m = newModel()
        m.open()
        flakyAccounts.getAllFailure = CancellationException("left the screen")

        assertFailsWith<CancellationException> { m.readOptions() }
    }

    @Test
    fun whileTheOptionsLoadTheAccountAndCategoryFieldsLoad() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = newModel()
        m.open()
        fillExpense(m, bank, food)

        val view = m.view()

        assertEquals(FieldLook.Loading, view.accountLook)
        assertEquals(FieldLook.Loading, view.categoryLook)
        assertNull(view.banner)
        assertNull(view.noAccountsHint)
        assertEquals(emptyList(), view.accountOptions)
    }

    @Test
    fun aFailedReadOfTheOptionsKeepsTheFormAndShowsTheBannerWithRetry() {
        val m = newModel()
        m.open()
        m.setAmount("100")
        m.finishOptionsRead(RecordOptionsRead.Failed)

        val view = m.view()

        assertEquals(RecordBanner("查詢失敗，請重新操作。", "重試"), view.banner)
        assertEquals("100", view.form.amountText)
        assertEquals(FieldLook.Normal, view.accountLook)
    }

    @Test
    fun retryReadsTheOptionsAgainAndTheFormWorksAfterTheyLoad() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = newModel()
        m.open()
        m.finishOptionsRead(RecordOptionsRead.Failed)

        assertTrue(m.tapRetry())
        assertEquals(FieldLook.Loading, m.view().accountLook)
        assertTrue(m.needsOptionsRead)
        m.finishOptionsRead(m.readOptions())
        fillExpense(m, bank, food)

        assertNull(m.view().banner)
        assertTrue(m.view().canSave)
    }

    @Test
    fun retryDoesNothingWhenNothingFailed() {
        val m = opened()

        assertFalse(m.tapRetry())
    }

    @Test
    fun anEditWithTheOptionsStillLoadingOrFailedHasSaveOff() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        val m = newModel(record.id)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))

        assertFalse(m.view().canSave)
        m.finishOptionsRead(RecordOptionsRead.Failed)
        assertFalse(m.view().canSave)
        m.finishOptionsRead(m.readOptions())
        assertTrue(m.view().canSave)
    }

    @Test
    fun withoutAnyActiveAccountTheAccountFieldIsOffWithTheHintAndTheLink() {
        addExpenseCategory()
        val view = opened().view()

        assertEquals("尚無可用帳戶，請先新增帳戶。", view.noAccountsHint)
        assertEquals("前往新增帳戶", view.addAccountLinkLabel)
        assertEquals(FieldLook.Dimmed, view.accountLook)
    }

    @Test
    fun aTransferWithFewerThanTwoActiveAccountsShowsTheNoAccountHintToo() {
        addAccount("活存")
        val m = opened()
        assertNull(m.view().noAccountsHint)

        m.setType(TransactionType.TRANSFER)

        assertEquals("尚無可用帳戶，請先新增帳戶。", m.view().noAccountsHint)
    }

    @Test
    fun anArchivedAccountDoesNotCountAsAvailable() {
        addAccount("活存").also { accounts.archive(it.id) }
        addExpenseCategory()

        assertNotNull(opened().view().noAccountsHint)
    }

    @Test
    fun theAddAccountLinkLeavesTheFormToTheAccountForm() {
        val m = opened()

        assertEquals(FormLink.ToAddAccount, m.tapAddAccountLink())
    }

    @Test
    fun theAddAccountLinkDoesNothingWhenItIsNotShown() {
        addAccount("活存")
        addExpenseCategory()

        assertNull(opened().tapAddAccountLink())
    }

    @Test
    fun withoutAnEnabledCategoryOfTheTypeTheCategoryFieldIsOffWithTheHintAndTheLink() {
        addAccount("活存")
        val view = opened().view()

        assertEquals("尚無可用分類，請先新增分類。", view.noCategoriesHint)
        assertEquals("前往新增分類", view.addCategoryLinkLabel)
        assertEquals(FieldLook.Dimmed, view.categoryLook)
    }

    @Test
    fun theAddCategoryLinkOpensTheCategoryListOnTheCurrentType() {
        addAccount("活存")
        val m = opened()

        assertEquals(FormLink.ToAddCategory(CategoryType.EXPENSE), m.tapAddCategoryLink())
        m.setType(TransactionType.INCOME)
        assertEquals(FormLink.ToAddCategory(CategoryType.INCOME), m.tapAddCategoryLink())
    }

    @Test
    fun aDisabledCategoryDoesNotCountAndTheOtherTypeDoesNotHelp() {
        addAccount("活存")
        addExpenseCategory().also { categories.disable(it.id) }
        categories.add(CategoryType.INCOME, "薪資")

        assertNotNull(opened().view().noCategoriesHint)
    }

    @Test
    fun theTransferTypeShowsNoCategoryHintAndNoCategoryLink() {
        addAccount("活存")
        addAccount("現金")
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().noCategoriesHint)
        assertNull(m.tapAddCategoryLink())
    }

    // Options

    @Test
    fun accountOptionsAreSortedByNameAndOnlyActiveAccountsAreListed() {
        addAccount("B帳戶")
        addAccount("A帳戶")
        addAccount("C帳戶").also { accounts.archive(it.id) }
        addExpenseCategory()

        assertEquals(listOf("A帳戶", "B帳戶"), opened().view().accountOptions.map { it.label })
    }

    @Test
    fun categoryOptionsFollowTheTypeInCreationOrder() {
        addAccount("活存")
        // Creation order (甲 first) differs from name order (乙 first), so a list sorted by name fails.
        addExpenseCategory("甲")
        addExpenseCategory("乙")
        categories.add(CategoryType.INCOME, "薪資")
        val m = opened()

        assertEquals(listOf("甲", "乙"), m.view().categoryOptions.map { it.label })
        m.setType(TransactionType.INCOME)
        assertEquals(listOf("薪資"), m.view().categoryOptions.map { it.label })
    }

    @Test
    fun aTransferTargetListExcludesTheChosenSource() {
        val a = addAccount("A帳戶")
        addAccount("B帳戶")
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(a.id)

        assertEquals(listOf("B帳戶"), m.view().toAccountOptions.map { it.label })
    }

    @Test
    fun anEditKeepsTheArchivedAccountAndDisabledCategoryThatTheRecordUses() {
        val bank = addAccount("活存")
        val other = addAccount("現金")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        accounts.archive(bank.id)
        categories.disable(food.id)

        val m = opened(record.id)

        assertEquals(setOf(bank.id, other.id), m.view().accountOptions.map { it.id }.toSet())
        assertEquals(listOf(food.id), m.view().categoryOptions.map { it.id })
        assertNull(m.view().noAccountsHint)
        assertNull(m.view().noCategoriesHint)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theKeptArchivedAccountAndDisabledCategoryStayInTheirPlaceInTheOrderOfTheSpecification() {
        addAccount("A帳戶")
        val kept = addAccount("B帳戶")
        addAccount("C帳戶")
        addExpenseCategory("甲")
        val keptCategory = addExpenseCategory("乙")
        addExpenseCategory("丙")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, kept.id, categoryId = keptCategory.id))
        accounts.archive(kept.id)
        categories.disable(keptCategory.id)

        val view = opened(record.id).view()

        assertEquals(listOf("A帳戶", "B帳戶", "C帳戶"), view.accountOptions.map { it.label })
        assertEquals(listOf("甲", "乙", "丙"), view.categoryOptions.map { it.label })
    }

    @Test
    fun theArchivedAccountOfAnEditLeavesTheOptionsWhenAnotherAccountIsChosen() {
        val bank = addAccount("活存")
        val other = addAccount("現金")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        accounts.archive(bank.id)
        val m = opened(record.id)
        assertEquals(listOf("活存", "現金"), m.view().accountOptions.map { it.label })

        m.selectAccount(other.id)

        assertEquals(listOf("現金"), m.view().accountOptions.map { it.label })
        assertEquals(other.id, m.view().form.accountId)
    }

    @Test
    fun theArchivedSourceOfATransferEditLeavesBothListsWhenAnotherSourceIsChosen() {
        val from = addAccount("A帳戶")
        val to = addAccount("B帳戶")
        val other = addAccount("C帳戶")
        val record = transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 5, from.id, to.id))
        accounts.archive(from.id)
        accounts.archive(to.id)
        val m = opened(record.id)
        assertEquals(listOf("A帳戶", "B帳戶", "C帳戶"), m.view().accountOptions.map { it.label })

        m.selectAccount(other.id)

        assertEquals(listOf("B帳戶", "C帳戶"), m.view().accountOptions.map { it.label })
        assertEquals(listOf("B帳戶"), m.view().toAccountOptions.map { it.label })
        assertEquals(to.id, m.view().form.toAccountId)
    }

    @Test
    fun theArchivedTargetOfATransferEditLeavesBothListsWhenAnotherTargetIsChosen() {
        val from = addAccount("A帳戶")
        val to = addAccount("B帳戶")
        val other = addAccount("C帳戶")
        val record = transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 5, from.id, to.id))
        accounts.archive(from.id)
        accounts.archive(to.id)
        val m = opened(record.id)
        assertEquals(listOf("B帳戶", "C帳戶"), m.view().toAccountOptions.map { it.label })

        m.selectToAccount(other.id)

        assertEquals(listOf("A帳戶", "C帳戶"), m.view().accountOptions.map { it.label })
        assertEquals(listOf("C帳戶"), m.view().toAccountOptions.map { it.label })
        assertEquals(from.id, m.view().form.accountId)
    }

    @Test
    fun theDisabledCategoryOfAnEditLeavesTheOptionsWhenAnotherCategoryIsChosen() {
        val bank = addAccount("活存")
        val food = addExpenseCategory("餐飲")
        val other = addExpenseCategory("交通")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        categories.disable(food.id)
        val m = opened(record.id)
        assertEquals(listOf("餐飲", "交通"), m.view().categoryOptions.map { it.label })

        m.selectCategory(other.id)

        assertEquals(listOf("交通"), m.view().categoryOptions.map { it.label })
        assertEquals(other.id, m.view().form.categoryId)
    }

    @Test
    fun aChoiceThatIsNotInTheOptionsIsIgnored() {
        addAccount("活存")
        addExpenseCategory()
        val m = opened()

        m.selectAccount("nope")
        m.selectCategory("nope")

        assertNull(m.view().form.accountId)
        assertNull(m.view().form.categoryId)
    }

    // Fields and validation

    @Test
    fun switchingTheTypeKeepsDateAmountAndNoteAndClearsTheChoices() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = opened()
        fillExpense(m, bank, food, "50")
        m.setNote("x")
        m.setDate(CalendarDate(2026, 11, 20))

        m.setType(TransactionType.INCOME)

        val form = m.view().form
        assertEquals(TransactionType.INCOME, form.type)
        assertEquals(CalendarDate(2026, 11, 20), form.date)
        assertEquals("50", form.amountText)
        assertEquals("x", form.note)
        assertNull(form.accountId)
        assertNull(form.categoryId)
    }

    @Test
    fun theAmountMessagesFollowTheSpecAndAnEmptyAmountShowsNoMessage() {
        val m = opened()

        assertNull(m.view().amountError)
        m.setAmount("0")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        // Stage 3: with no account chosen, the decimal places are not checked (RecordFormCurrencyTest holds the rule per currency).
        m.setAmount("1.5")
        assertNull(m.view().amountError)
        m.setAmount("-1.5")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        m.setAmount("1,250")
        assertNull(m.view().amountError)
    }

    @Test
    fun theNoteShowsItsCountAndTheLimitMessageOverOneHundredCharacters() {
        val (m, _, _) = readyToSave()
        m.setNote("午餐")
        assertEquals("2 / 100", m.view().noteCounter)
        assertNull(m.view().noteError)
        assertTrue(m.view().canSave)

        m.setNote("字".repeat(101))

        assertEquals("101 / 100", m.view().noteCounter)
        assertEquals("備註不可超過 100 字。", m.view().noteError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theToAccountMessageShowsAfterTheSourceChoiceClearedTheTarget() {
        val a = addAccount("A帳戶")
        val b = addAccount("B帳戶")
        val c = addAccount("C帳戶")
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(a.id)
        m.selectToAccount(b.id)
        assertNull(m.view().toAccountError)

        m.selectAccount(b.id)

        assertNull(m.view().form.toAccountId)
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
        // The message stays through every other edit until a target is chosen.
        m.setAmount("5")
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
        m.setNote("x")
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
        m.setDate(CalendarDate(2026, 11, 20))
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
        m.selectAccount(c.id)
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
        m.selectToAccount(a.id)
        assertNull(m.view().toAccountError)
    }

    @Test
    fun anEmptyRequiredFieldShowsNoMessageButKeepsSaveOff() {
        addAccount("活存")
        addAccount("現金")
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertNull(m.view().toAccountError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun aFilledFormCanBeSaved() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = opened()

        fillExpense(m, bank, food)

        assertTrue(m.view().canSave)
    }

    @Test
    fun aChangedDateIsAChangeForTheDiscardDialog() {
        val m = opened()

        m.setDate(CalendarDate(2026, 11, 20))

        assertEquals(CalendarDate(2026, 11, 20), m.view().form.date)
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    @Test
    fun theSavedRecordTakesTheChosenDate() {
        val (m, _, _) = readyToSave()
        m.setDate(CalendarDate(2026, 11, 20))

        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(CalendarDate(2026, 11, 20), storedTransactions.getAll().single().date)
    }

    // Cancel

    @Test
    fun cancelOfAnUnchangedFormLeaves() {
        assertEquals(FormCancelResult.Leave, opened().tapCancel())
    }

    @Test
    fun cancelOfAChangedFormShowsTheDiscardDialogAndTheDialogButtonsAct() {
        val m = opened()
        m.setNote("x")

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        assertTrue(m.view().discardDialogOpen)
        m.cancelDiscard()
        assertFalse(m.view().discardDialogOpen)
        assertEquals("x", m.view().form.note)
        m.tapCancel()
        assertTrue(m.confirmDiscard())
        assertFalse(m.view().discardDialogOpen)
    }

    @Test
    fun theDiscardDialogTextsAreThoseOfTheSpecification() {
        assertEquals("捨棄變更", RecordFormModel.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", RecordFormModel.DISCARD_BODY)
        assertEquals("取消", RecordFormModel.DISCARD_CANCEL_LABEL)
        assertEquals("確認", RecordFormModel.DISCARD_CONFIRM_LABEL)
    }

    @Test
    fun changingAFieldBackToTheOriginalValueIsNotAChange() {
        val m = opened()
        m.setNote("x")
        m.setNote("")

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun cancelDuringASaveIsIgnored() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = opened()
        fillExpense(m, bank, food)
        m.beginSave()

        assertEquals(FormCancelResult.Ignored, m.tapCancel())
    }

    @Test
    fun saveKeepsItsNormalColoursUnderTheSavingMaskAndTakesNoTap() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val m = opened()
        assertEquals(SaveButtonLook.DISABLED, m.view().saveButton)
        fillExpense(m, bank, food)
        assertEquals(SaveButtonLook.ENABLED, m.view().saveButton)
        m.beginSave()

        val during = m.view().saveButton

        assertEquals(SaveButtonLook.SAVING, during)
        assertFalse(during.drawnDisabled)
        assertFalse(during.takesTap)
        assertNull(m.beginSave())
    }

    @Test
    fun cancelEditsAndSaveAreIgnoredWhileTheDiscardDialogIsOpen() {
        val (m, _, _) = readyToSave()
        m.setNote("x")
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())

        assertEquals(FormCancelResult.Ignored, m.tapCancel())
        m.setNote("y")
        assertEquals("x", m.view().form.note)
        assertNull(m.beginSave())
    }

    @Test
    fun confirmingTheDiscardDialogIsIgnoredWhenItIsNotOpen() {
        assertFalse(opened().confirmDiscard())
    }

    // Recurring mark

    @Test
    fun aRecordThatARuleGeneratedShowsTheRecurringMarkAndStaysEditableAndDeletable() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val generated = transactions.prepareRecurring(
            listOf(TransactionDraft(TransactionType.EXPENSE, today, 300, bank.id, categoryId = food.id)),
        ).single()
        flakyTransactions.save(generated)

        val view = opened(generated.id).view()

        assertTrue(view.recurringMark)
        assertEquals("週期", RecordFormModel.RECURRING_MARK_LABEL)
        assertTrue(view.showsDelete)
        assertEquals("300", view.form.amountText)
    }

    @Test
    fun aRecordThatTheUserAddedShowsNoRecurringMark() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))

        assertFalse(opened(record.id).view().recurringMark)
    }

    @Test
    fun theRecurringMarkStaysAfterTheGeneratedRecordIsEdited() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val generated = transactions.prepareRecurring(
            listOf(TransactionDraft(TransactionType.EXPENSE, today, 300, bank.id, categoryId = food.id)),
        ).single()
        flakyTransactions.save(generated)
        val m = opened(generated.id)
        m.setAmount("400")
        val request = assertNotNull(m.beginSave())
        assertIs<SaveOutcome.Saved>(m.finishSave(m.performSave(request)))

        assertTrue(opened(generated.id).view().recurringMark)
        assertEquals(400, storedTransactions.get(generated.id)!!.amount)
    }

    // Save

    private fun readyToSave(minimumBalance: Long? = null, initialBalance: Long = 0): Triple<RecordFormModel, Account, Category> {
        val bank = addAccount("活存", initialBalance, minimumBalance)
        val food = addExpenseCategory()
        val m = opened()
        fillExpense(m, bank, food)
        return Triple(m, bank, food)
    }

    @Test
    fun saveStartsOnlyWhenTheFormCanBeSavedAndTheMaskCoversTheFormMeanwhile() {
        val m = opened()
        assertNull(m.beginSave())

        val (ready, _, _) = readyToSave()

        assertNotNull(ready.beginSave())
        assertTrue(ready.view().saving)
        // Save keeps its on look under the mask, as the frame 儲存中 draws it, and starts nothing again.
        assertTrue(ready.view().canSave)
        assertNull(ready.beginSave())
    }

    @Test
    fun aTapAfterASuccessfulSaveStartsNothingWhileTheScreenLeaves() {
        val (m, _, _) = readyToSave()
        val request = assertNotNull(m.beginSave())

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), m.finishSave(m.performSave(request)))

        assertNull(m.beginSave())
        assertEquals(1, storedTransactions.getAll().size)
    }

    @Test
    fun anEditedRecordGivesTheEditSuccessMessage() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = opened(record.id)
        m.setAmount("7")
        val request = assertNotNull(m.beginSave())

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), m.finishSave(m.performSave(request)))
        assertEquals(7, storedTransactions.get(record.id)!!.amount)
    }

    @Test
    fun aRecordThatIsGoneAtSaveTimeGoesBackWithTheSaveFailedError() {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = addExpenseCategory().id))
        val m = opened(record.id)
        m.setAmount("7")
        transactions.delete(record.id)
        val request = assertNotNull(m.beginSave())

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), m.finishSave(m.performSave(request)))
        assertNull(m.beginSave())
    }

    @Test
    fun anAccountArchivedSinceTheChoiceClearsTheFieldAndShowsTheBannerWithTheInputKept() {
        val (m, bank, food) = readyToSave()
        accounts.archive(bank.id)
        val request = assertNotNull(m.beginSave())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        val view = m.view()
        assertEquals(RecordBanner("儲存失敗，帳戶(活存)已封存，請重新選擇。", null), view.banner)
        assertNull(view.form.accountId)
        assertEquals(food.id, view.form.categoryId)
        assertEquals("100", view.form.amountText)
        assertFalse(view.saving)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun aTransferTargetArchivedSinceTheChoiceClearsTheTargetAndShowsTheBanner() {
        val a = addAccount("A帳戶")
        val b = addAccount("B帳戶")
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.setAmount("100")
        m.selectAccount(a.id)
        m.selectToAccount(b.id)
        accounts.archive(b.id)

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(B帳戶)已封存，請重新選擇。", setOf(FormField.ToAccount)), outcome)
        assertNull(m.view().form.toAccountId)
        assertEquals(a.id, m.view().form.accountId)
        assertEquals("儲存失敗，帳戶(B帳戶)已封存，請重新選擇。", m.view().banner?.text)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun aTransferSourceArchivedSinceTheChoiceClearsTheSourceAndShowsTheBannerWithTheInputKept() {
        val a = addAccount("A帳戶")
        val b = addAccount("B帳戶")
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.setAmount("100")
        m.selectAccount(a.id)
        m.selectToAccount(b.id)
        accounts.archive(a.id)

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(A帳戶)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        val view = m.view()
        assertNull(view.form.accountId)
        assertEquals(b.id, view.form.toAccountId)
        assertEquals("100", view.form.amountText)
        assertEquals(RecordBanner("儲存失敗，帳戶(A帳戶)已封存，請重新選擇。", null), view.banner)
        assertFalse(view.saving)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    // The page document names "轉出帳戶或轉入帳戶" in one row and does not say what happens when both are archived.
    // The present behaviour: the source is checked first, so the first save names the source only; the destination
    // stays chosen. After the source is chosen again, the next save names the destination.
    @Test
    fun aTransferWithBothAccountsArchivedSinceTheChoiceNamesTheSourceFirstAndTheDestinationOnTheNextSave() {
        val a = addAccount("A帳戶")
        val b = addAccount("B帳戶")
        val c = addAccount("C帳戶")
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.setAmount("100")
        m.selectAccount(a.id)
        m.selectToAccount(b.id)
        accounts.archive(a.id)
        accounts.archive(b.id)

        val first = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(A帳戶)已封存，請重新選擇。", setOf(FormField.Account)), first)
        assertNull(m.view().form.accountId)
        assertEquals(b.id, m.view().form.toAccountId)
        assertEquals("100", m.view().form.amountText)
        assertEquals("儲存失敗，帳戶(A帳戶)已封存，請重新選擇。", m.view().banner?.text)
        assertTrue(storedTransactions.getAll().isEmpty())

        m.selectAccount(c.id)
        val second = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(B帳戶)已封存，請重新選擇。", setOf(FormField.ToAccount)), second)
        assertEquals(c.id, m.view().form.accountId)
        assertNull(m.view().form.toAccountId)
        assertEquals("儲存失敗，帳戶(B帳戶)已封存，請重新選擇。", m.view().banner?.text)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun aCategoryDisabledSinceTheChoiceClearsTheFieldAndShowsTheBanner() {
        val (m, bank, food) = readyToSave()
        categories.disable(food.id)
        val request = assertNotNull(m.beginSave())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertNull(m.view().form.categoryId)
        assertEquals(bank.id, m.view().form.accountId)
        assertEquals("儲存失敗，分類(餐飲)已停用，請重新選擇。", m.view().banner?.text)
    }

    @Test
    fun anAccountArchivedSinceTheChoiceOfAnEditClearsTheFieldAndKeepsTheRecord() {
        val bank = addAccount("活存")
        val other = addAccount("現金")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        val m = opened(record.id)
        m.selectAccount(other.id)
        m.setAmount("7")
        accounts.archive(other.id)

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        assertNull(m.view().form.accountId)
        assertEquals("7", m.view().form.amountText)
        assertEquals("儲存失敗，帳戶(現金)已封存，請重新選擇。", m.view().banner?.text)
        assertEquals(5, storedTransactions.get(record.id)!!.amount)
        assertEquals(bank.id, storedTransactions.get(record.id)!!.accountId)
    }

    @Test
    fun aCategoryDisabledSinceTheChoiceOfAnEditClearsTheFieldAndKeepsTheRecord() {
        val bank = addAccount("活存")
        val food = addExpenseCategory("餐飲")
        val other = addExpenseCategory("交通")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        val m = opened(record.id)
        m.selectCategory(other.id)
        m.setAmount("7")
        categories.disable(other.id)

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertNull(m.view().form.categoryId)
        assertEquals("7", m.view().form.amountText)
        assertEquals("儲存失敗，分類(交通)已停用，請重新選擇。", m.view().banner?.text)
        assertEquals(5, storedTransactions.get(record.id)!!.amount)
        assertEquals(food.id, storedTransactions.get(record.id)!!.categoryId)
    }

    // An edit may keep the account and the category that the record already uses, although they were archived or
    // disabled afterwards. The save is asserted through the form model: outcome, stored record, and no banner.
    @Test
    fun anEditOfARecordWithAnArchivedAccountAndADisabledCategorySavesTheNewAmountAndNote() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id, note = "舊"))
        accounts.archive(bank.id)
        categories.disable(food.id)
        val m = opened(record.id)
        m.setAmount("7")
        m.setNote("新")

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        val stored = storedTransactions.get(record.id)!!
        assertEquals(7, stored.amount)
        assertEquals("新", stored.note)
        assertEquals(bank.id, stored.accountId)
        assertEquals(food.id, stored.categoryId)
        assertNull(m.view().banner)
        assertFalse(m.view().saving)
        assertEquals(1, storedTransactions.getAll().size)
    }

    @Test
    fun anEditOfARecordWithOnlyADisabledCategorySavesTheNewAmountAndKeepsTheCategory() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        categories.disable(food.id)
        val m = opened(record.id)
        m.setAmount("9")

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        assertEquals(9, storedTransactions.get(record.id)!!.amount)
        assertEquals(food.id, storedTransactions.get(record.id)!!.categoryId)
        assertNull(m.view().banner)
    }

    @Test
    fun anEditOfARecordWithOnlyAnArchivedAccountSavesTheNewAmountAndKeepsTheAccount() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        accounts.archive(bank.id)
        val m = opened(record.id)
        m.setAmount("9")

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        assertEquals(9, storedTransactions.get(record.id)!!.amount)
        assertEquals(bank.id, storedTransactions.get(record.id)!!.accountId)
        assertNull(m.view().banner)
    }

    @Test
    fun anEditOfATransferWithBothAccountsArchivedSavesTheNewAmountAndNote() {
        val from = addAccount("A帳戶")
        val to = addAccount("B帳戶")
        val record = transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 5, from.id, to.id, note = "舊"))
        accounts.archive(from.id)
        accounts.archive(to.id)
        val m = opened(record.id)
        m.setAmount("8")
        m.setNote("新")

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        val stored = storedTransactions.get(record.id)!!
        assertEquals(8, stored.amount)
        assertEquals("新", stored.note)
        assertEquals(from.id, stored.accountId)
        assertEquals(to.id, stored.toAccountId)
        assertNull(m.view().banner)
        assertFalse(m.view().saving)
        assertEquals(1, storedTransactions.getAll().size)
    }

    @Test
    fun aFailedReadOfTheOptionsShowsTheQueryFailedMessageAndKeepsSaveOffForAnAddAndAnEdit() {
        val bank = addAccount("活存")
        val food = addExpenseCategory()
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 5, bank.id, categoryId = food.id))
        // A complete add form meets a failed read when the screen opens again, so only the failed read can turn save off.
        val add = opened()
        fillExpense(add, bank, food)
        assertTrue(add.view().canSave)
        add.open()
        add.finishOptionsRead(RecordOptionsRead.Failed)
        val edit = newModel(record.id)
        edit.open()
        assertNull(edit.finishRecordRead(edit.readRecord()))
        edit.finishOptionsRead(RecordOptionsRead.Failed)

        for ((name, m) in listOf("add" to add, "edit" to edit)) {
            assertEquals("查詢失敗，請重新操作。", m.view().banner?.text, name)
            assertFalse(m.view().canSave, name)
            assertNull(m.beginSave(), name)
        }
        assertEquals(1, storedTransactions.getAll().size)
    }

    @Test
    fun aFailedWriteStaysWithTheInputShowsTheBannerAndAllowsATryAgain() {
        val (m, _, _) = readyToSave()
        flakyTransactions.writeFailure = IllegalStateException("disk")
        val request = assertNotNull(m.beginSave())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals(RecordBanner("儲存失敗，請重新操作。", null), m.view().banner)
        assertEquals("100", m.view().form.amountText)
        flakyTransactions.writeFailure = null
        val retry = assertNotNull(m.beginSave())
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), m.finishSave(m.performSave(retry)))
    }

    @Test
    fun theSaveBannerClearsWhenTheNextSaveStarts() {
        val (m, _, _) = readyToSave()
        flakyTransactions.writeFailure = IllegalStateException("disk")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))
        assertNotNull(m.view().banner)

        flakyTransactions.writeFailure = null
        m.beginSave()

        assertNull(m.view().banner)
    }

    @Test
    fun aCancelledSaveIsNoFailure() {
        val (m, _, _) = readyToSave()
        flakyTransactions.writeFailure = CancellationException("left the screen")
        val request = assertNotNull(m.beginSave())

        assertFailsWith<CancellationException> { m.performSave(request) }
    }

    @Test
    fun theScreenFailureOutcomeIsTheSaveFailedMessage() {
        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), opened().saveFailedOutcome())
    }

    @Test
    fun savingIsNeverBlockedByABudgetAndShowsNoBudgetWarning() {
        val bank = addAccount("活存", 100_000)
        val food = addExpenseCategory()
        val budgets = BudgetService(InMemoryBudgetRepository(), accounts, categories, storedTransactions)
        budgets.setAmount(BudgetTarget.account(bank.id), YearMonth(2026, 11), 100)
        budgets.setAmount(BudgetTarget.category(food.id), YearMonth(2026, 11), 100)
        val m = opened()
        fillExpense(m, bank, food, "50,000")

        val outcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
    }

    // Minimum balance dialog

    @Test
    fun aSaveBelowTheMinimumOpensTheDialogWithoutSavingAndKeepsTheInput() {
        val (m, _, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        val request = assertNotNull(m.beginSave())

        val outcome = m.finishSave(m.performSave(request))

        assertIs<SaveOutcome.ConfirmMinimum>(outcome)
        val view = m.view()
        assertFalse(view.saving)
        val dialog = assertNotNull(view.minimumDialog)
        assertEquals("餘額低於存款下限", dialog.title)
        assertEquals("儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", dialog.body)
        assertEquals(listOf("活存：儲存後餘額 NT$ 800，存款下限 NT$ 1,000"), dialog.lines.map { it.text })
        assertEquals("返回修改", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
        assertEquals("400", view.form.amountText)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun backToEditingClosesTheDialogKeepsTheInputAndSavesNothing() {
        val (m, _, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        m.tapKeepEditing()

        assertNull(m.view().minimumDialog)
        assertEquals("400", m.view().form.amountText)
        assertTrue(storedTransactions.getAll().isEmpty())
        assertTrue(m.view().canSave)
    }

    @Test
    fun saveAnywayClosesTheDialogMasksTheFormSavesWithoutAskingAgainAndGivesTheNormalMessage() {
        val (m, bank, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        val request = assertNotNull(m.tapSaveAnyway())

        assertNull(m.view().minimumDialog)
        assertTrue(m.view().saving)
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), m.finishSave(m.performSave(request)))
        assertEquals(800, balances.balanceOf(bank.id))
        assertNull(m.view().minimumDialog)
    }

    @Test
    fun saveAnywayTwiceStartsOnlyOneSave() {
        val (m, _, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertNotNull(m.tapSaveAnyway())

        assertNull(m.tapSaveAnyway())
    }

    @Test
    fun saveAnywayWithoutAnOpenDialogStartsNothing() {
        val (m, _, _) = readyToSave()

        assertNull(m.tapSaveAnyway())
    }

    @Test
    fun saveAnywayStillChecksTheArchivedAccountFirstAndLeavesTheDialogClosedWithTheBanner() {
        val (m, bank, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))
        accounts.archive(bank.id)
        val request = assertNotNull(m.tapSaveAnyway())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        assertNull(m.view().minimumDialog)
        assertNotNull(m.view().banner)
    }

    @Test
    fun saveAnywayStillChecksTheDisabledCategoryAndLeavesTheDialogClosedWithTheBanner() {
        val (m, bank, food) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))
        assertNotNull(m.view().minimumDialog)
        categories.disable(food.id)
        val request = assertNotNull(m.tapSaveAnyway())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertNull(m.view().minimumDialog)
        assertNull(m.view().form.categoryId)
        assertEquals(bank.id, m.view().form.accountId)
        assertEquals("400", m.view().form.amountText)
        assertEquals("儲存失敗，分類(餐飲)已停用，請重新選擇。", m.view().banner?.text)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun saveAnywayStillChecksThatTheRecordExistsAndGoesBack() {
        val bank = addAccount("活存", initialBalance = 1_200, minimumBalance = 1_000)
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 100, bank.id, categoryId = addExpenseCategory().id))
        val m = opened(record.id)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))
        assertNotNull(m.view().minimumDialog)
        transactions.delete(record.id)
        val request = assertNotNull(m.tapSaveAnyway())

        val outcome = m.finishSave(m.performSave(request))

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), outcome)
        assertNull(m.view().minimumDialog)
        assertTrue(storedTransactions.getAll().isEmpty())
    }

    @Test
    fun cancelAndEditsAreIgnoredWhileTheMinimumDialogIsOpen() {
        val (m, _, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(FormCancelResult.Ignored, m.tapCancel())
        m.setAmount("1")
        assertEquals("400", m.view().form.amountText)
        assertNull(m.beginSave())
    }

    @Test
    fun theDialogListsSeveralAccountsSortedByNameWithTheirOwnLines() {
        val second = addAccount("B帳戶", 2_000, 2_100)
        val first = addAccount("A帳戶", 0, 100)
        val third = addAccount("C帳戶", 1_000)
        val record = transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 500, third.id, second.id))
        val m = opened(record.id)
        m.selectAccount(first.id)
        m.selectToAccount(third.id)
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertEquals(
            listOf(
                "A帳戶：儲存後餘額 -NT$ 500，存款下限 NT$ 100",
                "B帳戶：儲存後餘額 NT$ 2,000，存款下限 NT$ 2,100",
            ),
            m.view().minimumDialog!!.lines.map { it.text },
        )
    }

    @Test
    fun saveKeepsItsOnLookWhileTheMinimumDialogIsOpen() {
        val (m, _, _) = readyToSave(minimumBalance = 1_000, initialBalance = 1_200)
        m.setAmount("400")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))

        assertNotNull(m.view().minimumDialog)
        assertTrue(m.view().canSave)
    }

    @Test
    fun anEditOfTheFormClearsTheBannerOfTheLastSaveFailure() {
        val (m, _, _) = readyToSave()
        flakyTransactions.writeFailure = IllegalStateException("disk")
        m.finishSave(m.performSave(assertNotNull(m.beginSave())))
        assertNotNull(m.view().banner)

        m.setNote("x")

        assertNull(m.view().banner)
    }

    @Test
    fun theFormCannotBeEditedWhileASaveRuns() {
        val (m, _, _) = readyToSave()
        assertNotNull(m.beginSave())

        m.setAmount("1")
        m.setType(TransactionType.INCOME)

        assertEquals("100", m.view().form.amountText)
        assertEquals(TransactionType.EXPENSE, m.view().form.type)
    }

    // Delete

    private fun editing(): Pair<RecordFormModel, Transaction> {
        val bank = addAccount("活存")
        val record = transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 500, bank.id, categoryId = addExpenseCategory().id))
        return opened(record.id) to record
    }

    @Test
    fun theDeleteButtonOpensTheDialogOnlyInAnEdit() {
        assertFalse(opened().tapDelete())
        val (m, _) = editing()

        assertTrue(m.tapDelete())

        val dialog = assertNotNull(m.view().deleteDialog)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertFalse(dialog.deleting)
        assertNull(dialog.error)
    }

    @Test
    fun cancelInTheDeleteDialogClosesItAndLeavesTheRecord() {
        val (m, record) = editing()
        m.tapDelete()

        assertTrue(m.cancelDelete())

        assertNull(m.view().deleteDialog)
        assertNotNull(storedTransactions.get(record.id))
    }

    @Test
    fun confirmingTheDeleteMasksTheDialogAndBlocksCancelAndASecondConfirm() {
        val (m, record) = editing()
        m.tapDelete()

        assertEquals(record.id, m.beginDelete())

        assertTrue(m.view().deleteDialog!!.deleting)
        assertFalse(m.cancelDelete())
        assertNull(m.beginDelete())
    }

    @Test
    fun anExistingRecordIsDeletedWithTheSuccessMessage() {
        val (m, record) = editing()
        m.tapDelete()
        val id = assertNotNull(m.beginDelete())

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), m.finishDelete(m.performDelete(id)))

        assertNull(storedTransactions.get(record.id))
        assertNull(m.beginDelete())
    }

    @Test
    fun aRecordThatIsGoneGoesBackWithTheDeleteFailedError() {
        val (m, record) = editing()
        m.tapDelete()
        val id = assertNotNull(m.beginDelete())
        transactions.delete(record.id)

        assertEquals(DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。"), m.finishDelete(m.performDelete(id)))
    }

    @Test
    fun aFailedDeleteKeepsTheDialogOpenWithTheErrorAndAllowsATryAgain() {
        val (m, record) = editing()
        m.tapDelete()
        flakyTransactions.writeFailure = IllegalStateException("disk")
        val id = assertNotNull(m.beginDelete())

        assertEquals(DeleteOutcome.Failed("刪除失敗，請重新操作。"), m.finishDelete(m.performDelete(id)))

        val dialog = assertNotNull(m.view().deleteDialog)
        assertFalse(dialog.deleting)
        assertEquals("刪除失敗，請重新操作。", dialog.error)
        flakyTransactions.writeFailure = null
        val again = assertNotNull(m.beginDelete())
        assertNull(m.view().deleteDialog!!.error)
        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), m.finishDelete(m.performDelete(again)))
        assertNull(storedTransactions.get(record.id))
    }

    @Test
    fun aCancelledDeleteIsNoFailure() {
        val (m, _) = editing()
        m.tapDelete()
        flakyTransactions.writeFailure = CancellationException("left the screen")
        val id = assertNotNull(m.beginDelete())

        assertFailsWith<CancellationException> { m.performDelete(id) }
    }

    @Test
    fun theScreenFailureOutcomeOfADeleteIsTheDeleteFailedMessage() {
        assertEquals(DeleteOutcome.Failed("刪除失敗，請重新操作。"), opened().deleteFailedOutcome())
    }

    @Test
    fun cancelOfTheFormIsIgnoredWhileTheDeleteDialogIsOpen() {
        val (m, _) = editing()
        m.tapDelete()

        assertEquals(FormCancelResult.Ignored, m.tapCancel())
    }
}
