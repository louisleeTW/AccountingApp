package com.accountingapp.domain.points

class InMemoryPointsRecordRepositoryTest : PointsRecordRepositoryContract() {
    override fun repository(): PointsRecordRepository = InMemoryPointsRecordRepository()
}
