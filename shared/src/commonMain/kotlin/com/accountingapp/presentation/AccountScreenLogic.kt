package com.accountingapp.presentation

import com.accountingapp.domain.money.Currency

/** The hint under the interest rate field of a fixed deposit (frame 117:2). A validation message replaces it. */
const val INTEREST_RATE_HINT = "單位 %，至多兩位小數"

/** The hint under the initial rate field of a foreign currency (frame 71:2); null for TWD, which has no such field. */
fun initialRateHint(currency: Currency): String? =
    if (currency.isForeign) "單位 TWD：1 ${currency.name} = 輸入值 TWD，至多六位小數" else null

/** The text lines of an account card under its name, in the order of the frames: balance, TWD value (foreign only), summary. */
val AccountRow.bodyLines: List<String> get() = listOfNotNull(balanceText, twdValueText, summaryText)

/** What cancel, the back arrow and the system back key of the account form do. */
enum class AccountFormExit { Leave, ShowDiscardDialog, Ignored }

/**
 * The result of cancel, the back arrow or the system back key. A running save takes none of them. A form that is still
 * loading, or that has no change since it was opened, leaves; a changed form asks first. [initial] is the form as it was
 * opened (the defaults when adding, the stored values when editing).
 */
fun accountFormExit(form: AddAccountForm?, initial: AddAccountForm?, saving: Boolean): AccountFormExit = when {
    saving -> AccountFormExit.Ignored
    form == null || initial == null || !form.hasChangesFrom(initial) -> AccountFormExit.Leave
    else -> AccountFormExit.ShowDiscardDialog
}
