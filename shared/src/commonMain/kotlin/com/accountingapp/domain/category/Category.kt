package com.accountingapp.domain.category

enum class CategoryType { EXPENSE, INCOME }

data class Category(
    val id: String,
    val type: CategoryType,
    val name: String,
    val enabled: Boolean = true,
    /** Creation order. Lists sort by it. */
    val createdOrder: Long,
    /** A fixed category (手續費, 信用卡回饋, 對帳調整): always enabled, and its name and state cannot change. */
    val fixed: Boolean = false,
)
