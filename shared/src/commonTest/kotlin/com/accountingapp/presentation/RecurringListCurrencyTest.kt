package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

/** The amount column of the rule list: TWD with `NT$`, a foreign amount with its code, and `轉出金額 → 轉入金額` for a TWD-foreign transfer. */
class RecurringListCurrencyTest {
    private val f = RuleFormFixture()

    private fun draft(
        type: TransactionType,
        amount: Long,
        account: Account,
        to: Account? = null,
        rate: String? = null,
        amountIn: Long? = null,
    ) = RecurringRuleDraft(
        type = type, amount = amount, accountId = account.id, toAccountId = to?.id,
        categoryId = (if (type == TransactionType.EXPENSE) f.fx.food.id else if (type == TransactionType.INCOME) f.fx.salary.id else null),
        period = RecurringPeriod.MONTHLY, startDate = f.start, rate = rate?.let(f::rate), amountIn = amountIn,
    )

    private fun rows(vararg drafts: RecurringRuleDraft): List<RecurringRowItem> {
        drafts.forEach { f.fx.recurring.create(it, f.fx.today) }
        val model = RecurringListModel(f.fx.recurring, f.fx.accounts, f.fx.categories, today = { f.fx.today })
        model.open()
        // The newest rule is the first row; the drafts were created in order, so reverse to read them in order.
        return model.load().rows.reversed()
    }

    @Test
    fun aTwdRuleShowsNtDollarAndThousandsSeparators() {
        val row = rows(draft(TransactionType.EXPENSE, 12_000, f.fx.bank)).single()

        assertEquals("NT$ 12,000", row.amountText)
    }

    @Test
    fun aUsdRuleShowsItsCodeAndTwoDecimals() {
        val row = rows(draft(TransactionType.EXPENSE, 123_456, f.usd, rate = "31.5")).single()

        assertEquals("USD 1,234.56", row.amountText)
    }

    @Test
    fun aJpyRuleShowsItsCodeAndNoDecimals() {
        val row = rows(draft(TransactionType.EXPENSE, 12_000, f.jpy, rate = "0.215")).single()

        assertEquals("JPY 12,000", row.amountText)
    }

    @Test
    fun aTransferFromTwdToUsdShowsTheAmountOutAndTheAmountIn() {
        val row = rows(draft(TransactionType.TRANSFER, 3_200, f.fx.bank, f.usd, rate = "32", amountIn = 10_000)).single()

        assertEquals("NT$ 3,200 → USD 100.00", row.amountText)
    }

    @Test
    fun aTransferFromUsdToTwdAndFromJpyToTwdShowTheForeignAmountFirst() {
        val rows = rows(
            draft(TransactionType.TRANSFER, 10_000, f.usd, f.fx.bank, rate = "32", amountIn = 3_200),
            draft(TransactionType.TRANSFER, 10_000, f.jpy, f.fx.bank, rate = "0.215", amountIn = 2_150),
        )

        assertEquals(listOf("USD 100.00 → NT$ 3,200", "JPY 10,000 → NT$ 2,150"), rows.map { it.amountText })
    }

    @Test
    fun aTransferInOneCurrencyShowsOneAmount() {
        val rows = rows(
            draft(TransactionType.TRANSFER, 500, f.fx.bank, f.fx.cash),
            draft(TransactionType.TRANSFER, 2_550, f.usd, f.usdSavings),
        )

        assertEquals(listOf("NT$ 500", "USD 25.50"), rows.map { it.amountText })
    }

    @Test
    fun anIncomeRuleShowsTheAmountOfItsAccountCurrency() {
        val row = rows(draft(TransactionType.INCOME, 500_000, f.usd, rate = "31")).single()

        assertEquals("USD 5,000.00", row.amountText)
    }

    @Test
    fun theTooltipIsTheFullAmountAndTheLargestAmountsAreInFull() {
        val rows = rows(
            draft(TransactionType.EXPENSE, 99_999_999_999, f.usd, rate = "1"),
            draft(TransactionType.EXPENSE, 999_999_999, f.fx.bank),
        )

        assertEquals(listOf("USD 999,999,999.99", "NT$ 999,999,999"), rows.map { it.amountText })
        assertEquals(rows.map { it.amountText }, rows.map { it.amountTooltip })
    }

    @Test
    fun aRuleOfStage2ShowsItsTwdAmountWithNtDollar() {
        f.fx.ruleRepo.save(
            RecurringRule(
                id = "rule-old", type = TransactionType.INCOME, amount = 45_000, accountId = f.fx.bank.id,
                categoryId = f.fx.salary.id, period = RecurringPeriod.MONTHLY, startDate = f.start, createdOrder = 1,
                anchorDate = f.start,
            ),
        )
        val model = RecurringListModel(f.fx.recurring, f.fx.accounts, f.fx.categories, today = { f.fx.today })
        model.open()

        assertEquals("NT$ 45,000", model.load().rows.single().amountText)
    }
}
