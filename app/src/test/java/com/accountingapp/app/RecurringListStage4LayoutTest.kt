package com.accountingapp.app

import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The cards of the page 週期紀錄 with the values of stage 4 as a phone draws them (`RecurringListScreen`): the cycle 每 N 天, a rule of a card
 * (the card name after the account), a rule whose card is archived (the reason line), and a transfer with a fee.
 * `RecurringListLayoutTest` and `RecurringListStatsLayoutTest` check the page with the rules of stage 3 and the totals.
 */
class RecurringListStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("週期紀錄", "返回", "新增週期紀錄", "編輯", "暫停", "恢復", "刪除", "啟用中", "暫停中", "帳戶", "分類", "週期", "起始日", "說明", "手續費", "備註")

    /** A card name of the longest length (20 characters) that no seed uses. */
    private val OLD_CARD = "華南銀行夢時代聯名卡百貨公司消費回饋舊卡".also { check(it.length == 20) }

    private val start = CalendarDate(today.year + 1, 12, 31)

    private fun openList() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
    }

    /** A rule of each stage-4 kind: a card rule of every [days] days, a rule of a card that is archived afterwards, and a transfer with [fee]. */
    private fun seedRules(s: AccountingServices, account: String, other: String, category: String, card: String, archivedCardName: String, amount: Long, fee: Long, days: Int, note: String) {
        s.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, amount, account, categoryId = category, period = RecurringPeriod.EVERY_N_DAYS, startDate = start, note = note, intervalDays = days, cardId = card),
            today,
        )
        val archived = s.cards.create(CardDraft(archivedCardName, account)).id
        s.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, amount, account, categoryId = category, period = RecurringPeriod.MONTHLY, startDate = start, note = note, cardId = archived),
            today,
        )
        s.cards.archive(archived)
        s.recurring.create(
            RecurringRuleDraft(TransactionType.TRANSFER, amount, account, toAccountId = other, period = RecurringPeriod.EVERY_N_DAYS, startDate = start, note = note, intervalDays = days, fee = fee),
            today,
        )
    }

    @Test
    fun withACardRuleAnArchivedCardAndAFeeAtTheLengthsOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { s ->
            val ids = seedStage4Typical(s, today)
            seedRules(s, ids.base.salary, ids.base.cash, ids.base.food, ids.billedCard, "舊卡", 1_200, 15, 14, "保險費")
        }
        openList()

        check("typical", Allowed(wraps = setOf("信用卡「*")), tight)
    }

    @Test
    fun withTheLongestCardNamesTheLargestFeeAndTheLongestCycleEveryValueShowsWholeOrEndsWithAnEllipsis() {
        seed { s ->
            val ids = seedStage4Longest(s, today)
            seedRules(s, ids.base.a, ids.base.b, ids.base.expense, ids.cardA, OLD_CARD, Longest.MAX_TWD, Longest.MAX_TWD, 365, Longest.NOTE)
        }
        openList()

        check(
            "longest",
            Allowed(
                ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *", "${Longest.EXPENSE}（*", "手續費（*", "${Longest.ACCOUNT_A}*"),
                wraps = setOf("信用卡「*"),
            ),
            tight,
        )

        // The list draws only the rows that show: each stage-4 value comes into the window before it is read.
        val reason = "信用卡「$OLD_CARD」已封存，暫不產生紀錄"
        for (value in listOf("每 365 天", "${Longest.ACCOUNT_A}（${LongestStage4.CARD_A}）", reason)) {
            compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(value))
            compose.waitForIdle()
            val shown = audit().text(value)
            assertTrue(!shown.cut || shown.ellipsis, "the value [$value] shows whole or ends with an ellipsis: $shown")
        }
        // The reason line is a message: it takes the lines that it needs and is never cut.
        assertTrue(!audit().text(reason).cut, "the reason line shows whole")
    }
}
