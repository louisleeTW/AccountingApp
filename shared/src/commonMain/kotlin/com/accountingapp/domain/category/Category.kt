package com.accountingapp.domain.category

enum class CategoryType { EXPENSE, INCOME }

data class Category(
    val id: String,
    val type: CategoryType,
    val name: String,
    val enabled: Boolean = true,
    /** Creation order. Lists sort by it. */
    val createdOrder: Long,
)
