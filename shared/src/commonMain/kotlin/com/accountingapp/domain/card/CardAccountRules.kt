package com.accountingapp.domain.card

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency

/** Which account a card can use (信用卡.md, 綁定帳戶與回饋帳戶). Every role needs an active account. */
object CardAccountRules {
    /** The bound account: an active current account in TWD. */
    fun canBind(account: Account): Boolean =
        !account.archived && account.type == AccountType.CURRENT && account.currency == Currency.TWD

    /** A cash reward: an active TWD account that is not a points account. */
    fun canReceiveCashReward(account: Account): Boolean =
        !account.archived && !account.isPoints && account.currency == Currency.TWD

    /** A points reward: an active points account. */
    fun canReceivePointsReward(account: Account): Boolean = !account.archived && account.isPoints

    fun canReceiveReward(account: Account): Boolean = canReceiveCashReward(account) || canReceivePointsReward(account)

    /** The kind of the account without the state: used to tell a wrong account from an archived one. */
    internal fun isBindableKind(account: Account): Boolean =
        account.type == AccountType.CURRENT && account.currency == Currency.TWD

    internal fun isRewardKind(account: Account): Boolean = account.isPoints || account.currency == Currency.TWD
}
