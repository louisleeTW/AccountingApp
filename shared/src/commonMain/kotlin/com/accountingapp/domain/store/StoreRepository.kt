package com.accountingapp.domain.store

interface StoreRepository {
    fun get(id: String): Store?

    /** In the order of the first save of each store. */
    fun getAll(): List<Store>
    fun save(store: Store)
}

class InMemoryStoreRepository : StoreRepository {
    private val stores = linkedMapOf<String, Store>()

    override fun get(id: String): Store? = stores[id]
    override fun getAll(): List<Store> = stores.values.toList()
    override fun save(store: Store) {
        stores[store.id] = store
    }
}
