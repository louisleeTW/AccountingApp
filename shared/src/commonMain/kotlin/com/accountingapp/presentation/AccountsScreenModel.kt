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

/** Validation errors of the add-account form, with the messages of the specification. */
enum class AddAccountError(val message: String) {
    NameRequired("請輸入帳戶名稱"),
    NameTooLong("名稱最多 20 字。"),
    DuplicateName("此帳戶名稱已存在。"),
    BalanceRequired("請輸入初始餘額"),
    BalanceNotInteger("金額需為整數。"),
    BalanceOutOfRange("金額需介於 -999,999,999 與 999,999,999 之間。"),
    /** The specification uses a date picker, so it has no message. This message is for typed text. */
    MaturityDateInvalid("到期日格式需為 yyyy/MM/dd。"),
    RateOutOfRange("利率需介於 0 與 100 之間。"),
    RateTooManyDecimals("利率至多兩位小數。"),
}

sealed class AddAccountResult {
    data class Saved(val account: Account) : AddAccountResult()
    data class Invalid(val error: AddAccountError) : AddAccountResult()
}

/** Screen logic of the account list and the add-account form. It has no Android types. */
class AccountsScreenModel(private val service: AccountService) {
    fun accounts(): List<AccountListItem> = service.list().map {
        AccountListItem(it.id, it.name, typeLabel(it.type), formatAmount(it.initialBalance))
    }

    /**
     * Maturity date (yyyy/MM/dd) and interest rate are optional and are read only for a fixed deposit.
     * For other types they are ignored, because the form hides them.
     */
    fun add(
        name: String,
        type: AccountType,
        balanceText: String,
        maturityDateText: String = "",
        interestRateText: String = "",
    ): AddAccountResult {
        val balance = when (val parsed = parseBalance(balanceText)) {
            is ParsedBalance.Value -> parsed.amount
            is ParsedBalance.Error -> return AddAccountResult.Invalid(parsed.error)
        }
        val isFixed = type == AccountType.FIXED_DEPOSIT
        val maturityDate = if (isFixed && maturityDateText.isNotBlank()) {
            parseDate(maturityDateText) ?: return AddAccountResult.Invalid(AddAccountError.MaturityDateInvalid)
        } else {
            null
        }
        return try {
            val rate = if (isFixed && interestRateText.isNotBlank()) InterestRate.parse(interestRateText) else null
            AddAccountResult.Saved(
                service.create(
                    name = name,
                    type = type,
                    initialBalance = balance,
                    maturityDate = maturityDate,
                    interestRate = rate,
                ),
            )
        } catch (e: DomainException) {
            AddAccountResult.Invalid(e.error.toFormError() ?: throw e)
        }
    }

    private sealed class ParsedBalance {
        data class Value(val amount: Long) : ParsedBalance()
        data class Error(val error: AddAccountError) : ParsedBalance()
    }

    private fun parseBalance(text: String): ParsedBalance {
        val cleaned = text.trim().replace(",", "")
        if (cleaned.isEmpty()) return ParsedBalance.Error(AddAccountError.BalanceRequired)
        if (decimalPattern.matches(cleaned)) return ParsedBalance.Error(AddAccountError.BalanceNotInteger)
        if (!integerPattern.matches(cleaned)) return ParsedBalance.Error(AddAccountError.BalanceNotInteger)
        val amount = cleaned.toLongOrNull() ?: return ParsedBalance.Error(AddAccountError.BalanceOutOfRange)
        return ParsedBalance.Value(amount)
    }

    private fun parseDate(text: String): CalendarDate? {
        val match = datePattern.matchEntire(text.trim()) ?: return null
        val (year, month, day) = match.destructured
        return try {
            CalendarDate(year.toInt(), month.toInt(), day.toInt())
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun DomainError.toFormError(): AddAccountError? = when (this) {
        DomainError.NameRequired -> AddAccountError.NameRequired
        DomainError.NameTooLong -> AddAccountError.NameTooLong
        DomainError.DuplicateName -> AddAccountError.DuplicateName
        DomainError.AmountOutOfRange -> AddAccountError.BalanceOutOfRange
        DomainError.RateOutOfRange -> AddAccountError.RateOutOfRange
        DomainError.RateTooManyDecimals -> AddAccountError.RateTooManyDecimals
        else -> null
    }

    private companion object {
        val integerPattern = Regex("""^-?\d+$""")
        val decimalPattern = Regex("""^-?\d*\.\d*$""")
        val datePattern = Regex("""^(\d{4})/(\d{1,2})/(\d{1,2})$""")

        fun typeLabel(type: AccountType): String = when (type) {
            AccountType.CURRENT -> "活存"
            AccountType.FIXED_DEPOSIT -> "定存"
            AccountType.CASH -> "隨身現金"
        }

        fun formatAmount(amount: Long): String {
            val digits = kotlin.math.abs(amount).toString().reversed().chunked(3).joinToString(",").reversed()
            return if (amount < 0) "-$digits" else digits
        }
    }
}
