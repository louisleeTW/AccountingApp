package com.accountingapp.domain.points

class InMemoryPointsRecordRepositoryTest : PointsRecordRepositoryContract() {
    override fun newRepository(): PointsRecordRepository = InMemoryPointsRecordRepository()
}
