package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate

/** One row of the account list, with texts ready to show. */
data class AccountListItem(val id: String, val name: String, val typeLabel: String, val balanceText: String)

/** Validation errors of the add-account form, with the messages of the specification and the field that shows each. */
enum class AddAccountError(val message: String, val field: AddAccountField) {
    NameRequired("請輸入帳戶名稱", AddAccountField.Name),
    NameTooLong("名稱最多 20 字。", AddAccountField.Name),
    DuplicateName("此帳戶名稱已存在。", AddAccountField.Name),
    BalanceRequired("請輸入初始餘額", AddAccountField.Balance),
    BalanceNotInteger("金額需為整數。", AddAccountField.Balance),
    BalanceOutOfRange("金額需介於 -999,999,999 與 999,999,999 之間。", AddAccountField.Balance),
    BalanceTooManyDecimals("金額至多兩位小數。", AddAccountField.Balance),
    BalanceOutOfRangeDecimal("金額需介於 -999,999,999.99 與 999,999,999.99 之間。", AddAccountField.Balance),
    RateOutOfRange("利率需介於 0 與 100 之間。", AddAccountField.InterestRate),
    RateTooManyDecimals("利率至多兩位小數。", AddAccountField.InterestRate),
    MinimumBalanceNotInteger("存款下限需為整數。", AddAccountField.MinimumBalance),
    MinimumBalanceOutOfRange("存款下限需介於 0 與 999,999,999 之間。", AddAccountField.MinimumBalance),
    MinimumBalanceTooManyDecimals("存款下限至多兩位小數。", AddAccountField.MinimumBalance),
    MinimumBalanceOutOfRangeDecimal("存款下限需介於 0 與 999,999,999.99 之間。", AddAccountField.MinimumBalance),
    InitialRateNotPositive("初始匯率需大於 0。", AddAccountField.InitialRate),
    InitialRateTooManyDecimals("初始匯率至多六位小數。", AddAccountField.InitialRate),
    InitialRateTooLarge("初始匯率不可大於 9,999.999999。", AddAccountField.InitialRate),
    PointsUnitTooLong("點數單位最多 5 字。", AddAccountField.PointsUnit),
    InitialPointsOutOfRange("初始點數需介於 0 與 999,999,999 之間。", AddAccountField.InitialPoints),
    InitialPointsNotInteger("初始點數需為整數。", AddAccountField.InitialPoints),
}

sealed class AddAccountResult {
    data class Saved(val account: Account) : AddAccountResult()
    data class Invalid(val error: AddAccountError) : AddAccountResult()
}

/** Screen logic of the account list and the add-account form. It has no Android types. */
class AccountsScreenModel(private val service: AccountService) {
    fun accounts(): List<AccountListItem> = service.list().map {
        AccountListItem(it.id, it.name, accountTypeLabel(it.type), formatAmount(it.initialBalance))
    }

    /**
     * Maturity date (from the date picker) and interest rate are optional and are read only for a fixed deposit.
     * For other types they are ignored, because the form hides them. A points account is added by
     * [AccountFormModel], which has its unit and its initial points; this model refuses it.
     */
    fun add(
        name: String,
        type: AccountType,
        balanceText: String,
        maturityDate: CalendarDate? = null,
        interestRateText: String = "",
    ): AddAccountResult {
        require(type != AccountType.POINTS) { "A points account is added by AccountFormModel." }
        val balance = when (val parsed = parseBalance(balanceText)) {
            is ParsedBalance.Value -> parsed.amount
            is ParsedBalance.Error -> return AddAccountResult.Invalid(parsed.error)
        }
        val isFixed = type == AccountType.FIXED_DEPOSIT
        return try {
            val rate = if (isFixed && interestRateText.isNotBlank()) InterestRate.parse(interestRateText) else null
            AddAccountResult.Saved(
                service.create(
                    name = name,
                    type = type,
                    initialBalance = balance,
                    maturityDate = maturityDate.takeIf { isFixed },
                    interestRate = rate,
                ),
            )
        } catch (e: DomainException) {
            AddAccountResult.Invalid(e.error.toFormError() ?: throw e)
        }
    }

    private fun DomainError.toFormError(): AddAccountError? = when (this) {
        DomainError.NameRequired -> AddAccountError.NameRequired
        DomainError.NameTooLong -> AddAccountError.NameTooLong
        DomainError.DuplicateName -> AddAccountError.DuplicateName
        DomainError.AmountOutOfRange -> AddAccountError.BalanceOutOfRange
        DomainError.RateOutOfRange -> AddAccountError.RateOutOfRange
        DomainError.RateTooManyDecimals -> AddAccountError.RateTooManyDecimals
        DomainError.MinimumBalanceOutOfRange -> AddAccountError.MinimumBalanceOutOfRange
        else -> null
    }

    private companion object {
        fun formatAmount(amount: Long): String = TwdFormat.twd(amount).replace("NT$ ", "")
    }
}
