package com.accountingapp.presentation

import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CategoryListModelTest {
    private val service = CategoryService(InMemoryCategoryRepository())
    private val model = CategoryListModel(service)

    @Test
    fun rowsAreNumberedFromOneEnabledFirst() {
        val a = service.add(CategoryType.EXPENSE, "餐飲")
        service.add(CategoryType.EXPENSE, "交通")
        service.add(CategoryType.INCOME, "薪資")
        service.disable(a.id)

        val rows = model.load(CategoryType.EXPENSE)

        assertEquals(listOf(1 to "交通", 2 to "餐飲"), rows.map { it.number to it.name })
        assertEquals(listOf(true, false), rows.map { it.enabled })
    }

    @Test
    fun addSavesAndReportsTheSuccessMessage() {
        val result = model.add(CategoryType.EXPENSE, " 寵物 ")

        assertEquals(NameOutcome.Saved("新增成功，分類(寵物)已新增。"), result)
        assertEquals(listOf("寵物"), model.load(CategoryType.EXPENSE).map { it.name })
    }

    @Test
    fun nameValidationMessagesFollowTheSpec() {
        service.add(CategoryType.EXPENSE, "Food")
        val id = service.add(CategoryType.EXPENSE, "交通").id

        assertEquals("名稱最多 20 字。", model.validateName(CategoryType.EXPENSE, "一".repeat(21), null))
        assertEquals("此名稱已存在。", model.validateName(CategoryType.EXPENSE, " food ", null))
        assertNull(model.validateName(CategoryType.INCOME, "food", null))
        assertNull(model.validateName(CategoryType.EXPENSE, "交通", id))
        assertNull(model.validateName(CategoryType.EXPENSE, "", null))
    }

    @Test
    fun addWithDuplicateNameIsAFieldErrorAndSavesNothing() {
        service.add(CategoryType.EXPENSE, "餐飲")

        val result = model.add(CategoryType.EXPENSE, "餐飲")

        assertEquals(NameOutcome.FieldError("此名稱已存在。"), result)
        assertEquals(1, model.load(CategoryType.EXPENSE).size)
    }

    @Test
    fun renameKeepsADisabledCategoryDisabled() {
        val c = service.add(CategoryType.EXPENSE, "餐飲")
        service.disable(c.id)

        val result = model.rename(c.id, "吃飯")

        assertEquals(NameOutcome.Saved("改名成功，分類已改名為(吃飯)。"), result)
        assertEquals(false, service.get(c.id)!!.enabled)
    }

    @Test
    fun disableAndEnableReportMessagesAndStateErrors() {
        val c = service.add(CategoryType.EXPENSE, "餐飲")

        assertEquals(ActionOutcome.Failure("啟用失敗，此分類(餐飲)已啟用。"), model.enable(c.id))
        assertEquals(ActionOutcome.Success("停用成功，此分類(餐飲)已停用。"), model.disable(c.id))
        assertEquals(ActionOutcome.Failure("停用失敗，此分類(餐飲)已停用。"), model.disable(c.id))
        assertEquals(ActionOutcome.Success("啟用成功，此分類(餐飲)已啟用。"), model.enable(c.id))
    }
}
