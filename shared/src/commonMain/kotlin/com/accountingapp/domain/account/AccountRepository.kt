package com.accountingapp.domain.account

interface AccountRepository {
    fun get(id: String): Account?
    fun getAll(): List<Account>
    fun save(account: Account)
}

class InMemoryAccountRepository : AccountRepository {
    private val accounts = linkedMapOf<String, Account>()

    override fun get(id: String): Account? = accounts[id]
    override fun getAll(): List<Account> = accounts.values.toList()
    override fun save(account: Account) {
        accounts[account.id] = account
    }
}
