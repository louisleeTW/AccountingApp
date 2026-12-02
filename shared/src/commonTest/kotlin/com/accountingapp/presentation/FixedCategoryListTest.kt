package com.accountingapp.presentation

import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The list page logic of the fixed categories (收支分類-分類列表.md, headings 資料表格, 名稱規則 and the action table). */
class FixedCategoryListTest {
    private val service = CategoryService(InMemoryCategoryRepository()).also {
        it.seedDefaultsIfEmpty()
        it.ensureFixedCategories()
    }
    private val model = CategoryListModel(service)

    private fun fixedId(type: CategoryType, name: String) = service.list(type).first { it.name == name && it.fixed }.id

    @Test
    fun theExpenseRowsStartWithTheFixedCategoriesAndAreNumberedInThatOrder() {
        val rows = model.load(CategoryType.EXPENSE)

        assertEquals(
            listOf(1 to "手續費", 2 to "對帳調整", 3 to "餐飲", 4 to "交通"),
            rows.take(4).map { it.number to it.name },
        )
        assertEquals(listOf(true, true, false, false), rows.take(4).map { it.fixed })
    }

    @Test
    fun theIncomeRowsStartWithTheRewardAndTheReconciliationCategory() {
        val rows = model.load(CategoryType.INCOME)

        assertEquals(listOf(1 to "信用卡回饋", 2 to "對帳調整", 3 to "薪資"), rows.take(3).map { it.number to it.name })
        assertEquals(listOf(true, true, false), rows.take(3).map { it.fixed })
    }

    @Test
    fun aDisabledCategoryIsNumberedAfterTheEnabledOnesAndIsNotFixed() {
        service.disable(service.list(CategoryType.EXPENSE).first { it.name == "餐飲" }.id)

        val rows = model.load(CategoryType.EXPENSE)

        assertEquals("餐飲", rows.last().name)
        assertEquals(rows.size, rows.last().number)
        assertFalse(rows.last().enabled)
        assertFalse(rows.last().fixed)
    }

    @Test
    fun aFixedRowShowsTheTagFixedAndAnOrdinaryRowShowsNone() {
        val rows = model.load(CategoryType.EXPENSE)

        assertEquals("固定", categoryFixedTag(rows[0].fixed))
        assertEquals("固定", categoryFixedTag(rows[1].fixed))
        assertNull(categoryFixedTag(rows[2].fixed))
    }

    @Test
    fun aFixedRowHasNoActionInAnyState() {
        assertEquals(emptyList(), categoryActions(enabled = true, fixed = true))
        assertEquals(emptyList(), categoryActions(enabled = false, fixed = true))
    }

    @Test
    fun theActionsOfAnOrdinaryRowAreUnchanged() {
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.DISABLE), categoryActions(enabled = true, fixed = false))
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.ENABLE), categoryActions(enabled = false, fixed = false))
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.DISABLE), categoryActions(enabled = true))
    }

    @Test
    fun aFixedRowStillShowsTheStatusEnabled() {
        assertEquals("啟用中", categoryStatusLabel(model.load(CategoryType.EXPENSE)[0].enabled))
    }

    @Test
    fun renameOfEachFixedCategoryFailsWithTheRenameFailureMessageAndKeepsTheName() {
        FIXED.forEach { (type, name) ->
            val id = fixedId(type, name)

            assertEquals(NameOutcome.Failed("改名失敗，請重新操作。"), model.rename(id, "新名稱"))
            assertEquals(name, service.get(id)!!.name)
        }
    }

    @Test
    fun disableOfEachFixedCategoryFailsAndTheCategoryStaysEnabled() {
        FIXED.forEach { (type, name) ->
            val id = fixedId(type, name)

            assertEquals(ActionOutcome.Failure("停用失敗，請重新操作。"), model.disable(id))
            assertTrue(service.get(id)!!.enabled)
        }
    }

    @Test
    fun enableOfEachFixedCategoryFailsWithTheEnableFailureMessage() {
        FIXED.forEach { (type, name) ->
            assertEquals(ActionOutcome.Failure("啟用失敗，請重新操作。"), model.enable(fixedId(type, name)))
        }
    }

    @Test
    fun addingAnExpenseCategoryNamedLikeAFixedOneShowsTheDuplicateMessage() {
        listOf("手續費", "手續費 ", " 對帳調整").forEach { name ->
            assertEquals("此名稱已存在。", model.validateName(CategoryType.EXPENSE, name, null))
            assertEquals(NameOutcome.FieldError("此名稱已存在。"), model.add(CategoryType.EXPENSE, name))
        }
        assertEquals("此名稱已存在。", model.validateName(CategoryType.INCOME, "信用卡回饋", null))
        assertEquals("此名稱已存在。", model.validateName(CategoryType.INCOME, "對帳調整", null))
        assertEquals(CategoryService.DEFAULT_EXPENSE.size + 2, model.load(CategoryType.EXPENSE).size)
    }

    @Test
    fun addingAnIncomeCategoryNamedFeeSucceeds() {
        assertNull(model.validateName(CategoryType.INCOME, "手續費", null))

        assertEquals(NameOutcome.Saved("新增成功，分類(手續費)已新增。"), model.add(CategoryType.INCOME, "手續費"))
        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "獎金", "利息", "其他", "手續費"), model.load(CategoryType.INCOME).map { it.name })
    }

    @Test
    fun renamingAnOrdinaryCategoryToAFixedNameShowsTheDuplicateMessage() {
        val food = service.list(CategoryType.EXPENSE).first { it.name == "餐飲" }

        assertEquals("此名稱已存在。", model.validateName(CategoryType.EXPENSE, "手續費", food.id))
        assertEquals(NameOutcome.FieldError("此名稱已存在。"), model.rename(food.id, " 手續費"))
        assertEquals("餐飲", service.get(food.id)!!.name)
    }

    @Test
    fun renamingAnOrdinaryCategoryToEachFixedNameOfItsOwnTypeShowsTheDuplicateMessageAndKeepsTheOldName() {
        val cases = listOf(
            CategoryType.EXPENSE to listOf("手續費", "對帳調整"),
            CategoryType.INCOME to listOf("信用卡回饋", "對帳調整"),
        )
        cases.forEach { (type, fixedNames) ->
            val ordinary = service.list(type).first { !it.fixed }
            fixedNames.forEach { fixedName ->
                assertEquals("此名稱已存在。", model.validateName(type, fixedName, ordinary.id))
                assertEquals(NameOutcome.FieldError("此名稱已存在。"), model.rename(ordinary.id, fixedName))
                assertEquals(NameOutcome.FieldError("此名稱已存在。"), model.rename(ordinary.id, " $fixedName "))
                assertEquals(ordinary.name, service.get(ordinary.id)!!.name)
            }
        }
    }

    @Test
    fun renamingAnIncomeCategoryToTheFixedExpenseNameFeeIsSaved() {
        val other = service.list(CategoryType.INCOME).first { it.name == "其他" }

        assertNull(model.validateName(CategoryType.INCOME, "手續費", other.id))
        assertEquals(NameOutcome.Saved("改名成功，分類已改名為(手續費)。"), model.rename(other.id, "手續費"))
        assertEquals("手續費", service.get(other.id)!!.name)
        assertFalse(service.get(other.id)!!.fixed)
    }

    @Test
    fun renamingAnExpenseCategoryToTheFixedIncomeNameRewardIsSaved() {
        val other = service.list(CategoryType.EXPENSE).first { it.name == "其他" }

        assertNull(model.validateName(CategoryType.EXPENSE, "信用卡回饋", other.id))
        assertEquals(NameOutcome.Saved("改名成功，分類已改名為(信用卡回饋)。"), model.rename(other.id, "信用卡回饋"))
        assertEquals("信用卡回饋", service.get(other.id)!!.name)
    }

    @Test
    fun theNameCheckWithTheOwnIdAndTheOwnCurrentNameGivesNoMessageForOrdinaryCategoriesOfBothTypes() {
        listOf(CategoryType.EXPENSE, CategoryType.INCOME).forEach { type ->
            val ordinary = service.list(type).first { !it.fixed }

            assertNull(model.validateName(type, ordinary.name, ordinary.id))
            assertNull(model.validateName(type, " ${ordinary.name} ", ordinary.id))
            assertEquals("此名稱已存在。", model.validateName(type, ordinary.name, null))
        }
    }

    @Test
    fun theNameCheckComesBeforeTheSaveForAFixedNameEvenWhenTheFixedRowIsMissing() {
        val bare = CategoryListModel(CategoryService(InMemoryCategoryRepository()))

        assertEquals("此名稱已存在。", bare.validateName(CategoryType.EXPENSE, "手續費", null))
        assertEquals(NameOutcome.FieldError("此名稱已存在。"), bare.add(CategoryType.EXPENSE, "手續費"))
    }

    // Order of the name checks: spaces are trimmed, then the length, then the duplicate (名稱規則).

    @Test
    fun aFixedNameWithEighteenSpacesGivesTheDuplicateMessageNotTheLengthMessageAndSavesNothing() {
        val padded = "手續費" + " ".repeat(18)
        val before = model.load(CategoryType.EXPENSE)

        assertEquals(21, padded.length)
        assertEquals("此名稱已存在。", model.validateName(CategoryType.EXPENSE, padded, null))
        assertEquals(NameOutcome.FieldError("此名稱已存在。"), model.add(CategoryType.EXPENSE, padded))
        assertEquals(before, model.load(CategoryType.EXPENSE))
    }

    @Test
    fun twentyOneLettersGiveTheLengthMessageThroughTheLiveCheckAndTheAddAndSaveNothing() {
        val name = "ABCDEFGHIJKLMNOPQRSTU"
        val before = model.load(CategoryType.EXPENSE)

        assertEquals("名稱最多 20 字。", model.validateName(CategoryType.EXPENSE, name, null))
        assertEquals(NameOutcome.FieldError("名稱最多 20 字。"), model.add(CategoryType.EXPENSE, name))
        assertEquals(before, model.load(CategoryType.EXPENSE))
    }

    @Test
    fun aNameOfThreeSpacesGivesNoMessageAndCannotBeSaved() {
        val before = model.load(CategoryType.EXPENSE)

        assertNull(model.validateName(CategoryType.EXPENSE, "   ", null))
        assertFalse(canSaveCategoryName("   ", model.validateName(CategoryType.EXPENSE, "   ", null), saving = false, currentName = null))
        assertEquals(NameOutcome.Failed("新增失敗，請重新操作。"), model.add(CategoryType.EXPENSE, "   "))
        assertEquals(before, model.load(CategoryType.EXPENSE))
    }

    @Test
    fun aNameOfTwentyCharactersAfterTrimmingIsNotTooLongEvenWithSpacesAroundIt() {
        val name = " " + "字".repeat(20) + " "

        assertNull(model.validateName(CategoryType.EXPENSE, name, null))
        assertEquals(NameOutcome.Saved("新增成功，分類(${"字".repeat(20)})已新增。"), model.add(CategoryType.EXPENSE, name))
    }

    private companion object {
        val FIXED = listOf(
            CategoryType.EXPENSE to "手續費",
            CategoryType.INCOME to "信用卡回饋",
            CategoryType.EXPENSE to "對帳調整",
            CategoryType.INCOME to "對帳調整",
        )
    }
}
