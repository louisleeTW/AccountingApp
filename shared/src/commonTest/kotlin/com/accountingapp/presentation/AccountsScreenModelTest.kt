package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.account.InterestRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountsScreenModelTest {
    private val service = AccountService(InMemoryAccountRepository())
    private val model = AccountsScreenModel(service)

    @Test
    fun addedAccountIsSavedAndShownInTheListSortedByName() {
        model.add(name = "錢包", type = AccountType.CASH, balanceText = "500")

        val result = model.add(name = " 玉山活存 ", type = AccountType.CURRENT, balanceText = "-1,200")

        val saved = assertIs<AddAccountResult.Saved>(result)
        assertEquals("玉山活存", saved.account.name)
        assertEquals(-1_200, saved.account.initialBalance)
        assertEquals(
            listOf(
                AccountListItem(saved.account.id, "玉山活存", "活存", "-1,200"),
                AccountListItem(service.list().last().id, "錢包", "隨身現金", "500"),
            ),
            model.accounts(),
        )
    }

    @Test
    fun blankBalanceIsRequiredAndNothingIsSaved() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "  ")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceRequired), result)
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun decimalBalanceIsRejectedWithTheIntegerMessage() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "10.5")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceNotInteger), result)
        assertEquals("金額需為整數。", AddAccountError.BalanceNotInteger.message)
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun outOfRangeBalanceIsRejectedWithTheRangeMessage() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "1000000000")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceOutOfRange), result)
        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", AddAccountError.BalanceOutOfRange.message)
    }

    @Test
    fun nameErrorsFromTheDomainAreShownWithTheSpecMessages() {
        model.add(name = "錢包", type = AccountType.CASH, balanceText = "0")

        assertEquals(AddAccountResult.Invalid(AddAccountError.NameRequired), model.add("  ", AccountType.CASH, "0"))
        assertEquals(AddAccountResult.Invalid(AddAccountError.NameTooLong), model.add("a".repeat(21), AccountType.CASH, "0"))
        assertEquals(AddAccountResult.Invalid(AddAccountError.DuplicateName), model.add("錢包", AccountType.CURRENT, "0"))
        assertEquals("此帳戶名稱已存在。", AddAccountError.DuplicateName.message)
        assertEquals("名稱最多 20 字。", AddAccountError.NameTooLong.message)
        assertEquals(1, model.accounts().size)
    }

    @Test
    fun fixedDepositIsSavedWithMaturityDateAndInterestRate() {
        val result = model.add("台銀定存", AccountType.FIXED_DEPOSIT, "100,000", maturityDateText = "2027/03/31", interestRateText = "1.65")

        val saved = assertIs<AddAccountResult.Saved>(result)
        assertEquals(CalendarDate(2027, 3, 31), saved.account.maturityDate)
        assertEquals(InterestRate.parse("1.65"), saved.account.interestRate)
        assertEquals(saved.account, service.get(saved.account.id))
    }

    @Test
    fun fixedDepositWithBlankOptionalFieldsIsSavedWithoutThem() {
        val result = model.add("台銀定存", AccountType.FIXED_DEPOSIT, "0", maturityDateText = " ", interestRateText = "")

        val saved = assertIs<AddAccountResult.Saved>(result)
        assertNull(saved.account.maturityDate)
        assertNull(saved.account.interestRate)
    }

    @Test
    fun interestRateErrorsAreShownWithTheSpecMessagesAndNothingIsSaved() {
        assertEquals(
            AddAccountResult.Invalid(AddAccountError.RateOutOfRange),
            model.add("定存", AccountType.FIXED_DEPOSIT, "0", interestRateText = "100.5"),
        )
        assertEquals(
            AddAccountResult.Invalid(AddAccountError.RateOutOfRange),
            model.add("定存", AccountType.FIXED_DEPOSIT, "0", interestRateText = "-1"),
        )
        assertEquals(
            AddAccountResult.Invalid(AddAccountError.RateTooManyDecimals),
            model.add("定存", AccountType.FIXED_DEPOSIT, "0", interestRateText = "1.234"),
        )
        assertEquals("利率需介於 0 與 100 之間。", AddAccountError.RateOutOfRange.message)
        assertEquals("利率至多兩位小數。", AddAccountError.RateTooManyDecimals.message)
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun maturityDateThatIsNotARealDateIsRejectedAndNothingIsSaved() {
        assertEquals(
            AddAccountResult.Invalid(AddAccountError.MaturityDateInvalid),
            model.add("定存", AccountType.FIXED_DEPOSIT, "0", maturityDateText = "2027/02/30"),
        )
        assertEquals(
            AddAccountResult.Invalid(AddAccountError.MaturityDateInvalid),
            model.add("定存", AccountType.FIXED_DEPOSIT, "0", maturityDateText = "2027-03-31"),
        )
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun maturityDateAndRateAreIgnoredForAccountsThatAreNotFixedDeposits() {
        val result = model.add("錢包", AccountType.CASH, "0", maturityDateText = "not a date", interestRateText = "abc")

        val saved = assertIs<AddAccountResult.Saved>(result)
        assertNull(saved.account.maturityDate)
        assertNull(saved.account.interestRate)
    }
}
