package com.accountingapp.domain

/**
 * Makes ids such as `account-1`, `account-2`.
 *
 * On the first call it reads [existingIds] and continues after the highest stored number,
 * so ids stay unique after an app restart with persistent storage.
 */
class SequentialIds(
    private val prefix: String,
    private val existingIds: () -> Iterable<String> = { emptyList() },
) : () -> String {
    private var next: Long? = null

    override fun invoke(): String {
        val current = next ?: (highestStoredNumber() + 1)
        next = current + 1
        return "$prefix-$current"
    }

    private fun highestStoredNumber(): Long =
        existingIds()
            .filter { it.startsWith("$prefix-") }
            .mapNotNull { it.removePrefix("$prefix-").toLongOrNull() }
            .maxOrNull() ?: 0L
}
