package com.accountingapp.domain.transaction

/**
 * Runs the writes of one call as one unit: all of them are stored, or none. A record and its posted card reward are two
 * writes in two repositories, so the storage gives a database transaction here; [None] only runs the block (the in-memory
 * repositories of the tests).
 */
interface AtomicWrite {
    fun <T> run(block: () -> T): T

    object None : AtomicWrite {
        override fun <T> run(block: () -> T): T = block()
    }
}
