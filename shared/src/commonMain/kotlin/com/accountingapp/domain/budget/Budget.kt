package com.accountingapp.domain.budget

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.YearMonth

enum class BudgetKind { ACCOUNT, CATEGORY }

/** The account or the expense category that a budget belongs to. */
data class BudgetTarget(val kind: BudgetKind, val id: String) {
    companion object {
        fun account(id: String) = BudgetTarget(BudgetKind.ACCOUNT, id)
        fun category(id: String) = BudgetTarget(BudgetKind.CATEGORY, id)
    }
}

/** What one month holds for one target: its own amount, or its own "no limit" (不設限). */
sealed class BudgetSetting {
    /** Whole New Taiwan dollars, 1 to 999,999,999. */
    data class Amount(val amount: Long) : BudgetSetting() {
        init {
            require(amount in 1..Amounts.MAX_INPUT) { "Budget amount must be 1 to ${Amounts.MAX_INPUT}: $amount" }
        }
    }

    data object Unlimited : BudgetSetting()
}

/** One row of the budget page: the budget in effect, the used amount, and what is left. */
data class BudgetRow(val targetId: String, val name: String, val budget: Long?, val used: Long) {
    /** Budget minus used amount; negative when overspent; null when there is no limit. */
    val remaining: Long? get() = budget?.let { it - used }

    val overspent: Boolean get() = budget != null && used > budget
}

/** Both tables of the budget page for one month. */
data class BudgetRows(val accounts: List<BudgetRow>, val categories: List<BudgetRow>)

/** Stores the settings of each month. A month without a setting has no entry. */
interface BudgetRepository {
    fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting>

    /** The settings of every target of one kind that has any, by target id. One read for all targets. */
    fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>>

    fun save(target: BudgetTarget, month: YearMonth, setting: BudgetSetting)
}

class InMemoryBudgetRepository : BudgetRepository {
    private val settings = mutableMapOf<BudgetTarget, MutableMap<YearMonth, BudgetSetting>>()

    override fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting> =
        settings[target]?.toMap() ?: emptyMap()

    override fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>> =
        settings.filterKeys { it.kind == kind }.entries.associate { (target, months) -> target.id to months.toMap() }

    override fun save(target: BudgetTarget, month: YearMonth, setting: BudgetSetting) {
        settings.getOrPut(target) { mutableMapOf() }[month] = setting
    }
}
