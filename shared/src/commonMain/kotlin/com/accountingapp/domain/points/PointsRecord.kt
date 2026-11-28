package com.accountingapp.domain.points

import com.accountingapp.domain.CalendarDate

enum class PointsRecordType { INCREASE, DECREASE }

/** A points record is either typed by the user ([MANUAL]) or posted by a credit card reward ([CARD_REWARD]). */
enum class PointsRecordOrigin { MANUAL, CARD_REWARD }

/**
 * One record of a points account: an increase or a decrease of [points] (a whole number, 1 to 999,999,999). It has no
 * category. A card reward is an increase whose origin is [PointsRecordOrigin.CARD_REWARD].
 */
data class PointsRecord(
    val id: String,
    val accountId: String,
    val type: PointsRecordType,
    val points: Long,
    val date: CalendarDate,
    val note: String,
    val origin: PointsRecordOrigin,
    /** When the record was last saved (added or edited); a later save has a larger value. */
    val savedAt: Long,
    /** Creation order, the last tie-break of the list. */
    val createdOrder: Long,
    /** Set only on a card reward: the id of the card expense that it follows. The user cannot edit or delete such a record alone. */
    val rewardForId: String? = null,
) {
    /** The change of the balance: [points] for an increase, minus [points] for a decrease. */
    val signedPoints: Long get() = if (type == PointsRecordType.INCREASE) points else -points
}
