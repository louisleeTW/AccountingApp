package com.accountingapp.domain.transaction

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail

/** Adds, edits, and deletes records. Balances are not checked; they can go negative. */
class TransactionService(
    private val repository: TransactionRepository,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val newId: () -> String = SequentialIds("transaction") { repository.getAll().map { it.id } },
) {
    fun get(id: String): Transaction? = repository.get(id)

    fun add(draft: TransactionDraft): Transaction {
        validate(draft, original = null)
        val transaction = draft.toTransaction(id = newId(), createdOrder = nextCreatedOrder())
        repository.save(transaction)
        return transaction
    }

    /** The type cannot change. The record may keep an archived account or a disabled category that it already uses. */
    fun edit(id: String, draft: TransactionDraft): Transaction {
        val original = repository.get(id) ?: fail(DomainError.TransactionNotFound)
        if (draft.type != original.type) fail(DomainError.TransactionTypeChanged)
        validate(draft, original)
        val transaction = draft.toTransaction(id = id, createdOrder = original.createdOrder, recurring = original.recurring)
        repository.save(transaction)
        return transaction
    }

    /**
     * Builds one recurring record for each draft, without saving. Ids and creation orders continue after the stored
     * records, in the order of [drafts]. The caller saves them, so that a run saves all records or none.
     */
    fun prepareRecurring(drafts: List<TransactionDraft>): List<Transaction> {
        val firstOrder = nextCreatedOrder()
        return drafts.mapIndexed { index, draft ->
            draft.toTransaction(id = newId(), createdOrder = firstOrder + index, recurring = true)
        }
    }

    /**
     * Checks the values of a draft as [add] does. The accounts of [keepAccountIds] and the category [keepCategoryId]
     * may be archived or disabled, because the thing that is edited already uses them.
     */
    fun check(draft: TransactionDraft, keepAccountIds: Set<String> = emptySet(), keepCategoryId: String? = null) {
        validate(draft, keepAccountIds, keepCategoryId)
    }

    fun delete(id: String) {
        repository.get(id) ?: fail(DomainError.TransactionNotFound)
        repository.delete(id)
    }

    private fun nextCreatedOrder(): Long = (repository.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1

    private fun validate(draft: TransactionDraft, original: Transaction?) {
        validate(draft, setOfNotNull(original?.accountId, original?.toAccountId), original?.categoryId)
    }

    private fun validate(draft: TransactionDraft, originalAccounts: Set<String>, originalCategoryId: String?) {
        if (draft.amount !in 1..Amounts.MAX_INPUT) fail(DomainError.AmountOutOfRange)
        if (draft.note.length > MAX_NOTE_LENGTH) fail(DomainError.NoteTooLong)
        checkAccount(draft.accountId, originalAccounts)
        when (draft.type) {
            TransactionType.TRANSFER -> {
                checkAccount(draft.toAccountId, originalAccounts)
                if (draft.toAccountId == draft.accountId) fail(DomainError.SameTransferAccounts)
                if (draft.categoryId != null) fail(DomainError.CategoryNotAllowed)
            }
            TransactionType.EXPENSE -> checkCategory(draft.categoryId, CategoryType.EXPENSE, originalCategoryId)
            TransactionType.INCOME -> checkCategory(draft.categoryId, CategoryType.INCOME, originalCategoryId)
        }
    }

    private fun checkAccount(accountId: String?, allowedArchived: Set<String>) {
        if (accountId == null) fail(DomainError.AccountRequired)
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        if (account.archived && accountId !in allowedArchived) fail(DomainError.AccountArchived)
    }

    private fun checkCategory(categoryId: String?, expected: CategoryType, originalCategoryId: String?) {
        if (categoryId == null) fail(DomainError.CategoryRequired)
        val category = categories.get(categoryId) ?: fail(DomainError.CategoryNotFound)
        if (category.type != expected) fail(DomainError.CategoryTypeMismatch)
        if (!category.enabled && categoryId != originalCategoryId) fail(DomainError.CategoryDisabled)
    }

    companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}

/** The record that a draft makes: the target account only for a transfer, the category only for the other types. */
internal fun TransactionDraft.toTransaction(id: String, createdOrder: Long, recurring: Boolean = false) = Transaction(
    id = id,
    type = type,
    date = date,
    amount = amount,
    accountId = requireNotNull(accountId),
    toAccountId = toAccountId.takeIf { type == TransactionType.TRANSFER },
    categoryId = categoryId.takeIf { type != TransactionType.TRANSFER },
    note = note,
    createdOrder = createdOrder,
    recurring = recurring,
)
