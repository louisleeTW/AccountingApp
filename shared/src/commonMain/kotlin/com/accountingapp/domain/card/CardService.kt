package com.accountingapp.domain.card

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.fail

/**
 * Creates, edits, archives and restores credit cards. A card is not deleted. The messages of the screens are made from
 * the [DomainError] values that this service throws.
 */
class CardService(
    private val repository: CardRepository,
    private val accounts: AccountRepository,
    private val newId: () -> String = SequentialIds("card") { repository.getAll().map { it.id } },
    /** Called with the card id after a restore is checked and before it is saved. A failure stops the restore. */
    private val beforeUnarchive: (cardId: String) -> Unit = {},
) {
    fun get(id: String): Card? = repository.get(id)

    /** Active cards first, then archived (when asked); each group by name ascending. */
    fun list(includeArchived: Boolean = false): List<Card> =
        repository.getAll()
            .filter { includeArchived || !it.archived }
            .sortedWith(compareBy<Card> { it.archived }.thenBy { it.name.lowercase() })

    /**
     * Saves a new active card. The checks run in this order: the name (required, at most 20 characters), the closing
     * day, the due day (only with a closing day), the initial unpaid amount, the bound account is chosen, the reward
     * account is chosen (only with a rate), the bound account (kind, then archived), the reward account (kind, then
     * archived), then a name that another card has.
     */
    fun create(draft: CardDraft): Card {
        val card = checkedCard(draft, id = newId(), archived = false, exceptId = null)
        repository.save(card)
        return card
    }

    /** Changes an active card with the same checks as [create]. An archived card cannot be changed. */
    fun update(id: String, draft: CardDraft): Card {
        val current = repository.get(id) ?: fail(DomainError.CardNotFound)
        if (current.archived) fail(DomainError.CardArchived)
        val card = checkedCard(draft, id = id, archived = false, exceptId = id)
        repository.save(card)
        return card
    }

    fun archive(id: String): Card {
        val current = repository.get(id) ?: fail(DomainError.CardNotFound)
        if (current.archived) fail(DomainError.CardArchived)
        return current.copy(archived = true).also(repository::save)
    }

    /** Refused when the card is active, then when its bound account is archived, then when its reward account is archived. */
    fun unarchive(id: String): Card {
        val current = repository.get(id) ?: fail(DomainError.CardNotFound)
        if (!current.archived) fail(DomainError.CardNotArchived)
        if (accounts.get(current.boundAccountId)?.archived == true) fail(DomainError.CardBoundAccountArchived)
        if (current.rewardAccountId?.let(accounts::get)?.archived == true) fail(DomainError.CardRewardAccountArchived)
        beforeUnarchive(id)
        return current.copy(archived = false).also(repository::save)
    }

    private fun checkedCard(draft: CardDraft, id: String, archived: Boolean, exceptId: String?): Card {
        val name = Names.normalize(draft.name)
        val closingDay = draft.closingDay?.also { if (it !in DAYS) fail(DomainError.ClosingDayOutOfRange) }
        val dueDay = draft.dueDay.takeIf { closingDay != null }?.also { if (it !in DAYS) fail(DomainError.DueDayOutOfRange) }
        if (draft.initialUnpaid !in 0..Amounts.MAX_INPUT) fail(DomainError.InitialUnpaidOutOfRange)
        val boundId = draft.boundAccountId ?: fail(DomainError.CardBoundAccountRequired)
        val rewardId = draft.rewardAccountId.takeIf { draft.rewardRate != null }
        if (draft.rewardRate != null && rewardId == null) fail(DomainError.CardRewardAccountRequired)
        checkBound(accounts.get(boundId))
        rewardId?.let { checkReward(accounts.get(it)) }
        if (repository.getAll().any { it.id != exceptId && Names.sameName(it.name, name) }) fail(DomainError.DuplicateName)
        return Card(
            id = id,
            name = name,
            boundAccountId = boundId,
            closingDay = closingDay,
            dueDay = dueDay,
            rewardRate = draft.rewardRate,
            rewardAccountId = rewardId,
            initialUnpaid = draft.initialUnpaid,
            archived = archived,
        )
    }

    private fun checkBound(account: Account?) {
        if (account == null || !CardAccountRules.isBindableKind(account)) fail(DomainError.CardBoundAccountInvalid)
        if (account.archived) fail(DomainError.CardBoundAccountArchived)
    }

    private fun checkReward(account: Account?) {
        if (account == null || !CardAccountRules.isRewardKind(account)) fail(DomainError.CardRewardAccountInvalid)
        if (account.archived) fail(DomainError.CardRewardAccountArchived)
    }

    private companion object {
        val DAYS = 1..31
    }
}
