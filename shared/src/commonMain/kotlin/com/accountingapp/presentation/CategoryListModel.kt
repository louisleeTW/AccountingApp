package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.category.CategoryType

data class CategoryRow(val number: Int, val id: String, val name: String, val enabled: Boolean, val fixed: Boolean = false)

/** Result of add or rename: saved with a message, or a validation message for the name field. */
sealed class NameOutcome {
    data class Saved(val message: String) : NameOutcome()
    data class FieldError(val message: String) : NameOutcome()
    data class Failed(val message: String) : NameOutcome()
}

/** Screen logic of the category list and its add, rename, disable, and enable actions. */
class CategoryListModel(private val categories: CategoryService) {
    fun load(type: CategoryType): List<CategoryRow> =
        categories.list(type).mapIndexed { i, c -> CategoryRow(i + 1, c.id, c.name, c.enabled, c.fixed) }

    /** Live check of the name field; null when the name is fine or still empty. */
    fun validateName(type: CategoryType, name: String, exceptId: String?): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > 20) return "名稱最多 20 字。"
        val clash = categories.list(type).any {
            it.id != exceptId && it.name.trim().lowercase() == trimmed.lowercase()
        } || FixedCategories.ALL.any { it.type == type && it.name.lowercase() == trimmed.lowercase() }
        return if (clash) "此名稱已存在。" else null
    }

    fun add(type: CategoryType, name: String): NameOutcome {
        validateName(type, name, null)?.let { return NameOutcome.FieldError(it) }
        return try {
            NameOutcome.Saved("新增成功，分類(${categories.add(type, name).name})已新增。")
        } catch (e: DomainException) {
            NameOutcome.Failed("新增失敗，請重新操作。")
        }
    }

    fun rename(id: String, name: String): NameOutcome {
        val current = categories.get(id) ?: return NameOutcome.Failed("改名失敗，請重新操作。")
        validateName(current.type, name, id)?.let { return NameOutcome.FieldError(it) }
        return try {
            NameOutcome.Saved("改名成功，分類已改名為(${categories.rename(id, name).name})。")
        } catch (e: DomainException) {
            NameOutcome.Failed("改名失敗，請重新操作。")
        }
    }

    fun disable(id: String): ActionOutcome = toggle(id, "停用", "停用成功，此分類(%s)已停用。", DomainError.CategoryDisabled) {
        categories.disable(id)
    }

    fun enable(id: String): ActionOutcome = toggle(id, "啟用", "啟用成功，此分類(%s)已啟用。", DomainError.CategoryNotDisabled) {
        categories.enable(id)
    }

    private fun toggle(id: String, verb: String, ok: String, stateError: DomainError, action: () -> Unit): ActionOutcome {
        val name = categories.get(id)?.name ?: return ActionOutcome.Failure("${verb}失敗，請重新操作。")
        return try {
            action()
            ActionOutcome.Success(ok.replace("%s", name))
        } catch (e: DomainException) {
            if (e.error == stateError) ActionOutcome.Failure("${verb}失敗，此分類($name)已${verb}。")
            else ActionOutcome.Failure("${verb}失敗，請重新操作。")
        }
    }
}

/** Action icons of a category card. Which of them show depends on the state of the category. */
enum class CategoryAction { RENAME, DISABLE, ENABLE }

/** A fixed category has no action. */
fun categoryActions(enabled: Boolean, fixed: Boolean = false): List<CategoryAction> = when {
    fixed -> emptyList()
    enabled -> listOf(CategoryAction.RENAME, CategoryAction.DISABLE)
    else -> listOf(CategoryAction.RENAME, CategoryAction.ENABLE)
}

/** The tag that follows the name of a fixed category, or null for an ordinary one. */
fun categoryFixedTag(fixed: Boolean): String? = if (fixed) "固定" else null

fun categoryStatusLabel(enabled: Boolean): String = if (enabled) "啟用中" else "已停用"

/** What the table area shows. `BLANK` is a failed first load: no rows and nothing to say. */
enum class CategoryTableState { LOADING, EMPTY, LIST, BLANK }

/**
 * Loading shows on the first load and when the type changes; a reload of the same type keeps its rows.
 * A failed load leaves the previous rows in place.
 */
fun categoryTableState(
    rows: List<CategoryRow>?,
    rowsType: CategoryType?,
    type: CategoryType,
    loading: Boolean,
): CategoryTableState = when {
    loading && (rows == null || rowsType != type) -> CategoryTableState.LOADING
    rows == null -> CategoryTableState.BLANK
    rows.isEmpty() -> CategoryTableState.EMPTY
    else -> CategoryTableState.LIST
}

/** Save of the add and rename dialogs. `currentName` is the name before a rename, and null for an add. */
fun canSaveCategoryName(name: String, error: String?, saving: Boolean, currentName: String?): Boolean =
    name.trim().isNotEmpty() && error == null && !saving && name.trim() != currentName

/** The look of 儲存 in the add and rename dialogs: normal colours but no tap while the save runs. */
fun categorySaveButtonLook(name: String, error: String?, saving: Boolean, currentName: String?): SaveButtonLook =
    saveButtonLook(canSaveCategoryName(name, error, saving = false, currentName = currentName), saving)
