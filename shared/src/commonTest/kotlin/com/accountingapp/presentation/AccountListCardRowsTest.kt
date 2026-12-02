package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardRecordWorld
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The card rows of the account list (帳戶管理-帳戶列表.md: 頁面操作 顯示已封存 and 新增信用卡, 信用卡列; 帳戶管理.md 使用流程
 * step 11; decisions D-77, D-79, D-81). Each rule of the headings has its own test; the name says the rule.
 */
class AccountListCardRowsTest {
    private val world = CardRecordWorld()
    private val today = CalendarDate(2026, 11, 25)
    private val model = AccountListModel(world.accounts, world.balances, AccountCardRows(world.cards, world.unpaid) { today })

    private fun rowOf(account: Account, showArchived: Boolean = false): AccountRow =
        model.load(showArchived).rows.single { it.id == account.id }

    private fun cardRowsOf(account: Account, showArchived: Boolean = false): List<AccountCardRow> =
        rowOf(account, showArchived).cards

    private fun pointsAccountCard(name: String, pointsAccount: Account): Card {
        // The card service refuses a points account, so the card is written straight into the repository.
        val card = Card(id = "card-points", name = name, boundAccountId = pointsAccount.id)
        world.cardRepository.save(card)
        return card
    }

    /** 卡A of 信用卡.md 計算範例 after its last row (closing day 5, due day 20, initial unpaid 2,000). */
    private fun cardAWithAllRows(account: Account): Card {
        val card = world.card(account, "卡A", closingDay = 5, dueDay = 20, initialUnpaid = 2_000)
        world.addCardExpense(card, account, 3_000, CalendarDate(2026, 10, 20))
        world.addCardExpense(card, account, 1_000, CalendarDate(2026, 11, 2))
        world.addCardRefund(card, account, 500, CalendarDate(2026, 11, 3))
        world.addCardExpense(card, account, 4_000, CalendarDate(2026, 11, 10))
        world.payments.add(card.id, CardPaymentDraft(2_000, CalendarDate(2026, 11, 15), account.id))
        world.payments.add(card.id, CardPaymentDraft(3_500, CalendarDate(2026, 11, 20), account.id))
        return card
    }

    // ---- 信用卡列: 位置與排序 ----

    @Test
    fun theCardsBoundToAnAccountShowUnderThatAccountOnly() {
        val first = world.current("活存 A")
        val second = world.current("活存 B")
        world.card(first, "卡一")
        world.card(second, "卡二")

        assertEquals(listOf("卡一"), cardRowsOf(first).map { it.name })
        assertEquals(listOf("卡二"), cardRowsOf(second).map { it.name })
    }

    @Test
    fun anAccountWithoutACardShowsNoCardRow() {
        val withCard = world.current("活存 A")
        val without = world.current("活存 B")
        val cash = world.cash("現金")
        world.card(withCard, "卡一")

        assertTrue(cardRowsOf(without).isEmpty())
        assertTrue(cardRowsOf(cash).isEmpty())
        assertEquals(1, cardRowsOf(withCard).size)
    }

    @Test
    fun aPointsAccountShowsNoCardRowEvenWhenACardNamesItAsItsBoundAccount() {
        val points = world.points("點數 B")
        pointsAccountCard("奇怪的卡", points)

        val pointsRow = rowOf(points)

        assertTrue(pointsRow.isPoints)
        assertTrue(pointsRow.cards.isEmpty())
    }

    @Test
    fun withoutCardServicesTheAccountListShowsNoCardRow() {
        val account = world.current("活存 A")
        world.card(account, "卡一")
        val withoutCards = AccountListModel(world.accounts, world.balances)

        val row = withoutCards.load(showArchived = false).rows.single()

        assertTrue(row.cards.isEmpty())
    }

    @Test
    fun activeCardsComeFirstThenArchivedOnesEachByNameIgnoringCase() {
        val account = world.current("活存 A")
        val zed = world.card(account, "Zed")
        world.card(account, "banana")
        val archivedAlpha = world.card(account, "alpha")
        world.card(account, "Cherry")
        world.cards.archive(archivedAlpha.id)
        world.cards.archive(zed.id)

        val shown = cardRowsOf(account, showArchived = true)

        assertEquals(listOf("banana", "Cherry", "alpha", "Zed"), shown.map { it.name })
        assertEquals(listOf(false, false, true, true), shown.map { it.archived })
    }

    // ---- 顯示已封存 ----

    @Test
    fun anArchivedCardShowsOnlyWhileShowArchivedIsOn() {
        val account = world.current("活存 A")
        world.card(account, "卡一")
        val archived = world.card(account, "卡二")
        world.cards.archive(archived.id)

        val off = cardRowsOf(account, showArchived = false)
        val on = cardRowsOf(account, showArchived = true)

        assertEquals(listOf("卡一"), off.map { it.name })
        assertEquals(listOf("卡一", "卡二"), on.map { it.name })
    }

    @Test
    fun anArchivedCardShowsTheTagArchivedAndAnActiveCardShowsNone() {
        val account = world.current("活存 A")
        world.card(account, "卡一")
        val archived = world.card(account, "卡二")
        world.cards.archive(archived.id)

        val rows = cardRowsOf(account, showArchived = true)

        assertNull(rows.single { it.name == "卡一" }.archivedTag)
        assertEquals("已封存", rows.single { it.name == "卡二" }.archivedTag)
        assertEquals("已封存", AccountCardRows.ARCHIVED_TAG)
    }

    @Test
    fun anArchivedCardStillShowsItsUnpaidAmount() {
        val account = world.current("活存 A")
        val card = world.card(account, "卡一", initialUnpaid = 700)
        world.cards.archive(card.id)

        val row = cardRowsOf(account, showArchived = true).single()

        assertEquals("NT$ 700", row.amounts.unpaidText)
    }

    @Test
    fun anArchivedAccountShowsItsArchivedCardWhenShowArchivedIsOn() {
        val account = world.current("活存 A")
        val card = world.card(account, "卡一")
        world.cards.archive(card.id)
        world.accounts.archive(account.id)

        assertTrue(model.load(showArchived = false).rows.isEmpty())
        assertEquals(listOf("卡一"), cardRowsOf(account, showArchived = true).map { it.name })
    }

    // ---- 信用卡列: 欄位 ----

    @Test
    fun theRowOfCardAShowsTheThreeValuesOfTheExampleAfterTheLastRow() {
        val account = world.current("玉山銀行活存帳戶")
        cardAWithAllRows(account)

        val row = cardRowsOf(account).single()

        assertEquals("卡A", row.name)
        assertEquals("未繳金額", row.amounts.unpaidLabel)
        assertEquals("NT$ 4,000", row.amounts.unpaidText)
        assertEquals("NT$ 0", row.amounts.currentDueText)
        assertEquals("NT$ 4,000", row.amounts.notYetBilledText)
    }

    @Test
    fun theRowShowsTheSameValuesAsTheCardPage() {
        val account = world.current("玉山銀行活存帳戶")
        val card = cardAWithAllRows(account)
        val page = CardPageModel(card.id, world.cards, world.accounts, world.unpaid, world.payments, world.transactions, world.categories) { today }
        page.open()
        val header = requireNotNull(page.load().header)

        val row = cardRowsOf(account).single()

        assertEquals(header.amounts, row.amounts)
    }

    @Test
    fun anUnpaidAmountBelowZeroShowsTheLabelOverpaidAndThePositiveAmount() {
        val account = world.current("郵局活存")
        val card = world.card(account, "卡B", initialUnpaid = 0)
        world.addCardExpense(card, account, 1_000, CalendarDate(2026, 11, 1))
        world.payments.add(card.id, CardPaymentDraft(1_000, CalendarDate(2026, 11, 2), account.id))
        world.addCardRefund(card, account, 200, CalendarDate(2026, 11, 3))

        val row = cardRowsOf(account).single()

        assertEquals("溢繳", row.amounts.unpaidLabel)
        assertEquals("NT$ 200", row.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfExactlyMinusOneShowsTheLabelOverpaidAndTheAmountOne() {
        val account = world.current("郵局活存")
        val card = world.card(account, "卡B", initialUnpaid = 0)
        world.addCardExpense(card, account, 1_000, CalendarDate(2026, 11, 1))
        world.payments.add(card.id, CardPaymentDraft(1_000, CalendarDate(2026, 11, 2), account.id))
        world.addCardRefund(card, account, 1, CalendarDate(2026, 11, 3))

        val row = cardRowsOf(account).single()

        assertEquals("溢繳", row.amounts.unpaidLabel)
        assertEquals("NT$ 1", row.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfExactlyOneKeepsTheLabelUnpaidAndTheAmountOne() {
        val account = world.current("活存 A")
        world.card(account, "一", closingDay = null, dueDay = null, initialUnpaid = 1)

        val row = cardRowsOf(account).single()

        assertEquals("未繳金額", row.amounts.unpaidLabel)
        assertEquals("NT$ 1", row.amounts.unpaidText)
    }

    @Test
    fun anUnpaidAmountOfOneMillionOrMoreKeepsTheThousandsSeparator() {
        val account = world.current("活存 A")
        world.card(account, "大", closingDay = null, dueDay = null, initialUnpaid = 1_234_567)

        val row = cardRowsOf(account).single()

        assertEquals("NT$ 1,234,567", row.amounts.unpaidText)
    }

    @Test
    fun aCardWithoutAClosingDayShowsOnlyTheUnpaidAmount() {
        val account = world.current("活存 A")
        world.card(account, "卡B", closingDay = null, dueDay = null, initialUnpaid = 1_500)

        val row = cardRowsOf(account).single()

        assertEquals("NT$ 1,500", row.amounts.unpaidText)
        assertNull(row.amounts.currentDueText)
        assertNull(row.amounts.notYetBilledText)
    }

    @Test
    fun aCardWithAClosingDayShowsCurrentDueAndNotYetBilledEvenWithoutADueDay() {
        val account = world.current("活存 A")
        world.card(account, "卡C", closingDay = 5, dueDay = null, initialUnpaid = 2_000)

        val row = cardRowsOf(account).single()

        assertEquals("NT$ 2,000", row.amounts.currentDueText)
        assertEquals("NT$ 0", row.amounts.notYetBilledText)
    }

    @Test
    fun aNegativeNotYetBilledAmountIsWrittenWithTheMinusSignBeforeNtDollar() {
        val account = world.current("活存 A")
        val card = world.card(account, "卡C", closingDay = 5, dueDay = null, initialUnpaid = 0)
        world.addCardExpense(card, account, 3_200, CalendarDate(2026, 10, 18))
        world.addCardRefund(card, account, 1_200, CalendarDate(2026, 11, 12))

        val row = cardRowsOf(account).single()

        assertEquals("NT$ 2,000", row.amounts.unpaidText)
        assertEquals("NT$ 3,200", row.amounts.currentDueText)
        assertEquals("-NT$ 1,200", row.amounts.notYetBilledText)
    }

    @Test
    fun theValuesFollowTheDateOfToday() {
        val account = world.current("活存 A")
        val card = world.card(account, "卡一", closingDay = 5, dueDay = null, initialUnpaid = 0)
        world.addCardExpense(card, account, 900, CalendarDate(2026, 11, 10))
        val beforeStatement = AccountListModel(world.accounts, world.balances, AccountCardRows(world.cards, world.unpaid) { CalendarDate(2026, 11, 20) })
        val afterStatement = AccountListModel(world.accounts, world.balances, AccountCardRows(world.cards, world.unpaid) { CalendarDate(2026, 12, 5) })

        val before = beforeStatement.load(false).rows.single().cards.single().amounts
        val after = afterStatement.load(false).rows.single().cards.single().amounts

        assertEquals("NT$ 0", before.currentDueText)
        assertEquals("NT$ 900", before.notYetBilledText)
        assertEquals("NT$ 900", after.currentDueText)
        assertEquals("NT$ 0", after.notYetBilledText)
    }

    @Test
    fun theLabelsOfTheCardRowAreTheFieldNamesOfTheDocument() {
        assertEquals("未繳金額", CardPageTexts.UNPAID_LABEL)
        assertEquals("溢繳", CardPageTexts.OVERPAID_LABEL)
        assertEquals("本期應繳", CardPageTexts.CURRENT_DUE_LABEL)
        assertEquals("未出帳", CardPageTexts.NOT_YET_BILLED_LABEL)
    }

    // ---- 點擊信用卡列 ----

    @Test
    fun aTapOnTheCardRowOpensTheCardPageOfThatCardByItsId() {
        val account = world.current("活存 A")
        val card = world.card(account, "卡一")

        val row = cardRowsOf(account).single()

        assertEquals(card.id, row.id)
    }

    // ---- the entries that the table draws ----

    @Test
    fun theTableEntriesStayOneForEachAccountAndTheCardRowsAreThoseOfTheirAccountRow() {
        val first = world.current("活存 A")
        val second = world.current("活存 B")
        val cardOne = world.card(first, "卡一")
        val cardTwo = world.card(first, "卡二")
        val cardThree = world.card(second, "卡三")

        val rows = model.load(false).rows
        val entries = AccountListTable.Rows(rows).entries

        assertEquals(listOf("account-${first.id}", "account-${second.id}"), entries.map { it.key })
        assertEquals(listOf(cardOne.id, cardTwo.id), rows[0].cards.map { it.id })
        assertEquals(listOf(cardThree.id), rows[1].cards.map { it.id })
    }

    @Test
    fun theKeysOfTheCardRowsAreUniqueAndDifferFromTheKeysOfTheEntries() {
        val account = world.current("活存 A")
        world.card(account, "卡一")
        world.card(account, "卡二")
        world.points("點數 B")

        val state = model.load(false)
        val entryKeys = AccountListTable.Rows(state.rows, state.pointsGroupTitle).entries.map { it.key }
        val cardKeys = state.rows.flatMap { it.cards }.map { it.key }

        assertEquals(listOf("credit-card-card-1", "credit-card-card-2"), cardKeys)
        assertTrue((entryKeys + cardKeys).let { it.size == it.toSet().size })
    }

    @Test
    fun thePointsGroupStillComesLastAndHasNoCardRows() {
        val account = world.current("活存 A")
        world.card(account, "卡一")
        val points = world.points("點數 B")

        val state = model.load(false)

        assertEquals(listOf(account.id, points.id), state.rows.map { it.id })
        assertEquals(listOf(1, 0), state.rows.map { it.cards.size })
        assertEquals("點數", state.pointsGroupTitle)
        assertEquals(
            listOf("account-${account.id}", "points-group-title", "account-${points.id}"),
            AccountListTable.Rows(state.rows, state.pointsGroupTitle).entries.map { it.key },
        )
    }

    // ---- 新增信用卡 ----

    @Test
    fun theButtonToAddACardHasTheTextFromTheDocument() {
        assertEquals("新增信用卡", AccountListModel.ADD_CARD_LABEL)
    }

    // ---- rows of the accounts stay as before ----

    @Test
    fun theAccountRowsAndTheTotalAreTheSameWithAndWithoutTheCardRows() {
        val account = world.current("活存 A", balance = 5_000)
        val card = world.card(account, "卡一")
        world.addCardExpense(card, account, 1_000, CalendarDate(2026, 11, 1))
        val without = AccountListModel(world.accounts, world.balances).load(false)

        val with = model.load(false)

        assertEquals(without.totalText, with.totalText)
        assertEquals(without.rows.map { it.copy(cards = emptyList()) }, with.rows.map { it.copy(cards = emptyList()) })
        assertFalse(with.rows.single().cards.isEmpty())
    }
}
