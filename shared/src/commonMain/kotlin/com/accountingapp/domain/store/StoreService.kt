package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.Names
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.fail
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.transaction.TransactionRepository

/** Stores cannot be deleted. Records keep the id of their store, so a renamed store shows its new name everywhere. */
class StoreService(
    private val repository: StoreRepository,
    private val records: TransactionRepository,
    private val newId: () -> String = SequentialIds("store") { repository.getAll().map { it.id } },
) {
    fun get(id: String): Store? = repository.get(id)

    /** Every store, disabled ones too, in the default order. The caller groups by state when its page needs it. */
    fun list(): List<StoreEntry> = StoreOrdering.default(entries())

    /** Every store, disabled ones too, by distance from [here]. */
    fun listByDistance(here: GeoPoint): List<StoreEntry> = StoreOrdering.byDistance(entries(), here)

    /** The latest date of the records that use the store, or null when no record uses it. */
    fun lastUseDate(id: String): CalendarDate? = lastUseDates()[id]

    fun add(draft: StoreDraft): Store {
        val checked = check(draft, exceptId = null)
        val store = Store(id = newId(), name = checked.name, location = draft.location, note = draft.note)
        repository.save(store)
        return store
    }

    /** A disabled store can be edited; it stays disabled. */
    fun update(id: String, draft: StoreDraft): Store {
        val current = repository.get(id) ?: fail(DomainError.StoreNotFound)
        val checked = check(draft, exceptId = id)
        return current.copy(name = checked.name, location = draft.location, note = draft.note).also(repository::save)
    }

    fun disable(id: String): Store {
        val current = repository.get(id) ?: fail(DomainError.StoreNotFound)
        if (!current.enabled) fail(DomainError.StoreDisabled)
        return current.copy(enabled = false).also(repository::save)
    }

    fun enable(id: String): Store {
        val current = repository.get(id) ?: fail(DomainError.StoreNotFound)
        if (current.enabled) fail(DomainError.StoreNotDisabled)
        return current.copy(enabled = true).also(repository::save)
    }

    private fun entries(): List<StoreEntry> {
        val lastUsed = lastUseDates()
        return repository.getAll().map { StoreEntry(it, lastUsed[it.id]) }
    }

    private fun lastUseDates(): Map<String, CalendarDate> =
        records.getAll()
            .mapNotNull { record -> record.storeId?.let { it to record.date } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, dates) -> dates.max() }

    private fun check(draft: StoreDraft, exceptId: String?): StoreDraft {
        val name = Names.normalize(draft.name, MAX_NAME_LENGTH)
        if (draft.note.length > MAX_NOTE_LENGTH) fail(DomainError.NoteTooLong)
        if (repository.getAll().any { it.id != exceptId && Names.sameName(it.name, name) }) fail(DomainError.DuplicateName)
        return draft.copy(name = name)
    }

    companion object {
        const val MAX_NAME_LENGTH = 30
        const val MAX_NOTE_LENGTH = 100
    }
}
