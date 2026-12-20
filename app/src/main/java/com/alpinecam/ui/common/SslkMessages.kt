package com.alpinecam.ui.common

import com.alpinecam.R
import com.alpinecam.data.sslk.SslkException
import com.alpinecam.ui.racers.UiMessage
import java.io.IOException

/** Gör ett fel från SSLK Pass till ett meddelande för användaren. */
fun sslkErrorMessage(e: Exception): UiMessage = when (e) {
    is SslkException -> UiMessage(R.string.sslk_error, listOf(e.message.orEmpty()))
    is IOException -> UiMessage(R.string.sslk_network_error)
    else -> UiMessage(R.string.sslk_error, listOf(e.message ?: e.javaClass.simpleName))
}
