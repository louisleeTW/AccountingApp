package com.accountingapp.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Cards and dialogs have radius 16dp; buttons keep the fully rounded Material 3 shape. */
val TealFinanceShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

/** Fully rounded shape of pill switches. */
val TealFinancePillShape = RoundedCornerShape(percent = 50)

/** The corner of the 18dp check box of a past-item row is 3dp (frame 78:895). */
val TealFinanceCheckboxShape = RoundedCornerShape(3.dp)
