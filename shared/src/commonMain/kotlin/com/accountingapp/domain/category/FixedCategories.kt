package com.accountingapp.domain.category

import com.accountingapp.domain.Names

/** A category that the app provides: its name and its type never change. */
data class FixedCategory(val type: CategoryType, val name: String)

object FixedCategories {
    const val FEE = "手續費"
    const val CARD_REWARD = "信用卡回饋"
    const val RECONCILIATION_ADJUSTMENT = "對帳調整"

    /** The fixed categories in the order that a list shows them: 手續費, 信用卡回饋, 對帳調整 (expense), 對帳調整 (income). */
    val ALL: List<FixedCategory> = listOf(
        FixedCategory(CategoryType.EXPENSE, FEE),
        FixedCategory(CategoryType.INCOME, CARD_REWARD),
        FixedCategory(CategoryType.EXPENSE, RECONCILIATION_ADJUSTMENT),
        FixedCategory(CategoryType.INCOME, RECONCILIATION_ADJUSTMENT),
    )

    /** True when [name] (trimmed, ignoring letter case) is a fixed name of [type]. */
    fun isFixedName(type: CategoryType, name: String): Boolean =
        ALL.any { it.type == type && Names.sameName(it.name, name) }

    /** The fixed category of [type] and [name] among [categories], or null when it is not there. */
    fun find(categories: Collection<Category>, type: CategoryType, name: String): Category? =
        categories.firstOrNull { it.fixed && it.type == type && it.name == name }

    /** The place of a category in the fixed order, or null for an ordinary category. */
    internal fun rankOf(category: Category): Int? =
        if (!category.fixed) null else ALL.indexOfFirst { it.type == category.type && it.name == category.name }.takeIf { it >= 0 }
}
