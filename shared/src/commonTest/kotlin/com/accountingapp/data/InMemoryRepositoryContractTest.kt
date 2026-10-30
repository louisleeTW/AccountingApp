package com.accountingapp.data

import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository

class InMemoryAccountRepositoryTest : AccountRepositoryContract() {
    override fun newRepository() = InMemoryAccountRepository()
}

class InMemoryCategoryRepositoryTest : CategoryRepositoryContract() {
    override fun newRepository() = InMemoryCategoryRepository()
}

class InMemoryTransactionRepositoryTest : TransactionRepositoryContract() {
    override fun newRepository() = InMemoryTransactionRepository()
}
