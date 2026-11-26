package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertSame

class AccountingApplicationTest {
    @Test
    fun theContainerIsTheSameObjectOnEveryRead() {
        val application = AccountingApplication()

        assertSame(application.container, application.container)
    }

    @Test
    fun theRecurringListMemoryIsTheSameObjectOnEveryRead() {
        val application = AccountingApplication()

        assertSame(application.container.recurringListMemory, application.container.recurringListMemory)
    }

    @Test
    fun theStoreListMemoryIsTheSameObjectOnEveryRead() {
        val application = AccountingApplication()

        assertSame(application.container.storeListMemory, application.container.storeListMemory)
    }
}
