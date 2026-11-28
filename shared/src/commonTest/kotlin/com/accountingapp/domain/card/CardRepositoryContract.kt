package com.accountingapp.domain.card

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The contract that every [CardRepository] passes: the in-memory one and the SQLDelight one. */
abstract class CardRepositoryContract {
    abstract fun newRepository(): CardRepository

    private fun card(
        id: String,
        name: String = "卡 $id",
        archived: Boolean = false,
    ) = Card(
        id = id,
        name = name,
        boundAccountId = "account-1",
        closingDay = null,
        dueDay = null,
        rewardRate = null,
        rewardAccountId = null,
        initialUnpaid = 0,
        archived = archived,
    )

    /** A card with every optional field filled and the largest initial unpaid amount. */
    private fun fullCard() = Card(
        id = "card-1",
        name = "玉山 \"主卡\"",
        boundAccountId = "account-3",
        closingDay = 31,
        dueDay = 15,
        rewardRate = RewardRate.parse("0.05"),
        rewardAccountId = "account-9",
        initialUnpaid = 999_999_999,
        archived = true,
    )

    @Test
    fun aMissingCardIsNull() {
        assertNull(newRepository().get("card-404"))
    }

    @Test
    fun aSavedCardIsReadBackWithEveryField() {
        val repository = newRepository()
        val saved = fullCard()

        repository.save(saved)

        assertEquals(saved, repository.get("card-1"))
    }

    @Test
    fun aCardWithoutOptionalFieldsReadsBackWithNullInThem() {
        val repository = newRepository()

        repository.save(card("card-1"))

        val read = repository.get("card-1")!!
        assertNull(read.closingDay)
        assertNull(read.dueDay)
        assertNull(read.rewardRate)
        assertNull(read.rewardAccountId)
        assertEquals(0L, read.initialUnpaid)
    }

    @Test
    fun theCardsAreListedInTheOrderOfTheFirstSave() {
        val repository = newRepository()
        repository.save(card("card-2"))
        repository.save(card("card-1"))
        repository.save(card("card-3"))

        assertEquals(listOf("card-2", "card-1", "card-3"), repository.getAll().map { it.id })
    }

    @Test
    fun aSecondSaveReplacesTheCardAndKeepsItsPlace() {
        val repository = newRepository()
        repository.save(card("card-1"))
        repository.save(card("card-2"))

        repository.save(card("card-1", name = "新名稱", archived = true))

        assertEquals(listOf("card-1", "card-2"), repository.getAll().map { it.id })
        assertEquals("新名稱", repository.get("card-1")!!.name)
        assertEquals(true, repository.get("card-1")!!.archived)
    }

    @Test
    fun aSecondSaveCanTurnEveryOptionalFieldToNull() {
        val repository = newRepository()
        val full = fullCard()
        repository.save(full)

        val cleared = full.copy(closingDay = null, dueDay = null, rewardRate = null, rewardAccountId = null)
        repository.save(cleared)

        assertEquals(cleared, repository.get("card-1"))
    }

    @Test
    fun aSecondSaveReplacesEveryValueOfTheCard() {
        val repository = newRepository()
        repository.save(card("card-1"))

        val changed = Card(
            id = "card-1",
            name = "新名稱",
            boundAccountId = "account-4",
            closingDay = 1,
            dueDay = 2,
            rewardRate = RewardRate.parse("1.5"),
            rewardAccountId = "account-8",
            initialUnpaid = 1,
            archived = true,
        )
        repository.save(changed)

        assertEquals(changed, repository.get("card-1"))
    }

    @Test
    fun anEmptyRepositoryListsNothing() {
        assertEquals(emptyList(), newRepository().getAll())
    }
}
