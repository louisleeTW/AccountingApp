package com.accountingapp.presentation

import kotlinx.coroutines.CancellationException

/** Message of a failed query, shown by the account screens (the other screens still use the same text as a literal). */
const val QUERY_FAILED_MESSAGE = "查詢失敗，請重新操作。"

/**
 * Call first in a `catch (e: Exception)` block around a load or a save.
 * A cancellation is thrown again: when the user leaves a screen, its running load or save is cancelled, and that is no failure.
 * Any other exception returns, so the block shows its failure message.
 */
fun rethrowCancellation(e: Exception) {
    if (e is CancellationException) throw e
}
