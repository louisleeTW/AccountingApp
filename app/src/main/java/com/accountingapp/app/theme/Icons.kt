package com.accountingapp.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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

    /** The chevron of the month switcher that goes to the previous month. */
    val ChevronLeft: ImageVector = ImageVector.Builder(
        name = "chevron_left", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M15,5L8,12L15,19"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    /** The chevron of the month switcher that goes to the next month. */
    val ChevronRight: ImageVector = ImageVector.Builder(
        name = "chevron_right", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M9,5L16,12L9,19"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    /** The bottom navigation icon of the home tab. */
    val Home: ImageVector = ImageVector.Builder(
        name = "home", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M10,20.5V14.5H14V20.5H19V12.5H22L12,3.5L2,12.5H5V20.5H10Z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The bottom navigation icon of the accounts tab. */
    val Card: ImageVector = ImageVector.Builder(
        name = "card", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M20,4H4C2.89,4 2.01,4.89 2.01,6L2,18C2,19.11 2.89,20 4,20H20C21.11,20 22,19.11 22,18V6C22,4.89 21.11,4 20,4ZM20,18H4V12H20V18ZM20,8H4V6H20V8Z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The bottom navigation icon of the categories tab. */
    val Apps: ImageVector = ImageVector.Builder(
        name = "apps", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M4,8H8V4H4V8ZM10,20H14V16H10V20ZM4,20H8V16H4V20ZM4,14H8V10H4V14ZM10,14H14V10H10V14ZM16,4V8H20V4H16ZM10,8H14V4H10V8ZM16,14H20V10H16V14ZM16,20H20V16H16V20Z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The bottom navigation icon of the month tab. */
    val Calendar: ImageVector = ImageVector.Builder(
        name = "calendar", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M20,3H19V1H17V3H7V1H5V3H4C2.9,3 2,3.9 2,5V21C2,22.1 2.9,23 4,23H20C21.1,23 22,22.1 22,21V5C22,3.9 21.1,3 20,3ZM20,21H4V8H20V21Z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The bottom navigation icon of the budget tab. */
    val Wallet: ImageVector = ImageVector.Builder(
        name = "wallet", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M20.5,18V19C20.5,20.1 19.6,21 18.5,21H4.5C3.39,21 2.5,20.1 2.5,19V5C2.5,3.9 3.39,3 4.5,3H18.5C19.6,3 20.5,3.9 20.5,5V6H11.5C10.39,6 9.5,6.9 9.5,8V16C9.5,17.1 10.39,18 11.5,18H20.5ZM11.5,16H21.5V8H11.5V16ZM15.5,13.5C14.67,13.5 14,12.83 14,12C14,11.17 14.67,10.5 15.5,10.5C16.33,10.5 17,11.17 17,12C17,12.83 16.33,13.5 15.5,13.5Z"),
        fill = SolidColor(Color.Black),
    ).build()
}
