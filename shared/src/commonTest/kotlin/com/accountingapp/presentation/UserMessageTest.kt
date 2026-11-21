package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class UserMessageTest {
    @Test
    fun theSameTextPostedTwiceIsADifferentMessage() {
        val first = nextMessage(null, "新增成功，分類(Food)已新增。", false)

        val second = nextMessage(first, "新增成功，分類(Food)已新增。", false)

        assertNotEquals(first, second)
        assertEquals(first.text, second.text)
    }

    @Test
    fun aNewTextAfterAMessageIsADifferentMessage() {
        val first = nextMessage(null, "查詢失敗，請重新操作。", true)

        val second = nextMessage(first, "新增成功，分類(Food)已新增。", false)

        assertNotEquals(first, second)
        assertEquals("新增成功，分類(Food)已新增。", second.text)
        assertEquals(false, second.isError)
    }
}
