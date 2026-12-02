package com.accountingapp.domain.points

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The manual records of a points account (specification 帳戶管理, section 點數帳戶 and 狀態; decisions D-92 to D-94):
 * fields, the balance, the save rule with its seven example rows, the archived account, and the order of the checks.
 */
class PointsRecordServiceTest {
    private val day = CalendarDate(2026, 11, 28)

    // ---- the manual record: fields ----

    @Test
    fun anAddedIncreaseKeepsItsPointsDateNoteAndIsManual() {
        val fixture = PointsFixture(initialPoints = 100)

        val record = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 50, day, "加碼")

        assertEquals(PointsRecordType.INCREASE, record.type)
        assertEquals(50L, record.points)
        assertEquals(day, record.date)
        assertEquals("加碼", record.note)
        assertEquals(PointsRecordOrigin.MANUAL, record.origin)
        assertEquals(fixture.account.id, record.accountId)
        assertEquals(record, fixture.recordRepository.get(record.id))
    }

    @Test
    fun theNoteIsOptionalAndEmptyByDefault() {
        val fixture = PointsFixture()

        val record = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 5, day)

        assertEquals("", record.note)
    }

    @Test
    fun thePointsRangeIsOneToNineHundredNinetyNineMillionAndBothLimitsAreAccepted() {
        val fixture = PointsFixture(initialPoints = 999_999_999)

        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)
        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 999_999_999, day)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 999_999_999, day)

        assertEquals(1_000_000_000L, fixture.balance())
    }

    @Test
    fun pointsOfZeroNegativeOrAboveTheLimitAreRefusedForAnIncreaseAndADecrease() {
        val fixture = PointsFixture(initialPoints = 5_000)

        for (type in PointsRecordType.entries) {
            for (value in listOf(0L, -1L, 1_000_000_000L, Long.MAX_VALUE)) {
                assertEquals(DomainError.PointsOutOfRange, errorOf { fixture.points.add(fixture.account.id, type, value, day) }, "$type $value")
            }
        }

        assertTrue(fixture.points.list(fixture.account.id).isEmpty())
    }

    @Test
    fun theNoteLimitIsOneHundredCharactersAndTheHundredAndFirstIsRefused() {
        val fixture = PointsFixture()

        val accepted = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day, "字".repeat(100))

        assertEquals(100, accepted.note.length)
        assertEquals(
            DomainError.NoteTooLong,
            errorOf { fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day, "字".repeat(101)) },
        )
        assertEquals(1, fixture.points.list(fixture.account.id).size)
    }

    @Test
    fun anyDateIsAcceptedAlsoALongPastAndAFutureDate() {
        val fixture = PointsFixture()

        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, CalendarDate(1999, 1, 1))
        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 2, CalendarDate(2099, 12, 31))

        assertEquals(listOf(CalendarDate(2099, 12, 31), CalendarDate(1999, 1, 1)), fixture.points.list(fixture.account.id).map { it.date })
    }

    @Test
    fun anEditChangesThePointsTheDateAndTheNoteButNeverTheTypeNorTheOrigin() {
        val fixture = PointsFixture(initialPoints = 100)
        val created = fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 30, day, "兌換")

        val edited = fixture.points.update(fixture.account.id, created.id, 20, CalendarDate(2026, 12, 1), "改備註")

        assertEquals(PointsRecordType.DECREASE, edited.type)
        assertEquals(PointsRecordOrigin.MANUAL, edited.origin)
        assertEquals(20L, edited.points)
        assertEquals(CalendarDate(2026, 12, 1), edited.date)
        assertEquals("改備註", edited.note)
        assertEquals(created.id, edited.id)
        assertEquals(created.createdOrder, edited.createdOrder)
        assertEquals(edited, fixture.recordRepository.get(created.id))
        assertEquals(80L, fixture.balance())
    }

    @Test
    fun theEditAppliesTheSameFieldLimitsAsTheAdd() {
        val fixture = PointsFixture(initialPoints = 100)
        val created = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 10, day)

        assertEquals(DomainError.PointsOutOfRange, errorOf { fixture.points.update(fixture.account.id, created.id, 0, day) })
        assertEquals(DomainError.PointsOutOfRange, errorOf { fixture.points.update(fixture.account.id, created.id, 1_000_000_000, day) })
        assertEquals(DomainError.NoteTooLong, errorOf { fixture.points.update(fixture.account.id, created.id, 10, day, "字".repeat(101)) })
        assertEquals(created, fixture.recordRepository.get(created.id))
    }

    @Test
    fun aDeleteRemovesTheRecordAndTheBalanceIsRecalculated() {
        val fixture = PointsFixture(initialPoints = 100)
        val created = fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 30, day)
        assertEquals(70L, fixture.balance())

        fixture.points.delete(fixture.account.id, created.id)

        assertNull(fixture.recordRepository.get(created.id))
        assertEquals(100L, fixture.balance())
    }

    // ---- the balance ----

    @Test
    fun theBalanceIsTheInitialPointsPlusTheIncreasesMinusTheDecreases() {
        val fixture = PointsFixture(initialPoints = 1_234)

        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 100, day)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 34, day)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 200, day)

        assertEquals(1_100L, fixture.balance())
    }

    @Test
    fun theBalanceCountsEveryRecordAlsoOneWithAFutureDateAndACardReward() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 5, CalendarDate(2099, 1, 1))
        fixture.seed(PointsRecordType.INCREASE, 7, origin = PointsRecordOrigin.CARD_REWARD, date = CalendarDate(2099, 6, 1))

        assertEquals(22L, fixture.balance())
    }

    @Test
    fun theBalanceHasNoUpperLimit() {
        val fixture = PointsFixture(initialPoints = 999_999_999)
        repeat(3) { fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 999_999_999, day) }

        assertEquals(3_999_999_996L, fixture.balance())
    }

    @Test
    fun aNewAccountWithNoRecordHasTheInitialPointsAsItsBalance() {
        assertEquals(1_234L, PointsFixture(initialPoints = 1_234).balance())
        assertEquals(0L, PointsFixture().balance())
    }

    @Test
    fun theRecordsOfAnotherPointsAccountDoNotChangeTheBalance() {
        val fixture = PointsFixture(initialPoints = 10)
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        fixture.points.add(other.id, PointsRecordType.INCREASE, 500, day)

        assertEquals(10L, fixture.balance())
        assertEquals(500L, fixture.points.balanceOf(other.id))
    }

    @Test
    fun theBalanceRuleOfASaveIgnoresTheRecordsOfAnotherPointsAccount() {
        val fixture = PointsFixture()
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        fixture.seed(PointsRecordType.INCREASE, 500, accountId = other.id)
        val increase = fixture.seed(PointsRecordType.INCREASE, 3)
        fixture.seed(PointsRecordType.DECREASE, 3)
        assertEquals(0L, fixture.balance())

        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1, day) })
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.update(fixture.account.id, increase.id, 1, increase.date) })
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.delete(fixture.account.id, increase.id) })
        assertEquals(0L, fixture.balance())
    }

    // ---- the save rule: the seven rows of the example table (balance -5 points) ----

    @Test
    fun row1AddingADecreaseOf1AtMinus5IsRefusedAndStoresNothing() {
        val fixture = PointsFixture()
        fixture.seed(PointsRecordType.DECREASE, 5)
        assertEquals(-5L, fixture.balance())

        assertEquals(
            DomainError.PointsBalanceBelowZero,
            errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1, day) },
        )

        assertEquals(-5L, fixture.balance())
        assertEquals(1, fixture.points.list(fixture.account.id).size)
    }

    @Test
    fun row2AddingAnIncreaseOf3AtMinus5GivesMinus2AndIsAllowed() {
        val fixture = PointsFixture()
        fixture.seed(PointsRecordType.DECREASE, 5)

        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 3, day)

        assertEquals(-2L, fixture.balance())
    }

    @Test
    fun row3ChangingADecreaseFrom4To1AtMinus5GivesMinus2AndIsAllowed() {
        val fixture = PointsFixture()
        val decrease = fixture.seed(PointsRecordType.DECREASE, 4)
        fixture.seed(PointsRecordType.DECREASE, 1)
        assertEquals(-5L, fixture.balance())

        fixture.points.update(fixture.account.id, decrease.id, 1, decrease.date)

        assertEquals(-2L, fixture.balance())
    }

    @Test
    fun row4ChangingOnlyTheNoteOrTheDateAtMinus5KeepsMinus5AndIsAllowed() {
        val fixture = PointsFixture()
        val decrease = fixture.seed(PointsRecordType.DECREASE, 5)

        fixture.points.update(fixture.account.id, decrease.id, 5, CalendarDate(2026, 12, 25), "新備註")

        assertEquals(-5L, fixture.balance())
        assertEquals("新備註", fixture.recordRepository.get(decrease.id)!!.note)
        assertEquals(CalendarDate(2026, 12, 25), fixture.recordRepository.get(decrease.id)!!.date)
    }

    @Test
    fun row5ChangingAnIncreaseFrom10To2AtMinus5GivesMinus13AndIsRefused() {
        val fixture = PointsFixture()
        val increase = fixture.seed(PointsRecordType.INCREASE, 10)
        fixture.seed(PointsRecordType.DECREASE, 15)
        assertEquals(-5L, fixture.balance())

        assertEquals(
            DomainError.PointsBalanceBelowZero,
            errorOf { fixture.points.update(fixture.account.id, increase.id, 2, increase.date) },
        )

        assertEquals(-5L, fixture.balance())
        assertEquals(10L, fixture.recordRepository.get(increase.id)!!.points)
    }

    @Test
    fun row6DeletingAnIncreaseOf3AtMinus5GivesMinus8AndIsRefused() {
        val fixture = PointsFixture()
        val increase = fixture.seed(PointsRecordType.INCREASE, 3)
        fixture.seed(PointsRecordType.DECREASE, 8)
        assertEquals(-5L, fixture.balance())

        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.delete(fixture.account.id, increase.id) })

        assertEquals(-5L, fixture.balance())
        assertEquals(increase, fixture.recordRepository.get(increase.id))
    }

    @Test
    fun row7DeletingADecreaseOf3AtMinus5GivesMinus2AndIsAllowed() {
        val fixture = PointsFixture()
        val decrease = fixture.seed(PointsRecordType.DECREASE, 3)
        fixture.seed(PointsRecordType.DECREASE, 2)
        assertEquals(-5L, fixture.balance())

        fixture.points.delete(fixture.account.id, decrease.id)

        assertEquals(-2L, fixture.balance())
        assertNull(fixture.recordRepository.get(decrease.id))
    }

    // ---- the save rule: the edges of "lower than before and lower than 0" ----

    @Test
    fun aDecreaseThatLeavesTheBalanceAtExactlyZeroIsAllowedAndOnePointMoreIsRefused() {
        val fixture = PointsFixture(initialPoints = 10)

        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 10, day)
        assertEquals(0L, fixture.balance())
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1, day) })
        assertEquals(0L, fixture.balance())
    }

    @Test
    fun aDecreaseOfTheWholeBalanceIsAllowedAndOneOverTheBalanceIsRefused() {
        val fixture = PointsFixture(initialPoints = 1_000)

        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1_001, day) })
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1_000, day)

        assertEquals(0L, fixture.balance())
    }

    @Test
    fun aSaveThatLowersTheBalanceButKeepsItAtOrAboveZeroIsAllowed() {
        val fixture = PointsFixture(initialPoints = 10)
        val increase = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 20, day)

        fixture.points.update(fixture.account.id, increase.id, 5, day)
        assertEquals(15L, fixture.balance())
        fixture.points.delete(fixture.account.id, increase.id)

        assertEquals(10L, fixture.balance())
    }

    @Test
    fun aBalanceBelowZeroThatStaysEqualCanBeSavedAgainWithADecreaseOfTheSameSizeEditedToItself() {
        val fixture = PointsFixture()
        val decrease = fixture.seed(PointsRecordType.DECREASE, 5)

        fixture.points.update(fixture.account.id, decrease.id, 5, day)

        assertEquals(-5L, fixture.balance())
    }

    @Test
    fun anEditThatRaisesAnIncreaseIsAlwaysAllowed() {
        val fixture = PointsFixture()
        val increase = fixture.seed(PointsRecordType.INCREASE, 1)
        fixture.seed(PointsRecordType.DECREASE, 6)

        fixture.points.update(fixture.account.id, increase.id, 4, day)

        assertEquals(-2L, fixture.balance())
    }

    @Test
    fun anEditThatRaisesADecreaseIsRefusedWhenItLowersTheBalanceBelowZero() {
        val fixture = PointsFixture(initialPoints = 10)
        val decrease = fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 4, day)

        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.update(fixture.account.id, decrease.id, 11, day) })
        fixture.points.update(fixture.account.id, decrease.id, 10, day)

        assertEquals(0L, fixture.balance())
    }

    // ---- a card reward is not a manual record ----

    @Test
    fun aCardRewardCountsInTheBalanceRuleOfAnEditAndADeleteOfAManualRecord() {
        val fixture = PointsFixture()
        fixture.seed(PointsRecordType.INCREASE, 10, origin = PointsRecordOrigin.CARD_REWARD)
        val increase = fixture.seed(PointsRecordType.INCREASE, 4)
        val decrease = fixture.seed(PointsRecordType.DECREASE, 5)
        assertEquals(9L, fixture.balance())

        fixture.points.update(fixture.account.id, decrease.id, 10, decrease.date)
        assertEquals(4L, fixture.balance())
        fixture.points.delete(fixture.account.id, increase.id)

        assertEquals(0L, fixture.balance())
    }

    @Test
    fun aCardRewardRecordCannotBeEditedOrDeletedByTheUser() {
        val fixture = PointsFixture(initialPoints = 100)
        val reward = fixture.seed(PointsRecordType.INCREASE, 20, origin = PointsRecordOrigin.CARD_REWARD, note = "信用卡回饋")

        assertEquals(DomainError.PointsRecordNotManual, errorOf { fixture.points.update(fixture.account.id, reward.id, 1, day) })
        assertEquals(DomainError.PointsRecordNotManual, errorOf { fixture.points.delete(fixture.account.id, reward.id) })

        assertEquals(reward, fixture.recordRepository.get(reward.id))
        assertEquals(120L, fixture.balance())
    }

    @Test
    fun aCardRewardRecordShowsInTheListNextToTheManualRecords() {
        val fixture = PointsFixture()
        val reward = fixture.seed(PointsRecordType.INCREASE, 20, origin = PointsRecordOrigin.CARD_REWARD, date = CalendarDate(2026, 11, 2))
        val manual = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 5, CalendarDate(2026, 11, 1))

        assertEquals(listOf(reward.id, manual.id), fixture.points.list(fixture.account.id).map { it.id })
    }

    // ---- the archived account ----

    @Test
    fun anArchivedPointsAccountRefusesAddEditAndDeleteOfManualRecordsAndKeepsItsRecords() {
        val fixture = PointsFixture(initialPoints = 100)
        val manual = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 5, day)
        fixture.accounts.archive(fixture.account.id)

        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day) })
        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.update(fixture.account.id, manual.id, 9, day) })
        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.delete(fixture.account.id, manual.id) })

        assertEquals(listOf(manual), fixture.points.list(fixture.account.id))
        assertEquals(105L, fixture.balance())
    }

    @Test
    fun anArchivedPointsAccountCannotBeEditedAndKeepsItsInitialPoints() {
        val fixture = PointsFixture(initialPoints = 100)
        fixture.accounts.archive(fixture.account.id)

        assertEquals(DomainError.AccountArchived, errorOf { fixture.accounts.update(fixture.account.id, "新名", 0, pointsUnit = "點", initialPoints = 500) })

        assertEquals(100L, fixture.accounts.get(fixture.account.id)!!.initialPoints)
    }

    @Test
    fun aRestoredPointsAccountAcceptsManualRecordsAgain() {
        val fixture = PointsFixture(initialPoints = 100)
        fixture.accounts.archive(fixture.account.id)
        fixture.accounts.unarchive(fixture.account.id)

        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 5, day)

        assertEquals(105L, fixture.balance())
    }

    @Test
    fun archiveAndRestoreKeepTheRecordsAndTheBalance() {
        val fixture = PointsFixture(initialPoints = 100)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 40, day)

        fixture.accounts.archive(fixture.account.id)
        assertEquals(60L, fixture.balance())
        fixture.accounts.unarchive(fixture.account.id)

        assertEquals(60L, fixture.balance())
        assertEquals(1, fixture.points.list(fixture.account.id).size)
    }

    // ---- the order of the checks ----

    @Test
    fun anAccountThatDoesNotExistIsReportedBeforeEveryOtherCheck() {
        val fixture = PointsFixture()

        assertEquals(DomainError.AccountNotFound, errorOf { fixture.points.add("account-99", PointsRecordType.INCREASE, 0, day) })
        assertEquals(DomainError.AccountNotFound, errorOf { fixture.points.update("account-99", "x", 0, day) })
        assertEquals(DomainError.AccountNotFound, errorOf { fixture.points.delete("account-99", "x") })
        assertEquals(DomainError.AccountNotFound, errorOf { fixture.points.list("account-99") })
        assertEquals(DomainError.AccountNotFound, errorOf { fixture.points.balanceOf("account-99") })
    }

    @Test
    fun anAccountThatIsNotAPointsAccountIsRefusedBeforeEveryOtherCheck() {
        val fixture = PointsFixture()
        val cash = fixture.accounts.create("現金", AccountType.CASH, 0)
        fixture.accounts.archive(cash.id)

        assertEquals(DomainError.PointsAccountRequired, errorOf { fixture.points.add(cash.id, PointsRecordType.INCREASE, 0, day) })
        assertEquals(DomainError.PointsAccountRequired, errorOf { fixture.points.update(cash.id, "x", 0, day) })
        assertEquals(DomainError.PointsAccountRequired, errorOf { fixture.points.delete(cash.id, "x") })
        assertEquals(DomainError.PointsAccountRequired, errorOf { fixture.points.list(cash.id) })
    }

    @Test
    fun theArchivedStateIsReportedBeforeAMissingRecordAndBeforeTheFieldChecks() {
        val fixture = PointsFixture(initialPoints = 100)
        fixture.accounts.archive(fixture.account.id)

        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 0, day, "字".repeat(101)) })
        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.update(fixture.account.id, "no-such-record", 0, day) })
        assertEquals(DomainError.AccountArchived, errorOf { fixture.points.delete(fixture.account.id, "no-such-record") })
    }

    @Test
    fun aMissingRecordIsReportedBeforeTheFieldChecksAndBeforeTheBalanceRule() {
        val fixture = PointsFixture()

        assertEquals(DomainError.PointsRecordNotFound, errorOf { fixture.points.update(fixture.account.id, "no-such-record", 0, day) })
        assertEquals(DomainError.PointsRecordNotFound, errorOf { fixture.points.update(fixture.account.id, "no-such-record", 5, day) })
        assertEquals(DomainError.PointsRecordNotFound, errorOf { fixture.points.delete(fixture.account.id, "no-such-record") })
    }

    @Test
    fun aRecordOfAnotherAccountCountsAsMissing() {
        val fixture = PointsFixture(initialPoints = 100)
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val foreign = fixture.points.add(other.id, PointsRecordType.INCREASE, 5, day)

        assertEquals(DomainError.PointsRecordNotFound, errorOf { fixture.points.update(fixture.account.id, foreign.id, 1, day) })
        assertEquals(DomainError.PointsRecordNotFound, errorOf { fixture.points.delete(fixture.account.id, foreign.id) })
        assertEquals(foreign, fixture.recordRepository.get(foreign.id))
    }

    @Test
    fun aRecordThatIsNotManualIsReportedAfterTheMissingCheckAndBeforeTheFieldChecks() {
        val fixture = PointsFixture(initialPoints = 100)
        val reward = fixture.seed(PointsRecordType.INCREASE, 20, origin = PointsRecordOrigin.CARD_REWARD)

        assertEquals(DomainError.PointsRecordNotManual, errorOf { fixture.points.update(fixture.account.id, reward.id, 0, day, "字".repeat(101)) })
    }

    @Test
    fun theFieldChecksComeBeforeTheBalanceRule() {
        val fixture = PointsFixture(initialPoints = 5)

        // Both the points range and the balance rule are broken; the points range is reported.
        assertEquals(DomainError.PointsOutOfRange, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1_000_000_000, day) })
        // The note and the balance rule are broken; the note is reported.
        assertEquals(DomainError.NoteTooLong, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 6, day, "字".repeat(101)) })
        // The points range comes before the note.
        assertEquals(DomainError.PointsOutOfRange, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 0, day, "字".repeat(101)) })
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 6, day) })
    }

    // ---- the list order and the save time ----

    @Test
    fun theListIsSortedByDateDescendingThenBySaveTimeDescending() {
        val fixture = PointsFixture()
        val older = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, CalendarDate(2026, 11, 1))
        fixture.now = 2_000
        val sameDayFirst = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 2, CalendarDate(2026, 11, 5))
        fixture.now = 3_000
        val sameDayLater = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 3, CalendarDate(2026, 11, 5))
        fixture.now = 4_000
        val newest = fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 1, CalendarDate(2026, 12, 1))

        assertEquals(listOf(newest.id, sameDayLater.id, sameDayFirst.id, older.id), fixture.points.list(fixture.account.id).map { it.id })
    }

    @Test
    fun anEditGivesTheRecordANewerSaveTimeAndMovesItAheadOfAnEqualDate() {
        val fixture = PointsFixture(initialPoints = 100)
        val first = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)
        fixture.now = 2_000
        val second = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 2, day)
        fixture.now = 3_000

        val edited = fixture.points.update(fixture.account.id, first.id, 9, day)

        assertTrue(edited.savedAt > second.savedAt)
        assertEquals(listOf(first.id, second.id), fixture.points.list(fixture.account.id).map { it.id })
    }

    @Test
    fun eachSaveGetsASaveTimeLaterThanEveryStoredOneAlsoWhenTheClockStandsStillOrGoesBack() {
        val fixture = PointsFixture()
        val a = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)
        val b = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)
        fixture.now = 10
        val c = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)

        assertTrue(a.savedAt < b.savedAt)
        assertTrue(b.savedAt < c.savedAt)
        assertEquals(listOf(c.id, b.id, a.id), fixture.points.list(fixture.account.id).map { it.id })
    }

    @Test
    fun theRecordsOfOneAccountAreListedWithoutTheRecordsOfAnotherAccount() {
        val fixture = PointsFixture()
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        val mine = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)
        fixture.points.add(other.id, PointsRecordType.INCREASE, 2, day)

        assertEquals(listOf(mine.id), fixture.points.list(fixture.account.id).map { it.id })
    }

    @Test
    fun theIdsOfNewRecordsAreUniqueAlsoNextToStoredRecords() {
        val fixture = PointsFixture()
        val seeded = fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 1, day)

        val again = PointsService(fixture.recordRepository, fixture.accountRepository, clock = { 5_000 })
            .add(fixture.account.id, PointsRecordType.INCREASE, 1, day)

        assertTrue(again.id != seeded.id)
        assertEquals(2, fixture.recordRepository.getAll().size)
    }
}
