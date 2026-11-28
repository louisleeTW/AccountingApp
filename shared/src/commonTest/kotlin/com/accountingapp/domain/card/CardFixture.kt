package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.assertFailsWith

/**
 * The services over in-memory repositories, and short ways to make the accounts that a card uses. [archiveAccount]
 * writes straight into the repository, so a test can archive an account that the archive rule of a card would refuse.
 */
class CardWorld(
    val cardRepository: CardRepository = InMemoryCardRepository(),
    val accountRepository: AccountRepository = InMemoryAccountRepository(),
) {
    val accounts = AccountService(accountRepository, InMemoryPointsRecordRepository(), cards = cardRepository)
    val cards = CardService(cardRepository, accountRepository)

    fun current(name: String = "活存 A"): Account = accounts.create(name, AccountType.CURRENT, 0)

    fun cash(name: String = "現金"): Account = accounts.create(name, AccountType.CASH, 0)

    fun fixedDeposit(name: String = "定存"): Account = accounts.create(name, AccountType.FIXED_DEPOSIT, 0)

    fun usdCurrent(name: String = "美元活存"): Account =
        accounts.create(name, AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))

    fun points(name: String = "點數 B"): Account =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun archiveAccount(account: Account) {
        accountRepository.save(accountRepository.get(account.id)!!.copy(archived = true))
    }

    fun restoreAccount(account: Account) {
        accountRepository.save(accountRepository.get(account.id)!!.copy(archived = false))
    }

    /** A card with the values of the example of the specification: 玉山 on [bound], closing day 31, 1.5 % to [reward]. */
    fun fullDraft(bound: Account, reward: Account, name: String = "玉山") = CardDraft(
        name = name,
        boundAccountId = bound.id,
        closingDay = 31,
        dueDay = null,
        rewardRate = RewardRate.parse("1.5"),
        rewardAccountId = reward.id,
        initialUnpaid = 2_000,
    )
}

fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error
