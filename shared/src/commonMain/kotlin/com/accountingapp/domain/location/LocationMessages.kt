package com.accountingapp.domain.location

/** The error texts of a failed position request. The store list and the store form show the same texts (商店-商店清單.md 情境). */
object LocationMessages {
    const val PERMISSION_DENIED = "無法取得目前位置，請在系統設定中允許本 App 使用位置。"
    const val NOT_AVAILABLE = "無法取得目前位置，請稍後再試。"

    /** The error text of [result]; null for a position, which is no failure. */
    fun errorOf(result: LocationResult): String? = when (result) {
        is LocationResult.Position -> null
        LocationResult.PermissionDenied -> PERMISSION_DENIED
        LocationResult.NotAvailable -> NOT_AVAILABLE
    }
}
