package com.accountingapp.domain.reconciliation

class InMemoryReconciliationRepositoryTest : ReconciliationRepositoryContract() {
    override fun newRepository(): ReconciliationRepository = InMemoryReconciliationRepository()
}
