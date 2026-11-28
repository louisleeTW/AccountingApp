package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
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
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The payment form of a credit card and its dialogs (信用卡-繳款.md, headings 繳款 with 欄位說明 and 情境, 刪除 Dialog,
 * 捨棄變更 Dialog; 信用卡.md 使用流程 steps 3 and 4 and 繳款; 收支紀錄-新增編輯.md 存款下限確認 Dialog; decision D-82). The rows of the
 * reconciled month are not part of this form logic.
 *
 * Today is 2026/11/25. The card 卡A has the closing day 5, the due day 20 and the initial unpaid amount 2,000 (the example
 * of 信用卡.md 計算範例).
 */
class PaymentFormModelTest {
    private val world = PaymentWorld()
    private val bank = world.current("玉山銀行活存帳戶", 10_000)
    private val cardA = world.card(bank, "卡A", closingDay = 5, dueDay = 20, initialUnpaid = 2_000)

    private fun addModel(card: Card = cardA, origin: PaymentFormOrigin = PaymentFormOrigin.CardPage) =
        world.model(PaymentFormEntry.Add(card.id), origin)

    private fun editModel(payment: CardPayment, origin: PaymentFormOrigin = PaymentFormOrigin.CardPage) =
        world.model(PaymentFormEntry.Edit(payment.id), origin)

    /** The form as the screen opens it: the entry read and the options read, both finished. */
    private fun readyAdd(card: Card = cardA, origin: PaymentFormOrigin = PaymentFormOrigin.CardPage): PaymentFormModel =
        ready(addModel(card, origin))

    private fun readyEdit(payment: CardPayment, origin: PaymentFormOrigin = PaymentFormOrigin.CardPage): PaymentFormModel =
        ready(editModel(payment, origin))

    private fun ready(model: PaymentFormModel): PaymentFormModel {
        model.open()
        assertNull(model.finishEntryRead(model.readEntry()))
        model.finishOptionsRead(model.readOptions())
        return model
    }

    private fun stored(amount: Long = 2_000, accountId: String = bank.id, date: CalendarDate = world.today, note: String = "") =
        world.payments.add(cardA.id, CardPaymentDraft(amount, date, accountId, note))

    private fun saveOf(model: PaymentFormModel): PaymentSaveOutcome {
        val request = assertNotNull(model.beginSave())
        return model.finishSave(model.performSave(request))
    }

    private fun deleteOf(model: PaymentFormModel): PaymentDeleteOutcome {
        assertTrue(model.tapDelete())
        val id = assertNotNull(model.beginDelete())
        return model.finishDelete(model.performDelete(id))
    }

    private fun storedPayments(): List<CardPayment> = world.paymentRepository.getAll()

    // ---- titles and fixed texts ----

    @Test
    fun theTitleIsPaymentForAnAddAndEditPaymentForAnEdit() {
        assertEquals("繳款", PaymentFormModel.titleFor(PaymentFormEntry.Add("card-1")))
        assertEquals("編輯繳款", PaymentFormModel.titleFor(PaymentFormEntry.Edit("payment-1")))
        assertEquals("繳款", addModel().title)
        assertEquals("編輯繳款", editModel(stored()).title)
        assertEquals("繳款", readyAdd().view().title)
        assertEquals("編輯繳款", readyEdit(stored()).view().title)
    }

    @Test
    fun theLabelsPlaceholdersAndButtonTextsAreTheTextsOfTheFieldTable() {
        assertEquals("信用卡", PaymentFormTexts.CARD_LABEL)
        assertEquals("金額 *", PaymentFormTexts.AMOUNT_LABEL)
        assertEquals("請輸入繳款金額", PaymentFormTexts.AMOUNT_PLACEHOLDER)
        assertEquals("日期 *", PaymentFormTexts.DATE_LABEL)
        assertEquals("yyyy/MM/dd", PaymentFormTexts.DATE_PLACEHOLDER)
        assertEquals("扣款帳戶 *", PaymentFormTexts.ACCOUNT_LABEL)
        assertEquals("請選擇扣款帳戶", PaymentFormTexts.ACCOUNT_PLACEHOLDER)
        assertEquals("備註", PaymentFormTexts.NOTE_LABEL)
        assertEquals("選填備註", PaymentFormTexts.NOTE_PLACEHOLDER)
        assertEquals("取消", PaymentFormTexts.CANCEL)
        assertEquals("儲存", PaymentFormTexts.SAVE)
        assertEquals("刪除", PaymentFormTexts.DELETE)
        assertEquals("返回", PaymentFormTexts.BACK_TITLE)
        assertEquals("重試", PaymentFormTexts.RETRY)
    }

    @Test
    fun theValidationMessagesAreTheTextsOfTheFieldTable() {
        assertEquals("請輸入繳款金額。", PaymentFormTexts.AMOUNT_REQUIRED)
        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", PaymentFormTexts.AMOUNT_OUT_OF_RANGE)
        assertEquals("繳款金額需為整數。", PaymentFormTexts.AMOUNT_NOT_INTEGER)
        assertEquals("請選擇扣款帳戶。", PaymentFormTexts.ACCOUNT_REQUIRED)
        assertEquals("備註不可超過 100 字。", PaymentFormTexts.NOTE_TOO_LONG)
    }

    @Test
    fun theScenarioTextsAreTheTextsOfTheScenarioTables() {
        assertEquals("查詢失敗，請重新操作。", PaymentFormTexts.QUERY_FAILED)
        assertEquals("編輯失敗，此繳款已不存在。", PaymentFormTexts.EDIT_PAYMENT_GONE)
        assertEquals("儲存失敗，此繳款已不存在。", PaymentFormTexts.SAVE_PAYMENT_GONE)
        assertEquals("儲存失敗，請重新操作。", PaymentFormTexts.SAVE_FAILED)
        assertEquals("新增成功，繳款已儲存。", PaymentFormTexts.ADD_SUCCESS)
        assertEquals("儲存成功，繳款已更新。", PaymentFormTexts.EDIT_SUCCESS)
        assertEquals("刪除失敗，此繳款已不存在。", PaymentFormTexts.DELETE_PAYMENT_GONE)
        assertEquals("刪除失敗，請重新操作。", PaymentFormTexts.DELETE_FAILED)
        assertEquals("刪除成功，繳款已被刪除。", PaymentFormTexts.DELETE_SUCCESS)
        assertEquals("儲存失敗，此信用卡(卡A)已封存，無法繳款。", PaymentFormTexts.cardArchived("卡A"))
        assertEquals("儲存失敗，帳戶(玉山銀行活存帳戶)已封存，請重新選擇。", PaymentFormTexts.accountArchived("玉山銀行活存帳戶"))
    }

    @Test
    fun theDialogsHaveTheTitlesBodiesAndButtonsOfTheSpecification() {
        assertEquals("捨棄變更", PaymentFormTexts.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", PaymentFormTexts.DISCARD_BODY)
        assertEquals("取消", PaymentFormTexts.DISCARD_CANCEL)
        assertEquals("確認", PaymentFormTexts.DISCARD_CONFIRM)
        assertEquals("刪除", PaymentFormTexts.DELETE_TITLE)
        assertEquals("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。", PaymentFormTexts.DELETE_BODY)
        assertEquals("取消", PaymentFormTexts.DELETE_CANCEL)
        assertEquals("確認", PaymentFormTexts.DELETE_CONFIRM)
        assertEquals("餘額低於存款下限", PaymentFormTexts.MINIMUM_TITLE)
        assertEquals("儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", PaymentFormTexts.MINIMUM_BODY)
        assertEquals("返回修改", PaymentFormTexts.MINIMUM_BACK)
        assertEquals("仍要儲存", PaymentFormTexts.MINIMUM_CONFIRM)
    }

    // ---- first open of an add (信用卡.md 使用流程 step 3; 進入頁面 row 1) ----

    @Test
    fun theFirstOpenFromTheCardPageShowsABlankFormAtOnceWithTheDateOfToday() {
        val model = addModel()

        val state = model.open()

        assertFalse(state.entryLoading)
        assertEquals("", state.form.amountText)
        assertEquals(CalendarDate(2026, 11, 25), state.form.date)
        assertNull(state.form.accountId)
        assertEquals("", state.form.note)
        assertEquals(LoadState.LOADING, state.options)
    }

    @Test
    fun afterTheReadOfTheCardTheFormShowsTheNameOfTheCardTheBoundAccountAndTheDateOfToday() {
        val model = readyAdd()

        val view = model.view()

        assertEquals("卡A", view.cardName)
        assertEquals(bank.id, view.form.accountId)
        assertEquals("玉山銀行活存帳戶", view.accountLabel)
        assertEquals(CalendarDate(2026, 11, 25), view.form.date)
        assertEquals("2026/11/25", view.dateText)
        assertEquals("", view.form.note)
    }

    @Test
    fun theFirstOpenTakesTheDateOfTheDayThatTheClockGives() {
        world.today = CalendarDate(2027, 1, 3)

        val model = readyAdd()

        assertEquals(CalendarDate(2027, 1, 3), model.view().form.date)
    }

    @Test
    fun theFirstOpenOfAnAddWithoutAnyEditStaysUnchangedSoCancelLeavesAtOnce() {
        val model = readyAdd()

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    // ---- 金額 default on add (欄位說明) ----

    @Test
    fun withTheCurrentDue3500TheAmountDefaultsTo3500() {
        world.exampleThroughRow(6, cardA, bank)

        val view = readyAdd().view()

        assertEquals("3500", view.form.amountText)
        assertEquals("3,500", view.amountShown)
    }

    @Test
    fun withTheCurrentDue0AndTheUnpaidAmount4000TheAmountDefaultsTo4000() {
        world.exampleThroughRow(7, cardA, bank)

        val view = readyAdd().view()

        assertEquals("4000", view.form.amountText)
        assertEquals("4,000", view.amountShown)
    }

    @Test
    fun withAnOverpaidCardTheAmountIsEmpty() {
        val cardB = world.card(bank, "卡B")
        world.cardRefund(cardB, bank, 200)
        assertEquals(-200, world.unpaid.of(cardB.id, world.today).unpaid)

        val view = readyAdd(cardB).view()

        assertEquals("", view.form.amountText)
        assertEquals("", view.amountShown)
        assertFalse(view.canSave)
    }

    @Test
    fun withTheCurrentDue0AndTheUnpaidAmount0TheAmountIsEmpty() {
        val cardB = world.card(bank, "卡B")

        val view = readyAdd(cardB).view()

        assertEquals("", view.form.amountText)
    }

    @Test
    fun aCardWithoutAClosingDayDefaultsTheAmountToTheUnpaidAmountWhenItIsMoreThan0() {
        val cardB = world.card(bank, "卡B")
        world.cardExpense(cardB, bank, 1_000)

        assertEquals("1000", readyAdd(cardB).view().form.amountText)
    }

    @Test
    fun eachCardTakesTheDefaultFromItsOwnAmountsOnly() {
        val cardB = world.card(bank, "卡B")
        world.cardExpense(cardB, bank, 900)
        world.exampleThroughRow(2, cardA, bank)

        // 卡A: initial 2,000 + 3,000 expense on 10/20, a closing date of 11/05
        assertEquals("5000", readyAdd(cardA).view().form.amountText)
        assertEquals("900", readyAdd(cardB).view().form.amountText)
    }

    @Test
    fun aDefaultAmountIsNotAChangeSoCancelLeaves() {
        world.exampleThroughRow(6, cardA, bank)

        val model = readyAdd()

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun anAmountThatTheUserTypedBeforeTheReadEndsIsNotReplacedByTheDefault() {
        world.exampleThroughRow(6, cardA, bank)
        val model = addModel()
        model.open()
        model.setAmount("700")

        assertNull(model.finishEntryRead(model.readEntry()))

        assertEquals("700", model.view().form.amountText)
        assertEquals(bank.id, model.view().form.accountId)
    }

    @Test
    fun anAccountThatTheUserChoseBeforeTheReadOfTheCardEndsIsNotReplacedByTheBoundAccount() {
        val cash = world.cash("現金")
        val model = addModel()
        model.open()
        model.finishOptionsRead(model.readOptions())
        model.selectAccount(cash.id)

        assertNull(model.finishEntryRead(model.readEntry()))

        assertEquals(cash.id, model.view().form.accountId)
        assertEquals("現金", model.view().accountLabel)
    }

    @Test
    fun anAmountThatTheUserClearedBeforeTheReadEndsIsNotFilledWithTheDefault() {
        world.exampleThroughRow(6, cardA, bank)
        val model = addModel()
        model.open()
        model.setAmount("5")
        model.setAmount("")

        assertNull(model.finishEntryRead(model.readEntry()))

        assertEquals("", model.view().form.amountText)
    }

    @Test
    fun anAmountThatTheUserChangedBeforeTheReadEndsStaysAChangeSoCancelAsksToDiscard() {
        val model = addModel()
        model.open()
        model.setAmount("700")
        model.finishEntryRead(model.readEntry())

        assertEquals(FormCancelResult.ShowDiscardDialog, model.tapCancel())
    }

    @Test
    fun anAddWhoseCardCannotBeReadLeavesWithTheQueryFailureAndDoesNotReload() {
        world.cardRepository.failGet = true
        val model = addModel()
        model.open()

        val exit = assertNotNull(model.finishEntryRead(model.readEntry()))

        assertEquals(PaymentExit("查詢失敗，請重新操作。", PaymentFormOrigin.CardPage, reload = false), exit)
    }

    @Test
    fun theCancellationOfTheReadOfAnAddIsNotAFailure() {
        world.cardRepository.cancelGet = true
        val model = addModel()
        model.open()

        assertFailsWith<CancellationException> { model.readEntry() }
    }

    // ---- entry from an existing payment (進入頁面 rows 2 to 4) ----

    @Test
    fun anEditShowsTheLoadingIndicatorOfTheFormAreaUntilThePaymentIsRead() {
        val payment = stored()
        val model = editModel(payment)
        assertTrue(model.state.entryLoading)

        val state = model.open()

        assertTrue(state.entryLoading)
        assertTrue(model.view().entryLoading)
        assertFalse(model.view().canSave)
    }

    @Test
    fun anExistingPaymentOpensTheEditFormFilledWithItsValues() {
        val cash = world.cash("現金", 5_000)
        val payment = stored(1_234, cash.id, CalendarDate(2026, 10, 20), "10 月帳單")
        val model = editModel(payment)
        model.open()

        assertNull(model.finishEntryRead(model.readEntry()))
        model.finishOptionsRead(model.readOptions())

        val view = model.view()
        assertFalse(view.entryLoading)
        assertEquals("卡A", view.cardName)
        assertEquals("1234", view.form.amountText)
        assertEquals("1,234", view.amountShown)
        assertEquals(CalendarDate(2026, 10, 20), view.form.date)
        assertEquals("2026/10/20", view.dateText)
        assertEquals(cash.id, view.form.accountId)
        assertEquals("現金", view.accountLabel)
        assertEquals("10 月帳單", view.form.note)
        assertTrue(view.canSave)
    }

    @Test
    fun anExistingPaymentThatIsGoneLeavesWithTheEditFailureAndReloadsThePageBefore() {
        val payment = stored()
        world.paymentRepository.delegate.delete(payment.id)
        val model = editModel(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.open()

        val exit = assertNotNull(model.finishEntryRead(model.readEntry()))

        assertEquals(
            PaymentExit("編輯失敗，此繳款已不存在。", PaymentFormOrigin.MonthList(YearMonth(2026, 10)), reload = true),
            exit,
        )
    }

    @Test
    fun anExistingPaymentThatCannotBeReadLeavesWithTheQueryFailureAndTheNextOpenCanRetry() {
        val payment = stored()
        world.paymentRepository.failGet = true
        val model = editModel(payment)
        model.open()

        val exit = assertNotNull(model.finishEntryRead(model.readEntry()))

        assertEquals(PaymentExit("查詢失敗，請重新操作。", PaymentFormOrigin.CardPage, reload = false), exit)

        world.paymentRepository.failGet = false
        val again = readyEdit(payment)
        assertEquals("2000", again.view().form.amountText)
    }

    @Test
    fun theCancellationOfTheReadOfAnEditIsNotAFailure() {
        val payment = stored()
        world.paymentRepository.cancelGet = true
        val model = editModel(payment)
        model.open()

        assertFailsWith<CancellationException> { model.readEntry() }
    }

    @Test
    fun anEditOfAPaymentOfAnArchivedCardOpensTheForm() {
        val payment = stored()
        world.archiveCard(cardA)

        val view = readyEdit(payment).view()

        assertEquals("卡A", view.cardName)
        assertEquals("2000", view.form.amountText)
    }

    @Test
    fun anEditUnchangedStaysUnchangedSoCancelLeaves() {
        val model = readyEdit(stored(note = "備註"))

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    // ---- 扣款帳戶 options (欄位說明; 情境 options rows) ----

    @Test
    fun theOptionsAreTheActiveTwdAccountsThatAreNotPointsAccountsByNameAscending() {
        world.current("b 銀行")
        world.current("A 銀行")
        world.cash("現金")
        world.fixedDeposit("定存")
        world.usd("美元活存")
        world.points("點數 B")
        world.archiveAccount(world.current("舊銀行"))

        val view = readyAdd().view()

        assertEquals(
            listOf("A 銀行", "b 銀行", "定存", "玉山銀行活存帳戶", "現金"),
            view.accountOptions.map { it.label },
        )
    }

    @Test
    fun theDefaultDeductAccountOfAnAddIsTheBoundAccountOfTheCardAndAnotherCardHasItsOwn() {
        val cash = world.cash("現金")
        val cardC = world.card(world.current("永豐活存"), "卡C")

        assertEquals(bank.id, readyAdd(cardA).view().form.accountId)
        assertEquals(cardC.boundAccountId, readyAdd(cardC).view().form.accountId)
        assertNotEquals(cash.id, readyAdd(cardA).view().form.accountId)
    }

    @Test
    fun theUserCanChooseAnotherAccountOfTheOptionsAndOnlyOne() {
        val cash = world.cash("現金")
        val usd = world.usd()
        val model = readyAdd()

        model.selectAccount(usd.id)
        assertEquals(bank.id, model.view().form.accountId)
        model.selectAccount(cash.id)

        assertEquals(cash.id, model.view().form.accountId)
        assertEquals("現金", model.view().accountLabel)
    }

    @Test
    fun anEditKeepsTheCurrentDeductAccountThatIsArchivedInTheOptionsAndShowsItsName() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        world.archiveAccount(old)

        val view = readyEdit(payment).view()

        assertEquals(old.id, view.form.accountId)
        assertEquals("舊現金", view.accountLabel)
        assertTrue(view.accountOptions.any { it.id == old.id })
        assertTrue(view.canSave)
    }

    @Test
    fun afterAnotherChoiceTheArchivedOriginalAccountIsNoLongerInTheOptions() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        world.archiveAccount(old)
        val model = readyEdit(payment)

        model.selectAccount(bank.id)

        val view = model.view()
        assertEquals(bank.id, view.form.accountId)
        assertFalse(view.accountOptions.any { it.id == old.id })
        assertEquals(listOf("玉山銀行活存帳戶"), view.accountOptions.map { it.label })
    }

    @Test
    fun theArchivedOriginalAccountTakesItsPlaceInTheListByName() {
        val old = world.cash("A 舊現金")
        val payment = stored(accountId = old.id)
        world.archiveAccount(old)
        world.cash("現金")

        val view = readyEdit(payment).view()

        assertEquals(listOf("A 舊現金", "玉山銀行活存帳戶", "現金"), view.accountOptions.map { it.label })
    }

    @Test
    fun anActiveOriginalAccountStaysAnOrdinaryOptionAfterAnotherChoice() {
        val cash = world.cash("現金")
        val payment = stored(accountId = cash.id)
        val model = readyEdit(payment)

        model.selectAccount(bank.id)

        assertTrue(model.view().accountOptions.any { it.id == cash.id })
    }

    @Test
    fun anArchivedAccountThatIsNotTheOriginalIsNotInTheOptionsOfAnEdit() {
        val other = world.cash("舊現金")
        world.archiveAccount(other)
        val payment = stored()

        val view = readyEdit(payment).view()

        assertFalse(view.accountOptions.any { it.id == other.id })
    }

    @Test
    fun whileTheOptionsLoadTheAccountFieldIsOffWithALoadingIconAndSaveIsOff() {
        val model = addModel()
        model.open()
        model.finishEntryRead(model.readEntry())

        val view = model.view()

        assertTrue(view.optionsLoading)
        assertFalse(view.accountFieldEnabled)
        assertFalse(view.canSave)
        assertEquals(SaveButtonLook.DISABLED, view.saveLook)
        assertNull(view.optionsError)
    }

    @Test
    fun whenTheOptionsAreReadTheAccountFieldAndSaveComeBack() {
        world.exampleThroughRow(6, cardA, bank)

        val view = readyAdd().view()

        assertFalse(view.optionsLoading)
        assertTrue(view.accountFieldEnabled)
        assertTrue(view.canSave)
        assertEquals(SaveButtonLook.ENABLED, view.saveLook)
    }

    @Test
    fun aFailedReadOfTheOptionsKeepsTheFormShowsTheErrorAndTheRetryButtonAndSaveIsOff() {
        world.exampleThroughRow(6, cardA, bank)
        world.accountRepository.failGetAll = true
        val model = addModel()
        model.open()
        model.finishEntryRead(model.readEntry())

        model.finishOptionsRead(model.readOptions())

        val view = model.view()
        assertEquals("查詢失敗，請重新操作。", view.optionsError)
        assertEquals("重試", view.retryLabel)
        assertFalse(view.optionsLoading)
        assertFalse(view.accountFieldEnabled)
        assertFalse(view.canSave)
        assertEquals("3500", view.form.amountText)
    }

    @Test
    fun theRetryButtonReadsTheOptionsAgainAndTheFormWorksAfterIt() {
        world.exampleThroughRow(6, cardA, bank)
        world.accountRepository.failGetAll = true
        val model = addModel()
        model.open()
        model.finishEntryRead(model.readEntry())
        model.finishOptionsRead(model.readOptions())
        world.accountRepository.failGetAll = false

        assertTrue(model.tapRetry())
        assertTrue(model.view().optionsLoading)
        assertNull(model.view().optionsError)
        model.finishOptionsRead(model.readOptions())

        assertTrue(model.view().canSave)
        assertEquals(listOf("玉山銀行活存帳戶"), model.view().accountOptions.map { it.label })
    }

    @Test
    fun theRetryButtonDoesNothingWhenNoReadFailed() {
        val model = readyAdd()

        assertFalse(model.tapRetry())
        assertFalse(model.view().optionsLoading)
    }

    @Test
    fun aSecondFailureOfTheRetryShowsTheErrorAgain() {
        world.accountRepository.failGetAll = true
        val model = addModel()
        model.open()
        model.finishEntryRead(model.readEntry())
        model.finishOptionsRead(model.readOptions())

        assertTrue(model.tapRetry())
        model.finishOptionsRead(model.readOptions())

        assertEquals("查詢失敗，請重新操作。", model.view().optionsError)
    }

    @Test
    fun theCancellationOfTheReadOfTheOptionsIsNotAFailure() {
        world.accountRepository.cancelGetAll = true
        val model = addModel()
        model.open()

        assertFailsWith<CancellationException> { model.readOptions() }
    }

    @Test
    fun theAccountFieldOfAnEditIsOffWhileTheOptionsLoadAndTheOriginalNameShows() {
        val payment = stored()
        val model = editModel(payment)
        model.open()
        model.finishEntryRead(model.readEntry())

        val view = model.view()

        assertFalse(view.accountFieldEnabled)
        assertEquals("玉山銀行活存帳戶", view.accountLabel)
    }

    // ---- 金額 messages (欄位說明) ----

    @Test
    fun anEmptyAmountThatTheUserLeftEmptyShowsTheRequiredMessageAndSaveIsOff() {
        val model = readyAdd()
        model.setAmount("5")
        model.setAmount("")

        val view = model.view()

        assertEquals("請輸入繳款金額。", view.errors[PaymentField.Amount])
        assertFalse(view.canSave)
        assertEquals(SaveButtonLook.DISABLED, view.saveLook)
    }

    @Test
    fun anEmptyDefaultAmountOfAnOverpaidCardShowsNoMessageUntilTheUserEditsTheField() {
        val cardB = world.card(bank, "卡B")
        val model = readyAdd(cardB)

        assertNull(model.view().errors[PaymentField.Amount])
        assertFalse(model.view().canSave)
    }

    @Test
    fun anAmountOfZeroShowsTheRangeMessage() {
        val model = readyAdd()

        model.setAmount("0")

        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", model.view().errors[PaymentField.Amount])
        assertFalse(model.view().canSave)
    }

    @Test
    fun anAmountAbove999999999ShowsTheRangeMessage() {
        val model = readyAdd()

        model.setAmount("1000000000")

        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", model.view().errors[PaymentField.Amount])
        assertFalse(model.view().canSave)
    }

    @Test
    fun aNegativeAmountShowsTheRangeMessage() {
        val model = readyAdd()

        model.setAmount("-5")

        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", model.view().errors[PaymentField.Amount])
    }

    @Test
    fun theAmountsOf1And999999999NeedNoMessageAndSaveIsOn() {
        val model = readyAdd()

        model.setAmount("1")
        assertNull(model.view().errors[PaymentField.Amount])
        assertTrue(model.view().canSave)
        model.setAmount("999999999")
        assertNull(model.view().errors[PaymentField.Amount])
        assertTrue(model.view().canSave)
    }

    @Test
    fun anAmountWithDecimalsShowsTheIntegerMessage() {
        val model = readyAdd()

        model.setAmount("12.5")

        assertEquals("繳款金額需為整數。", model.view().errors[PaymentField.Amount])
        assertFalse(model.view().canSave)
    }

    @Test
    fun anAmountWithAZeroDecimalShowsTheIntegerMessageToo() {
        val model = readyAdd()

        model.setAmount("1500.0")

        assertEquals("繳款金額需為整數。", model.view().errors[PaymentField.Amount])
    }

    @Test
    fun anAmountThatIsNoNumberShowsTheIntegerMessage() {
        val model = readyAdd()

        model.setAmount("abc")

        assertEquals("繳款金額需為整數。", model.view().errors[PaymentField.Amount])
    }

    @Test
    fun theFormatIsCheckedBeforeTheRange() {
        val model = readyAdd()

        model.setAmount("1000000000.5")

        assertEquals("繳款金額需為整數。", model.view().errors[PaymentField.Amount])
    }

    @Test
    fun anAmountWithThousandsSeparatorsIsReadAsTheNumber() {
        val model = readyAdd()

        model.setAmount("1,500")

        assertNull(model.view().errors[PaymentField.Amount])
        assertTrue(model.view().canSave)
        assertEquals(1_500L, assertNotNull(model.beginSave()).amount)
    }

    @Test
    fun theAmountShowsThousandsSeparatorsForAWholeNumberAndAnyOtherTextAsTyped() {
        val model = readyAdd()

        model.setAmount("1234567")
        assertEquals("1,234,567", model.view().amountShown)
        model.setAmount("12.5")
        assertEquals("12.5", model.view().amountShown)
        model.setAmount("abc")
        assertEquals("abc", model.view().amountShown)
        model.setAmount("")
        assertEquals("", model.view().amountShown)
    }

    // ---- 備註 and 日期 and 扣款帳戶 fields ----

    @Test
    fun aNoteOf100CharactersNeedsNoMessageAndOf101ShowsTheMessageAndSaveIsOff() {
        val model = readyAdd()
        model.setAmount("100")

        model.setNote("字".repeat(100))
        assertNull(model.view().errors[PaymentField.Note])
        assertTrue(model.view().canSave)
        model.setNote("字".repeat(101))

        assertEquals("備註不可超過 100 字。", model.view().errors[PaymentField.Note])
        assertFalse(model.view().canSave)
    }

    @Test
    fun theDateCanBeAnyDateAlsoInTheFutureAndTheFormSavesIt() {
        val model = readyAdd()
        model.setAmount("100")

        model.setDate(CalendarDate(2099, 1, 1))
        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertEquals(CalendarDate(2099, 1, 1), storedPayments().single().date)
    }

    @Test
    fun theDateCanBeAnyDateInThePast() {
        val model = readyAdd()
        model.setAmount("100")

        model.setDate(CalendarDate(1999, 12, 31))

        assertEquals(CalendarDate(1999, 12, 31), model.view().form.date)
        assertEquals("1999/12/31", model.view().dateText)
        assertTrue(model.view().canSave)
    }

    @Test
    fun theSaveButtonTakesTheValueOfEachFieldIntoAccountOneByOne() {
        val model = readyAdd(world.card(bank, "卡B"))

        // amount empty
        assertFalse(model.view().canSave)
        model.setAmount("100")
        assertTrue(model.view().canSave)
        model.setNote("字".repeat(101))
        assertFalse(model.view().canSave)
        model.setNote("")
        assertTrue(model.view().canSave)
        model.setAmount("0")
        assertFalse(model.view().canSave)
    }

    @Test
    fun theSaveButtonHasNoTitleWhileItIsOff() {
        val model = readyAdd(world.card(bank, "卡B"))

        assertEquals(SaveButtonLook.DISABLED, model.view().saveLook)
        assertNull(model.view().saveTitle)
    }

    @Test
    fun theViewIsANewValueAfterEachEditSoACompareShowsTheChange() {
        val model = readyAdd()
        val before = model.view()

        model.setAmount("100")
        val afterAmount = model.view()
        model.setNote("a")
        val afterNote = model.view()
        model.setDate(CalendarDate(2026, 1, 1))
        val afterDate = model.view()

        assertNotEquals(before, afterAmount)
        assertNotEquals(afterAmount, afterNote)
        assertNotEquals(afterNote, afterDate)
        assertEquals(afterDate, model.view())
    }

    // ---- 刪除 button ----

    @Test
    fun theDeleteButtonShowsOnlyOnAnEdit() {
        assertFalse(readyAdd().view().showsDelete)
        assertTrue(readyEdit(stored()).view().showsDelete)
    }

    @Test
    fun theDeleteButtonOfAnEditIsOffWhileThePaymentLoadsAndWhileASaveRuns() {
        val payment = stored()
        val loading = editModel(payment)
        loading.open()
        assertFalse(loading.view().deleteEnabled)
        assertFalse(loading.tapDelete())

        val saving = readyEdit(payment)
        assertTrue(saving.view().deleteEnabled)
        saving.setAmount("100")
        assertNotNull(saving.beginSave())
        assertFalse(saving.view().deleteEnabled)
        assertFalse(saving.tapDelete())
    }

    @Test
    fun aTapOnDeleteOfAnAddDoesNothing() {
        val model = readyAdd()

        assertFalse(model.tapDelete())
        assertNull(model.view().deleteDialog)
    }

    // ---- 點擊取消、arrow_back icon 或系統返回鍵 ----

    @Test
    fun theBackArrowHasTheTitleBack() {
        assertEquals("返回", readyAdd().view().backTitle)
    }

    @Test
    fun cancelOfAChangedAmountOpensTheDiscardDialog() {
        val model = readyAdd()
        model.setAmount("100")

        assertEquals(FormCancelResult.ShowDiscardDialog, model.tapCancel())
        assertTrue(model.view().discardDialogOpen)
    }

    @Test
    fun cancelOfAChangedDateAccountOrNoteOpensTheDiscardDialogToo() {
        val cash = world.cash("現金")

        val date = readyAdd()
        date.setDate(CalendarDate(2026, 11, 24))
        assertEquals(FormCancelResult.ShowDiscardDialog, date.tapCancel())

        val account = readyAdd()
        account.selectAccount(cash.id)
        assertEquals(FormCancelResult.ShowDiscardDialog, account.tapCancel())

        val note = readyAdd()
        note.setNote("a")
        assertEquals(FormCancelResult.ShowDiscardDialog, note.tapCancel())
    }

    @Test
    fun anInputThatIsChangedBackToTheOriginalValueIsNotAChange() {
        val model = readyEdit(stored(note = "原備註"))
        model.setAmount("500")
        model.setAmount("2000")
        model.setNote("x")
        model.setNote("原備註")

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun anAmountTypedWithThousandsSeparatorsAndTheSameValueIsNotAChange() {
        val model = readyEdit(stored(2_000))

        model.setAmount("2,000")

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun cancelInTheDiscardDialogClosesItAndTheFormStaysWithItsInput() {
        val model = readyAdd()
        model.setAmount("100")
        model.tapCancel()

        model.cancelDiscard()

        assertFalse(model.view().discardDialogOpen)
        assertEquals("100", model.view().form.amountText)
    }

    @Test
    fun confirmInTheDiscardDialogLeavesTheFormWithoutSaving() {
        val model = readyAdd()
        model.setAmount("100")
        model.tapCancel()

        assertTrue(model.confirmDiscard())

        assertTrue(storedPayments().isEmpty())
        assertFalse(model.view().discardDialogOpen)
    }

    @Test
    fun confirmDoesNothingWhenTheDiscardDialogIsNotOpen() {
        val model = readyAdd()
        model.setAmount("100")

        assertFalse(model.confirmDiscard())
    }

    @Test
    fun cancelWhileTheDiscardDialogIsOpenDoesNothing() {
        val model = readyAdd()
        model.setAmount("100")
        model.tapCancel()

        assertEquals(FormCancelResult.Ignored, model.tapCancel())
    }

    @Test
    fun cancelWhileTheSaveRunsDoesNothing() {
        val model = readyAdd()
        model.setAmount("100")
        assertNotNull(model.beginSave())

        assertEquals(FormCancelResult.Ignored, model.tapCancel())
        assertFalse(model.view().discardDialogOpen)
    }

    @Test
    fun cancelOfAnEditWhileThePaymentLoadsLeavesAtOnce() {
        val model = editModel(stored())
        model.open()

        assertEquals(FormCancelResult.Leave, model.tapCancel())
    }

    @Test
    fun cancelWhileAnotherDialogIsOpenDoesNothing() {
        val model = readyEdit(stored())
        assertTrue(model.tapDelete())

        assertEquals(FormCancelResult.Ignored, model.tapCancel())
    }

    // ---- edits are refused while a save runs, a dialog is open, or the form loads ----

    @Test
    fun noFieldTakesAnEditWhileTheSaveRuns() {
        val cash = world.cash("現金")
        val model = readyAdd()
        model.setAmount("100")
        assertNotNull(model.beginSave())

        model.setAmount("200")
        model.setDate(CalendarDate(2026, 1, 1))
        model.selectAccount(cash.id)
        model.setNote("x")

        val form = model.view().form
        assertEquals("100", form.amountText)
        assertEquals(CalendarDate(2026, 11, 25), form.date)
        assertEquals(bank.id, form.accountId)
        assertEquals("", form.note)
    }

    @Test
    fun noFieldTakesAnEditWhileThePaymentOfAnEditLoads() {
        val model = editModel(stored())
        model.open()

        model.setAmount("5")
        model.setNote("x")

        assertEquals("", model.view().form.amountText)
        assertEquals("", model.view().form.note)
    }

    // ---- 點擊儲存: the order of the checks (由上而下，符合即停止) ----

    @Test
    fun anAddSavesTheValuesAndTheMessageIsTheAddSuccessAndTheReturnIsTheCardPage() {
        world.exampleThroughRow(6, cardA, bank)
        val cash = world.cash("現金")
        val model = readyAdd()
        model.setAmount("3500")
        model.setDate(CalendarDate(2026, 11, 20))
        model.selectAccount(cash.id)
        model.setNote("11 月帳單")

        val outcome = saveOf(model)

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), outcome)
        val payment = storedPayments().last()
        assertEquals(cardA.id, payment.cardId)
        assertEquals(3_500L, payment.amount)
        assertEquals(CalendarDate(2026, 11, 20), payment.date)
        assertEquals(cash.id, payment.accountId)
        assertEquals("11 月帳單", payment.note)
    }

    @Test
    fun anAddLowersTheBalanceOfTheDeductAccountAndTheUnpaidAmountOfTheCard() {
        val model = readyAdd()
        model.setAmount("2000")

        saveOf(model)

        assertEquals(8_000, world.balances.balanceOf(bank.id))
        assertEquals(0, world.unpaid.of(cardA.id, world.today).unpaid)
    }

    @Test
    fun anAddOfThePartPaymentLeavesTheRestOfTheUnpaidAmount() {
        world.exampleThroughRow(5, cardA, bank)
        val model = readyAdd()
        assertEquals("5500", model.view().form.amountText)
        model.setAmount("2000")

        saveOf(model)

        // example row 6: 本期應繳 3,500 and unpaid 7,500
        assertEquals(7_500, world.unpaid.of(cardA.id, world.today).unpaid)
        assertEquals(3_500, world.unpaid.of(cardA.id, world.today).currentDue)
    }

    @Test
    fun anEditSavesTheNewValuesAndKeepsTheIdAndTheCardAndTheMessageIsTheEditSuccess() {
        val cash = world.cash("現金")
        val payment = stored(2_000, bank.id, CalendarDate(2026, 11, 15), "舊")
        val model = readyEdit(payment)
        model.setAmount("2500")
        model.setDate(CalendarDate(2026, 11, 16))
        model.selectAccount(cash.id)
        model.setNote("新")

        val outcome = saveOf(model)

        assertEquals(PaymentSaveOutcome.Saved("儲存成功，繳款已更新。", PaymentFormOrigin.CardPage), outcome)
        val saved = storedPayments().single()
        assertEquals(payment.id, saved.id)
        assertEquals(cardA.id, saved.cardId)
        assertEquals(2_500L, saved.amount)
        assertEquals(CalendarDate(2026, 11, 16), saved.date)
        assertEquals(cash.id, saved.accountId)
        assertEquals("新", saved.note)
    }

    @Test
    fun anEditOpenedFromTheMonthListOf2026Oct10ReturnsToTheMonthListOfThatMonthAfterTheSave() {
        val payment = stored(2_000, bank.id, CalendarDate(2026, 10, 20))
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.setAmount("2100")

        val outcome = saveOf(model)

        assertEquals(
            PaymentSaveOutcome.Saved("儲存成功，繳款已更新。", PaymentFormOrigin.MonthList(YearMonth(2026, 10))),
            outcome,
        )
    }

    @Test
    fun anEditOpenedFromTheMonthListReturnsToThatMonthEvenWhenTheDateMovesToAnotherMonth() {
        val payment = stored(2_000, bank.id, CalendarDate(2026, 10, 20))
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.setDate(CalendarDate(2026, 11, 2))

        val outcome = assertIs<PaymentSaveOutcome.Saved>(saveOf(model))

        assertEquals(PaymentFormOrigin.MonthList(YearMonth(2026, 10)), outcome.returnTo)
    }

    @Test
    fun anAddAlwaysReturnsToTheCardPageEvenWhenItIsGivenAnotherOrigin() {
        val model = readyAdd(origin = PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.setAmount("100")

        val outcome = assertIs<PaymentSaveOutcome.Saved>(saveOf(model))

        assertEquals(PaymentFormOrigin.CardPage, outcome.returnTo)
    }

    @Test
    fun anEditOfAPaymentOfAnArchivedCardSaves() {
        val payment = stored()
        world.archiveCard(cardA)
        val model = readyEdit(payment)
        model.setAmount("2100")

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertEquals(2_100L, storedPayments().single().amount)
    }

    @Test
    fun anEditThatKeepsTheArchivedDeductAccountOfThePaymentSaves() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        world.archiveAccount(old)
        val model = readyEdit(payment)
        model.setAmount("100")

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertEquals(old.id, storedPayments().single().accountId)
    }

    // row 1: 編輯時，繳款已不存在

    @Test
    fun anEditOfAPaymentThatIsGoneByTheSaveGoesBackAndReloadsWithTheSaveFailure() {
        val payment = stored()
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.setAmount("100")
        world.paymentRepository.delegate.delete(payment.id)

        val outcome = saveOf(model)

        assertEquals(
            PaymentSaveOutcome.GoBack("儲存失敗，此繳款已不存在。", PaymentFormOrigin.MonthList(YearMonth(2026, 10))),
            outcome,
        )
        assertFalse(model.view().saving)
    }

    @Test
    fun aPaymentThatIsGoneIsCheckedBeforeTheArchivedAccountAndBeforeTheMinimumBalance() {
        val low = world.current("低額活存", 1_000, minimum = 900)
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        val model = readyEdit(payment)
        model.selectAccount(low.id)
        model.setAmount("500")
        world.paymentRepository.delegate.delete(payment.id)
        world.archiveAccount(low)

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.GoBack>(outcome)
        assertEquals("儲存失敗，此繳款已不存在。", outcome.message)
    }

    // row 2: 新增時，信用卡在儲存前已被封存

    @Test
    fun anAddForACardThatWasArchivedBeforeTheSaveGoesBackToTheCardPageWithTheArchivedMessage() {
        val model = readyAdd()
        model.setAmount("100")
        world.archiveCard(cardA)

        val outcome = saveOf(model)

        assertEquals(
            PaymentSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法繳款。", PaymentFormOrigin.CardPage),
            outcome,
        )
        assertTrue(storedPayments().isEmpty())
        assertFalse(model.view().saving)
    }

    @Test
    fun anArchivedCardIsCheckedBeforeTheArchivedAccountAndBeforeTheMinimumBalance() {
        val low = world.current("低額活存", 1_000, minimum = 900)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("500")
        world.archiveCard(cardA)
        world.archiveAccount(low)

        val outcome = saveOf(model)

        val goBack = assertIs<PaymentSaveOutcome.GoBack>(outcome)
        assertEquals("儲存失敗，此信用卡(卡A)已封存，無法繳款。", goBack.message)
    }

    // row 3: 所選扣款帳戶在儲存前已被封存，且不是這筆繳款原本使用的帳戶

    @Test
    fun anAccountThatWasArchivedBeforeTheSaveStaysOnTheFormClearsTheAccountAndKeepsTheOtherInput() {
        val cash = world.cash("現金")
        val model = readyAdd()
        model.setAmount("700")
        model.setDate(CalendarDate(2026, 11, 20))
        model.selectAccount(cash.id)
        model.setNote("保留")
        world.archiveAccount(cash)

        val outcome = saveOf(model)

        assertEquals(
            PaymentSaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(PaymentField.Account)),
            outcome,
        )
        val view = model.view()
        assertNull(view.form.accountId)
        assertEquals("700", view.form.amountText)
        assertEquals(CalendarDate(2026, 11, 20), view.form.date)
        assertEquals("保留", view.form.note)
        assertFalse(view.saving)
        assertFalse(view.accountOptions.any { it.id == cash.id })
        assertFalse(view.canSave)
        assertEquals("儲存失敗，帳戶(現金)已封存，請重新選擇。", view.message?.text)
        assertTrue(view.message?.isError == true)
        assertNull(view.errors[PaymentField.Account])
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun theAccountFieldAfterTheClearShowsItsRequiredMessageOnlyAfterTheUserTouchesItAgain() {
        val cash = world.cash("現金")
        val model = readyAdd()
        model.setAmount("700")
        model.touch(PaymentField.Account)
        model.selectAccount(cash.id)
        world.archiveAccount(cash)
        saveOf(model)

        assertNull(model.view().errors[PaymentField.Account])
        model.touch(PaymentField.Account)
        assertEquals("請選擇扣款帳戶。", model.view().errors[PaymentField.Account])
    }

    @Test
    fun afterTheClearAnotherAccountCanBeChosenAndTheSaveGoesThrough() {
        val cash = world.cash("現金")
        val model = readyAdd()
        model.setAmount("700")
        model.selectAccount(cash.id)
        world.archiveAccount(cash)
        saveOf(model)

        model.selectAccount(bank.id)
        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertEquals(bank.id, storedPayments().single().accountId)
    }

    @Test
    fun anEditThatChoseAnotherAccountThatWasArchivedBeforeTheSaveClearsTheAccount() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        val cash = world.cash("現金")
        val model = readyEdit(payment)
        model.selectAccount(cash.id)
        world.archiveAccount(cash)

        val outcome = saveOf(model)

        assertEquals(
            PaymentSaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(PaymentField.Account)),
            outcome,
        )
        assertNull(model.view().form.accountId)
    }

    @Test
    fun anAccountThatTheOriginalPaymentUsesAndThatWasArchivedAfterTheOpenIsNotAnError() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        val model = readyEdit(payment)
        model.setAmount("100")
        world.archiveAccount(old)

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
    }

    @Test
    fun anArchivedAccountIsCheckedBeforeTheMinimumBalanceDialog() {
        val low = world.current("低額活存", 1_000, minimum = 900)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("500")
        world.archiveAccount(low)

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Stay>(outcome)
        assertNull(model.view().minimumDialog)
    }

    // row 4: the minimum-balance dialog

    @Test
    fun aPaymentThatTakesTheAccountBelowItsMinimumBalanceShowsTheDialogWithTheAccountLineAndSavesNothing() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")

        val outcome = saveOf(model)

        val confirm = assertIs<PaymentSaveOutcome.ConfirmMinimum>(outcome)
        assertEquals(
            listOf(MinimumBalanceLine("活存", "儲存後餘額 NT$ 8,000", "存款下限 NT$ 9,000")),
            confirm.lines,
        )
        assertEquals("活存：儲存後餘額 NT$ 8,000，存款下限 NT$ 9,000", confirm.lines.single().text)
        assertTrue(storedPayments().isEmpty())
        val dialog = assertNotNull(model.view().minimumDialog)
        assertEquals("餘額低於存款下限", dialog.title)
        assertEquals("儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", dialog.body)
        assertEquals(confirm.lines, dialog.lines)
        assertEquals("返回修改", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
        assertFalse(model.view().saving)
    }

    @Test
    fun theDialogShowsNothingWhenTheBalanceAfterThePaymentIsExactlyTheMinimum() {
        val low = world.current("活存", 10_000, minimum = 8_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertNull(model.view().minimumDialog)
    }

    @Test
    fun theDialogShowsWhenTheBalanceAfterThePaymentIs1BelowTheMinimum() {
        val low = world.current("活存", 10_000, minimum = 8_001)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")

        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
    }

    @Test
    fun anAccountWithoutAMinimumNeverShowsTheDialog() {
        val model = readyAdd()
        model.setAmount("999999999")

        assertIs<PaymentSaveOutcome.Saved>(saveOf(model))
    }

    @Test
    fun theDialogLineUsesTheBalanceAfterThePaymentAndTheMinimumOfTheChosenDeductAccountOnly() {
        world.current("乙銀", 100, minimum = 5_000)
        val low = world.current("活存", 10_000, minimum = 9_500)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")

        val outcome = assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))

        assertEquals(listOf("活存：儲存後餘額 NT$ 8,000，存款下限 NT$ 9,500"), outcome.lines.map { it.text })
    }

    @Test
    fun anAccountThatIsAlreadyBelowItsMinimumShowsTheDialogWhenThePaymentLowersItAgain() {
        val low = world.current("活存", 1_000, minimum = 5_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("100")

        val outcome = assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))

        assertEquals("活存：儲存後餘額 NT$ 900，存款下限 NT$ 5,000", outcome.lines.single().text)
    }

    @Test
    fun anEditThatLowersTheAmountOfAPaymentOfABelowMinimumAccountShowsNoDialogBecauseTheBalanceRises() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment)
        model.setAmount("1500")

        assertIs<PaymentSaveOutcome.Saved>(saveOf(model))
    }

    @Test
    fun anEditThatRaisesTheAmountBelowTheMinimumShowsTheDialogWithTheBalanceThatCountsTheReplacedPayment() {
        val low = world.current("活存", 10_000, minimum = 7_000)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment)
        model.setAmount("3500")

        val outcome = assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))

        // 10,000 - 3,500 = 6,500 (the stored payment of 2,000 is replaced, not paid twice)
        assertEquals("活存：儲存後餘額 NT$ 6,500，存款下限 NT$ 7,000", outcome.lines.single().text)
    }

    @Test
    fun anEditThatKeepsTheAmountOfAPaymentOfAnAccountThatIsBelowTheMinimumShowsNoDialog() {
        val low = world.current("活存", 10_000, minimum = 9_500)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment)
        model.setNote("只改備註")

        assertIs<PaymentSaveOutcome.Saved>(saveOf(model))
    }

    @Test
    fun anEditThatMovesThePaymentToAnotherAccountChecksTheNewAccountWithoutTheOldPayment() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val payment = stored(2_000, bank.id)
        val model = readyEdit(payment)
        model.selectAccount(low.id)

        val outcome = assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))

        assertEquals("活存：儲存後餘額 NT$ 8,000，存款下限 NT$ 9,000", outcome.lines.single().text)
    }

    @Test
    fun backToEditClosesTheDialogKeepsTheInputAndSavesNothing() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        model.setNote("保留")
        saveOf(model)

        model.tapMinimumBack()

        val view = model.view()
        assertNull(view.minimumDialog)
        assertEquals("2000", view.form.amountText)
        assertEquals(low.id, view.form.accountId)
        assertEquals("保留", view.form.note)
        assertTrue(storedPayments().isEmpty())
        assertTrue(view.canSave)
    }

    @Test
    fun saveAnywayClosesTheDialogCoversTheFormAndSavesWithoutAskingAgain() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        saveOf(model)

        val request = assertNotNull(model.tapMinimumConfirm())

        assertNull(model.view().minimumDialog)
        assertTrue(model.view().saving)
        assertTrue(request.minimumConfirmed)
        val outcome = model.finishSave(model.performSave(request))
        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), outcome)
        assertEquals(8_000, world.balances.balanceOf(low.id))
        assertNull(model.view().minimumDialog)
    }

    @Test
    fun afterBackToEditASecondTapOnSaveShowsTheDialogAgain() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        saveOf(model)
        model.tapMinimumBack()

        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
    }

    @Test
    fun theMinimumBalanceDialogComesBeforeTheWriteFailure() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        world.paymentRepository.failSave = true

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.ConfirmMinimum>(outcome)
    }

    @Test
    fun afterSaveAnywayAWriteFailureStaysOnTheFormAndTheNextSaveAsksAgain() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        saveOf(model)
        world.paymentRepository.failSave = true
        val request = assertNotNull(model.tapMinimumConfirm())

        val failed = model.finishSave(model.performSave(request))

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), failed)
        assertEquals("2000", model.view().form.amountText)
        world.paymentRepository.failSave = false
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
    }

    @Test
    fun saveAnywayOfAnEditUpdatesThePaymentAndReturnsToThePageThatOpenedIt() {
        val low = world.current("活存", 10_000, minimum = 7_000)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        model.setAmount("3500")
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))

        val request = assertNotNull(model.tapMinimumConfirm())
        val outcome = model.finishSave(model.performSave(request))

        assertEquals(
            PaymentSaveOutcome.Saved("儲存成功，繳款已更新。", PaymentFormOrigin.MonthList(YearMonth(2026, 10))),
            outcome,
        )
        assertEquals(payment.id, storedPayments().single().id)
        assertEquals(3_500L, storedPayments().single().amount)
        assertEquals(6_500, world.balances.balanceOf(low.id))
    }

    @Test
    fun saveAnywayStillStopsAtAnAccountThatWasArchivedWhileTheDialogWasOpen() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
        world.archiveAccount(low)

        val request = assertNotNull(model.tapMinimumConfirm())
        val outcome = model.finishSave(model.performSave(request))

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(PaymentField.Account)), outcome)
        assertNull(model.view().minimumDialog)
        assertNull(model.view().form.accountId)
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun saveAnywayStillStopsAtAPaymentThatWasDeletedWhileTheDialogWasOpen() {
        val low = world.current("活存", 10_000, minimum = 7_000)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment)
        model.setAmount("3500")
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
        world.paymentRepository.delegate.delete(payment.id)

        val request = assertNotNull(model.tapMinimumConfirm())
        val outcome = model.finishSave(model.performSave(request))

        assertEquals(PaymentSaveOutcome.GoBack("儲存失敗，此繳款已不存在。", PaymentFormOrigin.CardPage), outcome)
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun saveAnywayStillStopsAtACardThatWasArchivedWhileTheDialogWasOpen() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(saveOf(model))
        world.archiveCard(cardA)

        val request = assertNotNull(model.tapMinimumConfirm())
        val outcome = model.finishSave(model.performSave(request))

        assertEquals(
            PaymentSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法繳款。", PaymentFormOrigin.CardPage),
            outcome,
        )
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun saveAnywayDoesNothingWhenNoDialogIsOpenAndWhileASaveRuns() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")

        assertNull(model.tapMinimumConfirm())

        saveOf(model)
        assertNotNull(model.tapMinimumConfirm())
        assertNull(model.tapMinimumConfirm())
    }

    @Test
    fun backToEditDoesNothingWhenNoDialogIsOpen() {
        val model = readyAdd()
        model.setAmount("100")

        model.tapMinimumBack()

        assertEquals("100", model.view().form.amountText)
        assertNull(model.view().minimumDialog)
    }

    @Test
    fun aTapOnSaveWhileTheMinimumDialogIsOpenStartsNothing() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        saveOf(model)

        assertNull(model.beginSave())
        assertEquals(FormCancelResult.Ignored, model.tapCancel())
    }

    @Test
    fun noFieldTakesAnEditWhileTheMinimumDialogIsOpen() {
        val low = world.current("活存", 10_000, minimum = 9_000)
        val model = readyAdd()
        model.selectAccount(low.id)
        model.setAmount("2000")
        saveOf(model)

        model.setAmount("5")

        assertEquals("2000", model.view().form.amountText)
    }

    // row 5: 本機資料寫入失敗

    @Test
    fun aWriteFailureStaysOnTheFormKeepsTheInputAndShowsTheSaveFailure() {
        val model = readyAdd()
        model.setAmount("700")
        model.setNote("保留")
        world.paymentRepository.failSave = true

        val outcome = saveOf(model)

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        val view = model.view()
        assertEquals("700", view.form.amountText)
        assertEquals("保留", view.form.note)
        assertEquals(bank.id, view.form.accountId)
        assertFalse(view.saving)
        assertEquals("儲存失敗，請重新操作。", view.message?.text)
        assertTrue(view.message?.isError == true)
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun aWriteFailureCanBeRetriedAndTheSecondTapSaves() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.failSave = true
        saveOf(model)
        world.paymentRepository.failSave = false

        val outcome = saveOf(model)

        assertIs<PaymentSaveOutcome.Saved>(outcome)
        assertEquals(1, storedPayments().size)
    }

    @Test
    fun aWriteFailureOfAnEditKeepsTheStoredPayment() {
        val payment = stored(2_000)
        val model = readyEdit(payment)
        model.setAmount("900")
        world.paymentRepository.failSave = true

        val outcome = saveOf(model)

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals(2_000L, storedPayments().single().amount)
    }

    @Test
    fun aFailedReadDuringTheSaveIsASaveFailureThatStaysOnTheForm() {
        val payment = stored()
        val model = readyEdit(payment)
        model.setAmount("900")
        world.paymentRepository.failGet = true

        val outcome = saveOf(model)

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
    }

    @Test
    fun theSameFailureTwiceGivesTwoMessagesWithGrowingSerialsSoTheScreenShowsItAgain() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.failSave = true

        saveOf(model)
        val first = assertNotNull(model.view().message)
        saveOf(model)
        val second = assertNotNull(model.view().message)

        assertEquals(first.text, second.text)
        assertTrue(second.serial > first.serial)
    }

    @Test
    fun theMessageOfAFailedSaveEndsWhenTheNextSaveStarts() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.failSave = true
        saveOf(model)
        assertNotNull(model.view().message)

        assertNotNull(model.beginSave())

        assertNull(model.view().message)
    }

    @Test
    fun theCancellationOfASaveIsNotAFailure() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.cancelSave = true
        val request = assertNotNull(model.beginSave())

        assertFailsWith<CancellationException> { model.performSave(request) }
    }

    @Test
    fun anErrorThatTheScreenCaughtGivesTheSaveFailureOutcome() {
        val model = readyAdd()

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), model.saveFailedOutcome())
    }

    // rows 6 and 7: the success

    @Test
    fun theSaveMaskCoversTheFormUntilTheOutcomeIsApplied() {
        val model = readyAdd()
        model.setAmount("700")

        val request = assertNotNull(model.beginSave())
        assertTrue(model.view().saving)
        assertEquals(SaveButtonLook.SAVING, model.view().saveLook)
        assertFalse(model.view().saveLook.takesTap)
        assertFalse(model.view().saveLook.drawnDisabled)
        assertFalse(model.view().accountFieldEnabled)
        model.finishSave(model.performSave(request))
        assertTrue(model.view().accountFieldEnabled)

        assertFalse(model.view().saving)
    }

    @Test
    fun theRequestOfASaveHoldsTheValuesOfTheFormAtTheTapAndTheEntry() {
        val payment = stored(2_000, bank.id, CalendarDate(2026, 11, 15), "備")
        val model = readyEdit(payment)
        model.setAmount("2500")

        val request = assertNotNull(model.beginSave())

        assertEquals(2_500L, request.amount)
        assertEquals("備", request.form.note)
        assertEquals(PaymentFormEntry.Edit(payment.id), request.entry)
        assertFalse(request.minimumConfirmed)
    }

    // ---- repeated taps ----

    @Test
    fun aSecondTapOnSaveWhileTheFirstRunsStartsNothing() {
        val model = readyAdd()
        model.setAmount("700")

        assertNotNull(model.beginSave())

        assertNull(model.beginSave())
    }

    @Test
    fun aTapOnSaveAfterASuccessBeforeTheScreenLeavesStartsNothing() {
        val model = readyAdd()
        model.setAmount("700")
        saveOf(model)

        assertNull(model.beginSave())
        assertEquals(1, storedPayments().size)
    }

    @Test
    fun aTapOnSaveAfterAFailureThatLeavesTheFormStartsNothing() {
        val model = readyAdd()
        model.setAmount("700")
        world.archiveCard(cardA)
        saveOf(model)

        assertNull(model.beginSave())
    }

    @Test
    fun aTapOnSaveAfterAFailureThatStaysOnTheFormStartsANewSave() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.failSave = true
        saveOf(model)

        assertNotNull(model.beginSave())
    }

    @Test
    fun aTapOnSaveOfAFormThatCannotBeSavedStartsNothing() {
        val model = readyAdd(world.card(bank, "卡B"))

        assertNull(model.beginSave())
        assertFalse(model.view().saving)
    }

    @Test
    fun aTapOnSaveWhileTheOptionsLoadStartsNothing() {
        val model = addModel()
        model.open()
        model.finishEntryRead(model.readEntry())
        model.setAmount("700")

        assertNull(model.beginSave())
    }

    @Test
    fun aTapOnSaveWhileTheDiscardDialogIsOpenStartsNothing() {
        val model = readyAdd()
        model.setAmount("700")
        model.tapCancel()

        assertNull(model.beginSave())
    }

    @Test
    fun aTapOnSaveWhileTheDeleteDialogIsOpenStartsNothing() {
        val model = readyEdit(stored())
        model.setAmount("700")
        assertTrue(model.tapDelete())

        assertNull(model.beginSave())
    }

    // ---- 刪除 Dialog ----

    @Test
    fun theDeleteDialogOpensWithTheTitleBodyAndTwoButtons() {
        val model = readyEdit(stored())

        assertTrue(model.tapDelete())

        val dialog = assertNotNull(model.view().deleteDialog)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertFalse(dialog.deleting)
        assertNull(dialog.error)
    }

    @Test
    fun cancelInTheDeleteDialogClosesItAndTheStoredPaymentStays() {
        val model = readyEdit(stored())
        model.tapDelete()

        assertTrue(model.cancelDelete())

        assertNull(model.view().deleteDialog)
        assertEquals(1, storedPayments().size)
    }

    @Test
    fun cancelOfADeleteDialogThatIsNotOpenDoesNothing() {
        assertFalse(readyEdit(stored()).cancelDelete())
    }

    @Test
    fun aTapOnDeleteWhileTheDeleteDialogIsOpenOrAnotherDialogIsOpenDoesNothing() {
        val model = readyEdit(stored())
        model.setAmount("5")
        assertEquals(FormCancelResult.ShowDiscardDialog, model.tapCancel())
        assertFalse(model.tapDelete())
        model.cancelDiscard()
        assertTrue(model.tapDelete())
        assertFalse(model.tapDelete())
    }

    // row 1: 繳款已不存在

    @Test
    fun aDeleteOfAPaymentThatNoLongerExistsClosesTheDialogAndGoesBackWithTheDeleteFailure() {
        val payment = stored()
        val model = readyEdit(payment)
        world.paymentRepository.delegate.delete(payment.id)

        val outcome = deleteOf(model)

        assertEquals(PaymentDeleteOutcome.GoBack("刪除失敗，此繳款已不存在。", PaymentFormOrigin.CardPage), outcome)
        assertNull(model.view().deleteDialog)
    }

    @Test
    fun aDeleteOfAPaymentThatNoLongerExistsReturnsToTheMonthListOfTheEntry() {
        val payment = stored(2_000, bank.id, CalendarDate(2026, 10, 3))
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))
        world.paymentRepository.delegate.delete(payment.id)

        val outcome = deleteOf(model)

        assertEquals(
            PaymentDeleteOutcome.GoBack("刪除失敗，此繳款已不存在。", PaymentFormOrigin.MonthList(YearMonth(2026, 10))),
            outcome,
        )
    }

    @Test
    fun theMissingPaymentIsCheckedBeforeTheWriteFailure() {
        val payment = stored()
        val model = readyEdit(payment)
        world.paymentRepository.delegate.delete(payment.id)
        world.paymentRepository.failDelete = true

        val outcome = deleteOf(model)

        assertIs<PaymentDeleteOutcome.GoBack>(outcome)
    }

    // row 3: 本機資料寫入失敗

    @Test
    fun aWriteFailureOfTheDeleteKeepsTheDialogOpenWithTheErrorAndTheStoredPayment() {
        val model = readyEdit(stored())
        world.paymentRepository.failDelete = true

        val outcome = deleteOf(model)

        assertEquals(PaymentDeleteOutcome.Failed("刪除失敗，請重新操作。"), outcome)
        val dialog = assertNotNull(model.view().deleteDialog)
        assertEquals("刪除失敗，請重新操作。", dialog.error)
        assertFalse(dialog.deleting)
        assertEquals(1, storedPayments().size)
    }

    @Test
    fun aFailedDeleteCanBeRetriedFromTheSameDialog() {
        val model = readyEdit(stored())
        world.paymentRepository.failDelete = true
        deleteOf(model)
        world.paymentRepository.failDelete = false

        val again = assertNotNull(model.beginDelete())
        val outcome = model.finishDelete(model.performDelete(again))

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), outcome)
        assertTrue(storedPayments().isEmpty())
    }

    @Test
    fun theErrorOfAFailedDeleteEndsWhenTheNextConfirmStarts() {
        val model = readyEdit(stored())
        world.paymentRepository.failDelete = true
        deleteOf(model)

        assertNotNull(model.beginDelete())

        assertNull(model.view().deleteDialog?.error)
    }

    @Test
    fun aFailedReadDuringTheDeleteIsADeleteFailureThatKeepsTheDialogOpen() {
        val model = readyEdit(stored())
        world.paymentRepository.failGet = true

        val outcome = deleteOf(model)

        assertEquals(PaymentDeleteOutcome.Failed("刪除失敗，請重新操作。"), outcome)
        assertNotNull(model.view().deleteDialog)
    }

    @Test
    fun theCancellationOfADeleteIsNotAFailure() {
        val model = readyEdit(stored())
        world.paymentRepository.cancelDelete = true
        model.tapDelete()
        val id = assertNotNull(model.beginDelete())

        assertFailsWith<CancellationException> { model.performDelete(id) }
    }

    @Test
    fun anErrorThatTheScreenCaughtGivesTheDeleteFailureOutcome() {
        assertEquals(PaymentDeleteOutcome.Failed("刪除失敗，請重新操作。"), readyEdit(stored()).deleteFailedOutcome())
    }

    // row 4: 繳款存在

    @Test
    fun aDeleteOfAnExistingPaymentClosesTheDialogDeletesItAndReturnsToTheCardPageWithTheSuccessMessage() {
        val payment = stored(2_000)
        val model = readyEdit(payment)
        assertEquals(8_000, world.balances.balanceOf(bank.id))

        val outcome = deleteOf(model)

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), outcome)
        assertNull(model.view().deleteDialog)
        assertTrue(storedPayments().isEmpty())
        assertEquals(10_000, world.balances.balanceOf(bank.id))
    }

    @Test
    fun aDeleteRaisesTheUnpaidAmountOfTheCardAgain() {
        world.exampleThroughRow(7, cardA, bank)
        val payment = storedPayments().last()
        val before = world.unpaid.of(cardA.id, world.today).unpaid
        val model = readyEdit(payment)

        deleteOf(model)

        assertEquals(before + 3_500, world.unpaid.of(cardA.id, world.today).unpaid)
    }

    @Test
    fun aDeleteOpenedFromTheMonthListReturnsToThatMonthList() {
        val payment = stored(2_000, bank.id, CalendarDate(2026, 10, 3))
        val model = readyEdit(payment, PaymentFormOrigin.MonthList(YearMonth(2026, 10)))

        val outcome = deleteOf(model)

        assertEquals(
            PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.MonthList(YearMonth(2026, 10))),
            outcome,
        )
    }

    @Test
    fun aDeleteOfAPaymentOfAnArchivedCardWorks() {
        val payment = stored()
        world.archiveCard(cardA)
        val model = readyEdit(payment)

        assertIs<PaymentDeleteOutcome.Deleted>(deleteOf(model))
    }

    @Test
    fun aDeleteOfAPaymentOfAnArchivedDeductAccountWorks() {
        val old = world.cash("舊現金")
        val payment = stored(accountId = old.id)
        world.archiveAccount(old)
        val model = readyEdit(payment)

        assertIs<PaymentDeleteOutcome.Deleted>(deleteOf(model))
    }

    @Test
    fun aDeleteShowsNoMinimumBalanceDialogAlsoWhenTheAccountIsBelowItsMinimum() {
        val low = world.current("活存", 10_000, minimum = 9_900)
        val payment = stored(2_000, low.id)
        val model = readyEdit(payment)

        val outcome = deleteOf(model)

        assertIs<PaymentDeleteOutcome.Deleted>(outcome)
        assertNull(model.view().minimumDialog)
    }

    @Test
    fun aDeleteDoesNotCheckTheFieldsOfTheFormSoAnInvalidFormStillDeletes() {
        val payment = stored()
        val model = readyEdit(payment)
        model.setAmount("0")
        model.setNote("字".repeat(101))

        assertIs<PaymentDeleteOutcome.Deleted>(deleteOf(model))
    }

    // the mask and the repeated taps of the delete dialog

    @Test
    fun whileTheDeleteRunsTheDialogHasAMaskAndBothButtonsTakeNoTap() {
        val model = readyEdit(stored())
        model.tapDelete()

        assertNotNull(model.beginDelete())

        val dialog = assertNotNull(model.view().deleteDialog)
        assertTrue(dialog.deleting)
        assertEquals(DialogButtonLook.BUSY, model.view().deleteButtonLook)
        assertFalse(model.view().deleteButtonLook.takesTap)
        assertFalse(model.cancelDelete())
        assertNotNull(model.view().deleteDialog)
    }

    @Test
    fun theButtonsOfTheDeleteDialogTakeTapsBeforeTheConfirm() {
        val model = readyEdit(stored())
        model.tapDelete()

        assertEquals(DialogButtonLook.READY, model.view().deleteButtonLook)
    }

    @Test
    fun aSecondConfirmWhileTheDeleteRunsStartsNothing() {
        val model = readyEdit(stored())
        model.tapDelete()

        assertNotNull(model.beginDelete())

        assertNull(model.beginDelete())
    }

    @Test
    fun aConfirmAfterTheSuccessBeforeTheScreenLeavesStartsNothing() {
        val model = readyEdit(stored())
        deleteOf(model)

        assertNull(model.beginDelete())
    }

    @Test
    fun aConfirmAfterTheDeleteThatLeftTheFormStartsNothing() {
        val payment = stored()
        val model = readyEdit(payment)
        world.paymentRepository.delegate.delete(payment.id)
        deleteOf(model)

        assertNull(model.beginDelete())
    }

    @Test
    fun aConfirmWhenTheDeleteDialogIsNotOpenStartsNothing() {
        val model = readyEdit(stored())

        assertNull(model.beginDelete())
    }

    @Test
    fun noFieldTakesAnEditWhileTheDeleteDialogIsOpen() {
        val model = readyEdit(stored(2_000))
        model.tapDelete()

        model.setAmount("5")
        model.setNote("x")

        assertEquals("2000", model.view().form.amountText)
        assertEquals("", model.view().form.note)
    }

    // ---- the gate after the screen draws the new state ----

    @Test
    fun aSaveThatLeftTheFormStartsNoSecondSaveAfterTheScreenDrewTheState() {
        val model = readyAdd()
        model.setAmount("700")
        assertIs<PaymentSaveOutcome.Saved>(saveOf(model))
        assertNull(model.beginSave())

        model.screenShowsNewState()

        assertNull(model.beginSave())
        assertNull(model.tapMinimumConfirm())
        assertEquals(1, storedPayments().size)
        assertEquals(700, storedPayments().single().amount)
        assertEquals(9_300, world.balances.balanceOf(bank.id))
    }

    @Test
    fun aSaveThatWentBackStartsNothingAfterTheScreenDrewTheState() {
        val payment = stored()
        val model = readyEdit(payment)
        model.setAmount("700")
        world.paymentRepository.delegate.delete(payment.id)
        assertIs<PaymentSaveOutcome.GoBack>(saveOf(model))

        model.screenShowsNewState()

        assertNull(model.beginSave())
        assertFalse(model.tapDelete())
        assertNull(model.beginDelete())
        assertEquals(0, storedPayments().size)
    }

    @Test
    fun aDeleteThatLeftTheFormStartsNothingAfterTheScreenDrewTheState() {
        val payment = stored()
        val model = readyEdit(payment)
        assertIs<PaymentDeleteOutcome.Deleted>(deleteOf(model))

        model.screenShowsNewState()

        assertNull(model.beginSave())
        assertFalse(model.tapDelete())
        assertNull(model.beginDelete())
        assertEquals(0, storedPayments().size)
    }

    @Test
    fun aDeleteThatWentBackStartsNothingAfterTheScreenDrewTheState() {
        val payment = stored()
        val model = readyEdit(payment)
        world.paymentRepository.delegate.delete(payment.id)
        assertIs<PaymentDeleteOutcome.GoBack>(deleteOf(model))

        model.screenShowsNewState()

        assertNull(model.beginSave())
        assertFalse(model.tapDelete())
        assertNull(model.beginDelete())
    }

    @Test
    fun aFailedSaveThatStaysStillOpensTheGateAfterTheScreenDrewTheState() {
        val model = readyAdd()
        model.setAmount("700")
        world.paymentRepository.failSave = true
        assertIs<PaymentSaveOutcome.Stay>(saveOf(model))
        world.paymentRepository.failSave = false

        model.screenShowsNewState()

        assertIs<PaymentSaveOutcome.Saved>(saveOf(model))
        assertEquals(1, storedPayments().size)
    }
}

/**
 * The services of the payment form over in-memory repositories. The payment repository and the account list can fail on
 * demand. The clock never moves.
 */
private class PaymentWorld {
    var today = CalendarDate(2026, 11, 25)

    val accountRepository = PaymentFlakyAccounts(InMemoryAccountRepository())
    val cardRepository = PaymentFlakyCards(InMemoryCardRepository())
    val paymentRepository = PaymentFlakyPayments(InMemoryCardPaymentRepository())
    private val categoryRepository = InMemoryCategoryRepository()
    private val transactionRepository = InMemoryTransactionRepository()
    private val pointsRepository = InMemoryPointsRecordRepository()
    private val storeRepository = InMemoryStoreRepository()

    val accounts = AccountService(accountRepository, pointsRepository, cardRepository)
    val cards = CardService(cardRepository, accountRepository)
    private val categories = CategoryService(categoryRepository)
    private val transactions = TransactionService(
        transactionRepository, accountRepository, categoryRepository, clock = { 5_000L }, stores = storeRepository,
        cards = cardRepository,
    )
    val payments = CardPaymentService(paymentRepository, cardRepository, accountRepository, clock = { 5_000L })
    val balances = BalanceService(accountRepository, transactionRepository, pointsRepository, paymentRepository)
    val unpaid = CardUnpaidService(cardRepository, transactionRepository, paymentRepository)

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    fun model(entry: PaymentFormEntry, origin: PaymentFormOrigin) =
        PaymentFormModel(payments, cards, accounts, unpaid, balances, { today }, entry, origin)

    fun current(name: String, balance: Long = 10_000, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    fun cash(name: String, balance: Long = 2_000): Account = accounts.create(name, AccountType.CASH, balance)

    fun fixedDeposit(name: String): Account = accounts.create(name, AccountType.FIXED_DEPOSIT, 0)

    fun usd(name: String = "美元活存"): Account =
        accounts.create(name, AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))

    fun points(name: String): Account =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun card(bound: Account, name: String, closingDay: Int? = null, dueDay: Int? = null, initialUnpaid: Long = 0): Card =
        cards.create(CardDraft(name, bound.id, closingDay = closingDay, dueDay = dueDay, initialUnpaid = initialUnpaid))

    fun archiveCard(card: Card) {
        cardRepository.delegate.save(cardRepository.delegate.get(card.id)!!.copy(archived = true))
    }

    fun archiveAccount(account: Account): Account {
        accountRepository.delegate.save(accountRepository.delegate.get(account.id)!!.copy(archived = true))
        return account
    }

    fun cardExpense(card: Card, account: Account, amount: Long, date: CalendarDate = today) {
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id, cardId = card.id))
    }

    fun cardRefund(card: Card, account: Account, amount: Long, date: CalendarDate = today) {
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, account.id, categoryId = salary.id, cardId = card.id))
    }

    /**
     * The rows of 信用卡.md 計算範例 up to [row] for 卡A: row 2 is a 3,000 expense on 10/20, row 3 a 1,000 expense on 11/02,
     * row 4 a 500 refund on 11/03, row 5 a 4,000 expense on 11/10, row 6 a 2,000 payment on 11/15, row 7 a 3,500 payment on 11/20.
     */
    fun exampleThroughRow(row: Int, card: Card, account: Account) {
        if (row >= 2) cardExpense(card, account, 3_000, CalendarDate(2026, 10, 20))
        if (row >= 3) cardExpense(card, account, 1_000, CalendarDate(2026, 11, 2))
        if (row >= 4) cardRefund(card, account, 500, CalendarDate(2026, 11, 3))
        if (row >= 5) cardExpense(card, account, 4_000, CalendarDate(2026, 11, 10))
        if (row >= 6) payments.add(card.id, CardPaymentDraft(2_000, CalendarDate(2026, 11, 15), account.id))
        if (row >= 7) payments.add(card.id, CardPaymentDraft(3_500, CalendarDate(2026, 11, 20), account.id))
    }
}

/** A payment repository whose read, write and delete fail or are cancelled on demand. */
private class PaymentFlakyPayments(val delegate: CardPaymentRepository) : CardPaymentRepository {
    var failGet = false
    var cancelGet = false
    var failSave = false
    var cancelSave = false
    var failDelete = false
    var cancelDelete = false

    override fun get(id: String): CardPayment? {
        if (cancelGet) throw CancellationException("cancelled")
        if (failGet) throw IllegalStateException("cannot read")
        return delegate.get(id)
    }

    override fun getAll(): List<CardPayment> = delegate.getAll()

    override fun getOf(cardId: String): List<CardPayment> = delegate.getOf(cardId)

    override fun save(payment: CardPayment) {
        if (cancelSave) throw CancellationException("cancelled")
        if (failSave) throw IllegalStateException("disk full")
        delegate.save(payment)
    }

    override fun delete(id: String) {
        if (cancelDelete) throw CancellationException("cancelled")
        if (failDelete) throw IllegalStateException("disk full")
        delegate.delete(id)
    }
}

/** An account repository whose list read fails or is cancelled on demand. */
private class PaymentFlakyAccounts(val delegate: AccountRepository) : AccountRepository {
    var failGetAll = false
    var cancelGetAll = false

    override fun get(id: String): Account? = delegate.get(id)

    override fun getAll(): List<Account> {
        if (cancelGetAll) throw CancellationException("cancelled")
        if (failGetAll) throw IllegalStateException("cannot read")
        return delegate.getAll()
    }

    override fun save(account: Account) = delegate.save(account)
}

/** A card repository whose read fails or is cancelled on demand. */
private class PaymentFlakyCards(val delegate: CardRepository) : CardRepository {
    var failGet = false
    var cancelGet = false

    override fun get(id: String): Card? {
        if (cancelGet) throw CancellationException("cancelled")
        if (failGet) throw IllegalStateException("cannot read")
        return delegate.get(id)
    }

    override fun getAll(): List<Card> = delegate.getAll()

    override fun save(card: Card) = delegate.save(card)
}
