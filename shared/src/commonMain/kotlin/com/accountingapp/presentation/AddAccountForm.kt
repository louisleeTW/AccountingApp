package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.Names
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.account.PointsLimits
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.parseAmount

/** The field of the add-account form that shows a validation message. */
enum class AddAccountField { Name, Balance, InterestRate, MinimumBalance, InitialRate, PointsUnit, InitialPoints }

/**
 * The label of each field of the account form (stage-3 frames 71:2, 71:323, 117:2; field table of the specification).
 * A required field carries the marker ` *`. The rate field of a fixed deposit is `利率`: the unit is in its hint.
 */
object AccountFormLabels {
    const val Name = "名稱 *"
    const val Type = "類型 *"
    const val Currency = "幣別 *"
    const val Balance = "初始餘額 *"
    const val InitialRate = "初始匯率 *"
    const val MaturityDate = "到期日"
    const val InterestRate = "利率"
    const val MinimumBalance = "存款下限"
    const val PointsUnit = "點數單位 *"
    const val InitialPoints = "初始點數 *"
}

/** The text that stands in an empty field of the account form (the field table of 帳戶管理-新增編輯.md). */
object AccountFormPlaceholders {
    const val Name = "請輸入帳戶名稱"
    const val Balance = "請輸入初始餘額"
    const val InitialRate = "請輸入初始匯率"
    const val InterestRate = "請輸入年利率"
    const val MinimumBalance = "請輸入存款下限"
    const val PointsUnit = "請輸入點數單位"
    const val InitialPoints = "請輸入初始點數"
}

/** The fields of the account form that the screen draws, in the order of the form. */
enum class AccountFormItem { Name, Type, Currency, Balance, InitialRate, MaturityDate, InterestRate, MinimumBalance, PointsUnit, InitialPoints }

/** The values of the add-account form. The maturity date comes from the date picker, so it is always a real date. */
data class AddAccountForm(
    val name: String = "",
    val type: AccountType = AccountType.CURRENT,
    val balanceText: String = "0",
    val maturityDate: CalendarDate? = null,
    val interestRateText: String = "",
    /** Blank means no minimum balance. */
    val minimumBalanceText: String = "",
    val currency: Currency = Currency.TWD,
    /** 1 unit of [currency] = this many TWD. Only a foreign currency has it. */
    val initialRateText: String = "",
    /** Only a points account has it. Trimmed on save; only spaces counts as empty. */
    val pointsUnit: String = "",
    /** Only a points account has it. Default 0. */
    val initialPointsText: String = "0",
) {
    /** True when the user changed something since [initial], so cancel must ask before it leaves. */
    fun hasChangesFrom(initial: AddAccountForm): Boolean = this != initial

    private val isPoints: Boolean get() = type == AccountType.POINTS

    /** A points account has no currency, no initial balance, no maturity date, no rate, and no minimum balance. */
    val showsCurrency: Boolean get() = !isPoints
    val showsBalance: Boolean get() = !isPoints
    val showsMaturityDate: Boolean get() = type == AccountType.FIXED_DEPOSIT
    val showsInterestRate: Boolean get() = type == AccountType.FIXED_DEPOSIT
    val showsMinimumBalance: Boolean get() = !isPoints

    /** The initial rate field shows only for a foreign currency of an account that has a currency. */
    val showsInitialRate: Boolean get() = !isPoints && currency.isForeign

    /** Only a points account has a unit and initial points. */
    val showsPointsUnit: Boolean get() = isPoints
    val showsInitialPoints: Boolean get() = isPoints

    /** The fields that show for the type and the currency, in the order of the form (frames 24:841, 71:2, 117:2, 213:2). */
    val visibleItems: List<AccountFormItem>
        get() = listOfNotNull(
            AccountFormItem.Name,
            AccountFormItem.Type,
            AccountFormItem.Currency.takeIf { showsCurrency },
            AccountFormItem.Balance.takeIf { showsBalance },
            AccountFormItem.InitialRate.takeIf { showsInitialRate },
            AccountFormItem.MaturityDate.takeIf { showsMaturityDate },
            AccountFormItem.InterestRate.takeIf { showsInterestRate },
            AccountFormItem.MinimumBalance.takeIf { showsMinimumBalance },
            AccountFormItem.PointsUnit.takeIf { showsPointsUnit },
            AccountFormItem.InitialPoints.takeIf { showsInitialPoints },
        )

    /**
     * The form after the user picks [newCurrency]: the balance and the minimum balance keep their text (they are
     * checked again for the new currency), and the initial rate text is cleared, which also drops the rate of TWD.
     */
    fun withCurrency(newCurrency: Currency): AddAccountForm =
        if (newCurrency == currency) this else copy(currency = newCurrency, initialRateText = "")
}

/** The text of an account type in the form and in the lists. */
fun accountTypeLabel(type: AccountType): String = when (type) {
    AccountType.CURRENT -> "活存"
    AccountType.FIXED_DEPOSIT -> "定存"
    AccountType.CASH -> "隨身現金"
    AccountType.POINTS -> "點數"
}

/** The options of the type radio, in order. */
val accountTypeOptions: List<Pair<AccountType, String>> = AccountType.entries.map { it to accountTypeLabel(it) }

/** The options of the currency dropdown, in order. */
val accountCurrencyOptions: List<Currency> = Currency.entries

/** The text of an option of the currency dropdown: the code and the Chinese name of the currency, for example `USD（美元）`. */
fun currencyOptionLabel(currency: Currency): String = "${currency.name}（${currencyChineseName(currency)}）"

/** The Chinese name of a currency, as a user in Taiwan knows it. */
fun currencyChineseName(currency: Currency): String = when (currency) {
    Currency.TWD -> "新台幣"
    Currency.USD -> "美元"
    Currency.JPY -> "日圓"
    Currency.EUR -> "歐元"
    Currency.CNY -> "人民幣"
    Currency.HKD -> "港幣"
    Currency.KRW -> "韓元"
    Currency.GBP -> "英鎊"
    Currency.AUD -> "澳幣"
    Currency.SGD -> "新加坡幣"
    Currency.THB -> "泰銖"
}

/** The type options are enabled only when adding: the type cannot change after the account exists. */
fun accountTypeEnabled(isEdit: Boolean): Boolean = !isEdit

/** The title of the disabled type options on edit; null when adding. */
fun accountTypeDisabledTitle(isEdit: Boolean): String? = "建立後不可更改類型".takeIf { isEdit }

/** The currency dropdown is enabled only when adding: the currency cannot change after the account exists. */
fun accountCurrencyEnabled(isEdit: Boolean): Boolean = !isEdit

/** The title of the disabled currency dropdown on edit; null when adding. */
fun accountCurrencyDisabledTitle(isEdit: Boolean): String? = "建立後不可更改幣別".takeIf { isEdit }

/**
 * Real-time validation of the form. A field that has a message shows it under the field.
 * An empty required field has no message, but [canSave] is false.
 */
data class AddAccountValidation(
    val nameError: AddAccountError? = null,
    val balanceError: AddAccountError? = null,
    val interestRateError: AddAccountError? = null,
    val minimumBalanceError: AddAccountError? = null,
    val initialRateError: AddAccountError? = null,
    val canSave: Boolean,
    val pointsUnitError: AddAccountError? = null,
    val initialPointsError: AddAccountError? = null,
)

/**
 * Checks the rules that need no database. A duplicate name is found only at save time,
 * and [AddAccountError.field] tells the screen to show it under the name field.
 */
fun AddAccountForm.validate(): AddAccountValidation {
    val trimmedName = name.trim()
    val nameError = if (trimmedName.length > Names.MAX_LENGTH) AddAccountError.NameTooLong else null
    // A hidden field counts for no required check and no validation.
    if (type == AccountType.POINTS) return validatePoints(trimmedName, nameError)
    val balanceBlank = balanceText.isBlank()
    val balanceError = if (balanceBlank) null else (parseBalance(balanceText, currency) as? ParsedBalance.Error)?.error
    val rateError = if (showsInterestRate && interestRateText.isNotBlank()) rateError(interestRateText) else null
    val minimumBalanceError = if (minimumBalanceText.isBlank()) {
        null
    } else {
        (parseMinimumBalance(minimumBalanceText, currency) as? ParsedMinimumBalance.Error)?.error
    }
    val initialRateBlank = initialRateText.isBlank()
    val initialRateError = if (!showsInitialRate || initialRateBlank) null else initialRateError(initialRateText)
    val initialRateReady = !showsInitialRate || (!initialRateBlank && initialRateError == null)
    val canSave = trimmedName.isNotEmpty() && !balanceBlank && initialRateReady &&
        nameError == null && balanceError == null && rateError == null && minimumBalanceError == null
    return AddAccountValidation(nameError, balanceError, rateError, minimumBalanceError, initialRateError, canSave)
}

/** The checks of a points account: the name, the unit, and the initial points. Nothing else is shown. */
private fun AddAccountForm.validatePoints(trimmedName: String, nameError: AddAccountError?): AddAccountValidation {
    val trimmedUnit = pointsUnit.trim()
    val unitError = if (trimmedUnit.length > PointsLimits.UNIT_MAX_LENGTH) AddAccountError.PointsUnitTooLong else null
    val parsedPoints = parseInitialPoints(initialPointsText)
    val pointsError = (parsedPoints as? ParsedInitialPoints.Error)?.error
    val canSave = trimmedName.isNotEmpty() && trimmedUnit.isNotEmpty() && parsedPoints is ParsedInitialPoints.Value &&
        nameError == null && unitError == null
    return AddAccountValidation(
        nameError = nameError,
        canSave = canSave,
        pointsUnitError = unitError,
        initialPointsError = pointsError,
    )
}

/**
 * The look of 儲存 in the account form: on when the form is valid and no name message is shown ([nameError] is the
 * message of a duplicate name found at save time), normal colours but no tap while the save runs.
 */
fun accountSaveButtonLook(validation: AddAccountValidation, nameError: String?, saving: Boolean): SaveButtonLook =
    saveButtonLook(validation.canSave && nameError == null, saving)

internal sealed class ParsedBalance {
    data class Value(val amount: Long) : ParsedBalance()
    data class Error(val error: AddAccountError) : ParsedBalance()
}

/** The amount of the initial balance in the smallest unit of [currency], from -999,999,999 to 999,999,999 whole units. */
internal fun parseBalance(text: String, currency: Currency = Currency.TWD): ParsedBalance {
    val max = AmountLimits.maxInput(currency)
    return when (val parsed = parseAmount(text, currency, -max, max)) {
        AmountParse.Blank -> ParsedBalance.Error(AddAccountError.BalanceRequired)
        is AmountParse.Value -> ParsedBalance.Value(parsed.minor)
        is AmountParse.Invalid -> ParsedBalance.Error(
            when (parsed.problem) {
                AmountProblem.NotInteger -> AddAccountError.BalanceNotInteger
                AmountProblem.TooManyDecimals -> AddAccountError.BalanceTooManyDecimals
                AmountProblem.OutOfRange ->
                    if (currency.isInteger) AddAccountError.BalanceOutOfRange else AddAccountError.BalanceOutOfRangeDecimal
            },
        )
    }
}

internal sealed class ParsedMinimumBalance {
    /** [amount] is null when the field is blank: no minimum balance. */
    data class Value(val amount: Long?) : ParsedMinimumBalance()
    data class Error(val error: AddAccountError) : ParsedMinimumBalance()
}

/** Blank is valid (no minimum balance). Otherwise from 0 to 999,999,999 whole units of [currency], in its smallest unit; commas are ignored. */
internal fun parseMinimumBalance(text: String, currency: Currency = Currency.TWD): ParsedMinimumBalance =
    when (val parsed = parseAmount(text, currency, 0, AmountLimits.maxInput(currency))) {
        AmountParse.Blank -> ParsedMinimumBalance.Value(null)
        is AmountParse.Value -> ParsedMinimumBalance.Value(parsed.minor)
        is AmountParse.Invalid -> ParsedMinimumBalance.Error(
            when (parsed.problem) {
                AmountProblem.NotInteger -> AddAccountError.MinimumBalanceNotInteger
                AmountProblem.TooManyDecimals -> AddAccountError.MinimumBalanceTooManyDecimals
                AmountProblem.OutOfRange ->
                    if (currency.isInteger) {
                        AddAccountError.MinimumBalanceOutOfRange
                    } else {
                        AddAccountError.MinimumBalanceOutOfRangeDecimal
                    }
            },
        )
    }

internal sealed class ParsedInitialPoints {
    data class Value(val points: Long) : ParsedInitialPoints()
    data object Blank : ParsedInitialPoints()
    data class Error(val error: AddAccountError) : ParsedInitialPoints()
}

/** The text of a points field read as whole points: the one parser of the initial points and of a points record. */
internal sealed class ParsedWholePoints {
    data class Value(val points: Long) : ParsedWholePoints()
    data object Blank : ParsedWholePoints()
    data object OutOfRange : ParsedWholePoints()
    data object NotInteger : ParsedWholePoints()
}

/** From [min] to 999,999,999 whole points; commas are ignored; a decimal part or other text is not an integer. */
internal fun parseWholePoints(text: String, min: Long): ParsedWholePoints =
    when (val parsed = parseAmount(text, Currency.TWD, min, Amounts.MAX_INPUT)) {
        AmountParse.Blank -> ParsedWholePoints.Blank
        is AmountParse.Value -> ParsedWholePoints.Value(parsed.minor)
        is AmountParse.Invalid ->
            if (parsed.problem == AmountProblem.OutOfRange) ParsedWholePoints.OutOfRange else ParsedWholePoints.NotInteger
    }

/** From 0 to 999,999,999 whole points. */
internal fun parseInitialPoints(text: String): ParsedInitialPoints =
    when (val parsed = parseWholePoints(text, 0)) {
        ParsedWholePoints.Blank -> ParsedInitialPoints.Blank
        is ParsedWholePoints.Value -> ParsedInitialPoints.Value(parsed.points)
        ParsedWholePoints.OutOfRange -> ParsedInitialPoints.Error(AddAccountError.InitialPointsOutOfRange)
        ParsedWholePoints.NotInteger -> ParsedInitialPoints.Error(AddAccountError.InitialPointsNotInteger)
    }

private fun initialRateError(text: String): AddAccountError? = try {
    ExchangeRate.parse(text)
    null
} catch (e: DomainException) {
    when (e.error) {
        DomainError.InitialRateTooManyDecimals -> AddAccountError.InitialRateTooManyDecimals
        DomainError.ExchangeRateTooLarge -> AddAccountError.InitialRateTooLarge
        else -> AddAccountError.InitialRateNotPositive
    }
}

private fun rateError(text: String): AddAccountError? = try {
    InterestRate.parse(text)
    null
} catch (e: DomainException) {
    if (e.error == DomainError.RateTooManyDecimals) AddAccountError.RateTooManyDecimals else AddAccountError.RateOutOfRange
}
