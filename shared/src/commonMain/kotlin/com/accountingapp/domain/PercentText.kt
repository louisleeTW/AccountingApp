package com.accountingapp.domain

/** The percent text of a value in hundredths without trailing zeros: `1.5`, `1`, `0.05`, `12.34`. */
internal fun percentText(hundredths: Int): String {
    val whole = hundredths / 100
    val fraction = hundredths % 100
    return when {
        fraction == 0 -> "$whole"
        fraction % 10 == 0 -> "$whole.${fraction / 10}"
        else -> "$whole.${fraction.toString().padStart(2, '0')}"
    }
}
