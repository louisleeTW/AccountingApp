package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate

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
                balanceText = account.initialBalance.toString(),
                maturityDate = account.maturityDate,
                interestRateText = account.interestRate?.toString() ?: "",
                minimumBalanceText = account.minimumBalance?.toString() ?: "",
            ),
        )
    }

    fun create(form: AddAccountForm): AccountSaveOutcome = save {
        val isFixed = form.type == AccountType.FIXED_DEPOSIT
        accounts.create(
            name = form.name,
            type = form.type,
            initialBalance = balanceOf(form),
            maturityDate = form.maturityDate.takeIf { isFixed },
            interestRate = rateOf(form).takeIf { isFixed },
            minimumBalance = minimumBalanceOf(form),
        ).name to "新增成功，帳戶(%s)已建立。"
    }

    fun update(id: String, form: AddAccountForm): AccountSaveOutcome {
        val current = accounts.get(id) ?: return AccountSaveOutcome.GoBack("儲存失敗，此帳戶已不存在。")
        if (current.archived) return AccountSaveOutcome.GoBack("儲存失敗，此帳戶(${current.name})已封存，無法編輯。")
        return save {
            accounts.update(id, form.name, balanceOf(form), form.maturityDate, rateOf(form), minimumBalanceOf(form)).name to
                "儲存成功，帳戶(%s)已更新。"
        }
    }

    private fun balanceOf(form: AddAccountForm): Long =
        (parseBalance(form.balanceText) as? ParsedBalance.Value)?.amount
            ?: throw DomainException(DomainError.AmountOutOfRange)

    private fun minimumBalanceOf(form: AddAccountForm): Long? =
        when (val parsed = parseMinimumBalance(form.minimumBalanceText)) {
            is ParsedMinimumBalance.Value -> parsed.amount
            is ParsedMinimumBalance.Error -> throw DomainException(DomainError.MinimumBalanceOutOfRange)
        }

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
