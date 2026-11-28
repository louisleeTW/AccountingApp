package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

/**
 * The services of the card records and the card payments over in-memory repositories. The clock never moves, so each
 * save must get a later save time from the service alone. [archiveAccount] and [archiveCard] write straight into the
 * repository, so a test can reach a state that the archive rule of the service would refuse.
 */
class CardRecordWorld(
    val accountRepository: AccountRepository = InMemoryAccountRepository(),
    val cardRepository: CardRepository = InMemoryCardRepository(),
    val paymentRepository: CardPaymentRepository = InMemoryCardPaymentRepository(),
) {
    val categoryRepository = InMemoryCategoryRepository()
    val transactionRepository = InMemoryTransactionRepository()
    val pointsRepository = InMemoryPointsRecordRepository()
    val storeRepository = InMemoryStoreRepository()

    val accounts = AccountService(accountRepository, pointsRepository, cardRepository)
    val cards = CardService(cardRepository, accountRepository)
    val categories = CategoryService(categoryRepository)
    val transactions = TransactionService(
        transactionRepository, accountRepository, categoryRepository, clock = { 5_000L }, stores = storeRepository,
        cards = cardRepository, payments = paymentRepository,
    )
    val payments = CardPaymentService(
        paymentRepository, cardRepository, accountRepository, clock = { 5_000L }, records = transactionRepository,
    )
    val balances = BalanceService(accountRepository, transactionRepository, pointsRepository, paymentRepository)
    val unpaid = CardUnpaidService(cardRepository, transactionRepository, paymentRepository)

    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary = categories.add(CategoryType.INCOME, "薪資")
    val day = CalendarDate(2026, 11, 25)

    fun current(name: String = "活存", balance: Long = 10_000, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    fun cash(name: String = "現金", balance: Long = 2_000): Account = accounts.create(name, AccountType.CASH, balance)

    fun fixedDeposit(name: String = "定存"): Account = accounts.create(name, AccountType.FIXED_DEPOSIT, 0)

    fun usd(name: String = "美元", balance: Long = 50_000): Account =
        accounts.create(name, AccountType.CURRENT, balance, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))

    fun points(name: String = "點數"): Account =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun card(bound: Account, name: String = "卡A", closingDay: Int? = null, dueDay: Int? = null, initialUnpaid: Long = 0): Card =
        cards.create(CardDraft(name, bound.id, closingDay = closingDay, dueDay = dueDay, initialUnpaid = initialUnpaid))

    fun archiveCard(card: Card) {
        cardRepository.save(cardRepository.get(card.id)!!.copy(archived = true))
    }

    fun archiveAccount(account: Account) {
        accountRepository.save(accountRepository.get(account.id)!!.copy(archived = true))
    }

    private fun rateOf(text: String?): ExchangeRate? = text?.let(ExchangeRate::parse)

    /** A card expense of [amount] in [currency] (the amount of the consumption currency, in its smallest unit). */
    fun cardExpense(
        card: Card,
        account: Account,
        amount: Long,
        date: CalendarDate = day,
        currency: Currency = Currency.TWD,
        rate: String? = null,
        twdAmount: Long? = null,
        lineItems: List<LineItem> = emptyList(),
        receiptDiscount: Long = 0,
    ) = TransactionDraft(
        TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id, cardId = card.id, consumptionCurrency = currency,
        rate = rateOf(rate), twdAmount = twdAmount, lineItems = lineItems, receiptDiscount = receiptDiscount,
    )

    /** A card refund: an income record of the card. */
    fun cardRefund(
        card: Card,
        account: Account,
        amount: Long,
        date: CalendarDate = day,
        currency: Currency = Currency.TWD,
        rate: String? = null,
        twdAmount: Long? = null,
    ) = TransactionDraft(
        TransactionType.INCOME, date, amount, account.id, categoryId = salary.id, cardId = card.id, consumptionCurrency = currency,
        rate = rateOf(rate), twdAmount = twdAmount,
    )

    fun accountExpense(account: Account, amount: Long, date: CalendarDate = day) =
        TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id)

    fun accountIncome(account: Account, amount: Long, date: CalendarDate = day) =
        TransactionDraft(TransactionType.INCOME, date, amount, account.id, categoryId = salary.id)

    fun addCardExpense(card: Card, account: Account, amount: Long, date: CalendarDate = day): Transaction =
        transactions.add(cardExpense(card, account, amount, date))

    fun addCardRefund(card: Card, account: Account, amount: Long, date: CalendarDate = day): Transaction =
        transactions.add(cardRefund(card, account, amount, date))

    fun unpaidOf(card: Card, today: CalendarDate = day): Long = unpaid.of(card.id, today).unpaid
}
