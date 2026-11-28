package com.accountingapp.domain.category

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.fail

/**
 * Categories cannot be deleted and their type cannot change. A fixed category (see [FixedCategories]) is always
 * enabled; its rename, disable, and enable are refused here, whoever calls.
 */
class CategoryService(
    private val repository: CategoryRepository,
    private val newId: () -> String = SequentialIds("category") { repository.getAll().map { it.id } },
    /** Called with the category id after an enable is checked and before it is saved. A failure stops the enable. */
    private val beforeEnable: (categoryId: String) -> Unit = {},
) {
    fun get(id: String): Category? = repository.get(id)

    /**
     * Categories of one type: enabled first, then disabled. Inside each group the fixed categories come first in the
     * order of [FixedCategories.ALL], then the others by creation order.
     */
    fun list(type: CategoryType): List<Category> =
        repository.getAll()
            .filter { it.type == type }
            .sortedWith(
                compareBy<Category> { !it.enabled }
                    .thenBy { FixedCategories.rankOf(it) ?: Int.MAX_VALUE }
                    .thenBy { it.createdOrder },
            )

    fun add(type: CategoryType, name: String): Category {
        val category = Category(
            id = newId(),
            type = type,
            name = uniqueName(type, name, exceptId = null),
            createdOrder = nextCreatedOrder(),
        )
        repository.save(category)
        return category
    }

    /** A disabled category can be renamed; it stays disabled. */
    fun rename(id: String, name: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
        if (current.fixed) fail(DomainError.CategoryFixed)
        return current.copy(name = uniqueName(current.type, name, exceptId = id)).also(repository::save)
    }

    fun disable(id: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
        if (current.fixed) fail(DomainError.CategoryFixed)
        if (!current.enabled) fail(DomainError.CategoryDisabled)
        return current.copy(enabled = false).also(repository::save)
    }

    fun enable(id: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
        if (current.fixed) fail(DomainError.CategoryFixed)
        if (current.enabled) fail(DomainError.CategoryNotDisabled)
        beforeEnable(id)
        return current.copy(enabled = true).also(repository::save)
    }

    /** Adds the starting categories when the app has no category yet. */
    fun seedDefaultsIfEmpty() {
        if (repository.getAll().isNotEmpty()) return
        DEFAULT_EXPENSE.forEach { add(CategoryType.EXPENSE, it) }
        DEFAULT_INCOME.forEach { add(CategoryType.INCOME, it) }
    }

    /**
     * Makes the four fixed categories exist. A category of the same name (trimmed, English letters in any case) and the
     * same type becomes the fixed category: it keeps its id, its creation order, and everything that refers to it, and a
     * disabled one becomes enabled (the enable hook runs for it, as for any enable). A missing one is added. Nothing
     * changes when they all exist already, so the app calls this each time it opens the database.
     */
    fun ensureFixedCategories() {
        for (fixed in FixedCategories.ALL) {
            val existing = repository.getAll()
                .filter { it.type == fixed.type && Names.sameName(it.name, fixed.name) }
                .minByOrNull { it.createdOrder }
            if (existing == null) {
                repository.save(
                    Category(
                        id = newId(),
                        type = fixed.type,
                        name = fixed.name,
                        createdOrder = nextCreatedOrder(),
                        fixed = true,
                    ),
                )
            } else if (!existing.fixed || !existing.enabled || existing.name != fixed.name) {
                if (!existing.enabled) beforeEnable(existing.id)
                repository.save(existing.copy(name = fixed.name, enabled = true, fixed = true))
            }
        }
    }

    private fun nextCreatedOrder(): Long = (repository.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1

    /** A name is taken by any category of the type (a disabled or a fixed one too) and by a fixed name of the type. */
    private fun uniqueName(type: CategoryType, raw: String, exceptId: String?): String {
        val name = Names.normalize(raw)
        val taken = repository.getAll().any { it.type == type && it.id != exceptId && Names.sameName(it.name, name) } ||
            FixedCategories.ALL.any { it.type == type && Names.sameName(it.name, name) }
        if (taken) fail(DomainError.DuplicateName)
        return name
    }

    companion object {
        val DEFAULT_EXPENSE = listOf("餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他")
        val DEFAULT_INCOME = listOf("薪資", "獎金", "利息", "其他")
    }
}
