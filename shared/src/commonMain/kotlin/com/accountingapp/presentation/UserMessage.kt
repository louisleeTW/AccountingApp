package com.accountingapp.presentation

/**
 * One message for the user. [serial] makes each posted message different from the one before,
 * so a screen that reacts to a changed message also shows a second message with the same text.
 */
data class UserMessage(val text: String, val isError: Boolean, val serial: Long)

fun nextMessage(previous: UserMessage?, text: String, isError: Boolean): UserMessage =
    UserMessage(text, isError, (previous?.serial ?: 0L) + 1L)
