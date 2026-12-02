package com.accountingapp.domain.money

/**
 * A whole number of any size, not below 0, for the exact sums of [RecurringStats]. Base 10^9 limbs, least significant first, with no
 * zero limb at the top (so 0 has no limb).
 */
internal class BigNat private constructor(private val limbs: LongArray) : Comparable<BigNat> {
    val isZero: Boolean get() = limbs.isEmpty()

    operator fun plus(other: BigNat): BigNat {
        val size = maxOf(limbs.size, other.limbs.size) + 1
        val result = LongArray(size)
        var carry = 0L
        for (i in 0 until size) {
            val sum = (limbs.getOrElse(i) { 0L }) + other.limbs.getOrElse(i) { 0L } + carry
            result[i] = sum % BASE
            carry = sum / BASE
        }
        return trimmed(result)
    }

    fun times(other: BigNat): BigNat {
        if (isZero || other.isZero) return ZERO
        val result = LongArray(limbs.size + other.limbs.size)
        for (i in limbs.indices) {
            var carry = 0L
            for (j in other.limbs.indices) {
                val current = result[i + j] + limbs[i] * other.limbs[j] + carry
                result[i + j] = current % BASE
                carry = current / BASE
            }
            var k = i + other.limbs.size
            while (carry > 0) {
                val current = result[k] + carry
                result[k] = current % BASE
                carry = current / BASE
                k++
            }
        }
        return trimmed(result)
    }

    override fun compareTo(other: BigNat): Int {
        if (limbs.size != other.limbs.size) return limbs.size.compareTo(other.limbs.size)
        for (i in limbs.indices.reversed()) {
            if (limbs[i] != other.limbs[i]) return limbs[i].compareTo(other.limbs[i])
        }
        return 0
    }

    override fun equals(other: Any?): Boolean = other is BigNat && compareTo(other) == 0
    override fun hashCode(): Int = limbs.contentHashCode()

    companion object {
        private const val BASE = 1_000_000_000L
        val ZERO = BigNat(LongArray(0))

        fun of(value: Long): BigNat {
            require(value >= 0)
            val result = mutableListOf<Long>()
            var rest = value
            while (rest > 0) {
                result += rest % BASE
                rest /= BASE
            }
            return BigNat(result.toLongArray())
        }

        fun sum(values: List<BigNat>): BigNat = values.fold(ZERO) { acc, value -> acc + value }

        private fun trimmed(limbs: LongArray): BigNat {
            var size = limbs.size
            while (size > 0 && limbs[size - 1] == 0L) size--
            return BigNat(limbs.copyOf(size))
        }
    }
}
