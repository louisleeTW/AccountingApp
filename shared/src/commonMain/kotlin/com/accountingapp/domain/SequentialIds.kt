package com.accountingapp.domain

/** Makes ids such as `account-1`, `account-2`. Good for in-memory storage and tests. */
class SequentialIds(private val prefix: String) : () -> String {
    private var next = 1L
    override fun invoke(): String = "$prefix-${next++}"
}
