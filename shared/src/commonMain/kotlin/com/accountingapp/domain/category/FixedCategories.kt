package com.accountingapp.domain.category

import com.accountingapp.domain.Names

/** A category that the app provides: its name and its type never change. */
data class FixedCategory(val type: CategoryType, val name: String)

object FixedCategories {
    /** The fixed categories in the order that a list shows them: 手續費, 信用卡回饋, 對帳調整 (expense), 對帳調整 (income). */
    val ALL: List<FixedCategory> = listOf(
        FixedCategory(CategoryType.EXPENSE, "手續費"),
        FixedCategory(CategoryType.INCOME, "信用卡回饋"),
        FixedCategory(CategoryType.EXPENSE, "對帳調整"),
        FixedCategory(CategoryType.INCOME, "對帳調整"),
    )

    /** True when [name] (trimmed, ignoring letter case) is a fixed name of [type]. */
    fun isFixedName(type: CategoryType, name: String): Boolean =
        ALL.any { it.type == type && Names.sameName(it.name, name) }

    /** The place of a category in the fixed order, or null for an ordinary category. */
    internal fun rankOf(category: Category): Int? =
        if (!category.fixed) null else ALL.indexOfFirst { it.type == category.type && it.name == category.name }.takeIf { it >= 0 }
}
