package com.accountingapp.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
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

    /** The `edit`, `archive`, `unarchive`, `warning` and `add` icons of the account list frames (paths of the Figma assets). */
    val Edit: ImageVector = icon("edit", 24f, "M2.99875,17.2512V21.0013H6.74875L17.8088,9.94125L14.0588,6.19125L2.99875,17.2512ZM20.7087,7.04125C21.0987,6.65125 21.0987,6.02125 20.7087,5.63125L18.3687,3.29125C17.9787,2.90125 17.3488,2.90125 16.9587,3.29125L15.1287,5.12125L18.8787,8.87125L20.7087,7.04125V7.04125Z")

    val Archive: ImageVector = icon(
        "archive", 24f,
        "M20.54,5.23L19.15,3.55C18.88,3.21 18.47,3 18,3H6C5.53,3 5.12,3.21 4.84,3.55L3.46,5.23C3.17,5.57 3,6.02 3,6.5V19C3,20.1 3.9,21 5,21H19C20.1,21 21,20.1 21,19V6.5C21,6.02 20.83,5.57 20.54,5.23ZM12,17.5L6.5,12H10V10H14V12H17.5L12,17.5ZM5.12,5L5.93,4H17.93L18.87,5H5.12Z",
    )

    val Unarchive: ImageVector = icon(
        "unarchive", 24f,
        "M20.55,5.22L19.16,3.54C18.88,3.21 18.47,3 18,3H6C5.53,3 5.12,3.21 4.85,3.55L3.46,5.22C3.17,5.57 3,6.01 3,6.5V19C3,20.1 3.89,21 5,21H19C20.1,21 21,20.1 21,19V6.5C21,6.01 20.83,5.57 20.55,5.22ZM12,9.5L17.5,15H14V17H10V15H6.5L12,9.5ZM5.12,5L5.94,4H17.94L18.87,5H5.12Z",
    )

    val Warning: ImageVector = icon(
        "warning", 20f,
        "M0.833333,17.9167H19.1667L10,2.08333L0.833333,17.9167ZM10.8333,15.4167H9.16667V13.75H10.8333V15.4167ZM10.8333,12.0833H9.16667V8.75H10.8333V12.0833Z",
    )

    /** The Material `repeat` icon of the recurring mark. */
    val Repeat: ImageVector = icon("repeat", 24f, "M7,7h10v3l4,-4 -4,-4v3H5v6h2V7zM17,17H7v-3l-4,4 4,4v-3h12v-6h-2v4z")

    /** The Material `check` icon of the chosen option in a bottom sheet. */
    val Check: ImageVector = icon("check", 24f, "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")

    val Add: ImageVector = icon("add", 18f, "M14.25,9.75H9.75V14.25H8.25V9.75H3.75V8.25H8.25V3.75H9.75V8.25H14.25V9.75Z")

    /** The `fact_check` icon of the button 對帳 on the home page (frame node 244:88, 18 across; path of the Figma asset). */
    val FactCheck: ImageVector = icon(
        "fact_check", 18f,
        "M15 2.25H3C2.175 2.25 1.5 2.925 1.5 3.75V14.25C1.5 15.075 2.175 15.75 3 15.75H15C15.825 15.75 16.5 15.075 16.5 14.25V3.75C16.5 2.925 15.825 2.25 15 2.25ZM7.5 12.75H3.75V11.25H7.5V12.75ZM7.5 9.75H3.75V8.25H7.5V9.75ZM7.5 6.75H3.75V5.25H7.5V6.75ZM11.115 11.25L9 9.135L10.0575 8.0775L11.115 9.135L13.2375 7.0125L14.3025 8.25L11.115 11.25Z",
    )

    /** The `undo` icon of the row action 取消對帳 of the reconciliation page (frame node 261:318; path of the Figma asset). */
    val Undo: ImageVector = icon(
        "undo", 24f,
        "M12.5 8C9.85 8 7.45 8.99 5.6 10.6L2 7V16H11L7.38 12.38C8.77 11.22 10.54 10.5 12.5 10.5C16.04 10.5 19.05 12.81 20.1 16L22.47 15.22C21.08 11.03 17.15 8 12.5 8Z",
    )

    /** The Material `pause` action icon of an active recurring rule. */
    val Pause: ImageVector = ImageVector.Builder(
        name = "pause", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M6,19h4V5H6v14zM14,5v14h4V5h-4z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The Material `play_arrow` action icon of a paused recurring rule. */
    val PlayArrow: ImageVector = ImageVector.Builder(
        name = "playarrow", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M8,5v14l11,-7z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The Material `delete` action icon of a recurring rule. */
    val Delete: ImageVector = ImageVector.Builder(
        name = "delete", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The Material `arrow_drop_down` icon at the end of a drop-down field. */
    val ArrowDropDown: ImageVector = ImageVector.Builder(
        name = "arrow_drop_down", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M7,10l5,5 5,-5z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The Material `close` icon of the store field that has a store (frame 76:634, title 清除商店). */
    val Close: ImageVector = ImageVector.Builder(
        name = "close", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"),
        fill = SolidColor(Color.Black),
    ).build()

    /** The `store` icon of the 商店 button of the home page (frame 97:76). */
    val Store: ImageVector = icon(
        "store", 18f,
        "M15.6667,1.5H2.33333V3.375H15.6667V1.5ZM16.5,10.875V9L15.6667,4.3125H2.33333L1.5,9V10.875H2.33333V16.5H10.6667V10.875H14V16.5H15.6667V10.875H16.5ZM9,14.625H4V10.875H9V14.625Z",
    )

    /** The `my_location` icon of 使用目前位置 (frame 93:314): a ring, a dot and four ticks. */
    val MyLocation: ImageVector = ImageVector.Builder(
        name = "my_location", defaultWidth = 18.dp, defaultHeight = 18.dp, viewportWidth = 18f, viewportHeight = 18f,
    ).addPath(
        pathData = addPathNodes(
            // The ring (radius 4.5, line 1.5) as the area between two circles, the dot (radius 2.25), and the four ticks.
            "M9,3.75A5.25,5.25 0 1,1 9,14.25A5.25,5.25 0 1,1 9,3.75ZM9,5.25A3.75,3.75 0 1,0 9,12.75A3.75,3.75 0 1,0 9,5.25Z" +
                "M9,6.75A2.25,2.25 0 1,1 9,11.25A2.25,2.25 0 1,1 9,6.75Z" +
                "M8.25,0.75H9.75V3.75H8.25ZM8.25,14.25H9.75V17.25H8.25ZM0.75,8.25H3.75V9.75H0.75ZM14.25,8.25H17.25V9.75H14.25Z",
        ),
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
    ).build()

    /** The `location_off` icon of 清除位置 (frame 93:323): a pin with a line across it. */
    val LocationOff: ImageVector = ImageVector.Builder(
        name = "location_off", defaultWidth = 18.dp, defaultHeight = 18.dp, viewportWidth = 18f, viewportHeight = 18f,
    ).addPath(
        pathData = addPathNodes(
            "M9,1.5C6.0975,1.5 3.75,3.8475 3.75,6.75C3.75,10.6875 9,16.5 9,16.5C9,16.5 14.25,10.6875 14.25,6.75C14.25,3.8475 11.9025,1.5 9,1.5ZM9,8.625C7.965,8.625 7.125,7.785 7.125,6.75C7.125,5.715 7.965,4.875 9,4.875C10.035,4.875 10.875,5.715 10.875,6.75C10.875,7.785 10.035,8.625 9,8.625Z",
        ),
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
    ).addPath(
        pathData = addPathNodes("M2.625,2.625L15.375,15.375"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
    ).build()

    private fun icon(name: String, size: Float, path: String): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = size.dp, defaultHeight = size.dp, viewportWidth = size, viewportHeight = size,
    ).addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black)).build()
}
