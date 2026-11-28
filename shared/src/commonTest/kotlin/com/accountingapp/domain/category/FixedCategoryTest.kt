package com.accountingapp.domain.category

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The fixed categories 手續費, 信用卡回饋 and 對帳調整 (收支分類.md, section 固定分類). */
class FixedCategoryTest {
    private val repository = InMemoryCategoryRepository()
    private val enabledIds = mutableListOf<String>()
    private val service = CategoryService(repository, beforeEnable = { enabledIds += it })

    private fun names(type: CategoryType) = service.list(type).map { it.name }

    @Test
    fun theFourFixedCategoriesAreTheSpecifiedNamesAndTypes() {
        assertEquals(
            listOf(
                FixedCategory(CategoryType.EXPENSE, "手續費"),
                FixedCategory(CategoryType.INCOME, "信用卡回饋"),
                FixedCategory(CategoryType.EXPENSE, "對帳調整"),
                FixedCategory(CategoryType.INCOME, "對帳調整"),
            ),
            FixedCategories.ALL,
        )
    }

    @Test
    fun ensureAddsTheFourFixedCategoriesAsEnabledAndFixed() {
        service.ensureFixedCategories()

        val all = repository.getAll()
        assertEquals(4, all.size)
        assertTrue(all.all { it.enabled && it.fixed })
        assertEquals(listOf("手續費", "對帳調整"), names(CategoryType.EXPENSE))
        assertEquals(listOf("信用卡回饋", "對帳調整"), names(CategoryType.INCOME))
        assertEquals(setOf("手續費" to CategoryType.EXPENSE, "信用卡回饋" to CategoryType.INCOME, "對帳調整" to CategoryType.EXPENSE, "對帳調整" to CategoryType.INCOME), all.map { it.name to it.type }.toSet())
    }

    @Test
    fun ensureTwiceAddsNothingNew() {
        service.ensureFixedCategories()
        val first = repository.getAll()

        service.ensureFixedCategories()

        assertEquals(first, repository.getAll())
    }

    @Test
    fun aNewInstallListsTheFixedCategoriesBeforeTheInitialCategories() {
        service.seedDefaultsIfEmpty()
        service.ensureFixedCategories()

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他"), names(CategoryType.EXPENSE))
        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "獎金", "利息", "其他"), names(CategoryType.INCOME))
    }

    @Test
    fun theInitialCategoriesOfAFirstLaunchStayAsTheyAreAndHoldNoFixedMark() {
        service.seedDefaultsIfEmpty()

        assertEquals(11, repository.getAll().size)
        assertTrue(repository.getAll().none { it.fixed })
    }

    @Test
    fun anExistingCategoryOfTheSameNameAndTypeBecomesTheFixedCategoryAndKeepsItsId() {
        val own = Category("category-3", CategoryType.EXPENSE, "手續費", createdOrder = 3).also(repository::save)

        service.ensureFixedCategories()

        assertEquals(own.copy(fixed = true), service.get(own.id))
        assertEquals(1, repository.getAll().count { it.type == CategoryType.EXPENSE && it.name == "手續費" })
    }

    @Test
    fun anExistingCategoryWithSpacesAroundTheNameBecomesTheFixedCategoryWithTheCleanName() {
        repository.save(Category("category-7", CategoryType.EXPENSE, " 手續費 ", createdOrder = 7))

        service.ensureFixedCategories()

        assertEquals(Category("category-7", CategoryType.EXPENSE, "手續費", enabled = true, createdOrder = 7, fixed = true), service.get("category-7"))
        assertEquals(listOf("手續費", "對帳調整"), names(CategoryType.EXPENSE))
    }

    @Test
    fun aDisabledCategoryOfTheSameNameAndTypeBecomesEnabledAndTheEnableHookRunsForIt() {
        val own = Category("category-3", CategoryType.INCOME, "信用卡回饋", enabled = false, createdOrder = 3).also(repository::save)

        service.ensureFixedCategories()

        assertTrue(service.get(own.id)!!.enabled)
        assertTrue(service.get(own.id)!!.fixed)
        assertEquals(listOf(own.id), enabledIds)
        assertEquals(1, repository.getAll().count { it.name == "信用卡回饋" })
    }

    @Test
    fun theEnableHookDoesNotRunForACategoryThatWasEnabledAlready() {
        repository.save(Category("category-3", CategoryType.EXPENSE, "手續費", createdOrder = 3))

        service.ensureFixedCategories()

        assertEquals(emptyList(), enabledIds)
    }

    @Test
    fun aCategoryOfTheSameNameButAnotherTypeStaysOrdinaryAndTheFixedOneIsAdded() {
        val income = Category("category-3", CategoryType.INCOME, "手續費", createdOrder = 3).also(repository::save)

        service.ensureFixedCategories()

        assertFalse(service.get(income.id)!!.fixed)
        assertEquals(listOf("手續費"), names(CategoryType.INCOME).filter { it == "手續費" })
        assertEquals(listOf("信用卡回饋", "對帳調整", "手續費"), names(CategoryType.INCOME))
        assertEquals(listOf("手續費", "對帳調整"), names(CategoryType.EXPENSE))
    }

    @Test
    fun theNewFixedCategoriesGetCreationOrdersAfterTheExistingOnes() {
        val own = service.add(CategoryType.EXPENSE, "餐飲")

        service.ensureFixedCategories()

        val orders = repository.getAll().filter { it.fixed }.map { it.createdOrder }
        assertTrue(orders.all { it > own.createdOrder })
        assertEquals(orders.size, orders.toSet().size)
    }

    @Test
    fun fixedCategoriesGetIdsThatDoNotClashWithOrdinaryCategories() {
        service.ensureFixedCategories()

        val added = service.add(CategoryType.EXPENSE, "寵物")

        assertEquals(5, repository.getAll().map { it.id }.toSet().size)
        assertFalse(repository.getAll().filter { it.fixed }.any { it.id == added.id })
    }

    @Test
    fun renameOfAFixedCategoryIsRefusedAndNothingChanges() {
        service.ensureFixedCategories()
        val fixed = service.list(CategoryType.EXPENSE).first()

        val error = assertFailsWith<DomainException> { service.rename(fixed.id, "別名") }

        assertEquals(DomainError.CategoryFixed, error.error)
        assertEquals(fixed, service.get(fixed.id))
    }

    @Test
    fun renameOfAFixedCategoryToItsOwnNameIsAlsoRefused() {
        service.ensureFixedCategories()
        val fixed = service.list(CategoryType.EXPENSE).first()

        assertEquals(DomainError.CategoryFixed, assertFailsWith<DomainException> { service.rename(fixed.id, fixed.name) }.error)
    }

    @Test
    fun disableOfEachFixedCategoryIsRefusedAndTheCategoryStaysEnabled() {
        service.ensureFixedCategories()

        repository.getAll().forEach { fixed ->
            assertEquals(DomainError.CategoryFixed, assertFailsWith<DomainException> { service.disable(fixed.id) }.error)
            assertTrue(service.get(fixed.id)!!.enabled)
        }
    }

    @Test
    fun enableOfEachFixedCategoryIsRefusedWithTheFixedErrorAndTheHookDoesNotRun() {
        service.ensureFixedCategories()

        repository.getAll().forEach { fixed ->
            assertEquals(DomainError.CategoryFixed, assertFailsWith<DomainException> { service.enable(fixed.id) }.error)
        }
        assertEquals(emptyList(), enabledIds)
    }

    @Test
    fun aMissingCategoryIsReportedBeforeTheFixedCheck() {
        assertEquals(DomainError.CategoryNotFound, assertFailsWith<DomainException> { service.rename("missing", "x") }.error)
        assertEquals(DomainError.CategoryNotFound, assertFailsWith<DomainException> { service.disable("missing") }.error)
        assertEquals(DomainError.CategoryNotFound, assertFailsWith<DomainException> { service.enable("missing") }.error)
    }

    @Test
    fun theFixedCheckComesBeforeTheStateCheckEvenForAFixedRowThatIsDisabled() {
        repository.save(Category("category-1", CategoryType.EXPENSE, "手續費", enabled = false, createdOrder = 1, fixed = true))

        assertEquals(DomainError.CategoryFixed, assertFailsWith<DomainException> { service.disable("category-1") }.error)
        assertEquals(DomainError.CategoryFixed, assertFailsWith<DomainException> { service.enable("category-1") }.error)
        assertEquals(emptyList(), enabledIds)
    }

    @Test
    fun aFixedNameIsRecognisedForItsOwnTypeOnlyIgnoringSpacesAndLetterCase() {
        assertTrue(FixedCategories.isFixedName(CategoryType.EXPENSE, "手續費"))
        assertTrue(FixedCategories.isFixedName(CategoryType.EXPENSE, " 對帳調整 "))
        assertTrue(FixedCategories.isFixedName(CategoryType.INCOME, "信用卡回饋"))
        assertFalse(FixedCategories.isFixedName(CategoryType.INCOME, "手續費"))
        assertFalse(FixedCategories.isFixedName(CategoryType.EXPENSE, "信用卡回饋"))
        assertFalse(FixedCategories.isFixedName(CategoryType.EXPENSE, "餐飲"))
    }

    @Test
    fun addingAnExpenseCategoryNamedLikeAFixedExpenseCategoryIsADuplicateEvenWithSpaces() {
        service.ensureFixedCategories()

        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.EXPENSE, "手續費") }.error)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.EXPENSE, "手續費 ") }.error)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.EXPENSE, "對帳調整") }.error)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.INCOME, "信用卡回饋") }.error)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.INCOME, " 對帳調整") }.error)
    }

    @Test
    fun theFixedNamesAreReservedEvenBeforeTheFixedCategoriesAreAdded() {
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.EXPENSE, "手續費") }.error)
        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.add(CategoryType.INCOME, "對帳調整") }.error)
        assertEquals(emptyList(), repository.getAll())
    }

    @Test
    fun addingAnIncomeCategoryNamedLikeAFixedExpenseCategoryWorks() {
        service.ensureFixedCategories()

        val income = service.add(CategoryType.INCOME, "手續費")
        val expense = service.add(CategoryType.EXPENSE, "信用卡回饋")

        assertEquals("手續費", income.name)
        assertFalse(income.fixed)
        assertEquals("信用卡回饋", expense.name)
        assertFalse(expense.fixed)
    }

    @Test
    fun renamingAnOrdinaryCategoryToAFixedNameIsADuplicateAndKeepsTheOldName() {
        service.ensureFixedCategories()
        val food = service.add(CategoryType.EXPENSE, "餐飲")

        assertEquals(DomainError.DuplicateName, assertFailsWith<DomainException> { service.rename(food.id, "手續費") }.error)
        assertEquals("餐飲", service.get(food.id)!!.name)
        assertEquals("手續費", service.rename(service.add(CategoryType.INCOME, "其他").id, "手續費").name)
    }

    @Test
    fun theListPutsEnabledBeforeDisabledAndFixedFirstInsideEachGroup() {
        val a = service.add(CategoryType.EXPENSE, "A")
        val b = service.add(CategoryType.EXPENSE, "B")
        service.add(CategoryType.EXPENSE, "C")
        service.disable(b.id)
        service.ensureFixedCategories()
        service.add(CategoryType.EXPENSE, "D")

        assertEquals(listOf("手續費", "對帳調整", "A", "C", "D", "B"), names(CategoryType.EXPENSE))
        assertEquals(a.id, service.list(CategoryType.EXPENSE)[2].id)
    }

    @Test
    fun theIncomeListHasTheRewardCategoryBeforeTheReconciliationCategory() {
        service.add(CategoryType.INCOME, "薪資")
        service.ensureFixedCategories()

        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資"), names(CategoryType.INCOME))
    }

    @Test
    fun theFixedOrderIsFeeThenRewardThenReconciliationNotTheOrderOfCreation() {
        repository.save(Category("category-1", CategoryType.EXPENSE, "對帳調整", createdOrder = 1))
        repository.save(Category("category-2", CategoryType.EXPENSE, "手續費", createdOrder = 2))

        service.ensureFixedCategories()

        assertEquals(listOf("手續費", "對帳調整"), names(CategoryType.EXPENSE))
    }

    @Test
    fun listOfOrdinaryCategoriesWithoutFixedOnesIsUnchanged() {
        val a = service.add(CategoryType.EXPENSE, "A")
        service.add(CategoryType.EXPENSE, "B")
        service.disable(a.id)

        assertEquals(listOf("B", "A"), names(CategoryType.EXPENSE))
    }
}
