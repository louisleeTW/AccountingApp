package com.accountingapp.domain.card

class InMemoryCardPaymentRepositoryTest : CardPaymentRepositoryContract() {
    override fun newRepository(): CardPaymentRepository = InMemoryCardPaymentRepository()
}
