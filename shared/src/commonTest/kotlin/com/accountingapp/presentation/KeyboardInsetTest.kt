package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyboardInsetTest {
    private val forms = listOf(PageKind.AccountForm, PageKind.RecordForm, PageKind.RecurringForm, PageKind.CardForm, PageKind.PaymentForm, PageKind.PaymentEditForm)

    @Test
    fun theThreeFormsMoveAboveTheKeyboard() {
        for (page in forms) {
            assertTrue(page.takesKeyboardInset(), page.name)
        }
    }

    @Test
    fun everyOtherPageKeepsItsLayoutWhileTheKeyboardIsOpen() {
        for (page in PageKind.entries - forms.toSet()) {
            assertFalse(page.takesKeyboardInset(), page.name)
        }
    }

    @Test
    fun exactlyTheFormsAreTheKeyboardPages() {
        val keyboardPages = PageKind.entries.filter { it.takesKeyboardInset() }

        assertEquals(forms.toSet(), keyboardPages.toSet())
    }
}
