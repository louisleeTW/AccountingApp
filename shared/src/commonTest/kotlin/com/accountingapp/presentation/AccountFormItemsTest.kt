package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Which fields the account form draws, in order (帳戶管理-新增編輯.md, heading 欄位說明; frames `stage-4 新增帳戶 點數` 213:2,
 * `stage-4 編輯帳戶 點數` 213:394), and the placeholder texts of the two points fields.
 */
class AccountFormItemsTest {
    private val blankForm = AddAccountForm()

    @Test
    fun theTypePointsShowsOnlyNameTypeUnitAndInitialPoints() {
        val form = blankForm.copy(type = AccountType.POINTS)

        assertEquals(
            listOf(AccountFormItem.Name, AccountFormItem.Type, AccountFormItem.PointsUnit, AccountFormItem.InitialPoints),
            form.visibleItems,
        )
    }

    @Test
    fun theTypePointsHidesTheOtherFieldsEvenWithAForeignCurrencyAndAFixedDepositSwitchedBefore() {
        val form = AddAccountForm(type = AccountType.FIXED_DEPOSIT, currency = Currency.USD, initialRateText = "31.5")
            .copy(type = AccountType.POINTS)

        assertEquals(
            listOf(AccountFormItem.Name, AccountFormItem.Type, AccountFormItem.PointsUnit, AccountFormItem.InitialPoints),
            form.visibleItems,
        )
    }

    @Test
    fun aCurrentAccountShowsTheStage3FieldsAndNoPointsField() {
        assertEquals(
            listOf(
                AccountFormItem.Name,
                AccountFormItem.Type,
                AccountFormItem.Currency,
                AccountFormItem.Balance,
                AccountFormItem.MinimumBalance,
            ),
            blankForm.visibleItems,
        )
    }

    @Test
    fun aForeignFixedDepositShowsTheRateAndTheMaturityFieldsInTheOrderOfTheForm() {
        val form = AddAccountForm(type = AccountType.FIXED_DEPOSIT, currency = Currency.USD)

        assertEquals(
            listOf(
                AccountFormItem.Name,
                AccountFormItem.Type,
                AccountFormItem.Currency,
                AccountFormItem.Balance,
                AccountFormItem.InitialRate,
                AccountFormItem.MaturityDate,
                AccountFormItem.InterestRate,
                AccountFormItem.MinimumBalance,
            ),
            form.visibleItems,
        )
    }

    @Test
    fun aCashAccountShowsNoMaturityDateAndNoInterestRate() {
        val form = blankForm.copy(type = AccountType.CASH)

        assertEquals(
            listOf(
                AccountFormItem.Name,
                AccountFormItem.Type,
                AccountFormItem.Currency,
                AccountFormItem.Balance,
                AccountFormItem.MinimumBalance,
            ),
            form.visibleItems,
        )
    }

    @Test
    fun switchingFromPointsToAnotherTypeHidesTheUnitAndTheInitialPointsAgain() {
        val points = blankForm.copy(type = AccountType.POINTS, pointsUnit = "哩", initialPointsText = "12500")

        val back = points.copy(type = AccountType.CASH)

        assertFalse(AccountFormItem.PointsUnit in back.visibleItems)
        assertFalse(AccountFormItem.InitialPoints in back.visibleItems)
    }

    @Test
    fun thePlaceholdersOfTheTwoPointsFieldsAreTheTextsOfTheSpecification() {
        assertEquals("請輸入點數單位", AccountFormPlaceholders.PointsUnit)
        assertEquals("請輸入初始點數", AccountFormPlaceholders.InitialPoints)
    }

    @Test
    fun thePlaceholdersAndTheHintOfTheOtherFieldsAreTheTextsOfTheFrames() {
        assertEquals("請輸入帳戶名稱", AccountFormPlaceholders.Name)
        assertEquals("請輸入初始餘額", AccountFormPlaceholders.Balance)
        assertEquals("請輸入初始匯率", AccountFormPlaceholders.InitialRate)
        assertEquals("請輸入年利率", AccountFormPlaceholders.InterestRate)
        assertEquals("請輸入存款下限", AccountFormPlaceholders.MinimumBalance)
        assertEquals("選填，空白表示不設下限", MINIMUM_BALANCE_HINT)
    }

    @Test
    fun theFormOpensWithAnEmptyUnitAndTheInitialPointsZero() {
        val form = blankForm.copy(type = AccountType.POINTS)

        assertEquals("", form.pointsUnit)
        assertEquals("0", form.initialPointsText)
        assertFalse(form.copy(name = "航空哩程").validate().canSave)
    }

    @Test
    fun aForeignCurrentOrCashAccountShowsTheInitialRateRightAfterTheBalance() {
        for (type in listOf(AccountType.CURRENT, AccountType.CASH)) {
            val form = AddAccountForm(type = type, currency = Currency.USD)

            assertEquals(
                listOf(
                    AccountFormItem.Name,
                    AccountFormItem.Type,
                    AccountFormItem.Currency,
                    AccountFormItem.Balance,
                    AccountFormItem.InitialRate,
                    AccountFormItem.MinimumBalance,
                ),
                form.visibleItems,
                "fields of $type",
            )
        }
    }

    @Test
    fun aTwdFixedDepositShowsNoInitialRate() {
        assertEquals(
            listOf(
                AccountFormItem.Name,
                AccountFormItem.Type,
                AccountFormItem.Currency,
                AccountFormItem.Balance,
                AccountFormItem.MaturityDate,
                AccountFormItem.InterestRate,
                AccountFormItem.MinimumBalance,
            ),
            AddAccountForm(type = AccountType.FIXED_DEPOSIT).visibleItems,
        )
    }
}
