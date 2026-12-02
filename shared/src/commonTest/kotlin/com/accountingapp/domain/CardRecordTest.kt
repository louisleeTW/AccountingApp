package com.accountingapp.domain

import com.accountingapp.domain.card.CardRecordWorld
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The records that use a card (收支紀錄.md 紀錄類型, 付款方式與信用卡, 幣別與金額, 匯率與新台幣價值, 刷卡紀錄的消費幣別,
 * 存款下限確認, 計算範例; 信用卡.md 信用卡的性質, 未繳金額) through the record service, the balance service and the
 * unpaid amount.
 */
class CardRecordTest {
    private val world = CardRecordWorld()
    private val bank = world.current("活存", 10_000, minimum = 1_000)
    private val cardA = world.card(bank, "卡A")

    private fun balanceOfBank() = world.balances.balanceOf(bank.id)

    // ---- 計算範例 (the first four rows of the table of 信用卡 A) ----

    @Test
    fun aCardExpenseOf1000OnTheCurrentAccountOf10000LeavesTheBalanceAndGivesTheCardAnUnpaidAmountOf1000() {
        val record = world.transactions.add(world.cardExpense(cardA, bank, 1_000))

        assertEquals(10_000, balanceOfBank())
        assertEquals(1_000, world.unpaidOf(cardA))
        assertEquals(cardA.id, record.cardId)
    }

    @Test
    fun aCardIncomeOf300IsARefundThatLowersTheUnpaidAmountToTheSecondRowAndLeavesTheBalance() {
        world.transactions.add(world.cardExpense(cardA, bank, 1_000))

        world.transactions.add(world.cardRefund(cardA, bank, 300))

        assertEquals(10_000, balanceOfBank())
        assertEquals(700, world.unpaidOf(cardA))
    }

    @Test
    fun aUsdCardExpenseOf2000CentsAt32_15KeepsTheCreditedAmount643AndTheUnpaidAmountOfTheThirdRowIs1343() {
        world.transactions.add(world.cardExpense(cardA, bank, 1_000))
        world.transactions.add(world.cardRefund(cardA, bank, 300))

        val record = world.transactions.add(
            world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 643),
        )

        assertEquals(643L, record.creditedTwd)
        assertEquals(643L, record.twdAmount)
        assertEquals(2_000L, record.amount)
        assertEquals(Currency.USD, record.consumptionCurrency)
        assertEquals(ExchangeRate.parse("32.15"), record.rate)
        assertEquals(10_000, balanceOfBank())
        assertEquals(1_343, world.unpaidOf(cardA))
    }

    @Test
    fun changingTheCreditedAmountTo650GivesTheRate32_5AndTheUnpaidAmountOfTheFourthRowIs1350() {
        world.transactions.add(world.cardExpense(cardA, bank, 1_000))
        world.transactions.add(world.cardRefund(cardA, bank, 300))
        val usd = world.transactions.add(world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 643))

        val edited = world.transactions.edit(usd.id, world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.5", twdAmount = 650))

        assertEquals(650L, edited.creditedTwd)
        assertEquals(ExchangeRate.parse("32.5"), world.transactions.get(usd.id)!!.rate)
        assertEquals(1_350, world.unpaidOf(cardA))
        assertEquals(10_000, balanceOfBank())
    }

    @Test
    fun aRecordWithoutACardIsInTheCurrencyOfItsAccountAndACardRecordIsInItsConsumptionCurrency() {
        val plain = Transaction(
            id = "t", type = TransactionType.EXPENSE, date = CalendarDate(2026, 11, 10), amount = 100, accountId = "a", createdOrder = 1,
        )

        assertEquals(Currency.USD, plain.recordCurrency(Currency.USD))
        assertEquals(Currency.TWD, plain.recordCurrency(Currency.TWD))
        assertEquals(Currency.TWD, plain.copy(cardId = "c").recordCurrency(Currency.USD))
        assertEquals(Currency.JPY, plain.copy(cardId = "c", consumptionCurrency = Currency.JPY).recordCurrency(Currency.TWD))
    }

    // ---- 從過去品項帶入: a card record is listed for its consumption currency, not for the currency of its account ----

    private fun withItems(draft: TransactionDraft, storeId: String, vararg items: Pair<String, Long>) =
        draft.copy(storeId = storeId, lineItems = items.map { (name, price) -> LineItem(name, price, 1, 0) })

    @Test
    fun aUsdCardRecordOnATwdAccountIsInThePastItemsOfUsdAndNeverInThoseOfTwd() {
        val shop = Store("store-1", "全聯")
        world.storeRepository.save(shop)
        val usdAccount = world.usd()
        world.transactions.add(
            withItems(
                world.cardExpense(cardA, bank, 2_000, CalendarDate(2026, 11, 20), Currency.USD, "32.15", 643),
                shop.id, "牛奶" to 2_000,
            ),
        )
        world.transactions.add(withItems(world.cardExpense(cardA, bank, 85, CalendarDate(2026, 11, 18)), shop.id, "雞蛋" to 85))
        world.transactions.add(withItems(world.accountExpense(bank, 60, CalendarDate(2026, 11, 16)), shop.id, "麵包" to 60))
        world.transactions.add(
            withItems(
                world.accountExpense(usdAccount, 300, CalendarDate(2026, 11, 14)).copy(rate = ExchangeRate.parse("31.5")),
                shop.id, "起司" to 300,
            ),
        )

        val twd = world.transactions.pastItems(shop.id, Currency.TWD)
        val usd = world.transactions.pastItems(shop.id, Currency.USD)

        assertEquals(listOf("雞蛋", "麵包"), twd.map { it.name })
        assertEquals(listOf(85L, 60L), twd.map { it.unitPrice })
        assertEquals(listOf("牛奶", "起司"), usd.map { it.name })
        assertEquals(listOf(2_000L, 300L), usd.map { it.unitPrice })
        assertTrue(world.transactions.pastItems(shop.id, Currency.JPY).isEmpty())
    }

    // ---- 紀錄類型 and 付款方式與信用卡 ----

    @Test
    fun aRecordWithoutACardIsAnAccountDebitRecordInTwdThatChangesTheBalanceAndNoUnpaidAmount() {
        val record = world.transactions.add(world.accountExpense(bank, 500))

        assertNull(record.cardId)
        assertEquals(Currency.TWD, record.consumptionCurrency)
        assertNull(record.twdAmount)
        assertNull(record.creditedTwd)
        assertEquals(9_500, balanceOfBank())
        assertEquals(0, world.unpaidOf(cardA))
    }

    @Test
    fun aCardExpenseAndACardRefundChangeTheBalanceOfNoAccount() {
        val second = world.current("活存乙", 2_000)
        val other = world.card(second, "卡C")

        world.transactions.add(world.cardExpense(cardA, bank, 2_500))
        world.transactions.add(world.cardRefund(cardA, bank, 100))
        world.transactions.add(world.cardExpense(other, second, 300))

        assertEquals(10_000, balanceOfBank())
        assertEquals(2_000, world.balances.balanceOf(second.id))
        assertEquals(12_000, world.balances.totalAssets())
    }

    @Test
    fun theCreditedAmountOfACardRecordIsTheValueThatTheBalanceServiceGivesForTheReports() {
        val twd = world.transactions.add(world.cardExpense(cardA, bank, 700))
        val usd = world.transactions.add(world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 643))
        val account = world.transactions.add(world.accountExpense(bank, 40))

        assertEquals(700L, world.balances.twdValueOf(twd))
        assertEquals(643L, world.balances.twdValueOf(usd))
        assertEquals(40L, world.balances.twdValueOf(account))
    }

    @Test
    fun aCardRecordOnAForeignAccountKeepsTheLatestRateOfThatAccountBecauseItsRateBelongsToTheConsumptionCurrency() {
        val usdAccount = world.usd("美元", 50_000)
        val card = world.card(bank, "卡U")

        world.transactions.add(world.cardExpense(card, usdAccount, 1_000, currency = Currency.JPY, rate = "0.21", twdAmount = 210))

        assertEquals(ExchangeRate.parse("31.5"), world.balances.latestRateOf(usdAccount.id))
        assertEquals(50_000, world.balances.balanceOf(usdAccount.id))
    }

    @Test
    fun aTransferCannotHaveACard() {
        val cash = world.cash()

        val error = errorOf {
            world.transactions.add(
                TransactionDraft(TransactionType.TRANSFER, world.day, 100, bank.id, toAccountId = cash.id, cardId = cardA.id),
            )
        }

        assertEquals(DomainError.CardNotAllowed, error)
    }

    @Test
    fun aCardThatDoesNotExistIsRefused() {
        val error = errorOf { world.transactions.add(world.cardExpense(cardA, bank, 100).copy(cardId = "card-99")) }

        assertEquals(DomainError.CardNotFound, error)
    }

    @Test
    fun aRecordWithoutACardCannotHaveAConsumptionCurrencyOrACreditedAmount() {
        val withCurrency = world.accountExpense(bank, 100).copy(consumptionCurrency = Currency.USD)
        val withCredited = world.accountExpense(bank, 100).copy(twdAmount = 100)

        assertEquals(DomainError.ConsumptionCurrencyNotAllowed, errorOf { world.transactions.add(withCurrency) })
        assertEquals(DomainError.CreditedAmountNotAllowed, errorOf { world.transactions.add(withCredited) })
    }

    // ---- a card that is archived ----

    @Test
    fun aNewCardRecordWithACardThatIsArchivedIsRefusedAndNothingIsSaved() {
        world.archiveCard(cardA)

        val error = errorOf { world.transactions.add(world.cardExpense(cardA, bank, 100)) }

        assertEquals(DomainError.RecordCardArchived, error)
        assertTrue(world.transactionRepository.getAll().isEmpty())
    }

    @Test
    fun aRecordThatKeepsItsCardAfterTheCardWasArchivedCanBeEditedAndTheCardStillCountsItsUnpaidAmount() {
        val record = world.transactions.add(world.cardExpense(cardA, bank, 1_000))
        world.archiveCard(cardA)

        world.transactions.edit(record.id, world.cardExpense(cardA, bank, 1_200))

        assertEquals(1_200, world.unpaidOf(cardA))
        assertEquals(cardA.id, world.transactions.get(record.id)!!.cardId)
    }

    @Test
    fun aSaveWithAnotherCardThatIsArchivedIsRefusedAndTheOriginalCardCanNotBeChosenAgainOnceItWasLeft() {
        val cardB = world.card(bank, "卡B")
        val cardC = world.card(bank, "卡C")
        val record = world.transactions.add(world.cardExpense(cardA, bank, 1_000))
        world.archiveCard(cardA)
        world.archiveCard(cardB)

        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.edit(record.id, world.cardExpense(cardB, bank, 1_000)) })
        world.transactions.edit(record.id, world.cardExpense(cardC, bank, 1_000))
        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.edit(record.id, world.cardExpense(cardA, bank, 1_000)) })

        assertEquals(cardC.id, world.transactions.get(record.id)!!.cardId)
        assertEquals(0, world.unpaidOf(cardA))
        assertEquals(1_000, world.unpaidOf(cardC))
    }

    @Test
    fun theCheckOfADraftAcceptsTheArchivedCardOfTheRecordThatIsEditedOnlyWhenTheCallerNamesIt() {
        world.archiveCard(cardA)
        val draft = world.cardExpense(cardA, bank, 100)

        world.transactions.check(draft, keepCardId = cardA.id)

        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.check(draft) })
        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.check(draft, keepCardId = "card-99") })
    }

    // ---- the payment method can change on an edit ----

    @Test
    fun anEditCanChangeTheRecordFromAccountDebitToACardAndBack() {
        val record = world.transactions.add(world.accountExpense(bank, 500))
        assertEquals(9_500, balanceOfBank())
        assertEquals(0, world.unpaidOf(cardA))

        world.transactions.edit(record.id, world.cardExpense(cardA, bank, 500))
        assertEquals(10_000, balanceOfBank())
        assertEquals(500, world.unpaidOf(cardA))

        val back = world.transactions.edit(record.id, world.accountExpense(bank, 500))
        assertNull(back.cardId)
        assertEquals(9_500, balanceOfBank())
        assertEquals(0, world.unpaidOf(cardA))
    }

    @Test
    fun anEditFromOneCardToAnotherMovesTheUnpaidAmount() {
        val cardB = world.card(bank, "卡B")
        val record = world.transactions.add(world.cardExpense(cardA, bank, 800))

        world.transactions.edit(record.id, world.cardExpense(cardB, bank, 800))

        assertEquals(0, world.unpaidOf(cardA))
        assertEquals(800, world.unpaidOf(cardB))
    }

    @Test
    fun anEditFromAForeignCardRecordToAnAccountDebitRecordDropsTheCurrencyTheRateAndTheCreditedAmount() {
        val record = world.transactions.add(world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 643))

        val edited = world.transactions.edit(record.id, world.accountExpense(bank, 643))

        assertNull(edited.cardId)
        assertEquals(Currency.TWD, edited.consumptionCurrency)
        assertNull(edited.rate)
        assertNull(edited.twdAmount)
        assertEquals(0, world.unpaidOf(cardA))
        assertEquals(9_357, balanceOfBank())
    }

    // ---- 刷卡紀錄的消費幣別 ----

    @Test
    fun theConsumptionCurrenciesAreTwdAndTheTenForeignCurrenciesOfTheSpecification() {
        assertEquals(
            listOf("USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            Currency.entries.filter { it.isForeign }.map { it.name },
        )
    }

    @Test
    fun aCardRecordInTwdIsTheDefaultAndHasNoRateAndNoCreditedAmountAndItsCreditedAmountIsTheAmount() {
        val record = world.transactions.add(world.cardExpense(cardA, bank, 1_000))

        assertEquals(Currency.TWD, record.consumptionCurrency)
        assertNull(record.rate)
        assertNull(record.twdAmount)
        assertEquals(1_000L, record.creditedTwd)
        assertEquals(Currency.TWD, record.recordCurrency(Currency.TWD))
    }

    @Test
    fun aCardRecordInTwdTakesNoRateAndNoCreditedAmount() {
        val withRate = world.cardExpense(cardA, bank, 1_000, rate = "1.5")
        val withCredited = world.cardExpense(cardA, bank, 1_000, twdAmount = 1_000)

        assertEquals(DomainError.RecordRateNotAllowed, errorOf { world.transactions.add(withRate) })
        assertEquals(DomainError.CreditedAmountNotAllowed, errorOf { world.transactions.add(withCredited) })
    }

    @Test
    fun everyForeignConsumptionCurrencyIsAcceptedAndKeepsTheForeignAmountTheRateAndTheCreditedAmount() {
        for (currency in Currency.entries.filter { it.isForeign }) {
            // 1,000 smallest units at 2.5: 1,000 yen or won, or 10.00 of a currency with cents.
            val expected = if (currency.isInteger) 2_500L else 25L

            val record = world.transactions.add(world.cardExpense(cardA, bank, 1_000, currency = currency, rate = "2.5", twdAmount = expected))

            assertEquals(currency, record.consumptionCurrency, currency.name)
            assertEquals(1_000L, record.amount, currency.name)
            assertEquals(ExchangeRate.parse("2.5"), record.rate, currency.name)
            assertEquals(expected, record.creditedTwd, currency.name)
            assertEquals(currency, record.recordCurrency(Currency.TWD), currency.name)
        }
    }

    @Test
    fun aForeignCardRecordNeedsARateAndACreditedAmountAndTheRateIsCheckedFirst() {
        val noRate = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, twdAmount = 643)
        val noCredited = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15")
        val neither = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD)

        assertEquals(DomainError.RecordRateRequired, errorOf { world.transactions.add(noRate) })
        assertEquals(DomainError.CreditedAmountRequired, errorOf { world.transactions.add(noCredited) })
        assertEquals(DomainError.RecordRateRequired, errorOf { world.transactions.add(neither) })
    }

    @Test
    fun aRateOf10000IsRefusedAndTheRate9999_999999IsAcceptedAlsoWhenTheCreditedAmountWouldMatchBoth() {
        // 0.01 USD at 9,999.999999 is 99.99999999, which rounds to 100; at 10,000 it is 100 too, so only the limit refuses it.
        val tooLarge = world.cardExpense(cardA, bank, 1, currency = Currency.USD, rate = "9999.999999", twdAmount = 100)
            .copy(rate = ExchangeRate.ofMicros(10_000_000_000))

        assertEquals(DomainError.ExchangeRateTooLarge, errorOf { world.transactions.add(tooLarge) })
        assertTrue(world.transactionRepository.getAll().isEmpty())
        val accepted = world.transactions.add(world.cardExpense(cardA, bank, 1, currency = Currency.USD, rate = "9999.999999", twdAmount = 100))
        assertEquals(ExchangeRate.parse("9999.999999"), accepted.rate)
        assertEquals(100L, accepted.creditedTwd)
    }

    @Test
    fun theCreditedAmountOfAHalfIsRoundedUpAndAnyOtherValueThatDoesNotFollowFromTheRateIsRefused() {
        // 10.00 USD at 32.15 is 321.5.
        val roundedUp = world.cardExpense(cardA, bank, 1_000, currency = Currency.USD, rate = "32.15", twdAmount = 322)
        val roundedDown = world.cardExpense(cardA, bank, 1_000, currency = Currency.USD, rate = "32.15", twdAmount = 321)

        assertEquals(DomainError.CreditedAmountMismatch, errorOf { world.transactions.add(roundedDown) })
        assertEquals(322L, world.transactions.add(roundedUp).creditedTwd)
    }

    @Test
    fun aCreditedAmountThatWasEditedMustComeWithTheRateThatItGivesAndAnyOtherPairIsRefused() {
        // 20.00 USD: 650 gives the rate 32.5; the rate 32.15 or 32.5 with another credited amount does not agree.
        val sameRateOtherAmount = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 650)
        val newRateOldAmount = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.5", twdAmount = 643)

        assertEquals(DomainError.CreditedAmountMismatch, errorOf { world.transactions.add(sameRateOtherAmount) })
        assertEquals(DomainError.CreditedAmountMismatch, errorOf { world.transactions.add(newRateOldAmount) })
    }

    @Test
    fun theRateOfARecalculationIsRoundedToSixDecimalsAndEitherRelationIsAccepted() {
        // 3,000,000.00 USD and 500 TWD: the rate is 0.000166666..., which is 0.000167 at six decimals; at 0.000167 the amount converts to 501.
        // 500 to 502 TWD all give the rate 0.000167 when it is recalculated; 499 gives 0.000166 and 503 gives 0.000168.
        val fromTheAmount = world.cardExpense(cardA, bank, 300_000_000, currency = Currency.USD, rate = "0.000167", twdAmount = 500)
        val fromTheRate = world.cardExpense(cardA, bank, 300_000_000, currency = Currency.USD, rate = "0.000167", twdAmount = 501)
        val below = world.cardExpense(cardA, bank, 300_000_000, currency = Currency.USD, rate = "0.000167", twdAmount = 499)
        val above = world.cardExpense(cardA, bank, 300_000_000, currency = Currency.USD, rate = "0.000167", twdAmount = 503)

        assertEquals(500L, world.transactions.add(fromTheAmount).creditedTwd)
        assertEquals(501L, world.transactions.add(fromTheRate).creditedTwd)
        assertEquals(DomainError.CreditedAmountMismatch, errorOf { world.transactions.add(below) })
        assertEquals(DomainError.CreditedAmountMismatch, errorOf { world.transactions.add(above) })
    }

    @Test
    fun theCreditedAmountIsAtLeast1AndAtMost999999999WithoutBeingRefusedByAnotherLimit() {
        val none = world.cardExpense(cardA, bank, 1, currency = Currency.USD, rate = "31.5", twdAmount = 0)
        val one = world.cardExpense(cardA, bank, 10, currency = Currency.USD, rate = "10", twdAmount = 1)
        val atTop = world.cardExpense(cardA, bank, 999_999_999, currency = Currency.JPY, rate = "1", twdAmount = 999_999_999)
        val atTopOfUsd = world.cardExpense(cardA, bank, 100_000_000, currency = Currency.USD, rate = "999.999999", twdAmount = 999_999_999)
        val aboveTop = world.cardExpense(cardA, bank, 100_000_000, currency = Currency.USD, rate = "1000", twdAmount = 1_000_000_000)

        assertEquals(DomainError.CreditedAmountOutOfRange, errorOf { world.transactions.add(none) })
        assertEquals(1L, world.transactions.add(one).creditedTwd)
        assertEquals(999_999_999L, world.transactions.add(atTop).creditedTwd)
        assertEquals(999_999_999L, world.transactions.add(atTopOfUsd).creditedTwd)
        assertEquals(DomainError.CreditedAmountOutOfRange, errorOf { world.transactions.add(aboveTop) })
    }

    @Test
    fun theForeignAmountOfACardRecordIsLimitedByTheConsumptionCurrencyAndNotByTheAccount() {
        // The account is in TWD (at most 999,999,999), the amount is 15,000,000.00 USD.
        val aboveTwdLimit = world.cardExpense(cardA, bank, 1_500_000_000, currency = Currency.USD, rate = "0.1", twdAmount = 1_500_000)
        val atUsdLimit = world.cardExpense(cardA, bank, 99_999_999_999, currency = Currency.USD, rate = "0.000001", twdAmount = 1_000)
        val aboveUsdLimit = world.cardExpense(cardA, bank, 100_000_000_000, currency = Currency.USD, rate = "0.000001", twdAmount = 1_000)
        val aboveYenLimit = world.cardExpense(cardA, bank, 1_000_000_000, currency = Currency.JPY, rate = "1", twdAmount = 1_000_000_000)

        assertEquals(1_500_000L, world.transactions.add(aboveTwdLimit).creditedTwd)
        assertEquals(1_000L, world.transactions.add(atUsdLimit).creditedTwd)
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(aboveUsdLimit) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(aboveYenLimit) })
    }

    @Test
    fun theUnpaidAmountOfACardIsNotCutAt999999999WhenTheRecordsOfTheCardAddUpToMore() {
        world.transactions.add(world.cardExpense(cardA, bank, 1))
        assertEquals(1, world.unpaidOf(cardA))

        world.transactions.add(world.cardExpense(cardA, bank, 999_999_999))
        assertEquals(1_000_000_000, world.unpaidOf(cardA))

        world.transactions.add(world.cardExpense(cardA, bank, 999_999_999, currency = Currency.JPY, rate = "1", twdAmount = 999_999_999))
        assertEquals(1_999_999_999, world.unpaidOf(cardA))
        assertEquals(10_000, balanceOfBank())
    }

    @Test
    fun theAmountOfATwdCardRecordIsAtLeast1AndAtMost999999999() {
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(world.cardExpense(cardA, bank, 0)) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(world.cardExpense(cardA, bank, 1_000_000_000)) })
        assertEquals(1L, world.transactions.add(world.cardExpense(cardA, bank, 1)).creditedTwd)
        assertEquals(999_999_999L, world.transactions.add(world.cardExpense(cardA, bank, 999_999_999)).creditedTwd)
    }

    @Test
    fun theLineItemsAndTheReceiptDiscountOfAForeignCardRecordAreInTheConsumptionCurrencyAndTheCreditedAmountFollowsTheirAmount() {
        // 12.50 x 2 - 1.00 = 24.00 and 8.00; the receipt discount 2.00: USD 30.00; 30.00 x 32.15 = 964.5, which is 965.
        val items = listOf(LineItem("牛奶", 1_250, 2, 100), LineItem("雞蛋", 800, 1, 0))

        val record = world.transactions.add(
            world.cardExpense(cardA, bank, 3_000, currency = Currency.USD, rate = "32.15", twdAmount = 965, lineItems = items, receiptDiscount = 200),
        )

        assertEquals(3_000L, record.amount)
        assertEquals(items, record.lineItems)
        assertEquals(200L, record.receiptDiscount)
        assertEquals(965L, record.creditedTwd)
        assertEquals(965, world.unpaidOf(cardA))
    }

    @Test
    fun aForeignCardRecordWhoseAmountIsNotTheLineItemsAmountIsRefused() {
        val items = listOf(LineItem("牛奶", 1_250, 2, 100), LineItem("雞蛋", 800, 1, 0))

        val error = errorOf {
            world.transactions.add(
                world.cardExpense(cardA, bank, 3_001, currency = Currency.USD, rate = "32.15", twdAmount = 965, lineItems = items, receiptDiscount = 200),
            )
        }

        assertEquals(DomainError.LineItemsAmountMismatch, error)
    }

    // ---- the order of the checks ----

    @Test
    fun theAmountIsCheckedBeforeTheCardThatIsArchived() {
        world.archiveCard(cardA)

        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(world.cardExpense(cardA, bank, 0)) })
    }

    @Test
    fun theNoteIsCheckedBeforeTheCardThatIsArchived() {
        world.archiveCard(cardA)

        assertEquals(DomainError.NoteTooLong, errorOf { world.transactions.add(world.cardExpense(cardA, bank, 100).copy(note = "字".repeat(101))) })
    }

    @Test
    fun theAccountIsCheckedBeforeTheCardThatIsArchived() {
        world.archiveCard(cardA)

        assertEquals(DomainError.AccountRequired, errorOf { world.transactions.add(world.cardExpense(cardA, bank, 100).copy(accountId = null)) })
    }

    @Test
    fun theAmountIsCheckedBeforeTheNote() {
        val both = world.cardExpense(cardA, bank, 0).copy(note = "字".repeat(101))

        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(both) })
    }

    @Test
    fun theNoteIsCheckedBeforeTheAccount() {
        val both = world.cardExpense(cardA, bank, 100).copy(note = "字".repeat(101), accountId = null)

        assertEquals(DomainError.NoteTooLong, errorOf { world.transactions.add(both) })
    }

    @Test
    fun theAmountIsCheckedBeforeTheNoteAndTheAccountWhenAllThreeAreWrong() {
        val all = world.cardExpense(cardA, bank, 0).copy(note = "字".repeat(101), accountId = null)

        assertEquals(DomainError.AmountOutOfRange, errorOf { world.transactions.add(all) })
        assertEquals(0, world.transactionRepository.getAll().size)
    }

    @Test
    fun theCardThatIsArchivedIsCheckedBeforeTheLineItemsTheCategoryAndTheCurrencyOfTheCard() {
        world.archiveCard(cardA)
        val badItem = world.cardExpense(cardA, bank, 100, lineItems = listOf(LineItem(" ", 100, 1, 0)))
        val noCategory = world.cardExpense(cardA, bank, 100).copy(categoryId = null)
        val noRate = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD)

        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.add(badItem) })
        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.add(noCategory) })
        assertEquals(DomainError.RecordCardArchived, errorOf { world.transactions.add(noRate) })
    }

    @Test
    fun theRateIsCheckedAgainstTheLimitBeforeTheCreditedAmountIsRequired() {
        val tooLargeWithoutCredited = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "9999.999999")
            .copy(rate = ExchangeRate.ofMicros(10_000_000_000))

        assertEquals(DomainError.ExchangeRateTooLarge, errorOf { world.transactions.add(tooLargeWithoutCredited) })
    }

    @Test
    fun theRangeOfTheCreditedAmountIsCheckedBeforeItAgreesWithTheRate() {
        // 0 does not agree with 32.15 either, but the range comes first.
        val outOfRange = world.cardExpense(cardA, bank, 2_000, currency = Currency.USD, rate = "32.15", twdAmount = 0)

        assertEquals(DomainError.CreditedAmountOutOfRange, errorOf { world.transactions.add(outOfRange) })
    }

    // ---- 存款下限確認: a card record does not change a balance ----

    private fun unsaved(cardId: String?, amount: Long, type: TransactionType = TransactionType.EXPENSE) = Transaction(
        id = "unsaved", type = type, date = world.day, amount = amount, accountId = bank.id, categoryId = world.food.id,
        createdOrder = 99, cardId = cardId,
    )

    @Test
    fun aCardExpenseOf2500OnTheAccountOf3000WithTheMinimum1000ShowsNoBreach() {
        val low = world.current("活存低", 3_000, minimum = 1_000)
        val card = world.card(low, "卡L")
        val replacement = unsaved(card.id, 2_500).copy(accountId = low.id)

        assertTrue(world.balances.minimumBalanceBreaches(null, replacement).isEmpty())
    }

    @Test
    fun theSameExpenseOf2500PaidFromTheAccountIsABreachAndLeavesTheBalance500() {
        val low = world.current("活存低", 3_000, minimum = 1_000)
        val replacement = unsaved(null, 2_500).copy(accountId = low.id)

        val breaches = world.balances.minimumBalanceBreaches(null, replacement)

        assertEquals(listOf(low.id), breaches.map { it.account.id })
        assertEquals(listOf(500L), breaches.map { it.balanceAfter })
    }

    @Test
    fun anEditOfAnAccountExpenseToACardExpenseRaisesTheBalanceAndShowsNoBreach() {
        val low = world.current("活存低", 1_200, minimum = 1_000)
        val card = world.card(low, "卡L")
        val saved = world.transactions.add(world.accountExpense(low, 500))

        val breaches = world.balances.minimumBalanceBreaches(saved, saved.copy(cardId = card.id))

        assertTrue(breaches.isEmpty())
    }

    @Test
    fun anEditOfACardExpenseToAnAccountExpenseLowersTheBalanceAndShowsTheBreach() {
        val low = world.current("活存低", 1_200, minimum = 1_000)
        val card = world.card(low, "卡L")
        val saved = world.transactions.add(world.cardExpense(card, low, 500))

        val breaches = world.balances.minimumBalanceBreaches(saved, saved.copy(cardId = null))

        assertEquals(listOf(700L), breaches.map { it.balanceAfter })
    }

    // ---- 信用卡的性質 and 未繳金額 ----

    @Test
    fun theUnpaidAmountCountsEveryDateAlsoADateAfterTodayAndAnArchivedCard() {
        world.addCardExpense(cardA, bank, 400, CalendarDate(2099, 1, 1))
        world.addCardExpense(cardA, bank, 100, CalendarDate(2020, 1, 1))
        world.archiveCard(cardA)

        assertEquals(500, world.unpaidOf(cardA))
    }

    @Test
    fun theUnpaidAmountOfACardIsOnlyChangedByTheRecordsOfThatCard() {
        val cardB = world.card(bank, "卡B")

        world.addCardExpense(cardA, bank, 400)
        world.transactions.add(world.accountExpense(bank, 90))

        assertEquals(400, world.unpaidOf(cardA))
        assertEquals(0, world.unpaidOf(cardB))
    }

    @Test
    fun aDeleteOfACardRecordGivesTheUnpaidAmountBackAndTheBalanceStaysTheSame() {
        val record = world.addCardExpense(cardA, bank, 400)

        world.transactions.delete(record.id)

        assertEquals(0, world.unpaidOf(cardA))
        assertEquals(10_000, balanceOfBank())
    }
}
