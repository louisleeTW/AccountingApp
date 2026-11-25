package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.Currency
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.MoneyFormat

sealed class AccountSaveOutcome {
    data class Saved(val message: String) : AccountSaveOutcome()
    /** Duplicate name: stay on the form and show the message under the name field. */
    data class NameError(val message: String) : AccountSaveOutcome()
    /** Leave the form, reload the list, and show the error. */
    data class GoBack(val message: String) : AccountSaveOutcome()
    data class Failed(val message: String) : AccountSaveOutcome()
}

sealed class AccountEditLoad {
    data class Form(val form: AddAccountForm) : AccountEditLoad()
    data class Rejected(val message: String) : AccountEditLoad()
}

/** Screen logic of the add and edit forms of an account. Field checks are in [AddAccountForm.validate]. */
class AccountFormModel(private val accounts: AccountService) {
    fun loadForEdit(id: String): AccountEditLoad {
        val account = accounts.get(id) ?: return AccountEditLoad.Rejected("編輯失敗，此帳戶已不存在。")
        if (account.archived) return AccountEditLoad.Rejected("編輯失敗，此帳戶(${account.name})已封存，無法編輯。")
        return AccountEditLoad.Form(
            AddAccountForm(
                name = account.name,
                type = account.type,
                balanceText = MoneyFormat.plain(account.initialBalance, account.currency),
                maturityDate = account.maturityDate,
                interestRateText = account.interestRate?.toString() ?: "",
                minimumBalanceText = account.minimumBalance?.let { MoneyFormat.plain(it, account.currency) } ?: "",
                currency = account.currency,
                initialRateText = account.initialRate?.toString() ?: "",
            ),
        )
    }

    fun create(form: AddAccountForm): AccountSaveOutcome = save {
        val isFixed = form.type == AccountType.FIXED_DEPOSIT
        accounts.create(
            name = form.name,
            type = form.type,
            initialBalance = balanceOf(form, form.currency),
            maturityDate = form.maturityDate.takeIf { isFixed },
            interestRate = rateOf(form).takeIf { isFixed },
            minimumBalance = minimumBalanceOf(form, form.currency),
            currency = form.currency,
            initialRate = initialRateOf(form, form.currency),
        ).name to "新增成功，帳戶(%s)已建立。"
    }

    fun update(id: String, form: AddAccountForm): AccountSaveOutcome {
        val current = accounts.get(id) ?: return AccountSaveOutcome.GoBack("儲存失敗，此帳戶已不存在。")
        if (current.archived) return AccountSaveOutcome.GoBack("儲存失敗，此帳戶(${current.name})已封存，無法編輯。")
        // The type and the currency cannot change: the amounts are read in the currency of the stored account.
        val currency = current.currency
        return save {
            accounts.update(
                id,
                form.name,
                balanceOf(form, currency),
                form.maturityDate,
                rateOf(form),
                minimumBalanceOf(form, currency),
                initialRateOf(form, currency),
            ).name to "儲存成功，帳戶(%s)已更新。"
        }
    }

    private fun balanceOf(form: AddAccountForm, currency: Currency): Long =
        (parseBalance(form.balanceText, currency) as? ParsedBalance.Value)?.amount
            ?: throw DomainException(DomainError.AmountOutOfRange)

    private fun minimumBalanceOf(form: AddAccountForm, currency: Currency): Long? =
        when (val parsed = parseMinimumBalance(form.minimumBalanceText, currency)) {
            is ParsedMinimumBalance.Value -> parsed.amount
            is ParsedMinimumBalance.Error -> throw DomainException(DomainError.MinimumBalanceOutOfRange)
        }

    /** Null for TWD: the hidden rate field is not saved. A foreign currency without a valid rate fails. */
    private fun initialRateOf(form: AddAccountForm, currency: Currency): ExchangeRate? =
        if (!currency.isForeign) null else ExchangeRate.parse(form.initialRateText)

    private fun rateOf(form: AddAccountForm): InterestRate? =
        form.interestRateText.takeIf { it.isNotBlank() }?.let(InterestRate::parse)

    private fun save(block: () -> Pair<String, String>): AccountSaveOutcome = try {
        val (name, template) = block()
        AccountSaveOutcome.Saved(template.replace("%s", name))
    } catch (e: DomainException) {
        when (e.error) {
            DomainError.DuplicateName -> AccountSaveOutcome.NameError("此帳戶名稱已存在。")
            else -> AccountSaveOutcome.Failed("儲存失敗，請重新操作。")
        }
    }
}
