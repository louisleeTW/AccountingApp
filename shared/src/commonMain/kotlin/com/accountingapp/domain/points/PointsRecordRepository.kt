package com.accountingapp.domain.points

interface PointsRecordRepository {
    fun get(id: String): PointsRecord?

    /** Every record in the order of the first save. */
    fun getAll(): List<PointsRecord>

    /** The records of one account in the order of the first save. */
    fun getOf(accountId: String): List<PointsRecord>

    /** Adds the record, or replaces the stored record of the same id and keeps its place in the list. */
    fun save(record: PointsRecord)

    /** Removes the record. A missing id changes nothing. */
    fun delete(id: String)
}

class InMemoryPointsRecordRepository : PointsRecordRepository {
    private val records = linkedMapOf<String, PointsRecord>()

    override fun get(id: String): PointsRecord? = records[id]
    override fun getAll(): List<PointsRecord> = records.values.toList()
    override fun getOf(accountId: String): List<PointsRecord> = records.values.filter { it.accountId == accountId }
    override fun save(record: PointsRecord) {
        records[record.id] = record
    }
    override fun delete(id: String) {
        records.remove(id)
    }
}
