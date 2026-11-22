package com.accountingapp.presentation

import com.accountingapp.domain.category.CategoryType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryScreenRulesTest {
    private val someRows = listOf(CategoryRow(1, "c1", "餐飲", true))

    @Test
    fun enabledCategoryOffersRenameAndDisable() {
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.DISABLE), categoryActions(enabled = true))
    }

    @Test
    fun disabledCategoryOffersRenameAndEnable() {
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.ENABLE), categoryActions(enabled = false))
    }

    @Test
    fun statusLabelNamesTheState() {
        assertEquals("啟用中", categoryStatusLabel(enabled = true))
        assertEquals("已停用", categoryStatusLabel(enabled = false))
    }

    @Test
    fun firstLoadShowsLoading() {
        assertEquals(CategoryTableState.LOADING, categoryTableState(null, null, CategoryType.EXPENSE, loading = true))
    }

    @Test
    fun switchingTypeShowsLoadingInsteadOfTheOtherTypesRows() {
        val state = categoryTableState(someRows, CategoryType.EXPENSE, CategoryType.INCOME, loading = true)

        assertEquals(CategoryTableState.LOADING, state)
    }

    @Test
    fun reloadOfTheSameTypeKeepsTheRows() {
        val state = categoryTableState(someRows, CategoryType.EXPENSE, CategoryType.EXPENSE, loading = true)

        assertEquals(CategoryTableState.LIST, state)
    }

    @Test
    fun loadedEmptyTypeShowsEmptyMessage() {
        assertEquals(CategoryTableState.EMPTY, categoryTableState(emptyList(), CategoryType.INCOME, CategoryType.INCOME, loading = false))
    }

    @Test
    fun failedLoadKeepsThePreviousRows() {
        val state = categoryTableState(someRows, CategoryType.EXPENSE, CategoryType.INCOME, loading = false)

        assertEquals(CategoryTableState.LIST, state)
    }

    @Test
    fun failedFirstLoadShowsNothing() {
        assertEquals(CategoryTableState.BLANK, categoryTableState(null, null, CategoryType.EXPENSE, loading = false))
    }

    @Test
    fun addNeedsANonBlankNameWithoutError() {
        assertTrue(canSaveCategoryName("交通", error = null, saving = false, currentName = null))
        assertFalse(canSaveCategoryName("   ", error = null, saving = false, currentName = null))
        assertFalse(canSaveCategoryName("交通", error = "此名稱已存在。", saving = false, currentName = null))
    }

    @Test
    fun saveIsOffWhileSaving() {
        assertFalse(canSaveCategoryName("交通", error = null, saving = true, currentName = null))
    }

    @Test
    fun renameToTheCurrentNameIsNotSavable() {
        assertFalse(canSaveCategoryName("餐飲", error = null, saving = false, currentName = "餐飲"))
        assertFalse(canSaveCategoryName("  餐飲 ", error = null, saving = false, currentName = "餐飲"))
    }

    @Test
    fun renameToAnotherNameIsSavable() {
        assertTrue(canSaveCategoryName("美食", error = null, saving = false, currentName = "餐飲"))
    }

    @Test
    fun saveOfTheNameDialogIsDisabledWhenTheNameCannotBeSaved() {
        assertEquals(SaveButtonLook.DISABLED, categorySaveButtonLook("   ", error = null, saving = false, currentName = null))
        assertEquals(SaveButtonLook.DISABLED, categorySaveButtonLook("交通", error = "此名稱已存在。", saving = false, currentName = null))
        assertEquals(SaveButtonLook.DISABLED, categorySaveButtonLook("餐飲", error = null, saving = false, currentName = "餐飲"))
    }

    @Test
    fun saveOfTheNameDialogIsOnForASavableName() {
        assertEquals(SaveButtonLook.ENABLED, categorySaveButtonLook("交通", error = null, saving = false, currentName = null))
    }

    @Test
    fun saveOfTheNameDialogKeepsItsNormalColoursButTakesNoTapWhileSaving() {
        val look = categorySaveButtonLook("交通", error = null, saving = true, currentName = null)

        assertEquals(SaveButtonLook.SAVING, look)
        assertFalse(look.takesTap)
        assertFalse(look.drawnDisabled)
    }
}
