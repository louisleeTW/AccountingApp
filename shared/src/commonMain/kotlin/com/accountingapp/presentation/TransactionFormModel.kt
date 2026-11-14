package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

enum class FormField { Account, ToAccount, Category }

/** What the user typed and picked in the record form. [accountId] is the source account of a transfer. */
data class TransactionForm(
    val type: TransactionType,
    val date: CalendarDate,
    val amountText: String,
    val accountId: String?,
    val toAccountId: String?,
    val categoryId: String?,
    val note: String,
) {
    companion object {
        fun empty(today: CalendarDate) = TransactionForm(TransactionType.EXPENSE, today, "", null, null, null, "")
    }
}

data class TransactionFormErrors(
    val amount: String? = null,
    val account: String? = null,
    val toAccount: String? = null,
    val category: String? = null,
    val note: String? = null,
) {
    val canSave: Boolean get() = amount == null && account == null && toAccount == null && category == null && note == null
}

sealed class SaveOutcome {
    data class Saved(val message: String) : SaveOutcome()
    /** Leave the form and reload the previous page, with an error. */
    data class GoBack(val message: String) : SaveOutcome()
    /** Stay on the form, keep the input, clear the named fields, and show the error. */
    data class Stay(val message: String, val clear: Set<FormField> = emptySet()) : SaveOutcome()
}

sealed class DeleteOutcome {
    data class Deleted(val message: String) : DeleteOutcome()
    data class GoBack(val message: String) : DeleteOutcome()
    data class Failed(val message: String) : DeleteOutcome()
}

/** Screen logic of the add and edit form of income, expense, and transfer records. */
class TransactionFormModel(
    private val transactions: TransactionService,
    private val accounts: AccountService,
    private val categories: CategoryService,
) {
    /** Active accounts, plus the accounts in [keep] (an edited record may keep its archived account). */
    fun accountOptions(keep: Set<String> = emptySet()): List<Account> =
        accounts.list(includeArchived = true).filter { !it.archived || it.id in keep }

    fun toAccountOptions(form: TransactionForm, keep: Set<String> = emptySet()): List<Account> =
        accountOptions(keep).filter { it.id != form.accountId }

    fun categoryOptions(type: TransactionType, keep: String? = null): List<Category> {
        val categoryType = when (type) {
            TransactionType.EXPENSE -> CategoryType.EXPENSE
            TransactionType.INCOME -> CategoryType.INCOME
            TransactionType.TRANSFER -> return emptyList()
        }
        return categories.list(categoryType).filter { it.enabled || it.id == keep }
    }

    fun switchType(form: TransactionForm, type: TransactionType) =
        form.copy(type = type, accountId = null, toAccountId = null, categoryId = null)

    fun selectFromAccount(form: TransactionForm, id: String?) =
        form.copy(accountId = id, toAccountId = form.toAccountId.takeIf { it != id })

    fun validate(form: TransactionForm): TransactionFormErrors {
        val transfer = form.type == TransactionType.TRANSFER
        return TransactionFormErrors(
            amount = amountError(form.amountText),
            account = if (form.accountId == null) (if (transfer) "請選擇轉出帳戶" else "請選擇帳戶") else null,
            toAccount = if (transfer && (form.toAccountId == null || form.toAccountId == form.accountId)) "請選擇轉入帳戶" else null,
            category = if (!transfer && form.categoryId == null) "請選擇分類" else null,
            note = if (form.note.length > TransactionService.MAX_NOTE_LENGTH) "備註不可超過 100 字。" else null,
        )
    }

    fun load(id: String): TransactionForm? = transactions.get(id)?.let {
        TransactionForm(it.type, it.date, it.amount.toString(), it.accountId, it.toAccountId, it.categoryId, it.note)
    }

    fun save(form: TransactionForm, editingId: String?): SaveOutcome {
        if (!validate(form).canSave) return SaveOutcome.Stay("儲存失敗，請重新操作。")
        val original = editingId?.let { transactions.get(it) ?: return SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。") }
        val ownAccounts = setOfNotNull(original?.accountId, original?.toAccountId)
        listOf(FormField.Account to form.accountId, FormField.ToAccount to form.toAccountId).forEach { (field, id) ->
            val account = id?.let(accounts::get)
            if (account != null && account.archived && id !in ownAccounts) {
                return SaveOutcome.Stay("儲存失敗，帳戶(${account.name})已封存，請重新選擇。", setOf(field))
            }
        }
        val category = form.categoryId?.let(categories::get)
        if (category != null && !category.enabled && form.categoryId != original?.categoryId) {
            return SaveOutcome.Stay("儲存失敗，分類(${category.name})已停用，請重新選擇。", setOf(FormField.Category))
        }
        val draft = TransactionDraft(
            type = form.type,
            date = form.date,
            amount = parseAmount(form.amountText)!!,
            accountId = form.accountId,
            toAccountId = form.toAccountId,
            categoryId = form.categoryId,
            note = form.note,
        )
        return try {
            if (editingId == null) {
                transactions.add(draft)
                SaveOutcome.Saved("新增成功，紀錄已儲存。")
            } else {
                transactions.edit(editingId, draft)
                SaveOutcome.Saved("儲存成功，紀錄已更新。")
            }
        } catch (e: DomainException) {
            if (e.error == DomainError.TransactionNotFound) SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。")
            else SaveOutcome.Stay("儲存失敗，請重新操作。")
        }
    }

    fun delete(id: String): DeleteOutcome {
        if (transactions.get(id) == null) return DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。")
        return try {
            transactions.delete(id)
            DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。")
        } catch (e: DomainException) {
            DeleteOutcome.Failed("刪除失敗，請重新操作。")
        }
    }

    private fun amountError(text: String): String? {
        val t = text.trim().replace(",", "")
        if (t.isEmpty()) return "請輸入金額"
        if (!Regex("""\d+""").matches(t)) return "金額須為大於 0 的整數。"
        val value = t.toLongOrNull()
        return when {
            value == null || value > MAX_AMOUNT -> "金額不可超過 999,999,999。"
            value < 1 -> "金額須為大於 0 的整數。"
            else -> null
        }
    }

    private fun parseAmount(text: String): Long? = text.trim().replace(",", "").toLongOrNull()

    private companion object {
        const val MAX_AMOUNT = 999_999_999L
    }
}
