package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.money.Currency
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
                pointsUnit = account.pointsUnit ?: "",
                initialPointsText = account.initialPoints?.toString() ?: "0",
            ),
        )
    }

    /**
     * Only the fields that the type shows are read: the hidden ones are dropped and never validated. A points account
     * saves its unit and its initial points; any other type saves none of them.
     */
    fun create(form: AddAccountForm): AccountSaveOutcome = save {
        val created = if (form.type == AccountType.POINTS) {
            accounts.create(
                name = form.name,
                type = AccountType.POINTS,
                initialBalance = 0,
                pointsUnit = form.pointsUnit,
                initialPoints = initialPointsOf(form),
            )
        } else {
            val isFixed = form.type == AccountType.FIXED_DEPOSIT
            accounts.create(
                name = form.name,
                type = form.type,
                initialBalance = balanceOf(form, form.currency),
                maturityDate = form.maturityDate.takeIf { isFixed },
                interestRate = if (isFixed) rateOf(form) else null,
                minimumBalance = minimumBalanceOf(form, form.currency),
                currency = form.currency,
                initialRate = initialRateOf(form, form.currency),
            )
        }
        created.name to "新增成功，帳戶(%s)已建立。"
    }

    fun update(id: String, form: AddAccountForm): AccountSaveOutcome {
        val current = accounts.get(id) ?: return AccountSaveOutcome.GoBack("儲存失敗，此帳戶已不存在。")
        if (current.archived) return AccountSaveOutcome.GoBack("儲存失敗，此帳戶(${current.name})已封存，無法編輯。")
        // The type and the currency cannot change: the fields come from the stored account's type and currency.
        val currency = current.currency
        return save {
            val updated = if (current.isPoints) {
                accounts.update(
                    id,
                    form.name,
                    0,
                    pointsUnit = form.pointsUnit,
                    initialPoints = initialPointsOf(form),
                )
            } else {
                accounts.update(
                    id,
                    form.name,
                    balanceOf(form, currency),
                    form.maturityDate,
                    if (current.type == AccountType.FIXED_DEPOSIT) rateOf(form) else null,
                    minimumBalanceOf(form, currency),
                    initialRateOf(form, currency),
                )
            }
            updated.name to "儲存成功，帳戶(%s)已更新。"
        }
    }

    /**
     * The initial points of the form. Text that is not a whole number gives -1, which the service refuses as out of
     * range, so the checks keep their order: name, unit, initial points.
     */
    private fun initialPointsOf(form: AddAccountForm): Long =
        (parseInitialPoints(form.initialPointsText) as? ParsedInitialPoints.Value)?.points ?: -1L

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
            DomainError.PointsBalanceBelowZero -> AccountSaveOutcome.Failed("儲存失敗，點數餘額不可低於 0。")
            else -> AccountSaveOutcome.Failed("儲存失敗，請重新操作。")
        }
    } catch (e: Exception) {
        // A write that fails (not a rule of the domain): the form stays as typed, nothing is stored, a second tap retries.
        rethrowCancellation(e)
        AccountSaveOutcome.Failed("儲存失敗，請重新操作。")
    }
}
