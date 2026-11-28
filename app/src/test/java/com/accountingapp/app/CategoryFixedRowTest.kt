package com.accountingapp.app

import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.presentation.CategoryAction
import com.accountingapp.presentation.CategoryListModel
import com.accountingapp.presentation.CategoryRow
import com.accountingapp.presentation.NameOutcome
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.categorySaveButtonLook
import androidx.compose.runtime.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a category card draws for a fixed row and for an ordinary row, and how the add and rename dialogs treat a fixed name
 * (收支分類-分類列表.md, headings 資料表格, 窄版呈現, 新增分類 Dialog, 改名 Dialog; frames 221:2, 221:180, 221:332, 221:535).
 * The rules themselves (order, tag text, actions, duplicate check) are asserted in `:shared`; here the screen takes them as they are.
 */
class CategoryFixedRowTest {
    /** The state after the first open of the process: the initial categories, then the fixed categories. */
    private val service = CategoryService(InMemoryCategoryRepository()).also {
        it.seedDefaultsIfEmpty()
        it.ensureFixedCategories()
    }
    private val model = CategoryListModel(service)

    private fun cards(type: CategoryType) = model.load(type).map { categoryCardContent(it) }

    private fun idOf(type: CategoryType, name: String) = service.list(type).first { it.name == name }.id

    // --- the card of a fixed category ---

    @Test
    fun aFixedExpenseCardShowsTheTagFixedAndNoActionIcon() {
        val cards = cards(CategoryType.EXPENSE)

        for ((i, name) in listOf("手續費", "對帳調整").withIndex()) {
            assertEquals(name, cards[i].name)
            assertEquals("固定", cards[i].fixedTag)
            assertEquals(emptyList(), cards[i].actions)
            assertEquals("啟用中", cards[i].statusLabel)
            assertEquals(false, cards[i].nameMuted)
        }
    }

    @Test
    fun aFixedIncomeCardShowsTheTagFixedAndNoActionIcon() {
        val cards = cards(CategoryType.INCOME)

        for ((i, name) in listOf("信用卡回饋", "對帳調整").withIndex()) {
            assertEquals(name, cards[i].name)
            assertEquals("固定", cards[i].fixedTag)
            assertEquals(emptyList(), cards[i].actions)
            assertEquals("啟用中", cards[i].statusLabel)
        }
    }

    @Test
    fun theFirstOpenDrawsTheFixedCardsFirstOnBothTabsAndOnlyThem() {
        for (type in CategoryType.entries) {
            val cards = cards(type)

            assertEquals(2, cards.count { it.fixedTag != null }, "fixed cards of $type")
            assertEquals(listOf("固定", "固定"), cards.take(2).map { it.fixedTag })
            assertTrue(cards.drop(2).all { it.fixedTag == null })
        }
    }

    // --- the card of an ordinary category keeps the stage-3 look ---

    @Test
    fun anEnabledOrdinaryCardKeepsTheRenameAndDisableActionsAndHasNoTag() {
        val card = cards(CategoryType.EXPENSE).first { it.name == "餐飲" }

        assertNull(card.fixedTag)
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.DISABLE), card.actions)
        assertEquals("啟用中", card.statusLabel)
        assertEquals(false, card.nameMuted)
    }

    @Test
    fun aDisabledOrdinaryCardKeepsTheRenameAndEnableActionsAndAMutedName() {
        service.disable(idOf(CategoryType.EXPENSE, "餐飲"))

        val card = cards(CategoryType.EXPENSE).first { it.name == "餐飲" }

        assertNull(card.fixedTag)
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.ENABLE), card.actions)
        assertEquals("已停用", card.statusLabel)
        assertEquals(true, card.nameMuted)
    }

    @Test
    fun anOrdinaryCardNamedLikeAFixedOneOfTheOtherTypeHasNoTag() {
        service.add(CategoryType.INCOME, "手續費")

        val card = cards(CategoryType.INCOME).first { it.name == "手續費" }

        assertNull(card.fixedTag)
        assertEquals(listOf(CategoryAction.RENAME, CategoryAction.DISABLE), card.actions)
    }

    // --- the tag is drawn in the theme accent (frame 221:2: border and text accent) ---

    @Test
    fun theFixedTagHasTheAccentColourForTextAndOutlineInLightAndDarkTheme() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)

            val colors = fixedTagColors(scheme)

            assertEquals(scheme.primary, colors.text)
            assertEquals(scheme.primary, colors.outline)
        }
    }

    // --- the add and rename dialogs show the message of the frames for a fixed name ---

    @Test
    fun theAddDialogShowsTheDuplicateMessageForAFixedExpenseNameAndSwitchesSaveOff() {
        val message = model.validateName(CategoryType.EXPENSE, "手續費", null)

        assertEquals("此名稱已存在。", message)
        assertEquals(SaveButtonLook.DISABLED, categorySaveButtonLook("手續費", message, saving = false, currentName = null))
    }

    @Test
    fun theAddDialogCountsTheFixedNamesOfEachTypeAndIgnoresSpacesAroundTheName() {
        assertEquals("此名稱已存在。", model.validateName(CategoryType.EXPENSE, " 對帳調整 ", null))
        assertEquals("此名稱已存在。", model.validateName(CategoryType.INCOME, "對帳調整", null))
        assertEquals("此名稱已存在。", model.validateName(CategoryType.INCOME, "信用卡回饋", null))
    }

    @Test
    fun aFixedNameOfTheOtherTypeIsNotADuplicate() {
        assertNull(model.validateName(CategoryType.INCOME, "手續費", null))
        assertNull(model.validateName(CategoryType.EXPENSE, "信用卡回饋", null))
    }

    @Test
    fun savingAFixedNameInTheAddDialogStaysOnTheFieldErrorAndAddsNothing() {
        val before = service.list(CategoryType.EXPENSE).size

        val outcome = model.add(CategoryType.EXPENSE, "手續費")

        assertEquals(NameOutcome.FieldError("此名稱已存在。"), outcome)
        assertEquals(before, service.list(CategoryType.EXPENSE).size)
    }

    @Test
    fun theRenameDialogShowsTheDuplicateMessageForAFixedNameOfTheSameType() {
        val id = idOf(CategoryType.EXPENSE, "餐飲")

        val message = model.validateName(CategoryType.EXPENSE, "對帳調整", id)

        assertEquals("此名稱已存在。", message)
        assertEquals(SaveButtonLook.DISABLED, categorySaveButtonLook("對帳調整", message, saving = false, currentName = "餐飲"))
    }

    @Test
    fun savingAFixedNameInTheRenameDialogStaysOnTheFieldErrorAndKeepsTheName() {
        val id = idOf(CategoryType.EXPENSE, "餐飲")

        val outcome = model.rename(id, "手續費")

        assertEquals(NameOutcome.FieldError("此名稱已存在。"), outcome)
        assertEquals("餐飲", service.get(id)?.name)
    }

    @Test
    fun theLengthMessageComesBeforeTheDuplicateMessage() {
        val longName = "手續費".padEnd(21, '費')

        assertEquals("名稱最多 20 字。", model.validateName(CategoryType.EXPENSE, longName, null))
    }

    // --- the redraw of the screen after an edit ---

    @Test
    fun theCardsDrawAgainAfterARenameAndKeepTheFixedCardsAsTheyAre() {
        val rows = mutableStateOf(model.load(CategoryType.EXPENSE))
        val drawn = mutableListOf<List<CategoryCardContent>>()

        withComposition(draw = { drawn += rows.value.map { categoryCardContent(it) } }) { nextFrame ->
            assertEquals(1, drawn.size)
            val id = idOf(CategoryType.EXPENSE, "餐飲")

            model.rename(id, "伙食")
            rows.value = model.load(CategoryType.EXPENSE)
            nextFrame()

            assertEquals(2, drawn.size)
            assertEquals(listOf("手續費", "對帳調整", "伙食"), drawn.last().take(3).map { it.name })
            assertEquals(listOf("固定", "固定", null), drawn.last().take(3).map { it.fixedTag })
            assertEquals(drawn.first().take(2), drawn.last().take(2))
        }
    }

    @Test
    fun theCardsDrawAgainAfterADisableAndTheDisabledCardMovesToTheEnd() {
        val rows = mutableStateOf(model.load(CategoryType.EXPENSE))
        val drawn = mutableListOf<List<CategoryCardContent>>()

        withComposition(draw = { drawn += rows.value.map { categoryCardContent(it) } }) { nextFrame ->
            model.disable(idOf(CategoryType.EXPENSE, "餐飲"))
            rows.value = model.load(CategoryType.EXPENSE)
            nextFrame()

            assertEquals(2, drawn.size)
            val last = drawn.last().last()
            assertEquals("餐飲", last.name)
            assertEquals(listOf(CategoryAction.RENAME, CategoryAction.ENABLE), last.actions)
            assertEquals("固定", drawn.last().first().fixedTag)
        }
    }

    @Test
    fun aReloadThatLeavesEveryRowEqualDrawsNothingNew() {
        val rows = mutableStateOf(model.load(CategoryType.EXPENSE))
        var draws = 0

        withComposition(draw = { rows.value.forEach { categoryCardContent(it) }; draws++ }) { nextFrame ->
            rows.value = model.load(CategoryType.EXPENSE)
            nextFrame()

            assertEquals(1, draws)
        }
    }

    @Test
    fun theContentOfACardIsDecidedByTheRowAlone() {
        val fixed = CategoryRow(1, "id", "手續費", enabled = true, fixed = true)
        val content = categoryCardContent(fixed)

        assertNotNull(content.fixedTag)
        assertEquals(CategoryCardContent("手續費", "固定", "啟用中", emptyList(), nameMuted = false), content)
    }
}
