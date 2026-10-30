package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType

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

    fun add(name: String, type: AccountType, balanceText: String): AddAccountResult {
        val balance = when (val parsed = parseBalance(balanceText)) {
            is ParsedBalance.Value -> parsed.amount
            is ParsedBalance.Error -> return AddAccountResult.Invalid(parsed.error)
        }
        return try {
            AddAccountResult.Saved(service.create(name = name, type = type, initialBalance = balance))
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

    private fun DomainError.toFormError(): AddAccountError? = when (this) {
        DomainError.NameRequired -> AddAccountError.NameRequired
        DomainError.NameTooLong -> AddAccountError.NameTooLong
        DomainError.DuplicateName -> AddAccountError.DuplicateName
        DomainError.AmountOutOfRange -> AddAccountError.BalanceOutOfRange
        else -> null
    }

    private companion object {
        val integerPattern = Regex("""^-?\d+$""")
        val decimalPattern = Regex("""^-?\d*\.\d*$""")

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
