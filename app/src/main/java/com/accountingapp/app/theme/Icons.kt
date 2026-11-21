package com.accountingapp.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icons of the app. The project has no icon library, so a path is drawn here.
 * The fill is a placeholder: `Icon` tints the vector with the content color of the theme.
 */
object TealFinanceIcons {
    /** The Material `arrow_back` icon of the frames. */
    val ArrowBack: ImageVector = ImageVector.Builder(
        name = "arrow_back", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = true,
    ).addPath(
        pathData = addPathNodes("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z"),
        fill = SolidColor(Color.Black),
    ).build()
}
