package com.accountingapp.domain.store

class InMemoryStoreRepositoryTest : StoreRepositoryContract() {
    override fun newRepository() = InMemoryStoreRepository()
}
