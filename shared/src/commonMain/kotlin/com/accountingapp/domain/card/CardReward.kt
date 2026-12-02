package com.accountingapp.domain.card

/** The formula of the reward of a card expense (信用卡.md 回饋). */
object CardReward {
    /** The largest reward of a record, in the unit of the reward account. */
    const val MAX = 999_999_999L

    /**
     * The reward = 入帳金額 (in New Taiwan dollars) x the rate of the card, rounded half up to an integer. The rate is kept in
     * hundredths of a percent, so the reward is the amount x hundredths / 10,000; for example 1,234 at 1.5 % is 18.51 and gives 19.
     */
    fun calculate(creditedTwd: Long, rate: RewardRate): Long {
        val scaled = creditedTwd * rate.hundredths
        return (scaled * 2 + SCALE) / (SCALE * 2)
    }

    private const val SCALE = 10_000L
}
