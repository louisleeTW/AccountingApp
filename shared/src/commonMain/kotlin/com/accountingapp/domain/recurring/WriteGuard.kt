package com.accountingapp.domain.recurring

/** One lock for every write of the recurring rules and for the catch-up run, so that no two of them interleave. */
internal expect class WriteGuard() {
    fun <T> withLock(block: () -> T): T
}
