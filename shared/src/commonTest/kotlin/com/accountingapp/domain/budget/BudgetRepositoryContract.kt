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
