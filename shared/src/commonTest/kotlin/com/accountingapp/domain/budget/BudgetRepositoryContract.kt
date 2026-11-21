package com.accountingapp.domain.budget

import com.accountingapp.domain.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/** Behavior that every [BudgetRepository] implementation must have. */
abstract class BudgetRepositoryContract {
    abstract fun newRepository(): BudgetRepository

    private val cash = BudgetTarget.account("account-1")

    @Test
    fun targetWithoutSettingsHasNone() {
        assertEquals(emptyMap(), newRepository().settingsOf(cash))
    }

    @Test
    fun savedAmountAndUnlimitedReadBackPerMonth() {
        val repository = newRepository()

        repository.save(cash, YearMonth(2026, 9), BudgetSetting.Amount(5_000))
        repository.save(cash, YearMonth(2027, 1), BudgetSetting.Unlimited)

        assertEquals(
            mapOf(
                YearMonth(2026, 9) to BudgetSetting.Amount(5_000),
                YearMonth(2027, 1) to BudgetSetting.Unlimited,
            ),
            repository.settingsOf(cash),
        )
    }

    @Test
    fun saveForTheSameMonthReplacesTheSetting() {
        val repository = newRepository()
        repository.save(cash, YearMonth(2026, 9), BudgetSetting.Amount(5_000))

        repository.save(cash, YearMonth(2026, 9), BudgetSetting.Unlimited)
        repository.save(cash, YearMonth(2026, 10), BudgetSetting.Amount(999_999_999))

        assertEquals(
            mapOf(
                YearMonth(2026, 9) to BudgetSetting.Unlimited,
                YearMonth(2026, 10) to BudgetSetting.Amount(999_999_999),
            ),
            repository.settingsOf(cash),
        )
    }

    @Test
    fun settingsOfAllGivesTheSettingsOfEveryTargetOfOneKindOnly() {
        val repository = newRepository()
        val bank = BudgetTarget.account("account-2")
        val food = BudgetTarget.category("category-1")
        repository.save(cash, YearMonth(2026, 9), BudgetSetting.Amount(100))
        repository.save(cash, YearMonth(2026, 10), BudgetSetting.Unlimited)
        repository.save(bank, YearMonth(2026, 9), BudgetSetting.Amount(200))
        repository.save(food, YearMonth(2026, 9), BudgetSetting.Amount(300))

        assertEquals(
            mapOf(
                "account-1" to mapOf(
                    YearMonth(2026, 9) to BudgetSetting.Amount(100),
                    YearMonth(2026, 10) to BudgetSetting.Unlimited,
                ),
                "account-2" to mapOf(YearMonth(2026, 9) to BudgetSetting.Amount(200)),
            ),
            repository.settingsOfAll(BudgetKind.ACCOUNT),
        )
        assertEquals(
            mapOf("category-1" to mapOf(YearMonth(2026, 9) to BudgetSetting.Amount(300))),
            repository.settingsOfAll(BudgetKind.CATEGORY),
        )
    }

    @Test
    fun settingsOfAllIsEmptyWhenNothingIsSaved() {
        assertEquals(emptyMap(), newRepository().settingsOfAll(BudgetKind.ACCOUNT))
    }

    @Test
    fun settingsOfAnAccountAndACategoryWithTheSameIdAreSeparate() {
        val repository = newRepository()
        val category = BudgetTarget.category("account-1")

        repository.save(cash, YearMonth(2026, 9), BudgetSetting.Amount(100))
        repository.save(category, YearMonth(2026, 9), BudgetSetting.Amount(200))

        assertEquals(mapOf(YearMonth(2026, 9) to BudgetSetting.Amount(100)), repository.settingsOf(cash))
        assertEquals(mapOf(YearMonth(2026, 9) to BudgetSetting.Amount(200)), repository.settingsOf(category))
        assertEquals(emptyMap(), repository.settingsOf(BudgetTarget.account("account-2")))
    }
}

class InMemoryBudgetRepositoryTest : BudgetRepositoryContract() {
    override fun newRepository() = InMemoryBudgetRepository()
}
