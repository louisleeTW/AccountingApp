package com.accountingapp.domain

import kotlin.test.assertFailsWith

/** The domain error that [block] throws. The test fails when [block] throws nothing else or nothing at all. */
fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error
