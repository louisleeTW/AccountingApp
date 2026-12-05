package com.accountingapp.app

import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The reminder 紀錄所在月份已對帳 as a phone draws it (`ReconciledReminderDialog` of `Widgets.kt`, frames 230:973 and the others): above the record
 * form after 儲存, above the delete dialog of a record after 確認, and above the payment form after 儲存 and after the confirm of its delete.
 * The dialog lists each reconciled account or card with the month. `ReconciledReminderScreenTest` checks its texts and its buttons on one
 * phone at font scale 1.0.
 */
class RecordFormReminderLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val title = "紀錄所在月份已對帳"

    /** The buttons of the dialog: with the largest font they still take one line, whole (the title of nine characters takes two lines). */
    private val tight = setOf("返回", "仍要儲存", "仍要刪除")

    private val first = CalendarDate(today.year, today.month, 1)

    private class Names(val checking: String, val cash: String, val card: String)

    private val design = Names("活存帳戶", "現金", "玉山卡")
    private val longest = Names(Longest.ACCOUNT_A, Longest.ACCOUNT_B, LongestStage4.CARD_A)

    /**
     * Two accounts and a card with a transfer, a card expense and a payment on the first day of this month, and the month reconciled for the
     * two accounts and the card: a change of any of the three asks with the reminder.
     */
    private fun seedReconciled(s: AccountingServices, names: Names) {
        val checking = s.accounts.create(names.checking, AccountType.CURRENT, 100_000).id
        val cash = s.accounts.create(names.cash, AccountType.CASH, 3_000).id
        val card = s.cards.create(CardDraft(names.card, checking, initialUnpaid = 3_500)).id
        val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }.id
        s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, 1_990, checking, toAccountId = cash, note = "提款"))
        s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 500, checking, categoryId = food, note = "刷卡午餐", cardId = card))
        s.cardPayments.add(card, CardPaymentDraft(2_000, first, checking, "上期帳單"))
        reconcileThisMonth(s, today, ReconciliationTarget.OfAccount(checking), ReconciliationTarget.OfAccount(cash), ReconciliationTarget.OfCard(card))
    }

    private fun openTransferEdit(names: Names) {
        open()
        tab("月份")
        waitFor("紀錄清單")
        settle()
        tap("${names.checking} → ${names.cash}")
        waitFor("編輯收支紀錄")
        waitFor("刪除")
        settleOptions()
    }

    private fun openPaymentEdit(names: Names) {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap(names.card)
        waitFor("紀錄清單")
        settle()
        tap("分類 - · 備註 上期帳單")
        waitFor("編輯繳款")
        waitFor("金額 *")
        settleOptions()
    }

    /** The lines of the dialog: one for each object, the name and the month. A long name may take more lines; nothing is cut. */
    private fun reminderAllowed(names: Names) = Allowed(wraps = setOf("儲存後，*", "刪除後，*", "${names.checking}：*", "${names.cash}：*", "${names.card}：*"))

    private fun checkReminder(case: String, names: Names, button: String, objects: List<String>) {
        val dialog = check(case, reminderAllowed(names), tight, top = true)

        for (name in objects) assertTrue(dialog.texts.any { it.window == dialog.topWindow && it.text.startsWith("$name：") }, "the line of [$name] shows. Texts: ${dialog.texts.map { it.text }}")
        val back = dialog.topControl("返回")
        val confirm = dialog.topControl(button)
        assertEquals(dialog.topWindow, confirm.window, "the reminder is the top window")
        if (!largestFont) assertOneRow("dialog buttons", back.rect, confirm.rect)
    }

    @Test
    fun theSaveReminderOfATransferListsBothAccountsAndShowsItsButtonsWhole() {
        seed { seedReconciled(it, design) }
        openTransferEdit(design)
        type("金額 *", "1980")
        tap("儲存")
        waitFor(title)
        settle()

        checkReminder("save transfer", design, "仍要儲存", listOf(design.checking, design.cash))
    }

    @Test
    fun theSaveReminderWithTheLongestAccountNamesShowsEveryLineAndTheButtonsWhole() {
        seed { seedReconciled(it, longest) }
        openTransferEdit(longest)
        type("金額 *", "1980")
        tap("儲存")
        waitFor(title)
        settle()

        checkReminder("save transfer longest", longest, "仍要儲存", listOf(longest.checking, longest.cash))
    }

    @Test
    fun theDeleteReminderAboveTheDeleteDialogWithTheLongestNamesShowsEveryLineAndTheButtonsWhole() {
        seed { seedReconciled(it, longest) }
        openTransferEdit(longest)
        tap("刪除")
        waitFor("確認")
        tapTop("確認")
        waitFor(title)
        settle()

        checkReminder("delete transfer longest", longest, "仍要刪除", listOf(longest.checking, longest.cash))
    }

    @Test
    fun theSaveReminderOfACardExpenseWithTheLongestCardNameShowsTheLineOfTheCardWhole() {
        seed { seedReconciled(it, longest) }
        open()
        tab("月份")
        waitFor("紀錄清單")
        settle()
        tap("商店 - · 備註 刷卡午餐")
        waitFor("編輯收支紀錄")
        waitFor("付款方式 *")
        settleOptions()
        type("金額 *", "480")
        tap("儲存")
        waitFor(title)
        settle()

        checkReminder("save card expense longest", longest, "仍要儲存", listOf(longest.card))
    }

    @Test
    fun theSaveReminderOfAPaymentListsTheCardAndTheAccountAndShowsItsButtonsWhole() {
        seed { seedReconciled(it, design) }
        openPaymentEdit(design)
        type("金額 *", "1980")
        tap("儲存")
        waitFor(title)
        settle()

        checkReminder("save payment", design, "仍要儲存", listOf(design.card, design.checking))
    }

    @Test
    fun theSaveReminderOfAPaymentWithTheLongestNamesShowsEveryLineAndTheButtonsWhole() {
        seed { seedReconciled(it, longest) }
        openPaymentEdit(longest)
        type("金額 *", "1980")
        tap("儲存")
        waitFor(title)
        settle()

        checkReminder("save payment longest", longest, "仍要儲存", listOf(longest.card, longest.checking))
    }

    @Test
    fun theDeleteReminderOfAPaymentWithTheLongestNamesShowsEveryLineAndTheButtonsWhole() {
        seed { seedReconciled(it, longest) }
        openPaymentEdit(longest)
        tap("刪除")
        waitFor("確認")
        tapTop("確認")
        waitFor(title)
        settle()

        checkReminder("delete payment longest", longest, "仍要刪除", listOf(longest.card, longest.checking))
    }
}
