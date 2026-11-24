package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecurringServiceTest {
    private val f = RecurringFixture()

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun catchUp(on: CalendarDate): CatchUpResult {
        f.today = on
        return f.recurring.catchUp(on)
    }

    // ---- rules and states ----

    @Test
    fun createdRuleIsActiveAndKeepsItsValuesAndCreationOrder() {
        val first = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 3, 5), 300, "房租"), f.today).rule
        val second = f.recurring.create(f.income(RecurringPeriod.WEEKLY, date(2027, 3, 8)), f.today).rule

        assertEquals(RecurringState.ACTIVE, first.state)
        assertEquals(TransactionType.EXPENSE, first.type)
        assertEquals(300L, first.amount)
        assertEquals(f.bank.id, first.accountId)
        assertEquals(f.food.id, first.categoryId)
        assertEquals(RecurringPeriod.MONTHLY, first.period)
        assertEquals(date(2027, 3, 5), first.startDate)
        assertEquals("房租", first.note)
        assertTrue(first.createdOrder < second.createdOrder)
        assertEquals(listOf(second.id, first.id), f.recurring.list().map { it.id })
    }

    @Test
    fun transferRuleHasTwoAccountsAndNoCategory() {
        val rule = f.recurring.create(f.transfer(RecurringPeriod.MONTHLY, date(2027, 4, 1)), f.today).rule

        assertEquals(f.bank.id, rule.accountId)
        assertEquals(f.cash.id, rule.toAccountId)
        assertNull(rule.categoryId)
    }

    @Test
    fun createFailsForValuesThatARecordCouldNotHave() {
        val start = date(2027, 3, 5)

        assertEquals(DomainError.AmountOutOfRange, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start, 0), f.today) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start, 1_000_000_000), f.today) })
        assertEquals(DomainError.NoteTooLong, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start, 1, "a".repeat(101)), f.today) })
        assertEquals(DomainError.AccountRequired, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start).copy(accountId = null), f.today) })
        assertEquals(DomainError.CategoryRequired, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start).copy(categoryId = null), f.today) })
        assertEquals(DomainError.CategoryTypeMismatch, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, start).copy(categoryId = f.salary.id), f.today) })
        assertEquals(DomainError.SameTransferAccounts, errorOf { f.recurring.create(f.transfer(RecurringPeriod.DAILY, start).copy(toAccountId = f.bank.id), f.today) })
        assertEquals(DomainError.CategoryNotAllowed, errorOf { f.recurring.create(f.transfer(RecurringPeriod.DAILY, start).copy(categoryId = f.food.id), f.today) })
        assertTrue(f.recurring.list().isEmpty())
    }

    @Test
    fun createFailsForAnArchivedAccountAndForADisabledCategory() {
        f.accounts.archive(f.cash.id)
        f.categories.disable(f.food.id)

        assertEquals(DomainError.AccountArchived, errorOf { f.recurring.create(f.transfer(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today) })
        assertEquals(DomainError.CategoryDisabled, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today) })
        assertTrue(f.recurring.list().isEmpty())
    }

    @Test
    fun startDateBeforeTodayIsRefusedAndTodayIsAccepted() {
        assertEquals(DomainError.StartDateBeforeToday, errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 2, 19)), f.today) })
        f.recurring.create(f.expense(RecurringPeriod.DAILY, f.today), f.today)

        assertEquals(1, f.recurring.list().size)
    }

    @Test
    fun pauseAndResumeChangeTheStateAndRefuseTheWrongState() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule

        assertEquals(DomainError.RecurringRuleAlreadyActive, errorOf { f.recurring.resume(rule.id, f.today) })
        assertEquals(RecurringState.PAUSED, f.recurring.pause(rule.id).state)
        assertEquals(DomainError.RecurringRuleAlreadyPaused, errorOf { f.recurring.pause(rule.id) })
        assertEquals(RecurringState.ACTIVE, f.recurring.resume(rule.id, f.today).state)
    }

    @Test
    fun operationsOnAMissingRuleFail() {
        assertEquals(DomainError.RecurringRuleNotFound, errorOf { f.recurring.pause("recurring-9") })
        assertEquals(DomainError.RecurringRuleNotFound, errorOf { f.recurring.resume("recurring-9", f.today) })
        assertEquals(DomainError.RecurringRuleNotFound, errorOf { f.recurring.delete("recurring-9") })
        assertEquals(DomainError.RecurringRuleNotFound, errorOf { f.recurring.update("recurring-9", f.expense(RecurringPeriod.DAILY, f.today), f.today) })
    }

    @Test
    fun deletedRuleIsGoneAndKeepsItsRecordsWithTheRecurringMark() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule
        catchUp(date(2027, 3, 3))

        f.recurring.delete(rule.id)

        assertNull(f.recurring.get(rule.id))
        assertTrue(f.recurring.list().isEmpty())
        assertEquals(3, f.records().size)
        assertTrue(f.records().all { it.recurring })
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 9)))
        assertEquals(3, f.records().size)
    }

    // ---- generation ----

    @Test
    fun catchUpGeneratesOneRecordPerDueDateFromTheStartDateToToday() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1), 120, "早餐"), f.today)

        val result = catchUp(date(2027, 3, 5))

        assertEquals(CatchUpResult.Done(5), result)
        assertEquals((1..5).map { date(2027, 3, it) }, f.recordDates())
        val record = f.records().first()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(120L, record.amount)
        assertEquals(f.bank.id, record.accountId)
        assertEquals(f.food.id, record.categoryId)
        assertEquals("早餐", record.note)
        assertTrue(record.recurring)
    }

    @Test
    fun aSecondCatchUpOnTheSameDayGeneratesNothing() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 5))

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 5)))
        assertEquals(5, f.records().size)
    }

    @Test
    fun catchUpOfALaterDayGeneratesOnlyTheNewDueDates() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 2))

        assertEquals(CatchUpResult.Done(3), catchUp(date(2027, 3, 5)))
        assertEquals((1..5).map { date(2027, 3, it) }, f.recordDates())
    }

    @Test
    fun ruleWithAFutureStartDateGeneratesNothingYet() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 10)), f.today)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 9)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 10)))
    }

    @Test
    fun transferRuleGeneratesATransferWithoutCategory() {
        f.recurring.create(f.transfer(RecurringPeriod.WEEKLY, date(2027, 3, 1), 2_500), f.today)

        catchUp(date(2027, 3, 15))

        val records = f.records()
        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 8), date(2027, 3, 15)), records.map { it.date })
        assertTrue(records.all { it.type == TransactionType.TRANSFER && it.categoryId == null })
        assertTrue(records.all { it.accountId == f.bank.id && it.toAccountId == f.cash.id && it.amount == 2_500L })
    }

    @Test
    fun monthEndRuleGeneratesTheLastDayOfShortMonths() {
        f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 31)), date(2027, 1, 31))

        catchUp(date(2027, 4, 30))

        assertEquals(
            listOf(date(2027, 1, 31), date(2027, 2, 28), date(2027, 3, 31), date(2027, 4, 30)),
            f.recordDates(),
        )
    }

    @Test
    fun generatedRecordsOfSeveralRulesAreOrderedByDateThenRuleOrder() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1), 10), f.today)
        f.recurring.create(f.income(RecurringPeriod.DAILY, date(2027, 3, 1), 20), f.today)

        catchUp(date(2027, 3, 2))

        assertEquals(listOf(10L, 20L, 10L, 20L), f.records().map { it.amount })
        assertEquals(4, f.records().map { it.id }.toSet().size)
        assertEquals(4, f.records().map { it.createdOrder }.toSet().size)
    }

    @Test
    fun recordsOfOneRunUseIdsAndCreationOrdersAfterTheStoredRecords() {
        val own = f.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, date(2027, 3, 1), 5, f.bank.id, categoryId = f.food.id),
        )
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)

        catchUp(date(2027, 3, 2))
        val own2 = f.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, date(2027, 3, 2), 5, f.bank.id, categoryId = f.food.id),
        )

        assertEquals(4, f.records().map { it.id }.toSet().size)
        assertTrue(f.records().filter { it.recurring }.all { it.createdOrder > own.createdOrder })
        assertTrue(own2.createdOrder > f.records().filter { it.recurring }.maxOf { it.createdOrder })
        assertFalse(own.recurring)
    }

    @Test
    fun noUpperLimitOfRecordsInOneRun() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)

        val result = catchUp(date(2030, 3, 1))

        assertEquals(CatchUpResult.Done(1097), result)
        assertEquals(1097, f.records().size)
    }

    @Test
    fun deletedGeneratedRecordIsNotGeneratedAgain() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 3))
        f.transactions.delete(f.records()[1].id)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 3)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 4)))
        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 3), date(2027, 3, 4)), f.recordDates())
    }

    @Test
    fun editedDateOrAccountOfAGeneratedRecordDoesNotGenerateItAgain() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 2))
        val first = f.records().first()
        f.transactions.edit(
            first.id,
            TransactionDraft(TransactionType.EXPENSE, date(2027, 3, 20), 100, f.cash.id, categoryId = f.food.id),
        )

        catchUp(date(2027, 3, 2))

        assertEquals(2, f.records().size)
        assertTrue(f.transactions.get(first.id)!!.recurring)
    }

    // ---- save of a rule: record of today at once ----

    @Test
    fun savingAnActiveRuleThatStartsTodayGeneratesTodaysRecordAtOnce() {
        val result = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, f.today, 800, "訂閱"), f.today)

        assertEquals(1, result.generated)
        val record = f.records().single()
        assertEquals(f.today, record.date)
        assertEquals(800L, record.amount)
        assertEquals("訂閱", record.note)
        assertTrue(record.recurring)
        assertEquals(CatchUpResult.Done(0), catchUp(f.today))
    }

    @Test
    fun savingARuleThatStartsLaterGeneratesNothing() {
        val result = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 2, 21)), f.today)

        assertEquals(0, result.generated)
        assertTrue(f.records().isEmpty())
    }

    @Test
    fun immediateRecordIsNotConfirmedAgainstTheMinimumBalance() {
        f.accounts.update(f.bank.id, "活存", 10_000, minimumBalance = 9_950)

        val result = f.recurring.create(f.expense(RecurringPeriod.DAILY, f.today, 500), f.today)

        assertEquals(1, result.generated)
        assertEquals(1, f.records().size)
    }

    @Test
    fun editedRuleThatStartsTodayAndHasNoRecordYetGeneratesTodaysRecord() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        f.today = date(2027, 3, 3)

        val result = f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, f.today, 200), f.today)

        assertEquals(1, result.generated)
        assertEquals(listOf(f.today), f.recordDates())
        assertEquals(f.today, result.rule.startDate)
    }

    @Test
    fun editOfARuleThatAlreadyGeneratedRecordsKeepsTheStartDateAndGeneratesNothingAtOnce() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, f.today), f.today).rule

        val result = f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, date(2027, 3, 9), 300), f.today)

        assertEquals(0, result.generated)
        assertEquals(f.today, result.rule.startDate)
        assertEquals(300L, result.rule.amount)
        assertEquals(1, f.records().size)
    }

    @Test
    fun editOfAPausedRuleThatStartsTodayGeneratesNothing() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        f.recurring.pause(rule.id)
        f.today = date(2027, 3, 3)

        val result = f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, f.today), f.today)

        assertEquals(0, result.generated)
        assertEquals(RecurringState.PAUSED, result.rule.state)
        assertTrue(f.records().isEmpty())
    }

    @Test
    fun editedRuleWithAnArchivedAccountGeneratesNothingAtOnce() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        f.accounts.archive(f.bank.id)
        f.today = date(2027, 3, 3)

        val result = f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, f.today), f.today)

        assertEquals(0, result.generated)
        assertTrue(f.records().isEmpty())
    }

    @Test
    fun editedStartDateMustNotBeBeforeTodayWhenItChanges() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        f.today = date(2027, 3, 3)

        assertEquals(
            DomainError.StartDateBeforeToday,
            errorOf { f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, date(2027, 3, 2)), f.today) },
        )
    }

    @Test
    fun unchangedStartDateBeforeTodayCanBeSaved() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        f.accounts.archive(f.bank.id)
        f.today = date(2027, 3, 20)

        val result = f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, date(2027, 3, 5), 77), f.today)

        assertEquals(date(2027, 3, 5), result.rule.startDate)
        assertEquals(77L, result.rule.amount)
    }

    @Test
    fun editKeepsTheRuleStateAndTheRecordsThatExist() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, f.today, 100), f.today).rule

        f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, f.today, 999, "新備註"), f.today)

        assertEquals(RecurringState.ACTIVE, f.recurring.get(rule.id)!!.state)
        assertEquals(100L, f.records().single().amount)
        assertEquals("", f.records().single().note)
        catchUp(date(2027, 2, 21))
        assertEquals(listOf(100L, 999L), f.records().map { it.amount })
        assertEquals("新備註", f.records().last().note)
    }

    @Test
    fun editCannotChangeTheType() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule

        assertEquals(
            DomainError.TransactionTypeChanged,
            errorOf { f.recurring.update(rule.id, f.income(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today) },
        )
    }

    // ---- states: pause and resume ----

    @Test
    fun pausedRuleGeneratesNothing() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule
        catchUp(date(2027, 3, 2))
        f.recurring.pause(rule.id)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 8)))
        assertEquals(2, f.records().size)
    }

    @Test
    fun dailyRuleResumedOnMarch10GeneratesMarch10AtTheNextCatchUpAndNothingForThePausedDates() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule
        catchUp(date(2027, 3, 5))
        f.recurring.pause(rule.id)
        f.today = date(2027, 3, 10)

        val resumed = f.recurring.resume(rule.id, f.today)

        assertEquals(RecurringState.ACTIVE, resumed.state)
        assertEquals((1..5).map { date(2027, 3, it) }, f.recordDates())
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 10)))
        assertEquals((1..5).map { date(2027, 3, it) } + date(2027, 3, 10), f.recordDates())
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 11)))
    }

    @Test
    fun resumeOfAWeeklyRuleSkipsTheDueDatesOfThePauseAndContinuesFromTheNextOne() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 1)), f.today).rule
        catchUp(date(2027, 3, 1))
        f.recurring.pause(rule.id)

        f.recurring.resume(rule.id, date(2027, 3, 12))
        catchUp(date(2027, 3, 31))

        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 15), date(2027, 3, 22), date(2027, 3, 29)), f.recordDates())
    }

    // ---- accounts and categories that cannot be used ----

    @Test
    fun ruleWithAnArchivedAccountGeneratesNothingAndTheSkippedDatesStayEmptyAfterRestore() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 2))
        f.accounts.archive(f.bank.id)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 7)))
        f.today = date(2027, 3, 8)
        f.accounts.unarchive(f.bank.id)

        assertEquals(2, f.records().size)
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 8)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 9)))
        assertEquals(
            listOf(date(2027, 3, 1), date(2027, 3, 2), date(2027, 3, 8), date(2027, 3, 9)),
            f.recordDates(),
        )
    }

    @Test
    fun ruleWithADisabledCategoryGeneratesNothingAndTheSkippedDatesStayEmptyAfterEnable() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 1))
        f.categories.disable(f.food.id)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 4)))
        f.today = date(2027, 3, 5)
        f.categories.enable(f.food.id)
        catchUp(date(2027, 3, 6))

        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 5), date(2027, 3, 6)), f.recordDates())
    }

    @Test
    fun transferRuleStopsWhenEitherAccountIsArchived() {
        f.recurring.create(f.transfer(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.accounts.archive(f.cash.id)

        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 4)))
        f.today = date(2027, 3, 5)
        f.accounts.unarchive(f.cash.id)
        catchUp(date(2027, 3, 5))

        assertEquals(listOf(date(2027, 3, 5)), f.recordDates())
    }

    @Test
    fun restoreOfAnAccountThatNoRuleUsesChangesNothing() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.accounts.archive(f.cash.id)
        f.today = date(2027, 3, 4)

        f.accounts.unarchive(f.cash.id)

        assertEquals(CatchUpResult.Done(4), catchUp(date(2027, 3, 4)))
    }

    @Test
    fun blockersNameTheArchivedAccountsAndTheDisabledCategory() {
        val expense = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        val transfer = f.recurring.create(f.transfer(RecurringPeriod.DAILY, date(2027, 3, 5)), f.today).rule
        assertTrue(f.recurring.blockers(expense).isEmpty())

        f.accounts.archive(f.bank.id)
        f.categories.disable(f.food.id)

        assertEquals(
            listOf(RuleBlocker.ArchivedAccount(f.bank.id), RuleBlocker.DisabledCategory(f.food.id)),
            f.recurring.blockers(expense),
        )
        assertEquals(listOf(RuleBlocker.ArchivedAccount(f.bank.id)), f.recurring.blockers(transfer))
    }

    // ---- edit effects ----

    @Test
    fun editedRuleSkipsTheEarlierUnprocessedDueDatesAndGeneratesFromToday() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule
        f.today = date(2027, 3, 5)

        f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, date(2027, 3, 1), 250), f.today)
        catchUp(date(2027, 3, 5))

        assertEquals(listOf(date(2027, 3, 5)), f.recordDates())
        assertEquals(250L, f.records().last().amount)
    }

    @Test
    fun monthlyToYearlyContinuesFromTheLastProcessedDueDateWithItsMonthAndDay() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 31)), date(2027, 1, 31)).rule
        catchUp(date(2027, 2, 28))

        f.recurring.update(rule.id, f.expense(RecurringPeriod.YEARLY, date(2027, 1, 31)), date(2027, 2, 28))
        catchUp(date(2030, 12, 31))

        assertEquals(
            listOf(date(2027, 1, 31), date(2027, 2, 28), date(2028, 2, 28), date(2029, 2, 28), date(2030, 2, 28)),
            f.recordDates(),
        )
    }

    @Test
    fun weeklyToMonthlyContinuesFromTheLastProcessedDayOfTheMonth() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.WEEKLY, date(2027, 1, 31)), date(2027, 1, 31)).rule
        catchUp(date(2027, 1, 31))

        f.recurring.update(rule.id, f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 31)), date(2027, 1, 31))
        catchUp(date(2027, 4, 30))

        assertEquals(
            listOf(date(2027, 1, 31), date(2027, 2, 28), date(2027, 3, 31), date(2027, 4, 30)),
            f.recordDates(),
        )
    }

    @Test
    fun dailyToWeeklyContinuesWithTheWeekdayOfTheLastProcessedDueDate() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 10)), date(2027, 3, 10)).rule
        catchUp(date(2027, 3, 10))

        f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 10)), date(2027, 3, 10))
        catchUp(date(2027, 3, 31))

        assertEquals(
            listOf(date(2027, 3, 10), date(2027, 3, 17), date(2027, 3, 24), date(2027, 3, 31)),
            f.recordDates(),
        )
    }

    @Test
    fun dailyToWeeklyEditedWhilePausedMarksTheDatesUntilTheEditAsSkippedAndKeepsTheRulePaused() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), date(2027, 3, 1)).rule
        catchUp(date(2027, 3, 10))
        f.recurring.pause(rule.id)

        val edited = f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 1)), date(2027, 3, 13)).rule

        assertEquals(RecurringState.PAUSED, edited.state)
        assertEquals(date(2027, 3, 12), edited.lastProcessedDue)
        assertEquals(date(2027, 3, 12), edited.anchorDate)
        f.recurring.resume(rule.id, date(2027, 3, 20))
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 20)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 26)))
        assertEquals((1..10).map { date(2027, 3, it) } + date(2027, 3, 26), f.recordDates())
    }

    @Test
    fun periodChangeOfARuleWithoutAnyProcessedDueDateStartsFromTheStartDate() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 10)), f.today).rule

        f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 10)), f.today)
        catchUp(date(2027, 3, 31))

        assertEquals(
            listOf(date(2027, 3, 10), date(2027, 3, 17), date(2027, 3, 24), date(2027, 3, 31)),
            f.recordDates(),
        )
    }

    // ---- one run at a time, all or none ----

    @Test
    fun failedWriteSavesNoRecordOfTheRunAndTheNextRunGeneratesThem() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.recurring.create(f.income(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.transactionRepo.failOnSave = true

        assertEquals(CatchUpResult.Failed, catchUp(date(2027, 3, 3)))

        assertTrue(f.records().isEmpty())
        f.transactionRepo.failOnSave = false
        assertEquals(CatchUpResult.Done(6), catchUp(date(2027, 3, 3)))
        assertEquals(6, f.records().size)
    }

    @Test
    fun failureAfterSomeRecordsWereWrittenRemovesThemAgain() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.transactionRepo.saveCount = 0
        f.transactionRepo.onSave = { if (f.transactionRepo.saveCount == 3) f.transactionRepo.failOnSave = true }

        assertEquals(CatchUpResult.Failed, catchUp(date(2027, 3, 5)))

        assertTrue(f.records().isEmpty())
        f.transactionRepo.onSave = {}
        f.transactionRepo.failOnSave = false
        assertEquals(CatchUpResult.Done(5), catchUp(date(2027, 3, 5)))
    }

    @Test
    fun failedImmediateRecordOfASaveDoesNotCreateTheRule() {
        f.transactionRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { f.recurring.create(f.expense(RecurringPeriod.DAILY, f.today), f.today) }

        assertTrue(f.recurring.list().isEmpty())
        assertTrue(f.records().isEmpty())
    }

    @Test
    fun aCatchUpRequestedWhileOneIsRunningGivesNoSecondRun() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        var second: CatchUpResult? = null
        f.transactionRepo.onSave = {
            if (second == null) second = f.recurring.catchUp(date(2027, 3, 3))
        }

        val first = catchUp(date(2027, 3, 3))

        assertEquals(CatchUpResult.AlreadyRunning, second)
        assertEquals(CatchUpResult.Done(3), first)
        assertEquals(3, f.records().size)
        f.transactionRepo.onSave = {}
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 3)))
    }

    @Test
    fun aNewRunIsPossibleAfterAFailedRun() {
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today)
        f.transactionRepo.failOnSave = true
        catchUp(date(2027, 3, 2))
        f.transactionRepo.failOnSave = false

        assertEquals(CatchUpResult.Done(2), catchUp(date(2027, 3, 2)))
    }

    // ---- records and balances of the QA cases (the balance follows every generated, kept, or removed record) ----

    @Test
    fun catchUpGeneratesExpenseAndIncomeRecordsWithTheRuleValuesAndTheBalanceFollows() {
        f.today = date(2027, 3, 8)
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 8), 120, "早餐"), f.today)
        f.recurring.create(f.income(RecurringPeriod.WEEKLY, date(2027, 3, 8), 500, "零用錢"), f.today)

        val result = catchUp(date(2027, 3, 10))

        assertEquals(CatchUpResult.Done(2), result)
        val expenses = f.records().filter { it.type == TransactionType.EXPENSE }
        val incomes = f.records().filter { it.type == TransactionType.INCOME }
        assertEquals(listOf(date(2027, 3, 8), date(2027, 3, 9), date(2027, 3, 10)), expenses.map { it.date })
        assertTrue(expenses.all { it.amount == 120L && it.accountId == f.bank.id && it.categoryId == f.food.id })
        assertTrue(expenses.all { it.note == "早餐" && it.recurring && it.toAccountId == null })
        assertEquals(1, incomes.size)
        assertEquals(date(2027, 3, 8), incomes.single().date)
        assertEquals(500L, incomes.single().amount)
        assertEquals(f.bank.id, incomes.single().accountId)
        assertEquals(f.salary.id, incomes.single().categoryId)
        assertEquals("零用錢", incomes.single().note)
        assertTrue(incomes.single().recurring)
        assertEquals(10_140L, f.balanceOf(f.bank.id))
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 10)))
        assertEquals(4, f.records().size)
        assertEquals(10_140L, f.balanceOf(f.bank.id))
    }

    @Test
    fun transferRuleGeneratesTransfersWithBothAccountsNoCategoryAndBothBalancesFollow() {
        f.today = date(2027, 4, 1)
        f.recurring.create(f.transfer(RecurringPeriod.MONTHLY, date(2027, 4, 1), 1_000, "存錢"), f.today)

        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 5, 1)))

        val records = f.records()
        assertEquals(listOf(date(2027, 4, 1), date(2027, 5, 1)), records.map { it.date })
        assertTrue(records.all { it.type == TransactionType.TRANSFER && it.amount == 1_000L })
        assertTrue(records.all { it.accountId == f.bank.id && it.toAccountId == f.cash.id })
        assertTrue(records.all { it.categoryId == null && it.note == "存錢" && it.recurring })
        assertEquals(8_000L, f.balanceOf(f.bank.id))
        assertEquals(4_000L, f.balanceOf(f.cash.id))
    }

    @Test
    fun saveOnTheStartDateWithADisabledCategoryOrAnArchivedAccountGeneratesNothingAndRestoreOrEnableAddsNothing() {
        val transport = f.categories.add(CategoryType.EXPENSE, "交通")
        f.today = date(2027, 6, 1)
        val ruleA = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 6, 12), 60), f.today).rule
        val draftB = RecurringRuleDraft(
            TransactionType.EXPENSE, 40, f.cash.id, null, transport.id, RecurringPeriod.DAILY, date(2027, 6, 12), "",
        )
        val ruleB = f.recurring.create(draftB, f.today).rule
        f.accounts.archive(f.bank.id)
        f.categories.disable(transport.id)
        f.today = date(2027, 6, 12)

        val savedA = f.recurring.update(ruleA.id, f.expense(RecurringPeriod.DAILY, date(2027, 6, 12), 60, "測試"), f.today)
        val savedB = f.recurring.update(ruleB.id, draftB.copy(note = "測試"), f.today)

        assertEquals(0, savedA.generated)
        assertEquals(0, savedB.generated)
        assertTrue(f.records().isEmpty())
        f.accounts.unarchive(f.bank.id)
        f.categories.enable(transport.id)
        assertTrue(f.records().isEmpty())
        assertEquals(CatchUpResult.Done(2), catchUp(date(2027, 6, 12)))
        val records = f.records()
        assertEquals(listOf(date(2027, 6, 12), date(2027, 6, 12)), records.map { it.date })
        val generatedA = records.single { it.accountId == f.bank.id }
        val generatedB = records.single { it.accountId == f.cash.id }
        assertEquals(60L, generatedA.amount)
        assertEquals(f.food.id, generatedA.categoryId)
        assertEquals(40L, generatedB.amount)
        assertEquals(transport.id, generatedB.categoryId)
    }

    @Test
    fun enablingTheCategoryAddsNoRecordAndTheCatchUpsAfterItGenerateOneRecordEach() {
        f.today = date(2027, 6, 1)
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 6, 1)), f.today)
        assertEquals(CatchUpResult.Done(2), catchUp(date(2027, 6, 3)))
        f.categories.disable(f.food.id)
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 6, 7)))

        f.today = date(2027, 6, 8)
        f.categories.enable(f.food.id)

        assertEquals(listOf(date(2027, 6, 1), date(2027, 6, 2), date(2027, 6, 3)), f.recordDates())
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 6, 8)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 6, 9)))
        assertEquals(
            listOf(date(2027, 6, 1), date(2027, 6, 2), date(2027, 6, 3), date(2027, 6, 8), date(2027, 6, 9)),
            f.recordDates(),
        )
    }

    @Test
    fun deletedRuleKeepsItsRecordsWithTheirValuesAndBalanceAndKeptRecordsCanBeEditedAndDeleted() {
        f.today = date(2027, 9, 1)
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 9, 1), 100, "早餐"), f.today).rule
        catchUp(date(2027, 9, 3))

        f.recurring.delete(rule.id)

        val kept = f.records()
        assertEquals(listOf(date(2027, 9, 1), date(2027, 9, 2), date(2027, 9, 3)), kept.map { it.date })
        assertTrue(kept.all { it.recurring && it.amount == 100L && it.accountId == f.bank.id })
        assertTrue(kept.all { it.categoryId == f.food.id && it.note == "早餐" })
        assertEquals(9_700L, f.balanceOf(f.bank.id))
        val second = kept[1]
        f.transactions.edit(
            second.id,
            TransactionDraft(second.type, second.date, second.amount, second.accountId, null, second.categoryId, "改過"),
        )
        f.transactions.delete(kept[2].id)
        assertEquals(listOf("早餐", "改過"), f.records().map { it.note })
        assertEquals(9_800L, f.balanceOf(f.bank.id))
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 9, 5)))
        assertEquals(2, f.records().size)
        assertEquals(9_800L, f.balanceOf(f.bank.id))
    }

    @Test
    fun failedRunKeepsTheEarlierRecordsAndBalancesAndTheNextRunGeneratesTheMissingOnes() {
        f.today = date(2027, 10, 1)
        val ruleA = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 10, 1), 100), f.today).rule
        val draftB = RecurringRuleDraft(
            TransactionType.INCOME, 30, f.cash.id, null, f.salary.id, RecurringPeriod.DAILY, date(2027, 10, 1), "",
        )
        f.recurring.create(draftB, f.today)
        f.transactionRepo.failWhen = { it.accountId == f.cash.id && it.date > date(2027, 10, 1) }

        val failed = catchUp(date(2027, 10, 3))

        assertEquals(CatchUpResult.Failed, failed)
        assertEquals(listOf(date(2027, 10, 1), date(2027, 10, 1)), f.recordDates())
        assertEquals(setOf(f.bank.id, f.cash.id), f.records().map { it.accountId }.toSet())
        assertEquals(9_900L, f.balanceOf(f.bank.id))
        assertEquals(2_030L, f.balanceOf(f.cash.id))
        assertEquals(date(2027, 10, 1), f.recurring.get(ruleA.id)!!.lastProcessedDue)
        f.transactionRepo.failWhen = { false }

        assertEquals(CatchUpResult.Done(4), catchUp(date(2027, 10, 3)))

        assertEquals(6, f.records().size)
        assertEquals(9_700L, f.balanceOf(f.bank.id))
        assertEquals(2_090L, f.balanceOf(f.cash.id))
    }

    @Test
    fun generatedRecordsNeedNoConfirmationWhenTheBalanceFallsBelowTheLowerLimit() {
        val lowAccount = f.accounts.create("低額戶", AccountType.CURRENT, 1_000, minimumBalance = 800)
        f.today = date(2027, 11, 1)
        val draft = RecurringRuleDraft(
            TransactionType.EXPENSE, 300, lowAccount.id, null, f.food.id, RecurringPeriod.DAILY, date(2027, 11, 1), "",
        )
        assertFalse(f.isBelowMinimumBalance(lowAccount.id))

        val saved = f.recurring.create(draft, f.today)

        assertEquals(1, saved.generated)
        assertEquals(listOf(date(2027, 11, 1)), f.recordDates())
        assertEquals(700L, f.balanceOf(lowAccount.id))
        assertTrue(f.isBelowMinimumBalance(lowAccount.id))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 11, 2)))
        assertEquals(listOf(date(2027, 11, 1), date(2027, 11, 2)), f.recordDates())
        assertEquals(400L, f.balanceOf(lowAccount.id))
        assertTrue(f.isBelowMinimumBalance(lowAccount.id))
    }

    @Test
    fun renamedAccountKeepsItsRuleAndTheLaterRecordsAndBalanceUseTheNewName() {
        f.today = date(2027, 12, 1)
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 12, 1)), f.today).rule
        f.today = date(2027, 12, 2)

        f.accounts.update(f.bank.id, "薪轉戶", 10_000)

        val kept = f.recurring.get(rule.id)!!
        assertEquals(f.bank.id, kept.accountId)
        assertEquals("薪轉戶", f.accountRepo.get(kept.accountId)!!.name)
        assertEquals(CatchUpResult.Done(2), catchUp(date(2027, 12, 3)))
        assertEquals(listOf(date(2027, 12, 1), date(2027, 12, 2), date(2027, 12, 3)), f.recordDates())
        assertTrue(f.records().all { it.accountId == f.bank.id })
        assertEquals(setOf("薪轉戶"), f.records().map { f.accountRepo.get(it.accountId)!!.name }.toSet())
        assertEquals(9_700L, f.balanceOf(f.bank.id))
    }

    @Test
    fun longGapGivesOneRecordForEachDayWithNoGapNoDuplicateAndTheBalanceFollows() {
        f.today = date(2026, 1, 1)
        val saved = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2026, 1, 1), 10), f.today)

        val result = catchUp(date(2027, 3, 10))

        assertEquals(1, saved.generated)
        assertEquals(CatchUpResult.Done(433), result)
        val months = (1..12).map { 2026 to it } + (1..3).map { 2027 to it }
        val expectedDays = months.flatMap { (year, month) ->
            (1..YearMonth(year, month).lengthInDays()).map { date(year, month, it) }
        }.filter { it <= date(2027, 3, 10) }
        assertEquals(434, expectedDays.size)
        assertEquals(expectedDays, f.recordDates())
        assertEquals(5_660L, f.balanceOf(f.bank.id))
    }

    @Test
    fun aCatchUpRequestedDuringARunGivesNoSecondRunAndTheRecordsAndBalanceAreOnceEach() {
        f.today = date(2027, 3, 8)
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 8)), f.today)
        var second: CatchUpResult? = null
        f.transactionRepo.onSave = {
            if (second == null) second = f.recurring.catchUp(date(2027, 3, 10))
        }

        val first = catchUp(date(2027, 3, 10))

        assertEquals(CatchUpResult.AlreadyRunning, second)
        assertEquals(CatchUpResult.Done(2), first)
        assertEquals(listOf(date(2027, 3, 8), date(2027, 3, 9), date(2027, 3, 10)), f.recordDates())
        assertEquals(9_700L, f.balanceOf(f.bank.id))
        f.transactionRepo.onSave = {}
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 10)))
        assertEquals(3, f.records().size)
        assertEquals(9_700L, f.balanceOf(f.bank.id))
    }
}
