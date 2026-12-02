package com.accountingapp.domain.card

class InMemoryCardRepositoryTest : CardRepositoryContract() {
    override fun newRepository(): CardRepository = InMemoryCardRepository()
}
