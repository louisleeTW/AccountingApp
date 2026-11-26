package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.transaction.Transaction

/**
 * One item name of a store with the unit price of its latest use ([lastDate] is the date of that record). [name] is the
 * name of that latest line item.
 */
data class PastItem(val name: String, val unitPrice: Long, val lastDate: CalendarDate) {
    /** Names that have the same [key] are one item. */
    val key: String get() = PastItems.keyOf(name)
}

/** The list of 從過去品項帶入 (收支紀錄-新增編輯.md 從過去品項帶入 Dialog, 收支紀錄.md 計算範例). */
object PastItems {
    /** The name without the spaces around it and without case: names with the same key are one item. */
    fun keyOf(name: String): String = name.trim().lowercase()

    /**
     * The items of the records of [storeId] whose account passes [accountHasCurrency] (the currency of the selected
     * account). [records] must hold their line items. The latest use of an item is the item of the record with the latest
     * date; on the same date the record with the latest save time; in the same record the later item of the list. Two
     * records that are equal in all three (a case that no save makes) are told apart by their creation order. The
     * list is ordered by the date of the latest use descending, then by name ascending.
     */
    fun of(records: List<Transaction>, storeId: String, accountHasCurrency: (accountId: String) -> Boolean): List<PastItem> {
        val latest = HashMap<String, Use>()
        for (record in records) {
            if (record.storeId != storeId || record.lineItems.isEmpty() || !accountHasCurrency(record.accountId)) continue
            record.lineItems.forEachIndexed { index, item ->
                val use = Use(item.name.trim(), item.unitPrice, record.date, record.savedAt, record.createdOrder, index)
                val key = keyOf(item.name)
                val best = latest[key]
                if (best == null || use.isLaterThan(best)) latest[key] = use
            }
        }
        return latest.values
            .map { PastItem(it.name, it.unitPrice, it.date) }
            .sortedWith(
                Comparator { a, b ->
                    val byDate = b.lastDate.compareTo(a.lastDate)
                    if (byDate != 0) byDate else StoreOrdering.compareNames(a.name, b.name)
                },
            )
    }

    private class Use(
        val name: String,
        val unitPrice: Long,
        val date: CalendarDate,
        val savedAt: Long,
        val createdOrder: Long,
        val index: Int,
    ) {
        fun isLaterThan(other: Use): Boolean {
            val byDate = date.compareTo(other.date)
            if (byDate != 0) return byDate > 0
            if (savedAt != other.savedAt) return savedAt > other.savedAt
            if (createdOrder != other.createdOrder) return createdOrder > other.createdOrder
            return index > other.index
        }
    }
}
