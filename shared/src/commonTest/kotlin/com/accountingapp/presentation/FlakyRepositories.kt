package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import kotlinx.coroutines.CancellationException

/** A card repository whose read, write and visibility fail or change on demand. */
class UnreliableCardRepository(val delegate: CardRepository) : CardRepository {
    var failGet = false
    var cancelGet = false
    var failSave = false
    var cancelSave = false

    /** The id of a card that reads as missing. */
    var hidden: String? = null

    override fun get(id: String): Card? {
        if (cancelGet) throw CancellationException("cancelled")
        if (failGet) throw IllegalStateException("cannot read")
        return if (id == hidden) null else delegate.get(id)
    }

    override fun getAll(): List<Card> = delegate.getAll()

    override fun save(card: Card) {
        if (cancelSave) throw CancellationException("cancelled")
        if (failSave) throw IllegalStateException("disk full")
        delegate.save(card)
    }
}

/** An account repository whose list read fails or is cancelled on demand. */
class UnreliableAccountRepository(val delegate: AccountRepository) : AccountRepository {
    var failGetAll = false
    var cancelGetAll = false

    override fun get(id: String): Account? = delegate.get(id)

    override fun getAll(): List<Account> {
        if (cancelGetAll) throw CancellationException("cancelled")
        if (failGetAll) throw IllegalStateException("cannot read")
        return delegate.getAll()
    }

    override fun save(account: Account) = delegate.save(account)
}

/** A payment repository whose read, write and delete fail or are cancelled on demand. */
class UnreliablePaymentRepository(val delegate: CardPaymentRepository) : CardPaymentRepository {
    var failGet = false
    var cancelGet = false
    var failSave = false
    var cancelSave = false
    var failDelete = false
    var cancelDelete = false

    override fun get(id: String): CardPayment? {
        if (cancelGet) throw CancellationException("cancelled")
        if (failGet) throw IllegalStateException("cannot read")
        return delegate.get(id)
    }

    override fun getAll(): List<CardPayment> = delegate.getAll()

    override fun getOf(cardId: String): List<CardPayment> = delegate.getOf(cardId)

    override fun save(payment: CardPayment) {
        if (cancelSave) throw CancellationException("cancelled")
        if (failSave) throw IllegalStateException("disk full")
        delegate.save(payment)
    }

    override fun delete(id: String) {
        if (cancelDelete) throw CancellationException("cancelled")
        if (failDelete) throw IllegalStateException("disk full")
        delegate.delete(id)
    }
}
