package com.accountingapp.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What stays with a card of the line items (收支紀錄-新增編輯.md `點擊刪除明細項目`: the other items stay as they are), and the state
 * description that a disabled element gives. Both run through the Compose runtime.
 */
class LineItemsKeyTest {
    /** The composition number that each key got at its last draw: a card that keeps its state keeps its number. */
    private fun numbersAfter(start: List<Long>, edits: List<List<Long>>): Map<Long, Int> {
        var keys by mutableStateOf(start)
        var created = 0
        val numbers = mutableMapOf<Long, Int>()

        withComposition(
            draw = {
                ForEachKeyed(keys, keyOf = { it }) { _, key ->
                    val number = remember { created++ }
                    numbers[key] = number
                }
            },
        ) { nextFrame ->
            edits.forEach { keys = it; nextFrame() }
        }
        return numbers
    }

    @Test
    fun theStateOfACardStaysWithItsItemWhenAnEarlierItemIsDeleted() {
        val numbers = numbersAfter(start = listOf(1, 2, 3), edits = listOf(listOf(2, 3)))

        assertEquals(mapOf(1L to 0, 2L to 1, 3L to 2), numbers)
    }

    @Test
    fun theStateOfACardStaysWithItsItemWhenAnItemIsAddedAtTheEnd() {
        val numbers = numbersAfter(start = listOf(1, 2), edits = listOf(listOf(1, 2, 3)))

        assertEquals(mapOf(1L to 0, 2L to 1, 3L to 2), numbers)
    }

    @Test
    fun eachCardGetsItsPositionForItsTitle() {
        val positions = mutableMapOf<Long, Int>()

        withComposition(draw = { ForEachKeyed(listOf(7L, 8L, 9L), keyOf = { it }) { index, key -> positions[key] = index } }) { }

        assertEquals(mapOf(7L to 0, 8L to 1, 9L to 2), positions)
    }

    // --- the state description of a disabled element ---

    private fun stateDescriptionOf(modifier: Modifier): String? {
        val config = SemanticsConfiguration()
        modifier.foldIn(Unit) { _, element ->
            val node = (element as? ModifierNodeElement<*>)?.create() as? SemanticsModifierNode
            if (node != null) with(node) { config.applySemantics() }
        }
        return config.getOrNull(SemanticsProperties.StateDescription)
    }

    @Test
    fun aDisabledElementGivesItsTitleAsTheStateDescription() {
        assertEquals("最多 100 筆明細項目", stateDescriptionOf(Modifier.disabledStateTitle(enabled = false, title = "最多 100 筆明細項目")))
    }

    @Test
    fun anEnabledElementOrOneWithoutATitleGivesNoStateDescription() {
        assertNull(stateDescriptionOf(Modifier.disabledStateTitle(enabled = true, title = "最多 100 筆明細項目")))
        assertNull(stateDescriptionOf(Modifier.disabledStateTitle(enabled = false, title = null)))
    }
}
