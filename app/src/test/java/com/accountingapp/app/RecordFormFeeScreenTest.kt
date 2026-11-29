package com.accountingapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.SaveOutcome
import com.accountingapp.presentation.StoreSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A record repository that can be told to fail the read of the records with their line items (the failed read of 從過去品項帶入). */
private class FeeItemsReadFailingRepository(private val inner: TransactionRepository = InMemoryTransactionRepository()) : TransactionRepository {
    var failItemsRead = false

    override fun get(id: String): Transaction? = inner.get(id)
    override fun getAll(): List<Transaction> = inner.getAll()
    override fun getAllWithItems(): List<Transaction> {
        if (failItemsRead) throw IllegalStateException("read failed")
        return inner.getAllWithItems()
    }

    override fun save(transaction: Transaction) = inner.save(transaction)
    override fun delete(id: String) = inner.delete(id)
}

/** A place on the earth `metres` north of [from] (one degree of latitude is 111,195 m), for the distance texts of the distance order. */
private fun north(from: GeoPoint, metres: Double) = GeoPoint(from.latitude + metres / 111_195.0, from.longitude)

/**
 * The services over in-memory stores for the tests of the fee of a transfer and of the two sheets of the record form screen. Frame values
 * (`stage-4 新增紀錄 轉帳 手續費 ...`): 活存帳戶 with NT$ 3,000 and a minimum balance of NT$ 1,000, 現金, 美元帳戶 and 美元定存 (USD),
 * today 2026/11/25, the stores and past items of the frames of the sheets.
 */
private class FeeWorld {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = FeeItemsReadFailingRepository()
    val storeRepo = InMemoryStoreRepository()
    val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    val categories = CategoryService(categoryRepo)
    val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo)
    val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    val storeService = StoreService(storeRepo, transactionRepo)
    val today = CalendarDate(2026, 11, 25)

    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val bank: Account = accounts.create("活存帳戶", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
    val cash: Account = accounts.create("現金", AccountType.CASH, 0)
    val usd: Account = accounts.create("美元帳戶", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))
    val usdDeposit: Account = accounts.create("美元定存", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))

    fun store(name: String, at: GeoPoint? = null): Store = storeService.add(StoreDraft(name, at))

    fun record(store: Store, date: CalendarDate, account: Account = bank, vararg items: Pair<String, Long>) {
        val lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) }
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, requireNotNull(LineItems.amountOf(lineItems, 0)), account.id,
                categoryId = food.id, lineItems = lineItems, storeId = store.id,
                rate = if (account.currency == Currency.USD) ExchangeRate.parse("32") else null,
            ),
        )
    }

    fun newModel(editId: String? = null, location: LocationSource? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId, stores = storeService,
        location = location ?: com.accountingapp.presentation.NoLocationSource,
    )

    /** An open form with the reads applied, as the screen does. */
    fun opened(editId: String? = null, location: LocationSource? = null): RecordFormModel {
        val m = newModel(editId, location)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    /** A transfer form from [from] to [to] with the amount (frame `stage-4 新增紀錄 轉帳 手續費 空白` without the fee). */
    fun transferForm(from: Account? = bank, to: Account? = cash, amount: String = "1000"): RecordFormModel = opened().also {
        it.setType(TransactionType.TRANSFER)
        if (from != null) it.selectAccount(from.id)
        if (to != null) it.selectToAccount(to.id)
        if (amount.isNotEmpty()) it.setAmount(amount)
    }

    /** The form of frame `stage-4 新增紀錄 轉帳 同一種外幣 手續費 需填匯率`: USD 100.00 from 美元帳戶 to 美元定存, fee USD 1.00, no rate. */
    fun usdPairForm(): RecordFormModel = transferForm(usd, usdDeposit, "100.00").also { it.setFee("1.00") }

    /** The form of frame `stage-4 新增紀錄 轉帳 手續費 外幣轉新台幣 已填寫`: USD 100.00 from 美元帳戶 to 活存帳戶 at 32.15, fee USD 1.00. */
    fun usdToTwdForm(): RecordFormModel = transferForm(usd, bank, "100.00").also {
        it.setRate("32.15")
        it.setFee("1.00")
    }

    /** Saves [m] as the screen does: the mask, the write, then the new state. */
    fun save(m: RecordFormModel, screen: RecordFormScreenState = RecordFormScreenState()): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        screen.publish(m)
        val result = m.finishSave(m.performSave(request))
        screen.publish(m)
        return result
    }
}

private val located: (GeoPoint) -> LocationSource = { at ->
    object : LocationSource {
        override suspend fun permissionGranted() = true
        override suspend fun positionOrNull(): GeoPoint? = at
    }
}

private val deniedSource = object : LocationSource {
    override suspend fun permissionGranted() = false
    override suspend fun positionOrNull(): GeoPoint? = null
}

private val unavailableSource = object : LocationSource {
    override suspend fun permissionGranted() = true
    override suspend fun positionOrNull(): GeoPoint? = null
}

private val direct = object : BlockingRunner {
    override suspend fun <T> run(block: () -> T): T = block()
}

private fun actionsOf(screen: RecordFormScreenState) =
    RecordFormSheetActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), direct, io = EmptyCoroutineContext)

/**
 * What the record form screen decides about the fee of a transfer (收支紀錄-新增編輯.md 表單 欄位「手續費」「匯率」, 情境「修改手續費」「變更帳戶」;
 * frames `stage-4 新增紀錄 轉帳 手續費 ...` of `transaction-record/design/figma.json`; decisions D-96, D-97, D-114). The rules are asserted in `:shared`
 * (`RecordFormTransferFeeTest`); here the screen takes them and decides which rows it draws, in which order, and what each row says.
 */
class RecordFormFeeScreenTest {
    private val world = FeeWorld()
    private val screen = RecordFormScreenState()

    private fun shown(m: RecordFormModel): RecordFormView {
        screen.publish(m)
        return assertNotNull(screen.view)
    }

    private fun RecordFormView.transferRows() = recordTransferRows(this)

    // --- 手續費 shows for a transfer only ---

    @Test
    fun theFeeRowDrawsForATransferAndForNoOtherType() {
        val transfer = world.opened().also { it.setType(TransactionType.TRANSFER) }
        assertNotNull(recordFeeField(shown(transfer)))

        val expense = world.opened().also { it.selectAccount(world.bank.id) }
        assertNull(recordFeeField(shown(expense)))
        assertFalse(RecordTransferRow.Fee in shown(expense).transferRows())

        val income = world.opened().also { it.setType(TransactionType.INCOME); it.selectAccount(world.bank.id) }
        assertNull(recordFeeField(shown(income)))
        assertEquals(emptyList(), shown(income).transferRows())
    }

    @Test
    fun anExpenseOfAForeignAccountDrawsItsRateFieldInTheFormButNoTransferRow() {
        val m = world.opened().also { it.selectAccount(world.usd.id); it.selectCategory(world.food.id) }
        val view = shown(m)

        assertTrue(view.showsRate, "the expense of a foreign account has a rate of its own")
        assertEquals(emptyList(), view.transferRows(), "the rate row after 轉入帳戶 is for a transfer only")
        assertNull(recordFeeField(view))
    }

    @Test
    fun theFeeFieldOfAFreshTransferHasTheLabelThePlaceholderAndNoValue() {
        val field = assertNotNull(recordFeeField(shown(world.opened().also { it.setType(TransactionType.TRANSFER) })))

        assertEquals("手續費", field.label)
        assertEquals("選填手續費", field.placeholder)
        assertEquals("", field.text)
        assertNull(field.error)
    }

    @Test
    fun theUnitOfTheFeeIsTheCurrencyCodeOfTheSourceAccountAndNoneBeforeASourceIsChosen() {
        assertNull(assertNotNull(recordFeeField(shown(world.transferForm(from = null, to = null, amount = "")))).unit)
        assertEquals("TWD", recordFeeField(shown(world.transferForm(world.bank, world.cash)))?.unit)
        assertEquals("USD", recordFeeField(shown(world.usdPairForm()))?.unit)
    }

    @Test
    fun theUnitOfTheFeeOfAUsdToTwdTransferIsUsdAndOfATwdToUsdTransferIsTwd() {
        assertEquals("USD", recordFeeField(shown(world.usdToTwdForm()))?.unit)

        val toUsd = world.transferForm(world.bank, world.usd).also { it.setRate("32.15") }
        assertEquals("TWD", recordFeeField(shown(toUsd))?.unit)
    }

    // --- the order of the rows after 轉入帳戶 ---

    @Test
    fun aTransferBetweenTwoTwdAccountsDrawsOnlyTheFeeAfterTheTargetAccount() {
        assertEquals(listOf(RecordTransferRow.Fee), shown(world.transferForm()).transferRows())
    }

    @Test
    fun aTransferBetweenTwdAndAForeignAccountDrawsTheRateTheAmountInAndThenTheFee() {
        val toUsd = world.transferForm(world.bank, world.usd).also { it.setRate("32.15") }
        assertEquals(listOf(RecordTransferRow.Rate, RecordTransferRow.AmountIn, RecordTransferRow.Fee), shown(toUsd).transferRows())
        assertEquals(listOf(RecordTransferRow.Rate, RecordTransferRow.AmountIn, RecordTransferRow.Fee), shown(world.usdToTwdForm()).transferRows())
    }

    @Test
    fun aTransferBetweenTwoAccountsOfOneForeignCurrencyDrawsTheRateOnlyWhileTheFeeIsMoreThanZero() {
        val m = world.transferForm(world.usd, world.usdDeposit, "100.00")
        assertEquals(listOf(RecordTransferRow.Fee), shown(m).transferRows(), "no fee")

        m.setFee("0")
        assertEquals(listOf(RecordTransferRow.Fee), shown(m).transferRows(), "fee 0")

        m.setFee("0.00")
        assertEquals(listOf(RecordTransferRow.Fee), shown(m).transferRows(), "fee 0.00")

        m.setFee("1.00")
        assertEquals(listOf(RecordTransferRow.Rate, RecordTransferRow.Fee), shown(m).transferRows(), "fee 1.00: no 轉入金額, the rate comes before the fee")

        m.setFee("")
        assertEquals(listOf(RecordTransferRow.Fee), shown(m).transferRows(), "the fee is empty again")
    }

    @Test
    fun theRateOfTheFeeStartsEmptyAndGoesWithTheFeeWhenItIsClearedAgain() {
        val m = world.usdPairForm()
        assertEquals("", shown(m).form.rateText)

        m.setRate("32.15")
        assertEquals("32.15", shown(m).form.rateText)

        m.setFee("0")
        assertEquals("", shown(m).form.rateText, "the rate is cleared with the fee")
        m.setFee("2.50")
        assertEquals("", shown(m).form.rateText, "and starts empty again")
    }

    @Test
    fun aTransferBetweenTwoDifferentForeignCurrenciesDrawsNoRateAndNoAmountInButStillTheFee() {
        val eur = world.accounts.create("歐元帳戶", AccountType.CURRENT, 10_000, currency = Currency.EUR, initialRate = ExchangeRate.parse("35"))
        val m = world.transferForm(world.usd, eur, "100.00").also { it.setFee("1.00") }

        assertEquals(listOf(RecordTransferRow.Fee), shown(m).transferRows())
        assertEquals("不支援兩種不同外幣之間的轉帳。", shown(m).toAccountError)
    }

    // --- the messages and the save button ---

    @Test
    fun aFeeWithDecimalsOnATwdSourceDrawsItsMessageAndTheSaveButtonIsOff() {
        val m = world.transferForm().also { it.setFee("10.5") }
        val view = shown(m)

        assertEquals("手續費須為 0 或大於 0 的整數。", recordFeeField(view)?.error)
        assertEquals(SaveButtonLook.DISABLED, view.saveButton)
    }

    @Test
    fun aFeeAbove999999999DrawsTheLimitMessageAndTheSaveButtonIsOff() {
        val m = world.transferForm().also { it.setFee("1000000000") }
        val view = shown(m)

        assertEquals("手續費不可超過 999,999,999。", recordFeeField(view)?.error)
        assertEquals(SaveButtonLook.DISABLED, view.saveButton)
    }

    @Test
    fun theFeeMessageGoesWhenTheFeeIsValidAndTheSaveButtonIsOnAgain() {
        val m = world.transferForm().also { it.setFee("10.5") }
        assertNotNull(recordFeeField(shown(m))?.error)

        m.setFee("15")

        assertNull(recordFeeField(shown(m))?.error)
        assertEquals(SaveButtonLook.ENABLED, shown(m).saveButton)
    }

    @Test
    fun theSaveButtonOfAFeePairIsOffUntilTheRateIsTyped() {
        val m = world.usdPairForm()
        assertEquals(SaveButtonLook.DISABLED, shown(m).saveButton)

        m.setRate("32.15")

        assertEquals(SaveButtonLook.ENABLED, shown(m).saveButton)
    }

    // --- a type switch and an edit ---

    @Test
    fun theTypeSwitchClearsTheFeeAndTheRowDrawsEmptyWhenTheTransferComesBack() {
        val m = world.transferForm().also { it.setFee("15") }
        assertEquals("15", recordFeeField(shown(m))?.text)

        m.setType(TransactionType.EXPENSE)
        assertNull(recordFeeField(shown(m)))
        m.setType(TransactionType.TRANSFER)

        assertEquals("", recordFeeField(shown(m))?.text)
    }

    @Test
    fun theEditFormOfASavedTransferDrawsItsFeeAndTheUnitWithTheTypeOff() {
        val saved = world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, world.today, 1_000, world.bank.id, toAccountId = world.cash.id, fee = 15),
        )
        val m = world.opened(editId = saved.id)
        val view = shown(m)

        assertEquals("15", recordFeeField(view)?.text)
        assertEquals("TWD", recordFeeField(view)?.unit)
        assertFalse(view.typeEnabled)
    }

    @Test
    fun theFirstOpenOfAnEditDrawsTheFeeRightAfterTheRecordReadAndBeforeTheOptionsAreRead() {
        val saved = world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, world.today, 1_000, world.bank.id, toAccountId = world.cash.id, fee = 15),
        )
        val m = world.newModel(editId = saved.id)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))

        assertEquals("15", recordFeeField(shown(m))?.text, "the fee shows after the record read")
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        assertEquals("15", recordFeeField(shown(m))?.text, "and still after the options are read")
    }

    @Test
    fun anEditOfAUsdFeePairDrawsTheRateRowWithTheSavedRateAndTheFee() {
        val saved = world.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, world.today, 10_000, world.usd.id, toAccountId = world.usdDeposit.id,
                rate = ExchangeRate.parse("32.15"), fee = 100,
            ),
        )
        val view = shown(world.opened(editId = saved.id))

        assertEquals(listOf(RecordTransferRow.Rate, RecordTransferRow.Fee), view.transferRows())
        assertEquals("32.15", view.form.rateText)
        assertEquals("1.00", recordFeeField(view)?.text)
        assertEquals("USD", recordFeeField(view)?.unit)
    }

    // --- the redraw after an edit ---

    @Test
    fun theComposeStateOfTheScreenDrawsTheFeeTheRateRowAndTheMessageAfterEachEdit() {
        val m = world.transferForm(world.usd, world.usdDeposit, "100.00")
        screen.publish(m)
        val drawn = mutableListOf<String>()

        withComposition(
            draw = {
                screen.view?.let { v -> drawn += "${recordFeeField(v)?.text}|${recordFeeField(v)?.error}|${v.transferRows()}" }
            },
        ) { nextFrame ->
            screen.edit(m) { setFee("1.00") }; nextFrame()
            screen.edit(m) { setFee("1.005") }; nextFrame()
            screen.edit(m) { setFee("0") }; nextFrame()
            screen.edit(m) { setFee("0") }; nextFrame() // the same state: nothing new is drawn
        }

        // The first draw and one draw for each of the three edits that change a value.
        assertEquals(
            listOf(
                "|null|[Fee]",
                "1.00|null|[Rate, Fee]",
                "1.005|手續費須為 0 或大於 0 的數字，最多 2 位小數。|[Rate, Fee]",
                "0|null|[Fee]",
            ),
            drawn,
        )
    }

    // --- the minimum balance dialog with a fee (frame 230-557) ---

    @Test
    fun aTransferOfNt1990WithTheFee15From3000ShowsTheDialogLineWithTheBalanceAfter995AndSavesNothingYet() {
        val m = world.transferForm(world.bank, world.cash, "1990").also { it.setFee("15") }

        val outcome = world.save(m, screen)

        assertIs<SaveOutcome.ConfirmMinimum>(outcome)
        val dialog = assertNotNull(assertNotNull(screen.view).minimumDialog)
        assertEquals("餘額低於存款下限", dialog.title)
        assertEquals("儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", dialog.body)
        assertEquals(listOf("活存帳戶：儲存後餘額 NT$ 995，存款下限 NT$ 1,000"), dialog.lines.map { it.text })
        assertEquals("返回修改", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
        assertEquals(emptyList(), world.transactionRepo.getAll())
    }
}

/**
 * The fee of a transfer as the Compose runtime draws it (`RecordFormFields` over a real model): the frames `stage-4 新增紀錄 轉帳 手續費 ...`, the
 * messages, the typing path that shows and hides the rate row, the minimum balance dialog, and the dark theme. The window is tall so that the whole
 * form is laid out.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordFormFeeContentTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 2600, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = FeeWorld()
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
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shownTexts(): List<String> =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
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

    private fun fieldCount(label: String) = compose.onAllNodes(hasSetTextAction() and hasText(label)).fetchSemanticsNodes().size

    // --- frame 230-2: 手續費 空白 ---

    @Test
    fun theBlankTransferDrawsTheFeeFieldWithItsPlaceholderAndUnitBetweenTheTargetAccountAndTheNote() {
        show(world.transferForm())

        assertShownInOrder("類型 *", "日期 *", "2026/11/25", "金額 *", "1,000", "TWD", "轉出帳戶 *", "活存帳戶", "轉入帳戶 *", "現金", "手續費", "選填手續費", "備註")
        assertTrue(shownTexts().count { it == "TWD" } == 2, "TWD beside the amount and beside the fee: ${shownTexts()}")
        assertNotShown("匯率 *", "取得匯率", "轉入金額 *", "重新計算", "付款方式 *")
        // The hint of `screens.json` that no frame shows is not drawn.
        assertNotShown("單位 TWD（轉出帳戶的幣別）；空白或 0 表示沒有手續費")
    }

    // --- frame 230-76: 手續費 已填寫 ---

    @Test
    fun theTransferWithTheFee15DrawsTheValueAndTheUnit() {
        show(world.transferForm(amount = "1990").also { it.setFee("15") })

        assertShownInOrder("金額 *", "1,990", "TWD", "轉入帳戶 *", "現金", "手續費", "15", "TWD", "備註")
        assertNotShown("手續費須為 0 或大於 0 的整數。")
    }

    // --- frame 230-150: 外幣轉新台幣 已填寫 ---

    @Test
    fun theUsdToTwdTransferDrawsTheRateTheFetchButtonTheAmountInAndThenTheFeeInUsd() {
        show(world.usdToTwdForm())

        assertShownInOrder(
            "轉出金額 *", "100.00", "USD", "轉出帳戶 *", "美元帳戶", "轉入帳戶 *", "活存帳戶", "匯率 *", "32.15", "1 USD = ? 新台幣", "取得匯率",
            "轉入金額 *", "3,215", "TWD", "手續費", "1.00", "USD", "備註",
        )
    }

    // --- frame 230-239: 同一種外幣 手續費 需填匯率 ---

    @Test
    fun theUsdPairWithAFeeAndNoRateDrawsTheEmptyRateTheFetchButtonAndTheFeeButNoAmountIn() {
        show(world.usdPairForm())

        assertShownInOrder(
            "金額 *", "100.00", "USD", "轉出帳戶 *", "美元帳戶", "轉入帳戶 *", "美元定存", "匯率 *", "請輸入匯率", "1 USD = ? 新台幣", "取得匯率",
            "手續費", "1.00", "USD", "備註",
        )
        assertNotShown("轉出金額 *", "轉入金額 *", "單位 USD（轉出帳戶的幣別）；空白或 0 表示沒有手續費")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    // --- frame 230-322: 同一種外幣 手續費 匯率已填 ---

    @Test
    fun theUsdPairWithTheRateTypedDrawsTheRateAndTheSaveButtonIsOn() {
        show(world.usdPairForm().also { it.setRate("32.15") })

        assertShownInOrder("轉入帳戶 *", "美元定存", "匯率 *", "32.15", "1 USD = ? 新台幣", "取得匯率", "手續費", "1.00", "USD", "備註")
        assertEquals(SaveButtonLook.ENABLED, assertNotNull(screen.view).saveButton)
    }

    // --- frames 230-405, 230-481: the messages ---

    @Test
    fun aFeeOf10Point5OnATwdSourceDrawsTheIntegerMessageUnderTheFee() {
        show(world.transferForm().also { it.setFee("10.5") })

        assertShownInOrder("手續費", "10.5", "TWD", "手續費須為 0 或大於 0 的整數。", "備註")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    @Test
    fun aFeeOf1000000000DrawsTheLimitMessageUnderTheFeeWithTheThousandsSeparator() {
        show(world.transferForm().also { it.setFee("1000000000") })

        assertShownInOrder("手續費", "1,000,000,000", "TWD", "手續費不可超過 999,999,999。", "備註")
        assertEquals(SaveButtonLook.DISABLED, assertNotNull(screen.view).saveButton)
    }

    // --- typing on the screen ---

    @Test
    fun typingTheFeeInTheFieldDrawsTheRateRowOfAUsdPairAndClearingItRemovesTheRow() {
        show(world.transferForm(world.usd, world.usdDeposit, "100.00"))
        assertNotShown("匯率 *", "取得匯率")

        compose.onNode(hasSetTextAction() and hasText("手續費")).performTextReplacement("1.00")
        compose.waitForIdle()
        assertShownInOrder("轉入帳戶 *", "美元定存", "匯率 *", "請輸入匯率", "1 USD = ? 新台幣", "取得匯率", "手續費", "1.00", "USD")

        compose.onNode(hasSetTextAction() and hasText("手續費")).performTextReplacement("")
        compose.waitForIdle()
        assertNotShown("匯率 *", "取得匯率")
        assertEquals("", assertNotNull(screen.view).form.rateText)
    }

    @Test
    fun typingTheFeeOf10Point5DrawsTheMessageAtOnceAndTheFeeOf15TakesItAway() {
        show(world.transferForm())

        compose.onNode(hasSetTextAction() and hasText("手續費")).performTextReplacement("10.5")
        compose.waitForIdle()
        assertShownInOrder("手續費", "10.5", "手續費須為 0 或大於 0 的整數。")

        compose.onNode(hasSetTextAction() and hasText("手續費")).performTextReplacement("15")
        compose.waitForIdle()
        assertNotShown("手續費須為 0 或大於 0 的整數。")
        assertEquals("15", assertNotNull(screen.view).feeText)
    }

    @Test
    fun theTypeSwitchOnTheScreenRemovesTheFeeFieldAndItComesBackEmpty() {
        show(world.transferForm().also { it.setFee("15") })
        assertEquals(1, fieldCount("手續費"))

        compose.onNode(hasClickAction() and hasText("支出")).performClick()
        compose.waitForIdle()
        assertEquals(0, fieldCount("手續費"))

        compose.onNode(hasClickAction() and hasText("轉帳")).performClick()
        compose.waitForIdle()
        assertEquals(1, fieldCount("手續費"))
        assertEquals("", assertNotNull(screen.view).feeText)
    }

    @Test
    fun anExpenseDrawsNoFeeField() {
        show(world.opened().also { it.selectAccount(world.bank.id); it.selectCategory(world.food.id) })

        assertEquals(0, fieldCount("手續費"))
        assertNotShown("手續費", "選填手續費")
    }

    @Test
    fun theEditFormOfASavedTransferDrawsTheSavedFee() {
        val saved = world.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, world.today, 1_990, world.bank.id, toAccountId = world.cash.id, fee = 15),
        )
        show(world.opened(editId = saved.id))

        assertShownInOrder("轉入帳戶 *", "現金", "手續費", "15", "TWD", "備註")
    }

    // --- the dark theme ---

    @Test
    fun theDarkThemeDrawsTheSameRowsAndTextsOfTheFeeFrames() {
        show(world.usdToTwdForm(), dark = true)

        assertShownInOrder(
            "轉出金額 *", "100.00", "USD", "轉出帳戶 *", "美元帳戶", "轉入帳戶 *", "活存帳戶", "匯率 *", "32.15", "1 USD = ? 新台幣", "取得匯率",
            "轉入金額 *", "3,215", "TWD", "手續費", "1.00", "USD", "備註",
        )
    }

    @Test
    fun theDarkThemeDrawsTheMessageOfAWrongFee() {
        show(world.transferForm().also { it.setFee("10.5") }, dark = true)

        assertShownInOrder("手續費", "10.5", "TWD", "手續費須為 0 或大於 0 的整數。")
    }

    // --- the minimum balance dialog (frame 230-557) ---

    private fun showDialog(m: RecordFormModel, dark: Boolean = false) {
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    screen.view?.minimumDialog?.let { dialog ->
                        MinimumBalanceDialog(dialog, onBack = { change { m.tapKeepEditing(); screen.publish(m) } }, onConfirm = {})
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theDialogDrawsTheTitleTheSentenceTheLineWithTheBalance995AndTheTwoButtons() {
        val m = world.transferForm(world.bank, world.cash, "1990").also { it.setFee("15") }
        world.save(m, screen)
        showDialog(m)

        assertShownInOrder(
            "餘額低於存款下限", "儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", "活存帳戶：儲存後餘額 NT$ 995，存款下限 NT$ 1,000", "返回修改", "仍要儲存",
        )
    }

    @Test
    fun theDialogInTheDarkThemeDrawsTheSameTexts() {
        val m = world.transferForm(world.bank, world.cash, "1990").also { it.setFee("15") }
        world.save(m, screen)
        showDialog(m, dark = true)

        assertShownInOrder(
            "餘額低於存款下限", "儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", "活存帳戶：儲存後餘額 NT$ 995，存款下限 NT$ 1,000", "返回修改", "仍要儲存",
        )
    }

    @Test
    fun theTapOnBackToEditClosesTheDialogAndTheFormKeepsTheAmountAndTheFee() {
        val m = world.transferForm(world.bank, world.cash, "1990").also { it.setFee("15") }
        world.save(m, screen)
        showDialog(m)

        compose.onNode(hasClickAction() and hasText("返回修改") and isEnabled()).performClick()
        compose.waitForIdle()

        assertNull(assertNotNull(screen.view).minimumDialog)
        assertEquals("15", screen.view!!.feeText)
        assertEquals("1990", screen.view!!.form.amountText)
        assertEquals(emptyList(), world.transactionRepo.getAll())
    }

    private fun shownLabels(): List<String> = shownTexts()

    @Test
    fun theSheetsAreNotPartOfTheFeeFields() {
        show(world.transferForm())

        assertNotShown("選擇商店", "從過去品項帶入")
        assertTrue(shownLabels().isNotEmpty())
    }
}

/**
 * The two sheets of the record form as the Compose runtime draws them over the state of a real model: `選擇商店` (frames `stage-4 選擇商店 底部 Sheet
 * ...`) and `從過去品項帶入` (frames `stage-4 從過去品項帶入 底部 Sheet ...`). Both sheets keep their stage-3 look: each frame that has a stage-3
 * frame is equal to it pixel by pixel (listed in the dev log), so these tests assert what each drawn state shows.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordFormSheetsContentTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 800, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = FeeWorld()
    private val screen = RecordFormScreenState()
    private val actions = actionsOf(screen)
    private val here = GeoPoint(25.0, 121.5)

    private fun showSheets(m: RecordFormModel, dark: Boolean = false) {
        screen.publish(m)
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    screen.picker?.let { picker ->
                        StorePickerSheet(picker, shownSort = pickerShownSort(picker, screen.choosing), handlers = actions.pickerHandlers(m))
                    }
                    screen.pastItems?.let { items -> PastItemsSheet(items, actions.pastItemsHandlers(m)) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shownTexts(): List<String> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    /**
     * The texts in this order from the top. The label 排序 is centred in its row, so it sits beside the two options and not before them: it only has
     * to be on the screen.
     */
    private fun assertShownInOrder(vararg expected: String) {
        val texts = shownTexts()
        if ("排序" in expected) assertTrue("排序" in texts, "the label 排序 is not on the screen. Texts: $texts")
        var from = 0
        expected.filter { it != "排序" }.forEach { text ->
            val at = texts.drop(from).indexOf(text)
            assertTrue(at >= 0, "the text [$text] is not on the screen after position $from. Texts: $texts")
            from += at + 1
        }
    }

    private fun assertNotShown(vararg absent: String) {
        val texts = shownTexts()
        absent.forEach { assertFalse(it in texts, "the text [$it] must not show. Texts: $texts") }
    }

    private fun takesTap(label: String) = compose.onAllNodes(hasClickAction() and hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    /** The five stores of frame 230-1108; the default order is the last use, newest first, so each store has one record on its own day. */
    private fun fiveStores() {
        listOf("全聯福利中心", "星巴克 松仁門市", "7-ELEVEN 信義門市", "家樂福 內湖店", "好市多 內湖店").forEachIndexed { index, name ->
            world.record(world.store(name), CalendarDate(2026, 11, 21 - index), world.bank, "品項" to 10)
        }
    }

    /** An expense form on 活存帳戶 and 餐飲 whose store options are read, with the store sheet open. */
    private fun withPicker(location: LocationSource? = null): RecordFormModel {
        val m = world.opened(location = location)
        m.selectAccount(world.bank.id)
        m.selectCategory(world.food.id)
        screen.publish(m)
        assertTrue(screen.openStorePicker(m))
        return m
    }

    // --- 選擇商店 (frames 230-1108, 230-1207, 230-1310, 230-1401, 230-1502, 230-1603) ---

    @Test
    fun theSheetInTheDefaultOrderDrawsTheTitleTheSortTheFiveStoresAndTheTwoButtons() {
        fiveStores()
        val m = withPicker()
        showSheets(m)

        assertShownInOrder("選擇商店", "排序", "預設順序", "依距離", "全聯福利中心", "星巴克 松仁門市", "7-ELEVEN 信義門市", "家樂福 內湖店", "好市多 內湖店", "新增商店", "取消")
        assertTrue(takesTap("新增商店") && takesTap("取消"))
    }

    @Test
    fun theSheetInTheDistanceOrderDrawsTheStoresNearestFirstWithTheirDistancesAndTheStoreWithoutAPositionLastWithNone() {
        world.store("家樂福 內湖店", north(here, 4_800.0))
        world.store("星巴克 松仁門市", north(here, 1_200.0))
        world.store("全聯福利中心", north(here, 350.0))
        world.store("7-ELEVEN 信義門市", north(here, 120.0))
        world.store("好市多 內湖店")
        val m = withPicker(located(here))
        assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
        runBlocking { screen.completeSort(m) }
        showSheets(m)

        assertShownInOrder(
            "選擇商店", "排序", "預設順序", "依距離", "7-ELEVEN 信義門市", "120 m", "全聯福利中心", "350 m", "星巴克 松仁門市", "1.2 km", "家樂福 內湖店", "4.8 km",
            "好市多 內湖店", "新增商店", "取消",
        )
        assertEquals(listOf("120 m", "350 m", "1.2 km", "4.8 km"), shownTexts().filter { it.endsWith(" m") || it.endsWith(" km") })
    }

    @Test
    fun whilePositionIsRequestedTheSheetDrawsTheSpinnerInPlaceOfTheStoresAndTheSortTakesNoTap() {
        fiveStores()
        val m = withPicker(located(here))
        assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
        showSheets(m)

        assertShownInOrder("選擇商店", "排序", "預設順序", "依距離", "新增商店", "取消")
        assertNotShown("全聯福利中心", "好市多 內湖店")
        assertFalse(takesTap("預設順序") || takesTap("依距離"), "the sort is off while the position is requested")
        assertEquals(StoreSort.DISTANCE, pickerShownSort(assertNotNull(screen.picker), screen.choosing))
    }

    @Test
    fun aDeniedPermissionDrawsTheMessageUnderTheSortAndTheStoresInTheDefaultOrder() {
        fiveStores()
        val m = withPicker(deniedSource)
        assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
        runBlocking { screen.completeSort(m) }
        showSheets(m)

        assertShownInOrder(
            "選擇商店", "排序", "預設順序", "依距離", "無法取得目前位置，請在系統設定中允許本 App 使用位置。", "全聯福利中心", "好市多 內湖店", "新增商店", "取消",
        )
        assertEquals(StoreSort.DEFAULT, pickerShownSort(assertNotNull(screen.picker), screen.choosing))
        assertTrue(takesTap("依距離"))
    }

    @Test
    fun aPositionThatCannotBeReadDrawsTheTryLaterMessageAndTheStoresInTheDefaultOrder() {
        fiveStores()
        val m = withPicker(unavailableSource)
        assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
        runBlocking { screen.completeSort(m) }
        showSheets(m)

        assertShownInOrder("選擇商店", "排序", "預設順序", "依距離", "無法取得目前位置，請稍後再試。", "全聯福利中心", "好市多 內湖店", "新增商店", "取消")
        assertNotShown("無法取得目前位置，請在系統設定中允許本 App 使用位置。")
    }

    @Test
    fun aFormWithoutStoresDrawsTheEmptyTextInPlaceOfTheListAndKeepsBothButtons() {
        val m = withPicker()
        showSheets(m)

        assertShownInOrder("選擇商店", "排序", "預設順序", "依距離", "尚無商店，請先新增商店。", "新增商店", "取消")
    }

    @Test
    fun theTapOnAStoreOfTheSheetChoosesItAndClosesTheSheet() {
        fiveStores()
        val m = withPicker()
        showSheets(m)

        compose.onNode(hasClickAction() and hasText("家樂福 內湖店")).performClick()
        compose.waitForIdle()

        assertEquals("家樂福 內湖店", assertNotNull(screen.view).storeName)
        assertNull(screen.picker)
    }

    @Test
    fun theStoreSheetInTheDarkThemeDrawsTheSameTexts() {
        fiveStores()
        val m = withPicker(deniedSource)
        assertTrue(screen.beginSort(m, StoreSort.DISTANCE))
        runBlocking { screen.completeSort(m) }
        showSheets(m, dark = true)

        assertShownInOrder(
            "選擇商店", "排序", "預設順序", "依距離", "無法取得目前位置，請在系統設定中允許本 App 使用位置。", "全聯福利中心", "新增商店", "取消",
        )
    }

    // --- 從過去品項帶入 (frames 230-1694, 230-1801, 230-1881, 230-1963) ---

    /** An expense form on 活存帳戶 and the store 全聯福利中心 of the frames, whose past items are the five of frame 230-1694. */
    private fun withPastItems(records: Boolean = true, account: Account = world.bank): RecordFormModel {
        val s = world.store("全聯福利中心")
        if (records) {
            world.record(s, CalendarDate(2026, 11, 20), account, "鮮奶" to if (account.currency == Currency.USD) 289 else 89)
            world.record(s, CalendarDate(2026, 11, 19), account, "雞蛋" to if (account.currency == Currency.USD) 262 else 62)
            world.record(s, CalendarDate(2026, 11, 18), account, "吐司" to 45)
            world.record(s, CalendarDate(2026, 11, 17), account, "洗衣精" to 129)
            world.record(s, CalendarDate(2026, 11, 16), account, "衛生紙" to 159)
        }
        val m = world.opened()
        m.selectAccount(account.id)
        m.selectCategory(world.food.id)
        screen.publish(m)
        assertTrue(screen.openStorePicker(m))
        assertTrue(screen.tapStore(m, s.id))
        return m
    }

    @Test
    fun theSheetOfThePastItemsDrawsTheFiveItemsWithTheirLatestPricesNewestFirstAndBringInIsOffUntilARowIsChecked() {
        val m = withPastItems()
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m)

        assertShownInOrder(
            "從過去品項帶入", "鮮奶", "NT$ 89", "雞蛋", "NT$ 62", "吐司", "NT$ 45", "洗衣精", "NT$ 129", "衛生紙", "NT$ 159", "取消", "帶入",
        )
        assertTrue(takesTap("取消"))
        assertFalse(takesTap("帶入"), "帶入 is off while no row is checked")
    }

    @Test
    fun checkingTwoRowsTurnsBringInOnAndTheTapBringsThemInAsLineItems() {
        val m = withPastItems()
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m)

        compose.onNode(hasClickAction() and hasText("鮮奶")).assertIsOff()
        compose.onNode(hasClickAction() and hasText("鮮奶")).performClick()
        compose.onNode(hasClickAction() and hasText("雞蛋")).performClick()
        compose.waitForIdle()
        compose.onNode(hasClickAction() and hasText("鮮奶")).assertIsOn()
        compose.onNode(hasClickAction() and hasText("雞蛋")).assertIsOn()
        compose.onNode(hasClickAction() and hasText("吐司")).assertIsOff()
        assertTrue(takesTap("帶入"), "帶入 is on after rows are checked")

        compose.onNode(hasClickAction() and hasText("帶入")).performClick()
        compose.waitForIdle()

        assertEquals(listOf("鮮奶", "雞蛋"), assertNotNull(screen.view).lineItems.map { it.name })
        assertNull(screen.pastItems)
    }

    @Test
    fun whileTheItemsAreReadTheSheetDrawsTheSpinnerInPlaceOfTheRowsAndBringInIsOff() {
        val m = withPastItems()
        assertTrue(screen.openPastItems(m))
        showSheets(m)

        assertShownInOrder("從過去品項帶入", "取消", "帶入")
        assertNotShown("鮮奶", "此商店尚無可帶入的品項。", "查詢失敗，請重新操作。")
        assertFalse(takesTap("帶入"))
    }

    @Test
    fun aFailedReadDrawsTheMessageWithTheRetryButtonAndBringInIsOffAndTheRetryReadsAgain() {
        val m = withPastItems()
        world.transactionRepo.failItemsRead = true
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m)

        assertShownInOrder("從過去品項帶入", "查詢失敗，請重新操作。", "重試", "取消", "帶入")
        assertFalse(takesTap("帶入"))

        world.transactionRepo.failItemsRead = false
        compose.onNode(hasClickAction() and hasText("重試")).performClick()
        compose.waitForIdle()

        assertShownInOrder("從過去品項帶入", "鮮奶", "NT$ 89", "取消", "帶入")
        assertNotShown("查詢失敗，請重新操作。", "重試")
    }

    @Test
    fun aStoreWithoutPastItemsDrawsTheEmptyTextAndBringInIsOff() {
        val m = withPastItems(records = false)
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m)

        assertShownInOrder("從過去品項帶入", "此商店尚無可帶入的品項。", "取消", "帶入")
        assertFalse(takesTap("帶入"))
    }

    @Test
    fun theSheetOfAUsdFormListsOnlyTheItemsOfUsdRecordsWithTheirPricesInUsd() {
        val s = world.store("全聯福利中心")
        world.record(s, CalendarDate(2026, 11, 20), world.bank, "鮮奶" to 89)
        world.record(s, CalendarDate(2026, 11, 19), world.usd, "雞蛋" to 262)
        val m = world.opened()
        m.selectAccount(world.usd.id)
        m.selectCategory(world.food.id)
        screen.publish(m)
        assertTrue(screen.openStorePicker(m))
        assertTrue(screen.tapStore(m, s.id))
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m)

        assertShownInOrder("從過去品項帶入", "雞蛋", "USD 2.62", "取消", "帶入")
        assertNotShown("鮮奶", "NT$ 89")
    }

    @Test
    fun thePastItemsSheetInTheDarkThemeDrawsTheSameTexts() {
        val m = withPastItems()
        assertTrue(screen.openPastItems(m))
        runBlocking { screen.loadPastItems(m, direct) }
        showSheets(m, dark = true)

        assertShownInOrder("從過去品項帶入", "鮮奶", "NT$ 89", "雞蛋", "NT$ 62", "取消", "帶入")
    }
}

/**
 * The files of this subtask hold no literal colour, font size, or font family (the stack rule "colours, type, and shapes come from the app theme
 * only"). `RecordScreens.kt` also holds the month page of `main`; two lines of its month text style are the only ones that the scan finds there.
 */
class RecordFormFeeThemeOnlyTest {
    private val monthTextStyleLines = setOf(
        "import androidx.compose.ui.unit.TextUnit",
        "val lineHeight: TextUnit get() = lineBox.value.sp",
    )

    @Test
    fun theFilesOfTheFeeRowAndTheSheetsHoldNoLiteralColourFontSizeOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecordScreens.kt", "RecordFormScreenState.kt", "RecordItemsAndStore.kt"))
            .filterNot { line -> monthTextStyleLines.any { line.endsWith(it) } }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the record form files:\n${found.joinToString("\n")}")
    }
}

/**
 * The whole app on 7 phones (font 1.0 to 2.0): a transfer with a fee, the rate row of a pair of one foreign currency, the message of a wrong fee,
 * the minimum balance dialog with the fee, and the edit of a saved transfer with a fee that the month list opens (the first-open path).
 */
class RecordFormFeeLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "新增收支紀錄", "編輯收支紀錄", "返回", "類型 *", "支出", "收入", "轉帳", "取得匯率", "手續費", "刪除", "取消", "儲存",
    )
    private val messages = setOf("*。", "1 USD = *")

    private fun seedFee(): Seeded {
        lateinit var seeded: Seeded
        seed { s ->
            seeded = seedTypical(s, today)
            s.accounts.create("美元定存", AccountType.CURRENT, 150_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.5"))
            s.accounts.create("活存帳戶", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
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
    fun aTransferWithAFeeShowsTheFeeFieldWithItsUnitBeforeTheNote() {
        seedFee()
        openAddForm()
        tap("轉帳")
        waitFor("手續費")
        pick("轉出帳戶 *", "薪資帳戶")
        pick("轉入帳戶 *", "現金")
        type("金額 *", "1990")
        type("手續費", "15")

        val page = check("transfer with fee", Allowed(wraps = messages), tight)

        assertEquals(listOf("15"), page.texts.filter { it.editable && it.text == "15" }.map { it.text })
    }

    @Test
    fun aPairOfOneForeignCurrencyShowsTheRateRowOnlyWhileTheFeeIsMoreThanZero() {
        seedFee()
        openAddForm()
        tap("轉帳")
        waitFor("手續費")
        pick("轉出帳戶 *", "美元帳戶")
        pick("轉入帳戶 *", "美元定存")
        type("金額 *", "100.00")
        assertEquals(0, audit().texts.count { it.text == "取得匯率" }, "no rate row while there is no fee")

        type("手續費", "1.00")
        waitFor("取得匯率")
        val page = check("usd pair with fee", Allowed(wraps = messages), tight)
        page.control("取得匯率")

        type("手續費", "")
        waitUntilGone("取得匯率")
    }

    @Test
    fun aWrongFeeShowsItsMessageWhole() {
        seedFee()
        openAddForm()
        tap("轉帳")
        waitFor("手續費")
        pick("轉出帳戶 *", "薪資帳戶")
        pick("轉入帳戶 *", "現金")
        type("金額 *", "1000")
        type("手續費", "10.5")

        val page = check("wrong fee", Allowed(wraps = messages), tight)

        page.texts.first { it.text == "手續費須為 0 或大於 0 的整數。" }
    }

    @Test
    fun theMinimumBalanceDialogWithTheFeeShowsTheBalance995AndItsButtons() {
        seedFee()
        openAddForm()
        tap("轉帳")
        waitFor("手續費")
        pick("轉出帳戶 *", "活存帳戶")
        pick("轉入帳戶 *", "現金")
        type("金額 *", "1990")
        type("手續費", "15")
        tap("儲存")
        waitFor("餘額低於存款下限")
        settle()

        // The title has eight characters: with the largest font it takes two lines of the dialog width (as in `RecordFormLayoutTest`).
        val dialog = check("minimum dialog", Allowed(wraps = messages + setOf("儲存後，*", "活存帳戶：*")), setOf("返回修改", "仍要儲存"), top = true)

        assertTrue(dialog.texts.any { it.text == "活存帳戶：儲存後餘額 NT$ 995，存款下限 NT$ 1,000" }, "texts: ${dialog.texts.map { it.text }}")
        tapTop("返回修改")
        waitUntilGone("餘額低於存款下限")
        assertTrue(audit().texts.any { it.editable && it.text == "15" }, "the form keeps the fee")
    }

    @Test
    fun theEditFormOfASavedTransferWithAFeeOpenedFromTheMonthListShowsTheFee() {
        seed { s ->
            val seeded = seedTypical(s, today)
            s.transactions.add(
                TransactionDraft(TransactionType.TRANSFER, CalendarDate(today.year, today.month, 1), 2_000, seeded.salary, toAccountId = seeded.cash, fee = 15, note = "手續費測試"),
            )
        }
        open()
        tab("月份")
        settle()
        // The row is found by its note; the list draws only the rows that show, so the list scrolls to it first (the fee adds a row to the totals).
        val row = hasClickAction() and hasText("手續費測試", substring = true)
        runCatching { compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(row) }
        compose.waitForIdle()
        compose.onAllNodes(row)[0].performClick()
        compose.waitForIdle()
        waitFor("編輯收支紀錄")
        waitFor("手續費")
        settleOptions()

        val page = check("edit with fee", Allowed(wraps = messages), tight)

        assertTrue(page.texts.any { it.editable && it.text == "15" }, "the saved fee shows in the edit form: ${page.texts.map { it.text }}")
        assertTrue(page.texts.any { it.text == "TWD" })
    }
}
