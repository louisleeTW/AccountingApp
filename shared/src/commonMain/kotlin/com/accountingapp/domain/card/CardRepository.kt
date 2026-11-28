package com.accountingapp.domain.card

interface CardRepository {
    fun get(id: String): Card?

    /** Every card in the order of the first save. */
    fun getAll(): List<Card>

    /** Adds the card, or replaces the stored card of the same id and keeps its place in the list. */
    fun save(card: Card)
}

class InMemoryCardRepository : CardRepository {
    private val cards = linkedMapOf<String, Card>()

    override fun get(id: String): Card? = cards[id]
    override fun getAll(): List<Card> = cards.values.toList()
    override fun save(card: Card) {
        cards[card.id] = card
    }
}
