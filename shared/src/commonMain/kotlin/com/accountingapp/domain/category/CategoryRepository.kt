package com.accountingapp.domain.category

interface CategoryRepository {
    fun get(id: String): Category?
    fun getAll(): List<Category>
    fun save(category: Category)
}

class InMemoryCategoryRepository : CategoryRepository {
    private val categories = linkedMapOf<String, Category>()

    override fun get(id: String): Category? = categories[id]
    override fun getAll(): List<Category> = categories.values.toList()
    override fun save(category: Category) {
        categories[category.id] = category
    }
}
