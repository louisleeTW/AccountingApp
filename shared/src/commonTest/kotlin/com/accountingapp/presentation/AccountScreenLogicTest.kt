package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the stage-3 account screens draw and do, decided in `:shared`: the lines of an account card, the hints under the
 * rate fields, and the result of the cancel button, the back arrow and the system back key of the form.
 */
class AccountScreenLogicTest {
    private val accountRepo = InMemoryAccountRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val list = AccountListModel(accounts, BalanceService(accountRepo, InMemoryTransactionRepository(), InMemoryPointsRecordRepository()))
    private val formModel = AccountFormModel(accounts)

    private fun cardOf(name: String, showArchived: Boolean = false) = list.load(showArchived).rows.first { it.name == name }

    // ---- the lines of an account card (frames 70:2 and 70:113: balance, then the TWD value, then the summary) ----

    @Test
    fun aForeignCardShowsTheBalanceThenTheTwdValueThenTheSummary() {
        accounts.create("美元活存", AccountType.CURRENT, -120_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.00"))

        assertEquals(listOf("-USD 1,200.00", "約 -NT$ 38,400", "活存"), cardOf("美元活存").bodyLines)
    }

    @Test
    fun aTwdCardShowsTheBalanceThenTheSummaryAndNoSecondLine() {
        accounts.create("郵局活存", AccountType.CURRENT, 8_500)

        assertEquals(listOf("NT$ 8,500", "活存"), cardOf("郵局活存").bodyLines)
    }

    @Test
    fun aForeignFixedDepositKeepsItsSummaryAfterTheTwdValue() {
        accounts.create(
            "美元定存",
            AccountType.FIXED_DEPOSIT,
            30_000,
            maturityDate = CalendarDate(2027, 3, 15),
            currency = Currency.USD,
            initialRate = ExchangeRate.parse("30.00"),
        )

        val lines = cardOf("美元定存").bodyLines

        assertEquals(3, lines.size)
        assertEquals("USD 300.00", lines[0])
        assertEquals("約 NT$ 9,000", lines[1])
        assertTrue(lines[2].startsWith("定存 · 2027/03/15"))
    }

    @Test
    fun anArchivedForeignCardShowsTheSameLines() {
        val usd = accounts.create("舊美元帳戶", AccountType.CURRENT, 30_000, currency = Currency.USD, initialRate = ExchangeRate.parse("30.00"))
        accounts.archive(usd.id)

        assertEquals(listOf("USD 300.00", "約 NT$ 9,000", "活存"), cardOf("舊美元帳戶", showArchived = true).bodyLines)
    }

    // ---- the hints under the rate fields (frames 71:2, 71:193, 117:2) ----

    @Test
    fun theInitialRateHintNamesTheCurrencyOfTheForm() {
        assertEquals("單位 TWD：1 USD = 輸入值 TWD，至多六位小數", initialRateHint(Currency.USD))
        assertEquals("單位 TWD：1 JPY = 輸入值 TWD，至多六位小數", initialRateHint(Currency.JPY))
    }

    @Test
    fun aTwdFormHasNoInitialRateHint() {
        assertNull(initialRateHint(Currency.TWD))
    }

    @Test
    fun theInterestRateHintIsTheUnitAndTheDecimals() {
        assertEquals("單位 %，至多兩位小數", INTEREST_RATE_HINT)
    }

    // ---- the cancel button, the back arrow and the system back key ----

    @Test
    fun theBackKeyOfAnUnchangedAddFormLeaves() {
        val initial = AddAccountForm()

        assertEquals(FormCancelResult.Leave, accountFormExit(initial, initial, saving = false))
    }

    @Test
    fun theBackKeyOfAChangedAddFormAsksToDiscard() {
        val initial = AddAccountForm()

        assertEquals(FormCancelResult.ShowDiscardDialog, accountFormExit(initial.copy(name = "現金"), initial, saving = false))
    }

    @Test
    fun aNewCurrencyIsAChangeThatTheBackKeyAsksAbout() {
        val initial = AddAccountForm()

        assertEquals(
            FormCancelResult.ShowDiscardDialog,
            accountFormExit(initial.withCurrency(Currency.USD), initial, saving = false),
        )
    }

    @Test
    fun aFieldChangedBackToItsFirstValueLeavesWithoutAsking() {
        val initial = AddAccountForm()
        val back = initial.copy(name = "現金").copy(name = "")

        assertEquals(FormCancelResult.Leave, accountFormExit(back, initial, saving = false))
    }

    @Test
    fun theBackKeyOfAnUnchangedEditFormLeavesAndOfAChangedRateAsks() {
        val account = accounts.create("美元活存", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("30.5"))
        val loaded = assertIs<AccountEditLoad.Form>(formModel.loadForEdit(account.id)).form

        assertEquals(FormCancelResult.Leave, accountFormExit(loaded, loaded, saving = false))
        assertEquals(
            FormCancelResult.ShowDiscardDialog,
            accountFormExit(loaded.copy(initialRateText = "31.00"), loaded, saving = false),
        )
    }

    @Test
    fun theBackKeyWhileTheFormIsStillLoadingLeaves() {
        assertEquals(FormCancelResult.Leave, accountFormExit(form = null, initial = null, saving = false))
    }

    @Test
    fun theBackKeyDoesNothingWhileTheSaveRuns() {
        val initial = AddAccountForm()

        assertEquals(FormCancelResult.Ignored, accountFormExit(initial, initial, saving = true))
        assertEquals(FormCancelResult.Ignored, accountFormExit(initial.copy(name = "現金"), initial, saving = true))
    }
}
