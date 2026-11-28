package com.accountingapp.app

import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The order of the rows of the rule form (frames 108:2, 110:2, 110:311) and the shape of the title row of a rule card (frames
 * 110:983, 111:2). Both are decisions of pure functions; the Compose code draws what they say.
 */
class RecurringCurrencyLayoutTest {
    private fun rows(
        type: TransactionType = TransactionType.EXPENSE,
        showsRate: Boolean = false,
        showsAmountIn: Boolean = false,
        optionsError: String? = null,
        fetchError: String? = null,
    ): List<RecurringFormRow> = recurringFormRows(
        showsToAccount = type == TransactionType.TRANSFER,
        showsRate = showsRate,
        showsAmountIn = showsAmountIn,
        optionsError = optionsError,
        fetchError = fetchError,
    )

    // ---- the rows of the form ----

    @Test
    fun aTwdExpenseHasNoRateRows() {
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.Category,
                RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            rows(),
        )
    }

    @Test
    fun aForeignExpenseHasTheRateAndTheButtonAfterTheCategory() {
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.Category,
                RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.Period, RecurringFormRow.StartDate,
                RecurringFormRow.Note,
            ),
            rows(showsRate = true),
        )
    }

    @Test
    fun aTransferBetweenTwdAndAForeignAccountHasTheRateAfterTheTargetAndTheAmountInAfterTheButton() {
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount,
                RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.AmountIn, RecurringFormRow.Period,
                RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            rows(type = TransactionType.TRANSFER, showsRate = true, showsAmountIn = true),
        )
    }

    @Test
    fun aTransferInOneCurrencyHasNoRateRowsAndNoCategory() {
        assertEquals(
            listOf(
                RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account, RecurringFormRow.ToAccount,
                RecurringFormRow.Period, RecurringFormRow.StartDate, RecurringFormRow.Note,
            ),
            rows(type = TransactionType.TRANSFER),
        )
    }

    @Test
    fun theTwoErrorBoxesComeFirstAndAFailedReadOfTheOptionsIsAboveAFailedRateFetch() {
        assertEquals(
            listOf(RecurringFormRow.OptionsError, RecurringFormRow.FetchError, RecurringFormRow.Type),
            rows(optionsError = "查詢失敗，請重新操作。", fetchError = "取得匯率失敗").take(3),
        )
        assertEquals(RecurringFormRow.FetchError, rows(showsRate = true, fetchError = "取得匯率失敗").first())
    }

    // ---- the title row of a rule card (284 wide: type 32, chip 54, gap 8) ----

    private fun shape(amount: Int) = ruleTitleShape(available = 284, type = 32, amount = amount, tag = 54, gap = 8)

    @Test
    fun aShortAmountStaysOnOneLineWithTheTypeAndTheChip() {
        assertEquals(RuleTitleShape.OneLine, shape(117)) // USD 1,234.56
        assertEquals(RuleTitleShape.OneLine, shape(96)) // JPY 12,000
    }

    @Test
    fun theTransferAmountOf215MovesTheChipUnderTheTypeAsFrame110_983Draws() {
        assertEquals(RuleTitleShape.TagBelow, shape(215)) // NT$ 3,200 → USD 100.00
    }

    @Test
    fun anAmountThatFillsTheLineBesideTheTypeIsCutWithTheChipOnTheSameLineAsFrame111_2Draws() {
        assertEquals(RuleTitleShape.AmountCut, shape(330)) // NT$ 999,999,999 → USD 31,249,999.97
    }

    @Test
    fun theBoundariesOfTheThreeShapesAreExact() {
        // 32 + 8 + amount + 8 + 54 = 284 at amount 182; 32 + 8 + amount = 284 at amount 244.
        assertEquals(RuleTitleShape.OneLine, shape(182))
        assertEquals(RuleTitleShape.TagBelow, shape(183))
        assertEquals(RuleTitleShape.TagBelow, shape(244))
        assertEquals(RuleTitleShape.AmountCut, shape(245))
    }

    @Test
    fun aCutAmountTakesTheWidthThatTheTypeTheChipAndTheTwoGapsLeave() {
        assertEquals(284 - 32 - 54 - 8 - 8, ruleAmountCutWidth(available = 284, type = 32, tag = 54, gap = 8))
    }

    @Test
    fun aCutWidthIsNeverNegative() {
        assertEquals(0, ruleAmountCutWidth(available = 50, type = 32, tag = 54, gap = 8))
    }
}
