package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.SaveOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The services over in-memory stores for the tests of the card rows of the record form screen. Frame values: account 活存帳戶, 信用卡 A (1 %,
 * reward to 回饋活存) and 信用卡 B (no rate) bound to it, category 餐飲, today 2026/11/25 (frames `stage-4 新增紀錄 刷卡支出 ...`).
 */
private class CardScreenWorld {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val storeRepo = InMemoryStoreRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val paymentRepo: CardPaymentRepository = InMemoryCardPaymentRepository()
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cardService = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo, cards = cardRepo, pointsRecords = pointsRepo,
    )
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo, paymentRepo)
    val storeService = StoreService(storeRepo, transactionRepo)
    val unpaid = CardUnpaidService(cardRepo, transactionRepo, paymentRepo)
    val today = CalendarDate(2026, 11, 25)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }

    init {
        categories.seedDefaultsIfEmpty()
        categories.ensureFixedCategories()
    }

    val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    val cash: Account = accounts.create("現金", AccountType.CASH, 2_000)
    val rewardBank: Account = accounts.create("回饋活存", AccountType.CURRENT, 0)
    val cardA: Card = cardService.create(CardDraft("信用卡 A", checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = rewardBank.id))
    val cardB: Card = cardService.create(CardDraft("信用卡 B", checking.id))
    val food: Category get() = categoryRepo.getAll().first { it.name == "餐飲" }
    val salary: Category get() = categoryRepo.getAll().first { it.name == "薪資" }
    val reconciliationAdjustment: Category get() = categoryRepo.getAll().first { it.fixed && it.type == CategoryType.EXPENSE && it.name == "對帳調整" }

    fun newModel(editId: String? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId,
        fetchRate = { _, _, _ -> fetchAnswer() },
        stores = storeService, cards = cardService,
    )

    /** An open form with the three reads applied, as the screen does. */
    fun opened(editId: String? = null): RecordFormModel {
        val m = newModel(editId)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    /** An add form of an expense on 活存帳戶 and 餐飲 (frame `stage-4 新增紀錄 刷卡支出 新台幣 已填寫` before the card is chosen). */
    fun expenseForm(): RecordFormModel = opened().also {
        it.selectAccount(checking.id)
        it.selectCategory(food.id)
    }

    /** The form of frame `stage-4 新增紀錄 刷卡支出 新台幣 已填寫`: 信用卡 A, 新台幣, amount 1,000, reward 10. */
    fun twdCardForm(card: Card = cardA): RecordFormModel = expenseForm().also {
        it.selectPaymentMethod(card.id)
        it.setAmount("1000")
        it.setNote("午餐")
    }

    /** The form of frame `stage-4 新增紀錄 刷卡支出 外幣 已填寫`: USD 20.00 at 32.15, 入帳金額 643, reward 6. */
    fun foreignCardForm(): RecordFormModel = expenseForm().also {
        it.selectPaymentMethod(cardA.id)
        it.selectConsumptionCurrency(Currency.USD)
        it.setAmount("20.00")
        it.setRate("32.15")
        it.setNote("午餐")
    }

    /** The form of frame `stage-4 新增紀錄 刷退 已填寫`: an income on 信用卡 A. */
    fun refundForm(): RecordFormModel = opened().also {
        it.setType(TransactionType.INCOME)
        it.selectAccount(checking.id)
        it.selectCategory(salary.id)
        it.selectPaymentMethod(cardA.id)
        it.setAmount("300")
    }

    /** Saves [m] as the screen does: the mask, the write, then the new state. */
    fun save(m: RecordFormModel, screen: RecordFormScreenState = RecordFormScreenState()): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        screen.publish(m)
        val result = m.finishSave(m.performSave(request))
        screen.publish(m)
        return result
    }

    fun archive(card: Card) = cardRepo.save(cardRepo.get(card.id)!!.copy(archived = true))

    /** The saved record that is not a posted reward. */
    fun savedRecord(): Transaction = transactionRepo.getAll().first { !it.isPostedReward }
}

private val direct = object : BlockingRunner {
    override suspend fun <T> run(block: () -> T): T = block()
}

private fun actionsOf(screen: RecordFormScreenState) =
    RecordFormSheetActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), direct, io = EmptyCoroutineContext)

private fun RecordFormView.cardRows(): List<RecordCardRow> = recordCardRows(this)

/**
 * What the card parts of the record form screen decide and do (收支紀錄-新增編輯.md 表單 欄位「付款方式」「消費幣別」「入帳金額」「回饋」「重新計算」, 情境
 * 「變更付款方式」「變更消費幣別」「點擊重新計算」「點擊儲存」, 刪除 Dialog; frames of `transaction-record/design/figma.json`; decisions D-78, D-85, D-89, D-114).
 * The rules are asserted in `:shared` (`RecordFormCardTest`, `RecordFormRewardTest`); here the screen takes them and decides which rows it draws
 * and what a tap does. [RecordFormSheetActions.cardHandlers] is the code that a change on the screen runs.
 */
class RecordFormCardScreenTest {
    private val world = CardScreenWorld()
    private val screen = RecordFormScreenState()
    private val actions = actionsOf(screen)

    private fun shown(m: RecordFormModel): RecordFormView {
        screen.publish(m)
        return assertNotNull(screen.view)
    }

    // --- which rows show (frames 228-2, 228-105, 228-1034, 228-1129, 274-2, 274-186, 274-89) ---

    @Test
    fun anAccountWithACardOfferingNoChoiceYetDrawsOnlyThePaymentMethod() {
        assertEquals(listOf(RecordCardRow.PaymentMethod), shown(world.expenseForm()).cardRows())
    }

    @Test
    fun anAccountWithoutAnActiveCardDrawsNoCardRow() {
        val m = world.opened()
        m.selectAccount(world.cash.id)
        m.selectCategory(world.food.id)

        assertEquals(emptyList(), shown(m).cardRows())
    }

    @Test
    fun beforeAnAccountIsChosenNoCardRowIsDrawn() {
        assertEquals(emptyList(), shown(world.opened()).cardRows())
    }

    @Test
    fun aTransferDrawsNoCardRow() {
        val m = world.opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(world.checking.id)

        assertEquals(emptyList(), shown(m).cardRows())
    }

    @Test
    fun aCardExpenseInNewTaiwanDollarDrawsThePaymentMethodTheConsumptionCurrencyTheRewardAndTheRecalculateButton() {
        assertEquals(
            listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency, RecordCardRow.Reward, RecordCardRow.Recalculate),
            shown(world.twdCardForm()).cardRows(),
        )
    }

    @Test
    fun aCardExpenseInAForeignCurrencyAlsoDrawsTheCreditedAmount() {
        assertEquals(
            listOf(
                RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency, RecordCardRow.Credited, RecordCardRow.Reward,
                RecordCardRow.Recalculate,
            ),
            shown(world.foreignCardForm()).cardRows(),
        )
    }

    @Test
    fun aRefundDrawsNoRewardAndNoRecalculateButtonAndAForeignRefundStillDrawsTheCreditedAmount() {
        val m = world.refundForm()
        assertEquals(listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency), shown(m).cardRows())

        m.selectConsumptionCurrency(Currency.USD)

        assertEquals(
            listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency, RecordCardRow.Credited),
            shown(m).cardRows(),
        )
    }

    @Test
    fun aCardWithoutARewardRateDrawsNoRewardAndNoRecalculateButtonForANewRecord() {
        assertEquals(
            listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency),
            shown(world.twdCardForm(world.cardB)).cardRows(),
        )
    }

    @Test
    fun theCategoryReconciliationAdjustmentDrawsNoRewardAndNoRecalculateButtonAndAnotherCategoryBringsThemBack() {
        val m = world.twdCardForm()

        m.selectCategory(world.reconciliationAdjustment.id)
        assertEquals(listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency), shown(m).cardRows())

        m.selectCategory(world.food.id)
        assertEquals(
            listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency, RecordCardRow.Reward, RecordCardRow.Recalculate),
            shown(m).cardRows(),
        )
    }

    @Test
    fun anEditOfACardExpenseThatKeepsASavedRewardOfACardWithoutARateDrawsTheRewardAndTheRecalculateButton() {
        val saved = world.twdCardForm()
        world.save(saved)
        val id = world.savedRecord().id
        world.cardService.update(world.cardA.id, CardDraft(world.cardA.name, world.checking.id))

        val m = world.opened(id)

        assertEquals(
            listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency, RecordCardRow.Reward, RecordCardRow.Recalculate),
            shown(m).cardRows(),
        )
        assertEquals("10", shown(m).rewardText)
    }

    @Test
    fun anEditThatChoosesACardWithoutARateRemovesTheRewardRows() {
        world.save(world.twdCardForm())
        val m = world.opened(world.savedRecord().id)
        assertEquals(RecordCardRow.Reward in shown(m).cardRows(), true)

        actions.cardHandlers(m).onPaymentMethod(world.cardB.id)

        assertEquals(listOf(RecordCardRow.PaymentMethod, RecordCardRow.ConsumptionCurrency), shown(m).cardRows())
        assertEquals("", shown(m).rewardText)
    }

    // --- the unit of 回饋 (frames 228-2, 274-186) ---

    @Test
    fun theRewardUnitIsTwdForACashRewardAndTheUnitOfThePointsAccountForAPointsReward() {
        assertEquals("TWD", shown(world.twdCardForm()).rewardUnit)
        val points = world.accounts.create("點數A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        val pointsCard = world.cardService.create(CardDraft("點數卡", world.checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = points.id))

        assertEquals("點", shown(world.twdCardForm(pointsCard)).rewardUnit)
    }

    @Test
    fun theRewardUnitIsTwdForTheSavedCashRewardOfACardThatLostItsRewardAccount() {
        world.save(world.twdCardForm())
        val id = world.savedRecord().id
        world.cardService.update(world.cardA.id, CardDraft(world.cardA.name, world.checking.id))

        val view = shown(world.opened(id))

        assertEquals("TWD", view.rewardUnit)
    }

    @Test
    fun theRewardUnitIsTheUnitOfThePointsAccountForTheSavedPointsRewardOfACardThatLostItsRewardAccount() {
        val points = world.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val travelCard = world.cardService.create(CardDraft("旅遊卡", world.checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = points.id))
        world.save(world.twdCardForm(travelCard))
        val id = world.savedRecord().id
        world.cardService.update(travelCard.id, CardDraft(travelCard.name, world.checking.id))

        val view = shown(world.opened(id))

        assertTrue(view.showsReward)
        assertEquals("10", view.rewardText)
        assertEquals("哩", view.rewardUnit)
    }

    // --- 重新計算 (frames 228-105, 228-460, 274-186) ---

    @Test
    fun theRecalculateButtonIsOnWhenTheCreditedAmountIsValidAndTheCardHasARate() {
        val look = recalculateLook(shown(world.twdCardForm()))

        assertEquals(RecalculateLook("重新計算", enabled = true, disabledTitle = null), look)
    }

    @Test
    fun theRecalculateButtonIsOffWithNoTitleWhileTheAmountIsNotValidAndTheCardHasARate() {
        val m = world.expenseForm()
        m.selectPaymentMethod(world.cardA.id)
        m.setAmount("")
        m.setReward("")

        val look = recalculateLook(shown(m))

        assertEquals(RecalculateLook("重新計算", enabled = false, disabledTitle = null), look)
    }

    @Test
    fun theRecalculateButtonIsOffWithTheTitleNoRateForASavedRewardOfACardThatLostItsRate() {
        world.save(world.twdCardForm())
        val id = world.savedRecord().id
        world.cardService.update(world.cardA.id, CardDraft(world.cardA.name, world.checking.id))

        val look = recalculateLook(shown(world.opened(id)))

        assertEquals(RecalculateLook("重新計算", enabled = false, disabledTitle = "此信用卡沒有回饋率"), look)
    }

    @Test
    fun aTapOnTheRecalculateButtonGivesTheCalculatedRewardAfterTheUserTypedAnother() {
        val m = world.twdCardForm()
        val handlers = actions.cardHandlers(m)
        assertEquals("10", shown(m).rewardText)

        handlers.onReward("12")
        assertEquals("12", shown(m).rewardText)
        m.setAmount("2000")
        assertEquals("12", shown(m).rewardText, "the typed value stays when the amount changes")

        handlers.onRecalculate()

        assertEquals("20", shown(m).rewardText)
    }

    // --- the handlers of the card rows (情境 變更付款方式, 變更消費幣別, 欄位 入帳金額, 回饋) ---

    @Test
    fun aPickOfACardInThePaymentMethodSheetChoosesItWithTheNewTaiwanDollarAsTheConsumptionCurrency() {
        val m = world.expenseForm()

        actions.cardHandlers(m).onPaymentMethod(world.cardA.id)

        val view = shown(m)
        assertEquals("信用卡 A", view.paymentMethodName)
        assertEquals(Currency.TWD, view.consumptionCurrency)
        assertEquals(listOf("帳戶扣款", "信用卡 A", "信用卡 B"), view.paymentMethodOptions.map { it.label })
    }

    @Test
    fun aPickOfAccountDebitClearsTheCardRows() {
        val m = world.foreignCardForm()

        actions.cardHandlers(m).onPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        assertEquals(listOf(RecordCardRow.PaymentMethod), shown(m).cardRows())
        assertEquals("", shown(m).form.creditedText)
        assertEquals("", shown(m).form.rateText)
    }

    @Test
    fun aPickOfACurrencyCodeInTheConsumptionCurrencySheetChoosesThatCurrency() {
        val m = world.twdCardForm()

        actions.cardHandlers(m).onConsumptionCurrency("USD")

        assertEquals(Currency.USD, shown(m).consumptionCurrency)
        assertEquals("外幣金額 *", shown(m).amountLabel)
    }

    @Test
    fun aCodeThatIsNoCurrencyChangesNothing() {
        val m = world.twdCardForm()
        val before = shown(m)

        actions.cardHandlers(m).onConsumptionCurrency("XXX")

        assertEquals(before, shown(m))
    }

    @Test
    fun theConsumptionCurrencySheetListsNewTaiwanDollarAndTheTenCurrenciesOfTheFrameInOrder() {
        val view = shown(world.twdCardForm())

        assertEquals(
            listOf("新台幣", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            view.consumptionCurrencyOptions.map { it.label },
        )
        assertEquals(
            listOf("TWD", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            view.consumptionCurrencyOptions.map { it.id },
        )
    }

    @Test
    fun theTypedCreditedAmountOf650GivesTheRateOf32_5AndANewRewardOf7() {
        val m = world.foreignCardForm()
        assertEquals("643", shown(m).form.creditedText)
        assertEquals("6", shown(m).rewardText)

        actions.cardHandlers(m).onCredited("650")

        assertEquals("32.50", shown(m).form.rateText)
        assertEquals("7", shown(m).rewardText)
    }

    @Test
    fun theTextsOfTheSheetsAndFieldsAreTheTextsOfTheFrames() {
        val view = shown(world.foreignCardForm())

        assertEquals("付款方式", view.paymentMethodSheetTitle)
        assertEquals("消費幣別", view.consumptionCurrencySheetTitle)
        assertEquals("付款方式 *", view.paymentMethodLabel)
        assertEquals("消費幣別 *", view.consumptionCurrencyLabel)
        assertEquals("外幣金額 *", view.amountLabel)
        assertEquals("匯率 *", view.rateLabel)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertEquals("入帳金額 *", view.creditedLabel)
        assertEquals("請輸入入帳金額", view.creditedPlaceholder)
        assertEquals("TWD", view.creditedCurrencyCode)
        assertEquals("回饋 *", view.rewardLabel)
        assertEquals("請輸入回饋", view.rewardPlaceholder)
        assertEquals("TWD", view.rewardUnit)
        assertEquals("重新計算", view.recalculateLabel)
    }

    // --- 取得匯率 on a card record (frame 228-341) ---

    @Test
    fun whileTheRateIsFetchedThePaymentMethodAndTheConsumptionCurrencyAreOffAndTheCreditedAmountRowStays() {
        val m = world.foreignCardForm()
        assertNotNull(m.beginFetchRate())

        val view = shown(m)

        assertTrue(view.fetchingRate)
        assertFalse(view.paymentMethodEnabled)
        assertFalse(view.consumptionCurrencyEnabled)
        assertFalse(view.dateEnabled)
        assertFalse(view.accountFieldsEnabled)
        assertFalse(view.canSave)
        assertEquals(RecordCardRow.Credited in view.cardRows(), true)
    }

    @Test
    fun aPickOfAPaymentMethodWhileTheRateIsFetchedChangesNothing() {
        val m = world.foreignCardForm()
        assertNotNull(m.beginFetchRate())

        actions.cardHandlers(m).onPaymentMethod(world.cardB.id)

        assertEquals("信用卡 A", shown(m).paymentMethodName)
    }

    // --- 儲存 with an archived card (frame 228-1224) ---

    @Test
    fun aSaveWithACardThatWasArchivedKeepsTheFormShowsTheMessageAndDrawsOnlyTheAccountDebitRow() {
        val m = world.foreignCardForm()
        world.archive(world.cardA)

        val outcome = world.save(m, screen)

        assertEquals(SaveOutcome.Stay("儲存失敗，信用卡(信用卡 A)已封存，請重新選擇。", setOf(com.accountingapp.presentation.FormField.Card)), outcome)
        val view = shown(m)
        assertEquals("儲存失敗，信用卡(信用卡 A)已封存，請重新選擇。", view.banner?.text)
        assertEquals("帳戶扣款", view.paymentMethodName)
        assertEquals(Currency.TWD, view.consumptionCurrency)
        assertEquals(emptyList(), view.cardRows().filterNot { it == RecordCardRow.PaymentMethod })
        assertEquals("20.00", view.form.amountText, "the input stays")
        assertEquals("午餐", view.form.note)
        assertTrue(world.transactionRepo.getAll().isEmpty(), "nothing is saved")
    }

    // --- 刪除 Dialog (frames 230-652, 230-766) ---

    @Test
    fun theDeleteDialogOfACardExpenseShowsTheCardExpenseText() {
        world.save(world.twdCardForm())
        val m = world.opened(world.savedRecord().id)

        assertTrue(m.tapDelete())

        val dialog = assertNotNull(shown(m).deleteDialog)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
    }

    @Test
    fun theDeleteDialogOfARefundShowsTheRefundText() {
        world.save(world.refundForm())
        val m = world.opened(world.savedRecord().id)

        assertTrue(m.tapDelete())

        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算。", assertNotNull(shown(m).deleteDialog).body)
    }

    @Test
    fun theDeleteDialogOfARecordPaidFromTheAccountShowsTheGeneralText() {
        val m = world.expenseForm()
        m.setAmount("500")
        world.save(m)
        val edit = world.opened(world.savedRecord().id)

        assertTrue(edit.tapDelete())

        assertEquals("是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。", assertNotNull(shown(edit).deleteDialog).body)
    }

    // --- an edit of a card record keeps its parts (the note of the review of subtask 14) ---

    @Test
    fun anEditOfAForeignCardExpenseOpenedAsTheCardPageAndTheMonthListOpenItKeepsTheCardTheCurrencyTheCreditedAmountAndTheReward() {
        world.save(world.foreignCardForm())
        val id = world.savedRecord().id
        val unpaidBefore = world.unpaid.of(world.cardA.id, world.today).unpaid
        assertEquals(643, unpaidBefore)

        val m = world.opened(id)
        val opened = shown(m)
        assertEquals("信用卡 A", opened.paymentMethodName)
        assertEquals(Currency.USD, opened.consumptionCurrency)
        assertEquals("643", opened.form.creditedText)
        assertEquals("6", opened.rewardText)
        screen.edit(m) { setNote("晚餐") }
        val outcome = world.save(m, screen)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        val record = world.savedRecord()
        assertEquals(world.cardA.id, record.cardId)
        assertEquals(Currency.USD, record.consumptionCurrency)
        assertEquals(2_000L, record.amount)
        assertEquals(643L, record.twdAmount)
        assertEquals(6L, record.reward)
        assertEquals("晚餐", record.note)
        assertEquals(643, world.unpaid.of(world.cardA.id, world.today).unpaid, "the unpaid amount of the card is right after the edit")
    }

    @Test
    fun anEditThatChangesTheCreditedAmountChangesTheUnpaidAmountOfTheCard() {
        world.save(world.foreignCardForm())
        val m = world.opened(world.savedRecord().id)
        actions.cardHandlers(m).onCredited("650")

        world.save(m, screen)

        assertEquals(650L, world.savedRecord().twdAmount)
        assertEquals(650, world.unpaid.of(world.cardA.id, world.today).unpaid)
    }

    // --- the first open of the form after the first card (the app gives the cards to the form) ---

    @Test
    fun theFirstCardOfTheAppIsOfferedAtOnceByTheFormThatTheScreenBuilds() {
        val fresh = CardScreenWorld()
        val extra = fresh.accounts.create("第二活存", AccountType.CURRENT, 5_000)
        val m = fresh.opened()
        m.selectAccount(extra.id)
        assertFalse(shown(m).showsPaymentMethod, "an account without a card shows no payment method")

        val first = fresh.cardService.create(CardDraft("第一張卡", extra.id))
        val reopened = fresh.opened()
        reopened.selectAccount(extra.id)

        assertEquals(listOf("帳戶扣款", first.name), shown(reopened).paymentMethodOptions.map { it.label })
    }

    // --- the redraw after an edit (lesson of subtask 09: the screen must draw each new value) ---

    @Test
    fun theComposeStateOfTheScreenDrawsThePaymentMethodTheCurrencyTheCreditedAmountAndTheRewardAfterEachEdit() {
        val m = world.expenseForm()
        screen.publish(m)
        val handlers = actions.cardHandlers(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                screen.view?.let { drawn += "${it.paymentMethodName}|${it.consumptionCurrency}|${it.form.creditedText}|${it.rewardText}|${it.cardRows()}" }
            },
        ) { nextFrame ->
            handlers.onPaymentMethod(world.cardA.id); nextFrame()
            m.setAmount("20.00") // typed through the model; the screen publishes at its next edit
            handlers.onConsumptionCurrency("USD"); nextFrame()
            screen.edit(m) { setRate("32.15") }; nextFrame()
            handlers.onCredited("650"); nextFrame()
            handlers.onReward("9"); nextFrame()
            handlers.onRecalculate(); nextFrame()
            handlers.onRecalculate(); nextFrame() // the same state: nothing new is drawn
        }

        val rows = "[PaymentMethod, ConsumptionCurrency, Credited, Reward, Recalculate]"
        // The first draw and one draw for each of the six edits that change a value; the second tap on 重新計算 changes nothing and draws nothing.
        assertEquals(7, drawn.size, drawn.toString())
        assertEquals("帳戶扣款", drawn.first().substringBefore("|"))
        assertTrue(drawn.any { it.startsWith("信用卡 A|TWD|") && it.endsWith("[PaymentMethod, ConsumptionCurrency, Reward, Recalculate]") }, drawn.toString())
        assertTrue(drawn.any { it.startsWith("信用卡 A|USD|") && it.endsWith(rows) }, drawn.toString())
        assertTrue(drawn.any { it.startsWith("信用卡 A|USD|643|6|") }, drawn.toString())
        assertTrue(drawn.any { it.startsWith("信用卡 A|USD|650|7|") }, "the credited amount 650 draws with the reward 7: $drawn")
        assertTrue(drawn.any { it.startsWith("信用卡 A|USD|650|9|") }, "the typed reward draws: $drawn")
        assertEquals("信用卡 A|USD|650|7|$rows", drawn.last(), "the tap on 重新計算 draws the calculated reward")
    }
}

/**
 * The card rows of the record form as the Compose runtime draws them (`RecordFormFields` over a real model): the order of the rows, each
 * text of the frames, the sheets of 付款方式 and 消費幣別, the states of the fetch, the messages, the archived-card message, the delete
 * dialogs, and the dark theme. The window is tall so that the whole form is laid out.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordFormCardContentTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 2600, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = CardScreenWorld()
    private val screen = RecordFormScreenState()
    private val actions = actionsOf(screen)

    private fun show(m: RecordFormModel, dark: Boolean = false) {
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val v = screen.view
                    if (v != null) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                            RecordFormFields(
                                m, v, Modifier.fillMaxWidth(),
                                onChange = { screen.publish(m) },
                                onFetchRate = {}, onRetry = {}, onLink = {}, onOpenStorePicker = {}, onRetryStores = {}, onOpenPastItems = {},
                                card = actions.cardHandlers(m),
                            )
                            v.deleteDialog?.let { dialog -> DeleteConfirmDialog(dialog, onCancel = {}, onConfirm = {}) }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** What the screen shows from top to bottom: a text of a field, its value, its unit, its message. */
    private fun shownTexts(): List<String> =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
            // The value of a field is read after its label and before its unit: its box starts at the top of the field, so it sorts by its value line.
            .sortedWith(compareBy({ it.boundsInRoot.top + if (SemanticsProperties.EditableText in it.config) EDITABLE_OFFSET else 0f }, { it.boundsInRoot.left }))
            .flatMap { node ->
                node.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) }
                    ?: node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            }

    private companion object {
        const val EDITABLE_OFFSET = 15f
    }

    private fun assertShownInOrder(vararg expected: String) {
        val texts = shownTexts()
        var from = 0
        expected.forEach { text ->
            val at = texts.drop(from).indexOf(text)
            assertTrue(at >= 0, "the text [$text] is not on the screen after position $from. Texts: $texts")
            from += at + 1
        }
    }

    private fun assertNotShown(vararg absent: String) {
        val texts = shownTexts()
        absent.forEach { assertFalse(it in texts, "the text [$it] must not show. Texts: $texts") }
    }

    private fun change(block: () -> Unit) {
        compose.runOnUiThread(block)
        compose.waitForIdle()
    }

    private fun pickerOpens(label: String) = compose.onAllNodes(hasClickAction() and hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    // --- frame 228-2: 刷卡支出 新台幣 已填寫 ---

    @Test
    fun theCardExpenseInNewTaiwanDollarDrawsTheRowsOfTheFrameInItsOrder() {
        show(world.twdCardForm())

        assertShownInOrder(
            "類型 *", "日期 *", "2026/11/25", "金額 *", "1,000", "TWD", "帳戶 *", "活存帳戶", "付款方式 *", "信用卡 A", "消費幣別 *", "新台幣",
            "分類 *", "餐飲", "回饋 *", "10", "TWD", "重新計算", "商店", "選填商店", "從過去品項帶入", "新增明細項目", "備註", "午餐",
        )
        assertNotShown("匯率 *", "取得匯率", "入帳金額 *", "外幣金額 *")
    }

    // --- frame 228-105: 刷卡支出 外幣 已填寫 ---

    @Test
    fun theForeignCardExpenseDrawsTheRateTheFetchButtonTheCreditedAmountAndTheRewardInTheOrderOfTheFrame() {
        show(world.foreignCardForm())

        assertShownInOrder(
            "外幣金額 *", "20.00", "USD", "帳戶 *", "活存帳戶", "付款方式 *", "信用卡 A", "消費幣別 *", "USD", "匯率 *", "32.15", "1 USD = ? 新台幣",
            "取得匯率", "入帳金額 *", "643", "TWD", "分類 *", "餐飲", "回饋 *", "6", "TWD", "重新計算", "商店",
        )
    }

    // --- frame 228-223: 修改入帳金額後匯率重算 ---

    @Test
    fun aTypedCreditedAmountDrawsTheRecalculatedRateAndRewardAfterTheEdit() {
        val m = world.foreignCardForm()
        show(m)

        compose.onNode(hasSetTextAction() and hasText("入帳金額 *")).performTextReplacement("650")
        compose.waitForIdle()

        assertShownInOrder("匯率 *", "32.50", "1 USD = ? 新台幣", "取得匯率", "入帳金額 *", "650", "TWD", "回饋 *", "7", "TWD")
    }

    // --- frame 228-341: 取得匯率中 ---

    @Test
    fun whileTheRateIsFetchedTheDateTheAccountThePaymentMethodAndTheConsumptionCurrencyTakeNoTapAndTheValuesStay() {
        val m = world.foreignCardForm()
        show(m)
        assertTrue(pickerOpens("付款方式 *") && pickerOpens("消費幣別 *") && pickerOpens("帳戶 *"))

        change { assertNotNull(m.beginFetchRate()); screen.publish(m) }

        assertFalse(pickerOpens("付款方式 *"), "the payment method takes no tap")
        assertFalse(pickerOpens("消費幣別 *"), "the consumption currency takes no tap")
        assertFalse(pickerOpens("帳戶 *"), "the account takes no tap")
        assertShownInOrder("付款方式 *", "信用卡 A", "消費幣別 *", "USD", "匯率 *", "32.15", "取得匯率", "入帳金額 *", "643", "回饋 *", "6")
    }

    // --- frames 228-460, 228-582, 228-704: the messages of 外幣 ---

    @Test
    fun theRequiredMessagesOfTheForeignAmountTheRateAndTheCreditedAmountShowWhenTheyWereClearedByTheUser() {
        val m = world.foreignCardForm()
        show(m)

        compose.onNode(hasSetTextAction() and hasText("外幣金額 *")).performTextReplacement("")
        compose.onNode(hasSetTextAction() and hasText("匯率 *")).performTextReplacement("")
        compose.onNode(hasSetTextAction() and hasText("入帳金額 *")).performTextReplacement("")
        compose.waitForIdle()

        assertShownInOrder(
            "外幣金額 *", "USD", "請輸入金額", "請輸入金額。", "匯率 *", "請輸入匯率", "請輸入匯率。", "取得匯率", "入帳金額 *", "TWD", "請輸入入帳金額",
            "請輸入入帳金額。", "回饋 *", "TWD", "請輸入回饋", "重新計算",
        )
        assertFalse(screen.view!!.canSave)
        assertFalse(screen.view!!.recalculateEnabled)
    }

    @Test
    fun theFormatMessagesOfTheForeignAmountTheRateAndTheCreditedAmountShow() {
        val m = world.foreignCardForm()
        show(m)

        compose.onNode(hasSetTextAction() and hasText("外幣金額 *")).performTextReplacement("30.123")
        compose.onNode(hasSetTextAction() and hasText("匯率 *")).performTextReplacement("0")
        compose.onNode(hasSetTextAction() and hasText("入帳金額 *")).performTextReplacement("0.5")
        compose.waitForIdle()

        assertShownInOrder(
            "外幣金額 *", "金額須為大於 0 的數字，最多 2 位小數。", "匯率 *", "匯率須為大於 0 的數字，最多 6 位小數。", "取得匯率", "入帳金額 *",
            "入帳金額須為大於 0 的整數。",
        )
    }

    @Test
    fun theLimitMessageOfTheCreditedAmountShowsForAForeignAmountOf999999999_99At32_15() {
        val m = world.foreignCardForm()
        m.setAmount("999999999.99")
        show(m)

        assertShownInOrder("入帳金額 *", "32,150,000,000", "TWD", "入帳金額不可超過 999,999,999。", "回饋 *", "TWD", "請輸入回饋", "重新計算")
        assertFalse(screen.view!!.canSave)
    }

    // --- frames 228-824, 228-929: the messages of 回饋 ---

    @Test
    fun theRequiredMessageOfTheRewardShowsWhenTheUserClearsItAndTheRecalculateButtonStaysOn() {
        val m = world.twdCardForm()
        show(m)

        compose.onNode(hasSetTextAction() and hasText("回饋 *")).performTextReplacement("")
        compose.waitForIdle()

        assertShownInOrder("回饋 *", "TWD", "請輸入回饋", "請輸入回饋。", "重新計算")
        assertTrue(screen.view!!.recalculateEnabled)
        assertFalse(screen.view!!.canSave)
    }

    @Test
    fun theDecimalMessageOfTheRewardShowsForARewardWithDecimals() {
        val m = world.twdCardForm()
        show(m)

        compose.onNode(hasSetTextAction() and hasText("回饋 *")).performTextReplacement("1.5")
        compose.waitForIdle()

        assertShownInOrder("回饋 *", "1.5", "TWD", "回饋須為 0 到 999,999,999 的整數。", "重新計算")
    }

    @Test
    fun aTapOnTheRecalculateButtonDrawsTheCalculatedRewardAndTheMessageGoes() {
        val m = world.twdCardForm()
        show(m)
        compose.onNode(hasSetTextAction() and hasText("回饋 *")).performTextReplacement("1.5")
        compose.waitForIdle()

        compose.onNode(hasClickAction() and hasText("重新計算")).performClick()
        compose.waitForIdle()

        assertShownInOrder("回饋 *", "10", "TWD", "重新計算")
        assertNotShown("回饋須為 0 到 999,999,999 的整數。")
    }

    // --- frame 228-1034: 刷退 已填寫; 228-1129: 該卡沒有回饋率; 274-2: 對帳調整 ---

    @Test
    fun theRefundDrawsThePaymentMethodAndTheConsumptionCurrencyButNoRewardAndNoRecalculateButton() {
        show(world.refundForm())

        assertShownInOrder("金額 *", "300", "TWD", "帳戶 *", "活存帳戶", "付款方式 *", "信用卡 A", "消費幣別 *", "新台幣", "分類 *", "薪資", "商店")
        assertNotShown("回饋 *", "重新計算", "入帳金額 *")
    }

    @Test
    fun theCardWithoutARewardRateDrawsNoRewardAndNoRecalculateButton() {
        show(world.twdCardForm(world.cardB))

        assertShownInOrder("付款方式 *", "信用卡 B", "消費幣別 *", "新台幣", "分類 *", "餐飲", "商店")
        assertNotShown("回饋 *", "重新計算")
    }

    @Test
    fun theCategoryReconciliationAdjustmentDrawsNoRewardAndNoRecalculateButton() {
        val m = world.twdCardForm()
        m.selectCategory(world.reconciliationAdjustment.id)
        show(m)

        assertShownInOrder("分類 *", "對帳調整", "商店")
        assertNotShown("回饋 *", "重新計算")
    }

    // --- the sheets (frames 228-1419, 228-1528, 274-283) ---

    @Test
    fun theTapOnThePaymentMethodOpensTheSheetWithAccountDebitAndTheCardsAndThePickChangesTheField() {
        val m = world.expenseForm()
        show(m)
        assertShownInOrder("付款方式 *", "帳戶扣款")

        compose.onNode(hasClickAction() and hasText("付款方式 *")).performClick()
        compose.waitForIdle()
        assertShownInOrder("付款方式", "帳戶扣款", "信用卡 A", "信用卡 B")
        compose.onAllNodes(hasClickAction() and hasText("信用卡 B")).onFirst().performClick()
        compose.waitForIdle()

        assertShownInOrder("付款方式 *", "信用卡 B", "消費幣別 *", "新台幣")
        assertEquals("信用卡 B", screen.view!!.paymentMethodName)
    }

    @Test
    fun theTapOnTheConsumptionCurrencyOpensTheSheetWithTheElevenOptionsAndThePickDrawsTheForeignRows() {
        val m = world.twdCardForm()
        show(m)

        compose.onNode(hasClickAction() and hasText("消費幣別 *")).performClick()
        compose.waitForIdle()
        assertShownInOrder("消費幣別", "新台幣", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB")
        compose.onAllNodes(hasClickAction() and hasText("USD")).onFirst().performClick()
        compose.waitForIdle()

        assertShownInOrder("外幣金額 *", "1,000", "USD", "消費幣別 *", "USD", "匯率 *", "取得匯率", "入帳金額 *", "回饋 *")
    }

    @Test
    fun theCategorySheetListsTheFixedCategoriesFirstInTheOrderOfTheFrame() {
        show(world.twdCardForm())

        compose.onNode(hasClickAction() and hasText("分類 *")).performClick()
        compose.waitForIdle()

        assertShownInOrder("手續費", "對帳調整", "餐飲", "交通", "購物")
    }

    // --- frame 228-1224: 儲存失敗 信用卡已封存 ---

    @Test
    fun theArchivedCardMessageShowsAboveTheFormAndThePaymentMethodShowsAccountDebitWithNoCurrencyRow() {
        val m = world.twdCardForm()
        world.archive(world.cardA)
        world.save(m, screen)
        show(m)

        assertShownInOrder(
            "儲存失敗，信用卡(信用卡 A)已封存，請重新選擇。", "類型 *", "金額 *", "1,000", "TWD", "帳戶 *", "活存帳戶", "付款方式 *", "帳戶扣款", "分類 *", "餐飲",
            "商店",
        )
        assertNotShown("消費幣別 *", "匯率 *", "入帳金額 *", "回饋 *", "重新計算")
    }

    @Test
    fun theArchivedCardMessageOfAForeignExpenseShowsTheAmountMessageOfNewTaiwanDollarBecauseTheAmountStays() {
        val m = world.foreignCardForm()
        world.archive(world.cardA)
        world.save(m, screen)
        show(m)

        assertShownInOrder("儲存失敗，信用卡(信用卡 A)已封存，請重新選擇。", "金額 *", "20.00", "TWD", "金額須為大於 0 的整數。", "帳戶 *", "付款方式 *", "帳戶扣款")
        assertNotShown("外幣金額 *", "消費幣別 *", "匯率 *", "入帳金額 *")
    }

    // --- frames 274-186, 274-89: 編輯紀錄 ---

    @Test
    fun theEditOfASavedRewardOfACardWithoutARateDrawsTheRewardAndTheRecalculateButtonIsOffWithItsTitle() {
        world.save(world.twdCardForm())
        val id = world.savedRecord().id
        world.cardService.update(world.cardA.id, CardDraft(world.cardA.name, world.checking.id))
        val m = world.opened(id)
        show(m)

        assertShownInOrder("付款方式 *", "信用卡 A", "消費幣別 *", "新台幣", "分類 *", "餐飲", "回饋 *", "10", "TWD", "重新計算")
        val button = compose.onAllNodes(hasText("重新計算")).fetchSemanticsNodes().single()
        assertTrue(button.config.contains(SemanticsProperties.Disabled), "the button takes no tap")
        assertEquals("此信用卡沒有回饋率", button.config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun theEditOfASavedPointsRewardOfACardWithoutARateDrawsTheUnitOfThePointsAccount() {
        val points = world.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val travelCard = world.cardService.create(CardDraft("旅遊卡", world.checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = points.id))
        world.save(world.twdCardForm(travelCard))
        val id = world.savedRecord().id
        world.cardService.update(travelCard.id, CardDraft(travelCard.name, world.checking.id))
        val m = world.opened(id)
        show(m)

        assertShownInOrder("回饋 *", "10", "哩", "重新計算")
    }

    @Test
    fun theEditThatChoosesACardWithoutARateRemovesTheRewardFieldAndItsValue() {
        world.save(world.twdCardForm())
        val m = world.opened(world.savedRecord().id)
        show(m)
        assertShownInOrder("回饋 *", "10", "TWD", "重新計算")

        compose.onNode(hasClickAction() and hasText("付款方式 *")).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction() and hasText("信用卡 B")).onFirst().performClick()
        compose.waitForIdle()

        assertShownInOrder("付款方式 *", "信用卡 B", "消費幣別 *", "新台幣", "分類 *", "餐飲", "商店")
        assertNotShown("回饋 *", "重新計算")
    }

    @Test
    fun theEditFormOfACardExpenseDrawsTheStoredCardTheCurrencyTheCreditedAmountAndTheReward() {
        world.save(world.foreignCardForm())
        show(world.opened(world.savedRecord().id))

        assertShownInOrder(
            "外幣金額 *", "20.00", "USD", "付款方式 *", "信用卡 A", "消費幣別 *", "USD", "匯率 *", "32.15", "入帳金額 *", "643", "TWD", "回饋 *", "6", "TWD",
            "重新計算",
        )
    }

    // --- the delete dialogs (frames 230-652, 230-766) ---

    @Test
    fun theDeleteDialogOfACardExpenseDrawsItsTitleTextAndButtons() {
        world.save(world.twdCardForm())
        val m = world.opened(world.savedRecord().id)
        m.tapDelete()
        show(m)

        assertShownInOrder(
            "刪除", "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。", "取消", "確認",
        )
    }

    @Test
    fun theDeleteDialogOfARefundDrawsItsTitleTextAndButtons() {
        world.save(world.refundForm())
        val m = world.opened(world.savedRecord().id)
        m.tapDelete()
        show(m)

        assertShownInOrder("刪除", "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算。", "取消", "確認")
        assertNotShown("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。")
    }

    // --- the dark theme: the same rows and texts ---

    @Test
    fun theDarkThemeDrawsTheSameRowsAndTextsAsTheLightTheme() {
        show(world.foreignCardForm(), dark = true)

        assertShownInOrder(
            "外幣金額 *", "20.00", "USD", "付款方式 *", "信用卡 A", "消費幣別 *", "USD", "匯率 *", "32.15", "1 USD = ? 新台幣", "取得匯率", "入帳金額 *", "643",
            "TWD", "回饋 *", "6", "TWD", "重新計算",
        )
    }
}

/**
 * The card rows of the record form as a phone lays them out, through the whole app: the app gives its cards to the form, so the first card of
 * the app shows as a payment method at once (the first-open path), and no text of the rows wraps or is cut at a font scale up to the largest
 * (the layout audit of `main`).
 */
class RecordFormCardLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "新增收支紀錄", "編輯收支紀錄", "返回", "類型 *", "支出", "收入", "轉帳", "取得匯率", "重新計算", "從過去品項帶入", "新增明細項目", "刪除", "取消", "儲存",
    )
    private val messages = setOf("*。", "1 USD = *")

    private fun seedWithCard(): Seeded {
        lateinit var seeded: Seeded
        seed { s ->
            seeded = seedTypical(s, today)
            s.cards.create(CardDraft("信用卡 A", seeded.salary, rewardRate = RewardRate.parse("1"), rewardAccountId = seeded.salary))
            s.cards.create(CardDraft("信用卡 B", seeded.salary))
        }
        return seeded
    }

    private fun openAddForm() {
        open()
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settleOptions()
    }

    @Test
    fun theFirstCardOfTheAppShowsAsAPaymentMethodAndACardExpenseShowsItsRowsWhole() {
        seedWithCard()
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        waitFor("付款方式 *")
        pick("付款方式 *", "信用卡 A")
        waitFor("消費幣別 *")
        pick("分類 *", "餐飲")
        type("金額 *", "1000")
        waitFor("回饋 *")

        val page = check("card expense", Allowed(wraps = messages), tight + setOf("付款方式 *", "消費幣別 *", "回饋 *"))

        assertEquals(listOf("10"), page.texts.filter { it.editable && it.text == "10" }.map { it.text })
        page.control("重新計算")
    }

    /** The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws). */
    private fun drawWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    /** Scrolls the form (a click target or a text field with [label]) into the window, then reads the screen again. */
    private fun scrolledTo(label: String): LayoutAudit {
        runCatching { compose.onAllNodes(hasClickAction() and hasText(label))[0].performScrollTo() }
        compose.waitForIdle()
        return audit()
    }

    /**
     * The add form of a card expense drawn under one scheme, with the values of `style.json` of the record feature (frame 228-2): the pixel left of the
     * fields is the page, the pixel in the top bar left of its back arrow is the surface, the left edge of the field 付款方式 is its 1dp border (the
     * `border` colour), the inside of that field is not filled (the page shows through, as the frame draws it), and the filled 儲存 is the accent colour.
     */
    private fun assertColoursOfTheCardForm(dark: Boolean, background: Color, surface: Color, border: Color, accent: Color) {
        seedWithCard()
        open(dark)
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settleOptions()
        pick("帳戶 *", "薪資帳戶")
        waitFor("付款方式 *")
        pick("付款方式 *", "信用卡 A")
        waitFor("消費幣別 *")
        pick("分類 *", "餐飲")
        type("金額 *", "1000")
        waitFor("回饋 *")
        settle()

        val density = compose.density.density
        fun pixel(bitmap: Bitmap, xDp: Float, yDp: Float) = bitmap.getPixel((xDp * density).toInt(), (yDp * density).toInt())

        val top = audit()
        val bar = top.text("新增收支紀錄").box
        val barBitmap = drawWindow()
        assertEquals(background.toArgb(), pixel(barBitmap, 4f, phone.heightDp / 2f), "the page background")
        assertEquals(surface.toArgb(), pixel(barBitmap, 4f, (bar.top + bar.bottom) / 2), "the fill of the top bar")

        val fieldPage = scrolledTo("付款方式 *")
        val label = fieldPage.text("付款方式 *").box
        val fieldBitmap = drawWindow()
        val middle = (label.top + label.bottom) / 2
        // The field box starts 16dp left of its label (the page padding); its border is the 1dp line at that edge.
        assertEquals(border.toArgb(), pixel(fieldBitmap, label.left - 15.5f, middle), "the border of the field 付款方式")
        assertEquals(background.toArgb(), pixel(fieldBitmap, phone.widthDp * 0.6f, middle), "the inside of the field 付款方式 (not filled)")

        val savePage = scrolledTo("儲存")
        val saveRect = savePage.control("儲存").rect
        assertEquals(accent.toArgb(), pixel(drawWindow(), saveRect.left + 8, (saveRect.top + saveRect.bottom) / 2), "the fill of 儲存")
    }

    /**
     * The add form of an expense of the foreign-currency account drawn under one scheme: the read-only field 新台幣價值 (frame node 75:220 of the form,
     * the only filled field of the form) is filled with the surface colour of `style.json`, while the page beside it is the background colour.
     */
    private fun assertColoursOfTheFilledField(dark: Boolean, background: Color, surface: Color) {
        seedWithCard()
        open(dark)
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settleOptions()
        pick("帳戶 *", "美元帳戶")
        waitFor("新台幣價值")
        settle()

        val density = compose.density.density
        runCatching { compose.onAllNodes(hasText("新台幣價值"))[0].performScrollTo() }
        compose.waitForIdle()
        val page = audit()
        val label = page.text("新台幣價值").box
        val bitmap = drawWindow()
        val middle = (label.top + label.bottom) / 2
        assertEquals(surface.toArgb(), bitmap.getPixel((phone.widthDp * 0.7f * density).toInt(), (middle * density).toInt()), "the fill of the field 新台幣價值")
        assertEquals(background.toArgb(), bitmap.getPixel((4 * density).toInt(), (middle * density).toInt()), "the page beside the field 新台幣價值")
    }

    @Test
    fun theCardFormUnderTheLightSchemeDrawsTheBackgroundTheBarTheFieldBorderAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheCardForm(dark = false, background = Color(0xFFF4FAF8), surface = Color(0xFFFFFFFF), border = Color(0xFFD5E3DF), accent = Color(0xFF00796B))
    }

    @Test
    fun theCardFormUnderTheDarkSchemeDrawsTheBackgroundTheBarTheFieldBorderAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheCardForm(dark = true, background = Color(0xFF0F1514), surface = Color(0xFF18211F), border = Color(0xFF2C3A37), accent = Color(0xFF4FD8C4))
    }

    @Test
    fun theFilledFieldOfTheFormUnderTheLightSchemeIsFilledWithTheSurfaceOfStyleJson() {
        assertColoursOfTheFilledField(dark = false, background = Color(0xFFF4FAF8), surface = Color(0xFFFFFFFF))
    }

    @Test
    fun theFilledFieldOfTheFormUnderTheDarkSchemeIsFilledWithTheSurfaceOfStyleJson() {
        assertColoursOfTheFilledField(dark = true, background = Color(0xFF0F1514), surface = Color(0xFF18211F))
    }

    @Test
    fun aForeignCardExpenseShowsTheRateTheCreditedAmountAndTheRewardWhole() {
        seedWithCard()
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        pick("付款方式 *", "信用卡 A")
        pick("消費幣別 *", "USD")
        pick("分類 *", "餐飲")
        type("外幣金額 *", "9999999.99")
        type("匯率 *", "32.123456")
        waitFor("入帳金額 *")

        check("foreign card expense", Allowed(wraps = messages), tight + setOf("付款方式 *", "消費幣別 *", "外幣金額 *", "入帳金額 *", "回饋 *"))
    }

    @Test
    fun theEditFormOfACardExpenseOpenedFromTheMonthListShowsItsCardAndTheDeleteDialogShowsTheCardExpenseText() {
        seed { s ->
            // Only this record is in the month, so that its row is on the first screen of the list.
            val salary = s.accounts.create("薪資帳戶", AccountType.CURRENT, 85_000).id
            val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }.id
            val card = s.cards.create(CardDraft("信用卡 A", salary, rewardRate = RewardRate.parse("1"), rewardAccountId = salary))
            s.transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 1_000, salary, categoryId = food, note = "刷卡午餐", cardId = card.id))
        }
        open()
        tab("月份")
        waitFor("紀錄清單")
        settle()
        tap("商店 - · 備註 刷卡午餐") // the line of the store and the note of the row of the card expense
        waitFor("編輯收支紀錄")
        waitFor("付款方式 *")
        settleOptions()
        waitFor("信用卡 A")
        waitFor("回饋 *")

        val page = check("edit card expense", Allowed(wraps = messages), tight + setOf("付款方式 *", "消費幣別 *", "回饋 *"))
        assertOneRow("button row", page.control("刪除").rect, page.control("取消").rect, page.control("儲存").rect)

        tap("刪除")
        waitFor("確認")
        val dialog = check(
            "delete dialog of a card expense",
            Allowed(wraps = messages + "是否確認刪除*"), setOf("刪除", "取消", "確認"), top = true,
        )
        dialog.textStarting("是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算")
    }

    @Test
    fun theMessagesOfTheCardRowsShowWhole() {
        seedWithCard()
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        pick("付款方式 *", "信用卡 A")
        pick("消費幣別 *", "USD")
        type("外幣金額 *", "30.123")
        type("匯率 *", "0")
        type("入帳金額 *", "0.5")

        check("card messages", Allowed(wraps = messages), tight + setOf("付款方式 *", "消費幣別 *", "外幣金額 *", "入帳金額 *", "回饋 *"))
    }
}

/**
 * The files of the card rows take colours, font sizes, and the font family from the TealFinance theme only (the stack rule "no screen holds a
 * literal colour, font size, or font family"). `RecordScreens.kt` also holds the month page of `main`; two lines of its month text style
 * (the import of `TextUnit` and the line height that the style derives from its line box) are the only ones that the scan finds there.
 */
class RecordFormCardThemeOnlyTest {
    private val monthTextStyleLines = setOf(
        "import androidx.compose.ui.unit.TextUnit",
        "val lineHeight: TextUnit get() = lineBox.value.sp",
    )

    @Test
    fun theFilesOfTheCardRowsHoldNoLiteralColourFontSizeOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecordScreens.kt", "RecordFormScreenState.kt", "RecordFormSheetActions.kt"))
            .filterNot { line -> monthTextStyleLines.any { line.endsWith(it) } }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the record form files:\n${found.joinToString("\n")}")
    }
}
