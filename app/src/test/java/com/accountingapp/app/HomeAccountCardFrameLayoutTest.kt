package com.accountingapp.app

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import com.accountingapp.domain.card.CardDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.robolectric.ParameterizedRobolectricTestRunner

/**
 * The account card with the line 信用卡未繳 at the size of the design frames 244:2 and 244:212 (390 dp, font scale 1.0). Node 244:32
 * puts name, type and card line in one column on the left, and centres the balance on that whole column.
 */
class HomeAccountCardFrameLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    @Test
    fun atTheFrameSizeTheCardLineStandsInTheLeftColumnAndTheBalanceIsCentredOnTheThreeLines() {
        seed { s ->
            val salary = seedTypical(s, today).salary
            s.cards.create(CardDraft("玉山卡", salary, initialUnpaid = 12_800))
        }
        open()
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("信用卡未繳 NT$ 12,800"))
        compose.waitForIdle()

        val shown = audit()
        val name = shown.text("薪資帳戶").laidOut
        val type = shown.textsOf("活存").filter { it.laidOut.left == name.left && it.laidOut.top >= name.bottom }.minBy { it.laidOut.top }.laidOut
        val cardLine = shown.text("信用卡未繳 NT$ 12,800").laidOut
        val balance = shown.text("NT$ 1,389,250").laidOut

        // The place of the card line in the frame: in the left column (from the left edge of the name, 12 or more left of the balance),
        // directly under the type.
        assertEquals(name.left, cardLine.left)
        assertTrue(cardLine.right <= balance.left - 12f, "the card line stands beside the balance: $cardLine, $balance")
        assertTrue(cardLine.top >= type.bottom && cardLine.top - type.bottom <= 4f, "the card line is directly under the type: $type, $cardLine")
        // The balance is centred on the block of name, type and card line.
        val blockCentre = (name.top + cardLine.bottom) / 2
        val balanceCentre = (balance.top + balance.bottom) / 2
        assertEquals(blockCentre, balanceCentre, 1f, "the balance is centred on the three lines: $name, $cardLine, $balance")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun phones(): List<Array<Any>> = listOf(arrayOf<Any>(Phone(390, 844, 1f)))
    }
}
