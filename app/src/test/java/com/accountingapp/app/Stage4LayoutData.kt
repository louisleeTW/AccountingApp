package com.accountingapp.app

import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType

// The data of the layout tests of the stage-4 screens that the tests of stage 4 itself do not draw with the longest values: cards, payments,
// points accounts, card records, transfers with a fee, and reconciled months.

/** The longest texts that the stage-4 objects accept: 20 characters for a card or a points account, 5 for a points unit. */
object LongestStage4 {
    private fun exactly(length: Int, phrase: String): String = buildString { while (this.length < length) append(phrase) }.take(length)

    val CARD_A = exactly(20, "國泰世華銀行現金回饋御璽卡海外消費加碼專用")
    val CARD_B = exactly(20, "台北富邦銀行數位生活悠遊聯名卡網購回饋附卡")
    val CARD_ARCHIVED = exactly(20, "已停用的玉山銀行世界卡國內一般消費回饋正卡")
    val POINTS = exactly(20, "全國加油站與便利商店聯名會員紅利點數專用")
    val POINTS_ARCHIVED = exactly(20, "已停用的航空公司哩程酬賓計畫會員累積哩程")
    const val POINTS_UNIT = "紅利點數點"
    const val MAX_POINTS = 999_999_999L

    /** The rate of the largest foreign card expense: USD 9,999,999.99 at this rate is a credited amount of nine digits (NT$ 999,899,999). */
    val CARD_RATE: ExchangeRate = ExchangeRate.parse("99.99")

    val CARD_NAMES = setOf(CARD_A, CARD_B, CARD_ARCHIVED)
    val POINTS_NAMES = setOf(POINTS, POINTS_ARCHIVED)
}

/** The ids of the data that [seedStage4Typical] wrote. */
class Stage4Seeded(val base: Seeded, val billedCard: String, val plainCard: String, val points: String, val paymentId: String)

/**
 * The data of [seedTypical] with the objects of stage 4, at the lengths of the design frames: the card 玉山卡 with a closing day and a cash
 * reward, the card 富邦卡 with no closing day and a points reward, the points account 商店會員點數, and in the month of [today] a card
 * expense, a foreign card expense, a card refund, a payment and a transfer with a fee.
 */
fun seedStage4Typical(s: AccountingServices, today: CalendarDate): Stage4Seeded {
    val base = seedTypical(s, today)
    val first = CalendarDate(today.year, today.month, 1)
    val points = s.accounts.create("商店會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234).id
    s.points.add(points, PointsRecordType.INCREASE, 500, first, "活動贈點")
    val billed = s.cards.create(
        CardDraft("玉山卡", base.salary, closingDay = 5, dueDay = 20, rewardRate = RewardRate.parse("1.5"), rewardAccountId = base.salary, initialUnpaid = 12_800),
    ).id
    val plain = s.cards.create(CardDraft("富邦卡", base.salary, rewardRate = RewardRate.parse("1"), rewardAccountId = points)).id
    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 1_500, base.salary, categoryId = base.food, note = "刷卡午餐", storeId = base.cafe, cardId = billed))
    s.transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, first, 2_000, base.salary, categoryId = base.food, note = "海外訂閱", cardId = plain,
            consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 630,
        ),
    )
    s.transactions.add(TransactionDraft(TransactionType.INCOME, first, 300, base.salary, categoryId = base.salaryIncome, note = "退貨", cardId = billed))
    val payment = s.cardPayments.add(billed, CardPaymentDraft(2_000, first, base.salary, "上期帳單")).id
    s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, 1_000, base.salary, toAccountId = base.cash, note = "跨行提款", fee = 15))
    return Stage4Seeded(base, billed, plain, points, payment)
}

/** The ids of the data that [seedStage4Longest] wrote. */
class Stage4LongestSeeded(val base: LongestSeeded, val cardA: String, val cardB: String, val points: String, val paymentId: String)

/**
 * The data of [seedLongest] with the objects of stage 4 at the longest names and the largest amounts: two cards of the account
 * [Longest.ACCOUNT_A] (one with a closing day and the largest unpaid amount, one that is overpaid by the largest payment), an archived
 * card, a points account with the largest balance and an archived one, and in the month of [today] a card expense, a foreign card expense
 * and a card refund of the largest amount, the largest payment, and a transfer with the largest fee.
 */
fun seedStage4Longest(s: AccountingServices, today: CalendarDate): Stage4LongestSeeded {
    val base = seedLongest(s, today)
    val first = CalendarDate(today.year, today.month, 1)
    val income = s.categories.list(CategoryType.INCOME).first { it.name == Longest.INCOME }.id
    val points = s.accounts.create(LongestStage4.POINTS, AccountType.POINTS, 0, pointsUnit = LongestStage4.POINTS_UNIT, initialPoints = LongestStage4.MAX_POINTS).id
    s.points.add(points, PointsRecordType.DECREASE, 1, first, Longest.NOTE)
    s.accounts.archive(s.accounts.create(LongestStage4.POINTS_ARCHIVED, AccountType.POINTS, 0, pointsUnit = LongestStage4.POINTS_UNIT, initialPoints = LongestStage4.MAX_POINTS).id)
    val cardA = s.cards.create(
        CardDraft(
            LongestStage4.CARD_A, base.a, closingDay = 31, dueDay = 31, rewardRate = RewardRate.parse("12.34"), rewardAccountId = base.a,
            initialUnpaid = Longest.MAX_TWD,
        ),
    ).id
    val cardB = s.cards.create(CardDraft(LongestStage4.CARD_B, base.a, rewardRate = RewardRate.parse("100"), rewardAccountId = points)).id
    s.cards.archive(s.cards.create(CardDraft(LongestStage4.CARD_ARCHIVED, base.a, closingDay = 1, dueDay = 2, initialUnpaid = Longest.MAX_TWD)).id)
    s.transactions.add(
        TransactionDraft(TransactionType.EXPENSE, first, Longest.MAX_TWD, base.a, categoryId = base.expense, note = Longest.NOTE, storeId = base.store, cardId = cardA),
    )
    s.transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, first, Longest.LARGE_USD_CENTS, base.a, categoryId = base.expense, note = Longest.NOTE, storeId = base.store, cardId = cardA,
            consumptionCurrency = Currency.USD, rate = LongestStage4.CARD_RATE,
            twdAmount = TwdConversion.toTwd(Longest.LARGE_USD_CENTS, Currency.USD, LongestStage4.CARD_RATE),
        ),
    )
    s.transactions.add(TransactionDraft(TransactionType.INCOME, first, Longest.MAX_TWD, base.a, categoryId = income, note = Longest.NOTE, cardId = cardA))
    // The card B has no record and no initial unpaid amount: the largest payment makes it overpaid by the largest amount.
    val payment = s.cardPayments.add(cardB, CardPaymentDraft(Longest.MAX_TWD, first, base.a, Longest.NOTE)).id
    s.cardPayments.add(cardA, CardPaymentDraft(Longest.MAX_TWD, first, base.a, Longest.NOTE))
    s.transactions.add(
        TransactionDraft(TransactionType.TRANSFER, first, Longest.MAX_TWD, base.a, toAccountId = base.b, note = Longest.NOTE, fee = Longest.MAX_TWD),
    )
    return Stage4LongestSeeded(base, cardA, cardB, points, payment)
}

/** Makes the month of [today] reconciled for each of [targets]: the actual amount is the book amount. */
fun reconcileThisMonth(s: AccountingServices, today: CalendarDate, vararg targets: ReconciliationTarget) {
    for (target in targets) s.reconciliation.saveActual(target, today.yearMonth, s.reconciliation.rowOf(target, today.yearMonth).bookAmount, today)
}
