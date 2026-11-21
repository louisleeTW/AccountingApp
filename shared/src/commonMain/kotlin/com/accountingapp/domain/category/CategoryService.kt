package com.accountingapp.domain.category

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.fail

/** Categories cannot be deleted and their type cannot change. */
class CategoryService(
    private val repository: CategoryRepository,
    private val newId: () -> String = SequentialIds("category") { repository.getAll().map { it.id } },
    /** Called with the category id after an enable is checked and before it is saved. A failure stops the enable. */
    private val beforeEnable: (categoryId: String) -> Unit = {},
) {
    fun get(id: String): Category? = repository.get(id)

    /** Categories of one type: enabled first, then disabled; each group by creation order. */
    fun list(type: CategoryType): List<Category> =
        repository.getAll()
            .filter { it.type == type }
            .sortedWith(compareBy<Category> { !it.enabled }.thenBy { it.createdOrder })

    fun add(type: CategoryType, name: String): Category {
        val category = Category(
            id = newId(),
            type = type,
            name = uniqueName(type, name, exceptId = null),
            createdOrder = (repository.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1,
        )
        repository.save(category)
        return category
    }

    /** A disabled category can be renamed; it stays disabled. */
    fun rename(id: String, name: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
        return current.copy(name = uniqueName(current.type, name, exceptId = id)).also(repository::save)
    }

    fun disable(id: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
        if (!current.enabled) fail(DomainError.CategoryDisabled)
        return current.copy(enabled = false).also(repository::save)
    }

    fun enable(id: String): Category {
        val current = repository.get(id) ?: fail(DomainError.CategoryNotFound)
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

    private fun uniqueName(type: CategoryType, raw: String, exceptId: String?): String {
        val name = Names.normalize(raw)
        if (repository.getAll().any { it.type == type && it.id != exceptId && Names.sameName(it.name, name) }) {
            fail(DomainError.DuplicateName)
        }
        return name
    }

    companion object {
        val DEFAULT_EXPENSE = listOf("餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他")
        val DEFAULT_INCOME = listOf("薪資", "獎金", "利息", "其他")
    }
}
