package com.accountingapp.domain

import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryServiceTest {
    private val service = CategoryService(InMemoryCategoryRepository())

    @Test
    fun addedCategoryIsEnabledWithTrimmedName() {
        val category = service.add(CategoryType.EXPENSE, " 餐飲 ")

        assertEquals("餐飲", category.name)
        assertEquals(CategoryType.EXPENSE, category.type)
        assertTrue(category.enabled)
        assertEquals(category, service.get(category.id))
    }

    @Test
    fun nameIsRequiredAndAtMostTwentyCharacters() {
        assertEquals(DomainError.NameRequired, assertFailsWith<DomainException> { service.add(CategoryType.INCOME, "  ") }.error)
        assertEquals(DomainError.NameTooLong, assertFailsWith<DomainException> { service.add(CategoryType.INCOME, "x".repeat(21)) }.error)
    }

    @Test
    fun duplicateNameInSameTypeIsRejectedIncludingDisabledAndIgnoringCase() {
        val food = service.add(CategoryType.EXPENSE, "Food")
        service.disable(food.id)

        val error = assertFailsWith<DomainException> { service.add(CategoryType.EXPENSE, " food") }

        assertEquals(DomainError.DuplicateName, error.error)
    }

    @Test
    fun incomeAndExpenseMayShareTheSameName() {
        service.add(CategoryType.EXPENSE, "其他")

        val income = service.add(CategoryType.INCOME, "其他")

        assertEquals("其他", income.name)
    }

    @Test
    fun renameChangesNameAndChecksDuplicatesWithOtherCategories() {
        val food = service.add(CategoryType.EXPENSE, "餐飲")
        service.add(CategoryType.EXPENSE, "交通")

        assertEquals("吃飯", service.rename(food.id, "吃飯").name)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.rename(food.id, "交通") }.error)
        assertEquals("吃飯", service.get(food.id)?.name)
    }

    @Test
    fun disabledCategoryCanBeRenamedAndStaysDisabled() {
        val food = service.add(CategoryType.EXPENSE, "餐飲")
        service.disable(food.id)

        val renamed = service.rename(food.id, "外食")

        assertEquals("外食", renamed.name)
        assertFalse(renamed.enabled)
    }

    @Test
    fun disableAndEnableFollowTheStateRules() {
        val food = service.add(CategoryType.EXPENSE, "餐飲")

        assertFalse(service.disable(food.id).enabled)
        assertEquals(DomainError.CategoryDisabled, assertFailsWith<DomainException> { service.disable(food.id) }.error)
        assertTrue(service.enable(food.id).enabled)
        assertEquals(DomainError.CategoryNotDisabled, assertFailsWith<DomainException> { service.enable(food.id) }.error)
        assertEquals(DomainError.CategoryNotFound, assertFailsWith<DomainException> { service.rename("missing", "x") }.error)
    }

    @Test
    fun listShowsOneTypeEnabledFirstThenByCreationOrder() {
        val a = service.add(CategoryType.EXPENSE, "A")
        service.add(CategoryType.EXPENSE, "B")
        service.add(CategoryType.INCOME, "薪資")
        service.add(CategoryType.EXPENSE, "C")
        service.disable(a.id)

        assertEquals(listOf("B", "C", "A"), service.list(CategoryType.EXPENSE).map { it.name })
        assertEquals(listOf("薪資"), service.list(CategoryType.INCOME).map { it.name })
    }

    @Test
    fun defaultCategoriesAreSeededOnlyWhenNoCategoryExists() {
        service.seedDefaultsIfEmpty()
        service.seedDefaultsIfEmpty()

        assertEquals(listOf("餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他"), service.list(CategoryType.EXPENSE).map { it.name })
        assertEquals(listOf("薪資", "獎金", "利息", "其他"), service.list(CategoryType.INCOME).map { it.name })
    }

    @Test
    fun failingBeforeEnableHookStopsTheEnable() {
        val repository = InMemoryCategoryRepository()
        val seed = CategoryService(repository).add(CategoryType.EXPENSE, "餐飲").also { CategoryService(repository).disable(it.id) }
        val failing = CategoryService(repository, beforeEnable = { throw IllegalStateException("write failed") })

        assertFailsWith<IllegalStateException> { failing.enable(seed.id) }

        assertEquals(false, repository.get(seed.id)?.enabled)
    }

    @Test
    fun beforeEnableHookRunsOnlyAfterTheChecksPass() {
        val calls = mutableListOf<String>()
        val hooked = CategoryService(InMemoryCategoryRepository(), beforeEnable = { calls += it })
        val category = hooked.add(CategoryType.EXPENSE, "餐飲")

        assertFailsWith<DomainException> { hooked.enable(category.id) }
        assertFailsWith<DomainException> { hooked.enable("missing") }
        assertEquals(emptyList(), calls)
        hooked.disable(category.id)
        hooked.enable(category.id)
        assertEquals(listOf(category.id), calls)
    }
}
