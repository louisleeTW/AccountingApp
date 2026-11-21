package com.accountingapp.presentation

import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class FailureHandlingTest {
    /** The shape of a screen: a load or a save that fails shows the failure value, a cancelled one shows nothing. */
    private fun screenResult(work: () -> String): String =
        try {
            work()
        } catch (e: Exception) {
            rethrowCancellation(e)
            "failed"
        }

    @Test
    fun theQueryFailureMessageIsTheTextOfTheSpecification() {
        assertEquals("查詢失敗，請重新操作。", QUERY_FAILED_MESSAGE)
    }

    @Test
    fun anOrdinaryFailureOfALoadOrSaveStillShowsTheFailure() {
        assertEquals("failed", screenResult { throw IllegalStateException("read failed") })
    }

    @Test
    fun aWorkThatSucceedsKeepsItsResult() {
        assertEquals("loaded", screenResult { "loaded" })
    }

    @Test
    fun aCancelledLoadOrSaveIsRethrownAndShowsNoFailure() {
        val cancelled = CancellationException("tab left")

        val thrown = assertFailsWith<CancellationException> { screenResult { throw cancelled } }

        assertSame(cancelled, thrown)
    }
}
